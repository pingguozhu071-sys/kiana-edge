//! Kiana Core - High-performance crawler engine in Rust
//!
//! Architecture:
//! - HTTP client (ureq) with TLS via rustls
//! - HTML parser (scraper) for link/text extraction
//! - Bloom filter URL frontier for dedup
//! - JNI bridge for Kotlin communication
//! - Channel-based async task dispatch

use std::sync::{Arc, Mutex, OnceLock};
use std::ptr::null_mut;

use jni::{JavaVM, JNIEnv};
use jni::objects::{JClass, JObject, JString, JValue};
use jni::sys::{jint, jlong, jstring, JNI_VERSION_1_6};
use log::LevelFilter;

mod http;
mod parser;
mod frontier;
mod jni_bridge;

use frontier::UrlFrontier;
use http::HttpClient;
use jni_bridge::JniCallback;

/// Global JavaVM pointer, set in JNI_OnLoad
static JAVA_VM: OnceLock<JavaVM> = OnceLock::new();

/// Global crawler state
struct CrawlerState {
    frontier: Arc<Mutex<UrlFrontier>>,
    http_client: Arc<HttpClient>,
    callback: Arc<Mutex<Option<JniCallback>>>,
    running: Arc<std::sync::atomic::AtomicBool>,
    stats: Arc<Mutex<CrawlStats>>,
}

#[derive(Default, Clone)]
struct CrawlStats {
    total_requests: u64,
    successful: u64,
    failed: u64,
    bytes_downloaded: u64,
    urls_queued: u64,
    urls_seen: u64,
    elapsed_ms: u64,
    start_time: Option<std::time::Instant>,
}

impl CrawlStats {
    fn requests_per_second(&self) -> f64 {
        if self.elapsed_ms == 0 {
            return 0.0;
        }
        (self.total_requests as f64) / (self.elapsed_ms as f64 / 1000.0)
    }
}

static CRAWLER_STATE: OnceLock<CrawlerState> = OnceLock::new();

/// Initialize the crawler state
fn ensure_state() -> &'static CrawlerState {
    CRAWLER_STATE.get_or_init(|| CrawlerState {
        frontier: Arc::new(Mutex::new(UrlFrontier::new(1_000_000))),
        http_client: Arc::new(HttpClient::new()),
        callback: Arc::new(Mutex::new(None)),
        running: Arc::new(std::sync::atomic::AtomicBool::new(false)),
        stats: Arc::new(Mutex::new(CrawlStats::default())),
    })
}

/// Called when the native library is loaded by the JVM
#[no_mangle]
pub extern "system" fn JNI_OnLoad(vm: JavaVM, _env: JNIEnv) -> jint {
    // Save the JavaVM for cross-thread callbacks
    let _ = JAVA_VM.set(vm);

    // Initialize Android logger
    android_logger::init_once(
        android_logger::Config::default()
            .with_tag("KianaCore")
            .with_max_level(LevelFilter::Info),
    );

    log::info!("Kiana Core engine loaded (Rust)");

    JNI_VERSION_1_6
}

// ============================================================================
// JNI Exported Functions
// ============================================================================

/// Start a crawl session
/// Called from Kotlin: external fun nativeStartCrawl(config: String): Long
#[no_mangle]
pub extern "system" fn Java_com_kiana_crawler_bridge_RustBridge_nativeStartCrawl(
    mut env: JNIEnv,
    _class: JClass,
    config_json: JString,
    callback_obj: JObject,
) -> jlong {
    let config: String = env.get_string(&config_json)
        .map(|s| s.into())
        .unwrap_or_default();

    log::info!("Starting crawl with config: {}", &config[..config.len().min(200)]);

    let state = ensure_state();

    // Save callback object
    let callback = JniCallback::new(&mut env, &callback_obj);
    *state.callback.lock().unwrap() = Some(callback);

    // Parse config
    let task: CrawlConfig = serde_json::from_str(&config).unwrap_or_default();
    let start_url = task.url.clone();

    // Reset stats
    {
        let mut stats = state.stats.lock().unwrap();
        *stats = CrawlStats {
            start_time: Some(std::time::Instant::now()),
            urls_queued: 1,
            ..Default::default()
        };
    }

    // Add seed URL to frontier
    {
        let mut frontier = state.frontier.lock().unwrap();
        frontier.clear();
        frontier.add_url(&start_url, 0);
    }

    // Set running flag
    state.running.store(true, std::sync::atomic::Ordering::SeqCst);

    // Spawn crawler thread
    let state_ref = unsafe { &*(state as *const CrawlerState) };
    let task_clone = task;
    std::thread::spawn(move || {
        run_crawl(state_ref, task_clone);
    });

    // Return a session ID (simple timestamp-based)
    let session_id = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as jlong)
        .unwrap_or(0);

    session_id
}

