/**
 * API Gateway - Authentication, routing, task management
 *
 * Endpoints:
 * POST /api/tasks        - Submit a crawl task
 * GET  /api/tasks        - List crawl tasks
 * GET  /api/tasks/:id    - Get task status
 * GET  /api/results      - Get crawl results
 * GET  /api/stats        - Get aggregate statistics
 * GET  /api/download/:key - Download from R2
 * POST /api/search       - Semantic search via Vectorize
 * POST /api/auth/login   - Get JWT token
 */

import type { Env } from './index';

// Simple JWT implementation (no external dependency)
async function signJWT(payload: object, secret: string): Promise<string> {
  const header = { alg: 'HS256', typ: 'JWT' };
  const encodedHeader = base64url(JSON.stringify(header));
  const encodedPayload = base64url(JSON.stringify({ ...payload, iat: Date.now() }));
  const data = `${encodedHeader}.${encodedPayload}`;

  const key = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign']
  );

  const signature = await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(data));
  return `${data}.${arrayBufferToBase64url(signature)}`;
}

async function verifyJWT(token: string, secret: string): Promise<boolean> {
  try {
    const parts = token.split('.');
    if (parts.length !== 3) return false;

    const data = `${parts[0]}.${parts[1]}`;
    const key = await crypto.subtle.importKey(
      'raw',
      new TextEncoder().encode(secret),
      { name: 'HMAC', hash: 'SHA-256' },
      false,
      ['verify']
    );

    const signature = base64urlDecode(parts[2]);
    return await crypto.subtle.verify('HMAC', key, signature, new TextEncoder().encode(data));
  } catch {
    return false;
  }
}

