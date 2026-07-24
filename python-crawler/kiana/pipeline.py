"""Pipeline module - orchestrates crawl stages with error handling"""

import json
import logging
import time
from typing import Dict, Any, Optional

logger = logging.getLogger("kiana.pipeline")


class CrawlPipeline:
    """Orchestrates the crawl pipeline with self-healing"""

    def __init__(self, callback=None):
        self.callback = callback
        self.error_patterns: Dict[str, str] = {
            "timeout": "retry_with_longer_timeout",
            "connection_refused": "retry_with_proxy",
            "403": "retry_with_different_headers",
            "404": "skip_url",
            "500": "retry_once",
            "redirect_loop": "skip_url",
            "ssl_error": "retry_without_ssl_verify",
        }

    def handle_error(self, url: str, error: str) -> Dict[str, Any]:
        """Analyze an error and determine recovery action"""
        error_lower = error.lower()

        for pattern, action in self.error_patterns.items():
            if pattern in error_lower:
                logger.info(f"Error pattern '{pattern}' matched for {url}, action: {action}")
                return {
                    "url": url,
                    "pattern": pattern,
                    "action": action,
                    "should_retry": action.startswith("retry"),
                }

        return {
            "url": url,
            "pattern": "unknown",
            "action": "skip_url",
            "should_retry": False,
        }

    def log_event(self, level: str, message: str, module: str = "pipeline"):
        """Send a log event to the callback"""
        if self.callback:
            try:
                level_map = {"debug": 0, "info": 1, "warn": 2, "error": 3}
                self.callback.onLog(level_map.get(level, 1), f"[{module}] {message}")
            except Exception:
                pass
