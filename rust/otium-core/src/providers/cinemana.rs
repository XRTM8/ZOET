//! Cinemana provider adapter: URL construction, Base64URL search encoding, and response normalization.

use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine as _};
use serde_json::{json, Value};
use std::collections::HashSet;
use url::Url;

const HEX_UPPER: &[u8; 16] = b"0123456789ABCDEF";
const MAX_INTRO_SECS: f64 = 86_400.0;
const MAX_DURATION_SECS: f64 = 360_000.0;

pub fn text(value: &Value, key: &str) -> String {
    match value.get(key) {
        Some(Value::String(v)) => v.trim().to_owned(),
        Some(Value::Number(v)) => v.to_string(),
        _ => String::new(),
    }
}

pub fn first_text(value: &Value, keys: &[&str]) -> String {
    keys.iter()
        .map(|key| text(value, key))
        .find(|v| !v.is_empty())
        .unwrap_or_default()
}

pub fn rows(value: &Value) -> Vec<Value> {
    value
        .as_array()
        .or_else(|| value.get("data").and_then(Value::as_array))
        .cloned()
        .unwrap_or_default()
}

fn percent_encode_component(input: &str) -> String {
    let mut out = String::with_capacity(input.len() * 2);
    for b in input.bytes() {
        if b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.' | b'~') {
            out.push(b as char);
        } else {
            out.push('%');
            out.push(HEX_UPPER[(b >> 4) as usize] as char);
            out.push(HEX_UPPER[(b & 0x0f) as usize] as char);
        }
    }
    out
}

pub fn search_keyword(value: &str) -> String {
    let pct = percent_encode_component(value.trim());
    URL_SAFE_NO_PAD.encode(pct.as_bytes())
}

pub fn parse_id(raw: &str) -> Option<&str> {
    raw.trim()
        .strip_prefix("cinemana:")
        .filter(|id| is_valid_numeric_id(id))
}

pub fn is_valid_numeric_id(raw: &str) -> bool {
    !raw.is_empty()
        && raw.len() <= 20
        && raw.bytes().all(|b| b.is_ascii_digit())
        && raw.bytes().any(|b| b != b'0')
}

pub fn is_movie(item: &Value) -> bool {
    text(item, "kind") == "1"
        || text(item, "mediaType").eq_ignore_ascii_case("movie")
        || text(item, "type").eq_ignore_ascii_case("movie")
        || (text(item, "rootSeries") == "0" && text(item, "kind") != "2")
}

pub fn root_id(item: &Value) -> String {
    let root = text(item, "rootSeries");
    if is_valid_numeric_id(&root) {
        root
    } else {
        let nb = text(item, "nb");
        if is_valid_numeric_id(&nb) {
            nb
        } else {
            String::new()
        }
    }
}

pub fn is_placeholder_image(url: &str) -> bool {
    let lower = url.to_ascii_lowercase();
    lower.is_empty()
        || lower.contains("loading.gif")
        || lower.contains("not_available.jpg")
        || lower.contains("defaultimages/")
}

pub fn clean_image_url(raw: &str) -> String {
    let trimmed = raw.trim();
    if is_placeholder_image(trimmed) || trimmed.bytes().any(|b| b < 0x20 || b == 0x7f) {
        return String::new();
    }
    let candidate = if let Some(rest) = trimmed.strip_prefix("//") {
        format!("https://{rest}")
    } else if trimmed.starts_with("http://") || trimmed.starts_with("https://") {
        trimmed.to_owned()
    } else if trimmed.starts_with('/') {
        format!("https://cnth2.shabakaty.com{trimmed}")
    } else if let Some((scheme, _)) = trimmed.split_once(':') {
        if scheme.chars().all(|c| c.is_ascii_alphanumeric() || c == '+' || c == '-' || c == '.') {
            // Reject javascript:, data:, file:, ftp:, etc.
            return String::new();
        }
        format!("https://cnth2.shabakaty.com/{}", trimmed.trim_start_matches("./"))
    } else {
        format!("https://cnth2.shabakaty.com/{}", trimmed.trim_start_matches("./"))
    };
    let Ok(mut parsed) = Url::parse(&candidate) else {
        return String::new();
    };
    if !matches!(parsed.scheme(), "http" | "https")
        || parsed.host_str().is_none()
        || !parsed.username().is_empty()
        || parsed.password().is_some()
    {
        return String::new();
    }
    if parsed.scheme() == "http"
        && parsed
            .host_str()
            .is_some_and(|h| h == "shabakaty.com" || h.ends_with(".shabakaty.com"))
    {
        let _ = parsed.set_scheme("https");
    }
    parsed.to_string()
}

