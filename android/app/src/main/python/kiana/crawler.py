import asyncio, uuid, logging
from typing import List, Optional
from .config import GlobalConfig
from .identity import ProjectIdentity
from .frontier import FrontierDB
from .concurrency import ConcurrencyController
from .http_client import HTTPClient
from .media_downloader import MediaDownloader
from .adaptive import AdaptiveController
from .page_processor import PageProcessor
from .exit_manager import ExitManager
from .robots import RobotsCache

logger = logging.getLogger(__name__)

class Crawler:
    def __init__(self, project: ProjectIdentity, global_cfg: GlobalConfig, worker_id=None):
        self.project = project
        self.cfg = global_cfg
        self.worker_id = worker_id or str(uuid.uuid4())[:8]

        # Frontier: SQLite only (no Redis on Android)
        self.frontier = FrontierDB(project.get_db_path())

        # Exit manager: allow direct connections
        self.exit_mgr = ExitManager(project.config)
        self.exit_mgr.forbid_direct = global_cfg.forbid_direct  # False by default

        # HTTP client (no browser)
        self.http = HTTPClient()

        # Media downloader
        self.media = MediaDownloader(project.export_dir / "media", max_concurrent=3)

        # Concurrency controller
        self.concurrency = ConcurrencyController(
            global_max=global_cfg.global_concurrency,
            per_domain_default=project.config.limits.get("rate_limit_per_domain", 5)
        )

        # Adaptive controller (simplified)
        self.adaptive = AdaptiveController(
            adjust_interval=global_cfg.adaptive_adjust_interval
        )

        # Robots cache
        self.robots = RobotsCache()

        # State
        self._should_stop = False
        self.processor = PageProcessor(self)
        self._stats = {"crawled": 0, "success": 0, "failed": 0, "queue_size": 0}

    async def _get_proxy_for_domain(self, domain=None):
        return await self.exit_mgr.acquire_for_domain(domain or 'default')

    async def setup(self):
        logger.info(f"Worker {self.worker_id} starting setup...")
        await self.frontier.init_async()
        await self.http.init()
        await self.media.init_session()

        # Load proxy list if configured
        proxy_list = self.project.config.get("proxy_list", [])
        for item in proxy_list:
            if isinstance(item, str):
                self.exit_mgr.add_node(item)
            elif isinstance(item, dict):
                self.exit_mgr.add_node(item["url"], geo_country=item.get("country"))

        logger.info("Setup complete.")

    async def run(self, seed_urls: List[str]):
        for url in seed_urls:
            await self.frontier.push(url, depth=0, priority=1)

        asyncio.create_task(self.adaptive.run(self.concurrency))

        try:
            while not self._should_stop:
                batch = await self.frontier.pop_batch(10, worker_id=self.worker_id)
                if not batch:
                    counts = await self.frontier.get_counts()
                    self._stats["queue_size"] = counts.get('pending', 0) + counts.get('retry', 0)
                    if counts.get('pending', 0) + counts.get('retry', 0) == 0:
                        break
                    await asyncio.sleep(1)
                    continue

                self._stats["queue_size"] = len(batch)
                tasks = [asyncio.create_task(self.processor.process_job(job)) for job in batch]
                await asyncio.gather(*tasks)

                counts = await self.frontier.get_counts()
                self._stats["crawled"] = counts.get('done', 0)
                self._stats["failed"] = counts.get('dead', 0)
                self._stats["queue_size"] = counts.get('pending', 0) + counts.get('retry', 0)

                # Check max pages limit
                if self._stats["crawled"] >= self.project.config.limits.max_pages:
                    logger.info(f"Max pages limit reached: {self._stats['crawled']}")
                    break

        except asyncio.CancelledError:
            logger.info("Crawl cancelled by user")
        finally:
            await self._graceful_shutdown()

    def stop(self):
        self._should_stop = True
        self.adaptive.stop()

    async def _graceful_shutdown(self):
        self._should_stop = True
        self.adaptive.stop()
        await asyncio.gather(
            self.http.close(),
            self.media.close(),
            self.frontier.close(),
            return_exceptions=True
        )
        logger.info("Shutdown complete.")

    def get_stats(self):
        return dict(self._stats)
