use crate::{
    engine::{Engine, Entry, StreamBody},
    providers::cinemana,
    runtime,
    security::{is_public_ip, rewrite_playlist, safe_media, safe_subtitle, valid_cinemana_path},
};
use serde_json::json;
use std::{
    io::Cursor,
    net::IpAddr,
    time::{Duration, Instant},
};
use url::Url;

#[test]
fn proxy_restricts_authority_and_hosts_to_shabakaty_https() {
    for url in [
        "https://cdn.shabakaty.com/master.m3u8",
        "https://cnth2.shabakaty.com/video/720.mp4",
        "https://shabakaty.com/stream.m3u8",
    ] {
        assert!(safe_media(url).is_some(), "{url}");
    }
    for url in [
        "http://cdn.shabakaty.com/x.mp4",
        "https://shabakaty.com.attacker.test/x",
        "https://localhost/x",
        "https://127.0.0.1/x",
        "https://name@cdn.shabakaty.com/x",
        "https://cdn.shabakaty.com:8443/x",
        "https://vd196.okcdn.ru/v.m3u8",
    ] {
        assert!(safe_media(url).is_none(), "{url}");
    }
}

#[test]
fn rejects_loopback_private_cgnat_and_ula_ips() {
    for bad in [
        "127.0.0.1",
        "10.0.0.5",
        "172.16.0.1",
        "192.168.1.1",
        "169.254.169.254",
        "100.64.0.1",
        "0.0.0.0",
        "::1",
        "fc00::1",
        "fe80::1",
        "::ffff:127.0.0.1",
    ] {
        let ip: IpAddr = bad.parse().unwrap();
        assert!(!is_public_ip(ip), "{bad} must be rejected");
    }
    for good in ["8.8.8.8", "1.1.1.1", "185.60.216.35", "2606:4700:4700::1111"] {
        let ip: IpAddr = good.parse().unwrap();
        assert!(is_public_ip(ip), "{good} must be allowed");
    }
}

#[test]
fn playlist_rewrites_children_segments_and_encryption_keys() {
    let result = rewrite_playlist(
        "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"../key.bin\"\nsegment.ts\nhttps://cnth3.shabakaty.com/child.m3u8",
        &Url::parse("https://cdn.shabakaty.com/path/master.m3u8").unwrap(),
    )
    .unwrap();
    assert!(result.contains("URI=\"/api/media?url=https%3A%2F%2Fcdn.shabakaty.com%2Fkey.bin\""));
    assert!(result.contains("%2Fpath%2Fsegment.ts"));
    assert!(result.contains("cnth3.shabakaty.com"));
    assert!(rewrite_playlist(
        "#EXTM3U\nhttps://attacker.test/a.ts",
        &Url::parse("https://cdn.shabakaty.com/a.m3u8").unwrap()
    )
    .is_err());
}

#[test]
fn catalogue_and_search_paths_are_strictly_validated() {
    for path in [
        "latestSeries/level/0/itemsPerPage/24/page/12/",
        "latestMovies/level/0/itemsPerPage/24/page/0/",
        "video/V/2/itemsPerPage/20/video_title_search/test/itemsPerPage/12/pageNumber/13/level/0",
        "allVideoInfo/id/123",
        "videoSeason/id/456",
        "transcoddedFiles/id/789",
    ] {
        assert!(valid_cinemana_path(path), "{path}");
    }
    for path in [
        "latestSeries/level/0/itemsPerPage/24/page/10000/",
        "../../admin",
        "allVideoInfo/id/123?x=1",
        "video/V/2/itemsPerPage/20/video_title_search/a/b/itemsPerPage/12/pageNumber/0/level/0",
    ] {
        assert!(!valid_cinemana_path(path), "{path}");
    }
}

