import asyncio, aiohttp
from pathlib import Path
from typing import Optional

class MediaDownloader:
    def __init__(self, output_dir: Path, max_concurrent=3):
        self.output_dir = Path(output_dir)
        self.output_dir.mkdir(parents=True, exist_ok=True)
        self.semaphore = asyncio.Semaphore(max_concurrent)
        self.session = None
        self.queue = asyncio.Queue()
        self._worker_task = None

    async def init_session(self):
        self.session = aiohttp.ClientSession()
        self._worker_task = asyncio.create_task(self.worker())

    async def worker(self):
        while True:
            url, dest, proxy = await self.queue.get()
            if url is None:
                self.queue.task_done()
                break
            try:
                await self._download(url, dest, proxy)
            except Exception as e:
                logging.error(f"Media download error: {e}")
            finally:
                self.queue.task_done()

    async def _download(self, url, dest, proxy=None):
        async with self.semaphore:
            if self.session is None:
                return False
            async with self.session.get(url, proxy=proxy) as resp:
                if resp.status == 200:
                    with open(dest, 'wb') as f:
                        async for chunk in resp.content.iter_chunked(8192):
                            f.write(chunk)
                    return True
                return False

    async def enqueue(self, url, filename, proxy=None):
        await self.queue.put((url, str(self.output_dir / filename), proxy))

    async def close(self):
        if self._worker_task:
            await self.queue.put((None, None, None))
            await self._worker_task
        if self.session:
            await self.session.close()

import logging
