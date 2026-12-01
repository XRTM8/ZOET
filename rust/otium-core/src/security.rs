//! Security validation, SSRF/DNS-rebinding guards, allowlists, and HLS playlist rewriting.

use regex::Regex;
use std::{
    collections::HashMap,
    net::{IpAddr, Ipv4Addr, Ipv6Addr},
    sync::{Arc, Mutex, OnceLock},
};
use url::Url;

pub const CINEMANA_BASE: &str = "https://cinemana.shabakaty.com/api/android/";

pub type Result<T> = std::result::Result<T, String>;

pub fn compiled(pattern: &'static str) -> Arc<Regex> {
    static PATTERNS: OnceLock<Mutex<HashMap<&'static str, Arc<Regex>>>> = OnceLock::new();
    let mut patterns = PATTERNS
        .get_or_init(|| Mutex::new(HashMap::new()))
        .lock()
        .unwrap_or_else(|e| e.into_inner());
    patterns
        .entry(pattern)
        .or_insert_with(|| Arc::new(Regex::new(pattern).expect("Fixed regex pattern")))
        .clone()
}

pub fn allowed_authority(url: &Url) -> bool {
    url.scheme() == "https"
        && url.username().is_empty()
        && url.password().is_none()
        && url.port_or_known_default() == Some(443)
}

pub fn cinemana_host(url: &Url) -> bool {
    allowed_authority(url) && url.host_str() == Some("cinemana.shabakaty.com")
}

fn is_shabakaty_subdomain(host: &str) -> bool {
    host == "shabakaty.com" || host.ends_with(".shabakaty.com")
}

pub fn media_host(url: &Url) -> bool {
    allowed_authority(url) && url.host_str().is_some_and(is_shabakaty_subdomain)
}

pub fn subtitle_host(url: &Url) -> bool {
    allowed_authority(url)
        && url.host_str().is_some_and(is_shabakaty_subdomain)
        && compiled(r"^/vascin-translation-files/[A-Za-z0-9_-]+\.vtt$").is_match(url.path())
}

pub fn safe_media(raw: &str) -> Option<Url> {
    Url::parse(raw).ok().filter(media_host)
}

pub fn safe_subtitle(raw: &str) -> Option<Url> {
    Url::parse(raw).ok().filter(subtitle_host)
}

pub fn valid_cinemana_path(path: &str) -> bool {
    let allowed = compiled(r"^(latestSeries|latestMovies)/level/0/itemsPerPage/24/page/[0-9]{1,4}/$").is_match(path)
        || compiled(r"^(allVideoInfo|videoSeason|transcoddedFiles)/id/[0-9]+$").is_match(path)
        || compiled(r"^video/V/2/itemsPerPage/20/video_title_search/[^/?#]+/itemsPerPage/12/pageNumber/[0-9]{1,4}/level/0$").is_match(path);
    allowed
        && Url::parse(&format!("{CINEMANA_BASE}{path}"))
            .map(|u| u.path() == format!("/api/android/{path}"))
            .unwrap_or(false)
}

pub fn cinemana_url(path: &str) -> Option<Url> {
    if !valid_cinemana_path(path) {
        return None;
    }
    Url::parse(&format!("{CINEMANA_BASE}{path}")).ok()
}

pub fn is_public_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => is_public_ipv4(v4),
        IpAddr::V6(v6) => is_public_ipv6(v6),
    }
}

fn is_public_ipv4(ip: Ipv4Addr) -> bool {
    let o = ip.octets();
    let is_cgnat = o[0] == 100 && (64..=127).contains(&o[1]);
    let is_benchmark = o[0] == 198 && (o[1] == 18 || o[1] == 19);
    !ip.is_private()
        && !ip.is_loopback()
        && !ip.is_link_local()
        && !ip.is_broadcast()
        && !ip.is_documentation()
        && !ip.is_unspecified()
        && !ip.is_multicast()
        && !is_cgnat
        && !is_benchmark
        && o[0] != 0
}

fn is_public_ipv6(ip: Ipv6Addr) -> bool {
    if let Some(v4) = ip.to_ipv4_mapped() {
        return is_public_ipv4(v4);
    }
    let segs = ip.segments();
    let is_unique_local = (segs[0] & 0xfe00) == 0xfc00;
    let is_link_local = (segs[0] & 0xffc0) == 0xfe80;
    let is_documentation = segs[0] == 0x2001 && segs[1] == 0x0db8;
    !ip.is_loopback()
        && !ip.is_unspecified()
        && !ip.is_multicast()
        && !is_unique_local
        && !is_link_local
        && !is_documentation
}

pub fn encode_uri(text: &str) -> String {
    url::form_urlencoded::byte_serialize(text.as_bytes())
        .collect::<String>()
        .replace('+', "%20")
}

pub fn rewrite_playlist(text: &str, base: &Url) -> Result<String> {
    let proxy = |uri: &str| -> Result<String> {
        let target = base.join(uri).map_err(|_| "Invalid media reference")?;
        if !media_host(&target) {
            return Err("Unsupported media host".into());
        }
        Ok(format!("/api/media?url={}", encode_uri(target.as_str())))
    };
    let regex = compiled(r#"URI="([^"]+)""#);
    text.lines()
        .map(|line| {
            if line.trim().is_empty() {
                return Ok(line.to_owned());
            }
            if !line.starts_with('#') {
                return proxy(line.trim());
            }
            let mut out = String::new();
            let mut start = 0;
            for cap in regex.captures_iter(line) {
                let m = cap.get(0).unwrap();
                out.push_str(&line[start..m.start()]);
                out.push_str(&format!("URI=\"{}\"", proxy(&cap[1])?));
                start = m.end();
            }
            out.push_str(&line[start..]);
            Ok(out)
        })
        .collect::<Result<Vec<_>>>()
        .map(|lines| lines.join("\n"))
}
