//! Shared Cinemana engine: singleflight caching, SSRF-safe fetching, and media streaming proxy.

use crate::{
    providers::cinemana,
    security::{
        cinemana_host, cinemana_url, is_public_ip, is_valid_header_value, media_host,
        rewrite_playlist, safe_media, safe_subtitle, sanitize_range_header, subtitle_host,
        valid_cinemana_path, MAX_PLAYLIST_BYTES, Result,
    },
};
use reqwest::{
    dns::{Addrs, Name, Resolve, Resolving},
    Client, Response, StatusCode,
};
use serde_json::{json, Value};
use std::{
    collections::{BTreeMap, HashMap},
    error::Error as StdError,
    io::{Cursor, Read},
    net::{IpAddr, SocketAddr},
    sync::{Arc, Mutex, OnceLock},
    time::{Duration, Instant},
};
use tokio::sync::Mutex as AsyncMutex;
use url::Url;

const USER_AGENT: &str = "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
const MAX_TEXT: usize = 8 * 1024 * 1024;
const MAX_SUBTITLE_BYTES: usize = 2 * 1024 * 1024;
const MAX_CACHE_ENTRIES: usize = 240;
const MAX_CACHE_BYTES: usize = 16 * 1024 * 1024;
const MAX_ENTRY_BYTES: usize = 2 * 1024 * 1024;
const TRIM_TARGET_ENTRIES: usize = 60;
const TRIM_TARGET_BYTES: usize = 4 * 1024 * 1024;
const MAX_STALE_AGE: Duration = Duration::from_secs(3600);
const MIN_RETRY_REMAINING: Duration = Duration::from_millis(1500);
const MAX_SEARCH_QUERY_CHARS: usize = 120;

#[derive(Clone)]
pub(crate) struct FlightOutcome {
    result: Result<Value>,
    from_stale: bool,
}

pub(crate) type Flight = Arc<AsyncMutex<Option<FlightOutcome>>>;

struct PublicDnsResolver;

impl Resolve for PublicDnsResolver {
    fn resolve(&self, name: Name) -> Resolving {
        let host = name.as_str().to_owned();
        Box::pin(async move {
            let addrs: Vec<SocketAddr> = tokio::time::timeout(
                Duration::from_secs(5),
                tokio::net::lookup_host((host.as_str(), 0)),
            )
            .await
            .map_err(|_| {
                Box::new(std::io::Error::new(
                    std::io::ErrorKind::TimedOut,
                    "Provider DNS resolution timeout",
                )) as Box<dyn StdError + Send + Sync>
            })?
            .map_err(|e| Box::new(e) as Box<dyn StdError + Send + Sync>)?
            .collect();
            if addrs.is_empty() {
                return Err(Box::new(std::io::Error::new(
                    std::io::ErrorKind::NotFound,
                    "Provider host has no addresses",
                )) as Box<dyn StdError + Send + Sync>);
            }
            for addr in &addrs {
                if !is_public_ip(addr.ip()) {
                    return Err(Box::new(std::io::Error::new(
                        std::io::ErrorKind::PermissionDenied,
                        "Resolved IP belongs to disallowed network",
                    )) as Box<dyn StdError + Send + Sync>);
                }
            }
            let iter: Addrs = Box::new(addrs.into_iter());
            Ok(iter)
        })
    }
}

pub fn runtime() -> &'static tokio::runtime::Runtime {
    static RUNTIME: OnceLock<tokio::runtime::Runtime> = OnceLock::new();
    RUNTIME.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .worker_threads(4)
            .enable_all()
            .build()
            .expect("Rust runtime")
    })
}

pub fn engine() -> &'static Engine {
    static ENGINE: OnceLock<Engine> = OnceLock::new();
    ENGINE.get_or_init(Engine::new)
}

#[derive(Clone)]
pub(crate) struct Entry {
    pub(crate) data: Value,
    pub(crate) expires: Instant,
    pub(crate) created: Instant,
    pub(crate) last_access: Instant,
    pub(crate) size_bytes: usize,
}

impl Entry {
    #[cfg(test)]
    pub(crate) fn for_test(data: Value, expires: Instant) -> Self {
        let now = Instant::now();
        let size_bytes = estimate_json_bytes(&data);
        Self {
            data,
            expires,
            created: now,
            last_access: now,
            size_bytes,
        }
    }
}

#[derive(Default)]
pub(crate) struct CacheState {
    pub(crate) entries: HashMap<String, Entry>,
    pub(crate) total_bytes: usize,
}

impl CacheState {
    pub(crate) fn insert(&mut self, key: String, entry: Entry) {
        if let Some(old) = self.entries.remove(&key) {
            self.total_bytes = self.total_bytes.saturating_sub(old.size_bytes);
        }
        self.total_bytes = self.total_bytes.saturating_add(entry.size_bytes);
        self.entries.insert(key, entry);
    }

    pub(crate) fn remove(&mut self, key: &str) -> Option<Entry> {
        let removed = self.entries.remove(key)?;
        self.total_bytes = self.total_bytes.saturating_sub(removed.size_bytes);
        Some(removed)
    }

    pub(crate) fn clear(&mut self) {
        self.entries.clear();
        self.total_bytes = 0;
    }

    pub(crate) fn retain_fresh(&mut self, now: Instant) {
        let mut bytes = 0usize;
        self.entries.retain(|_, e| {
            let keep = e.expires > now;
            if keep {
                bytes = bytes.saturating_add(e.size_bytes);
            }
            keep
        });
        self.total_bytes = bytes;
    }

