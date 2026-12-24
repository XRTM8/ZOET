//! Security validation, SSRF/DNS-rebinding guards, allowlists, and HLS playlist rewriting.

use regex::Regex;
use std::{
    net::{IpAddr, Ipv4Addr, Ipv6Addr},
    sync::OnceLock,
};
use url::Url;

pub const CINEMANA_BASE: &str = "https://cinemana.shabakaty.com/api/android/";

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
            r"^(allVideoInfo|videoSeason|transcoddedFiles|relatedVideos)/id/[0-9]+(\?_=[0-9]{1,16})?$|^video_thumbnails/video_id/[0-9]+$",
        )
        .expect("Fixed regex")
    })
}

fn cinemana_catalog_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| {
        Regex::new(
            r"^video/V/2/itemsPerPage/[0-9]{1,3}/level/0/videoKind/[12]/sortParam/(desc|asc|r_desc|r_asc|views_desc|stars_desc)/pageNumber/[0-9]{1,4}$",
        )
        .expect("Fixed regex")
    })
}

fn cinemana_category_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| {
        Regex::new(
            r"^(mainCategories|subCategories)\?lang=(ar|en)$|^videosByCategory\?categoryID=[0-9]+&orderby=(desc|asc|r_desc|r_asc|views_desc|stars_desc|title_asc|title_desc)&videoKind=[12]&offset=[0-9]{1,6}&level=0$",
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
    RE.get_or_init(|| Regex::new(r#"URI="([^"]+)""#).expect("Fixed regex"))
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
    allowed_authority(url)
        && url.host_str().is_some_and(is_shabakaty_subdomain)
        && !url.path().to_ascii_lowercase().starts_with("/api/")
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
    let lower = path.to_ascii_lowercase();
    if lower.contains("%2f") || path.contains("..") || path.contains('#') {
        return false;
    }
    let allowed = cinemana_list_re().is_match(path)
        || cinemana_id_re().is_match(path)
        || cinemana_search_re().is_match(path)
        || cinemana_catalog_re().is_match(path)
        || cinemana_category_re().is_match(path)
        || cinemana_adv_search_re().is_match(path);
    let path_only = path.split('?').next().unwrap_or(path);
    allowed
        && Url::parse(&format!("{CINEMANA_BASE}{path}"))
            .map(|u| u.path() == format!("/api/android/{path_only}"))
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
    let is_documentation = segs[0] == 0x2001 && segs[1] == 0x0db8;
    let is_teredo = segs[0] == 0x2001 && segs[1] == 0x0000;
    let is_benchmark = segs[0] == 0x2001 && segs[1] == 0x0002 && segs[2] == 0x0000;
    let is_6to4 = segs[0] == 0x2002;
    let is_nat64 = (segs[0] == 0x0064 && segs[1] == 0xff9b && segs[2..6] == [0, 0, 0, 0])
        || (segs[0] == 0x0064 && segs[1] == 0xff9b && segs[2] == 0x0001);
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
        && !is_benchmark
        && !is_6to4
        && !is_nat64
        && !is_discard
        && !is_v4_compat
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
    let regex = hls_uri_re();
    text.lines()
        .map(|line| {
            let trimmed = line.trim();
            if trimmed.is_empty() {
                return Ok(line.to_owned());
            }
            if !trimmed.starts_with('#') {
                return proxy(trimmed);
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
