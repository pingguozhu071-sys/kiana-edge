"""
Kiana Crawler - Android Bridge Module
Provides the entry point for Chaquopy to call Python from Kotlin.
"""
import asyncio
import json
import logging
import sys
import os
import threading
from pathlib import Path

# Configure logging to capture all output
logging.basicConfig(
    level=logging.INFO,
    format='%(asctime)s [%(levelname)s] %(name)s: %(message)s',
    stream=sys.stderr
)

logger = logging.getLogger("kiana.bridge")

# Global state
_crawler = None
_loop = None
_thread = None
_log_callback = None
_stats_callback = None
_should_stop = False


class AndroidLogHandler(logging.Handler):
    """Custom log handler that sends logs to Android via callback."""
    def emit(self, record):
        msg = self.format(record)
        try:
            if _log_callback:
                _log_callback(f"{record.levelname}|{record.name}|{msg}")
        except Exception:
            pass


def set_log_callback(callback):
    """Set the log callback function (called from Kotlin)."""
    global _log_callback
    _log_callback = callback
    # Add Android handler to root logger
    root = logging.getLogger()
    handler = AndroidLogHandler()
    handler.setFormatter(logging.Formatter('%(asctime)s [%(levelname)s] %(name)s: %(message)s'))
    root.addHandler(handler)
    logger.info("Log callback registered")


def set_stats_callback(callback):
    """Set the stats callback function (called from Kotlin)."""
    global _stats_callback
    _stats_callback = callback


def _run_crawler_async(seeds, config_overrides, base_dir, export_dir):
    """Run the crawler in an event loop (called from thread)."""
    global _crawler, _should_stop

    try:
        from .config import GlobalConfig
        from .identity import ProjectIdentity
        from .crawler import Crawler
        from omegaconf import OmegaConf

        # Create project identity with Android paths
        project = ProjectIdentity(
            project_id="kiana_android",
            base_dir=Path(base_dir)
        )

        # Override export directory
        project.export_dir = Path(export_dir)
        project.export_dir.mkdir(parents=True, exist_ok=True)

        # Create global config with overrides
        cfg_overrides = OmegaConf.create(config_overrides or {})
        global_cfg = GlobalConfig(cfg_overrides)

        # Apply limits from config
        if 'max_pages' in (config_overrides or {}):
            project.config.limits.max_pages = config_overrides['max_pages']
        if 'max_depth' in (config_overrides or {}):
            project.config.limits.max_depth = config_overrides['max_depth']
        if 'concurrency' in (config_overrides or {}):
            global_cfg.cfg.global_concurrency = config_overrides['concurrency']

        # Create and setup crawler
        _crawler = Crawler(project, global_cfg)
        _crawler.setup = asyncio.coroutine(_crawler.setup) if not asyncio.iscoroutinefunction(_crawler.setup) else _crawler.setup

        loop = asyncio.new_event_loop()
        asyncio.set_event_loop(loop)

        logger.info(f"Starting crawler with {len(seeds)} seeds")

        async def run():
            await _crawler.setup()
            await _crawler.run(seeds)
            # Export results
            await _export_results(project, global_cfg)
            # Send final stats
            if _stats_callback:
                stats = _crawler.get_stats()
                _stats_callback(json.dumps(stats))

        loop.run_until_complete(run())
        logger.info("Crawler finished successfully")

    except Exception as e:
        logger.error(f"Crawler error: {e}", exc_info=True)
    finally:
        if _crawler:
            loop.run_until_complete(_crawler._graceful_shutdown())


async def _export_results(project, global_cfg):
    """Export results to JSONL/CSV."""
    try:
        import aiosqlite
        export_path = str(project.export_dir / "results.jsonl")
        db_path = project.get_db_path()

        async with aiosqlite.connect(db_path) as db:
            db.row_factory = aiosqlite.Row
            cursor = await db.execute(
                "SELECT e.data_json FROM extracted e "
                "INNER JOIN frontier f ON e.url_hash = f.url_hash "
                "WHERE f.status = 'done'"
            )
            rows = await cursor.fetchall()

            with open(export_path, 'w', encoding='utf-8') as f:
                for row in rows:
                    f.write(row[0] + '\n')

        logger.info(f"Exported {len(rows)} results to {export_path}")

        # Also export CSV summary
        csv_path = str(project.export_dir / "summary.csv")
        async with aiosqlite.connect(db_path) as db:
            db.row_factory = aiosqlite.Row
            cursor = await db.execute(
                "SELECT f.normalized_url, f.domain, p.status_code, p.content_length, "
                "p.fetch_time, p.content_hash "
                "FROM frontier f LEFT JOIN pages p ON f.url_hash = p.url_hash "
                "WHERE f.status = 'done'"
            )
            rows = await cursor.fetchall()

            with open(csv_path, 'w', encoding='utf-8') as f:
                f.write("url,domain,status_code,content_length,fetch_time,content_hash\n")
                for row in rows:
                    vals = [str(row[k] or '') for k in ['normalized_url', 'domain', 'status_code', 'content_length', 'fetch_time', 'content_hash']]
                    f.write(','.join(vals) + '\n')

        logger.info(f"CSV summary exported to {csv_path}")

    except Exception as e:
        logger.error(f"Export error: {e}")


def start_crawler(seeds_json, config_json, base_dir, export_dir):
    """Start the crawler in a background thread (called from Kotlin)."""
    global _thread, _should_stop

    _should_stop = False

    seeds = json.loads(seeds_json) if isinstance(seeds_json, str) else seeds_json
    config = json.loads(config_json) if isinstance(config_json, str) else (config_json or {})

    def thread_target():
        _run_crawler_async(seeds, config, base_dir, export_dir)

    _thread = threading.Thread(target=thread_target, daemon=True)
    _thread.start()
    return True


def stop_crawler():
    """Stop the running crawler (called from Kotlin)."""
    global _should_stop
    _should_stop = True
    if _crawler:
        _crawler.stop()
    logger.info("Stop signal sent to crawler")
    return True


def get_stats():
    """Get current crawler statistics (called from Kotlin)."""
    if _crawler:
        stats = _crawler.get_stats()
        return json.dumps(stats)
    return json.dumps({"crawled": 0, "success": 0, "failed": 0, "queue_size": 0})


def test_python():
    """Test function to verify Python is working (called from Kotlin)."""
    return "Kiana Python bridge is operational. Python version: " + sys.version
