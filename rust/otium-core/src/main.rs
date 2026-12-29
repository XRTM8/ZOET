//! Hardened read-only HTTP host for the same engine bundled in Android.
//! Deliberately binds loopback by default; set ZOET_BIND for an explicit reverse-proxied deployment.

use otium_core::{engine, runtime, security::is_valid_header_value};
use serde_json::json;
use std::{
    env, fs,
    io::{BufRead, BufReader, Read, Write},
    net::{TcpListener, TcpStream},
    path::{Path, PathBuf},
    sync::{
        atomic::{AtomicUsize, Ordering},
        Arc,
    },
    time::Duration,
};

struct ActiveGuard(Arc<AtomicUsize>);
impl Drop for ActiveGuard {
    fn drop(&mut self) {
        self.0.fetch_sub(1, Ordering::AcqRel);
    }
}

fn main() {
    let args: Vec<String> = env::args().collect();
    if args.get(1).map(String::as_str) == Some("--request") {
        let response = runtime()
            .block_on(engine().request(args.get(2).map(String::as_str).unwrap_or("/api/health")));
        println!("{}", response.value);
        if response.status >= 400 {
            std::process::exit(1);
        }
        return;
    }
    let port = env::var("PORT").unwrap_or_else(|_| "3000".into());
    let bind = env::var("ZOET_BIND")
        .or_else(|_| env::var("OTIUM_BIND"))
        .unwrap_or_else(|_| format!("127.0.0.1:{port}"));
    let public = env::var_os("ZOET_PUBLIC")
        .or_else(|| env::var_os("OTIUM_PUBLIC"))
        .map(PathBuf::from)
        .unwrap_or_else(|| PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../../public"));
    let public = public
        .canonicalize()
        .expect("ZOET_PUBLIC or OTIUM_PUBLIC must point to the public directory");
    let listener = TcpListener::bind(&bind).expect("Unable to bind server");
    let bound_port = listener.local_addr().map(|a| a.port()).unwrap_or(3000);
    let allowed_origins = Arc::new(parse_allowed_origins(bound_port));
    println!("ZOET by Otium Rust server: http://{bind}");
    let active = Arc::new(AtomicUsize::new(0));
    for socket in listener.incoming() {
        let Ok(mut socket) = socket else {
            continue;
        };
        if active.fetch_add(1, Ordering::AcqRel) >= 64 {
            active.fetch_sub(1, Ordering::AcqRel);
            let _ = socket.write_all(
                b"HTTP/1.1 503 Service Unavailable\r\nConnection: close\r\nContent-Length: 0\r\n\r\n",
            );
            continue;
        }
        let public = public.clone();
        let origins = allowed_origins.clone();
        let active_guard = ActiveGuard(active.clone());
        std::thread::spawn(move || {
            let _guard = active_guard;
            let _ = serve(&mut socket, &public, &origins);
        });
    }
}

fn parse_allowed_origins(port: u16) -> Vec<String> {
    let mut origins = vec![
        format!("http://127.0.0.1:{port}"),
        format!("http://localhost:{port}"),
    ];
    if let Ok(extra) = env::var("ZOET_ALLOWED_ORIGINS") {
        for origin in extra.split(',').map(str::trim).filter(|s| !s.is_empty()) {
            if !origins.iter().any(|o| o.eq_ignore_ascii_case(origin)) {
                origins.push(origin.to_owned());
            }
        }
    }
    origins
}

fn cors_origin<'a>(req_origin: Option<&str>, allowed: &'a [String]) -> Option<&'a str> {
    let origin = req_origin?.trim();
    allowed
        .iter()
        .find(|candidate| candidate.eq_ignore_ascii_case(origin))
        .map(String::as_str)
}

fn reason(status: u16) -> &'static str {
    match status {
        200 => "OK",
        204 => "No Content",
        206 => "Partial Content",
        400 => "Bad Request",
        403 => "Forbidden",
        404 => "Not Found",
        405 => "Method Not Allowed",
        413 => "Payload Too Large",
        416 => "Range Not Satisfiable",
        429 => "Too Many Requests",
        500 => "Internal Server Error",
        502 => "Bad Gateway",
        503 => "Service Unavailable",
        504 => "Gateway Timeout",
        _ => "Error",
    }
}