#[test]
fn cinemana_search_uses_percent_encoded_base64url() {
    use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine as _};
    for query in ["الخليفة", "The Last of Us", "c++", "100%"] {
        let encoded = cinemana::search_keyword(query);
        assert!(!encoded.contains(['+', '/', '=']));
        let decoded = String::from_utf8(URL_SAFE_NO_PAD.decode(encoded).unwrap()).unwrap();
        assert!(!decoded.is_empty());
    }
    assert_eq!(cinemana::format_quality_label("2160p"), "4K");
    assert_eq!(cinemana::format_quality_label("mp4-4k"), "4K");
    assert_eq!(cinemana::format_quality_label("1080p"), "1080p");
    assert_eq!(cinemana::episode_flag_label("5", "0010"), "الحلقة 5 و 6");
    assert_eq!(cinemana::episode_flag_label("12", "1000"), "الحلقة 12 (الأخيرة)");
    assert_eq!(cinemana::episode_flag_label("0", "0000"), "");
    for path in [
        "video/V/2/itemsPerPage/24/level/0/videoKind/1/sortParam/views_desc/pageNumber/0",
        "video/V/2/itemsPerPage/24/level/0/videoKind/2/sortParam/stars_desc/pageNumber/1",
        "mainCategories?lang=ar",
        "subCategories?lang=ar",
        "videosByCategory?categoryID=84&orderby=title_asc&videoKind=1&offset=0&level=0",
        "video_thumbnails/video_id/12345",
        "transcoddedFiles/id/12345?_=1735000000000",
        "AdvancedSearch?level=0&type=movies&videoTitle=batman&staffTitle=batman&year=1900,2030&page=0",
    ] {
        assert!(valid_cinemana_path(path), "should allow: {path}");
    }
    for bad in [
        "AdvancedSearch?level=0&type=invalid&videoTitle=a&staffTitle=a&year=1900,2030&page=0",
        "videosByCategory?categoryID=84&orderby=evil&videoKind=1&offset=0&level=0",
        "transcoddedFiles/id/12345?_=abc",
        "mainCategories?lang=ar/../admin",
    ] {
        assert!(!valid_cinemana_path(bad), "should reject: {bad}");
    }
}

#[test]
fn cinemana_normalization_handles_series_movies_genres_and_streams() {
    let info = json!({
        "nb": "1320095",
        "ar_title": "هذا البحر سوف يفيض",
        "en_title": "Tasacak Bu Deniz",
        "kind": "2",
        "year": "2025",
        "stars": "8.4",
        "duration": "120",
        "ar_content": "قصة المسلسل",
        "imgObjUrl": "https://cdn.shabakaty.com/poster.jpg",
        "categories": [{"ar_title": "دراما"}, {"ar_title": "رومانسي"}],
        "translations": [
            {"file": "https://cnth2.shabakaty.com/vascin-translation-files/ar_1.vtt", "extention": "vtt", "type": "ar"}
        ]
    });
    let season_rows = json!([
        {"nb": "2002", "episodeNummer": "2", "season": "1", "rootSeries": "1320095"},
        {"nb": "2001", "episodeNummer": "1", "season": "1", "rootSeries": "1320095"}
    ]);
    let series = cinemana::normalize_series_detail(&info, &season_rows);
    assert_eq!(series["url"], "cinemana:1320095");
    assert_eq!(series["genres"], json!(["دراما", "رومانسي"]));
    assert_eq!(series["episodes"][0]["episodeNum"], "1");
    assert_eq!(series["episodes"][1]["episodeNum"], "2");

    let files = json!([
        {"container": "mp4", "videoUrl": "https://cdn.shabakaty.com/720.mp4", "resolution": "720p"},
        {"container": "m3u8", "videoUrl": "https://cdn.shabakaty.com/master.m3u8", "resolution": "auto"},
        {"container": "mp4", "videoUrl": "http://insecure.test/bad.mp4", "resolution": "480p"}
    ]);
    let ep = cinemana::normalize_episode_detail(&info, &files).unwrap();
    assert_eq!(ep["directStreams"].as_array().unwrap().len(), 2);
    assert_eq!(ep["directStreams"][1]["type"], "hls");
    assert_eq!(ep["subtitles"][0]["label"], "العربية");
    assert!(cinemana::normalize_episode_detail(&info, &json!([])).is_err());
}

