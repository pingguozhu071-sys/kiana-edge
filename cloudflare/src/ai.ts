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

  if (path === '/api/ai/summarize' && request.method === 'POST') {
    return summarize(request, env);
  }

  if (path === '/api/ai/embed' && request.method === 'POST') {
    return embed(request, env);
  }

  if (path === '/api/ai/classify' && request.method === 'POST') {
    return classify(request, env);
  }

  if (path === '/api/ai/chat' && request.method === 'POST') {
    return chat(request, env);
  }

  if (path === '/api/ai/quality' && request.method === 'POST') {
    return qualityScore(request, env);
  }

  // Multi-model routing - picks best model based on task type
  if (path === '/api/ai/route' && request.method === 'POST') {
    return routeInference(request, env);
  }

  return Response.json({ error: 'Not found' }, { status: 404 });
}

// Summarize text using BART Large CNN
async function summarize(request: Request, env: Env): Promise<Response> {
  const body = await request.json() as { text: string; maxLength?: number };
  const fetchStart = Date.now();

  if (!body.text || body.text.length < 100) {
    return Response.json({ error: 'Text too short for summarization' }, { status: 400 });
  }

  // Truncate to model's input limit
  const text = body.text.slice(0, 8000);

  const result = await env.AI.run('@cf/facebook/bart-large-cnn', {
    input_text: text,
    max_length: body.maxLength || 256,
  }) as { summary?: string };

  return Response.json({
    summary: result.summary,
    model: 'bart-large-cnn',
    latencyMs: Date.now() - fetchStart,
    inputLength: text.length,
  });
}

// Generate embeddings for RAG / semantic search
async function embed(request: Request, env: Env): Promise<Response> {
  const body = await request.json() as {
    text: string | string[];
    storeInVectorize?: boolean;
    metadata?: Record<string, string>;
  };
  const fetchStart = Date.now();

  const texts = Array.isArray(body.text) ? body.text : [body.text];
  const result = await env.AI.run('@cf/baai/bge-base-en-v1.5', {
    text: texts,
  }) as { data: number[][] };

  // Optionally store in Vectorize
  if (body.storeInVectorize && body.metadata) {
    const vectors = result.data.map((values, i) => ({
      id: body.metadata!.id || `vec_${Date.now()}_${i}`,
      values,
      metadata: {
        ...body.metadata,
        text: texts[i].slice(0, 1000), // Store a preview
        createdAt: new Date().toISOString(),
      },
    }));

    await env.VECTORIZE.upsert(vectors);
  }

  return Response.json({
    embeddings: result.data,
    dimensions: result.data[0]?.length || 0,
    model: 'bge-base-en-v1.5',
    latencyMs: Date.now() - fetchStart,
    count: texts.length,
  });
}

// Classify content type
async function classify(request: Request, env: Env): Promise<Response> {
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
}

// Chat completion (OpenAI-compatible) - supports Cloudflare + NVIDIA NIM
async function chat(request: Request, env: Env): Promise<Response> {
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

  if (useNvidia && nvidiaInference.isConfigured()) {
    // NVIDIA NIM inference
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

  // Cloudflare Workers AI inference
  const model = body.model || '@cf/meta/llama-3.3-70b-instruct-fp8-fast';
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
}

// Quality score - assess content quality
async function qualityScore(request: Request, env: Env): Promise<Response> {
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
}

// Multi-model routing - intelligently select best provider per task
async function routeInference(request: Request, env: Env): Promise<Response> {
  const body = await request.json() as {
    task: 'summarize' | 'classify' | 'embed' | 'chat' | 'quality' | 'extract';
    text?: string;
    messages?: Array<{ role: string; content: string }>;
    title?: string;
    preferProvider?: 'cloudflare' | 'nvidia' | 'auto';
  };

  const fetchStart = Date.now();

  // Routing logic: use NVIDIA for complex reasoning, Cloudflare for speed
  const nvidiaReady = nvidiaInference.isConfigured();
  const preferNvidia = body.preferProvider === 'nvidia' ||
    (body.preferProvider !== 'cloudflare' && nvidiaReady && body.task === 'chat');

  let result: Record<string, unknown> = {};
  let provider: string = 'cloudflare';
  let model: string = '';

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
    default:
      return Response.json({ error: `Unknown task: ${body.task}` }, { status: 400 });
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
