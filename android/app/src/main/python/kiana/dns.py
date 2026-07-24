import asyncio
import aiohttp

class PrivateDNS:
    def __init__(self, doh_endpoint: str = "https://cloudflare-dns.com/dns-query", proxy: str = None):
        self.doh_endpoint = doh_endpoint
        self.proxy = proxy
        self.cache = {}
        self._lock = asyncio.Lock()

    async def resolve(self, host: str) -> str:
        async with self._lock:
            if host in self.cache:
                return self.cache[host]
        headers = {"accept": "application/dns-json"}
        timeout = aiohttp.ClientTimeout(total=5)
        async with aiohttp.ClientSession() as session:
            params = {"name": host, "type": "A"}
            async with session.get(self.doh_endpoint, params=params, headers=headers,
                                   proxy=self.proxy, timeout=timeout) as resp:
                data = await resp.json()
                ip = data["Answer"][0]["data"]
                async with self._lock:
                    self.cache[host] = ip
                return ip