pub fn artwork(item: &Value) -> String {
    for key in ["imgObjUrl", "imgMediumThumbObjUrl", "imgThumbObjUrl"] {
        let val = clean_image_url(&text(item, key));
        if !val.is_empty() {
            return val;
        }
    }
    String::new()
}

pub fn card_artwork(item: &Value) -> String {
    for key in ["imgMediumThumbObjUrl", "imgObjUrl", "imgThumbObjUrl"] {
        let val = clean_image_url(&text(item, key));
        if !val.is_empty() {
            return val;
        }
    }
    String::new()
}

pub fn normalize_sort_code(raw: &str, for_category: bool) -> &'static str {
    match raw.trim().to_ascii_lowercase().as_str() {
        "desc" | "latest" | "default" => "desc",
        "asc" => "asc",
        "r_desc" | "year_desc" | "year" => "r_desc",
        "r_asc" => "r_asc",
        "views_desc" | "views" | "popular" => "views_desc",
        "stars_desc" | "rating" | "rating_desc" => "stars_desc",
        "title_asc" if for_category => "title_asc",
        "title_desc" if for_category => "title_desc",
        _ => "desc",
    }
}

pub fn episode_flag_label(ep_num: &str, flag: &str) -> String {
    let trimmed = ep_num.trim();
    if trimmed.is_empty() || trimmed == "0" {
        return String::new();
    }
    let Ok(n) = trimmed.parse::<u32>() else {
        return format!("الحلقة {trimmed}");
    };
    match flag.trim() {
        "1000" => format!("الحلقة {n} (الأخيرة)"),
        "0001" => format!("الحلقة {}", n.saturating_sub(1).max(1)),
        "1001" => format!("الحلقة {} (الأخيرة)", n.saturating_sub(1).max(1)),
        "0010" => format!("الحلقة {n} و {}", n + 1),
        "0020" | "0100" => format!("الحلقة {n} - {}", n + 2),
        _ => format!("الحلقة {n}"),
    }
}

pub fn parse_intro_ranges(raw: &Value) -> Vec<Value> {
    parse_intro_ranges_bounded(raw, None)
}

pub fn parse_intro_ranges_bounded(raw: &Value, duration_secs: Option<f64>) -> Vec<Value> {
    let entries: Vec<&Value> = if let Some(arr) = raw.as_array() {
        arr.iter().collect()
    } else if raw.is_object() {
        vec![raw]
    } else {
        return vec![];
    };
    let max_end = duration_secs
        .filter(|d| d.is_finite() && *d >= 60.0 && *d <= MAX_DURATION_SECS)
        .unwrap_or(MAX_INTRO_SECS);
    let mut parsed: Vec<(f64, f64)> = Vec::new();
    for entry in entries {
        if !entry.is_object() {
            continue;
        }
        let start = text(entry, "start").parse::<f64>().unwrap_or(-1.0);
        let end = text(entry, "end").parse::<f64>().unwrap_or(-1.0);
        if !start.is_finite() || !end.is_finite() || start < 0.0 || start >= max_end {
            continue;
        }
        let clamped_end = end.min(max_end);
        if clamped_end > start + 1.0 {
            parsed.push((start, clamped_end));
        }
    }
    parsed.sort_by(|a, b| a.0.total_cmp(&b.0).then(a.1.total_cmp(&b.1)));
    let mut merged: Vec<(f64, f64)> = Vec::with_capacity(parsed.len());
    for (start, end) in parsed {
        if let Some(last) = merged.last_mut() {
            if start <= last.1 + 0.5 {
                if end > last.1 {
                    last.1 = end;
                }
                continue;
            }
        }
        merged.push((start, end));
    }
    merged
        .into_iter()
        .map(|(start, end)| json!({ "start": start, "end": end }))
        .collect()
}

