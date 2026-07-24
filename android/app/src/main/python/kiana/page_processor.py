import asyncio, time, random, logging
from typing import Optional, List
from .config import GlobalConfig
from .frontier import FrontierDB
from .response_adapter import ResponseAdapter
from .parser import extract_metadata_async, compute_content_hash
from .sanitizer import sanitize_headers, sanitize_text
from .json_util import json_dumps
from .exit_manager import ExitManager
from .url_utils import url_hash

logger = logging.getLogger(__name__)

class PageProcessor:
    def __init__(self, crawler):
        self.crawler = crawler
        self.project = crawler.project
        self.cfg = crawler.cfg
        self.frontier = crawler.frontier
        self.exit_mgr = crawler.exit_mgr
        self.http = crawler.http
        self.adaptive = crawler.adaptive
        self.media = crawler.media

    async def process_job(self, job: dict):
        url = job['normalized_url']
        domain = job['domain']
        uh = job['url_hash']
        proxy = None
        t_start = time.monotonic()

        try:
            # Check per-domain page limit
            if await self.frontier.count_done_by_domain(domain) >= self.project.config.limits.max_pages_per_domain:
                await self.frontier.mark_failed(uh, retry=False)
                return

            # Acquire proxy (or direct)
            proxy = await self.exit_mgr.acquire_for_domain(domain)

        except Exception as e:
            await self.frontier.mark_failed(uh, retry=False)
            await self.frontier.write_error(uh, "NoAvailableExit", str(e))
            return

        # Acquire concurrency slots
        await self.crawler.concurrency.acquire_all(domain, proxy)
        try:
            # Human-like delay
            await self._human_delay(domain=domain)

            # Check robots.txt
            if not await self.crawler.robots.allowed(url):
                logger.info(f"Robots.txt disallows: {url}")
                await self.frontier.mark_failed(uh, retry=False)
                return

            # HTTP fetch only (no browser)
            response = await self.http.get(
                url, proxy=proxy,
                headers={"User-Agent": "KianaCrawler/1.0"}
            )

            status = response.status_code
            html = await response.text()
            html_sanitized = sanitize_text(html)
            latency = time.monotonic() - t_start
            content_hash = compute_content_hash(html_sanitized) if html_sanitized else ""
            safe_headers = json_dumps(sanitize_headers(response.headers))

            # Write page metadata
            await self.frontier.write_page(
                uh, status, len(html_sanitized), latency, safe_headers, content_hash
            )

            if status == 200 and html_sanitized:
                # Extract metadata
                data = await extract_metadata_async(html_sanitized, url)
                data['text'] = await asyncio.to_thread(sanitize_text, data.get('text', ''))
                await self.frontier.write_extracted(uh, json_dumps(data))

                # Enqueue media downloads
                if self.cfg.media_downloader_enabled:
                    for img_url in data.get('images', [])[:10]:
                        filename = url_hash(img_url)[:16] + '.bin'
                        await self.media.enqueue(img_url, filename, proxy)

                # Follow links
                if job.get('depth', 0) < self.project.config.limits.max_depth:
                    links = self._extract_links(data, url)
                    for link in links[:20]:
                        if not await self.frontier.is_visited(url_hash(link)):
                            await self.frontier.push(
                                link,
                                depth=job['depth'] + 1,
                                priority=self._calc_priority(link)
                            )

                await self.frontier.mark_done(uh)
                self.adaptive.record(True, latency)
                self.exit_mgr.report_result(proxy, True, latency)
                logger.info(f"[OK] {status} {url} ({latency:.2f}s)")

            else:
                await self.frontier.mark_failed(uh, retry=True)
                self.adaptive.record(False, latency)
                self.exit_mgr.report_result(proxy, False, latency, error_type=str(status))
                logger.warning(f"[FAIL] {status} {url}")

        except asyncio.TimeoutError:
            await self.frontier.mark_failed(uh, retry=True)
            await self.frontier.write_error(uh, "Timeout", url)
            self.adaptive.record(False)
            self.exit_mgr.report_result(proxy, False, error_type="timeout")
            logger.error(f"[TIMEOUT] {url}")

        except Exception as e:
            logger.error(f"Job failed: {url} ({e})")
            await self.frontier.mark_failed(uh, retry=True)
            await self.frontier.write_error(uh, type(e).__name__, str(e))
            self.adaptive.record(False)
            self.exit_mgr.report_result(proxy, False, error_type=str(e))

        finally:
            await self.crawler.concurrency.release_all(domain, proxy)

    async def _human_delay(self, domain=None):
        delay = 1 + random.expovariate(1 / 2)
        await asyncio.sleep(min(delay, 10))

    def _extract_links(self, data, base_url):
        links = []
        for link in data.get("links", {}).get("internal", []):
            if any(kw in link for kw in ["login", "logout", "cart", "register"]):
                continue
            links.append(link)
        return links

    def _calc_priority(self, url):
        from urllib.parse import urlparse
        path = urlparse(url).path.lower()
        if any(kw in path for kw in ["article", "post", "detail", "news"]):
            return 3
        if "/page/" in path or "page=" in path:
            return 5
        return 2