#[test]
fn expired_signed_link_is_not_returned_on_refresh_failure() {
    let engine = Engine::new();
    engine.cache.lock().unwrap().insert(
        "episode:cinemana:42".into(),
        Entry::for_test(
            json!({"url": "expired"}),
            Instant::now() - Duration::from_secs(1),
        ),
    );
    let result = runtime().block_on(engine.cached(
        "episode:cinemana:42".into(),
        45,
        false,
        || async { Err("provider down".into()) },
    ));
    assert!(result.is_err());

    engine.cache.lock().unwrap().insert(
        "raw:transcoddedFiles/id/42".into(),
        Entry::for_test(
            json!({"url": "expired"}),
            Instant::now() - Duration::from_secs(1),
        ),
    );
    let raw_result = runtime().block_on(engine.cached(
        "raw:transcoddedFiles/id/42".into(),
        45,
        false,
        || async { Err("provider down".into()) },
    ));
    assert!(raw_result.is_err());

    engine.cache.lock().unwrap().insert(
        "thumbs:42".into(),
        Entry::for_test(
            json!({"sheets": []}),
            Instant::now() - Duration::from_secs(1),
        ),
    );
    let thumbs_result = runtime().block_on(engine.cached("thumbs:42".into(), 600, false, || async {
        Err("provider down".into())
    }));
    assert!(thumbs_result.is_err());
}

#[test]
fn stale_if_error_respects_allowlist_age_cap_and_fresh_flag() {
    let engine = Engine::new();
    let expired_recent = Instant::now() - Duration::from_secs(60);
    engine.cache.lock().unwrap().insert(
        "home:1".into(),
        Entry::for_test(json!({"series": {"series": []}, "isSuccess": true}), expired_recent),
    );
    let stale_ok = runtime().block_on(engine.cached("home:1".into(), 120, false, || async {
        Err("Provider timeout".into())
    }));
    assert!(stale_ok.is_ok());

    // Forced refresh (fresh=true) must NOT fall back to stale even on allowlisted keys.
    let fresh_fail = runtime().block_on(engine.cached("home:1".into(), 120, true, || async {
        Err("Provider timeout".into())
    }));
    assert!(fresh_fail.is_err());

    // Entries expired beyond the 1-hour stale age cap must NOT be served stale.
    engine.cache.lock().unwrap().insert(
        "series:1:desc:all".into(),
        Entry::for_test(
            json!({"series": [], "isSuccess": true}),
            Instant::now() - Duration::from_secs(3605),
        ),
    );
    let too_old =
        runtime().block_on(engine.cached("series:1:desc:all".into(), 300, false, || async {
            Err("Provider unavailable".into())
        }));
    assert!(too_old.is_err());

    // categories: is allowlisted for stale-if-error.
    engine.cache.lock().unwrap().insert(
        "categories:ar".into(),
        Entry::for_test(json!({"categories": [{"id": "1", "name": "دراما"}]}), expired_recent),
    );
    let cat_stale =
        runtime().block_on(engine.cached("categories:ar".into(), 3600, false, || async {
            Err("Provider unavailable".into())
        }));
    assert_eq!(cat_stale.unwrap()["categories"][0]["id"], "1");
}

#[test]
fn lru_and_byte_budget_eviction_keeps_hot_entries_and_bounds_memory() {
    let engine = Engine::new();
    let future = Instant::now() + Duration::from_secs(300);
    runtime().block_on(async {
        for i in 0..240 {
            let key = format!("series:{i}:desc:all");
            let val = json!({"k": i});
            let _ = engine
                .cached(key, 300, false, || async move { Ok(val) })
                .await;
        }
        // Touch key 0 so it becomes most-recently-used.
        let _ = engine
            .cached("series:0:desc:all".into(), 300, false, || async {
                Err("should hit cache".into())
            })
            .await
            .unwrap();
        // Insert entry 240; victim must NOT be hot entry 0.
        let _ = engine
            .cached("series:240:desc:all".into(), 300, false, || async {
                Ok(json!({"k": 240}))
            })
            .await
            .unwrap();
        let state = engine.cache.lock().unwrap();
        assert!(state.entries.len() <= 240);
        assert!(state.entries.contains_key("series:0:desc:all"));
        assert!(!state.entries.contains_key("series:1:desc:all"));
        assert!(state.total_bytes > 0);
    });

    // Oversized single entry (>2 MB) must not be cached.
    let huge = "x".repeat(2 * 1024 * 1024 + 128);
    let _ = runtime().block_on(engine.cached("home:99".into(), 120, false, || async move {
        Ok(json!({"blob": huge}))
    }));
    assert!(!engine.cache.lock().unwrap().entries.contains_key("home:99"));

    // trim_memory(false) bounds both entry count and bytes; trim_memory(true) clears completely.
    {
        let mut cache = engine.cache.lock().unwrap();
        cache.clear();
        for i in 0..30 {
            cache.insert(
                format!("home:{i}"),
                Entry::for_test(json!({"blob": "a".repeat(200_000)}), future),
            );
        }
    }
    engine.trim_memory(false);
    {
        let cache = engine.cache.lock().unwrap();
        assert!(cache.total_bytes <= 4 * 1024 * 1024);
        assert!(cache.entries.len() <= 60);
    }
    engine.trim_memory(true);
    let cache = engine.cache.lock().unwrap();
    assert!(cache.entries.is_empty());
    assert_eq!(cache.total_bytes, 0);
}