/// Stop the current crawl
#[no_mangle]
pub extern "system" fn Java_com_kiana_crawler_bridge_RustBridge_nativeStopCrawl(
    _env: JNIEnv,
    _class: JClass,
) {
    let state = ensure_state();
    state.running.store(false, std::sync::atomic::Ordering::SeqCst);
    log::info!("Crawl stop requested");
}

/// Get current crawl statistics as JSON
#[no_mangle]
pub extern "system" fn Java_com_kiana_crawler_bridge_RustBridge_nativeGetStats(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let state = ensure_state();
    let stats = state.stats.lock().unwrap();

    let elapsed = stats.start_time
        .map(|t| t.elapsed().as_millis() as u64)
        .unwrap_or(0);

    let json = serde_json::json!({
        "total_requests": stats.total_requests,
        "successful": stats.successful,
        "failed": stats.failed,
        "bytes_downloaded": stats.bytes_downloaded,
        "urls_queued": stats.urls_queued,
        "urls_seen": stats.urls_seen,
        "elapsed_ms": elapsed,
        "requests_per_second": if elapsed > 0 {
            (stats.total_requests as f64) / (elapsed as f64 / 1000.0)
        } else { 0.0 },
        "running": state.running.load(std::sync::atomic::Ordering::SeqCst),
    });

    let json_str = serde_json::to_string(&json).unwrap_or_default();
    env.new_string(json_str)
        .map(|s| s.into_raw())
        .unwrap_or(null_mut())
}

/// Check if a URL has been seen (Bloom filter)
#[no_mangle]
pub extern "system" fn Java_com_kiana_crawler_bridge_RustBridge_nativeIsUrlSeen(
    mut env: JNIEnv,
    _class: JClass,
    url: JString,
) -> jint {
    let url_str: String = env.get_string(&url)
        .map(|s| s.into())
        .unwrap_or_default();

    let state = ensure_state();
    let frontier = state.frontier.lock().unwrap();
    if frontier.might_contain(&url_str) { 1 } else { 0 }
}

/// Add a URL to the frontier
#[no_mangle]
pub extern "system" fn Java_com_kiana_crawler_bridge_RustBridge_nativeAddUrl(
    mut env: JNIEnv,
    _class: JClass,
    url: JString,
    depth: jint,
) {
    let url_str: String = env.get_string(&url)
        .map(|s| s.into())
        .unwrap_or_default();

    let state = ensure_state();
    let mut frontier = state.frontier.lock().unwrap();
    if frontier.add_url(&url_str, depth as u32) {
        let mut stats = state.stats.lock().unwrap();
        stats.urls_queued += 1;
    }
}

// ============================================================================
// Crawl Engine
// ============================================================================

#[derive(serde::Deserialize, Default)]
#[serde(default)]
struct CrawlConfig {
    url: String,
    max_depth: u32,
    max_pages: u32,
    follow_robots: bool,
    use_proxy: bool,
    proxy_url: String,
    allowed_domains: Vec<String>,
    content_types: Vec<String>,
}