    pub(crate) fn evict_lru_to(&mut self, max_entries: usize, max_bytes: usize) {
        while self.entries.len() > max_entries || self.total_bytes > max_bytes {
            let Some(victim) = self
                .entries
                .iter()
                .min_by_key(|(_, e)| (e.last_access, e.created))
                .map(|(k, _)| k.clone())
            else {
                break;
            };
            self.remove(&victim);
        }
    }
}

pub(crate) fn is_stale_allowed(key: &str) -> bool {
    key.starts_with("home:")
        || key.starts_with("series:")
        || key.starts_with("movies:")
        || key.starts_with("search:")
        || key.starts_with("similar:")
        || key.starts_with("categories:")
}

pub(crate) fn is_retryable_error(err: &str) -> bool {
    matches!(
        err,
        "Provider timeout"
            | "Provider unavailable"
            | "Provider DNS resolution timeout"
            | "Provider HTTP 500"
            | "Provider HTTP 502"
            | "Provider HTTP 503"
            | "Provider HTTP 504"
    )
}

pub(crate) fn estimate_json_bytes(value: &Value) -> usize {
    match value {
        Value::Null => 4,
        Value::Bool(b) => if *b { 4 } else { 5 },
        Value::Number(_) => 16,
        Value::String(s) => s.len() + 2,
        Value::Array(arr) => 2 + arr.iter().map(|v| estimate_json_bytes(v) + 1).sum::<usize>(),
        Value::Object(map) => {
            2 + map
                .iter()
                .map(|(k, v)| k.len() + 4 + estimate_json_bytes(v))
                .sum::<usize>()
        }
    }
}

fn sanitize_search_query(raw: &str) -> String {
    raw.chars()
        .filter(|c| !c.is_control())
        .collect::<String>()
        .trim()
        .chars()
        .take(MAX_SEARCH_QUERY_CHARS)
        .collect()
}