#[test]
fn retry_classifier_only_retries_strictly_transient_errors() {
    use crate::engine::is_retryable_error;
    for retryable in [
        "Provider timeout",
        "Provider unavailable",
        "Provider DNS resolution timeout",
        "Provider HTTP 500",
        "Provider HTTP 502",
        "Provider HTTP 503",
        "Provider HTTP 504",
    ] {
        assert!(is_retryable_error(retryable), "{retryable}");
    }
    for non_retryable in [
        "Provider HTTP 400",
        "Provider HTTP 403",
        "Provider HTTP 404",
        "Provider HTTP 501",
        "Provider HTTP 505",
        "Resolved IP belongs to disallowed network",
        "Disallowed private IP address",
        "Invalid provider response",
        "Too many redirects",
    ] {
        assert!(!is_retryable_error(non_retryable), "{non_retryable}");
    }
}

#[test]
fn singleflight_fresh_caller_does_not_receive_stale_outcome() {
    let engine = Engine::new();
    engine.cache.lock().unwrap().insert(
        "home:7".into(),
        Entry::for_test(
            json!({"stale": true}),
            Instant::now() - Duration::from_secs(10),
        ),
    );
    runtime().block_on(async {
        let f_stale = engine.cached("home:7".into(), 120, false, || async {
            tokio::time::sleep(Duration::from_millis(20)).await;
            Err("Provider unavailable".into())
        });
        let f_fresh = async {
            tokio::time::sleep(Duration::from_millis(5)).await;
            engine
                .cached("home:7".into(), 120, true, || async {
                    Err("Provider unavailable".into())
                })
                .await
        };
        let (res_stale, res_fresh) = tokio::join!(f_stale, f_fresh);
        assert_eq!(res_stale.unwrap(), json!({"stale": true}));
        assert!(res_fresh.is_err());
        assert!(engine.flights.lock().unwrap().is_empty());
    });
}

#[test]
fn concurrent_cache_misses_and_failures_share_singleflight() {
    use std::sync::atomic::{AtomicUsize, Ordering};
    let count = AtomicUsize::new(0);
    let engine = Engine::new();
    runtime().block_on(async {
        let producer = || async {
            count.fetch_add(1, Ordering::SeqCst);
            tokio::time::sleep(Duration::from_millis(10)).await;
            Ok(json!({"ok": true}))
        };
        let (a, b) = tokio::join!(
            engine.cached("same".into(), 45, false, producer),
            engine.cached("same".into(), 45, false, producer)
        );
        assert_eq!(a.unwrap(), b.unwrap());
        assert_eq!(count.load(Ordering::SeqCst), 1);
        assert!(engine.flights.lock().unwrap().is_empty());

        let fail_count = AtomicUsize::new(0);
        let fail_producer = || async {
            fail_count.fetch_add(1, Ordering::SeqCst);
            tokio::time::sleep(Duration::from_millis(10)).await;
            Err("provider down".into())
        };
        let (fa, fb) = tokio::join!(
            engine.cached("failed".into(), 120, false, fail_producer),
            engine.cached("failed".into(), 120, false, fail_producer)
        );
        assert!(fa.is_err() && fb.is_err());
        assert_eq!(fail_count.load(Ordering::SeqCst), 1);
        assert!(engine.flights.lock().unwrap().is_empty());
    });
}

#[test]
fn subtitle_proxy_accepts_only_expected_vtt_path() {
    assert!(
        safe_subtitle("https://cnth2.shabakaty.com/vascin-translation-files/ar_123.vtt").is_some()
    );
    for url in [
        "https://cnth2.shabakaty.com/other/file.vtt",
        "https://cnth2.shabakaty.com.attacker.test/vascin-translation-files/a.vtt",
        "https://user@cnth2.shabakaty.com/vascin-translation-files/a.vtt",
    ] {
        assert!(safe_subtitle(url).is_none());
    }
}