pub fn is_hdr_hint(raw: &str) -> bool {
    let lower = raw.to_ascii_lowercase();
    lower.contains("hdr") || lower.contains("dolby vision") || lower.contains("dovi")
        || lower
            .split(|c: char| !c.is_ascii_alphanumeric())
            .any(|tok| tok == "dv")
}

pub fn format_quality_label(raw: &str) -> String {
    format_quality_label_with_hdr(raw, is_hdr_hint(raw))
}

fn format_quality_label_with_hdr(raw: &str, hdr: bool) -> String {
    let h = stream_quality_rank(raw);
    let base = match h {
        4320 => "8K".to_owned(),
        2160 => "4K".to_owned(),
        0 => {
            if raw.trim().is_empty() {
                "تلقائي".to_owned()
            } else {
                raw.trim().to_owned()
            }
        }
        _ => format!("{h}p"),
    };
    if hdr && h > 0 && !base.to_ascii_lowercase().contains("hdr") {
        format!("{base} HDR")
    } else {
        base
    }
}

pub fn title(item: &Value) -> String {
    let name = first_text(item, &["ar_title", "en_title", "other_title"]);
    if name.is_empty() {
        "بدون عنوان".to_owned()
    } else {
        name
    }
}

pub fn edition(item: &Value) -> &'static str {
    if item["edition"] == "dubbed" {
        return "dubbed";
    }
    if item["edition"] == "original" {
        return "original";
    }
    let mut descriptions = [
        "title",
        "seriesTitle",
        "ar_title",
        "en_title",
        "other_title",
    ]
    .iter()
    .map(|k| text(item, k))
    .collect::<Vec<_>>();
    if let Some(aliases) = item["aliases"].as_array() {
        descriptions.extend(aliases.iter().filter_map(Value::as_str).map(str::to_owned));
    }
    let is_dubbed = descriptions.iter().any(|desc| {
        let lower = desc.to_lowercase();
        lower.contains("مدبلج")
            || lower.contains("مدبلجه")
            || lower.contains("دبلجة")
            || lower.contains("دبلجه")
            || lower.contains("الدبلجة")
            || lower.contains("بالدبلجة")
            || lower
                .split(|c: char| !c.is_alphanumeric())
                .any(|w| w == "dubbed" || w == "dub")
    });
    if is_dubbed {
        "dubbed"
    } else {
        "original"
    }
}

pub fn extract_genres(item: &Value) -> Vec<String> {
    let mut genres = Vec::new();
    if let Some(cats) = item["categories"].as_array() {
        for cat in cats {
            let name = if let Some(s) = cat.as_str() {
                s.trim().to_owned()
            } else {
                first_text(cat, &["ar_title", "en_title", "name", "title"])
            };
            if !name.is_empty() && !genres.contains(&name) {
                genres.push(name);
            }
        }
    }
    genres
}

pub fn extract_actors(item: &Value) -> Vec<String> {
    let mut actors = Vec::new();
    if let Some(arr) = item["actors"].as_array() {
        for actor in arr.iter().take(12) {
            let name = if let Some(s) = actor.as_str() {
                s.trim().to_owned()
            } else {
                first_text(actor, &["name", "ar_name", "en_name", "title"])
            };
            if !name.is_empty() && !actors.contains(&name) {
                actors.push(name);
            }
        }
    }
    actors
}

