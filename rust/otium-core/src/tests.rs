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
        "signed".into(),
        Entry {
            data: json!({"url": "expired"}),
            expires: Instant::now() - Duration::from_secs(1),
            created: Instant::now(),
        },
    );
    let result = runtime().block_on(engine.cached("signed".into(), 45, false, || async {
        Err("provider down".into())
    }));
    assert!(result.is_err());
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
