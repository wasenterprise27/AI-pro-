import type { AppConfig } from '../config.js';
import { logger } from '../utils/logger.js';

const GEMINI_API_ORIGIN = 'https://generativelanguage.googleapis.com';
const GEMINI_API_BASE = `${GEMINI_API_ORIGIN}/v1beta`;

export interface BatchJobSubmitInput {
  taskId: string;
  userId: string;
  model: string;
  prompt: string;
  systemInstruction?: string;
  displayName?: string;
}

export interface VideoJobSubmitInput {
  taskId: string;
  userId: string;
  model: string;
  prompt: string;
  aspectRatio?: string;
  durationSeconds?: number;
}

export interface InteractionJobSubmitInput {
  taskId: string;
  userId: string;
  model: string;
  input: string;
  systemInstruction?: string;
}

export interface GeminiAsyncSubmissionResult {
  externalResourceName: string;
  status: 'PENDING' | 'IN_PROGRESS';
  webhookAttached: boolean;
  rawResponse: Record<string, unknown>;
}

export interface StaticWebhookRegistrationInput {
  uri: string;
  events: string[];
}

export class GeminiApiError extends Error {
  public readonly statusCode: number;
  public readonly details?: unknown;

  constructor(message: string, statusCode: number, details?: unknown) {
    super(message);
    this.name = 'GeminiApiError';
    this.statusCode = statusCode;
    this.details = details;
  }
}

export function assertAllowedGeminiUrl(urlString: string): URL {
  const parsed = new URL(urlString);
  if (parsed.protocol !== 'https:' || parsed.origin !== GEMINI_API_ORIGIN) {
    throw new GeminiApiError(
      'Disallowed external resource URL; only https://generativelanguage.googleapis.com is permitted.',
      400
    );
  }
  return parsed;
}