pub fn extract_imdb_id(raw: &str) -> String {
    let lower = raw.to_ascii_lowercase();
    let bytes = lower.as_bytes();
    let mut search_from = 0usize;
    while let Some(rel) = lower[search_from..].find("tt") {
        let pos = search_from + rel;
        let boundary_before = pos == 0 || !bytes[pos - 1].is_ascii_alphanumeric();
        if boundary_before {
            let digits: String = lower[pos + 2..]
                .chars()
                .take_while(char::is_ascii_digit)
                .collect();
            let after = pos + 2 + digits.len();
            let boundary_after = after >= bytes.len() || !bytes[after].is_ascii_alphanumeric();
            if (6..=10).contains(&digits.len()) && boundary_after {
                return format!("tt{digits}");
            }
        }
        search_from = pos + 2;
    }
    if let Some(pos) = lower.find("myanimelist.net/anime/") {
        let digits: String = lower[pos + 22..]
            .chars()
            .take_while(char::is_ascii_digit)
            .collect();
        if (1..=10).contains(&digits.len()) {
            return format!("mal:{digits}");
        }
    }
    String::new()
}

pub fn extract_audio_lang(item: &Value) -> String {
    let Some(langs) = item.get("videoLanguages") else {
        return String::new();
    };
    if langs.is_object() {
        first_text(langs, &["en_title", "ar_title"])
    } else if let Some(s) = langs.as_str() {
        s.trim().to_owned()
    } else if let Some(arr) = langs.as_array() {
        arr.iter()
            .find_map(|entry| {
                if let Some(s) = entry.as_str() {
                    let t = s.trim();
                    (!t.is_empty()).then(|| t.to_owned())
                } else if entry.is_object() {
                    let t = first_text(entry, &["en_title", "ar_title"]);
                    (!t.is_empty()).then_some(t)
                } else {
                    None
                }
            })
            .unwrap_or_default()
    } else {
        String::new()
    }
}

fn normalize_year(raw: &str) -> String {
    let trimmed = raw.trim();
    if let Ok(y) = trimmed.parse::<u32>() {
        if (1900..=2035).contains(&y) {
            return y.to_string();
        }
        return String::new();
    }
    if trimmed.len() >= 4 && trimmed.bytes().take(4).all(|b| b.is_ascii_digit()) {
        let sep = trimmed.as_bytes().get(4).copied();
        if matches!(sep, Some(b'-' | b'/' | b' ')) {
            if let Ok(y) = trimmed[..4].parse::<u32>() {
                if (1900..=2035).contains(&y) {
                    return y.to_string();
                }
            }
        }
    }
    String::new()
}

fn normalize_rating(raw: &str) -> String {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return String::new();
    }
    match trimmed.parse::<f64>() {
        Ok(val) if val.is_finite() && val > 0.0 && val <= 10.0 => trimmed.to_owned(),
        Ok(_) => String::new(),
        Err(_) => String::new(),
    }
}

