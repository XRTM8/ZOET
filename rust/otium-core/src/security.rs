//! Security validation, SSRF/DNS-rebinding guards, allowlists, and HLS playlist rewriting.

use regex::Regex;
use std::{
    net::{IpAddr, Ipv4Addr, Ipv6Addr},
    sync::OnceLock,
};
use url::Url;

pub const CINEMANA_BASE: &str = "https://cinemana.shabakaty.com/api/android/";
pub const MAX_PLAYLIST_BYTES: usize = 2 * 1024 * 1024;
const MAX_PLAYLIST_LINES: usize = 50_000;
const MAX_REWRITTEN_PLAYLIST_BYTES: usize = 8 * 1024 * 1024;
const MAX_CINEMANA_PATH_LEN: usize = 2048;
const MAX_RANGE_HEADER_LEN: usize = 64;

pub type Result<T> = std::result::Result<T, String>;

fn subtitle_path_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| {
        Regex::new(r"^/vascin-translation-files/[A-Za-z0-9_-]+\.vtt$").expect("Fixed regex")
    })
}

fn cinemana_list_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| {
        Regex::new(r"^(latestSeries|latestMovies)/level/0/itemsPerPage/24/page/[0-9]{1,4}/$")
            .expect("Fixed regex")
    })
}

fn cinemana_id_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| {
        Regex::new(
            r"^(allVideoInfo|videoSeason|transcoddedFiles|relatedVideos)/id/[0-9]{1,20}(\?_=[0-9]{1,16})?$|^video_thumbnails/video_id/[0-9]{1,20}$",
        )
        .expect("Fixed regex")
    })
}

fn cinemana_catalog_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| {
        Regex::new(
            r"^video/V/2/itemsPerPage/([1-9]|[1-9][0-9]|100)/level/0/videoKind/[12]/sortParam/(desc|asc|r_desc|r_asc|views_desc|stars_desc)/pageNumber/[0-9]{1,4}$",
        )
        .expect("Fixed regex")
    })
}

fn cinemana_category_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| {
        Regex::new(
            r"^(mainCategories|subCategories)\?lang=(ar|en)$|^videosByCategory\?categoryID=[0-9]{1,12}&orderby=(desc|asc|r_desc|r_asc|views_desc|stars_desc|title_asc|title_desc)&videoKind=[12]&offset=[0-9]{1,6}&level=0$",
        )
        .expect("Fixed regex")
    })
}

fn cinemana_adv_search_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| {
        Regex::new(
            r"^AdvancedSearch\?level=0&type=(movies|series)&videoTitle=[^&#]+&staffTitle=[^&#]+&year=[0-9]{4},[0-9]{4}&page=[0-9]{1,4}$",
        )
        .expect("Fixed regex")
    })
}

fn cinemana_search_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| {
        Regex::new(
            r"^video/V/2/itemsPerPage/20/video_title_search/[^/?#]+/itemsPerPage/12/pageNumber/[0-9]{1,4}/level/0$",
        )
        .expect("Fixed regex")
    })
}

fn hls_uri_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(r#"URI="([^"]*)""#).expect("Fixed regex"))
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

fn range_header_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| {
        Regex::new(r"^bytes=([0-9]{0,18}-[0-9]{0,18})$").expect("Fixed regex")
    })
}

pub fn sanitize_range_header(raw: &str) -> Option<&str> {
    let trimmed = raw.trim();
    if trimmed.is_empty() || trimmed.len() > MAX_RANGE_HEADER_LEN || !is_valid_header_value(trimmed) {
        return None;
    }
    let caps = range_header_re().captures(trimmed)?;
    let spec = caps.get(1)?.as_str();
    let (start, end) = spec.split_once('-')?;
    if start.is_empty() && end.is_empty() {
        return None;
    }
    if !start.is_empty() && !end.is_empty() {
        let s = start.parse::<u64>().ok()?;
        let e = end.parse::<u64>().ok()?;
        if s > e {
            return None;
        }
    }
    Some(trimmed)
}

pub fn is_valid_header_value(raw: &str) -> bool {
    !raw.bytes().any(|b| b < 0x20 || b == 0x7f)
}

pub fn media_host(url: &Url) -> bool {
    let path_lower = url.path().to_ascii_lowercase();
    allowed_authority(url)
        && url.host_str().is_some_and(is_shabakaty_subdomain)
        && path_lower != "/api"
        && !path_lower.starts_with("/api/")
}

pub fn subtitle_host(url: &Url) -> bool {
    allowed_authority(url)
        && url.host_str().is_some_and(is_shabakaty_subdomain)
        && subtitle_path_re().is_match(url.path())
}

pub fn safe_media(raw: &str) -> Option<Url> {
    Url::parse(raw).ok().filter(media_host)
}

pub fn safe_subtitle(raw: &str) -> Option<Url> {
    Url::parse(raw).ok().filter(subtitle_host)
}