function base64url(str: string): string {
  return btoa(str).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

// Convert ArrayBuffer to base64url string (for HMAC signatures)
function arrayBufferToBase64url(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer);
  let binary = '';
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function base64urlDecode(str: string): ArrayBuffer {
  const base64 = str.replace(/-/g, '+').replace(/_/g, '/');
  const padding = '='.repeat((4 - (base64.length % 4)) % 4);
  const binary = atob(base64 + padding);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

async function authenticate(request: Request, env: Env): Promise<boolean> {
  const auth = request.headers.get('Authorization');
  if (!auth?.startsWith('Bearer ')) return false;
  const token = auth.slice(7);
  return verifyJWT(token, env.JWT_SECRET);
}

export async function handleGateway(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url);
  const path = url.pathname;

  // Login endpoint - returns a JWT
  if (path === '/api/auth/login' && request.method === 'POST') {
    const body = await request.json() as { deviceId?: string };
    const deviceId = body.deviceId || crypto.randomUUID();
    const token = await signJWT(
      { deviceId, role: 'user' },
      env.JWT_SECRET
    );
    return Response.json({ token, deviceId, expiresIn: '7d' });
  }

  // All other endpoints require authentication
  const authed = await authenticate(request, env);
  if (!authed) {
    return Response.json({ error: 'Unauthorized' }, { status: 401 });
  }

  // Submit a crawl task
  if (path === '/api/tasks' && request.method === 'POST') {
    const body = await request.json() as {
      url: string;
      maxDepth?: number;
      maxPages?: number;
      allowedDomains?: string[];
    };

    if (!body.url) {
      return Response.json({ error: 'URL is required' }, { status: 400 });
    }

    // Validate URL
    try {
      new URL(body.url);
    } catch {
      return Response.json({ error: 'Invalid URL' }, { status: 400 });
    }

    // Route to domain-specific Durable Object
    const domain = new URL(body.url).hostname;
    const stub = env.CRAWL_QUEUE.get(env.CRAWL_QUEUE.idFromName(`domain:${domain}`));

    const taskId = crypto.randomUUID();
    const result = await stub.fetch('https://internal/enqueue', {
      method: 'POST',
      body: JSON.stringify({
        taskId,
        url: body.url,
        maxDepth: body.maxDepth || 3,
        maxPages: body.maxPages || 500,
        allowedDomains: body.allowedDomains || [domain],
      }),
    });

    const data = await result.json();
    return Response.json({ taskId, ...data });
  }

  // List tasks
  if (path === '/api/tasks' && request.method === 'GET') {
    const results = await env.DB.prepare(
      'SELECT * FROM tasks ORDER BY created_at DESC LIMIT 50'
    ).all();
    return Response.json(results.results);
  }

  // Get task status
  const taskMatch = path.match(/^\/api\/tasks\/(.+)$/);
  if (taskMatch && request.method === 'GET') {
    const taskId = taskMatch[1];
    const result = await env.DB.prepare(
      'SELECT * FROM tasks WHERE id = ?'
    ).bind(taskId).first();
    return Response.json(result || { error: 'Task not found' }, { status: result ? 200 : 404 });
  }

  // Get crawl results
  if (path === '/api/results' && request.method === 'GET') {
    const limit = parseInt(url.searchParams.get('limit') || '50');
    const offset = parseInt(url.searchParams.get('offset') || '0');
    const results = await env.DB.prepare(
      'SELECT * FROM crawl_results ORDER BY created_at DESC LIMIT ? OFFSET ?'
    ).bind(limit, offset).all();
    return Response.json(results.results);
  }

  // Get statistics
  if (path === '/api/stats' && request.method === 'GET') {
    const stats = await env.DB.prepare(`
      SELECT
        COUNT(*) as total_pages,
        COUNT(DISTINCT domain) as total_domains,
        SUM(content_length) as total_bytes,
        AVG(fetch_time_ms) as avg_fetch_time
      FROM crawl_results
    `).first();
    return Response.json(stats);
  }

  // Download from R2
  const downloadMatch = path.match(/^\/api\/download\/(.+)$/);
  if (downloadMatch && request.method === 'GET') {
    const key = downloadMatch[1];
    const object = await env.PAGES.get(key);
    if (!object) {
      return Response.json({ error: 'Not found' }, { status: 404 });
    }
    return new Response(object.body, {
      headers: {
        'Content-Type': object.httpMetadata?.contentType || 'application/octet-stream',
        'Content-Length': object.size.toString(),
      },
    });
  }

  // Semantic search via Vectorize
  if (path === '/api/search' && request.method === 'POST') {
    const body = await request.json() as { query: string; topK?: number };

    // Generate embedding for the query
    const embedding = await env.AI.run('@cf/baai/bge-base-en-v1.5', {
      text: [body.query],
    }) as { data: number[][] };

    // Search Vectorize
    const results = await env.VECTORIZE.query(embedding.data[0], {
      topK: body.topK || 10,
      returnMetadata: true,
    });

    return Response.json(results);
  }

  return Response.json({ error: 'Not found' }, { status: 404 });
}

// Initialize database schema
export async function initDatabase(env: Env): Promise<void> {
  await env.DB.batch([
    env.DB.prepare(`
      CREATE TABLE IF NOT EXISTS tasks (
        id TEXT PRIMARY KEY,
        url TEXT NOT NULL,
        domain TEXT NOT NULL,
        status TEXT DEFAULT 'pending',
        max_depth INTEGER DEFAULT 3,
        max_pages INTEGER DEFAULT 500,
        pages_crawled INTEGER DEFAULT 0,
        created_at TEXT DEFAULT (datetime('now')),
        completed_at TEXT,
        config_json TEXT
      )
    `),
    env.DB.prepare(`
      CREATE TABLE IF NOT EXISTS crawl_results (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        task_id TEXT NOT NULL,
        url TEXT NOT NULL,
        domain TEXT NOT NULL,
        status_code INTEGER,
        title TEXT,
        content_type TEXT,
        content_length INTEGER,
        title_hash TEXT,
        fetch_time_ms INTEGER,
        depth INTEGER,
        summary TEXT,
        r2_key TEXT,
        created_at TEXT DEFAULT (datetime('now')),
        FOREIGN KEY (task_id) REFERENCES tasks(id)
      )
    `),
    env.DB.prepare(`
      CREATE TABLE IF NOT EXISTS extracted_files (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        task_id TEXT NOT NULL,
        url TEXT NOT NULL,
        filename TEXT NOT NULL,
        content_type TEXT,
        size INTEGER,
        source_page TEXT,
        r2_key TEXT,
        created_at TEXT DEFAULT (datetime('now')),
        FOREIGN KEY (task_id) REFERENCES tasks(id)
      )
    `),
    env.DB.prepare(`
      CREATE INDEX IF NOT EXISTS idx_results_domain ON crawl_results(domain);
    `),
    env.DB.prepare(`
      CREATE INDEX IF NOT EXISTS idx_results_task ON crawl_results(task_id);
    `),
  ]);
}