fn map_send_error(err: &reqwest::Error) -> String {
    let mut source: Option<&(dyn StdError + 'static)> = Some(err);
    while let Some(cur) = source {
        let msg = cur.to_string();
        if msg.contains("disallowed network") {
            return "Resolved IP belongs to disallowed network".to_owned();
        }
        if msg.contains("DNS resolution timeout") {
            return "Provider DNS resolution timeout".to_owned();
        }
        if msg.contains("no addresses") {
            return "Provider host has no addresses".to_owned();
        }
        source = cur.source();
    }
    if err.is_timeout() {
        "Provider timeout".to_owned()
    } else {
        "Provider unavailable".to_owned()
    }
}

pub struct Engine {
    client: Client,
    pub(crate) cache: Mutex<CacheState>,
    pub(crate) flights: Mutex<HashMap<String, Flight>>,
    started: Instant,
}

impl Default for Engine {
    fn default() -> Self {
        Self::new()
    }
}

impl Engine {
    pub fn new() -> Self {
        let client = Client::builder()
            .user_agent(USER_AGENT)
            .connect_timeout(Duration::from_secs(8))
            .pool_max_idle_per_host(12)
            .tcp_nodelay(true)
            .dns_resolver(Arc::new(PublicDnsResolver))
            .redirect(reqwest::redirect::Policy::none())
            .build()
            .expect("HTTP client");
        Self {
            client,
            cache: Mutex::new(CacheState::default()),
            flights: Mutex::new(HashMap::new()),
            started: Instant::now(),
        }
    }

    pub fn trim_memory(&self, clear: bool) {
        let mut cache = self.cache.lock().unwrap_or_else(|e| e.into_inner());
        if clear {
            cache.clear();
            return;
        }
        cache.retain_fresh(Instant::now());
        cache.evict_lru_to(TRIM_TARGET_ENTRIES, TRIM_TARGET_BYTES);
    }

    pub(crate) async fn cached<F, Fut>(
        &self,
        key: String,
        ttl: u64,
        fresh: bool,
        producer: F,
    ) -> Result<Value>
    where
        F: FnOnce() -> Fut,
        Fut: std::future::Future<Output = Result<Value>>,
    {
        let now = Instant::now();
        let stale_fallback = {
            let mut cache = self.cache.lock().unwrap_or_else(|e| e.into_inner());
            if fresh {
                cache.remove(&key);
                None
            } else if let Some(entry) = cache.entries.get_mut(&key) {
                if entry.expires > now {
                    entry.last_access = now;
                    return Ok(entry.data.clone());
                }
                if is_stale_allowed(&key) && now.saturating_duration_since(entry.expires) <= MAX_STALE_AGE {
                    Some(entry.data.clone())
                } else {
                    None
                }
            } else {
                None
            }
        };
        let flight = self
            .flights
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .entry(key.clone())
            .or_insert_with(|| Arc::new(AsyncMutex::new(None)))
            .clone();
        let mut guard = flight.lock().await;
        struct FlightGuard<'a> {
            flights: &'a Mutex<HashMap<String, Flight>>,
            key: String,
            flight: Flight,
        }
        impl Drop for FlightGuard<'_> {
            fn drop(&mut self) {
                let mut flights = self.flights.lock().unwrap_or_else(|e| e.into_inner());
                if flights
                    .get(&self.key)
                    .map(|existing| Arc::ptr_eq(existing, &self.flight))
                    .unwrap_or(false)
                {
                    flights.remove(&self.key);
                }
            }
        }
        let _flight_cleanup = FlightGuard {
            flights: &self.flights,
            key: key.clone(),
            flight: flight.clone(),
        };
        if let Some(outcome) = guard.as_ref() {
            if !fresh || !outcome.from_stale {
                return outcome.result.clone();
            }
        }
        let ready = if fresh {
            None
        } else {
            let now = Instant::now();
            let mut cache = self.cache.lock().unwrap_or_else(|e| e.into_inner());
            cache.entries.get_mut(&key).and_then(|e| {
                if e.expires > now {
                    e.last_access = now;
                    Some(e.data.clone())
                } else {
                    None
                }
            })
        };
        let result = if let Some(data) = ready {
            Ok(data)
        } else {
            producer().await
        };
        if let Some(data) = result.as_ref().ok().filter(|data| cacheable(data)) {
            let size_bytes = estimate_json_bytes(data).saturating_add(key.len());
            if size_bytes <= MAX_ENTRY_BYTES {
                let now = Instant::now();
                let mut cache = self.cache.lock().unwrap_or_else(|e| e.into_inner());
                cache.retain_fresh(now);
                let target_entries = MAX_CACHE_ENTRIES.saturating_sub(1);
                let target_bytes = MAX_CACHE_BYTES.saturating_sub(size_bytes);
                cache.evict_lru_to(target_entries, target_bytes);
                cache.insert(
                    key.clone(),
                    Entry {
                        data: data.clone(),
                        created: now,
                        last_access: now,
                        expires: now + Duration::from_secs(ttl),
                        size_bytes,
                    },
                );
            }
        }
        if result.is_err() && !fresh && is_stale_allowed(&key) {
            if let Some(stale) = stale_fallback {
                *guard = Some(FlightOutcome {
                    result: Ok(stale.clone()),
                    from_stale: true,
                });
                return Ok(stale);
            }
        }
        *guard = Some(FlightOutcome {
            result: result.clone(),
            from_stale: false,
        });
        result
    }

    async fn fetch(
        &self,
        mut url: Url,
        timeout: Duration,
        allowed: fn(&Url) -> bool,
        range: Option<&str>,
    ) -> Result<Response> {
        let safe_range = match range {
            Some(r) if !r.trim().is_empty() => Some(
                sanitize_range_header(r)
                    .ok_or_else(|| "Invalid Range header".to_owned())?,
            ),
            _ => None,
        };
        for attempt in 0..=5 {
            if !allowed(&url) {
                return Err("Unsupported upstream URL".into());
            }
            if let Some(host) = url.host_str() {
                if let Ok(ip) = host.parse::<IpAddr>() {
                    if !is_public_ip(ip) {
                        return Err("Disallowed private IP address".into());
                    }
                }
            }
            let mut request = self
                .client
                .get(url.clone())
                .header("Accept-Language", "ar,en-US;q=0.9,en;q=0.8")
                .header("Origin", "https://cinemana.shabakaty.com")
                .header("Referer", "https://cinemana.shabakaty.com/");
            if let Some(value) = safe_range {
                request = request.header("Range", value);
            }
            let response = tokio::time::timeout(timeout, request.send())
                .await
                .map_err(|_| "Provider timeout".to_owned())?
                .map_err(|e| map_send_error(&e))?;
            if let Some(remote) = response.remote_addr() {
                if !is_public_ip(remote.ip()) {
                    return Err("Upstream connected to disallowed address".into());
                }
            }
            if matches!(
                response.status(),
                StatusCode::MOVED_PERMANENTLY
                    | StatusCode::FOUND
                    | StatusCode::SEE_OTHER
                    | StatusCode::TEMPORARY_REDIRECT
                    | StatusCode::PERMANENT_REDIRECT
            ) {
                if attempt == 5 {
                    return Err("Too many redirects".into());
                }
                let loc = response
                    .headers()
                    .get("Location")
                    .and_then(|v| v.to_str().ok())
                    .filter(|v| !v.is_empty() && is_valid_header_value(v))
                    .ok_or("Invalid redirect")?;
                url = url.join(loc).map_err(|_| "Invalid redirect")?;
                continue;
            }
            if !response.status().is_success() {
                return Err(format!("Provider HTTP {}", response.status().as_u16()));
            }
            return Ok(response);
        }
        Err("Provider unavailable".into())
    }

    async fn json_get(&self, path: &str, timeout_secs: u64) -> Result<Value> {
        let url = cinemana_url(path).ok_or("Invalid provider route")?;
        let base_timeout = Duration::from_secs(timeout_secs);
        let deadline = Instant::now() + Duration::from_secs(timeout_secs.saturating_add(3));
        let mut last_err = String::new();
        for attempt in 0..=2 {
            let remaining = deadline.saturating_duration_since(Instant::now());
            if remaining.is_zero() {
                break;
            }
            let attempt_timeout = remaining.min(base_timeout);
            let res = tokio::time::timeout(attempt_timeout, async {
                let response = self
                    .fetch(url.clone(), attempt_timeout, cinemana_host, None)
                    .await?;
                let bytes = limited_body(response, MAX_TEXT).await?;
                String::from_utf8(bytes).map_err(|_| "Invalid provider encoding".to_owned())
            })
            .await
            .map_err(|_| "Provider timeout".to_owned())
            .and_then(|inner| inner);
            match res {
                Ok(text) => {
                    return serde_json::from_str(&text)
                        .map_err(|_| "Invalid provider response".into());
                }
                Err(err) => {
                    let retryable = is_retryable_error(&err);
                    last_err = err;
                    if !retryable || attempt == 2 {
                        break;
                    }
                    let remaining_after = deadline.saturating_duration_since(Instant::now());
                    if remaining_after < MIN_RETRY_REMAINING {
                        break;
                    }
                    let base_backoff_ms = 250u64 * (1u64 << attempt);
                    let jitter_ms = (Instant::now().elapsed().subsec_nanos() as u64
                        ^ (attempt as u64 * 37))
                        % 76;
                    let sleep_for = Duration::from_millis(base_backoff_ms + jitter_ms)
                        .min(remaining_after.saturating_sub(Duration::from_secs(1)));
                    tokio::time::sleep(sleep_for).await;
                }
            }
        }
        Err(if last_err.is_empty() {
            "Provider timeout".to_owned()
        } else {
            last_err
        })
    }

    pub async fn request(&self, full_url: &str) -> ApiResponse {
        let url = match Url::parse(full_url)
            .or_else(|_| Url::parse(&format!("https://appassets.androidplatform.net{full_url}")))
        {
            Ok(v) => v,
            Err(_) => return ApiResponse::error(400, "Invalid request"),
        };
        let params: HashMap<String, String> = url.query_pairs().into_owned().collect();
        let get = |key: &str| params.get(key).map(String::as_str).unwrap_or("");
        let page = get("page").parse::<u32>().unwrap_or(1).clamp(1, 9999);
        let provider_page = page - 1;
        let path = url.path();
        if path == "/api/health" {
            let (cache_entries, cache_bytes) = {
                let cache = self.cache.lock().unwrap_or_else(|e| e.into_inner());
                (cache.entries.len(), cache.total_bytes)
            };
            return ApiResponse::ok(json!({
                "ok": true,
                "engine": "rust",
                "provider": "cinemana",
                "version": env!("CARGO_PKG_VERSION"),
                "uptimeSeconds": self.started.elapsed().as_secs(),
                "cacheEntries": cache_entries,
                "cacheBytes": cache_bytes
            }));
        }

        let (ttl, key) = match path {
            "/api/home" => (120, format!("home:{page}")),
            "/api/series" | "/api/episodes" => {
                let raw_genre = get("genre").trim();
                let genre = if raw_genre.is_empty() || raw_genre.eq_ignore_ascii_case("all") {
                    "all"
                } else {
                    if raw_genre.len() > 12 || !raw_genre.bytes().all(|b| b.is_ascii_digit()) {
                        return ApiResponse::error(400, "Invalid genre ID");
                    }
                    raw_genre
                };
                let sort = cinemana::normalize_sort_code(get("sort"), genre != "all");
                let prefix = if path == "/api/episodes" {
                    "movies"
                } else {
                    "series"
                };
                (300, format!("{prefix}:{page}:{sort}:{genre}"))
            }
            "/api/categories" => (3600, "categories:ar".into()),
            "/api/thumbnails" => {
                let id = get("id").trim();
                if id.is_empty() || !cinemana::is_valid_numeric_id(id) {
                    return ApiResponse::ok(json!({ "sheets": [], "isSuccess": true }));
                }
                (600, format!("thumbs:{id}"))
            }
            "/api/search" | "/api/search/title" => {
                let query = sanitize_search_query(get("q"));
                if query.is_empty() {
                    return ApiResponse::ok(json!({
                        "query": "",
                        "page": page,
                        "results": [],
                        "hasNext": false,
                        "nextPage": null,
                        "isSuccess": true
                    }));
                }
                (300, format!("search:{path}:{page}:{query}"))
            }
            "/api/series/detail" => {
                let Some(id) = cinemana::parse_id(get("url")) else {
                    return ApiResponse::error(400, "Invalid provider URL");
                };
                (600, format!("series:cinemana:{id}"))
            }
            "/api/episode/detail" => {
                let Some(id) = cinemana::parse_id(get("url")) else {
                    return ApiResponse::error(400, "Invalid provider URL");
                };
                (45, format!("episode:cinemana:{id}"))
            }
            "/api/similar" => {
                let Some(id) = cinemana::parse_id(get("url")) else {
                    return ApiResponse::error(400, "Invalid provider URL");
                };
                (600, format!("similar:cinemana:{id}"))
            }
            "/api/cinemana" => {
                let cpath = get("path");
                if !valid_cinemana_path(cpath) {
                    return ApiResponse::error(400, "Invalid provider request");
                }
                if cpath.starts_with("transcoddedFiles/") {
                    (45, format!("raw:{cpath}"))
                } else if cpath.starts_with("allVideoInfo/") || cpath.starts_with("videoSeason/") {
                    (300, format!("raw:{cpath}"))
                } else {
                    (120, format!("raw:{cpath}"))
                }
            }
            _ => return ApiResponse::error(404, "Unknown endpoint"),
        };

        let producer = || async {
            match path {
                "/api/home" => {
                    let s_path =
                        format!("latestSeries/level/0/itemsPerPage/24/page/{provider_page}/");
                    let m_path =
                        format!("latestMovies/level/0/itemsPerPage/24/page/{provider_page}/");
                    let (series, movies) =
                        tokio::join!(self.json_get(&s_path, 10), self.json_get(&m_path, 10));
                    match (series, movies) {
                        (Err(_), Err(e)) => Err(e),
                        (series, movies) => Ok(json!({
                            "series": series
                                .map(|v| cinemana::paginated(cards_from_rows(&cinemana::rows(&v)), page, "series", 24))
                                .unwrap_or_else(|e| json!({"page": page, "series": [], "hasNext": false, "error": e})),
                            "episodes": movies
                                .map(|v| cinemana::paginated(cards_from_rows(&cinemana::rows(&v)), page, "episodes", 24))
                                .unwrap_or_else(|e| json!({"page": page, "episodes": [], "hasNext": false, "error": e})),
                            "isSuccess": true
                        })),
                    }
                }
                "/api/series" | "/api/episodes" => {
                    let is_movie = path == "/api/episodes";
                    let kind_code = if is_movie { 1 } else { 2 };
                    let sort_param = get("sort");
                    let raw_genre = get("genre").trim();
                    let genre_param = if raw_genre.is_empty() || raw_genre.eq_ignore_ascii_case("all") {
                        ""
                    } else {
                        raw_genre
                    };
                    let out_key = if is_movie { "episodes" } else { "series" };
                    if !genre_param.is_empty() {
                        let orderby = cinemana::normalize_sort_code(sort_param, true);
                        let offset = (page - 1) * 30;
                        let c_path = format!(
                            "videosByCategory?categoryID={genre_param}&orderby={orderby}&videoKind={kind_code}&offset={offset}&level=0"
                        );
                        let data = self.json_get(&c_path, 10).await?;
                        let rows = data
                            .get("info")
                            .and_then(Value::as_array)
                            .cloned()
                            .unwrap_or_else(|| cinemana::rows(&data));
                        let cards = cards_from_rows(&rows);
                        Ok(cinemana::paginated(cards, page, out_key, 30))
                    } else {
                        let sort = cinemana::normalize_sort_code(sort_param, false);
                        let c_path = if sort == "desc" {
                            format!(
                                "{}/level/0/itemsPerPage/24/page/{provider_page}/",
                                if is_movie {
                                    "latestMovies"
                                } else {
                                    "latestSeries"
                                }
                            )
                        } else {
                            format!(
                                "video/V/2/itemsPerPage/24/level/0/videoKind/{kind_code}/sortParam/{sort}/pageNumber/{provider_page}"
                            )
                        };
                        let data = self.json_get(&c_path, 10).await?;
                        let cards = cards_from_rows(&cinemana::rows(&data));
                        Ok(cinemana::paginated(cards, page, out_key, 24))
                    }
                }
                "/api/categories" => {
                    let (main, sub) = tokio::join!(
                        self.json_get("mainCategories?lang=ar", 10),
                        self.json_get("subCategories?lang=ar", 10),
                    );
                    if let (Err(_), Err(e)) = (&main, &sub) {
                        return Err(e.clone());
                    }
                    let mut seen = std::collections::HashSet::new();
                    let mut cats = Vec::new();
                    for data in [main, sub].into_iter().flatten() {
                        for row in cinemana::rows(&data) {
                            let id = cinemana::text(&row, "nb");
                            let name = cinemana::first_text(&row, &["title", "ar_title", "en_title"]);
                            if cinemana::is_valid_numeric_id(&id)
                                && !name.is_empty()
                                && seen.insert(id.clone())
                            {
                                cats.push(json!({ "id": id, "name": name }));
                            }
                        }
                    }
                    Ok(json!({ "categories": cats, "isSuccess": true }))
                }
                "/api/thumbnails" => {
                    let id = get("id").trim();
                    let data = self
                        .json_get(&format!("video_thumbnails/video_id/{id}"), 10)
                        .await?;
                    let mut sheets: Vec<(u32, String, Value)> = data
                        .get("videoThumbnails")
                        .and_then(Value::as_array)
                        .map(|arr| {
                            arr.iter()
                                .filter_map(|s| {
                                    let h = cinemana::text(s, "height").parse::<u32>().unwrap_or(0);
                                    if !(68..=68_000).contains(&h) {
                                        return None;
                                    }
                                    let raw_url = cinemana::first_text(s, &["sprite_url", "url"]);
                                    let url = cinemana::clean_image_url(&raw_url);
                                    if !url.starts_with("https://") {
                                        return None;
                                    }
                                    let order =
                                        cinemana::text(s, "order").parse::<u32>().unwrap_or(0);
                                    let entry =
                                        json!({ "url": url, "rows": h / 68, "order": order });
                                    Some((order, url, entry))
                                })
                                .collect()
                        })
                        .unwrap_or_default();
                    sheets.sort_by(|a, b| a.0.cmp(&b.0).then(a.1.cmp(&b.1)));
                    let sorted: Vec<Value> = sheets.into_iter().map(|(_, _, v)| v).collect();
                    Ok(json!({ "sheets": sorted, "isSuccess": true }))
                }
                "/api/search/title" => {
                    let query = sanitize_search_query(get("q"));
                    let c_path = format!(
                        "video/V/2/itemsPerPage/20/video_title_search/{}/itemsPerPage/12/pageNumber/{provider_page}/level/0",
                        cinemana::search_keyword(&query)
                    );
                    let data = self.json_get(&c_path, 8).await?;
                    let items = cards_from_rows(&cinemana::rows(&data));
                    let mut result = cinemana::paginated(items, page, "results", 12);
                    result["query"] = json!(query);
                    Ok(result)
                }
                "/api/search" => {
                    let query = sanitize_search_query(get("q"));
                    let c_path = format!(
                        "video/V/2/itemsPerPage/20/video_title_search/{}/itemsPerPage/12/pageNumber/{provider_page}/level/0",
                        cinemana::search_keyword(&query)
                    );
                    let enc_q: String =
                        url::form_urlencoded::byte_serialize(query.as_bytes()).collect();
                    let adv_movies = format!(
                        "AdvancedSearch?level=0&type=movies&videoTitle={enc_q}&staffTitle={enc_q}&year=1900,2035&page={provider_page}"
                    );
                    let adv_series = format!(
                        "AdvancedSearch?level=0&type=series&videoTitle={enc_q}&staffTitle={enc_q}&year=1900,2035&page={provider_page}"
                    );
                    let (primary, movies_adv, series_adv) = tokio::join!(
                        self.json_get(&c_path, 10),
                        self.json_get(&adv_movies, 8),
                        self.json_get(&adv_series, 8),
                    );
                    if let (Err(primary_err), Err(_), Err(_)) = (&primary, &movies_adv, &series_adv) {
                        return Err(primary_err.clone());
                    }
                    let mut seen_urls = std::collections::HashSet::new();
                    let mut items: Vec<Value> = Vec::new();
                    let mut has_next_primary = false;
                    if let Ok(data) = primary {
                        let primary_rows = cinemana::rows(&data);
                        has_next_primary = primary_rows.len() >= 12;
                        for c in cards_from_rows(&primary_rows) {
                            let u = cinemana::text(&c, "url");
                            if !u.is_empty() && seen_urls.insert(u) {
                                items.push(c);
                            }
                        }
                    }
                    let mut has_next_adv = false;
                    for extra in [movies_adv, series_adv].into_iter().flatten() {
                        let extra_rows = cinemana::rows(&extra);
                        if extra_rows.len() >= 12 {
                            has_next_adv = true;
                        }
                        for c in cards_from_rows(&extra_rows) {
                            let u = cinemana::text(&c, "url");
                            if !u.is_empty() && seen_urls.insert(u) {
                                items.push(c);
                            }
                        }
                    }
                    let has_next = has_next_primary || has_next_adv;
                    Ok(json!({
                        "page": page,
                        "hasNext": has_next,
                        "nextPage": if has_next { Some(page + 1) } else { None },
                        "results": items,
                        "query": query,
                        "isSuccess": true
                    }))
                }
                "/api/series/detail" => {
                    let id = cinemana::parse_id(get("url")).ok_or("Invalid Cinemana ID")?;
                    let info_path = format!("allVideoInfo/id/{id}");
                    let season_path = format!("videoSeason/id/{id}");
                    let (info, season_data) = tokio::try_join!(
                        self.json_get(&info_path, 10),
                        self.json_get(&season_path, 10),
                    )?;
                    Ok(cinemana::normalize_series_detail(&info, &season_data))
                }
                "/api/episode/detail" => {
                    let id = cinemana::parse_id(get("url")).ok_or("Invalid Cinemana ID")?;
                    let info_path = format!("allVideoInfo/id/{id}");
                    let files_path = if get("fresh") == "1" {
                        let ts = std::time::SystemTime::now()
                            .duration_since(std::time::UNIX_EPOCH)
                            .map(|d| d.as_millis())
                            .unwrap_or(0);
                        format!("transcoddedFiles/id/{id}?_={ts}")
                    } else {
                        format!("transcoddedFiles/id/{id}")
                    };
                    let (info, files_data) = tokio::try_join!(
                        self.json_get(&info_path, 10),
                        self.json_get(&files_path, 10),
                    )?;
                    cinemana::normalize_episode_detail(&info, &files_data)
                }
                "/api/similar" => {
                    // NOTE: Cinemana's `relatedVideos/id/<id>` endpoint is broken upstream and
                    // returns the same hardcoded titles (Need for Speed / Lego Movie / Rio 2).
                    // Build real recommendations strictly matched by media kind and categories,
                    // with deterministic variety offset per item ID so different works get distinct lists.
                    let id = cinemana::parse_id(get("url")).ok_or("Invalid Cinemana ID")?;
                    let info_path = format!("allVideoInfo/id/{id}");
                    let info = self.json_get(&info_path, 10).await?;

                    let mut seen_urls = std::collections::HashSet::new();
                    let mut seen_roots = std::collections::HashSet::new();
                    let mut seen_titles = std::collections::HashSet::new();
                    let mut seen_imdb = std::collections::HashSet::new();

                    seen_urls.insert(format!("cinemana:{id}"));
                    let root = cinemana::root_id(&info);
                    if !root.is_empty() {
                        seen_roots.insert(format!("cinemana:{root}"));
                    }
                    for key in ["ar_title", "en_title", "other_title"] {
                        let v = cinemana::dedupe_key_title(&cinemana::text(&info, key));
                        if !v.is_empty() {
                            seen_titles.insert(v);
                        }
                    }
                    let primary_title = cinemana::dedupe_key_title(&cinemana::title(&info));
                    if !primary_title.is_empty() {
                        seen_titles.insert(primary_title);
                    }
                    let imdb = cinemana::extract_imdb_id(&cinemana::first_text(
                        &info,
                        &["imdbUrlRef", "imdbUrl", "imdbId"],
                    ));
                    if !imdb.is_empty() {
                        seen_imdb.insert(imdb);
                    }

                    let is_movie_item = cinemana::is_movie(&info);
                    let target_kind_code = if is_movie_item { 1u8 } else { 2u8 };
                    let target_media_type = if is_movie_item { "movie" } else { "series" };
                    let category_ids: Vec<String> = cinemana::extract_category_ids(&info)
                        .into_iter()
                        .filter(|cid| cid.len() <= 12 && cid.bytes().all(|b| b.is_ascii_digit()))
                        .collect();
                    let target_genres: std::collections::HashSet<String> =
                        cinemana::extract_genres(&info)
                            .into_iter()
                            .map(|g| g.to_lowercase())
                            .collect();

                    let id_num = id.parse::<u64>().unwrap_or(0);
                    let offset = ((id_num % 4) * 30) as u32;
                    let orderby = match id_num % 3 {
                        0 => "views_desc",
                        1 => "stars_desc",
                        _ => "r_desc",
                    };

                    let mut candidates: Vec<(i32, u32, String, Value)> = Vec::new();
                    let mut ingest = |cat_data: Value| -> usize {
                        let rows = cat_data
                            .get("info")
                            .and_then(Value::as_array)
                            .cloned()
                            .unwrap_or_else(|| cinemana::rows(&cat_data));
                        for row in rows {
                            let c = cinemana::card(&row);
                            if cinemana::text(&c, "mediaType") != target_media_type {
                                continue;
                            }
                            let u = cinemana::text(&c, "url");
                            if u.is_empty() || seen_urls.contains(&u) {
                                continue;
                            }
                            let r = cinemana::text(&c, "seriesUrl");
                            if !r.is_empty() && seen_roots.contains(&r) {
                                continue;
                            }
                            let im = cinemana::text(&c, "imdbId");
                            if !im.is_empty() && seen_imdb.contains(&im) {
                                continue;
                            }
                            let title_keys: Vec<String> =
                                ["title", "ar_title", "en_title", "other_title"]
                                    .iter()
                                    .map(|k| cinemana::dedupe_key_title(&cinemana::text(&c, k)))
                                    .filter(|k| !k.is_empty())
                                    .collect();
                            if title_keys.iter().any(|k| seen_titles.contains(k)) {
                                continue;
                            }
                            seen_urls.insert(u.clone());
                            if !r.is_empty() {
                                seen_roots.insert(r);
                            }
                            if !im.is_empty() {
                                seen_imdb.insert(im);
                            }
                            for k in title_keys {
                                seen_titles.insert(k);
                            }
                            let overlap = cinemana::extract_genres(&row)
                                .into_iter()
                                .filter(|g| target_genres.contains(&g.to_lowercase()))
                                .count() as i32;
                            let stars = cinemana::text(&c, "rating")
                                .parse::<f32>()
                                .ok()
                                .filter(|s| s.is_finite())
                                .unwrap_or(0.0)
                                .clamp(0.0, 10.0);
                            let score = overlap * 100 + (stars * 10.0).round() as i32;
                            let year_num =
                                cinemana::text(&c, "year").parse::<u32>().unwrap_or(0);
                            candidates.push((score, year_num, u, c));
                        }
                        candidates.len()
                    };

                    let mut count = 0usize;
                    match (category_ids.first(), category_ids.get(1)) {
                        (Some(c0), Some(c1)) => {
                            let p0 = format!(
                                "videosByCategory?categoryID={c0}&orderby={orderby}&videoKind={target_kind_code}&offset={offset}&level=0"
                            );
                            let p1 = format!(
                                "videosByCategory?categoryID={c1}&orderby={orderby}&videoKind={target_kind_code}&offset={offset}&level=0"
                            );
                            let (r0, r1) =
                                tokio::join!(self.json_get(&p0, 8), self.json_get(&p1, 8));
                            if let Ok(d0) = r0 {
                                count = ingest(d0);
                            }
                            if let Ok(d1) = r1 {
                                count = ingest(d1);
                            }
                        }
                        (Some(c0), None) => {
                            let p0 = format!(
                                "videosByCategory?categoryID={c0}&orderby={orderby}&videoKind={target_kind_code}&offset={offset}&level=0"
                            );
                            if let Ok(d0) = self.json_get(&p0, 8).await {
                                count = ingest(d0);
                            }
                        }
                        _ => {}
                    }
                    // Fallback to offset=0 if rotating offset yields sparse results
                    if offset > 0 && count < 8 {
                        if let Some(cat_id) = category_ids.first() {
                            let fallback = format!(
                                "videosByCategory?categoryID={cat_id}&orderby=stars_desc&videoKind={target_kind_code}&offset=0&level=0"
                            );
                            if let Ok(d) = self.json_get(&fallback, 8).await {
                                let _ = ingest(d);
                            }
                        }
                    }

                    candidates.sort_by(|a, b| {
                        b.0.cmp(&a.0)
                            .then(b.1.cmp(&a.1))
                            .then(a.2.cmp(&b.2))
                    });
                    let items: Vec<Value> = candidates
                        .into_iter()
                        .take(14)
                        .map(|(_, _, _, c)| c)
                        .collect();

                    Ok(json!({
                        "results": items,
                        "isSuccess": true
                    }))
                }
                "/api/cinemana" => {
                    self.json_get(get("path"), 10)
                        .await
                        .map_err(|_| "cinemana_unavailable".to_owned())
                }
                _ => Err("Unknown endpoint".into()),
            }
        };

        let result = self
            .cached(key, ttl, get("fresh") == "1", producer)
            .await;
        match result {
            Ok(value) => ApiResponse::ok(value),
            Err(error) => {
                ApiResponse::error(if path == "/api/cinemana" { 503 } else { 502 }, &error)
            }
        }
    }

    pub async fn open(&self, full_url: &str, range: Option<&str>) -> Result<OpenResponse> {
        let request = Url::parse(full_url)
            .or_else(|_| Url::parse(&format!("https://appassets.androidplatform.net{full_url}")))
            .map_err(|_| "Invalid request")?;
        let query: HashMap<String, String> = request.query_pairs().into_owned().collect();
        let target = query.get("url").ok_or("Missing media URL")?;
        if request.path() == "/api/cinemana/subtitle" {
            let url = safe_subtitle(target).ok_or("Invalid subtitle URL")?;
            let response = self
                .fetch(url, Duration::from_secs(8), subtitle_host, None)
                .await?;
            let bytes = tokio::time::timeout(
                Duration::from_secs(8),
                limited_body(response, MAX_SUBTITLE_BYTES),
            )
            .await
            .map_err(|_| "Subtitle timeout")??;
            return Ok(OpenResponse::bytes(200, "text/vtt; charset=utf-8", bytes));
        }
        if request.path() != "/api/media" {
            return Err("Unsupported stream request".into());
        }
        let url = safe_media(target).ok_or("Invalid media URL")?;
        let effective_range = if url.path().to_ascii_lowercase().ends_with(".m3u8") {
            None
        } else {
            range
        };
        let response = self
            .fetch(url, Duration::from_secs(12), media_host, effective_range)
            .await?;
        let status = response.status().as_u16();
        let mime = response
            .headers()
            .get("Content-Type")
            .and_then(|s| s.to_str().ok())
            .filter(|s| is_valid_header_value(s))
            .unwrap_or("video/mp2t")
            .split(';')
            .next()
            .unwrap_or("video/mp2t")
            .trim()
            .to_owned();
        let mut headers = BTreeMap::from([("Cache-Control".into(), "no-store".into())]);
        let has_content_encoding = response.headers().get("Content-Encoding").is_some();
        for name in ["Content-Range", "Accept-Ranges"] {
            if let Some(value) = response
                .headers()
                .get(name)
                .and_then(|v| v.to_str().ok())
                .filter(|v| is_valid_header_value(v))
            {
                headers.insert(name.into(), value.trim().into());
            }
        }
        if !has_content_encoding {
            if let Some(cl) = response
                .headers()
                .get("Content-Length")
                .and_then(|v| v.to_str().ok())
                .map(str::trim)
                .filter(|v| !v.is_empty() && v.bytes().all(|b| b.is_ascii_digit()))
            {
                headers.insert("Content-Length".into(), cl.into());
            }
        }
        if mime.to_ascii_lowercase().contains("mpegurl")
            || response.url().path().to_ascii_lowercase().ends_with(".m3u8")
        {
            let base = response.url().clone();
            let text = String::from_utf8(
                tokio::time::timeout(
                    Duration::from_secs(12),
                    limited_body(response, MAX_PLAYLIST_BYTES),
                )
                .await
                .map_err(|_| "Playlist timeout")??,
            )
            .map_err(|_| "Invalid playlist")?;
            return Ok(OpenResponse::bytes(
                200,
                "application/vnd.apple.mpegurl",
                rewrite_playlist(&text, &base)?.into_bytes(),
            ));
        }
        Ok(OpenResponse {
            status,
            mime,
            headers,
            body: StreamBody::Network {
                response,
                pending: Vec::new(),
                offset: 0,
            },
        })
    }
}

