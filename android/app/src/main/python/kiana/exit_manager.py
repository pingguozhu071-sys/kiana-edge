import asyncio, random, time, heapq, logging
from typing import Optional, Dict, List
from enum import Enum

logger = logging.getLogger(__name__)

class ExitState(Enum):
    WARMING = "warming"
    ACTIVE = "active"
    COOLDOWN = "cooldown"
    DEAD = "dead"
    DISABLED = "disabled"

class ExitNode:
    __slots__ = ['proxy_url','group','geo_country','state','score','successes',
                 'failures','latencies','consecutive_fails','last_used',
                 'cooldown_until','inflight']

    def __init__(self, proxy_url, group="default", geo_country=None):
        self.proxy_url = proxy_url
        self.group = group
        self.geo_country = geo_country
        self.state = ExitState.WARMING
        self.score = 50.0
        self.successes = []
        self.failures = []
        self.latencies = []
        self.consecutive_fails = 0
        self.cooldown_until = 0
        self.inflight = 0

    def update_score(self):
        if not self.successes:
            return
        sr = sum(self.successes) / len(self.successes)
        avg_lat = sum(self.latencies) / len(self.latencies) if self.latencies else 1.0
        penalty = self.consecutive_fails * 10
        self.score = max(0.0, min(100.0, (sr * 50) + (10.0 / (avg_lat + 0.1)) - penalty))

class NoAvailableExit(Exception):
    pass

class ExitManager:
    def __init__(self, project_config):
        self.config = project_config
        self.nodes: Dict[str, ExitNode] = {}
        self._active_heap: List[tuple] = []
        self.sticky: Dict[str, str] = {}
        self._lock = asyncio.Lock()
        self.forbid_direct = False  # Android: allow direct by default
        self._heap_needs_rebuild = True

    def add_node(self, proxy_url, group="default", geo_country=None):
        node = ExitNode(proxy_url, group, geo_country)
        self.nodes[proxy_url] = node
        self._heap_needs_rebuild = True
        logger.info(f"Added exit: {proxy_url}")

    def _rebuild_heap(self):
        self._active_heap = [(-node.score, url) for url, node in self.nodes.items()
                             if node.state in (ExitState.WARMING, ExitState.ACTIVE)]
        heapq.heapify(self._active_heap)

    async def acquire_for_domain(self, domain, expected_country=None, strict=False) -> Optional[str]:
        now = time.time()
        candidates_info = []
        async with self._lock:
            if self.config.privacy.proxy_sticky and domain in self.sticky:
                sticky_url = self.sticky[domain]
                node = self.nodes.get(sticky_url)
                if node and node.state in (ExitState.WARMING, ExitState.ACTIVE):
                    node.inflight += 1
                    return sticky_url
            for url, node in self.nodes.items():
                if node.state == ExitState.COOLDOWN and node.cooldown_until <= now:
                    node.state = ExitState.ACTIVE
                    self._heap_needs_rebuild = True
            for url, node in self.nodes.items():
                if node.state not in (ExitState.WARMING, ExitState.ACTIVE):
                    continue
                if expected_country and node.geo_country != expected_country:
                    continue
                candidates_info.append((node.score, url))
            if expected_country and strict and not candidates_info:
                raise NoAvailableExit("no strict geo-matched proxy")
            if not candidates_info:
                if self.forbid_direct:
                    raise NoAvailableExit("no exit")
                return None
            urls = [url for _, url in candidates_info]
            weights = [max(score, 0.1) for score, _ in candidates_info]
            chosen_url = random.choices(urls, weights=weights, k=1)[0]
            node = self.nodes.get(chosen_url)
            if node and node.state in (ExitState.WARMING, ExitState.ACTIVE):
                node.inflight += 1
                self.sticky[domain] = chosen_url
                return chosen_url
            return None

    def release(self, proxy_url):
        node = self.nodes.get(proxy_url)
        if node:
            node.inflight = max(0, node.inflight - 1)

    def report_result(self, proxy_url, success, latency=0, error_type=None):
        node = self.nodes.get(proxy_url)
        if not node:
            return
        node.successes.append(1 if success else 0)
        node.failures.append(0 if success else 1)
        if latency > 0:
            node.latencies.append(latency)
        if success:
            node.consecutive_fails = 0
            node.state = ExitState.ACTIVE
        else:
            node.consecutive_fails += 1
            if error_type in ("429", "403") or node.consecutive_fails >= 5:
                node.state = ExitState.COOLDOWN
                node.cooldown_until = time.time() + min(30 * (2 ** node.consecutive_fails), 600)
        node.update_score()
        self._heap_needs_rebuild = True