pub fn card(item: &Value) -> Value {
    let movie = is_movie(item);
    let nb = text(item, "nb");
    let valid_nb = is_valid_numeric_id(&nb);
    let primary_title = title(item);
    let mut aliases: Vec<String> = Vec::new();
    for key in ["ar_title", "en_title", "other_title"] {
        let val = text(item, key);
        if !val.is_empty() && val != primary_title && !aliases.contains(&val) {
            aliases.push(val);
        }
    }
    let genres = extract_genres(item);
    let imdb_id = extract_imdb_id(&first_text(item, &["imdbUrlRef", "imdbUrl", "imdbId"]));
    let audio_lang = extract_audio_lang(item);
    let year = normalize_year(&text(item, "year"));
    let rating = normalize_rating(&text(item, "stars"));
    let root = root_id(item);
    let mut obj = json!({
        "url": if valid_nb { format!("cinemana:{nb}") } else { String::new() },
        "title": primary_title,
        "ar_title": text(item, "ar_title"),
        "en_title": text(item, "en_title"),
        "other_title": text(item, "other_title"),
        "thumbnail": card_artwork(item),
        "artwork": artwork(item),
        "seriesTitle": primary_title,
        "source": "cinemana",
        "aliases": aliases,
        "edition": edition(item),
        "mediaType": if movie { "movie" } else { "series" },
        "type": if movie { "movie" } else { "series" },
        "year": year,
        "rating": rating,
        "seriesUrl": if movie || root.is_empty() { String::new() } else { format!("cinemana:{root}") }
    });
    if !imdb_id.is_empty() {
        obj["imdbId"] = json!(imdb_id);
    }
    if !audio_lang.is_empty() {
        obj["audioLang"] = json!(audio_lang);
    }
    if !genres.is_empty() {
        obj["genres"] = json!(genres);
    }
    obj
}

pub fn paginated(items: Vec<Value>, page: u32, key: &str, size: usize) -> Value {
    let has_next = items.len() >= size;
    let mut result = json!({
        "page": page,
        "hasNext": has_next,
        "nextPage": if has_next { Some(page + 1) } else { None },
        "isSuccess": true
    });
    result[key] = Value::Array(items);
    result
}

pub fn parse_duration_secs(raw: &str) -> Option<f64> {
    let trimmed = raw.trim();
    if trimmed.is_empty() || trimmed == "0" {
        return None;
    }
    let val = trimmed.parse::<f64>().ok()?;
    if val.is_finite() && val > 0.0 && val <= MAX_DURATION_SECS {
        Some(val)
    } else {
        None
    }
}

pub fn format_duration(raw: &str) -> String {
    let trimmed = raw.trim();
    if trimmed.is_empty() || trimmed == "0" {
        return String::new();
    }
    if trimmed.contains(':')
        || trimmed.contains('س')
        || trimmed.contains('د')
        || trimmed.contains('m')
        || trimmed.contains('h')
    {
        return trimmed.to_owned();
    }
    let Some(val) = parse_duration_secs(trimmed) else {
        return if trimmed.parse::<f64>().is_ok() {
            String::new()
        } else {
            trimmed.to_owned()
        };
    };
    let total_secs = val.round() as u64;
    if total_secs < 60 {
        return String::new();
    }
    let total_mins = total_secs / 60;
    let hours = total_mins / 60;
    let mins = total_mins % 60;
    match (hours, mins) {
        (0, m) => format!("\u{2067}{m} د\u{2069}"),
        (h, 0) => format!("\u{2067}{h} س\u{2069}"),
        (h, m) => format!("\u{2067}{h} س {m} د\u{2069}"),
    }
}

pub fn extract_category_ids(item: &Value) -> Vec<String> {
    let mut ids = Vec::new();
    if let Some(cats) = item["categories"].as_array() {
        for cat in cats {
            let id = first_text(cat, &["nb", "id", "categoryID"]);
            if !id.is_empty() && id != "0" && !ids.contains(&id) {
                ids.push(id);
            }
        }
    }
    ids
}

pub fn dedupe_key_title(title: &str) -> String {
    let lower = title.to_lowercase();
    let mut out = String::with_capacity(lower.len());
    for ch in lower.chars() {
        let mapped = match ch {
            'أ' | 'إ' | 'آ' | 'ٱ' => 'ا',
            'ى' => 'ي',
            'ة' => 'ه',
            'ؤ' => 'و',
            'ئ' => 'ي',
            '\u{064b}'..='\u{065f}' | '\u{0670}' | '\u{0640}' => continue,
            c if c.is_alphanumeric() => c,
            _ => ' ',
        };
        if mapped == ' ' {
            if !out.ends_with(' ') && !out.is_empty() {
                out.push(' ');
            }
        } else {
            out.push(mapped);
        }
    }
    let mut trimmed = out.trim();
    loop {
        let mut stripped_any = false;
        for suffix in [
            " المدبلج",
            " المترجم",
            " مدبلجه",
            " مترجمه",
            " مدبلج",
            " مترجم",
            " dubbed",
            " subbed",
            " dub",
            " sub",
        ] {
            if let Some(stripped) = trimmed.strip_suffix(suffix) {
                trimmed = stripped.trim();
                stripped_any = true;
                break;
            }
        }
        if !stripped_any {
            break;
        }
    }
    trimmed.to_owned()
}