fn headers(
    socket: &mut TcpStream,
    status: u16,
    mime: &str,
    length: Option<u64>,
    extra: &[(String, String)],
) -> std::io::Result<()> {
    write!(
        socket,
        "HTTP/1.1 {status} {}\r\nConnection: close\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nX-Frame-Options: SAMEORIGIN\r\n",
        reason(status)
    )?;
    if status != 204 {
        write!(socket, "Content-Type: {mime}\r\n")?;
    }
    let has_content_length = extra
        .iter()
        .any(|(k, _)| k.eq_ignore_ascii_case("content-length"));
    if status != 204 && !has_content_length {
        if let Some(length) = length {
            write!(socket, "Content-Length: {length}\r\n")?;
        }
    }
    for (key, value) in extra {
        if !key.is_empty() && is_valid_header_value(key) && is_valid_header_value(value) {
            write!(socket, "{key}: {value}\r\n")?;
        }
    }
    write!(socket, "\r\n")
}

fn json_error(
    socket: &mut TcpStream,
    status: u16,
    message: &str,
    head: bool,
    allowed_origin: Option<&str>,
) -> std::io::Result<()> {
    let body = json!({ "error": message, "isSuccess": false }).to_string();
    bytes(
        socket,
        status,
        "application/json; charset=utf-8",
        body.as_bytes(),
        head,
        allowed_origin,
    )
}

fn bytes(
    socket: &mut TcpStream,
    status: u16,
    mime: &str,
    body: &[u8],
    head: bool,
    allowed_origin: Option<&str>,
) -> std::io::Result<()> {
    let mut extra = vec![("Cache-Control".into(), "no-store".into())];
    if let Some(origin) = allowed_origin {
        extra.push(("Access-Control-Allow-Origin".into(), origin.into()));
        extra.push(("Vary".into(), "Origin".into()));
    }
    headers(socket, status, mime, Some(body.len() as u64), &extra)?;
    if !head {
        socket.write_all(body)?;
    }
    Ok(())
}

