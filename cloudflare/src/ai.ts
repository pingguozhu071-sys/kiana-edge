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
 */

import type { Env } from './index';

export async function handleAI(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url);
  const path = url.pathname;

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

// Chat completion (OpenAI-compatible)
async function chat(request: Request, env: Env): Promise<Response> {
  const body = await request.json() as {
    messages: Array<{ role: string; content: string }>;
    model?: string;
    maxTokens?: number;
  };
  const fetchStart = Date.now();

  const model = body.model || '@cf/meta/llama-3.3-70b-instruct-fp8-fast';

  const result = await env.AI.run(model, {
    messages: body.messages,
    max_tokens: body.maxTokens || 1024,
  }) as { response?: string };

  return Response.json({
    response: result.response,
    model,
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
