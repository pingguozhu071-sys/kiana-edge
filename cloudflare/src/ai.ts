/**
 * Workers AI Integration - Summarization, embeddings, classification
 *
 * Endpoints:
 * POST /api/ai/summarize    - Summarize text
 * POST /api/ai/embed        - Generate embeddings
 * POST /api/ai/classify     - Classify content
 * POST /api/ai/extract      - Extract entities
 * POST /api/ai/quality      - Score content quality
 * POST /api/ai/chat         - LLM chat completion
 * POST /api/ai/route        - Multi-model routing (Cloudflare + NVIDIA)
 *
 * All AI calls are traced via Langfuse for observability.
 * Supports dual-layer inference: Cloudflare Workers AI + NVIDIA NIM.
 */

import type { Env } from './index';
import { langfuse } from './langfuse';
import { nvidiaInference } from './nvidia';

export async function handleAI(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url);
  const path = url.pathname;

  // Initialize Langfuse from env
  if (!langfuse.isConfigured() && env.LANGFUSE_PUBLIC_KEY && env.LANGFUSE_SECRET_KEY) {
    langfuse.configure(
      env.LANGFUSE_PUBLIC_KEY,
      env.LANGFUSE_SECRET_KEY,
      env.LANGFUSE_BASE_URL || 'https://cloud.langfuse.com',
    );
  }

  // Initialize NVIDIA NIM from env
  if (!nvidiaInference.isConfigured() && env.NVIDIA_API_KEY) {
    nvidiaInference.configure(env.NVIDIA_API_KEY, env.NVIDIA_BASE_URL || 'https://integrate.api.nvidia.com');
  }

  // Check if AI binding might be available (will try-catch at call site)
  // In local dev mode, env.AI exists but env.AI.run() throws
  const aiAvailable = true; // Will be validated via try-catch in each function

  if (path === '/api/ai/summarize' && request.method === 'POST') {
    return summarize(request, env, aiAvailable);
  }

  if (path === '/api/ai/embed' && request.method === 'POST') {
    return embed(request, env, aiAvailable);
  }

  if (path === '/api/ai/classify' && request.method === 'POST') {
    return classify(request, env, aiAvailable);
  }

  if (path === '/api/ai/chat' && request.method === 'POST') {
    return chat(request, env, aiAvailable);
  }

  if (path === '/api/ai/quality' && request.method === 'POST') {
    return qualityScore(request, env, aiAvailable);
  }

  if (path === '/api/ai/extract' && request.method === 'POST') {
    return extractEntities(request, env, aiAvailable);
  }

  // Multi-model routing - picks best model based on task type
  if (path === '/api/ai/route' && request.method === 'POST') {
    return routeInference(request, env, aiAvailable);
  }

  return Response.json({ error: 'Not found' }, { status: 404 });
}

// Helper: generate a local fallback response when Workers AI is unavailable
function localFallback(task: string, input?: unknown): Response {
  const warnings: Record<string, string> = {
    chat: 'Workers AI not available in local dev mode. Use --remote flag or deploy to production.',
    embed: 'Workers AI embeddings not available in local dev mode.',
    summarize: 'Workers AI summarization not available in local dev mode.',
    classify: 'Workers AI classification not available in local dev mode.',
    quality: 'Workers AI quality scoring not available in local dev mode.',
  };

  if (task === 'embed') {
    // Return a zero vector as fallback
    return Response.json({
      embeddings: [[0]],
      dimensions: 0,
      model: 'local-fallback',
      latencyMs: 0,
      count: 1,
      warning: warnings.embed,
    });
  }

  if (task === 'summarize') {
    const text = (input as { text?: string })?.text || '';
    // Simple extractive summary: first 2 sentences
    const sentences = text.split(/[.!?]+/).filter(s => s.trim().length > 20);
    const summary = sentences.slice(0, 2).join('. ') + '.';
    return Response.json({
      summary,
      model: 'local-extractive',
      latencyMs: 0,
      inputLength: text.length,
      warning: warnings.summarize,
    });
  }

  return Response.json({
    response: 'Local fallback mode - Workers AI not available.',
    model: 'local-fallback',
    provider: 'local',
    latencyMs: 0,
    warning: warnings[task] || 'AI not available in local mode.',
  });
}

