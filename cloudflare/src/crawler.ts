/**
 * Crawler Worker - Proxy layer with header randomization and IP rotation
 *
 * Endpoints:
 * POST /api/crawl/fetch    - Fetch a URL through the Cloudflare proxy
 * POST /api/crawl/render   - Render a JS-heavy page via Browser Rendering
 * POST /api/crawl/batch    - Batch fetch multiple URLs
 */

import type { Env } from './index';

const USER_AGENTS = [
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36',
  'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36',
  'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36',
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0',
  'Mozilla/5.0 (Macintosh; Intel Mac OS X 14_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.2 Safari/605.1.15',
];

const ACCEPT_LANGUAGES = [
  'en-US,en;q=0.9',
  'en-US,en;q=0.9,zh-CN;q=0.8,zh;q=0.7',
  'zh-CN,zh;q=0.9,en;q=0.8',
  'en-GB,en;q=0.9,en-US;q=0.8',
  'ja-JP,ja;q=0.9,en-US;q=0.7,en;q=0.6',
];

function randomFrom<T>(arr: T[]): T {
  return arr[Math.floor(Math.random() * arr.length)];
}

function buildRandomHeaders(): Headers {
  const headers = new Headers({
    'User-Agent': randomFrom(USER_AGENTS),
    'Accept': 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
    'Accept-Language': randomFrom(ACCEPT_LANGUAGES),
    'Accept-Encoding': 'gzip, deflate, br',
    'Connection': 'keep-alive',
    'Upgrade-Insecure-Requests': '1',
    'Sec-Fetch-Dest': 'document',
    'Sec-Fetch-Mode': 'navigate',
    'Sec-Fetch-Site': 'none',
    'Sec-Fetch-User': '?1',
    'Cache-Control': 'no-cache',
    'Pragma': 'no-cache',
  });

  // Occasionally add DNT (Do Not Track) - 30% chance
  if (Math.random() < 0.3) {
    headers.set('DNT', '1');
  }

  return headers;
}

export async function handleCrawl(
  request: Request,
  env: Env,
  ctx: ExecutionContext
): Promise<Response> {
  const url = new URL(request.url);
  const path = url.pathname;

  // Fetch a URL through the proxy
  if (path === '/api/crawl/fetch' && request.method === 'POST') {
    return proxyFetch(request, env, ctx);
  }

  // Render a JS-heavy page via Browser Rendering
  if (path === '/api/crawl/render' && request.method === 'POST') {
    return browserRender(request, env);
  }

  // Batch fetch
  if (path === '/api/crawl/batch' && request.method === 'POST') {
    return batchFetch(request, env, ctx);
  }

  return Response.json({ error: 'Not found' }, { status: 404 });
}