#[test]
fn byte_stream_is_chunked_and_closes_at_eof() {
    let mut body = StreamBody::Bytes(Cursor::new(b"abcdef".to_vec()));
    runtime().block_on(async {
        assert_eq!(body.read(2).await.unwrap(), b"ab");
        assert_eq!(body.read(20).await.unwrap(), b"cdef");
        assert!(body.read(2).await.unwrap().is_empty());
    });
}

#[test]
fn media_host_rejects_api_paths_and_encoded_slashes() {
    assert!(safe_media("https://cinemana.shabakaty.com/api/android/latestSeries").is_none());
    assert!(safe_media("https://cnth2.shabakaty.com/video/stream.m3u8").is_some());
    assert!(!valid_cinemana_path(
        "video/V/2/itemsPerPage/20/video_title_search/abc%2Fdef/itemsPerPage/12/pageNumber/0/level/0"
    ));
}

#[test]
fn special_use_ipv4_and_ipv6_are_blocked() {
    for raw in [
        "192.0.0.1",
        "192.88.99.1",
        "240.0.0.1",
        "64:ff9b::127.0.0.1",
        "2002:7f00:1::",
        "2001:0::1",
        "100::1",
        "fec0::1",
    ] {
        assert!(!is_public_ip(raw.parse().unwrap()), "expected blocked: {raw}");
    }
}

#[test]
fn cinemana_rejects_empty_info_and_preserves_movie_title() {
    assert!(cinemana::normalize_episode_detail(&json!({}), &json!([])).is_err());
    let movie = json!({
        "nb": "999",
        "en_title": "Test Movie",
        "kind": "2",
        "mediaType": "movie",
        "episodeNummer": "1"
    });
    let files = json!([{
        "container": "mp4",
        "resolution": "1080p",
        "videoUrl": "https://cnth2.shabakaty.com/movies/999.mp4"
    }]);
    let normalized = cinemana::normalize_episode_detail(&movie, &files).unwrap();
    assert_eq!(normalized["title"], "Test Movie");
    assert_eq!(normalized["mediaType"], "movie");
}