fn run_crawl(state: &'static CrawlerState, config: CrawlConfig) {
    log::info!("Crawl engine started for: {}", config.url);
    let max_pages = if config.max_pages > 0 { config.max_pages } else { 500 };
    let max_depth = if config.max_depth > 0 { config.max_depth } else { 3 };

    let mut pages_crawled: u32 = 0;

    while state.running.load(std::sync::atomic::Ordering::SeqCst) {
        // Get next URL from frontier
        let next = {
            let mut frontier = state.frontier.lock().unwrap();
            frontier.next_url()
        };

        let (url, depth) = match next {
            Some((u, d)) => (u, d),
            None => {
                log::info!("Frontier empty, crawl complete");
                break;
            }
        };

        if depth > max_depth || pages_crawled >= max_pages {
            if pages_crawled >= max_pages {
                log::info!("Max pages reached: {}", max_pages);
            }
            break;
        }

        // Fetch the URL
        let fetch_start = std::time::Instant::now();
        match state.http_client.fetch(&url, &config.proxy_url) {
            Ok(response) => {
                let fetch_time = fetch_start.elapsed().as_millis() as u64;
                pages_crawled += 1;

                // Parse the response
                let parsed = parser::parse_html(&url, &response.body, depth);

                // Update stats
                {
                    let mut stats = state.stats.lock().unwrap();
                    stats.total_requests += 1;
                    stats.successful += 1;
                    stats.bytes_downloaded += response.body.len() as u64;
                    stats.urls_seen += 1;
                }

                // Add discovered links to frontier
                {
                    let mut frontier = state.frontier.lock().unwrap();
                    for link in &parsed.links {
                        if !link.is_empty() && depth + 1 <= max_depth {
                            if frontier.add_url(link, depth + 1) {
                                let mut stats = state.stats.lock().unwrap();
                                stats.urls_queued += 1;
                            }
                        }
                    }
                }

                // Send result back to Kotlin via callback
                let result_json = serde_json::json!({
                    "url": parsed.url,
                    "status_code": response.status,
                    "title": parsed.title,
                    "content_type": response.content_type,
                    "content_length": response.body.len(),
                    "links_count": parsed.links.len(),
                    "text_length": parsed.text.len(),
                    "fetch_time_ms": fetch_time,
                    "success": true,
                    "depth": depth,
                    "text_preview": parsed.text.chars().take(500).collect::<String>(),
                });

                if let Some(ref cb) = *state.callback.lock().unwrap() {
                    cb.on_page_crawled(&result_json.to_string());
                }

                log::info!(
                    "[{}/{}] {} ({} links, {} bytes, {}ms)",
                    pages_crawled, max_pages, parsed.url,
                    parsed.links.len(), response.body.len(), fetch_time
                );
            }
            Err(e) => {
                log::warn!("Failed to fetch {}: {}", url, e);
                {
                    let mut stats = state.stats.lock().unwrap();
                    stats.total_requests += 1;
                    stats.failed += 1;
                }

                let error_json = serde_json::json!({
                    "url": url,
                    "success": false,
                    "error": e.to_string(),
                    "depth": depth,
                });

                if let Some(ref cb) = *state.callback.lock().unwrap() {
                    cb.on_page_crawled(&error_json.to_string());
                }
            }
        }

        // Adaptive delay based on response time
        let delay = std::cmp::min(
            std::cmp::max(fetch_start.elapsed().as_millis() / 4, 100),
            2000,
        );
        std::thread::sleep(std::time::Duration::from_millis(delay as u64));
    }

    // Crawl complete
    state.running.store(false, std::sync::atomic::Ordering::SeqCst);

    let stats = state.stats.lock().unwrap();
    let elapsed = stats.start_time
        .map(|t| t.elapsed().as_millis() as u64)
        .unwrap_or(0);

    log::info!(
        "Crawl complete: {} requests, {} success, {} failed, {} bytes in {}ms",
        stats.total_requests, stats.successful, stats.failed,
        stats.bytes_downloaded, elapsed
    );

    if let Some(ref cb) = *state.callback.lock().unwrap() {
        let final_stats = serde_json::json!({
            "total_requests": stats.total_requests,
            "successful": stats.successful,
            "failed": stats.failed,
            "bytes_downloaded": stats.bytes_downloaded,
            "elapsed_ms": elapsed,
        });
        cb.on_crawl_complete(&final_stats.to_string());
    }
}
