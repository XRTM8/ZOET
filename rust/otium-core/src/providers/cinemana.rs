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

pub fn search_keyword(value: &str) -> String {
    URL_SAFE_NO_PAD.encode(value.as_bytes())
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

pub fn artwork(item: &Value) -> String {
    first_text(
        item,
        &["imgObjUrl", "imgMediumThumbObjUrl", "imgThumbObjUrl"],
    )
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
    let mut obj = json!({
        "url": format!("cinemana:{}", text(item, "nb")),
        "title": primary_title,
        "ar_title": text(item, "ar_title"),
        "en_title": text(item, "en_title"),
        "other_title": text(item, "other_title"),
        "thumbnail": artwork(item),
        "artwork": artwork(item),
        "seriesTitle": primary_title,
        "source": "cinemana",
        "aliases": aliases,
        "edition": edition(item),
        "mediaType": if movie { "movie" } else { "series" },
        "type": if movie { "episode" } else { "series" },
        "year": text(item, "year"),
        "rating": text(item, "stars"),
        "seriesUrl": if movie { String::new() } else { format!("cinemana:{}", root_id(item)) }
    });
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

pub fn normalize_series_detail(info: &Value, season_data: &Value) -> Value {
    if !info.is_object() || text(info, "nb").is_empty() {
        return json!({ "error": "بيانات المسلسل غير متاحة", "isSuccess": false });
    }
    let mut result = card(info);
    result["poster"] = json!(artwork(info));
    result["story"] = json!(first_text(info, &["ar_content", "en_content"]));
    result["duration"] = json!(first_text(info, &["duration", "time"]));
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
            let season = first_text(item, &["season"]);
            ep["episodeNum"] = json!(num);
            ep["type"] = json!("episode");
            ep["edition"] = json!(series_edition);
            ep["season"] = json!(if season.is_empty() { "1" } else { &season });
            ep["seriesUrl"] = json!(&series_root);
            ep["title"] = json!(if num.is_empty() {
                title(item)
            } else {
                format!("الحلقة {num}")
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
    result["duration"] = json!(first_text(info, &["duration", "time"]));
    let is_movie = text(info, "kind") == "1"
        || text(info, "mediaType") == "movie"
        || text(info, "type") == "movie"
        || (text(info, "rootSeries") == "0" && text(info, "kind") != "2");
    result["type"] = json!("episode");
    result["mediaType"] = json!(if is_movie { "movie" } else { "series" });
    if is_movie {
        result["seriesUrl"] = json!("");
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
            let quality = first_text(file, &["resolution"]);
            let mut stream = json!({
                "quality": if quality.is_empty() { "تلقائي" } else { &quality },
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
        stream_quality_rank(&text(b, "quality")).cmp(&stream_quality_rank(&text(a, "quality")))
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
    result["episodeNum"] = json!(text(info, "episodeNummer"));
    result["season"] = json!(first_text(info, &["season"]));
    result["isSuccess"] = json!(true);
    if !is_movie {
        let ep_num = text(info, "episodeNummer");
        if !ep_num.is_empty() {
            result["title"] = json!(format!("{} · الحلقة {ep_num}", title(info)));
        }
    }
    Ok(result)
}