#[test]
fn cinemana_edge_cases_quality_hdr_dedupe_intros_images_and_imdb() {
    // Codec numbers must never override real video resolution.
    assert_eq!(cinemana::format_quality_label("h264-720p"), "720p");
    assert_eq!(cinemana::format_quality_label("x265-480p"), "480p");
    assert_eq!(cinemana::format_quality_label("av1-480p"), "480p");
    assert_eq!(cinemana::format_quality_label("vp9-360p"), "360p");
    assert_eq!(cinemana::format_quality_label("2160p HDR10"), "4K HDR");
    assert_eq!(cinemana::format_quality_label("1080p Dolby Vision"), "1080p HDR");

    // Intro ranges: single object, overlap merge, duration clamping, invalid bounds dropped.
    let intros = cinemana::parse_intro_ranges_bounded(
        &json!([
            {"start": 10, "end": 50},
            {"start": 45, "end": 90},
            {"start": 200, "end": 200.5},
            {"start": -5, "end": 30},
            {"start": 500, "end": 9999},
            {"start": 1150, "end": 1400},
            "bad"
        ]),
        Some(1200.0),
    );
    assert_eq!(
        intros,
        vec![
            json!({"start": 10.0, "end": 90.0}),
            json!({"start": 500.0, "end": 1200.0}),
        ]
    );
    assert_eq!(
        cinemana::parse_intro_ranges(&json!({"start": 5, "end": 65})),
        vec![json!({"start": 5.0, "end": 65.0})]
    );

    // Image URL hygiene: reject javascript/data, upgrade shabakaty http, fix protocol-relative.
    assert_eq!(cinemana::clean_image_url("javascript:alert(1)"), "");
    assert_eq!(cinemana::clean_image_url("data:image/png;base64,abc"), "");
    assert_eq!(
        cinemana::clean_image_url("http://cnth2.shabakaty.com/poster.jpg"),
        "https://cnth2.shabakaty.com/poster.jpg"
    );
    assert_eq!(
        cinemana::clean_image_url("//cnth2.shabakaty.com/p.jpg"),
        "https://cnth2.shabakaty.com/p.jpg"
    );

    // IMDb extraction must respect word boundaries.
    assert_eq!(cinemana::extract_imdb_id("https://www.imdb.com/title/tt1234567/"), "tt1234567");
    assert_eq!(cinemana::extract_imdb_id("https://example.com/matt1234567"), "");
    assert_eq!(cinemana::extract_imdb_id("https://myanimelist.net/anime/5114/Fullmetal"), "mal:5114");

    // Dedupe Arabic/English editions and stacked suffixes.
    assert_eq!(
        cinemana::dedupe_key_title("إسم المسلسل مدبلجة"),
        cinemana::dedupe_key_title("اسم المسلسل")
    );
    assert_eq!(cinemana::dedupe_key_title("Attack on Titan Dubbed"), "attack on titan");

    // Duration cap against absurd floats and invalid ratings/IDs.
    assert_eq!(cinemana::format_duration("1e50"), "");
    assert_eq!(cinemana::parse_id("cinemana:0"), None);
    assert_eq!(cinemana::parse_id(&format!("cinemana:{}", "1".repeat(25))), None);
    assert_eq!(cinemana::normalize_sort_code("LATEST", false), "desc");
    assert_eq!(cinemana::normalize_sort_code("TITLE_ASC", true), "title_asc");

    let bad_card = cinemana::card(&json!({"nb": "", "year": "1800", "stars": "15.0"}));
    assert_eq!(bad_card["url"], "");
    assert_eq!(bad_card["year"], "");
    assert_eq!(bad_card["rating"], "");

    // Series episode dedupe and invalid nb filtering.
    let info = json!({"nb": "10", "ar_title": "اختبار", "kind": "2", "videoLanguages": [{"en_title": "Turkish"}]});
    let eps = json!([
        {"nb": "102", "episodeNummer": "2", "season": "1"},
        {"nb": "101", "episodeNummer": "1", "season": "1"},
        {"nb": "101", "episodeNummer": "1", "season": "1"},
        {"nb": "", "episodeNummer": "3", "season": "1"}
    ]);
    let series = cinemana::normalize_series_detail(&info, &eps);
    assert_eq!(series["audioLang"], "Turkish");
    assert_eq!(series["episodes"].as_array().unwrap().len(), 2);
    assert_eq!(series["episodes"][0]["url"], "cinemana:101");
    assert_eq!(series["episodes"][1]["url"], "cinemana:102");

    // Streams dedupe (case-normalized host), HDR/bitrate tie-breaking, subtitles Arabic-first & extension fallback.
    let ep_info = json!({
        "nb": "101",
        "ar_title": "اختبار",
        "kind": "2",
        "duration": "1800",
        "introSkipping": [{"start": 10, "end": 70}, {"start": 1750, "end": 2500}],
        "translations": [
            {"file": "https://cnth2.shabakaty.com/vascin-translation-files/en_1.vtt", "extension": "vtt", "type": "en"},
            {"file": "https://cnth2.shabakaty.com/vascin-translation-files/ar_1.vtt", "extention": "vtt", "type": "AR"},
            {"file": "https://CNTH2.SHABAKATY.COM/vascin-translation-files/ar_1.vtt", "extention": "vtt", "type": "ar"}
        ]
    });
    let files = json!([
        {"container": "mp4", "videoUrl": "https://cdn.shabakaty.com/1080_low.mp4", "resolution": "1080p", "bitrate": 2000},
        {"container": "mp4", "videoUrl": "https://cdn.shabakaty.com/1080_hi.mp4", "resolution": "1080p", "bitrate": 6000},
        {"container": "mp4", "videoUrl": "https://CDN.SHABAKATY.COM/1080_hi.mp4", "resolution": "1080p", "bitrate": 6000},
        {"container": "mp4", "videoUrl": "https://cdn.shabakaty.com/4k_hdr.mp4", "resolution": "2160p HDR", "bitrate": 12000},
        {"container": "", "videoUrl": "https://cdn.shabakaty.com/master.m3u8", "resolution": "auto"}
    ]);
    let ep = cinemana::normalize_episode_detail(&ep_info, &files).unwrap();
    let streams = ep["directStreams"].as_array().unwrap();
    assert_eq!(streams.len(), 4);
    assert_eq!(streams[0]["quality"], "4K HDR");
    assert_eq!(streams[0]["hdr"], true);
    assert_eq!(streams[1]["url"], "https://cdn.shabakaty.com/1080_hi.mp4");
    assert_eq!(streams[2]["url"], "https://cdn.shabakaty.com/1080_low.mp4");
    assert_eq!(streams[3]["type"], "hls");
    let subs = ep["subtitles"].as_array().unwrap();
    assert_eq!(subs.len(), 2);
    assert_eq!(subs[0]["lang"], "ar");
    assert_eq!(subs[0]["label"], "العربية");
    assert_eq!(subs[1]["lang"], "en");
    assert_eq!(ep["introRanges"][1]["end"], 1800.0);
}

