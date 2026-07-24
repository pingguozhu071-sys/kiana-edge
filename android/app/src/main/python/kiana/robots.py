import time, urllib.robotparser
from urllib.parse import urlparse

class RobotsCache:
    def __init__(self, user_agent="KianaCrawler", ttl=3600):
        self.user_agent = user_agent
        self.ttl = ttl
        self.parsers = {}
        self.last_fetch = {}

    async def allowed(self, url):
        parsed = urlparse(url)
        base = f"{parsed.scheme}://{parsed.netloc}"
        now = time.time()
        if base in self.parsers and (now - self.last_fetch[base]) < self.ttl:
            rp = self.parsers[base]
        else:
            rp = urllib.robotparser.RobotFileParser()
            rp.set_url(base + "/robots.txt")
            try:
                rp.read()
            except Exception:
                return True
            self.parsers[base] = rp
            self.last_fetch[base] = now
        return rp.can_fetch(self.user_agent, url)

    def crawl_delay(self, url):
        rp = self.parsers.get(f"{urlparse(url).scheme}://{urlparse(url).netloc}")
        return float(rp.crawl_delay(self.user_agent) if rp else 0.0)
