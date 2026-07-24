import asyncio

class ResizableSemaphore:
    def __init__(self, initial: int):
        self._max = initial
        self._count = 0
        self._cond = asyncio.Condition()

    async def acquire(self):
        async with self._cond:
            while self._count >= self._max:
                await self._cond.wait()
            self._count += 1

    async def release(self):
        async with self._cond:
            self._count -= 1
            self._cond.notify(1)

    async def set_max(self, new_max: int):
        async with self._cond:
            self._max = max(1, new_max)
            self._cond.notify_all()

    @property
    def max_permits(self):
        return self._max

    @property
    def used_permits(self):
        return self._count

class ConcurrencyController:
    def __init__(self, global_max=50, per_domain_default=5, per_exit_default=10):
        self.global_sem = ResizableSemaphore(global_max)
        self.per_domain_default = per_domain_default
        self.per_exit_default = per_exit_default
        self._domain_sems = {}
        self._exit_sems = {}
        self._lock = asyncio.Lock()

    async def _get_domain_sem(self, domain: str) -> ResizableSemaphore:
        if domain not in self._domain_sems:
            async with self._lock:
                if domain not in self._domain_sems:
                    self._domain_sems[domain] = ResizableSemaphore(self.per_domain_default)
        return self._domain_sems[domain]

    async def _get_exit_sem(self, exit_url: str) -> ResizableSemaphore:
        if exit_url not in self._exit_sems:
            async with self._lock:
                if exit_url not in self._exit_sems:
                    self._exit_sems[exit_url] = ResizableSemaphore(self.per_exit_default)
        return self._exit_sems[exit_url]

    async def acquire_all(self, domain: str, exit_url: str = None):
        await self.global_sem.acquire()
        await (await self._get_domain_sem(domain)).acquire()
        if exit_url:
            await (await self._get_exit_sem(exit_url)).acquire()

    async def release_all(self, domain: str, exit_url: str = None):
        await self.global_sem.release()
        await (await self._get_domain_sem(domain)).release()
        if exit_url:
            await (await self._get_exit_sem(exit_url)).release()

    async def adjust_global(self, new_max: int):
        await self.global_sem.set_max(new_max)

    async def adjust_domain(self, domain: str, new_max: int):
        await (await self._get_domain_sem(domain)).set_max(new_max)