// Helper: check if error indicates AI is unavailable in local dev mode
function isAIUnavailable(err: unknown): boolean {
  const msg = String(err);
  return msg.includes('run remotely') ||
    msg.includes('not supported') ||
    msg.includes('Not logged in') ||
    msg.includes('InferenceUpstreamError') ||
    msg.includes('AI binding needs to be run remotely') ||
    msg.includes('not configured');
}

// Helper: safely call Workers AI with automatic fallback
async function safeAI<T>(
  env: Env,
  model: string,
  input: unknown,
  fallbackTask: string,
  fallbackInput?: unknown,
): Promise<{ result: T | null; fallback: Response | null }> {
  try {
    const result = await env.AI.run(model, input as Record<string, unknown>) as T;
    return { result, fallback: null };
  } catch (err) {
    if (isAIUnavailable(err)) {
      return { result: null, fallback: localFallback(fallbackTask, fallbackInput) };
    }
    throw err;
  }
}

// Summarize text using BART Large CNN
async function summarize(request: Request, env: Env, aiAvailable: boolean): Promise<Response> {
  const body = await request.json() as { text: string; maxLength?: number };
  const fetchStart = Date.now();

  if (!body.text || body.text.length < 100) {
    return Response.json({ error: 'Text too short for summarization' }, { status: 400 });
  }

  // Truncate to model's input limit
  const text = body.text.slice(0, 8000);

  const { result, fallback } = await safeAI<{ summary?: string }>(
    env,
    '@cf/facebook/bart-large-cnn',
    { input_text: text, max_length: body.maxLength || 256 },
    'summarize',
    body,
  );

  if (fallback) return fallback;

  return Response.json({
    summary: result?.summary,
    model: 'bart-large-cnn',
    latencyMs: Date.now() - fetchStart,
    inputLength: text.length,
  });
}

// Generate embeddings for RAG / semantic search
async function embed(request: Request, env: Env, aiAvailable: boolean): Promise<Response> {
  const body = await request.json() as {
    text: string | string[];
    storeInVectorize?: boolean;
    metadata?: Record<string, string>;
  };
  const fetchStart = Date.now();

  const texts = Array.isArray(body.text) ? body.text : [body.text];

  const { result, fallback } = await safeAI<{ data: number[][] }>(
    env,
    '@cf/baai/bge-base-en-v1.5',
    { text: texts },
    'embed',
    body,
  );

  if (fallback) return fallback;

  // Optionally store in Vectorize
  if (body.storeInVectorize && body.metadata && result?.data) {
    const vectors = result.data.map((values, i) => ({
      id: body.metadata!.id || `vec_${Date.now()}_${i}`,
      values,
      metadata: {
        ...body.metadata,
        text: texts[i].slice(0, 1000),
        createdAt: new Date().toISOString(),
      },
    }));

    try {
      await env.VECTORIZE.upsert(vectors);
    } catch {
      // Vectorize not available in local mode - skip
    }
  }

  return Response.json({
    embeddings: result?.data || [],
    dimensions: result?.data?.[0]?.length || 0,
    model: 'bge-base-en-v1.5',
    latencyMs: Date.now() - fetchStart,
    count: texts.length,
  });
}

// Classify content type
async function classify(request: Request, env: Env, aiAvailable: boolean): Promise<Response> {
  const body = await request.json() as { text: string; title?: string };
  const fetchStart = Date.now();

  const prompt = `Classify the following web page content into one of these categories:
- news (news article)
- blog (personal/professional blog post)
- product (product/service page)
- documentation (technical documentation)
- forum (forum/discussion thread)
- social (social media post)
- video (video/media page)
- listing (directory/listing page)
- other

Title: ${body.title || 'N/A'}
Content preview: ${body.text.slice(0, 500)}

Respond with ONLY the category name, nothing else.`;

  try {
    const result = await env.AI.run('@cf/meta/llama-3.3-70b-instruct-fp8-fast', {
      messages: [
        { role: 'system', content: 'You are a content classification assistant. Respond with only the category name.' },
        { role: 'user', content: prompt },
      ],
      max_tokens: 10,
    }) as { response?: string };

    const category = (result.response || 'other').trim().toLowerCase();

    return Response.json({
      category,
      model: 'llama-3.3-70b',
      latencyMs: Date.now() - fetchStart,
    });
  } catch (err) {
    if (isAIUnavailable(err)) {
      // Local keyword-based fallback
      const text = (body.text || '').toLowerCase();
      const title = (body.title || '').toLowerCase();
      const combined = text + ' ' + title;
      let category = 'other';
      if (/news|breaking|reported|according/.test(combined)) category = 'news';
      else if (/blog|posted|author|share|comment/.test(combined)) category = 'blog';
      else if (/buy|price|product|cart|shop/.test(combined)) category = 'product';
      else if (/documentation|api|guide|reference|tutorial/.test(combined)) category = 'documentation';
      else if (/forum|thread|reply|discussion/.test(combined)) category = 'forum';
      else if (/facebook|twitter|instagram|share|follow/.test(combined)) category = 'social';
      return Response.json({ category, model: 'local-keyword', latencyMs: 0, warning: 'Workers AI not available in local dev mode.' });
    }
    throw err;
  }
}