fn serve(socket: &mut TcpStream, public: &Path, allowed_origins: &[String]) -> std::io::Result<()> {
    socket.set_read_timeout(Some(Duration::from_secs(10)))?;
    socket.set_write_timeout(Some(Duration::from_secs(30)))?;
    let mut reader = BufReader::new(socket.try_clone()?);
    let mut line = String::new();
    reader.by_ref().take(8193).read_line(&mut line)?;
    if line.len() > 8192 {
        return bytes(socket, 413, "text/plain", b"Request too large", false, None);
    }
    let parts: Vec<_> = line.split_whitespace().collect();
    if parts.len() != 3 || !parts[2].starts_with("HTTP/1.") {
        return bytes(socket, 400, "text/plain", b"Invalid request", false, None);
    }
    let (method, target) = (parts[0].to_owned(), parts[1].to_owned());
    let path = target.split('?').next().unwrap_or("/").to_owned();
    let head = method == "HEAD";
    if !["GET", "HEAD", "OPTIONS"].contains(&method.as_str()) {
        return if path.starts_with("/api/") {
            json_error(socket, 405, "Read-only API", head, None)
        } else {
            bytes(socket, 405, "text/plain", b"Read-only API", head, None)
        };
    }
    let mut range = None;
    let mut req_origin = None;
    let mut total = line.len();
    let mut header_count = 0usize;
    loop {
        line.clear();
        reader.by_ref().take(8193).read_line(&mut line)?;
        if line.is_empty() || line == "\r\n" || line == "\n" {
            break;
        }
        header_count += 1;
        total += line.len();
        if header_count > 100 || total > 32768 || line.len() > 8192 {
            return if path.starts_with("/api/") {
                json_error(socket, 400, "Request too large", head, None)
            } else {
                bytes(socket, 400, "text/plain", b"Request too large", head, None)
            };
        }
        if let Some((key, value)) = line.split_once(':') {
            if key.eq_ignore_ascii_case("range") {
                range = Some(value.trim().to_owned());
            } else if key.eq_ignore_ascii_case("origin") {
                req_origin = Some(value.trim().to_owned());
            }
        }
    }
    let allowed_origin = cors_origin(req_origin.as_deref(), allowed_origins);
    if method == "OPTIONS" {
        let mut extra = vec![
            ("Access-Control-Allow-Methods".into(), "GET, HEAD, OPTIONS".into()),
            ("Access-Control-Allow-Headers".into(), "Content-Type, Range".into()),
            ("Access-Control-Max-Age".into(), "86400".into()),
            ("Vary".into(), "Origin".into()),
        ];
        if let Some(origin) = allowed_origin {
            extra.push(("Access-Control-Allow-Origin".into(), origin.into()));
        }
        return headers(socket, 204, "text/plain", None, &extra);
    }
    if path == "/api/media" || path == "/api/cinemana/subtitle" {
        let response = runtime().block_on(engine().open(&target, range.as_deref()));
        return match response {
            Ok(response) => {
                let mut body = response.body;
                let mut extra: Vec<_> = response.headers.into_iter().collect();
                if let Some(origin) = allowed_origin {
                    extra.push(("Access-Control-Allow-Origin".into(), origin.into()));
                    extra.push(("Vary".into(), "Origin".into()));
                }
                headers(socket, response.status, &response.mime, None, &extra)?;
                if !head {
                    loop {
                        let chunk = runtime()
                            .block_on(body.read(65536))
                            .map_err(std::io::Error::other)?;
                        if chunk.is_empty() {
                            break;
                        }
                        socket.write_all(&chunk)?;
                    }
                }
                Ok(())
            }
            Err(_) => bytes(socket, 502, "text/plain", b"Media unavailable", head, allowed_origin),
        };
    }
    if path.starts_with("/api/") {
        let response = runtime().block_on(engine().request(&target));
        return bytes(
            socket,
            response.status,
            "application/json; charset=utf-8",
            response.value.to_string().as_bytes(),
            head,
            allowed_origin,
        );
    }

    let decoded = url::form_urlencoded::parse(format!("x={}", path.replace('+', "%2B")).as_bytes())
        .next()
        .map(|(_, v)| v.into_owned())
        .unwrap_or_default();
    if decoded.contains('\0') || decoded.contains('\\') {
        return bytes(socket, 400, "text/plain", b"Invalid path", head, None);
    }
    let rel = decoded.trim_start_matches('/');
    if Path::new(rel).components().any(|c| {
        matches!(
            c,
            std::path::Component::ParentDir
                | std::path::Component::RootDir
                | std::path::Component::Prefix(_)
        )
    }) {
        return bytes(socket, 403, "text/plain", b"Forbidden", head, None);
    }
    let candidate = public.join(rel);
    let candidate = if candidate.is_dir() {
        candidate.join("index.html")
    } else {
        candidate
    };
    let has_extension = Path::new(rel).extension().is_some();
    let resolved = match candidate.canonicalize() {
        Ok(p) if p.starts_with(public) => p,
        Ok(_) => return bytes(socket, 403, "text/plain", b"Forbidden", head, None),
        Err(_) if !has_extension => public.join("index.html"),
        Err(_) => return bytes(socket, 404, "text/plain", b"Not found", head, None),
    };
    let mut file = match fs::File::open(&resolved) {
        Ok(file) => file,
        Err(_) => return bytes(socket, 404, "text/plain", b"Not found", head, None),
    };
    let mime = match resolved.extension().and_then(|s| s.to_str()).unwrap_or("") {
        "html" => "text/html; charset=utf-8",
        "js" => "application/javascript; charset=utf-8",
        "css" => "text/css; charset=utf-8",
        "json" => "application/json",
        "wasm" => "application/wasm",
        "png" => "image/png",
        "svg" => "image/svg+xml",
        "woff2" => "font/woff2",
        "woff" => "font/woff",
        "ico" => "image/x-icon",
        "webp" => "image/webp",
        _ => "application/octet-stream",
    };
    let mut extra = vec![("Cache-Control".into(), "no-cache".into())];
    if let Some(origin) = allowed_origin {
        extra.push(("Access-Control-Allow-Origin".into(), origin.into()));
        extra.push(("Vary".into(), "Origin".into()));
    }
    headers(
        socket,
        200,
        mime,
        Some(file.metadata()?.len()),
        &extra,
    )?;
    if !head {
        std::io::copy(&mut file, socket)?;
    }
    Ok(())
}
