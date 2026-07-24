import time, asyncio, sqlite3, aiosqlite, logging
from typing import List, Dict
from .url_utils import url_hash, normalize_url, extract_domain
from .json_util import json_dumps

logger = logging.getLogger(__name__)
LEASE_TIMEOUT = 300

class FrontierDB:
    def __init__(self, db_path):
        self.db_path = db_path
        self._write_queue = asyncio.Queue()
        self._read_conn = None
        self._flush_task = None
        self._init_db()

    def _init_db(self):
        with sqlite3.connect(self.db_path) as conn:
            conn.execute("PRAGMA journal_mode=WAL")
            conn.execute("PRAGMA synchronous=NORMAL")
            conn.execute("PRAGMA cache_size=-262144")
            conn.execute("PRAGMA temp_store=MEMORY")
            conn.execute("PRAGMA mmap_size=536870912")
            conn.execute("PRAGMA busy_timeout=10000")
            conn.execute("""CREATE TABLE IF NOT EXISTS frontier (
                url_hash TEXT PRIMARY KEY, normalized_url TEXT, domain TEXT,
                depth INTEGER DEFAULT 0, priority INTEGER DEFAULT 5,
                status TEXT DEFAULT 'pending', scheduled_at REAL,
                retry_count INTEGER DEFAULT 0, max_retries INTEGER DEFAULT 3,
                leased_at REAL, worker_id TEXT,
                created_at REAL DEFAULT (strftime('%s','now')))""")
            conn.execute("CREATE INDEX IF NOT EXISTS idx_status ON frontier(status, scheduled_at)")
            conn.execute("""CREATE TABLE IF NOT EXISTS pages (
                url_hash TEXT PRIMARY KEY, status_code INTEGER, content_length INTEGER,
                fetch_time REAL, headers TEXT, content_hash TEXT, simhash TEXT,
                duplicate_of TEXT)""")
            conn.execute("""CREATE TABLE IF NOT EXISTS extracted (
                url_hash TEXT PRIMARY KEY, data_json TEXT)""")
            conn.execute("""CREATE TABLE IF NOT EXISTS errors (
                url_hash TEXT, error_type TEXT, error_message TEXT, timestamp REAL)""")
            conn.execute("""CREATE TABLE IF NOT EXISTS dead_letters (
                url_hash TEXT, error_type TEXT, error_message TEXT, body TEXT, timestamp REAL)""")
            conn.commit()

    async def init_async(self):
        self._read_conn = await aiosqlite.connect(self.db_path)
        self._read_conn.row_factory = aiosqlite.Row
        self._flush_task = asyncio.create_task(self._batch_flusher())

    async def _batch_flusher(self):
        while True:
            batch = []
            try:
                item = await self._write_queue.get()
                if item is None:
                    break
                batch.append(item)
                while not self._write_queue.empty() and len(batch) < 1000:
                    batch.append(self._write_queue.get_nowait())
                queries = {}
                for sql, params in batch:
                    queries.setdefault(sql, []).append(params)
                async with aiosqlite.connect(self.db_path) as db:
                    for sql, params_list in queries.items():
                        await db.executemany(sql, params_list)
                    await db.commit()
                for _ in batch:
                    self._write_queue.task_done()
            except Exception as e:
                logger.error(f"DB Flush Error: {e}")
                await asyncio.sleep(0.5)

    async def push(self, url, depth=0, priority=5):
        norm = normalize_url(url)
        uh = url_hash(url)
        await self._write_queue.put((
            "INSERT OR IGNORE INTO frontier (url_hash, normalized_url, domain, depth, priority, status, scheduled_at) VALUES (?,?,?,?,?,?,?)",
            (uh, norm, extract_domain(url), depth, priority, 'pending', time.time())
        ))

    async def write_page(self, url_hash, status_code, content_length, fetch_time, headers, content_hash, simhash=None):
        await self._write_queue.put((
            "INSERT OR REPLACE INTO pages (url_hash, status_code, content_length, fetch_time, headers, content_hash, simhash) VALUES (?,?,?,?,?,?,?)",
            (url_hash, status_code, content_length, fetch_time, headers, content_hash, simhash)
        ))

    async def mark_done(self, url_hash):
        await self._write_queue.put((
            "UPDATE frontier SET status='done', leased_at=NULL, worker_id=NULL WHERE url_hash=?",
            (url_hash,)
        ))

    async def mark_failed(self, url_hash, retry=True, delay=30):
        cursor = await self._read_conn.execute(
            "SELECT retry_count, max_retries FROM frontier WHERE url_hash=?", (url_hash,)
        )
        row = await cursor.fetchone()
        if not row:
            return
        retry_count, max_retries = row
        if retry and retry_count + 1 < max_retries:
            await self._write_queue.put((
                "UPDATE frontier SET status='retry', retry_count=retry_count+1, scheduled_at=?, leased_at=NULL, worker_id=NULL WHERE url_hash=?",
                (time.time() + delay, url_hash)
            ))
        else:
            await self._write_queue.put((
                "UPDATE frontier SET status='dead', leased_at=NULL, worker_id=NULL WHERE url_hash=?",
                (url_hash,)
            ))

    async def write_extracted(self, url_hash, data_json):
        await self._write_queue.put((
            "INSERT OR REPLACE INTO extracted (url_hash, data_json) VALUES (?,?)",
            (url_hash, data_json)
        ))

    async def write_error(self, url_hash, error_type, error_message):
        await self._write_queue.put((
            "INSERT INTO errors (url_hash, error_type, error_message, timestamp) VALUES (?,?,?,?)",
            (url_hash, error_type, error_message, time.time())
        ))

    async def write_dead_letter(self, url_hash, error_type, error_message, body=None):
        await self._write_queue.put((
            "INSERT INTO dead_letters (url_hash, error_type, error_message, body, timestamp) VALUES (?,?,?,?,?)",
            (url_hash, error_type, error_message, body, time.time())
        ))

    async def pop_batch(self, limit=10, worker_id="worker1"):
        await self._write_queue.join()
        async with aiosqlite.connect(self.db_path) as write_conn:
            await write_conn.execute("PRAGMA busy_timeout=10000")
            await write_conn.execute(
                "UPDATE frontier SET status='pending', leased_at=NULL, worker_id=NULL WHERE status='leased' AND leased_at < ?",
                (time.time() - LEASE_TIMEOUT,)
            )
            cursor = await write_conn.execute(
                "SELECT * FROM frontier WHERE (status='pending' OR status='retry') AND scheduled_at <= ? AND retry_count < max_retries ORDER BY priority ASC, scheduled_at ASC LIMIT ?",
                (time.time(), limit)
            )
            rows = await cursor.fetchall()
            if not rows:
                await write_conn.commit()
                return []
            hashes = [row[0] for row in rows]
            await write_conn.executemany(
                "UPDATE frontier SET status='leased', leased_at=?, worker_id=? WHERE url_hash=?",
                [(time.time(), worker_id, h) for h in hashes]
            )
            await write_conn.commit()
            cols = [desc[0] for desc in cursor.description]
            return [dict(zip(cols, row)) for row in rows]

    async def is_visited(self, url_hash):
        cursor = await self._read_conn.execute(
            "SELECT 1 FROM frontier WHERE url_hash=? AND status IN ('done','duplicate')",
            (url_hash,)
        )
        return bool(await cursor.fetchone())

    async def get_counts(self):
        cursor = await self._read_conn.execute(
            "SELECT status, COUNT(*) FROM frontier GROUP BY status"
        )
        rows = await cursor.fetchall()
        return {row[0]: row[1] for row in rows}

    async def count_done_by_domain(self, domain):
        cursor = await self._read_conn.execute(
            "SELECT COUNT(*) FROM frontier WHERE domain=? AND status IN ('done','duplicate')",
            (domain,)
        )
        row = await cursor.fetchone()
        return int(row[0]) if row else 0

    async def close(self):
        if self._flush_task:
            await self._write_queue.put(None)
            await self._flush_task
        if self._read_conn:
            await self._read_conn.close()
