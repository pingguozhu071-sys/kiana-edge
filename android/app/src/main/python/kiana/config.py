from omegaconf import OmegaConf, DictConfig

DEFAULT_GLOBAL = OmegaConf.create({
    "global_concurrency": 50,
    "dns_servers": ["1.1.1.1"],
    "doh_endpoint": "https://cloudflare-dns.com/dns-query",
    "temp_dir": "./temp",
    "log_level": "INFO",
    "max_retries": 3,
    "forbid_direct": False,
    "media_downloader_enabled": True,
    "export_formats": ["jsonl", "csv"],
    "adaptive_adjust_interval": 10,
    "max_body_bytes": 5 * 1024 * 1024,
    "strict_geo_match": False,
    "frontier_backend": "sqlite",
})

class GlobalConfig:
    def __init__(self, cfg: DictConfig = None):
        self.cfg = OmegaConf.merge(DEFAULT_GLOBAL, cfg if cfg else {})

    def __getattr__(self, name):
        return self.cfg.get(name)

    def get(self, key, default=None):
        return self.cfg.get(key, default)