#[test]
fn security_hardening_covers_range_playlist_ipv6_and_adv_search() {
    use crate::security::{sanitize_range_header, MAX_PLAYLIST_BYTES};
    assert_eq!(sanitize_range_header("bytes=0-1023"), Some("bytes=0-1023"));
    assert_eq!(sanitize_range_header("bytes=1024-"), Some("bytes=1024-"));
    assert_eq!(sanitize_range_header("bytes=-512"), Some("bytes=-512"));
    assert_eq!(sanitize_range_header("bytes=50-10"), None);
    assert_eq!(sanitize_range_header("bytes=-"), None);
    assert_eq!(sanitize_range_header("bytes=0-1\r\nX-Evil: 1"), None);
    assert_eq!(sanitize_range_header("items=0-10"), None);

    // Non-EXTM3U body, empty URI, and oversized playlists must be rejected.
    let base = Url::parse("https://cdn.shabakaty.com/path/master.m3u8").unwrap();
    assert!(rewrite_playlist("<html>error</html>", &base).is_err());
    assert!(rewrite_playlist("#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"\"\nseg.ts", &base).is_err());
    let oversized = format!("#EXTM3U\n{}", "a".repeat(MAX_PLAYLIST_BYTES + 1));
    assert!(rewrite_playlist(&oversized, &base).is_err());
    // BOM-prefixed valid playlist passes.
    assert!(rewrite_playlist("\u{feff}#EXTM3U\nseg.ts", &base).is_ok());

    // Special-use IPv6 additions & /api exact path block & itemsPerPage bounds.
    for blocked in ["2001:10::1", "2001:20::1", "::ffff:0:127.0.0.1", "3fff::1"] {
        assert!(!is_public_ip(blocked.parse().unwrap()), "{blocked}");
    }
    assert!(safe_media("https://cinemana.shabakaty.com/api").is_none());
    assert!(!valid_cinemana_path(
        "video/V/2/itemsPerPage/0/level/0/videoKind/1/sortParam/desc/pageNumber/0"
    ));
    assert!(!valid_cinemana_path(
        "video/V/2/itemsPerPage/999/level/0/videoKind/1/sortParam/desc/pageNumber/0"
    ));
    assert!(!valid_cinemana_path("allVideoInfo/id/123\\evil"));
    assert!(!valid_cinemana_path("allVideoInfo/id/123\r\n"));
    // AdvancedSearch query allows encoded slash (%2F) for titles like "Fate/Zero".
    assert!(valid_cinemana_path(
        "AdvancedSearch?level=0&type=movies&videoTitle=Fate%2FZero&staffTitle=Fate%2FZero&year=1900,2035&page=0"
    ));
}

#[test]
fn engine_request_validation_rejects_bad_genres_and_skips_caching_empty_search() {
    let engine = Engine::new();
    runtime().block_on(async {
        let bad_genre = engine.request("/api/series?page=1&genre=evil").await;
        assert_eq!(bad_genre.status, 400);
        assert_eq!(bad_genre.value["isSuccess"], false);

        let empty_q = engine.request("/api/search?q=%20%20&page=1").await;
        assert_eq!(empty_q.status, 200);
        assert_eq!(empty_q.value["results"], json!([]));

        let bad_thumb = engine.request("/api/thumbnails?id=abc").await;
        assert_eq!(bad_thumb.status, 200);
        assert_eq!(bad_thumb.value["sheets"], json!([]));

        let health = engine.request("/api/health").await;
        assert_eq!(health.status, 200);
        assert_eq!(health.value["cacheEntries"], 0);
        assert_eq!(health.value["cacheBytes"], 0);
    });
}