fn cards_from_rows(rows: &[Value]) -> Vec<Value> {
    rows.iter()
        .map(cinemana::card)
        .filter(|c| !cinemana::text(c, "url").is_empty())
        .collect()
}

fn cacheable(value: &Value) -> bool {
    value.get("error").is_none()
        && value.get("isSuccess") != Some(&Value::Bool(false))
        && ["episodes", "series"].iter().all(|key| {
            value
                .get(key)
                .map(|child| !child.is_object() || child.get("error").is_none())
                .unwrap_or(true)
        })
}

pub struct ApiResponse {
    pub status: u16,
    pub value: Value,
}

impl ApiResponse {
    fn ok(value: Value) -> Self {
        Self { status: 200, value }
    }
    fn error(status: u16, message: &str) -> Self {
        Self {
            status,
            value: json!({ "error": message, "isSuccess": false }),
        }
    }
}

pub struct OpenResponse {
    pub status: u16,
    pub mime: String,
    pub headers: BTreeMap<String, String>,
    pub body: StreamBody,
}

impl OpenResponse {
    fn bytes(status: u16, mime: &str, bytes: Vec<u8>) -> Self {
        let len = bytes.len();
        Self {
            status,
            mime: mime.into(),
            headers: BTreeMap::from([
                ("Cache-Control".into(), "no-store".into()),
                ("Content-Length".into(), len.to_string()),
            ]),
            body: StreamBody::Bytes(Cursor::new(bytes)),
        }
    }
}

