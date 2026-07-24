"""Bridge module - handles communication between Python and Kotlin via Chaquopy"""

import json
import logging
from typing import Any

logger = logging.getLogger("kiana.bridge")


class KotlinBridge:
    """Bridge for calling Kotlin methods from Python"""

    def __init__(self, kotlin_callback):
        """Initialize with a Kotlin callback object"""
        self.callback = kotlin_callback

    def on_page_crawled(self, result_json: str):
        """Notify Kotlin that a page has been crawled"""
        try:
            self.callback.onPageCrawled(result_json)
        except Exception as e:
            logger.error(f"Bridge error onPageCrawled: {e}")

    def on_crawl_complete(self, stats_json: str):
        """Notify Kotlin that the crawl is complete"""
        try:
            self.callback.onCrawlComplete(stats_json)
        except Exception as e:
            logger.error(f"Bridge error onCrawlComplete: {e}")

    def on_log(self, level: int, message: str):
        """Send a log message to Kotlin"""
        try:
            self.callback.onLog(level, message)
        except Exception as e:
            logger.error(f"Bridge error onLog: {e}")

    def on_error(self, message: str):
        """Send an error to Kotlin"""
        try:
            self.callback.onError(message)
        except Exception as e:
            logger.error(f"Bridge error onError: {e}")

    def on_file_extracted(self, file_json: str):
        """Notify Kotlin that a file has been extracted"""
        try:
            self.callback.onFileExtracted(file_json)
        except Exception as e:
            logger.error(f"Bridge error onFileExtracted: {e}")

    def on_stats_update(self, stats_json: str):
        """Send updated statistics to Kotlin"""
        try:
            self.callback.onStatsUpdate(stats_json)
        except Exception as e:
            logger.error(f"Bridge error onStatsUpdate: {e}")
