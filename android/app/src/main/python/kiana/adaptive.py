import asyncio
from collections import deque
from .concurrency import ConcurrencyController

class AdaptiveController:
    def __init__(self, target_sr=0.95, adjust_interval=10):
        self.target_sr = target_sr
        self.interval = adjust_interval
        self.successes = deque(maxlen=100)
        self.latencies = deque(maxlen=100)
        self._running = False

    def record(self, success, latency=0):
        self.successes.append(success)
        if latency > 0:
            self.latencies.append(latency)

    async def run(self, concurrency: ConcurrencyController):
        self._running = True
        while self._running:
            await asyncio.sleep(self.interval)
            if len(self.successes) < 20:
                continue
            sr = sum(self.successes) / len(self.successes)
            if sr < self.target_sr:
                await concurrency.adjust_global(max(5, int(concurrency.global_sem.max_permits * 0.8)))
            else:
                avg_lat = sum(self.latencies) / len(self.latencies) if self.latencies else 1
                if avg_lat < 2.0:
                    await concurrency.adjust_global(min(100, int(concurrency.global_sem.max_permits * 1.05)))

    def stop(self):
        self._running = False
