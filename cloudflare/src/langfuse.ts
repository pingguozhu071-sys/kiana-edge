/**
 * Langfuse LLM Observability - Tracing for all Workers AI calls
 *
 * Provides:
 * - Trace generation for every AI inference call
 * - Span tracking with input/output/metadata
 * - Latency measurement and error capture
 * - Batch ingestion via Langfuse REST API
 * - Cost estimation per model
 *
 * Architecture:
 *   Worker AI call -> langfuse.startSpan() -> AI.run() -> langfuse.endSpan()
 *   Each span is batched and sent to Langfuse ingestion endpoint asynchronously
 */

interface LangfuseConfig {
  publicKey: string;
  secretKey: string;
  baseUrl: string;
}

interface SpanRecord {
  id: string;
  traceId: string;
  name: string;
  input: unknown;
  output?: unknown;
  metadata?: Record<string, unknown>;
  startTime: number;
  endTime?: number;
  level: 'DEBUG' | 'INFO' | 'WARNING' | 'ERROR';
  model?: string;
  usage?: {
    promptTokens?: number;
    completionTokens?: number;
    totalTokens?: number;
  };
}

// Cost per 1M tokens (USD) - updated periodically
const MODEL_COSTS: Record<string, { input: number; output: number }> = {
  '@cf/meta/llama-3.3-70b-instruct-fp8-fast': { input: 0.55, output: 0.77 },
  '@cf/facebook/bart-large-cnn': { input: 0.0, output: 0.0 },
  '@cf/baai/bge-base-en-v1.5': { input: 0.0, output: 0.0 },
  'nvidia/llama-3.3-nemotron-super-49b': { input: 0.80, output: 1.20 },
};

export class LangfuseTracer {
  private config: LangfuseConfig | null = null;
  private batch: SpanRecord[] = [];
  private flushTimer: ReturnType<typeof setTimeout> | null = null;
  private readonly BATCH_SIZE = 15;
  private readonly FLUSH_INTERVAL_MS = 5000;

  configure(publicKey: string, secretKey: string, baseUrl: string): void {
    this.config = { publicKey, secretKey, baseUrl: baseUrl.replace(/\/$/, '') };
  }

  isConfigured(): boolean {
    return this.config !== null;
  }

  /**
   * Start a new trace span for an AI operation
   * Returns a span ID that should be passed to endSpan()
   */
  startSpan(
    name: string,
    input: unknown,
    metadata?: Record<string, unknown>,
  ): string {
    const traceId = crypto.randomUUID();
    const spanId = crypto.randomUUID();

    const span: SpanRecord = {
      id: spanId,
      traceId,
      name,
      input,
      metadata: {
        ...metadata,
        source: 'kiana-edge',
        version: '0.1.0',
      },
      startTime: Date.now(),
      level: 'INFO',
    };

    // Store span in a WeakMap-like pattern using traceId
    this.pendingSpans.set(spanId, span);
    return spanId;
  }

  private pendingSpans = new Map<string, SpanRecord>();

  /**
   * End a span and record its output
   */
  endSpan(
    spanId: string,
    output: unknown,
    options?: {
      level?: 'DEBUG' | 'INFO' | 'WARNING' | 'ERROR';
      model?: string;
      usage?: SpanRecord['usage'];
    },
  ): void {
    const span = this.pendingSpans.get(spanId);
    if (!span) return;

    span.output = output;
    span.endTime = Date.now();
    if (options?.level) span.level = options.level;
    if (options?.model) span.model = options.model;
    if (options?.usage) span.usage = options.usage;

    // Calculate estimated cost
    if (span.model && span.usage) {
      const cost = MODEL_COSTS[span.model];
      if (cost && span.usage.totalTokens) {
        span.metadata = {
          ...span.metadata,
          estimatedCostUsd:
            (span.usage.promptTokens || 0) / 1_000_000 * cost.input +
            (span.usage.completionTokens || 0) / 1_000_000 * cost.output,
        };
      }
    }

    this.pendingSpans.delete(spanId);
    this.batch.push(span);

    if (this.batch.length >= this.BATCH_SIZE) {
      this.flush();
    } else if (!this.flushTimer) {
      this.flushTimer = setTimeout(() => this.flush(), this.FLUSH_INTERVAL_MS);
    }
  }

  /**
   * Flush the batch to Langfuse ingestion API
   */
  async flush(): Promise<void> {
    if (this.batch.length === 0 || !this.config) return;

    if (this.flushTimer) {
      clearTimeout(this.flushTimer);
      this.flushTimer = null;
    }

    const toSend = this.batch.splice(0);
    const auth = btoa(`${this.config.publicKey}:${this.config.secretKey}`);

    const events = toSend.map((span) => ({
      id: span.id,
      type: 'span-create',
      body: {
        id: span.id,
        traceId: span.traceId,
        name: span.name,
        startTime: new Date(span.startTime).toISOString(),
        endTime: span.endTime ? new Date(span.endTime).toISOString() : undefined,
        input: span.input,
        output: span.output,
        metadata: span.metadata,
        level: span.level,
        model: span.model,
        usage: span.usage,
      },
    }));

    try {
      const response = await fetch(
        `${this.config.baseUrl}/api/public/ingestion`,
        {
          method: 'POST',
          headers: {
            Authorization: `Basic ${auth}`,
            'Content-Type': 'application/json',
          },
          body: JSON.stringify({ batch: events }),
        },
      );

      if (!response.ok) {
        console.error(
          `Langfuse ingestion failed: ${response.status} ${response.statusText}`,
        );
        // Re-queue on failure (with limit to prevent infinite growth)
        if (this.batch.length < 100) {
          this.batch.unshift(...toSend);
        }
      }
    } catch (err) {
      console.error('Langfuse flush error:', err);
      if (this.batch.length < 100) {
        this.batch.unshift(...toSend);
      }
    }
  }

  /**
   * Wrap an async AI call with automatic tracing
   */
  async trace<T>(
    name: string,
    input: unknown,
    fn: () => Promise<T>,
    options?: {
      model?: string;
      metadata?: Record<string, unknown>;
    },
  ): Promise<T> {
    const spanId = this.startSpan(name, input, options?.metadata);

    try {
      const output = await fn();
      this.endSpan(spanId, output, {
        level: 'INFO',
        model: options?.model,
      });
      return output;
    } catch (err) {
      this.endSpan(spanId, { error: String(err) }, {
        level: 'ERROR',
        model: options?.model,
      });
      throw err;
    }
  }
}

export const langfuse = new LangfuseTracer();
