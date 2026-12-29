use std::{
    fs,
    io::{Read, Write},
    net::{TcpListener, TcpStream},
    process::{Child, Command, Stdio},
    time::{Duration, Instant},
};

struct Server {
    child: Child,
    port: u16,
    directory: std::path::PathBuf,
}

impl Server {
    fn start() -> Self {
        let port = TcpListener::bind("127.0.0.1:0")
            .unwrap()
            .local_addr()
            .unwrap()
            .port();
        let directory =
            std::env::temp_dir().join(format!("otium-rust-http-{}-{port}", std::process::id()));
        fs::create_dir_all(&directory).unwrap();
        fs::write(
            directory.join("index.html"),
            "<!doctype html><title>Rust host</title>",
        )
        .unwrap();
        fs::write(directory.join("test.wasm"), b"\0asm\x01\0\0\0").unwrap();
        let child = Command::new(env!("CARGO_BIN_EXE_otium-server"))
            .env("PORT", port.to_string())
            .env("OTIUM_PUBLIC", &directory)
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .spawn()
            .unwrap();
        let server = Self {
            child,
            port,
            directory,
        };
        let deadline = Instant::now() + Duration::from_secs(10);
        while TcpStream::connect(("127.0.0.1", port)).is_err() {
            assert!(Instant::now() < deadline, "Rust HTTP host failed to start");
            std::thread::sleep(Duration::from_millis(20));
        }
        server
    }

    fn request(&self, target: &str, extra_headers: &str) -> String {
        let mut socket = TcpStream::connect(("127.0.0.1", self.port)).unwrap();
        socket
            .set_read_timeout(Some(Duration::from_secs(5)))
            .unwrap();
        write!(
            socket,
            "GET {target} HTTP/1.1\r\nHost: localhost\r\n{extra_headers}Connection: close\r\n\r\n"
        )
        .unwrap();
        let mut bytes = Vec::new();
        socket.read_to_end(&mut bytes).unwrap();
        String::from_utf8_lossy(&bytes).into_owned()
    }
}

impl Drop for Server {
    fn drop(&mut self) {
        let _ = self.child.kill();
        let _ = self.child.wait();
        let _ = fs::remove_dir_all(&self.directory);
    }
}

#[test]
fn rust_host_serves_health_and_wasm_without_node() {
    let server = Server::start();
    let health = server.request("/api/health", "");
    assert!(health.starts_with("HTTP/1.1 200"));
    assert!(health.contains("\"engine\":\"rust\""));
    assert!(health.contains("\"provider\":\"cinemana\""));
    let wasm = server.request("/test.wasm", "");
    assert!(wasm.contains("Content-Type: application/wasm"));
    assert!(wasm.contains("Content-Length: 8"));
    let html = server.request("/", "");
    assert!(html.contains("<title>Rust host</title>"));
}

#[test]
fn rust_host_rejects_arbitrary_upstreams_and_restricts_cors() {
    let server = Server::start();
    for target in [
        "/api/series/detail?url=https%3A%2F%2Flocalhost%2Fadmin",
        "/api/episode/detail?url=not-cinemana",
        "/api/cinemana?path=..%2Fadmin",
    ] {
        let result = server.request(target, "Origin: https://evil.example\r\n");
        assert!(result.starts_with("HTTP/1.1 400"), "{target}: {result}");
        assert!(result.contains("\"isSuccess\":false"));
        assert!(!result.contains("Access-Control-Allow-Origin: *"));
        assert!(!result.contains("Access-Control-Allow-Private-Network"));
        assert!(!result.contains("evil.example"));
    }
    let local_origin = format!("Origin: http://127.0.0.1:{}\r\n", server.port);
    let ok = server.request("/api/health", &local_origin);
    assert!(ok.contains(&format!(
        "Access-Control-Allow-Origin: http://127.0.0.1:{}",
        server.port
    )));
    assert!(server.request("/api/unknown", "").starts_with("HTTP/1.1 404"));
    assert!(server
        .request("/missing-asset.js", "")
        .starts_with("HTTP/1.1 404"));
    assert!(server
        .request("/api/media?url=https%3A%2F%2F127.0.0.1%2Fsecret", "")
        .starts_with("HTTP/1.1 502"));
}

#[test]
fn rust_host_enforces_methods_preflight_head_bounds_and_path_traversal() {
    let server = Server::start();
    let send_raw = |raw: &str| -> String {
        let mut socket = TcpStream::connect(("127.0.0.1", server.port)).unwrap();
        socket
            .set_read_timeout(Some(Duration::from_secs(5)))
            .unwrap();
        socket.write_all(raw.as_bytes()).unwrap();
        let mut bytes = Vec::new();
        socket.read_to_end(&mut bytes).unwrap();
        String::from_utf8_lossy(&bytes).into_owned()
    };

    // POST to /api/* must return 405 JSON.
    let post = send_raw("POST /api/health HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n");
    assert!(post.starts_with("HTTP/1.1 405"), "{post}");
    assert!(post.contains("\"isSuccess\":false"));

    // OPTIONS preflight returns 204 without Content-Length and echoes only allowed Origin.
    let origin = format!("http://127.0.0.1:{}", server.port);
    let opts = send_raw(&format!(
        "OPTIONS /api/health HTTP/1.1\r\nHost: localhost\r\nOrigin: {origin}\r\nConnection: close\r\n\r\n"
    ));
    assert!(opts.starts_with("HTTP/1.1 204"), "{opts}");
    assert!(opts.contains(&format!("Access-Control-Allow-Origin: {origin}")));
    assert!(!opts.contains("Content-Length:"));

    // HEAD returns headers with Content-Length and empty body.
    let head = send_raw("HEAD /test.wasm HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n");
    assert!(head.starts_with("HTTP/1.1 200"), "{head}");
    assert!(head.contains("Content-Length: 8"));
    assert!(head.ends_with("\r\n\r\n"));

    // Oversized request line returns 413.
    let huge_req = format!(
        "GET /{} HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n",
        "a".repeat(8300)
    );
    assert!(send_raw(&huge_req).starts_with("HTTP/1.1 413"));

    // Too many headers returns 400 JSON for /api/*.
    let many_headers: String = (0..105).map(|i| format!("X-H-{i}: 1\r\n")).collect();
    let too_many = send_raw(&format!(
        "GET /api/health HTTP/1.1\r\nHost: localhost\r\n{many_headers}Connection: close\r\n\r\n"
    ));
    assert!(too_many.starts_with("HTTP/1.1 400"), "{too_many}");
    assert!(too_many.contains("\"isSuccess\":false"));

    // Invalid HTTP version rejected with 400.
    assert!(send_raw("GET /api/health FTP/1.0\r\n\r\n").starts_with("HTTP/1.1 400"));

    // Path traversal & backslash rejected.
    let trav = server.request("/../../etc/passwd", "");
    assert!(
        trav.starts_with("HTTP/1.1 403") || trav.starts_with("HTTP/1.1 404"),
        "{trav}"
    );
    let backslash = server.request("/%5csecret", "");
    assert!(backslash.starts_with("HTTP/1.1 400"), "{backslash}");

    // Bad genre returns clean 400 JSON.
    let bad_genre = server.request("/api/series?genre=abc", "");
    assert!(bad_genre.starts_with("HTTP/1.1 400"), "{bad_genre}");
    assert!(bad_genre.contains("\"isSuccess\":false"));
}
