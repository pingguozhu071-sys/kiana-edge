import os
from pathlib import Path
from omegaconf import OmegaConf

class ProjectIdentity:
    def __init__(self, project_id: str, base_dir: Path = Path("./projects"), ephemeral: bool = False):
        self.project_id = project_id
        self.ephemeral = ephemeral
        self.dir = base_dir / project_id
        self.dir.mkdir(parents=True, exist_ok=True)
        self.cache_dir = self.dir / "cache"
        self.cache_dir.mkdir(exist_ok=True)
        self.log_dir = self.dir / "logs"
        self.log_dir.mkdir(exist_ok=True)
        self.export_dir = self.dir / "export"
        self.export_dir.mkdir(exist_ok=True)
        self.db_path = self.dir / "frontier.db"
        self.config_file = self.dir / "project.yaml"
        if self.config_file.exists():
            self.config = OmegaConf.load(self.config_file)
        else:
            self.config = OmegaConf.create()
            defaults = OmegaConf.create({
                "privacy": {
                    "cookie_encrypt": False,
                    "log_sanitize": True,
                    "dns_strategy": "doh",
                    "proxy_group": None,
                    "proxy_sticky": True,
                },
                "limits": {
                    "max_depth": 3,
                    "max_pages": 1000,
                    "max_pages_per_domain": 500,
                    "rate_limit_global": 50,
                    "rate_limit_per_domain": 5,
                    "max_runtime_seconds": 3600,
                    "max_duplicate_rate": 0.5,
                },
                "parsers": {
                    "article_selector": ".article-body",
                    "title_selector": "h1",
                },
                "export": {"format": "jsonl"},
                "media_download_enabled": True,
            })
            self.config = OmegaConf.merge(defaults, self.config)
            self.config_file.write_text(OmegaConf.to_yaml(self.config))

    def get_db_path(self):
        return str(self.db_path)

    def get_export_dir(self):
        return str(self.export_dir)
