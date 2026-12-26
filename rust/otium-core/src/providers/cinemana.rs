//! Cinemana provider adapter: URL construction, Base64URL search encoding, and response normalization.

use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine as _};
use serde_json::{json, Value};

pub fn text(value: &Value, key: &str) -> String {
    match &value[key] {
        Value::String(v) => v.clone(),
        Value::Number(v) => v.to_string(),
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
        .or_else(|| value["data"].as_array())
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
            out.push_str(&format!("{b:02X}"));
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
        .filter(|id| !id.is_empty() && id.bytes().all(|b| b.is_ascii_digit()))
}

pub fn root_id(item: &Value) -> String {
    let root = text(item, "rootSeries");
    if !root.is_empty() && root != "0" {
        root
    } else {
        text(item, "nb")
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
    if is_placeholder_image(trimmed) {
        return String::new();
    }
    if trimmed.starts_with("http://") || trimmed.starts_with("https://") {
        trimmed.to_owned()
    } else if trimmed.starts_with('/') {
        format!("https://cnth2.shabakaty.com{trimmed}")
    } else {
        format!("https://cnth2.shabakaty.com/{trimmed}")
    }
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
    match raw.trim() {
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
    let Some(arr) = raw.as_array() else {
        return vec![];
    };
    let mut ranges = Vec::new();
    for entry in arr {
        let start = text(entry, "start").parse::<f64>().unwrap_or(-1.0);
        let end = text(entry, "end").parse::<f64>().unwrap_or(-1.0);
        if start.is_finite() && end.is_finite() && start >= 0.0 && end > start + 1.0 {
            ranges.push(json!({ "start": start, "end": end }));
        }
    }
    ranges.sort_by(|a, b| {
        a["start"]
            .as_f64()
            .unwrap_or(0.0)
            .total_cmp(&b["start"].as_f64().unwrap_or(0.0))
    });
    ranges
}

pub fn format_quality_label(raw: &str) -> String {
    let h = stream_quality_rank(raw);
    match h {
        2160 => "4K".to_owned(),
        0 => {
            if raw.trim().is_empty() {
                "تلقائي".to_owned()
            } else {
                raw.trim().to_owned()
            }
        }
        _ => format!("{h}p"),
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
    if let Some(pos) = lower.find("tt") {
        let digits: String = lower[pos + 2..]
            .chars()
            .take_while(char::is_ascii_digit)
            .collect();
        if digits.len() >= 6 {
            return format!("tt{digits}");
        }
    }
    if lower.contains("myanimelist.net/anime/") {
        if let Some(pos) = lower.find("/anime/") {
            let digits: String = lower[pos + 7..]
                .chars()
                .take_while(char::is_ascii_digit)
                .collect();
            if !digits.is_empty() {
                return format!("mal:{digits}");
            }
        }
    }
    String::new()
}

pub fn extract_audio_lang(item: &Value) -> String {
    let langs = &item["videoLanguages"];
    if langs.is_object() {
        first_text(langs, &["en_title", "ar_title"])
    } else if let Some(s) = langs.as_str() {
        s.trim().to_owned()
    } else {
        String::new()
    }
}

pub fn card(item: &Value) -> Value {
    let movie = text(item, "kind") == "1"
        || text(item, "mediaType") == "movie"
        || text(item, "type") == "movie"
        || (text(item, "rootSeries") == "0" && text(item, "kind") != "2");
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
    let raw_year = text(item, "year");
    let year = raw_year
        .parse::<u32>()
        .ok()
        .filter(|&y| (1900..=2035).contains(&y))
        .map(|y| y.to_string())
        .unwrap_or_default();
    let mut obj = json!({
        "url": format!("cinemana:{}", text(item, "nb")),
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
        "rating": text(item, "stars"),
        "seriesUrl": if movie { String::new() } else { format!("cinemana:{}", root_id(item)) }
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
    let Ok(val) = trimmed.parse::<f64>() else {
        return trimmed.to_owned();
    };
    if !val.is_finite() || val <= 0.0 {
        return String::new();
    }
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
    let trimmed = out.trim();
    for suffix in [" مدبلج", " مترجم", " dubbed", " dub", " subbed", " sub"] {
        if let Some(stripped) = trimmed.strip_suffix(suffix) {
            return stripped.trim().to_owned();
        }
    }
    trimmed.to_owned()
}

pub fn normalize_series_detail(info: &Value, season_data: &Value) -> Value {
    if !info.is_object() || text(info, "nb").is_empty() {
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
    let mut episodes: Vec<Value> = rows(season_data)
        .iter()
        .map(|item| {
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
            ep
        })
        .collect();
    episodes.sort_by(|a, b| {
        let num = |v: &Value, k: &str| text(v, k).parse::<f64>().unwrap_or(0.0);
        num(a, "season")
            .total_cmp(&num(b, "season"))
            .then(num(a, "episodeNum").total_cmp(&num(b, "episodeNum")))
    });
    result["episodes"] = json!(episodes);
    result["isSuccess"] = json!(true);
    result
}

fn stream_quality_rank(quality: &str) -> u32 {
    let lower = quality.to_ascii_lowercase();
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
    lower
        .split(|c: char| !c.is_ascii_digit())
        .find_map(|s| s.parse::<u32>().ok())
        .unwrap_or(0)
}

fn subtitle_lang_rank(lang: &str) -> u8 {
    match lang.to_ascii_lowercase().as_str() {
        "ar" | "ara" => 0,
        "en" | "eng" => 1,
        _ => 2,
    }
}

pub fn normalize_episode_detail(info: &Value, files_data: &Value) -> Result<Value, String> {
    if !info.is_object() || text(info, "nb").is_empty() {
        return Err("بيانات العمل غير متاحة".to_owned());
    }
    let mut result = card(info);
    result["poster"] = json!(artwork(info));
    result["story"] = json!(first_text(info, &["ar_content", "en_content"]));
    result["duration"] = json!(format_duration(&first_text(info, &["duration", "time"])));
    let is_movie = text(info, "kind") == "1"
        || text(info, "mediaType") == "movie"
        || text(info, "type") == "movie"
        || (text(info, "rootSeries") == "0" && text(info, "kind") != "2");
    result["type"] = json!(if is_movie { "movie" } else { "episode" });
    result["mediaType"] = json!(if is_movie { "movie" } else { "series" });
    if is_movie {
        result["seriesUrl"] = json!("");
    }
    let intros = parse_intro_ranges(&info["introSkipping"]);
    if !intros.is_empty() {
        result["introRanges"] = json!(intros);
    }
    let mut seen_streams = std::collections::HashSet::new();
    let mut streams: Vec<Value> = rows(files_data)
        .iter()
        .filter_map(|file| {
            let container = text(file, "container").to_lowercase();
            let url = text(file, "videoUrl");
            if crate::security::safe_media(&url).is_none()
                || !["mp4", "m3u8", "hls"].contains(&container.as_str())
                || !seen_streams.insert(url.clone())
            {
                return None;
            }
            let raw_q = first_text(file, &["resolution"]);
            let label = format_quality_label(&raw_q);
            let height = stream_quality_rank(&raw_q);
            let mut stream = json!({
                "quality": label,
                "height": height,
                "url": url,
                "provider": "cinemana"
            });
            if container == "m3u8" || container == "hls" {
                stream["type"] = json!("hls");
            }
            Some(stream)
        })
        .collect();
    streams.sort_by(|a, b| {
        let ha = a["height"].as_u64().unwrap_or(0);
        let hb = b["height"].as_u64().unwrap_or(0);
        hb.cmp(&ha)
    });
    if streams.is_empty() {
        return Err("روابط سينمانا غير متاحة على شبكتك".to_owned());
    }
    let mut seen_subs = std::collections::HashSet::new();
    let mut subtitles: Vec<Value> = rows(&info["translations"])
        .iter()
        .filter_map(|track| {
            let url = text(track, "file");
            if text(track, "extention").to_lowercase() != "vtt"
                || crate::security::safe_subtitle(&url).is_none()
                || !seen_subs.insert(url.clone())
            {
                return None;
            }
            let lang = text(track, "type");
            let label = match lang.as_str() {
                "ar" => "العربية".to_owned(),
                "en" => "English".to_owned(),
                _ => text(track, "name"),
            };
            Some(json!({ "url": url, "lang": lang, "label": label }))
        })
        .collect();
    subtitles.sort_by_key(|sub| subtitle_lang_rank(&text(sub, "lang")));
    result["directStreams"] = json!(streams);
    result["servers"] = json!([]);
    result["subtitles"] = json!(subtitles);
    if is_movie {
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
