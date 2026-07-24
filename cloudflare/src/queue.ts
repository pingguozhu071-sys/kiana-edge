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

  // Alarm handler - process queued items
  async alarm(): Promise<void> {
    // Dequeue and process a batch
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
        // Wait for in-flight requests
        await this.ctx.storage.setAlarm(Date.now() + 5000);
      }
      return;
    }

    // Process each item (this would call the crawler worker)
    // For now, just mark them as done
    for (const item of items) {
      // The actual crawling is done by the Crawler Worker
      // This is just the queue coordinator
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