// Chat completion (OpenAI-compatible) - supports Cloudflare + NVIDIA NIM
async function chat(request: Request, env: Env, aiAvailable: boolean): Promise<Response> {
  const body = await request.json() as {
    messages: Array<{ role: string; content: string }>;
    model?: string;
    maxTokens?: number;
    provider?: 'cloudflare' | 'nvidia' | 'auto';
  };
  const fetchStart = Date.now();

  const provider = body.provider || 'auto';
  const useNvidia = provider === 'nvidia' ||
    (provider === 'auto' && nvidiaInference.isConfigured() && (body.model?.includes('nemotron') || false));

  // NVIDIA NIM path (works in local mode since it's an external API)
  if (useNvidia && nvidiaInference.isConfigured()) {
    const model = body.model || 'nvidia/llama-3.3-nemotron-super-49b-v1';
    const result = await langfuse.trace(
      'nvidia-chat',
      { messages: body.messages, model },
      async () => {
        return nvidiaInference.chat(body.messages, {
          model,
          maxTokens: body.maxTokens || 1024,
        });
      },
      { model, metadata: { provider: 'nvidia' } },
    );

    return Response.json({
      response: result.content,
      model,
      provider: 'nvidia',
      usage: result.usage,
      latencyMs: Date.now() - fetchStart,
    });
  }

  // Local fallback when Workers AI is not available
  if (!aiAvailable) {
    return localFallback('chat', body);
  }

  // Cloudflare Workers AI inference
  const model = body.model || '@cf/meta/llama-3.3-70b-instruct-fp8-fast';
  try {
    const result = await langfuse.trace(
      'cf-chat',
      { messages: body.messages, model },
      async () => {
        return env.AI.run(model, {
          messages: body.messages,
          max_tokens: body.maxTokens || 1024,
        }) as Promise<{ response?: string }>;
      },
      { model, metadata: { provider: 'cloudflare' } },
    );

    return Response.json({
      response: result.response,
      model,
      provider: 'cloudflare',
      latencyMs: Date.now() - fetchStart,
    });
  } catch (err) {
    // Fallback to local mode if Workers AI is not available
    if (isAIUnavailable(err)) {
      return localFallback('chat', body);
    }
    throw err;
  }
}

