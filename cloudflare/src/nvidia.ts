/**
 * NVIDIA NIM (NVIDIA Inference Microservices) Integration
 *
 * Provides cloud-based LLM inference as an alternative/supplement to
 * Cloudflare Workers AI. NVIDIA NIM offers:
 * - Llama 3.3 Nemotron Super 49B (optimized for reasoning)
 * - DeepSeek-R1 (enhanced chain-of-thought)
 * - Qwen3 (multilingual support)
 * - Higher quality outputs for complex tasks
 *
 * API: OpenAI-compatible at https://integrate.api.nvidia.com/v1
 */

interface NvidiaConfig {
  apiKey: string;
  baseUrl: string;
}

interface ChatOptions {
  model?: string;
  maxTokens?: number;
  temperature?: number;
  topP?: number;
  stream?: boolean;
}

interface ChatResult {
  content: string;
  model: string;
  usage: {
    promptTokens: number;
    completionTokens: number;
    totalTokens: number;
  };
  finishReason: string;
}

// Available NVIDIA NIM models
export const NVIDIA_MODELS = {
  NEMOTRON_49B: 'nvidia/llama-3.3-nemotron-super-49b-v1',
  DEEPSEEK_R1: 'deepseek-ai/deepseek-r1',
  QWEN3_32B: 'qwen/qwen3-32b-instruct',
  LLAMA_3_1_405B: 'meta/llama-3.1-405b-instruct',
  MISTRAL_LARGE: 'mistralai/mistral-large-2-instruct',
} as const;

export class NvidiaInference {
  private config: NvidiaConfig | null = null;

  configure(apiKey: string, baseUrl: string): void {
    this.config = { apiKey, baseUrl: baseUrl.replace(/\/$/, '') };
  }

  isConfigured(): boolean {
    return this.config !== null;
  }

  /**
   * Chat completion via NVIDIA NIM (OpenAI-compatible API)
   */
  async chat(
    messages: Array<{ role: string; content: string }>,
    options: ChatOptions = {},
  ): Promise<ChatResult> {
    if (!this.config) {
      throw new Error('NVIDIA NIM not configured');
    }

    const model = options.model || NVIDIA_MODELS.NEMOTRON_49B;
    const url = `${this.config.baseUrl}/v1/chat/completions`;

    const body = {
      model,
      messages,
      max_tokens: options.maxTokens || 1024,
      temperature: options.temperature ?? 0.7,
      top_p: options.topP ?? 0.95,
      stream: false,
    };

    const response = await fetch(url, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${this.config.apiKey}`,
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(body),
    });

    if (!response.ok) {
      const errorText = await response.text();
      throw new Error(`NVIDIA NIM error ${response.status}: ${errorText}`);
    }

    const data = await response.json() as {
      choices: Array<{
        message: { content: string };
        finish_reason: string;
      }>;
      usage: {
        prompt_tokens: number;
        completion_tokens: number;
        total_tokens: number;
      };
      model: string;
    };

    return {
      content: data.choices[0]?.message?.content || '',
      model: data.model || model,
      usage: {
        promptTokens: data.usage?.prompt_tokens || 0,
        completionTokens: data.usage?.completion_tokens || 0,
        totalTokens: data.usage?.total_tokens || 0,
      },
      finishReason: data.choices[0]?.finish_reason || 'stop',
    };
  }

  /**
   * Generate embeddings via NVIDIA NIM
   */
  async embed(
    texts: string[],
    model = 'nvidia/nv-embedqa-e5-v5',
  ): Promise<number[][]> {
    if (!this.config) {
      throw new Error('NVIDIA NIM not configured');
    }

    const url = `${this.config.baseUrl}/v1/embeddings`;

    const response = await fetch(url, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${this.config.apiKey}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        model,
        input: texts,
        input_type: 'query',
        encoding_format: 'float',
      }),
    });

    if (!response.ok) {
      throw new Error(`NVIDIA embedding error: ${response.status}`);
    }

    const data = await response.json() as {
      data: Array<{ embedding: number[] }>;
    };

    return data.data.map((d) => d.embedding);
  }

  /**
   * List available models
   */
  async listModels(): Promise<string[]> {
    if (!this.config) return [];

    const url = `${this.config.baseUrl}/v1/models`;
    const response = await fetch(url, {
      headers: { Authorization: `Bearer ${this.config.apiKey}` },
    });

    if (!response.ok) return [];

    const data = await response.json() as {
      data: Array<{ id: string }>;
    };

    return data.data.map((m) => m.id);
  }
}

export const nvidiaInference = new NvidiaInference();
