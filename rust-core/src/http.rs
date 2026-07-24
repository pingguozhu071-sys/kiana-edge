//! HTTP client module - ureq-based fetcher with TLS, proxy, and header randomization

use std::time::Duration;
use log::debug;

pub struct HttpResponse {
    pub status: u16,
    pub body: String,
    pub content_type: String,
    pub final_url: String,
    pub headers: Vec<(String, String)>,
}

pub struct HttpClient {
    user_agents: Vec<String>,
}

impl HttpClient {
    pub fn new() -> Self {
        Self {
            user_agents: vec![
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36".to_string(),
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36".to_string(),
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36".to_string(),
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0".to_string(),
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.2 Safari/605.1.15".to_string(),
            ],
        }
    }

    fn random_user_agent(&self) -> &str {
        use std::collections::hash_map::DefaultHasher;
        use std::hash::{Hash, Hasher};
        let mut hasher = DefaultHasher::new();
        std::time::SystemTime::now().hash(&mut hasher);
        let idx = (hasher.finish() as usize) % self.user_agents.len();
        &self.user_agents[idx]
    }

    pub fn fetch(&self, url: &str, proxy_url: &str) -> Result<HttpResponse, Box<dyn std::error::Error + Send + Sync>> {
        debug!("Fetching: {}", url);

        let ua = self.random_user_agent();
        let mut agent = ureq::AgentBuilder::new()
            .timeout(Duration::from_secs(30))
            .timeout_connect(Duration::from_secs(10))
            .user_agent(ua);

        if !proxy_url.is_empty() {
            debug!("Using proxy: {}", proxy_url);
            agent = agent.proxy(ureq::Proxy::new(proxy_url)?);
        }

        let agent = agent.build();

        let response = agent
            .get(url)
            .set("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .set("Accept-Language", "en-US,en;q=0.9,zh-CN;q=0.8,zh;q=0.7")
            .set("Accept-Encoding", "gzip, deflate, br")
            .set("Connection", "keep-alive")
            .set("Upgrade-Insecure-Requests", "1")
            .set("Sec-Fetch-Dest", "document")
            .set("Sec-Fetch-Mode", "navigate")
            .set("Sec-Fetch-Site", "none")
            .set("Sec-Fetch-User", "?1")
            .call()?;

        let status = response.status();
        let content_type = response.header("Content-Type")
            .unwrap_or("text/html")
            .to_string();

        // Collect headers
        let headers: Vec<(String, String)> = response.headers_names()
            .iter()
            .filter_map(|name| {
                response.header(name).map(|val| (name.clone(), val.to_string()))
            })
            .collect();

        let final_url = response.get_url().to_string();
        let body = response.into_string()?;

        Ok(HttpResponse {
            status: status as u16,
            body,
            content_type,
            final_url,
            headers,
        })
    }

    /// Fetch with custom Cloudflare Worker proxy
    pub fn fetch_via_worker(
        &self,
        url: &str,
        worker_proxy_url: &str,
        auth_token: &str,
    ) -> Result<HttpResponse, Box<dyn std::error::Error + Send + Sync>> {
        debug!("Fetching via Worker proxy: {} -> {}", url, worker_proxy_url);

        let ua = self.random_user_agent();
        let agent = ureq::AgentBuilder::new()
            .timeout(Duration::from_secs(45))
            .timeout_connect(Duration::from_secs(15))
            .user_agent(ua)
            .build();

        // Build the proxy request URL
        let proxy_url = format!("{}?url={}", worker_proxy_url, urlencoding::encode(url));

        let response = agent
            .get(&proxy_url)
            .set("Authorization", &format!("Bearer {}", auth_token))
            .set("Accept", "text/html,application/xhtml+xml,*/*")
            .set("Accept-Language", "en-US,en;q=0.9")
            .call()?;

        let status = response.status();
        let content_type = response.header("Content-Type")
            .unwrap_or("text/html")
            .to_string();
        let body = response.into_string()?;

        Ok(HttpResponse {
            status: status as u16,
            body,
            content_type,
            final_url: url.to_string(),
            headers: Vec::new(),
        })
    }
}

// Minimal URL encoding (to avoid extra dependency)
mod urlencoding {
    pub fn encode(s: &str) -> String {
        let mut result = String::with_capacity(s.len() * 3);
        for byte in s.bytes() {
            match byte {
                b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                    result.push(byte as char);
                }
                _ => {
                    result.push_str(&format!("%{:02X}", byte));
                }
            }
        }
        result
    }
}
