//! HTML parser module - scraper-based link and text extraction

use scraper::{Html, Selector};
use url::Url;

pub struct ParsedPage {
    pub url: String,
    pub title: String,
    pub links: Vec<String>,
    pub text: String,
    pub depth: u32,
    pub meta_description: String,
    pub meta_keywords: String,
    pub language: String,
}

pub fn parse_html(base_url: &str, html: &str, depth: u32) -> ParsedPage {
    let document = Html::parse_document(html);
    let base = Url::parse(base_url).ok();

    // Extract title
    let title = match Selector::parse("title").ok() {
        Some(sel) => document.select(&sel).next()
            .map(|e| e.text().collect::<String>().trim().to_string())
            .unwrap_or_default(),
        None => String::new(),
    };

    // Extract meta description
    let meta_description = extract_meta(&document, "description");

    // Extract meta keywords
    let meta_keywords = extract_meta(&document, "keywords");

    // Extract language
    let language = extract_language(&document, base_url);

    // Extract and normalize links
    let links = extract_links(&document, &base);

    // Extract text content
    let text = extract_text(&document);

    ParsedPage {
        url: base_url.to_string(),
        title,
        links,
        text,
        depth,
        meta_description,
        meta_keywords,
        language,
    }
}

fn extract_meta(document: &Html, name: &str) -> String {
    let selector_str = format!("meta[name=\"{}\"]", name);
    match Selector::parse(&selector_str).ok() {
        Some(sel) => document.select(&sel).next()
            .and_then(|e| e.value().attr("content"))
            .map(|s| s.to_string())
            .unwrap_or_default(),
        None => String::new(),
    }
}

fn extract_language(document: &Html, base_url: &str) -> String {
    // Try <html lang="...">
    if let Some(sel) = Selector::parse("html").ok() {
        if let Some(html_el) = document.select(&sel).next() {
            if let Some(lang) = html_el.value().attr("lang") {
                return lang.to_string();
            }
        }
    }

    // Try <meta http-equiv="content-language">
    if let Some(sel) = Selector::parse("meta[http-equiv=\"content-language\"]").ok() {
        if let Some(el) = document.select(&sel).next() {
            if let Some(content) = el.value().attr("content") {
                return content.to_string();
            }
        }
    }

    // Fallback: guess from URL TLD
    if let Some(url) = Url::parse(base_url).ok() {
        if let Some(host) = url.host_str() {
            let parts: Vec<&str> = host.split('.').collect();
            if let Some(tld) = parts.last() {
                match *tld {
                    "cn" | "com.cn" => return "zh-CN".to_string(),
                    "jp" | "co.jp" => return "ja".to_string(),
                    "kr" | "co.kr" => return "ko".to_string(),
                    "tw" | "com.tw" => return "zh-TW".to_string(),
                    _ => {}
                }
            }
        }
    }

    "en".to_string()
}

fn extract_links(document: &Html, base: &Option<Url>) -> Vec<String> {
    let mut links = Vec::new();

    let sel = match Selector::parse("a[href]").ok() {
        Some(s) => s,
        None => return links,
    };

    for element in document.select(&sel) {
        if let Some(href) = element.value().attr("href") {
            let normalized = normalize_url(href, base);
            if let Some(url) = normalized {
                // Filter out non-http schemes
                if url.starts_with("http://") || url.starts_with("https://") {
                    if !links.contains(&url) {
                        links.push(url);
                    }
                }
            }
        }
    }

    links
}

fn normalize_url(href: &str, base: &Option<Url>) -> Option<String> {
    let href = href.trim();

    // Skip empty, javascript:, mailto:, etc.
    if href.is_empty()
        || href.starts_with("javascript:")
        || href.starts_with("mailto:")
        || href.starts_with("tel:")
        || href.starts_with("#")
    {
        return None;
    }

    // If it's already an absolute URL
    if href.starts_with("http://") || href.starts_with("https://") {
        return Some(href.to_string());
    }

    // Resolve relative URL against base
    if let Some(base_url) = base {
        if let Ok(absolute) = base_url.join(href) {
            // Remove fragment
            let mut url = absolute;
            url.set_fragment(None);
            return Some(url.to_string());
        }
    }

    None
}

fn extract_text(document: &Html) -> String {
    let mut text = String::new();

    // Remove script and style elements first
    let script_sel = Selector::parse("script, style, noscript").ok();

    // Get text from body or entire document
    let body_sel = match Selector::parse("body").ok() {
        Some(s) => s,
        None => return text,
    };

    if let Some(body) = document.select(&body_sel).next() {
        // Collect all text nodes, skipping script/style content
        for node in body.descendant_text_nodes() {
            let parent = node.parent();
            if let Some(parent_el) = parent {
                let parent_name = parent_el.value().name();
                if parent_name == "script" || parent_name == "style" || parent_name == "noscript" {
                    continue;
                }
            }
            let t = node.text.trim();
            if !t.is_empty() {
                if !text.is_empty() {
                    text.push(' ');
                }
                text.push_str(t);
            }
        }
    }

    // Truncate to reasonable length
    if text.len() > 100_000 {
        text.truncate(100_000);
    }

    text
}

/// Extract file links (images, documents, etc.)
pub fn extract_file_links(document: &Html, base: &Option<Url>) -> Vec<(String, String)> {
    let mut files = Vec::new();

    // Images
    if let Some(sel) = Selector::parse("img[src]").ok() {
        for el in document.select(&sel) {
            if let Some(src) = el.value().attr("src") {
                if let Some(url) = normalize_url(src, base) {
                    files.push(("image".to_string(), url));
                }
            }
        }
    }

    // Links to documents (PDF, DOCX, etc.)
    if let Some(sel) = Selector::parse("a[href]").ok() {
        for el in document.select(&sel) {
            if let Some(href) = el.value().attr("href") {
                let lower = href.to_lowercase();
                if lower.ends_with(".pdf") || lower.ends_with(".doc")
                    || lower.ends_with(".docx") || lower.ends_with(".xls")
                    || lower.ends_with(".xlsx") || lower.ends_with(".ppt")
                    || lower.ends_with(".pptx") || lower.ends_with(".zip")
                    || lower.ends_with(".rar") || lower.ends_with(".epub")
                {
                    if let Some(url) = normalize_url(href, base) {
                        files.push(("document".to_string(), url));
                    }
                }
            }
        }
    }

    files
}