export function sanitizeModelName(model: string): string {
  const cleaned = model.trim().replace(/^models\//, '');
  if (!/^[a-zA-Z0-9._-]+$/.test(cleaned)) {
    throw new GeminiApiError('Invalid Gemini model identifier.', 400);
  }
  return cleaned;
}

export class GeminiService {
  private readonly config: AppConfig;
  private readonly fetchImpl: typeof fetch;

  constructor(config: AppConfig, fetchImpl: typeof fetch = fetch) {
    this.config = config;
    this.fetchImpl = fetchImpl;
  }

  public getWebhookEndpointUrl(): string | null {
    if (!this.config.publicBaseUrl) return null;
    try {
      const parsed = new URL(this.config.publicBaseUrl);
      if (parsed.protocol !== 'https:') {
        return null;
      }
      return `${parsed.origin}${parsed.pathname.replace(/\/+$/, '')}/api/gemini-webhook`;
    } catch {
      return null;
    }
  }

  private requireApiKey(): string {
    if (!this.config.geminiApiKey) {
      throw new GeminiApiError(
        'Server GEMINI_API_KEY is not configured in environment / Secret Manager.',
        503
      );
    }
    return this.config.geminiApiKey;
  }

  private buildWebhookConfig(taskId: string, userId: string, taskType: string) {
    const webhookUri = this.getWebhookEndpointUrl();
    if (!webhookUri) {
      return undefined;
    }
    return {
      uris: [webhookUri],
      user_metadata: {
        taskId,
        userId,
        taskType,
        app: 'ai-pro-001',
      },
    };
  }

  private async requestJson(
    url: string,
    init: { method: string; body?: unknown }
  ): Promise<Record<string, unknown>> {
    assertAllowedGeminiUrl(url);
    const apiKey = this.requireApiKey();

    const response = await this.fetchImpl(url, {
      method: init.method,
      headers: {
        'Content-Type': 'application/json',
        'x-goog-api-key': apiKey,
      },
      body: init.body !== undefined ? JSON.stringify(init.body) : undefined,
      signal: AbortSignal.timeout(30_000),
    });

    const text = await response.text();
    let parsed: Record<string, unknown> = {};
    if (text) {
      try {
        parsed = JSON.parse(text) as Record<string, unknown>;
      } catch {
        parsed = { rawText: text.slice(0, 1000) };
      }
    }

    if (!response.ok) {
      logger.warn('Gemini API returned non-OK status', {
        status: response.status,
        urlPath: new URL(url).pathname,
      });
      throw new GeminiApiError(
        `Gemini API request failed with status ${response.status}.`,
        response.status >= 500 ? 502 : response.status,
        parsed
      );
    }

    return parsed;
  }

  /**
   * Submits an asynchronous Batch API job (`batchGenerateContent`) with official `webhook_config`.
   * Emits `batch.succeeded`, `batch.failed`, or `batch.expired` webhook notifications.
   */
  public async submitBatchJob(input: BatchJobSubmitInput): Promise<GeminiAsyncSubmissionResult> {
    const model = sanitizeModelName(input.model);
    const webhookConfig = this.buildWebhookConfig(input.taskId, input.userId, 'BATCH');

    const generateContentRequest: Record<string, unknown> = {
      contents: [
        {
          role: 'user',
          parts: [{ text: input.prompt }],
        },
      ],
    };

    if (input.systemInstruction?.trim()) {
      generateContentRequest.systemInstruction = {
        parts: [{ text: input.systemInstruction.trim() }],
      };
    }

    const batchPayload: Record<string, unknown> = {
      displayName: input.displayName || `ai-pro-001-batch-${input.taskId}`,
      inputConfig: {
        requests: {
          requests: [
            {
              request: generateContentRequest,
              metadata: {
                key: input.taskId,
              },
            },
          ],
        },
      },
    };

    if (webhookConfig) {
      batchPayload.webhookConfig = webhookConfig;
    }

    const url = `${GEMINI_API_BASE}/models/${encodeURIComponent(model)}:batchGenerateContent`;
    const rawResponse = await this.requestJson(url, {
      method: 'POST',
      body: { batch: batchPayload },
    });

    const externalResourceName =
      (typeof rawResponse.name === 'string' && rawResponse.name) ||
      (typeof (rawResponse.metadata as Record<string, unknown> | undefined)?.batch === 'string'
        ? ((rawResponse.metadata as Record<string, unknown>).batch as string)
        : `batches/${input.taskId}`);

    return {
      externalResourceName,
      status: 'PENDING',
      webhookAttached: Boolean(webhookConfig),
      rawResponse,
    };
  }

  /**
   * Submits a long-running Veo video generation job (`predictLongRunning`).
   * Supports `video.generated` webhook events when webhook_config / project webhooks are active.
   */
  public async submitVideoJob(input: VideoJobSubmitInput): Promise<GeminiAsyncSubmissionResult> {
    const model = sanitizeModelName(input.model);
    const webhookConfig = this.buildWebhookConfig(input.taskId, input.userId, 'VIDEO');

    const parameters: Record<string, unknown> = {};
    if (input.aspectRatio) {
      parameters.aspectRatio = input.aspectRatio;
    }
    if (input.durationSeconds) {
      parameters.durationSeconds = input.durationSeconds;
    }

    const body: Record<string, unknown> = {
      instances: [{ prompt: input.prompt }],
      parameters,
    };

    if (webhookConfig) {
      body.webhookConfig = webhookConfig;
    }

    const url = `${GEMINI_API_BASE}/models/${encodeURIComponent(model)}:predictLongRunning`;
    const rawResponse = await this.requestJson(url, {
      method: 'POST',
      body,
    });

    const externalResourceName =
      (typeof rawResponse.name === 'string' && rawResponse.name) ||
      `operations/${input.taskId}`;

    return {
      externalResourceName,
      status: 'IN_PROGRESS',
      webhookAttached: Boolean(webhookConfig),
      rawResponse,
    };
  }

  /**
   * Submits an asynchronous Interactions API job (`v1beta/interactions`) with `webhook_config`.
   * Emits `interaction.completed`, `interaction.failed`, or `interaction.requires_action`.
   */
  public async submitInteractionJob(
    input: InteractionJobSubmitInput
  ): Promise<GeminiAsyncSubmissionResult> {
    const model = sanitizeModelName(input.model);
    const webhookConfig = this.buildWebhookConfig(input.taskId, input.userId, 'INTERACTION');

    const body: Record<string, unknown> = {
      model,
      input: input.input,
      background: true,
    };

    if (input.systemInstruction?.trim()) {
      body.system_instruction = input.systemInstruction.trim();
    }
    if (webhookConfig) {
      body.webhook_config = webhookConfig;
    }

    const url = `${GEMINI_API_BASE}/interactions`;
    const rawResponse = await this.requestJson(url, {
      method: 'POST',
      body,
    });

    const externalResourceName =
      (typeof rawResponse.name === 'string' && rawResponse.name) ||
      (typeof rawResponse.id === 'string' && `interactions/${rawResponse.id}`) ||
      `interactions/${input.taskId}`;

    return {
      externalResourceName,
      status: 'PENDING',
      webhookAttached: Boolean(webhookConfig),
      rawResponse,
    };
  }

  /**
   * Fetches an official Gemini resource (e.g., batch job or operation result) server-side.
   */
  public async fetchResource(resourceNameOrUrl: string): Promise<Record<string, unknown>> {
    const targetUrl = resourceNameOrUrl.startsWith('https://')
      ? resourceNameOrUrl
      : `${GEMINI_API_BASE}/${resourceNameOrUrl.replace(/^\/+/, '')}`;

    return this.requestJson(targetUrl, { method: 'GET' });
  }

  /**
   * Registers a project-level Static Webhook via Gemini WebhookService (`POST /v1beta/webhooks`).
   * Gemini returns the webhook resource including its `signingSecret` (`whsec_...`).
   */
  public async registerStaticWebhook(
    input: StaticWebhookRegistrationInput
  ): Promise<Record<string, unknown>> {
    const parsedUri = new URL(input.uri);
    if (parsedUri.protocol !== 'https:') {
      throw new GeminiApiError('Static webhook URI must use HTTPS.', 400);
    }

    return this.requestJson(`${GEMINI_API_BASE}/webhooks`, {
      method: 'POST',
      body: {
        uri: input.uri,
        subscribedEvents: input.events,
      },
    });
  }

  public async listStaticWebhooks(): Promise<Record<string, unknown>> {
    return this.requestJson(`${GEMINI_API_BASE}/webhooks`, { method: 'GET' });
  }

  public async deleteStaticWebhook(webhookResourceName: string): Promise<Record<string, unknown>> {
    const cleaned = webhookResourceName.replace(/^\/+/, '');
    if (!cleaned.startsWith('webhooks/')) {
      throw new GeminiApiError('Invalid webhook resource name; expected webhooks/<id>.', 400);
    }
    return this.requestJson(`${GEMINI_API_BASE}/${cleaned}`, { method: 'DELETE' });
  }

  public async generateContentPackage(params: {
    topicOrUrl: string;
    contentType: 'CAPTION' | 'PRODUCT_DESC' | 'BLOG' | 'EMAIL' | 'AD_COPY' | 'STORY';
    platform: string;
    tone: string;
    useBrandKit?: boolean;
    brandKit?: {
      brandName?: string;
      tagline?: string;
      voiceTone?: string;
      targetAudience?: string;
      ctaTemplate?: string;
      defaultHashtags?: string;
      brandKeywords?: string;
      primaryFont?: string;
    } | null;
  }): Promise<Record<string, unknown>> {
    const brandLines =
      params.useBrandKit !== false && params.brandKit
        ? [
            params.brandKit.brandName ? `- Brand Name: ${params.brandKit.brandName}` : '',
            params.brandKit.tagline ? `- Tagline: ${params.brandKit.tagline}` : '',
            params.brandKit.voiceTone ? `- Brand Voice: ${params.brandKit.voiceTone}` : '',
            params.brandKit.targetAudience ? `- Target Audience: ${params.brandKit.targetAudience}` : '',
            params.brandKit.ctaTemplate ? `- Preferred CTA: ${params.brandKit.ctaTemplate}` : '',
            params.brandKit.defaultHashtags ? `- Brand Hashtags: ${params.brandKit.defaultHashtags}` : '',
            params.brandKit.brandKeywords ? `- Brand Keywords: ${params.brandKit.brandKeywords}` : '',
          ]
            .filter(Boolean)
            .join('\n')
        : '';

    const prompt = `You are a senior viral content strategist.
Topic or Product URL: ${params.topicOrUrl}
Content Type: ${params.contentType}
Target Platform: ${params.platform}
Brand Tone: ${params.tone}
${brandLines ? `\nBRAND KIT:\n${brandLines}\n` : ''}
Return ONLY valid JSON with fields:
{
  "title": string,
  "hooks": string[],
  "benefits": string[],
  "introduction": string,
  "captionsAndBody": string,
  "conclusion": string,
  "cta": string,
  "hashtags": string[],
  "seoKeywords": string[],
  "viralScore": number
}
Tailor every field accurately for ${params.contentType} on ${params.platform}.`;

    const parsed = await this.generateJsonContent(prompt, 0.75);
    return {
      title: String(parsed.title ?? `${params.platform}: ${params.topicOrUrl}`).trim(),
      contentType: params.contentType,
      platform: params.platform,
      hooks: Array.isArray(parsed.hooks) ? parsed.hooks.map(String).filter(Boolean) : [],
      benefits: Array.isArray(parsed.benefits) ? parsed.benefits.map(String).filter(Boolean) : [],
      introduction: String(parsed.introduction ?? '').trim(),
      captionsAndBody: String(parsed.captionsAndBody ?? '').trim(),
      conclusion: String(parsed.conclusion ?? '').trim(),
      cta: String(parsed.cta ?? '').trim(),
      hashtags: Array.isArray(parsed.hashtags) ? parsed.hashtags.map(String).filter(Boolean) : [],
      seoKeywords: Array.isArray(parsed.seoKeywords) ? parsed.seoKeywords.map(String).filter(Boolean) : [],
      viralScore: typeof parsed.viralScore === 'number' ? parsed.viralScore : 89,
    };
  }

  private async generateJsonContent(
    prompt: string,
    temperature = 0.7,
    modelName = 'gemini-2.5-flash'
  ): Promise<Record<string, unknown>> {
    const model = sanitizeModelName(modelName);
    const url = `${GEMINI_API_BASE}/models/${encodeURIComponent(model)}:generateContent`;
    const rawResponse = await this.requestJson(url, {
      method: 'POST',
      body: {
        contents: [{ role: 'user', parts: [{ text: prompt }] }],
        generationConfig: {
          temperature,
          responseMimeType: 'application/json',
        },
      },
    });

    const candidates = rawResponse.candidates as
      | Array<{ content?: { parts?: Array<{ text?: string }> } }>
      | undefined;
    const rawText = candidates?.[0]?.content?.parts?.[0]?.text ?? '';
    const cleaned = rawText
      .trim()
      .replace(/^```json\s*/i, '')
      .replace(/^```\s*/i, '')
      .replace(/\s*```$/i, '')
      .trim();
    if (!cleaned) {
      throw new GeminiApiError('Gemini returned empty content.', 502);
    }
    try {
      return JSON.parse(cleaned) as Record<string, unknown>;
    } catch {
      throw new GeminiApiError('Gemini returned malformed JSON content.', 502);
    }
  }

  public async generateVideoScript(params: {
    topic: string;
    platform: string;
    tone: string;
    durationSeconds: number;
  }): Promise<Record<string, unknown>> {
    const prompt = `You are a senior short-form & YouTube video scriptwriter.
Topic: ${params.topic}
Target Platform: ${params.platform}
Tone: ${params.tone}
Target Duration: ${params.durationSeconds} seconds

Return ONLY valid JSON:
{
  "title": string,
  "hooks": string[],
  "captionsAndBody": string,
  "cta": string,
  "hashtags": string[],
  "seoKeywords": string[],
  "viralScore": number,
  "videoScenes": [
    {
      "sceneNumber": number,
      "durationSeconds": number,
      "visualCue": string,
      "voiceover": string,
      "onScreenText": string
    }
  ]
}`;
    const parsed = await this.generateJsonContent(prompt, 0.75);
    return {
      title: String(parsed.title ?? `Video Script: ${params.topic}`).trim(),
      contentType: 'VIDEO_SCRIPT',
      platform: params.platform,
      hooks: Array.isArray(parsed.hooks) ? parsed.hooks.map(String).filter(Boolean) : [],
      captionsAndBody: String(parsed.captionsAndBody ?? '').trim(),
      cta: String(parsed.cta ?? 'Follow and save for more!').trim(),
      hashtags: Array.isArray(parsed.hashtags) ? parsed.hashtags.map(String).filter(Boolean) : [],
      seoKeywords: Array.isArray(parsed.seoKeywords) ? parsed.seoKeywords.map(String).filter(Boolean) : [],
      viralScore: typeof parsed.viralScore === 'number' ? parsed.viralScore : 90,
      videoScenes: Array.isArray(parsed.videoScenes) ? parsed.videoScenes : [],
    };
  }

  public async generateVideoPromptPlan(params: {
    prompt: string;
    engine: string;
    style: string;
    durationSeconds: number;
    aspectRatio: string;
    resolution: string;
    cameraMotion: string;
    voiceoverVoice: string;
    musicTrack: string;
  }): Promise<Record<string, unknown>> {
    const prompt = `You are an AI Video Production Director creating a cohesive multi-shot scene timeline.
Prompt: ${params.prompt}
Engine: ${params.engine}
Visual Style: ${params.style}
Total Duration: ${params.durationSeconds} seconds
Aspect Ratio: ${params.aspectRatio}
Camera Motion: ${params.cameraMotion}
Music: ${params.musicTrack}
Voiceover Voice: ${params.voiceoverVoice}

Return ONLY valid JSON:
{
  "title": string,
  "viralScore": number,
  "tags": string[],
  "scenes": [
    {
      "sceneNumber": number,
      "startSec": number,
      "endSec": number,
      "visualDescription": string,
      "captionOverlay": string,
      "cameraMove": string
    }
  ]
}`;
    const parsed = await this.generateJsonContent(prompt, 0.75);
    return {
      title: String(parsed.title ?? `AI Video: ${params.prompt.slice(0, 40)}`).trim(),
      durationSeconds: params.durationSeconds,
      aspectRatio: params.aspectRatio,
      resolution: params.resolution,
      engine: params.engine,
      style: params.style,
      cameraMotion: params.cameraMotion,
      musicTrack: params.musicTrack,
      voiceoverVoice: params.voiceoverVoice,
      viralScore: typeof parsed.viralScore === 'number' ? parsed.viralScore : 91,
      tags: Array.isArray(parsed.tags) ? parsed.tags.map(String).filter(Boolean) : ['#AIVideo'],
      scenes: Array.isArray(parsed.scenes) ? parsed.scenes : [],
    };
  }

  public async generateDirectorStoryboard(params: {
    workflowType: string;
    ideaOrScript: string;
    productDetails: string;
    targetAudience: string;
    tone: string;
    sceneCount: number;
    aspectRatio: string;
  }): Promise<Record<string, unknown>> {
    const prompt = `You are an expert AI Video Director crafting a shot-by-shot commercial storyboard.
Workflow: ${params.workflowType}
Idea/Script: ${params.ideaOrScript}
Product Details: ${params.productDetails || 'N/A'}
Target Audience: ${params.targetAudience || 'Social media creators'}
Tone: ${params.tone}
Scene Count: ${params.sceneCount}
Aspect Ratio: ${params.aspectRatio}

Return ONLY valid JSON:
{
  "title": string,
  "productionNotes": string,
  "storyboardScenes": [
    {
      "sceneNumber": number,
      "durationSeconds": number,
      "cameraAngle": string,
      "lighting": string,
      "transition": string,
      "visualPrompt": string,
      "voiceover": string,
      "onScreenText": string,
      "musicCue": string
    }
  ]
}`;
    const parsed = await this.generateJsonContent(prompt, 0.7);
    return {
      title: String(parsed.title ?? `Director Storyboard: ${params.ideaOrScript.slice(0, 40)}`).trim(),
      workflowType: params.workflowType,
      aspectRatio: params.aspectRatio,
      sceneCount: params.sceneCount,
      productionNotes: String(parsed.productionNotes ?? '').trim(),
      storyboardScenes: Array.isArray(parsed.storyboardScenes) ? parsed.storyboardScenes : [],
    };
  }

  public async generateAffiliateBundle(params: {
    productUrl: string;
    productTitle?: string;
    affiliateTag?: string;
    targetAudience?: string;
  }): Promise<Record<string, unknown>> {
    const prompt = `You are an elite affiliate marketing conversion copywriter.
Product URL: ${params.productUrl}
Product Hint: ${params.productTitle || 'Analyze from URL/context'}
Affiliate Tag: ${params.affiliateTag || 'none'}
Audience: ${params.targetAudience || 'Online shoppers'}

Return ONLY valid JSON:
{
  "title": string,
  "productDescription": string,
  "salesCopy": string,
  "tiktokScript": string,
  "facebookPost": string,
  "instagramCaption": string,
  "youtubeDescription": string,
  "seoKeywords": string[]
}`;
    const parsed = await this.generateJsonContent(prompt, 0.7);
    return {
      title: String(parsed.title ?? params.productTitle ?? 'Affiliate Product Campaign').trim(),
      productDescription: String(parsed.productDescription ?? '').trim(),
      salesCopy: String(parsed.salesCopy ?? '').trim(),
      tiktokScript: String(parsed.tiktokScript ?? '').trim(),
      facebookPost: String(parsed.facebookPost ?? '').trim(),
      instagramCaption: String(parsed.instagramCaption ?? '').trim(),
      youtubeDescription: String(parsed.youtubeDescription ?? '').trim(),
      seoKeywords: Array.isArray(parsed.seoKeywords) ? parsed.seoKeywords.map(String).filter(Boolean) : [],
    };
  }

  public async chatAssistant(params: {
    prompt: string;
    systemContext?: string;
  }): Promise<string> {
    const model = sanitizeModelName('gemini-2.5-flash');
    const url = `${GEMINI_API_BASE}/models/${encodeURIComponent(model)}:generateContent`;
    const body: Record<string, unknown> = {
      contents: [{ role: 'user', parts: [{ text: params.prompt }] }],
      generationConfig: { temperature: 0.7 },
    };
    if (params.systemContext?.trim()) {
      body.systemInstruction = { parts: [{ text: params.systemContext.trim() }] };
    }
    const rawResponse = await this.requestJson(url, { method: 'POST', body });
    const candidates = rawResponse.candidates as
      | Array<{ content?: { parts?: Array<{ text?: string }> } }>
      | undefined;
    const reply = candidates?.[0]?.content?.parts?.[0]?.text?.trim() ?? '';
    if (!reply) {
      throw new GeminiApiError('Gemini assistant returned an empty reply.', 502);
    }
    return reply;
  }
}