// Quality score - assess content quality
async function qualityScore(request: Request, env: Env, aiAvailable: boolean): Promise<Response> {
  const body = await request.json() as { text: string; title?: string };
  const fetchStart = Date.now();

  const prompt = `Analyze the quality of this web page content. Score each dimension from 0-10:
1. Information density (useful facts per paragraph)
2. Readability (clarity and structure)
3. Uniqueness (likely original content vs boilerplate)
4. Authority (appears trustworthy)

Title: ${body.title || 'N/A'}
Content: ${body.text.slice(0, 2000)}

Respond in JSON format: {"density": N, "readability": N, "uniqueness": N, "authority": N, "overall": N}`;

  try {
    const result = await env.AI.run('@cf/meta/llama-3.3-70b-instruct-fp8-fast', {
      messages: [
        { role: 'system', content: 'You are a content quality analyst. Respond only with valid JSON.' },
        { role: 'user', content: prompt },
      ],
      max_tokens: 200,
    }) as { response?: string };

    let scores;
    try {
      scores = JSON.parse(result.response || '{}');
    } catch {
      scores = { density: 5, readability: 5, uniqueness: 5, authority: 5, overall: 5 };
    }

    return Response.json({
      scores,
      model: 'llama-3.3-70b',
      latencyMs: Date.now() - fetchStart,
    });
  } catch (err) {
    if (isAIUnavailable(err)) {
      // Local heuristic fallback
      const text = body.text || '';
      const words = text.split(/\s+/).filter(w => w.length > 0);
      const sentences = text.split(/[.!?]+/).filter(s => s.trim().length > 0);
      const avgSentenceLen = words.length / Math.max(sentences.length, 1);
      const uniqueWords = new Set(words.map(w => w.toLowerCase())).size;
      const lexicalDiversity = uniqueWords / Math.max(words.length, 1);
      const density = Math.min(10, Math.round(words.length / 50));
      const readability = Math.max(1, Math.min(10, Math.round(10 - avgSentenceLen / 5)));
      const uniqueness = Math.round(lexicalDiversity * 10);
      const authority = text.match(/https?:\/\//g) ? 7 : 5;
      return Response.json({
        scores: { density, readability, uniqueness, authority, overall: Math.round((density + readability + uniqueness + authority) / 4) },
        model: 'local-heuristic',
        latencyMs: 0,
        warning: 'Workers AI not available in local dev mode.',
      });
    }
    throw err;
  }
}

// Entity extraction - extract named entities from text
async function extractEntities(request: Request, env: Env, aiAvailable: boolean): Promise<Response> {
  const body = await request.json() as { text: string; types?: string[] };
  const fetchStart = Date.now();

  if (!body.text || body.text.length < 10) {
    return Response.json({ error: 'Text too short for extraction' }, { status: 400 });
  }

  const text = body.text.slice(0, 4000);
  const requestedTypes = body.types || ['person', 'organization', 'email', 'phone', 'url', 'date'];

  const prompt = `Extract named entities from the following text. Return JSON with these categories: ${requestedTypes.join(', ')}.
Text: ${text}

Respond ONLY with valid JSON: {"entities": [{"type": "person", "value": "..."}, ...]}`;

  try {
    const result = await env.AI.run('@cf/meta/llama-3.3-70b-instruct-fp8-fast', {
      messages: [
        { role: 'system', content: 'You are a named entity recognition assistant. Respond only with valid JSON.' },
        { role: 'user', content: prompt },
      ],
      max_tokens: 500,
    }) as { response?: string };

    let entities: Array<{ type: string; value: string }> = [];
    try {
      const parsed = JSON.parse(result.response || '{}');
      entities = parsed.entities || [];
    } catch {
      entities = [];
    }

    return Response.json({
      entities,
      count: entities.length,
      model: 'llama-3.3-70b',
      latencyMs: Date.now() - fetchStart,
    });
  } catch (err) {
    if (isAIUnavailable(err)) {
      // Local regex-based entity extraction
      const entities: Array<{ type: string; value: string }> = [];

      if (requestedTypes.includes('email')) {
        const emailRegex = /[\w.+-]+@[\w-]+\.[\w.-]+/g;
        let match;
        while ((match = emailRegex.exec(text)) !== null) {
          entities.push({ type: 'email', value: match[0] });
        }
      }

      if (requestedTypes.includes('phone')) {
        const phoneRegex = /(\+\d{1,3}[-.\s]?)?\(?\d{3}\)?[-.\s]?\d{3,4}[-.\s]?\d{4}/g;
        let match;
        while ((match = phoneRegex.exec(text)) !== null) {
          entities.push({ type: 'phone', value: match[0].trim() });
        }
      }

      if (requestedTypes.includes('url')) {
        const urlRegex = /https?:\/\/[^\s<>"']+/g;
        let match;
        while ((match = urlRegex.exec(text)) !== null) {
          entities.push({ type: 'url', value: match[0] });
        }
      }

      if (requestedTypes.includes('date')) {
        const dateRegex = /\b(\d{4}[-/]\d{1,2}[-/]\d{1,2}|\d{1,2}[-/]\d{1,2}[-/]\d{4}|\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+\d{4})\b/gi;
        let match;
        while ((match = dateRegex.exec(text)) !== null) {
          entities.push({ type: 'date', value: match[0] });
        }
      }

      if (requestedTypes.includes('person')) {
        const personRegex = /\b([A-Z][a-z]+(?:\s+[A-Z][a-z]+)+)\b/g;
        let match;
        while ((match = personRegex.exec(text)) !== null) {
          if (!['The', 'This', 'That', 'These', 'Those'].includes(match[1].split(' ')[0])) {
            entities.push({ type: 'person', value: match[1] });
          }
        }
      }

      if (requestedTypes.includes('organization')) {
        const orgRegex = /\b([A-Z][A-Za-z]+(?:\s+(?:Corp|Inc|LLC|Ltd|Company|Corporation|Group|Technologies|Systems)))/g;
        let match;
        while ((match = orgRegex.exec(text)) !== null) {
          entities.push({ type: 'organization', value: match[1] });
        }
      }

      // Deduplicate
      const seen = new Set<string>();
      const uniqueEntities = entities.filter(e => {
        const key = `${e.type}:${e.value}`;
        if (seen.has(key)) return false;
        seen.add(key);
        return true;
      });

      return Response.json({
        entities: uniqueEntities,
        count: uniqueEntities.length,
        model: 'local-regex',
        latencyMs: 0,
        warning: 'Workers AI not available in local dev mode. Using regex-based extraction.',
      });
    }
    throw err;
  }
}

// Multi-model routing - intelligently select best provider per task
async function routeInference(request: Request, env: Env, aiAvailable: boolean): Promise<Response> {
  const body = await request.json() as {
    task: 'summarize' | 'classify' | 'embed' | 'chat' | 'quality' | 'extract';
    text?: string;
    messages?: Array<{ role: string; content: string }>;
    title?: string;
    preferProvider?: 'cloudflare' | 'nvidia' | 'auto';
  };

  const fetchStart = Date.now();

  // If AI not available, try NVIDIA or return local fallback
  if (!aiAvailable) {
    // Try NVIDIA NIM for chat tasks
    if (body.task === 'chat' && nvidiaInference.isConfigured()) {
      const model = 'nvidia/llama-3.3-nemotron-super-49b-v1';
      const result = await langfuse.trace(
        'route-chat-nvidia-local',
        { messages: body.messages, model },
        async () => nvidiaInference.chat(body.messages || [], { model, maxTokens: 1024 }),
        { model, metadata: { task: 'chat', provider: 'nvidia' } },
      );
      return Response.json({
        response: result.content,
        provider: 'nvidia',
        model,
        task: body.task,
        latencyMs: Date.now() - fetchStart,
      });
    }
    // Return local fallback for other tasks
    return localFallback(body.task, body);
  }

  // Routing logic: use NVIDIA for complex reasoning, Cloudflare for speed
  const nvidiaReady = nvidiaInference.isConfigured();
  const preferNvidia = body.preferProvider === 'nvidia' ||
    (body.preferProvider !== 'cloudflare' && nvidiaReady && body.task === 'chat');

  let result: Record<string, unknown> = {};
  let provider: string = 'cloudflare';
  let model: string = '';

  try {
    switch (body.task) {
      case 'summarize': {
        model = '@cf/facebook/bart-large-cnn';
        const cfResult = await langfuse.trace(
          'route-summarize',
          { textLength: body.text?.length, model },
          async () => env.AI.run(model, {
            input_text: (body.text || '').slice(0, 8000),
            max_length: 256,
          }) as Promise<{ summary?: string }>,
          { model, metadata: { task: 'summarize', provider: 'cloudflare' } },
        );
        result = { summary: cfResult.summary };
        break;
      }
      case 'classify': {
        model = '@cf/meta/llama-3.3-70b-instruct-fp8-fast';
        const cfResult = await langfuse.trace(
          'route-classify',
          { title: body.title, model },
          async () => env.AI.run(model, {
            messages: [
              { role: 'system', content: 'Classify into: news, blog, product, documentation, forum, social, video, other. Reply with one word.' },
              { role: 'user', content: body.text?.slice(0, 500) || '' },
            ],
            max_tokens: 10,
          }) as Promise<{ response?: string }>,
          { model, metadata: { task: 'classify', provider: 'cloudflare' } },
        );
        result = { category: (cfResult.response || 'other').trim().toLowerCase() };
        break;
      }
      case 'chat': {
        if (preferNvidia && nvidiaReady) {
          provider = 'nvidia';
          model = 'nvidia/llama-3.3-nemotron-super-49b-v1';
          const nimResult = await langfuse.trace(
            'route-chat-nvidia',
            { messages: body.messages, model },
            async () => nvidiaInference.chat(body.messages || [], {
              model,
              maxTokens: 1024,
            }),
            { model, metadata: { task: 'chat', provider: 'nvidia' } },
          );
          result = { response: nimResult.content, usage: nimResult.usage };
        } else {
          model = '@cf/meta/llama-3.3-70b-instruct-fp8-fast';
          const cfResult = await langfuse.trace(
            'route-chat-cf',
            { messages: body.messages, model },
            async () => env.AI.run(model, {
              messages: body.messages,
              max_tokens: 1024,
            }) as Promise<{ response?: string }>,
            { model, metadata: { task: 'chat', provider: 'cloudflare' } },
          );
          result = { response: cfResult.response };
        }
        break;
      }
      case 'embed': {
        model = '@cf/baai/bge-base-en-v1.5';
        const cfResult = await langfuse.trace(
          'route-embed',
          { textLength: body.text?.length, model },
          async () => env.AI.run(model, {
            text: [body.text || ''],
          }) as Promise<{ data: number[][] }>,
          { model, metadata: { task: 'embed', provider: 'cloudflare' } },
        );
        result = { embeddings: cfResult.data, dimensions: cfResult.data[0]?.length || 0 };
        break;
      }
      case 'extract': {
        model = '@cf/meta/llama-3.3-70b-instruct-fp8-fast';
        const cfResult = await langfuse.trace(
          'route-extract',
          { textLength: body.text?.length, model },
          async () => env.AI.run(model, {
            messages: [
              { role: 'system', content: 'Extract named entities. Respond only with JSON: {"entities": [{"type": "...", "value": "..."}]}' },
              { role: 'user', content: body.text?.slice(0, 2000) || '' },
            ],
            max_tokens: 500,
          }) as Promise<{ response?: string }>,
          { model, metadata: { task: 'extract', provider: 'cloudflare' } },
        );
        try {
          const parsed = JSON.parse(cfResult.response || '{}');
          result = { entities: parsed.entities || [] };
        } catch {
          result = { entities: [] };
        }
        break;
      }
      case 'quality': {
        model = '@cf/meta/llama-3.3-70b-instruct-fp8-fast';
        const cfResult = await langfuse.trace(
          'route-quality',
          { title: body.title, model },
          async () => env.AI.run(model, {
            messages: [
              { role: 'system', content: 'Score content quality 0-10. Respond only with JSON: {"density": N, "readability": N, "uniqueness": N, "authority": N, "overall": N}' },
              { role: 'user', content: body.text?.slice(0, 2000) || '' },
            ],
            max_tokens: 200,
          }) as Promise<{ response?: string }>,
          { model, metadata: { task: 'quality', provider: 'cloudflare' } },
        );
        try {
          result = { scores: JSON.parse(cfResult.response || '{}') };
        } catch {
          result = { scores: { density: 5, readability: 5, uniqueness: 5, authority: 5, overall: 5 } };
        }
        break;
      }
      default:
        return Response.json({ error: `Unknown task: ${body.task}` }, { status: 400 });
    }
  } catch (err) {
    // Fallback to local mode if Workers AI is not available
    if (isAIUnavailable(err)) {
      // Try NVIDIA for chat first
      if (body.task === 'chat' && nvidiaReady) {
        const nimModel = 'nvidia/llama-3.3-nemotron-super-49b-v1';
        const nimResult = await nvidiaInference.chat(body.messages || [], { model: nimModel, maxTokens: 1024 });
        return Response.json({
          response: nimResult.content,
          provider: 'nvidia',
          model: nimModel,
          task: body.task,
          latencyMs: Date.now() - fetchStart,
        });
      }
      return localFallback(body.task, body);
    }
    throw err;
  }

  // Flush Langfuse traces
  await langfuse.flush();

  return Response.json({
    ...result,
    provider,
    model,
    task: body.task,
    latencyMs: Date.now() - fetchStart,
  });
}