pub enum StreamBody {
    Bytes(Cursor<Vec<u8>>),
    Network {
        response: Response,
        pending: Vec<u8>,
        offset: usize,
    },
}

impl StreamBody {
    pub async fn read(&mut self, size: usize) -> Result<Vec<u8>> {
        let size = size.clamp(1, 262_144);
        match self {
            StreamBody::Bytes(cursor) => {
                let mut bytes = vec![0; size];
                let n = cursor.read(&mut bytes).map_err(|_| "Read failed")?;
                bytes.truncate(n);
                Ok(bytes)
            }
            StreamBody::Network {
                response,
                pending,
                offset,
            } => {
                while *offset >= pending.len() {
                    pending.clear();
                    *offset = 0;
                    match tokio::time::timeout(Duration::from_secs(20), response.chunk())
                        .await
                        .map_err(|_| "Media read timeout")?
                        .map_err(|_| "Media read failed")?
                    {
                        Some(chunk) if chunk.is_empty() => continue,
                        Some(chunk) => {
                            *pending = chunk.to_vec();
                            *offset = 0;
                        }
                        None => return Ok(Vec::new()),
                    }
                }
                let end = (*offset + size).min(pending.len());
                let bytes = pending[*offset..end].to_vec();
                *offset = end;
                if *offset >= pending.len() {
                    pending.clear();
                    *offset = 0;
                }
                Ok(bytes)
            }
        }
    }
}

async fn limited_body(mut response: Response, limit: usize) -> Result<Vec<u8>> {
    if let Some(cl) = response.content_length() {
        if cl > limit as u64 {
            return Err("Provider response too large".into());
        }
    }
    let initial_cap = response
        .content_length()
        .map(|cl| (cl as usize).min(limit).min(64 * 1024))
        .unwrap_or(0);
    let mut result = Vec::with_capacity(initial_cap);
    while let Some(chunk) = response.chunk().await.map_err(|_| "Provider read failed")? {
        if result.len().saturating_add(chunk.len()) > limit {
            return Err("Provider response too large".into());
        }
        result.extend_from_slice(&chunk);
    }
    Ok(result)
}