pub fn normalize_series_detail(info: &Value, season_data: &Value) -> Value {
    let nb = text(info, "nb");
    if !info.is_object() || !is_valid_numeric_id(&nb) {
        return json!({ "error": "بيانات المسلسل غير متاحة", "isSuccess": false });
    }
    let mut result = card(info);
    result["poster"] = json!(artwork(info));
    result["story"] = json!(first_text(info, &["ar_content", "en_content"]));
    result["duration"] = json!(format_duration(&first_text(info, &["duration", "time"])));
    let actors = extract_actors(info);
    if !actors.is_empty() {
        result["actors"] = json!(actors);
    }
    let series_edition = edition(info);
    let series_root = format!("cinemana:{}", root_id(info));
    let mut seen_eps = HashSet::new();
    let mut episodes: Vec<Value> = rows(season_data)
        .iter()
        .filter_map(|item| {
            let ep_nb = text(item, "nb");
            if !is_valid_numeric_id(&ep_nb) {
                return None;
            }
            let ep_url = format!("cinemana:{ep_nb}");
            if !seen_eps.insert(ep_url) {
                return None;
            }
            let mut ep = card(item);
            let num = text(item, "episodeNummer");
            let flag = text(item, "episode_flag");
            let season = first_text(item, &["season"]);
            let label = episode_flag_label(&num, &flag);
            ep["episodeNum"] = json!(if num == "0" { String::new() } else { num.clone() });
            ep["episodeFlag"] = json!(flag);
            ep["type"] = json!("episode");
            ep["mediaType"] = json!("series");
            ep["edition"] = json!(series_edition);
            ep["season"] = json!(if season.is_empty() || season == "0" { "1" } else { &season });
            ep["seriesUrl"] = json!(&series_root);
            ep["title"] = json!(if label.is_empty() {
                title(item)
            } else {
                label
            });
            Some(ep)
        })
        .collect();
    episodes.sort_by(|a, b| {
        let num = |v: &Value, k: &str| {
            text(v, k)
                .parse::<f64>()
                .ok()
                .filter(|n| n.is_finite() && *n >= 0.0)
                .unwrap_or(0.0)
        };
        let id_num = |v: &Value| {
            parse_id(&text(v, "url"))
                .and_then(|s| s.parse::<u64>().ok())
                .unwrap_or(u64::MAX)
        };
        num(a, "season")
            .total_cmp(&num(b, "season"))
            .then(num(a, "episodeNum").total_cmp(&num(b, "episodeNum")))
            .then(id_num(a).cmp(&id_num(b)))
    });
    result["episodes"] = json!(episodes);
    result["isSuccess"] = json!(true);
    result
}

