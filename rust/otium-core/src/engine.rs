//! Shared Cinemana engine: singleflight caching, SSRF-safe fetching, and media streaming proxy.

use crate::{
    providers::cinemana,
    security::{
        cinemana_host, cinemana_url, is_public_ip, media_host, rewrite_playlist, safe_media,
        safe_subtitle, subtitle_host, valid_cinemana_path, Result,
    },
};
use reqwest::{Client, Response};
use serde_json::{json, Value};
use std::{
    collections::{BTreeMap, HashMap},
    io::{Cursor, Read},
    sync::{Arc, Mutex, OnceLock},
    time::{Duration, Instant},
};
use tokio::sync::Mutex as AsyncMutex;
use url::Url;

const USER_AGENT: &str = "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
const MAX_TEXT: usize = 8 * 1024 * 1024;
const MAX_CACHE: usize = 240;

type Flight = Arc<AsyncMutex<Option<Result<Value>>>>;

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
}

pub struct Engine {
    client: Client,
    pub(crate) cache: Mutex<HashMap<String, Entry>>,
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
            .redirect(reqwest::redirect::Policy::none())
            .build()
            .expect("HTTP client");
        Self {
            client,
            cache: Mutex::new(HashMap::new()),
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
        cache.retain(|_, e| e.expires > Instant::now());
        if cache.len() > 80 {
            let mut order: Vec<_> = cache.iter().map(|(k, e)| (k.clone(), e.created)).collect();
            order.sort_by_key(|(_, t)| *t);
            for (key, _) in order.into_iter().take(cache.len() - 60) {
                cache.remove(&key);
            }
        }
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
        if fresh {
            self.cache
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .remove(&key);
        }
        let stale_fallback = {
            let cache = self.cache.lock().unwrap_or_else(|e| e.into_inner());
            if let Some(entry) = cache.get(&key) {
                if entry.expires > Instant::now() {
                    return Ok(entry.data.clone());
                }
                Some(entry.data.clone())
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
        if let Some(result) = guard.as_ref() {
            return result.clone();
        }
        let ready = self
            .cache
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .get(&key)
            .filter(|e| e.expires > Instant::now())
            .map(|entry| entry.data.clone());
        let result = if let Some(data) = ready {
            Ok(data)
        } else {
            producer().await
        };
        if let Some(data) = result.as_ref().ok().filter(|data| cacheable(data)) {
            let mut cache = self.cache.lock().unwrap_or_else(|e| e.into_inner());
            cache.retain(|_, entry| entry.expires > Instant::now());
            if cache.len() >= MAX_CACHE {
                if let Some(oldest) = cache
                    .iter()
                    .min_by_key(|(_, e)| e.created)
                    .map(|(k, _)| k.clone())
                {
                    cache.remove(&oldest);
                }
            }
            cache.insert(
                key.clone(),
                Entry {
                    data: data.clone(),
                    created: Instant::now(),
                    expires: Instant::now() + Duration::from_secs(ttl),
                },
            );
        }
        if result.is_err() {
            let allow_stale = key.starts_with("home:")
                || key.starts_with("series:")
                || key.starts_with("movies:")
                || key.starts_with("search:")
                || key.starts_with("similar:");
            if allow_stale {
                if let Some(stale) = stale_fallback {
                    *guard = Some(Ok(stale.clone()));
                    return Ok(stale);
                }
            }
        }
        *guard = Some(result.clone());
        result
    }

    async fn verify_public_dns(&self, url: &Url) -> Result<()> {
        let host = url.host_str().ok_or("Missing host")?;
        if let Ok(ip) = host.parse::<std::net::IpAddr>() {
            if !is_public_ip(ip) {
                return Err("Disallowed private IP address".into());
            }
            return Ok(());
        }
        let port = url.port_or_known_default().unwrap_or(443);
        let addrs = tokio::time::timeout(
            Duration::from_secs(5),
            tokio::net::lookup_host((host, port)),
        )
        .await
        .map_err(|_| "Provider DNS resolution timeout".to_owned())?
        .map_err(|_| "Provider DNS resolution failed".to_owned())?;
        let mut any = false;
        for addr in addrs {
            any = true;
            if !is_public_ip(addr.ip()) {
                return Err("Resolved IP belongs to disallowed network".into());
            }
        }
        if !any {
            return Err("Provider host has no addresses".into());
        }
        Ok(())
    }

    async fn fetch(
        &self,
        mut url: Url,
        timeout: u64,
        allowed: fn(&Url) -> bool,
        range: Option<&str>,
    ) -> Result<Response> {
        for attempt in 0..=5 {
            if !allowed(&url) {
                return Err("Unsupported upstream URL".into());
            }
            self.verify_public_dns(&url).await?;
            let mut request = self
                .client
                .get(url.clone())
                .header("Accept-Language", "ar,en-US;q=0.9,en;q=0.8")
                .header("Origin", "https://cinemana.shabakaty.com")
                .header("Referer", "https://cinemana.shabakaty.com/");
            if let Some(value) = range {
                request = request.header("Range", value);
            }
            let response = tokio::time::timeout(Duration::from_secs(timeout), request.send())
                .await
                .map_err(|_| "Provider timeout".to_owned())?
                .map_err(|_| "Provider unavailable".to_owned())?;
            if let Some(remote) = response.remote_addr() {
                if !is_public_ip(remote.ip()) {
                    return Err("Upstream connected to disallowed address".into());
                }
            }
            if response.status().is_redirection() {
                if attempt == 5 {
                    return Err("Too many redirects".into());
                }
                url = url
                    .join(
                        response
                            .headers()
                            .get("Location")
                            .and_then(|v| v.to_str().ok())
                            .ok_or("Invalid redirect")?,
                    )
                    .map_err(|_| "Invalid redirect")?;
                continue;
            }
            if !response.status().is_success() {
                return Err(format!("Provider HTTP {}", response.status().as_u16()));
            }
            return Ok(response);
        }
        Err("Provider unavailable".into())
    }

    async fn json_get(&self, path: &str, timeout: u64) -> Result<Value> {
        let url = cinemana_url(path).ok_or("Invalid provider route")?;
        let mut last_err = String::new();
        for attempt in 0..=2 {
            let res = tokio::time::timeout(Duration::from_secs(timeout), async {
                let response = self.fetch(url.clone(), timeout, cinemana_host, None).await?;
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
                    let retryable = err == "Provider timeout"
                        || err == "Provider unavailable"
                        || err.starts_with("Provider HTTP 5");
                    last_err = err;
                    if !retryable || attempt == 2 {
                        break;
                    }
                    let backoff_ms = 250 * (1u64 << attempt);
                    tokio::time::sleep(Duration::from_millis(backoff_ms)).await;
                }
            }
        }
        Err(last_err)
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
            return ApiResponse::ok(json!({
                "ok": true,
                "engine": "rust",
                "provider": "cinemana",
                "version": env!("CARGO_PKG_VERSION"),
                "uptimeSeconds": self.started.elapsed().as_secs(),
                "cacheEntries": self.cache.lock().unwrap_or_else(|e| e.into_inner()).len()
            }));
        }

        let (ttl, key) = match path {
            "/api/home" => (120, format!("home:{page}")),
            "/api/series" => (
                300,
                format!("series:{page}:{}:{}", get("sort"), get("genre")),
            ),
            "/api/episodes" => (
                300,
                format!("movies:{page}:{}:{}", get("sort"), get("genre")),
            ),
            "/api/categories" => (3600, "categories:ar".into()),
            "/api/thumbnails" => (600, format!("thumbs:{}", get("id"))),
            "/api/search" | "/api/search/title" => (300, format!("search:{}:{page}:{}", path, get("q").trim())),
            "/api/series/detail" => (600, format!("series:{}", get("url"))),
            "/api/episode/detail" => (45, format!("episode:{}", get("url"))),
            "/api/similar" => (600, format!("similar:{}", get("url"))),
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

        if (path.ends_with("/detail") || path == "/api/similar")
            && cinemana::parse_id(get("url")).is_none()
        {
            return ApiResponse::error(400, "Invalid provider URL");
        }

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
                                .map(|v| cinemana::paginated(cinemana::rows(&v).iter().map(cinemana::card).collect(), page, "series", 24))
                                .unwrap_or_else(|e| json!({"page": page, "series": [], "hasNext": false, "error": e})),
                            "episodes": movies
                                .map(|v| cinemana::paginated(cinemana::rows(&v).iter().map(cinemana::card).collect(), page, "episodes", 24))
                                .unwrap_or_else(|e| json!({"page": page, "episodes": [], "hasNext": false, "error": e})),
                            "isSuccess": true
                        })),
                    }
                }
                "/api/series" | "/api/episodes" => {
                    let is_movie = path == "/api/episodes";
                    let kind_code = if is_movie { 1 } else { 2 };
                    let sort_param = get("sort");
                    let genre_param = get("genre");
                    let key = if is_movie { "episodes" } else { "series" };
                    if !genre_param.is_empty() && genre_param != "all" {
                        let orderby = cinemana::normalize_sort_code(sort_param, true);
                        let offset = (page - 1) * 30;
                        let c_path = format!(
                            "videosByCategory?categoryID={}&orderby={orderby}&videoKind={kind_code}&offset={offset}&level=0",
                            url::form_urlencoded::byte_serialize(genre_param.as_bytes())
                                .collect::<String>()
                        );
                        let data = self.json_get(&c_path, 10).await?;
                        let cards: Vec<Value> = data["info"]
                            .as_array()
                            .map(|arr| arr.iter().map(cinemana::card).collect())
                            .unwrap_or_default();
                        Ok(cinemana::paginated(cards, page, key, 30))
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
                        let cards: Vec<Value> =
                            cinemana::rows(&data).iter().map(cinemana::card).collect();
                        Ok(cinemana::paginated(cards, page, key, 24))
                    }
                }
                "/api/categories" => {
                    let (main, sub) = tokio::join!(
                        self.json_get("mainCategories?lang=ar", 10),
                        self.json_get("subCategories?lang=ar", 10),
                    );
                    let mut seen = std::collections::HashSet::new();
                    let mut cats = Vec::new();
                    for data in [main, sub].into_iter().flatten() {
                        for row in cinemana::rows(&data) {
                            let id = cinemana::text(&row, "nb");
                            let name = cinemana::first_text(&row, &["title", "ar_title", "en_title"]);
                            if !id.is_empty() && !name.is_empty() && seen.insert(id.clone()) {
                                cats.push(json!({ "id": id, "name": name }));
                            }
                        }
                    }
                    Ok(json!({ "categories": cats, "isSuccess": true }))
                }
                "/api/thumbnails" => {
                    let id = get("id");
                    if id.is_empty() || !id.bytes().all(|b| b.is_ascii_digit()) {
                        return Ok(json!({ "sheets": [], "isSuccess": true }));
                    }
                    let data = self
                        .json_get(&format!("video_thumbnails/video_id/{id}"), 10)
                        .await?;
                    let sheets: Vec<Value> = data["videoThumbnails"]
                        .as_array()
                        .map(|arr| {
                            arr.iter()
                                .filter_map(|s| {
                                    let h = cinemana::text(s, "height").parse::<u32>().unwrap_or(0);
                                    if h < 68 {
                                        return None;
                                    }
                                    let raw_url = cinemana::first_text(s, &["sprite_url", "url"]);
                                    let url = cinemana::clean_image_url(&raw_url);
                                    if url.is_empty() {
                                        return None;
                                    }
                                    let order =
                                        cinemana::text(s, "order").parse::<u32>().unwrap_or(0);
                                    Some(json!({ "url": url, "rows": h / 68, "order": order }))
                                })
                                .collect()
                        })
                        .unwrap_or_default();
                    Ok(json!({ "sheets": sheets, "isSuccess": true }))
                }
                "/api/search/title" => {
                    let query = get("q").trim().chars().take(120).collect::<String>();
                    if query.is_empty() {
                        return Ok(json!({
                            "query": "",
                            "page": page,
                            "results": [],
                            "hasNext": false,
                            "nextPage": null,
                            "isSuccess": true
                        }));
                    }
                    let c_path = format!(
                        "video/V/2/itemsPerPage/20/video_title_search/{}/itemsPerPage/12/pageNumber/{provider_page}/level/0",
                        cinemana::search_keyword(&query)
                    );
                    let data = self.json_get(&c_path, 8).await?;
                    let items: Vec<Value> = cinemana::rows(&data).iter().map(cinemana::card).collect();
                    let mut result = cinemana::paginated(items, page, "results", 12);
                    result["query"] = json!(query);
                    Ok(result)
                }
                "/api/search" => {
                    let query = get("q").trim().chars().take(120).collect::<String>();
                    if query.is_empty() {
                        return Ok(json!({
                            "query": "",
                            "page": page,
                            "results": [],
                            "hasNext": false,
                            "nextPage": null,
                            "isSuccess": true
                        }));
                    }
                    let c_path = format!(
                        "video/V/2/itemsPerPage/20/video_title_search/{}/itemsPerPage/12/pageNumber/{provider_page}/level/0",
                        cinemana::search_keyword(&query)
                    );
                    let enc_q: String =
                        url::form_urlencoded::byte_serialize(query.as_bytes()).collect();
                    let adv_movies = format!(
                        "AdvancedSearch?level=0&type=movies&videoTitle={enc_q}&staffTitle={enc_q}&year=1900,2030&page={provider_page}"
                    );
                    let adv_series = format!(
                        "AdvancedSearch?level=0&type=series&videoTitle={enc_q}&staffTitle={enc_q}&year=1900,2030&page={provider_page}"
                    );
                    let (primary, movies_adv, series_adv) = tokio::join!(
                        self.json_get(&c_path, 10),
                        self.json_get(&adv_movies, 8),
                        self.json_get(&adv_series, 8),
                    );
                    let data = primary?;
                    let mut seen_urls = std::collections::HashSet::new();
                    let mut items: Vec<Value> = Vec::new();
                    let primary_rows = cinemana::rows(&data);
                    let has_next_primary = primary_rows.len() >= 12;
                    for row in primary_rows {
                        let c = cinemana::card(&row);
                        let u = cinemana::text(&c, "url");
                        if !u.is_empty() && seen_urls.insert(u) {
                            items.push(c);
                        }
                    }
                    let mut has_next_adv = false;
                    for extra in [movies_adv, series_adv].into_iter().flatten() {
                        let extra_rows = cinemana::rows(&extra);
                        if extra_rows.len() >= 12 {
                            has_next_adv = true;
                        }
                        for row in extra_rows {
                            let c = cinemana::card(&row);
                            let u = cinemana::text(&c, "url");
                            if !u.is_empty() && seen_urls.insert(u) {
                                items.push(c);
                            }
                        }
                    }
                    let has_next = has_next_primary || has_next_adv;
                    let result = json!({
                        "page": page,
                        "hasNext": has_next,
                        "nextPage": if has_next { Some(page + 1) } else { None },
                        "results": items,
                        "query": query,
                        "isSuccess": true
                    });
                    Ok(result)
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
                    if !root.is_empty() && root != "0" {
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

                    let is_movie = cinemana::text(&info, "kind") == "1"
                        || (cinemana::text(&info, "rootSeries") == "0"
                            && cinemana::text(&info, "kind") != "2");
                    let target_kind_code = if is_movie { 1u8 } else { 2u8 };
                    let target_media_type = if is_movie { "movie" } else { "series" };
                    let category_ids = cinemana::extract_category_ids(&info);
                    let target_genres: std::collections::HashSet<String> = cinemana::extract_genres(&info)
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

                    let mut candidates: Vec<(i32, Value)> = Vec::new();
                    let mut fetch_paths = Vec::new();
                    for cat_id in category_ids.iter().take(2) {
                        let enc_cat: String =
                            url::form_urlencoded::byte_serialize(cat_id.as_bytes()).collect();
                        fetch_paths.push(format!(
                            "videosByCategory?categoryID={enc_cat}&orderby={orderby}&videoKind={target_kind_code}&offset={offset}&level=0"
                        ));
                    }
                    // Fallback to offset=0 if rotating offset yields sparse results
                    if offset > 0 {
                        if let Some(cat_id) = category_ids.first() {
                            let enc_cat: String =
                                url::form_urlencoded::byte_serialize(cat_id.as_bytes()).collect();
                            fetch_paths.push(format!(
                                "videosByCategory?categoryID={enc_cat}&orderby=stars_desc&videoKind={target_kind_code}&offset=0&level=0"
                            ));
                        }
                    }

                    for path in fetch_paths {
                        let Ok(cat_data) = self.json_get(&path, 8).await else {
                            continue;
                        };
                        let rows = cat_data["info"]
                            .as_array()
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
                            let tkey = cinemana::dedupe_key_title(&cinemana::text(&c, "title"));
                            if !tkey.is_empty() && seen_titles.contains(&tkey) {
                                continue;
                            }
                            seen_urls.insert(u);
                            if !r.is_empty() {
                                seen_roots.insert(r);
                            }
                            if !im.is_empty() {
                                seen_imdb.insert(im);
                            }
                            if !tkey.is_empty() {
                                seen_titles.insert(tkey);
                            }
                            let overlap = cinemana::extract_genres(&row)
                                .into_iter()
                                .filter(|g| target_genres.contains(&g.to_lowercase()))
                                .count() as i32;
                            let stars = cinemana::text(&c, "rating")
                                .parse::<f32>()
                                .unwrap_or(0.0);
                            let score = overlap * 100 + (stars * 10.0) as i32;
                            candidates.push((score, c));
                        }
                    }

                    candidates.sort_by_key(|a| std::cmp::Reverse(a.0));
                    let items: Vec<Value> = candidates
                        .into_iter()
                        .take(14)
                        .map(|(_, c)| c)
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
            let response = self.fetch(url, 8, subtitle_host, None).await?;
            let bytes = tokio::time::timeout(
                Duration::from_secs(8),
                limited_body(response, 2 * 1024 * 1024),
            )
            .await
            .map_err(|_| "Subtitle timeout")??;
            return Ok(OpenResponse::bytes(200, "text/vtt", bytes));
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
        let response = self.fetch(url, 12, media_host, effective_range).await?;
        let status = response.status().as_u16();
        let mime = response
            .headers()
            .get("Content-Type")
            .and_then(|s| s.to_str().ok())
            .unwrap_or("video/mp2t")
            .split(';')
            .next()
            .unwrap_or("video/mp2t")
            .to_owned();
        let mut headers = BTreeMap::from([("Cache-Control".into(), "no-store".into())]);
        for name in ["Content-Range", "Accept-Ranges"] {
            if let Some(value) = response.headers().get(name).and_then(|v| v.to_str().ok()) {
                headers.insert(name.into(), value.into());
            }
        }
        if mime.to_lowercase().contains("mpegurl") || response.url().path().ends_with(".m3u8") {
            let base = response.url().clone();
            let text = String::from_utf8(
                tokio::time::timeout(Duration::from_secs(12), limited_body(response, MAX_TEXT))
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
        Self {
            status,
            mime: mime.into(),
            headers: BTreeMap::from([("Cache-Control".into(), "no-store".into())]),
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
                if *offset >= pending.len() {
                    match tokio::time::timeout(Duration::from_secs(20), response.chunk())
                        .await
                        .map_err(|_| "Media read timeout")?
                        .map_err(|_| "Media read failed")?
                    {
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
                Ok(bytes)
            }
        }
    }
}

async fn limited_body(mut response: Response, limit: usize) -> Result<Vec<u8>> {
    let mut result = Vec::new();
    while let Some(chunk) = response.chunk().await.map_err(|_| "Provider read failed")? {
        if result.len() + chunk.len() > limit {
            return Err("Provider response too large".into());
        }
        result.extend_from_slice(&chunk);
    }
    Ok(result)
}
