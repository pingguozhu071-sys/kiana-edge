"""Async HTTP Crawler - aiohttp-based high-concurrency fetcher

Runs inside Chaquopy's Python environment on Android.
Communicates with Kotlin via Chaquopy's Java/Python bridge.
"""

import asyncio
import time
import json
import logging
from typing import Optional, List, Dict, Any, Set
from urllib.parse import urljoin, urlparse, urldefrag

try:
    import aiohttp
    HAS_AIOHTTP = True
except ImportError:
    HAS_AIOHTTP = False

try:
    from lxml import html as lxml_html
    HAS_LXML = True
except ImportError:
    HAS_LXML = False
    from html.parser import HTMLParser

logger = logging.getLogger("kiana.crawler")

# User agent pool for rotation
USER_AGENTS = [
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0",
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.2 Safari/605.1.15",
]

import random

def _random_headers() -> dict:
    return {
        "User-Agent": random.choice(USER_AGENTS),
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language": random.choice([
            "en-US,en;q=0.9",
            "en-US,en;q=0.9,zh-CN;q=0.8,zh;q=0.7",
            "zh-CN,zh;q=0.9,en;q=0.8",
        ]),
        "Accept-Encoding": "gzip, deflate, br",
        "Connection": "keep-alive",
        "Upgrade-Insecure-Requests": "1",
    }


class CrawlConfig:
    """Configuration for a crawl session"""

    def __init__(self, **kwargs):
        self.url: str = kwargs.get("url", "")
        self.max_depth: int = kwargs.get("max_depth", 3)
        self.max_pages: int = kwargs.get("max_pages", 500)
        self.follow_robots: bool = kwargs.get("follow_robots", True)
        self.use_proxy: bool = kwargs.get("use_proxy", False)
        self.proxy_url: str = kwargs.get("proxy_url", "")
        self.allowed_domains: List[str] = kwargs.get("allowed_domains", [])
        self.content_types: List[str] = kwargs.get("content_types", ["text/html"])
        self.concurrency: int = kwargs.get("concurrency", 10)
        self.delay_ms: int = kwargs.get("delay_ms", 200)
        self.timeout: int = kwargs.get("timeout", 30)

    @classmethod
    def from_json(cls, json_str: str) -> "CrawlConfig":
        data = json.loads(json_str)
        return cls(**data)

    def to_json(self) -> str:
        return json.dumps({
            "url": self.url,
            "max_depth": self.max_depth,
            "max_pages": self.max_pages,
            "follow_robots": self.follow_robots,
            "use_proxy": self.use_proxy,
            "proxy_url": self.proxy_url,
            "allowed_domains": self.allowed_domains,
            "content_types": self.content_types,
            "concurrency": self.concurrency,
            "delay_ms": self.delay_ms,
            "timeout": self.timeout,
        })


class CrawlResult:
    """Result of crawling a single page"""

    def __init__(self, url: str, status_code: int = 0, body: str = "",
                 content_type: str = "", success: bool = False,
                 error: str = "", depth: int = 0, fetch_time_ms: int = 0):
        self.url = url
        self.status_code = status_code
        self.body = body
        self.content_type = content_type
        self.success = success
        self.error = error
        self.depth = depth
        self.fetch_time_ms = fetch_time_ms
        self.title: str = ""
        self.links: List[str] = []
        self.text: str = ""
        self.files: List[Dict[str, str]] = []

    def to_json(self) -> str:
        return json.dumps({
            "url": self.url,
            "status_code": self.status_code,
            "content_type": self.content_type,
            "content_length": len(self.body),
            "success": self.success,
            "error": self.error,
            "depth": self.depth,
            "fetch_time_ms": self.fetch_time_ms,
            "title": self.title,
            "links_count": len(self.links),
            "text_length": len(self.text),
            "text_preview": self.text[:500],
            "links": self.links[:50],  # Limit for callback
            "files": self.files,
        })