fn stream_quality_rank(quality: &str) -> u32 {
    let lower = quality.to_ascii_lowercase();
    if lower.contains("8k") || lower.contains("4320") {
        return 4320;
    }
    if lower.contains("4k") || lower.contains("uhd") || lower.contains("2160") {
        return 2160;
    }
    if lower.contains("2k") || lower.contains("qhd") || lower.contains("1440") {
        return 1440;
    }
    if lower.contains("fhd") || lower.contains("1080") {
        return 1080;
    }
    if lower.contains("720") {
        return 720;
    }
    let mut best = 0u32;
    let mut prev_tok = "";
    for tok in lower.split(|c: char| !c.is_ascii_alphanumeric()) {
        if tok.is_empty() {
            continue;
        }
        let digits = tok.strip_suffix('p').unwrap_or(tok);
        let is_codec = matches!(
            tok,
            "h264" | "x264" | "h265" | "x265" | "av1" | "vp9" | "vp8" | "aac" | "ac3" | "mp4" | "m3u8" | "hdr10"
        ) || (matches!(prev_tok, "h" | "x" | "hevc" | "av" | "vp")
            && matches!(digits, "264" | "265" | "1" | "8" | "9"));
        if !is_codec && !digits.is_empty() && digits.bytes().all(|b| b.is_ascii_digit()) {
            if let Ok(n) = digits.parse::<u32>() {
                if (144..=4320).contains(&n) && n > best {
                    best = n;
                }
            }
        }
        prev_tok = tok;
    }
    best
}

fn extract_bitrate(file: &Value) -> u64 {
    for key in ["bitrate", "bandwidth", "bitRate"] {
        let raw = text(file, key);
        if let Ok(v) = raw.parse::<u64>() {
            if v > 0 {
                return v;
            }
        }
    }
    0
}

fn subtitle_lang_rank(lang: &str) -> u8 {
    match lang.to_ascii_lowercase().as_str() {
        "ar" | "ara" | "arabic" => 0,
        "en" | "eng" | "english" => 1,
        _ => 2,
    }
}

fn normalize_subtitle_lang(raw: &str) -> (String, String) {
    let lower = raw.trim().to_ascii_lowercase();
    match lower.as_str() {
        "ar" | "ara" | "arabic" => ("ar".to_owned(), "العربية".to_owned()),
        "en" | "eng" | "english" => ("en".to_owned(), "English".to_owned()),
        _ => (lower, String::new()),
    }
}

