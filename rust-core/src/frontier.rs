//! URL Frontier module - Bloom filter dedup + BFS queue

use std::collections::VecDeque;
use bloomfilter::Bloom;
use sha2::{Sha256, Digest};

pub struct UrlFrontier {
    bloom: Bloom<[u8; 32]>,
    queue: VecDeque<(String, u32)>,
    seen_count: u64,
}

impl UrlFrontier {
    pub fn new(expected_items: usize) -> Self {
        // Bloom filter with 1% false positive rate
        let bloom = Bloom::new_for_fp_rate(expected_items, 0.01);
        Self {
            bloom,
            queue: VecDeque::new(),
            seen_count: 0,
        }
    }

    /// Add a URL to the frontier. Returns true if it was new (not seen before).
    pub fn add_url(&mut self, url: &str, depth: u32) -> bool {
        let normalized = self.normalize(url);

        if self.bloom.check_and_set(&self.hash(&normalized)) {
            // URL was already seen
            return false;
        }

        self.seen_count += 1;
        self.queue.push_back((normalized, depth));
        true
    }

    /// Check if a URL might have been seen (Bloom filter - may have false positives)
    pub fn might_contain(&self, url: &str) -> bool {
        self.bloom.check(&self.hash(&self.normalize(url)))
    }

    /// Get the next URL to crawl (BFS order)
    pub fn next_url(&mut self) -> Option<(String, u32)> {
        self.queue.pop_front()
    }

    /// Get the number of URLs in the queue
    pub fn queue_len(&self) -> usize {
        self.queue.len()
    }

    /// Get the total number of unique URLs seen
    pub fn seen_count(&self) -> u64 {
        self.seen_count
    }

    /// Clear the frontier
    pub fn clear(&mut self) {
        self.bloom.clear();
        self.queue.clear();
        self.seen_count = 0;
    }

    /// Normalize a URL for deduplication
    fn normalize(&self, url: &str) -> String {
        let mut normalized = url.trim().to_string();

        // Remove fragment
        if let Some(idx) = normalized.find('#') {
            normalized.truncate(idx);
        }

        // Remove trailing slash for root paths
        if normalized.ends_with('/') && !normalized.ends_with("//") {
            normalized.pop();
        }

        // Convert to lowercase for scheme and host
        if let Ok(parsed) = url::Url::parse(&normalized) {
            let scheme = parsed.scheme().to_lowercase();
            let host = parsed.host_str().map(|h| h.to_lowercase());

            if let Some(host) = host {
                let mut rebuilt = format!("{}://{}", scheme, host);
                if let Some(port) = parsed.port() {
                    // Skip default ports
                    if !((scheme == "http" && port == 80) || (scheme == "https" && port == 443)) {
                        rebuilt.push_str(&format!(":{}", port));
                    }
                }
                rebuilt.push_str(parsed.path());
                if let Some(query) = parsed.query() {
                    rebuilt.push_str(&format!("?{}", query));
                }
                normalized = rebuilt;
            }
        }

        normalized
    }

    /// Hash a URL string to a 32-byte array for the Bloom filter
    fn hash(&self, url: &str) -> [u8; 32] {
        let mut hasher = Sha256::new();
        hasher.update(url.as_bytes());
        let result = hasher.finalize();
        let mut arr = [0u8; 32];
        arr.copy_from_slice(&result);
        arr
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_dedup() {
        let mut frontier = UrlFrontier::new(1000);

        assert!(frontier.add_url("https://example.com/page1", 0));
        assert!(!frontier.add_url("https://example.com/page1", 0)); // Duplicate
        assert!(frontier.add_url("https://example.com/page2", 0));
        assert!(frontier.add_url("https://example.com/page1#", 0)); // Fragment stripped = duplicate
        assert!(!frontier.add_url("https://example.com/page1#", 0));
    }

    #[test]
    fn test_bfs_order() {
        let mut frontier = UrlFrontier::new(1000);

        frontier.add_url("https://a.com", 0);
        frontier.add_url("https://b.com", 1);
        frontier.add_url("https://c.com", 2);

        assert_eq!(frontier.next_url(), Some(("https://a.com".to_string(), 0)));
        assert_eq!(frontier.next_url(), Some(("https://b.com".to_string(), 1)));
        assert_eq!(frontier.next_url(), Some(("https://c.com".to_string(), 2)));
        assert_eq!(frontier.next_url(), None);
    }

    #[test]
    fn test_normalize() {
        let mut frontier = UrlFrontier::new(1000);

        // These should all be considered the same URL
        assert!(frontier.add_url("https://example.com/page", 0));
        assert!(!frontier.add_url("HTTPS://Example.COM/page", 0));
        assert!(!frontier.add_url("https://example.com/page#", 0));
        assert!(!frontier.add_url("https://example.com/page/", 0));
    }
}