pub fn valid_cinemana_path(path: &str) -> bool {
    if path.is_empty()
        || path.len() > MAX_CINEMANA_PATH_LEN
        || path.bytes().any(|b| b < 0x20 || b == 0x7f)
        || path.contains('#')
        || path.contains('\\')
    {
        return false;
    }
    let lower = path.to_ascii_lowercase();
    if lower.contains("%00") || lower.contains("%5c") || lower.contains("%2e%2e") {
        return false;
    }
    let path_only = path.split('?').next().unwrap_or(path);
    let path_lower = path_only.to_ascii_lowercase();
    if path_lower.contains("%2f") || path_only.contains("..") {
        return false;
    }
    let allowed = cinemana_list_re().is_match(path)
        || cinemana_id_re().is_match(path)
        || cinemana_search_re().is_match(path)
        || cinemana_catalog_re().is_match(path)
        || cinemana_category_re().is_match(path)
        || cinemana_adv_search_re().is_match(path);
    allowed
        && Url::parse(&format!("{CINEMANA_BASE}{path}"))
            .map(|u| u.fragment().is_none() && u.path() == format!("/api/android/{path_only}"))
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
    let is_ietf_protocol = o[0] == 192 && o[1] == 0 && o[2] == 0;
    let is_6to4_relay = o[0] == 192 && o[1] == 88 && o[2] == 99;
    let is_reserved = o[0] >= 240;
    !ip.is_private()
        && !ip.is_loopback()
        && !ip.is_link_local()
        && !ip.is_broadcast()
        && !ip.is_documentation()
        && !ip.is_unspecified()
        && !ip.is_multicast()
        && !is_cgnat
        && !is_benchmark
        && !is_ietf_protocol
        && !is_6to4_relay
        && !is_reserved
        && o[0] != 0
}

fn is_public_ipv6(ip: Ipv6Addr) -> bool {
    if let Some(v4) = ip.to_ipv4_mapped() {
        return is_public_ipv4(v4);
    }
    let segs = ip.segments();
    let is_unique_local = (segs[0] & 0xfe00) == 0xfc00;
    let is_link_local = (segs[0] & 0xffc0) == 0xfe80;
    let is_site_local = (segs[0] & 0xffc0) == 0xfec0;
    let is_documentation = (segs[0] == 0x2001 && segs[1] == 0x0db8)
        || (segs[0] == 0x3fff && (segs[1] & 0xf000) == 0x0000);
    let is_teredo = segs[0] == 0x2001 && segs[1] == 0x0000;
    let is_orchid = segs[0] == 0x2001 && (0x0010..=0x002f).contains(&segs[1]);
    let is_benchmark = segs[0] == 0x2001 && segs[1] == 0x0002 && segs[2] == 0x0000;
    let is_6to4 = segs[0] == 0x2002;
    let is_nat64 = (segs[0] == 0x0064 && segs[1] == 0xff9b && segs[2..6] == [0, 0, 0, 0])
        || (segs[0] == 0x0064 && segs[1] == 0xff9b && segs[2] == 0x0001);
    let is_v4_translated = segs[0..4] == [0, 0, 0, 0] && segs[4] == 0xffff && segs[5] == 0;
    let is_discard = segs[0] == 0x0100 && segs[1..4] == [0, 0, 0];
    let is_v4_compat = segs[0..6] == [0, 0, 0, 0, 0, 0] && !ip.is_loopback() && !ip.is_unspecified();
    !ip.is_loopback()
        && !ip.is_unspecified()
        && !ip.is_multicast()
        && !is_unique_local
        && !is_link_local
        && !is_site_local
        && !is_documentation
        && !is_teredo
        && !is_orchid
        && !is_benchmark
        && !is_6to4
        && !is_nat64
        && !is_v4_translated
        && !is_discard
        && !is_v4_compat
}

pub fn encode_uri(text: &str) -> String {
    url::form_urlencoded::byte_serialize(text.as_bytes())
        .collect::<String>()
        .replace('+', "%20")
}

pub fn rewrite_playlist(text: &str, base: &Url) -> Result<String> {
    if text.len() > MAX_PLAYLIST_BYTES {
        return Err("Playlist too large".into());
    }
    let text = text.strip_prefix('\u{feff}').unwrap_or(text);
    if !text.trim_start().starts_with("#EXTM3U") {
        return Err("Invalid playlist header".into());
    }
    let proxy = |uri: &str| -> Result<String> {
        let trimmed_uri = uri.trim();
        if trimmed_uri.is_empty() || !is_valid_header_value(trimmed_uri) {
            return Err("Invalid media reference".into());
        }
        let target = base
            .join(trimmed_uri)
            .map_err(|_| "Invalid media reference")?;
        if !media_host(&target) {
            return Err("Unsupported media host".into());
        }
        Ok(format!("/api/media?url={}", encode_uri(target.as_str())))
    };
    let regex = hls_uri_re();
    let mut output_lines = Vec::new();
    let mut total_bytes = 0usize;
    for (idx, line) in text.lines().enumerate() {
        if idx >= MAX_PLAYLIST_LINES {
            return Err("Playlist too many lines".into());
        }
        let trimmed = line.trim();
        let rewritten = if trimmed.is_empty() {
            line.to_owned()
        } else if !trimmed.starts_with('#') {
            proxy(trimmed)?
        } else {
            let mut out = String::with_capacity(line.len());
            let mut start = 0;
            for cap in regex.captures_iter(line) {
                let Some(m) = cap.get(0) else {
                    continue;
                };
                let Some(uri) = cap.get(1) else {
                    continue;
                };
                out.push_str(&line[start..m.start()]);
                out.push_str(&format!("URI=\"{}\"", proxy(uri.as_str())?));
                start = m.end();
            }
            out.push_str(&line[start..]);
            out
        };
        total_bytes = total_bytes.saturating_add(rewritten.len() + 1);
        if total_bytes > MAX_REWRITTEN_PLAYLIST_BYTES {
            return Err("Rewritten playlist too large".into());
        }
        output_lines.push(rewritten);
    }
    Ok(output_lines.join("\n"))
}