// Proxy fetch with header randomization
async function proxyFetch(
  request: Request,
  env: Env,
  ctx: ExecutionContext
): Promise<Response> {
  const body = await request.json() as {
    url: string;
    taskId?: string;
    storeResult?: boolean;
  };

  if (!body.url) {
    return Response.json({ error: 'URL is required' }, { status: 400 });
  }

  const fetchStart = Date.now();
  const headers = buildRandomHeaders();

  // AbortController for 30s timeout
  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), 30000);

  try {
    const response = await fetch(body.url, {
      headers,
      redirect: 'follow',
      signal: controller.signal,
      cf: {
        // Cloudflare-specific options
        cacheTtl: 0,
        cacheEverything: false,
      },
    });

    const fetchTime = Date.now() - fetchStart;
    const contentType = response.headers.get('Content-Type') || 'text/html';
    const text = await response.text();
    const contentLength = text.length;
    clearTimeout(timeoutId);

    // Store in R2 if requested
    let r2Key: string | undefined;
    if (body.storeResult && body.taskId && env.PAGES) {
      r2Key = `pages/${body.taskId}/${btoa(body.url).replace(/[/+=]/g, '_')}.html`;
      await env.PAGES.put(r2Key, text, {
        httpMetadata: { contentType },
        customMetadata: {
          url: body.url,
          taskId: body.taskId,
          fetchedAt: new Date().toISOString(),
          statusCode: response.status.toString(),
        },
      });
    }

    // Store metadata in D1 regardless of R2 availability
    if (body.taskId) {
      const domain = new URL(body.url).hostname;
      const title = extractTitle(text);
      await env.DB.prepare(
        `INSERT INTO crawl_results (task_id, url, domain, status_code, title, content_type, content_length, fetch_time_ms, depth, r2_key)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
      ).bind(
        body.taskId, body.url, domain, response.status,
        title, contentType, contentLength, fetchTime, 0, r2Key || null
      ).run();
    }

    return Response.json({
      url: body.url,
      finalUrl: response.url,
      statusCode: response.status,
      contentType,
      contentLength,
      fetchTimeMs: fetchTime,
      title: extractTitle(text),
      body: text,
      r2Key,
      success: response.ok,
    });
  } catch (err) {
    clearTimeout(timeoutId);
    const fetchTime = Date.now() - fetchStart;
    const errorMsg = err instanceof Error ? err.name === 'AbortError' ? 'Request timed out after 30s' : err.message : String(err);
    return Response.json({
      url: body.url,
      success: false,
      error: errorMsg,
      fetchTimeMs: fetchTime,
    }, { status: 502 });
  }
}

// Browser Rendering for JS-heavy pages
async function browserRender(request: Request, env: Env): Promise<Response> {
  const body = await request.json() as { url: string; taskId?: string };
  const fetchStart = Date.now();

  try {
    if (!env.BROWSER) {
      return Response.json({
        url: body.url,
        success: false,
        error: 'Browser Rendering not configured. Enable via wrangler.toml [browser] binding.',
        fetchTimeMs: Date.now() - fetchStart,
      }, { status: 503 });
    }

    // Use the Browser Rendering binding
    const browser = await (env as any).BROWSER.launch();
    const page = await browser.newPage();

    // Set random viewport
    const width = 1280 + Math.floor(Math.random() * 640);
    const height = 720 + Math.floor(Math.random() * 360);
    await page.setViewport({ width, height });

    await page.goto(body.url, { waitUntil: 'networkidle0', timeout: 30000 });

    // Wait a bit for dynamic content
    await new Promise(resolve => setTimeout(resolve, 2000));

    const content = await page.content();
    const title = await page.title();

    await browser.close();

    const fetchTime = Date.now() - fetchStart;

    // Store in R2 if available
    let r2Key: string | undefined;
    if (body.taskId && env.PAGES) {
      r2Key = `renders/${body.taskId}/${btoa(body.url).replace(/[/+=]/g, '_')}.html`;
      await env.PAGES.put(r2Key, content, {
        httpMetadata: { contentType: 'text/html' },
        customMetadata: { url: body.url, taskId: body.taskId, rendered: 'true' },
      });
    }

    return Response.json({
      url: body.url,
      title,
      statusCode: 200,
      contentLength: content.length,
      fetchTimeMs: fetchTime,
      body: content,
      r2Key,
      rendered: true,
      success: true,
    });
  } catch (err) {
    return Response.json({
      url: body.url,
      success: false,
      error: String(err),
      fetchTimeMs: Date.now() - fetchStart,
    }, { status: 502 });
  }
}

// Batch fetch multiple URLs
async function batchFetch(
  request: Request,
  env: Env,
  ctx: ExecutionContext
): Promise<Response> {
  const body = await request.json() as { urls: string[]; taskId?: string };

  if (!body.urls || body.urls.length === 0) {
    return Response.json({ error: 'URLs array is required' }, { status: 400 });
  }

  // Limit batch size
  const urls = body.urls.slice(0, 20);

  const promises = urls.map(async (url) => {
    const headers = buildRandomHeaders();
    const fetchStart = Date.now();

    try {
      const response = await fetch(url, { headers, redirect: 'follow' });
      const text = await response.text();
      const fetchTime = Date.now() - fetchStart;

      return {
        url,
        statusCode: response.status,
        contentType: response.headers.get('Content-Type') || 'text/html',
        contentLength: text.length,
        fetchTimeMs: fetchTime,
        title: extractTitle(text),
        success: response.ok,
        body: text,
      };
    } catch (err) {
      return {
        url,
        success: false,
        error: String(err),
        fetchTimeMs: Date.now() - fetchStart,
      };
    }
  });

  const results = await Promise.all(promises);

  return Response.json({ results, total: results.length });
}

// Extract <title> from HTML
function extractTitle(html: string): string {
  const match = html.match(/<title[^>]*>([^<]*)<\/title>/i);
  return match ? match[1].trim() : '';
}