class AsyncCrawler:
    """High-concurrency async HTTP crawler"""

    def __init__(self, config: CrawlConfig, callback=None):
        self.config = config
        self.callback = callback  # Java callback object (Chaquopy)
        self.seen_urls: Set[str] = set()
        self.queue: asyncio.Queue = None
        self.stats = {
            "total_requests": 0,
            "successful": 0,
            "failed": 0,
            "bytes_downloaded": 0,
            "urls_queued": 0,
            "urls_seen": 0,
            "start_time": 0,
        }
        self._running = False
        self._session: Optional[aiohttp.ClientSession] = None

    async def crawl(self) -> Dict[str, Any]:
        """Run the crawl session"""
        if not HAS_AIOHTTP:
            return {"error": "aiohttp not available", "success": False}

        self._running = True
        self.stats["start_time"] = time.time()
        self.queue = asyncio.Queue()

        # Add seed URL
        seed = self._normalize_url(self.config.url)
        if seed:
            self.seen_urls.add(seed)
            await self.queue.put((seed, 0))
            self.stats["urls_queued"] = 1

        # Create session with connector limits
        connector = aiohttp.TCPConnector(
            limit=self.config.concurrency * 2,
            limit_per_host=self.config.concurrency,
            ttl_dns_cache=300,
            use_dns_cache=True,
        )
        timeout = aiohttp.ClientTimeout(total=self.config.timeout, connect=10)

        async with aiohttp.ClientSession(connector=connector, timeout=timeout) as session:
            self._session = session

            # Start worker tasks
            workers = [
                asyncio.create_task(self._worker(i))
                for i in range(self.config.concurrency)
            ]

            # Wait for all tasks to complete
            await self.queue.join()

            # Cancel workers
            self._running = False
            for w in workers:
                w.cancel()

            await asyncio.gather(*workers, return_exceptions=True)

        elapsed = time.time() - self.stats["start_time"]
        self.stats["elapsed_ms"] = int(elapsed * 1000)
        self.stats["requests_per_second"] = (
            self.stats["total_requests"] / elapsed if elapsed > 0 else 0
        )

        return self.stats

    async def _worker(self, worker_id: int):
        """Worker coroutine that processes URLs from the queue"""
        while self._running:
            try:
                url, depth = await asyncio.wait_for(self.queue.get(), timeout=1.0)
            except asyncio.TimeoutError:
                if self.queue.empty():
                    break
                continue

            try:
                await self._process_url(url, depth)
            except Exception as e:
                logger.error(f"Worker {worker_id} error processing {url}: {e}")
            finally:
                self.queue.task_done()

    async def _process_url(self, url: str, depth: int):
        """Process a single URL: fetch, parse, extract links"""
        # Check limits
        if self.stats["total_requests"] >= self.config.max_pages:
            return

        if depth > self.config.max_depth:
            return

        # Fetch the page
        result = await self._fetch(url, depth)

        # Update stats
        self.stats["total_requests"] += 1
        self.stats["urls_seen"] += 1
        if result.success:
            self.stats["successful"] += 1
            self.stats["bytes_downloaded"] += len(result.body)
        else:
            self.stats["failed"] += 1

        # Send result to callback
        if self.callback:
            try:
                self.callback.onPageCrawled(result.to_json())
            except Exception as e:
                logger.error(f"Callback error: {e}")

        # Extract and queue new links
        if result.success and depth < self.config.max_depth:
            for link in result.links:
                normalized = self._normalize_url(link)
                if normalized and normalized not in self.seen_urls:
                    if self._is_allowed(normalized):
                        self.seen_urls.add(normalized)
                        await self.queue.put((normalized, depth + 1))
                        self.stats["urls_queued"] += 1

        # Adaptive delay
        delay = max(self.config.delay_ms, min(result.fetch_time_ms // 4, 2000))
        await asyncio.sleep(delay / 1000.0)

    async def _fetch(self, url: str, depth: int) -> CrawlResult:
        """Fetch a single URL"""
        fetch_start = time.time()
        result = CrawlResult(url=url, depth=depth)

        try:
            headers = _random_headers()
            proxy = self.config.proxy_url if self.config.use_proxy else None

            async with self._session.get(url, headers=headers, proxy=proxy,
                                         allow_redirects=True, ssl=False) as resp:
                result.status_code = resp.status
                result.content_type = resp.headers.get("Content-Type", "text/html")
                result.body = await resp.text(errors="replace")
                result.success = resp.status == 200

                # Parse the page
                if result.success and "text/html" in result.content_type:
                    self._parse_page(result, url)

        except asyncio.TimeoutError:
            result.error = "Timeout"
        except aiohttp.ClientError as e:
            result.error = f"Client error: {e}"
        except Exception as e:
            result.error = str(e)

        result.fetch_time_ms = int((time.time() - fetch_start) * 1000)
        return result

    def _parse_page(self, result: CrawlResult, base_url: str):
        """Parse HTML to extract title, links, text, and files"""
        if HAS_LXML:
            self._parse_with_lxml(result, base_url)
        else:
            self._parse_with_stdlib(result, base_url)

    def _parse_with_lxml(self, result: CrawlResult, base_url: str):
        """Parse using lxml (fast, C-based)"""
        try:
            tree = lxml_html.fromstring(result.body)

            # Title
            title_elements = tree.xpath("//title/text()")
            result.title = title_elements[0].strip() if title_elements else ""

            # Links
            links = tree.xpath("//a[@href]/@href")
            result.links = []
            for href in links:
                absolute = urljoin(base_url, href)
                absolute, _ = urldefrag(absolute)
                if absolute.startswith("http"):
                    result.links.append(absolute)

            # Text content
            # Remove script and style elements
            for elem in tree.xpath("//script|//style|//noscript"):
                elem.getparent().remove(elem)

            result.text = tree.text_content().strip()[:50000]

            # File links
            result.files = []
            for img_src in tree.xpath("//img[@src]/@src"):
                absolute = urljoin(base_url, img_src)
                result.files.append({"type": "image", "url": absolute})

            for link in tree.xpath("//a[@href]/@href"):
                lower = link.lower()
                if any(lower.endswith(ext) for ext in
                       [".pdf", ".doc", ".docx", ".xls", ".xlsx",
                        ".ppt", ".pptx", ".zip", ".rar", ".epub"]):
                    absolute = urljoin(base_url, link)
                    result.files.append({"type": "document", "url": absolute})

        except Exception as e:
            logger.error(f"lxml parse error: {e}")

    def _parse_with_stdlib(self, result: CrawlResult, base_url: str):
        """Fallback parser using Python stdlib (much slower)"""
        import re

        # Title
        title_match = re.search(r"<title[^>]*>([^<]*)</title>", result.body, re.I)
        result.title = title_match.group(1).strip() if title_match else ""

        # Links
        result.links = []
        for match in re.finditer(r'href=["\']([^"\']+)["\']', result.body, re.I):
            href = match.group(1)
            if not href.startswith(("javascript:", "mailto:", "tel:", "#")):
                absolute = urljoin(base_url, href)
                absolute, _ = urldefrag(absolute)
                if absolute.startswith("http"):
                    result.links.append(absolute)

        # Simple text extraction (remove tags)
        text = re.sub(r"<script[^>]*>.*?</script>", "", result.body, flags=re.S | re.I)
        text = re.sub(r"<style[^>]*>.*?</style>", "", text, flags=re.S | re.I)
        text = re.sub(r"<[^>]+>", " ", text)
        text = re.sub(r"\s+", " ", text).strip()
        result.text = text[:50000]

    def _normalize_url(self, url: str) -> Optional[str]:
        """Normalize a URL for deduplication"""
        if not url or not url.strip():
            return None

        url = url.strip()
        url, _ = urldefrag(url)

        # Remove trailing slash (except for root)
        if url.endswith("/") and not url.endswith("//"):
            url = url[:-1]

        # Normalize scheme and host to lowercase
        parsed = urlparse(url)
        scheme = parsed.scheme.lower()
        netloc = parsed.netloc.lower()

        # Remove default ports
        if netloc.endswith(":80") and scheme == "http":
            netloc = netloc[:-3]
        elif netloc.endswith(":443") and scheme == "https":
            netloc = netloc[:-4]

        return f"{scheme}://{netloc}{parsed.path}" + (f"?{parsed.query}" if parsed.query else "")

    def _is_allowed(self, url: str) -> bool:
        """Check if a URL is allowed by domain filter"""
        if not self.config.allowed_domains:
            return True

        parsed = urlparse(url)
        host = parsed.netloc.lower()

        for domain in self.config.allowed_domains:
            domain = domain.lower()
            if host == domain or host.endswith(f".{domain}"):
                return True

        return False

    def stop(self):
        """Stop the crawler"""
        self._running = False


def start_crawl(config_json: str, callback) -> str:
    """Entry point called from Kotlin via Chaquopy

    Args:
        config_json: JSON string with crawl configuration
        callback: Java object with onPageCrawled(String), onCrawlComplete(String) methods

    Returns:
        JSON string with final statistics
    """
    config = CrawlConfig.from_json(config_json)
    crawler = AsyncCrawler(config, callback)

    # Run the async crawler in an event loop
    loop = asyncio.new_event_loop()
    asyncio.set_event_loop(loop)
    try:
        stats = loop.run_until_complete(crawler.crawl())
        return json.dumps(stats)
    finally:
        loop.close()


def stop_crawl():
    """Stop the current crawl (called from Kotlin)"""
    # This would need a global reference to the crawler instance
    pass