pub fn normalize_episode_detail(info: &Value, files_data: &Value) -> Result<Value, String> {
    let nb = text(info, "nb");
    if !info.is_object() || !is_valid_numeric_id(&nb) {
        return Err("بيانات العمل غير متاحة".to_owned());
    }
    let mut result = card(info);
    let raw_duration = first_text(info, &["duration", "time"]);
    let duration_secs = parse_duration_secs(&raw_duration);
    result["poster"] = json!(artwork(info));
    result["story"] = json!(first_text(info, &["ar_content", "en_content"]));
    result["duration"] = json!(format_duration(&raw_duration));
    let is_movie_item = is_movie(info);
    result["type"] = json!(if is_movie_item { "movie" } else { "episode" });
    result["mediaType"] = json!(if is_movie_item { "movie" } else { "series" });
    if is_movie_item {
        result["seriesUrl"] = json!("");
    }
    let intros = parse_intro_ranges_bounded(&info["introSkipping"], duration_secs);
    if !intros.is_empty() {
        result["introRanges"] = json!(intros);
    }
    let mut seen_streams = HashSet::new();
    let mut streams: Vec<Value> = rows(files_data)
        .iter()
        .filter_map(|file| {
            let container = text(file, "container").to_ascii_lowercase();
            let raw_url = text(file, "videoUrl");
            let parsed_url = crate::security::safe_media(&raw_url)?;
            let url_path_lower = parsed_url.path().to_ascii_lowercase();
            let is_hls = container == "m3u8"
                || container == "hls"
                || url_path_lower.ends_with(".m3u8");
            let is_mp4 = container == "mp4" || url_path_lower.ends_with(".mp4");
            if !is_hls && !is_mp4 {
                return None;
            }
            let normalized_url = parsed_url.as_str().to_owned();
            if !seen_streams.insert(normalized_url.clone()) {
                return None;
            }
            let raw_q = first_text(file, &["resolution", "name"]);
            let hdr_bool = file
                .get("hdr")
                .and_then(Value::as_bool)
                .unwrap_or(false)
                || is_hdr_hint(&raw_q)
                || is_hdr_hint(&first_text(file, &["dynamicRange", "colorSpace"]))
                || is_hdr_hint(&url_path_lower);
            let label = format_quality_label_with_hdr(&raw_q, hdr_bool);
            let height = stream_quality_rank(&raw_q);
            let bitrate = extract_bitrate(file);
            let mut stream = json!({
                "quality": label,
                "height": height,
                "url": normalized_url,
                "provider": "cinemana"
            });
            if hdr_bool {
                stream["hdr"] = json!(true);
            }
            if bitrate > 0 {
                stream["bitrate"] = json!(bitrate);
            }
            if is_hls {
                stream["type"] = json!("hls");
            }
            Some(stream)
        })
        .collect();
    streams.sort_by(|a, b| {
        let ha = a.get("height").and_then(Value::as_u64).unwrap_or(0);
        let hb = b.get("height").and_then(Value::as_u64).unwrap_or(0);
        let hdr_a = a.get("hdr").and_then(Value::as_bool).unwrap_or(false);
        let hdr_b = b.get("hdr").and_then(Value::as_bool).unwrap_or(false);
        let ba = a.get("bitrate").and_then(Value::as_u64).unwrap_or(0);
        let bb = b.get("bitrate").and_then(Value::as_u64).unwrap_or(0);
        let ua = a.get("url").and_then(Value::as_str).unwrap_or("");
        let ub = b.get("url").and_then(Value::as_str).unwrap_or("");
        hb.cmp(&ha)
            .then(hdr_b.cmp(&hdr_a))
            .then(bb.cmp(&ba))
            .then(ua.cmp(ub))
    });
    if streams.is_empty() {
        return Err("روابط سينمانا غير متاحة على شبكتك".to_owned());
    }
    let mut seen_subs = HashSet::new();
    let mut subtitles: Vec<Value> = rows(&info["translations"])
        .iter()
        .filter_map(|track| {
            let raw_url = text(track, "file");
            let parsed_url = crate::security::safe_subtitle(&raw_url)?;
            let ext = first_text(track, &["extention", "extension"]).to_ascii_lowercase();
            let path_is_vtt = parsed_url.path().to_ascii_lowercase().ends_with(".vtt");
            if ext != "vtt" && !(ext.is_empty() && path_is_vtt) {
                return None;
            }
            let normalized_url = parsed_url.as_str().to_owned();
            if !seen_subs.insert(normalized_url.clone()) {
                return None;
            }
            let raw_lang = text(track, "type");
            let (lang, default_label) = normalize_subtitle_lang(&raw_lang);
            let label = if !default_label.is_empty() {
                default_label
            } else {
                let name = text(track, "name");
                if !name.is_empty() {
                    name
                } else {
                    lang.clone()
                }
            };
            Some(json!({ "url": normalized_url, "lang": lang, "label": label }))
        })
        .collect();
    subtitles.sort_by(|a, b| {
        subtitle_lang_rank(&text(a, "lang"))
            .cmp(&subtitle_lang_rank(&text(b, "lang")))
            .then(text(a, "label").cmp(&text(b, "label")))
            .then(text(a, "url").cmp(&text(b, "url")))
    });
    result["directStreams"] = json!(streams);
    result["servers"] = json!([]);
    result["subtitles"] = json!(subtitles);
    if is_movie_item {
        result["episodeNum"] = json!("");
        result["season"] = json!("");
        result["title"] = json!(title(info));
    } else {
        let ep_num = text(info, "episodeNummer");
        let ep_flag = text(info, "episode_flag");
        let label = episode_flag_label(&ep_num, &ep_flag);
        result["episodeNum"] = json!(if ep_num == "0" { String::new() } else { ep_num });
        result["episodeFlag"] = json!(ep_flag);
        result["season"] = json!(first_text(info, &["season"]));
        if !label.is_empty() {
            result["title"] = json!(format!("{} · {label}", title(info)));
        }
    }
    result["isSuccess"] = json!(true);
    Ok(result)
}
