/**
 * Kiana Edge Backend - Cloudflare Workers
 *
 * Architecture:
 * - API Gateway (JWT auth, rate limiting, routing)
 * - Durable Objects (domain-sharded URL queue, dedup)
 * - Crawler Worker (proxy with header randomization, IP rotation)
 * - Workers AI (summarization, embeddings, classification)
 * - Storage: R2 (page snapshots), D1 (metadata), KV (config), Vectorize (embeddings)
 * - Browser Rendering (JS-heavy pages)
 * - Langfuse LLM Observability (tracing, cost estimation)
 * - NVIDIA NIM (cloud LLM inference - Nemotron, DeepSeek-R1, Qwen3)
 */

export interface Env {
  // AI
  AI: Ai;
  // Durable Objects
  CRAWL_QUEUE: DurableObjectNamespace;
  DEDUP: DurableObjectNamespace;
  // Storage
  PAGES?: R2Bucket;
  DB: D1Database;
  CONFIG: KVNamespace;
  VECTORIZE: VectorizeIndex;
  // Browser Rendering (optional - not supported in local dev)
  BROWSER?: Fetcher;
  // Config
  JWT_SECRET: string;
  MAX_SUBREQUESTS: string;
  // Langfuse LLM Observability (optional - gracefully degrades)
  LANGFUSE_PUBLIC_KEY?: string;
  LANGFUSE_SECRET_KEY?: string;
  LANGFUSE_BASE_URL: string;
  // NVIDIA NIM Inference (optional - gracefully degrades to Workers AI)
  NVIDIA_API_KEY?: string;
  NVIDIA_BASE_URL: string;
}

// Durable Object classes
export { CrawlQueueDO } from './queue';
export { DedupDO } from './queue';

import { handleGateway, authenticate } from './gateway';
import { handleCrawl } from './crawler';
import { handleAI } from './ai';

const CORS_HEADERS: Record<string, string> = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': 'GET, POST, PUT, DELETE, OPTIONS',
  'Access-Control-Allow-Headers': 'Content-Type, Authorization',
};

/** Wrap any Response with CORS headers */
function withCors(response: Response): Response {
  const newResponse = new Response(response.body, response);
  for (const [key, value] of Object.entries(CORS_HEADERS)) {
    newResponse.headers.set(key, value);
  }
  return newResponse;
}

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const url = new URL(request.url);
    const path = url.pathname;

    // Handle CORS preflight
    if (request.method === 'OPTIONS') {
      return new Response(null, { headers: CORS_HEADERS });
    }

    try {
      let response: Response;

      // Route to appropriate handler
      if (path.startsWith('/api/crawl')) {
        // CRITICAL FIX: Require authentication for crawl endpoints (prevents SSRF + open proxy)
        const authed = await authenticate(request, env);
        if (!authed) {
          response = Response.json({ error: 'Unauthorized' }, { status: 401 });
        } else {
          response = await handleCrawl(request, env, ctx);
        }
      } else if (path.startsWith('/api/ai')) {
        // CRITICAL FIX: Require authentication for AI endpoints (prevents quota abuse)
        const authed = await authenticate(request, env);
        if (!authed) {
          response = Response.json({ error: 'Unauthorized' }, { status: 401 });
        } else {
          response = await handleAI(request, env);
        }
      } else if (path.startsWith('/api/')) {
        response = await handleGateway(request, env);
      } else if (path === '/' || path === '/health') {
        response = Response.json({
          status: 'ok',
          service: 'kiana-edge',
          version: '0.2.0',
          timestamp: Date.now(),
        });
      } else {
        response = new Response('Not Found', { status: 404 });
      }

      return withCors(response);
    } catch (err) {
      console.error('Unhandled error:', err);
      return Response.json(
        { error: 'Internal server error', message: String(err) },
        { status: 500, headers: CORS_HEADERS }
      );
    }
  },
};
