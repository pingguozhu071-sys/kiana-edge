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
 */

export interface Env {
  // AI
  AI: Ai;
  // Durable Objects
  CRAWL_QUEUE: DurableObjectNamespace;
  DEDUP: DurableObjectNamespace;
  // Storage
  PAGES: R2Bucket;
  DB: D1Database;
  CONFIG: KVNamespace;
  VECTORIZE: VectorizeIndex;
  // Browser Rendering
  BROWSER: Fetcher;
  // Config
  JWT_SECRET: string;
  MAX_SUBREQUESTS: string;
  // Langfuse LLM Observability
  LANGFUSE_PUBLIC_KEY: string;
  LANGFUSE_SECRET_KEY: string;
  LANGFUSE_BASE_URL: string;
  // NVIDIA NIM Inference
  NVIDIA_API_KEY: string;
  NVIDIA_BASE_URL: string;
}

// Durable Object classes
export { CrawlQueueDO } from './queue';
export { DedupDO } from './queue';

import { handleGateway } from './gateway';
import { handleCrawl } from './crawler';
import { handleAI } from './ai';

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const url = new URL(request.url);
    const path = url.pathname;

    // CORS headers
    const corsHeaders = {
      'Access-Control-Allow-Origin': '*',
      'Access-Control-Allow-Methods': 'GET, POST, PUT, DELETE, OPTIONS',
      'Access-Control-Allow-Headers': 'Content-Type, Authorization',
    };

    if (request.method === 'OPTIONS') {
      return new Response(null, { headers: corsHeaders });
    }

    try {
      // Route to appropriate handler
      if (path.startsWith('/api/crawl')) {
        return await handleCrawl(request, env, ctx);
      }

      if (path.startsWith('/api/ai')) {
        return await handleAI(request, env);
      }

      if (path.startsWith('/api/')) {
        return await handleGateway(request, env);
      }

      // Health check
      if (path === '/' || path === '/health') {
        return Response.json({
          status: 'ok',
          service: 'kiana-edge',
          version: '0.1.0',
          timestamp: Date.now(),
        });
      }

      return new Response('Not Found', { status: 404, headers: corsHeaders });
    } catch (err) {
      console.error('Unhandled error:', err);
      return Response.json(
        { error: 'Internal server error', message: String(err) },
        { status: 500, headers: corsHeaders }
      );
    }
  },
};
