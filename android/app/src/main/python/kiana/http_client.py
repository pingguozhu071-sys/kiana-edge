import aiohttp
from .response_adapter import ResponseAdapter
from .sanitizer import sanitize_headers

MAX_BODY_BYTES = 5 * 1024 * 1024

class HTTPClient:
    def __init__(self):
        self.session = None

    async def init(self):
        connector = aiohttp.TCPConnector(
            limit=100,
            ttl_dns_cache=600,
            use_dns_cache=True,
            enable_cleanup_closed=True
        )
        self.session = aiohttp.ClientSession(
            connector=connector,
            timeout=aiohttp.ClientTimeout(total=30, connect=10)
        )

    async def get(self, url, proxy=None, headers=None):
        async with self.session.get(
            url, proxy=proxy, headers=headers,
            timeout=aiohttp.ClientTimeout(total=30)
        ) as resp:
            content_type = resp.headers.get("content-type", "")
            content_length = int(resp.headers.get("content-length") or 0)
            if content_length > MAX_BODY_BYTES:
                return ResponseAdapter(resp.status, str(resp.url), dict(resp.headers), raw_text="")
            if not any(t in content_type for t in ("text", "html", "json")):
                return ResponseAdapter(resp.status, str(resp.url), dict(resp.headers), raw_text="")
            raw = await resp.content.read(MAX_BODY_BYTES + 1)
            if len(raw) > MAX_BODY_BYTES:
                raw = raw[:MAX_BODY_BYTES]
            text = raw.decode(resp.charset or "utf-8", errors="replace")
            safe_headers = sanitize_headers(dict(resp.headers))
            return ResponseAdapter(resp.status, str(resp.url), safe_headers, raw_text=text, raw_bytes=raw)

    async def close(self):
        if self.session:
            await self.session.close()
