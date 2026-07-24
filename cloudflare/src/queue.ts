/**
 * Durable Objects - Distributed URL queue and deduplication
 *
 * CrawlQueueDO: Per-domain URL queue with SQLite storage
 * DedupDO: Global URL deduplication coordinator
 */

import { DurableObject } from 'cloudflare:workers';

interface QueueItem {
  taskId: string;
  url: string;
  depth: number;
  status: 'pending' | 'processing' | 'done' | 'failed';
  addedAt: number;
}

export class CrawlQueueDO extends DurableObject {
  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);

    if (url.pathname === '/enqueue' && request.method === 'POST') {
      return this.enqueue(request);
    }

    if (url.pathname === '/dequeue' && request.method === 'POST') {
      return this.dequeue(request);
    }

    if (url.pathname === '/complete' && request.method === 'POST') {
      return this.complete(request);
    }

    if (url.pathname === '/stats' && request.method === 'GET') {
      return this.stats();
    }

    if (url.pathname === '/results' && request.method === 'GET') {
      return this.getResults(url);
    }

    return new Response('Not found', { status: 404 });
  }

  // Enqueue a URL for crawling
  async enqueue(request: Request): Promise<Response> {
    const body = await request.json() as {
      taskId: string;
      url: string;
      maxDepth: number;
      maxPages: number;
      allowedDomains: string[];
    };

    // Initialize schema
    await this.ctx.storage.sql.exec(`
      CREATE TABLE IF NOT EXISTS url_queue (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        task_id TEXT NOT NULL,
        url TEXT NOT NULL,
        depth INTEGER DEFAULT 0,
        status TEXT DEFAULT 'pending',
        added_at INTEGER DEFAULT (unixepoch())
      )
    `);

    await this.ctx.storage.sql.exec(`
      CREATE TABLE IF NOT EXISTS seen_urls (
        url_hash TEXT PRIMARY KEY,
        url TEXT NOT NULL,
        first_seen INTEGER DEFAULT (unixepoch())
      )
    `);

    // Check dedup
    const urlHash = await this.hashUrl(body.url);
    const existing = this.ctx.storage.sql.exec(
      'SELECT 1 FROM seen_urls WHERE url_hash = ? LIMIT 1', urlHash
    ).toArray();

    if (existing.length > 0) {
      return Response.json({ status: 'duplicate', url: body.url });
    }

    // Add to seen set
    this.ctx.storage.sql.exec(
      'INSERT OR IGNORE INTO seen_urls (url_hash, url) VALUES (?, ?)',
      urlHash, body.url
    );

    // Add to queue
    this.ctx.storage.sql.exec(
      'INSERT INTO url_queue (task_id, url, depth, status) VALUES (?, ?, ?, ?)',
      body.taskId, body.url, 0, 'pending'
    );

    // Set up alarm for processing
    const currentAlarm = await this.ctx.storage.getAlarm();
    if (!currentAlarm) {
      await this.ctx.storage.setAlarm(Date.now() + 1000);
    }

    return Response.json({ status: 'queued', url: body.url, taskId: body.taskId });
  }

  // Dequeue a batch of URLs for processing
  async dequeue(request: Request): Promise<Response> {
    const body = await request.json() as { batchSize?: number };
    const batchSize = body.batchSize || 10;

    const items = this.ctx.storage.sql.exec(
      `UPDATE url_queue
       SET status = 'processing'
       WHERE id IN (
         SELECT id FROM url_queue WHERE status = 'pending'
         ORDER BY depth ASC, id ASC LIMIT ?
       )
       RETURNING id, task_id, url, depth`,
      batchSize
    ).toArray();

    return Response.json({ items });
  }

  // Mark a URL as complete
  async complete(request: Request): Promise<Response> {
    const body = await request.json() as { id: number; success: boolean };
    const status = body.success ? 'done' : 'failed';

    this.ctx.storage.sql.exec(
      'UPDATE url_queue SET status = ? WHERE id = ?',
      status, body.id
    );

    return Response.json({ status: 'updated' });
  }

  // Get queue statistics
  async stats(): Promise<Response> {
    const pending = this.ctx.storage.sql.exec(
      "SELECT COUNT(*) as count FROM url_queue WHERE status = 'pending'"
    ).one();

    const processing = this.ctx.storage.sql.exec(
      "SELECT COUNT(*) as count FROM url_queue WHERE status = 'processing'"
    ).one();

    const done = this.ctx.storage.sql.exec(
      "SELECT COUNT(*) as count FROM url_queue WHERE status = 'done'"
    ).one();

    const failed = this.ctx.storage.sql.exec(
      "SELECT COUNT(*) as count FROM url_queue WHERE status = 'failed'"
    ).one();

    const seen = this.ctx.storage.sql.exec(
      "SELECT COUNT(*) as count FROM seen_urls"
    ).one();

    return Response.json({
      pending: pending.count,
      processing: processing.count,
      done: done.count,
      failed: failed.count,
      totalSeen: seen.count,
    });
  }

  // Get crawl results, optionally filtered by task_id
  async getResults(url: URL): Promise<Response> {
    await this.ctx.storage.sql.exec(`
      CREATE TABLE IF NOT EXISTS crawl_results (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        task_id TEXT NOT NULL,
        url TEXT NOT NULL,
        status_code INTEGER,
        title TEXT,
        content_type TEXT,
        content_length INTEGER,
        fetch_time_ms INTEGER,
        depth INTEGER,
        success INTEGER DEFAULT 0,
        fetched_at INTEGER DEFAULT (unixepoch())
      )
    `);

    const taskId = url.searchParams.get('taskId');
    const limit = parseInt(url.searchParams.get('limit') || '50');

    let results;
    if (taskId) {
      results = this.ctx.storage.sql.exec(
        'SELECT * FROM crawl_results WHERE task_id = ? ORDER BY fetched_at DESC LIMIT ?',
        taskId, limit
      ).toArray();
    } else {
      results = this.ctx.storage.sql.exec(
        'SELECT * FROM crawl_results ORDER BY fetched_at DESC LIMIT ?',
        limit
      ).toArray();
    }

    return Response.json(results);
  }

  // Alarm handler - process queued items by actually fetching URLs
  async alarm(): Promise<void> {
    // Ensure schema
    await this.ctx.storage.sql.exec(`
      CREATE TABLE IF NOT EXISTS crawl_results (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        task_id TEXT NOT NULL,
        url TEXT NOT NULL,
        status_code INTEGER,
        title TEXT,
        content_type TEXT,
        content_length INTEGER,
        fetch_time_ms INTEGER,
        depth INTEGER,
        success INTEGER DEFAULT 0,
        fetched_at INTEGER DEFAULT (unixepoch())
      )
    `);

    // Stuck item recovery: mark items stuck in "processing" for >60s as failed
    const stuckItems = this.ctx.storage.sql.exec(
      `UPDATE url_queue
       SET status = 'failed'
       WHERE status = 'processing' AND added_at < (unixepoch() - 60)
       RETURNING id, task_id, url`
    ).toArray();

    for (const stuck of stuckItems) {
      this.ctx.storage.sql.exec(
        `INSERT INTO crawl_results (task_id, url, status_code, fetch_time_ms, depth, success, title)
         VALUES (?, ?, ?, ?, ?, ?, ?)`,
        stuck.task_id as string,
        stuck.url as string,
        0, 60000, 0, 0, 'Stuck item recovered (timeout)'
      );
    }

    // Dequeue a batch of items for processing
    const items = this.ctx.storage.sql.exec(
      `UPDATE url_queue
       SET status = 'processing'
       WHERE id IN (
         SELECT id FROM url_queue WHERE status = 'pending'
         ORDER BY depth ASC, id ASC LIMIT 5
       )
       RETURNING id, task_id, url, depth`
    ).toArray();

    if (items.length === 0) {
      // Check if there are still processing items
      const processing = this.ctx.storage.sql.exec(
        "SELECT COUNT(*) as count FROM url_queue WHERE status = 'processing'"
      ).one();

      if (processing.count > 0) {
        await this.ctx.storage.setAlarm(Date.now() + 5000);
      }
      return;
    }

    // If we recovered stuck items, reschedule immediately
    if (stuckItems.length > 0) {
      console.log(`Recovered ${stuckItems.length} stuck items`);
    }

    // Process each item: fetch the URL and store results
    // Use AbortController for timeout to prevent stuck items
    const FETCH_TIMEOUT_MS = 15000;

    for (const item of items) {
      const fetchStart = Date.now();
      const controller = new AbortController();
      const timeoutId = setTimeout(() => controller.abort(), FETCH_TIMEOUT_MS);

      try {
        const response = await fetch(item.url as string, {
          headers: {
            'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36',
            'Accept': 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
            'Accept-Language': 'en-US,en;q=0.9',
          },
          redirect: 'follow',
          signal: controller.signal,
        });

        const contentType = response.headers.get('Content-Type') || 'text/html';
        const text = await response.text();
        const fetchTime = Date.now() - fetchStart;

        // Extract title
        const titleMatch = text.match(/<title[^>]*>([^<]*)<\/title>/i);
        const title = titleMatch ? titleMatch[1].trim() : '';

        // Store result in DO SQLite
        this.ctx.storage.sql.exec(
          `INSERT INTO crawl_results (task_id, url, status_code, title, content_type, content_length, fetch_time_ms, depth, success)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
          item.task_id as string,
          item.url as string,
          response.status,
          title,
          contentType,
          text.length,
          fetchTime,
          item.depth as number,
          1
        );

        // Extract links for further crawling (if depth allows)
        if ((item.depth as number) < 3) {
          const linkRegex = /href=["']([^"']+)["']/gi;
          let match;
          let linkCount = 0;
          while ((match = linkRegex.exec(text)) !== null && linkCount < 20) {
            const rawLink = match[1];
            // Only store absolute URLs from same domain
            if (rawLink.startsWith('http://') || rawLink.startsWith('https://')) {
              try {
                const linkUrl = new URL(rawLink);
                const baseUrl = new URL(item.url as string);
                if (linkUrl.hostname === baseUrl.hostname) {
                  const linkHash = await this.hashUrl(rawLink);
                  const linkExists = this.ctx.storage.sql.exec(
                    'SELECT 1 FROM seen_urls WHERE url_hash = ? LIMIT 1', linkHash
                  ).toArray();
                  if (linkExists.length === 0) {
                    this.ctx.storage.sql.exec(
                      'INSERT OR IGNORE INTO seen_urls (url_hash, url) VALUES (?, ?)',
                      linkHash, rawLink
                    );
                    this.ctx.storage.sql.exec(
                      'INSERT INTO url_queue (task_id, url, depth, status) VALUES (?, ?, ?, ?)',
                      item.task_id as string, rawLink, (item.depth as number) + 1, 'pending'
                    );
                    linkCount++;
                  }
                }
              } catch {
                // Skip invalid URLs
              }
            }
          }
        }

        // Mark item as done
        this.ctx.storage.sql.exec(
          'UPDATE url_queue SET status = ? WHERE id = ?',
          'done', item.id as number
        );
        clearTimeout(timeoutId);
      } catch (err) {
        clearTimeout(timeoutId);
        // Mark item as failed
        this.ctx.storage.sql.exec(
          'UPDATE url_queue SET status = ? WHERE id = ?',
          'failed', item.id as number
        );

        // Store failure result with error details
        this.ctx.storage.sql.exec(
          `INSERT INTO crawl_results (task_id, url, status_code, fetch_time_ms, depth, success, title)
           VALUES (?, ?, ?, ?, ?, ?, ?)`,
          item.task_id as string,
          item.url as string,
          0,
          Date.now() - fetchStart,
          item.depth as number,
          0,
          String(err).slice(0, 200)
        );
      }
    }

    // Schedule next alarm if there are more items
    const pending = this.ctx.storage.sql.exec(
      "SELECT COUNT(*) as count FROM url_queue WHERE status = 'pending'"
    ).one();

    if (pending.count > 0) {
      await this.ctx.storage.setAlarm(Date.now() + 2000);
    }
  }

  // Simple URL hashing
  private async hashUrl(url: string): Promise<string> {
    const encoder = new TextEncoder();
    const data = encoder.encode(url);
    const hashBuffer = await crypto.subtle.digest('SHA-256', data);
    const hashArray = Array.from(new Uint8Array(hashBuffer));
    return hashArray.map(b => b.toString(16).padStart(2, '0')).join('');
  }
}

export class DedupDO extends DurableObject {
  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);

    if (url.pathname === '/check' && request.method === 'POST') {
      const body = await request.json() as { url: string };
      const hash = await this.hashUrl(body.url);

      await this.ctx.storage.sql.exec(`
        CREATE TABLE IF NOT EXISTS global_seen (
          url_hash TEXT PRIMARY KEY,
          url TEXT NOT NULL,
          domain TEXT,
          first_seen INTEGER DEFAULT (unixepoch())
        )
      `);

      const existing = this.ctx.storage.sql.exec(
        'SELECT 1 FROM global_seen WHERE url_hash = ? LIMIT 1', hash
      ).toArray();

      if (existing.length > 0) {
        return Response.json({ seen: true });
      }

      this.ctx.storage.sql.exec(
        'INSERT OR IGNORE INTO global_seen (url_hash, url, domain) VALUES (?, ?, ?)',
        hash, body.url, new URL(body.url).hostname
      );

      return Response.json({ seen: false });
    }

    if (url.pathname === '/stats' && request.method === 'GET') {
      await this.ctx.storage.sql.exec(`
        CREATE TABLE IF NOT EXISTS global_seen (
          url_hash TEXT PRIMARY KEY,
          url TEXT NOT NULL,
          domain TEXT,
          first_seen INTEGER DEFAULT (unixepoch())
        )
      `);

      const count = this.ctx.storage.sql.exec(
        'SELECT COUNT(*) as count FROM global_seen'
      ).one();

      return Response.json({ totalSeen: count.count });
    }

    return new Response('Not found', { status: 404 });
  }

  private async hashUrl(url: string): Promise<string> {
    const encoder = new TextEncoder();
    const data = encoder.encode(url);
    const hashBuffer = await crypto.subtle.digest('SHA-256', data);
    const hashArray = Array.from(new Uint8Array(hashBuffer));
    return hashArray.map(b => b.toString(16).padStart(2, '0')).join('');
  }
}
