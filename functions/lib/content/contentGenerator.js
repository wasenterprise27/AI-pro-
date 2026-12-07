"use strict";
var __createBinding = (this && this.__createBinding) || (Object.create ? (function(o, m, k, k2) {
    if (k2 === undefined) k2 = k;
    var desc = Object.getOwnPropertyDescriptor(m, k);
    if (!desc || ("get" in desc ? !m.__esModule : desc.writable || desc.configurable)) {
      desc = { enumerable: true, get: function() { return m[k]; } };
    }
    Object.defineProperty(o, k2, desc);
}) : (function(o, m, k, k2) {
    if (k2 === undefined) k2 = k;
    o[k2] = m[k];
}));
var __setModuleDefault = (this && this.__setModuleDefault) || (Object.create ? (function(o, v) {
    Object.defineProperty(o, "default", { enumerable: true, value: v });
}) : function(o, v) {
    o["default"] = v;
});
var __importStar = (this && this.__importStar) || (function () {
    var ownKeys = function(o) {
        ownKeys = Object.getOwnPropertyNames || function (o) {
            var ar = [];
            for (var k in o) if (Object.prototype.hasOwnProperty.call(o, k)) ar[ar.length] = k;
            return ar;
        };
        return ownKeys(o);
    };
    return function (mod) {
        if (mod && mod.__esModule) return mod;
        var result = {};
        if (mod != null) for (var k = ownKeys(mod), i = 0; i < k.length; i++) if (k[i] !== "default") __createBinding(result, mod, k[i]);
        __setModuleDefault(result, mod);
        return result;
    };
})();
Object.defineProperty(exports, "__esModule", { value: true });
exports.cgAiAssistantChat = exports.cgGenerateVideoPromptPlan = exports.cgGenerateVideoScript = exports.cgGenerateContentPackage = exports.SocialContentGeneratorService = exports.AiAssistantChatSchema = exports.GenerateVideoPromptPlanSchema = exports.GenerateVideoScriptSchema = exports.GenerateContentPackageSchema = exports.BrandKitInputSchema = void 0;
exports.resolveServerGeminiApiKey = resolveServerGeminiApiKey;
exports.buildContentGenerationPrompt = buildContentGenerationPrompt;
exports.parseGeminiContentJson = parseGeminiContentJson;
exports.processContentEndpoint = processContentEndpoint;
exports.processContentPackagePost = processContentPackagePost;
const admin = __importStar(require("firebase-admin"));
const crypto = __importStar(require("crypto"));
const https_1 = require("firebase-functions/v2/https");
const zod_1 = require("zod");
const endpoints_1 = require("../monetization/endpoints");
const handlers_1 = require("../monetization/handlers");
const store_1 = require("../monetization/store");
const types_1 = require("../monetization/types");
const store_2 = require("../videoStudio/store");
const guard_1 = require("../security/guard");
const FUNCTION_OPTIONS = {
    region: 'us-central1',
    cors: false,
    invoker: 'public',
    secrets: [guard_1.geminiApiKeySecret],
};
exports.BrandKitInputSchema = zod_1.z
    .object({
    brandName: zod_1.z.string().max(120).optional().default(''),
    tagline: zod_1.z.string().max(240).optional().default(''),
    voiceTone: zod_1.z.string().max(120).optional().default(''),
    targetAudience: zod_1.z.string().max(240).optional().default(''),
    ctaTemplate: zod_1.z.string().max(400).optional().default(''),
    defaultHashtags: zod_1.z.string().max(400).optional().default(''),
    brandKeywords: zod_1.z.string().max(400).optional().default(''),
    primaryFont: zod_1.z.string().max(120).optional().default(''),
})
    .optional()
    .nullable();
exports.GenerateContentPackageSchema = zod_1.z.object({
    topicOrUrl: zod_1.z
        .string()
        .trim()
        .min(2, 'Please enter a topic or product URL (at least 2 characters).')
        .max(2000, 'Topic or URL is too long (max 2000 characters).'),
    contentType: zod_1.z.enum(['CAPTION', 'PRODUCT_DESC', 'BLOG', 'EMAIL', 'AD_COPY', 'STORY'], {
        errorMap: () => ({ message: 'Please select a valid content type.' }),
    }),
    platform: zod_1.z.string().trim().min(1, 'Please select a target platform.').max(60),
    tone: zod_1.z.string().trim().min(1, 'Please select a brand tone.').max(60),
    useBrandKit: zod_1.z.boolean().optional().default(true),
    brandKit: exports.BrandKitInputSchema,
});
exports.GenerateVideoScriptSchema = zod_1.z.object({
    topic: zod_1.z
        .string()
        .trim()
        .min(2, 'Please enter a video topic (at least 2 characters).')
        .max(2000, 'Topic is too long (max 2000 characters).'),
    platform: zod_1.z.string().trim().min(1).max(60).optional().default('TikTok'),
    tone: zod_1.z.string().trim().min(1).max(60).optional().default('Viral'),
    durationSeconds: zod_1.z.number().int().min(5).max(1800).optional().default(30),
});
exports.GenerateVideoPromptPlanSchema = zod_1.z.object({
    prompt: zod_1.z
        .string()
        .trim()
        .min(2, 'Please enter a video concept or prompt (at least 2 characters).')
        .max(2000, 'Prompt is too long (max 2000 characters).'),
    engine: zod_1.z.string().trim().min(1).max(80).optional().default('Veo 3.1'),
    style: zod_1.z.string().trim().min(1).max(80).optional().default('Cinematic 4K'),
    durationSeconds: zod_1.z.number().int().min(3).max(120).optional().default(15),
    aspectRatio: zod_1.z.string().trim().min(1).max(20).optional().default('9:16'),
    resolution: zod_1.z.string().trim().min(1).max(20).optional().default('1080p'),
    cameraMotion: zod_1.z.string().trim().min(1).max(120).optional().default('Smooth push-in'),
    voiceoverVoice: zod_1.z.string().trim().max(120).optional().default('Natural Studio Voice'),
    musicTrack: zod_1.z.string().trim().max(120).optional().default('Upbeat Electronic Pulse'),
});
exports.AiAssistantChatSchema = zod_1.z.object({
    prompt: zod_1.z
        .string()
        .trim()
        .min(1, 'Please enter a message for the AI Assistant.')
        .max(4000, 'Message is too long (max 4000 characters).'),
    systemContext: zod_1.z.string().trim().max(2000).optional().default(''),
});
const defaultFetchFn = async (url, init) => {
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 40_000);
    try {
        const resp = await fetch(url, {
            method: init?.method,
            headers: init?.headers,
            body: init?.body,
            signal: controller.signal,
        });
        return resp;
    }
    finally {
        clearTimeout(timeout);
    }
};
// Effective tier expiry & daily limit logic is shared from ../monetization/handlers
async function resolveServerGeminiApiKey(vsStore) {
    const fromEnv = process.env.GEMINI_API_KEY?.trim() ||
        process.env.GOOGLE_GENAI_API_KEY?.trim() ||
        process.env.VEO_API_KEY?.trim() ||
        '';
    if (fromEnv)
        return fromEnv;
    if (vsStore) {
        const [directorSecret, veoSecret] = await Promise.all([
            vsStore.getProviderSecret('gemini_director').catch(() => null),
            vsStore.getProviderSecret('google_veo_gemini').catch(() => null),
        ]);
        const fromStore = directorSecret?.apiKey?.trim() || veoSecret?.apiKey?.trim() || '';
        if (fromStore)
            return fromStore;
    }
    return '';
}
function buildContentTypeInstructions(contentType) {
    switch (contentType) {
        case 'CAPTION':
            return `Generate a Social Caption package matching this exact JSON schema:
{
  "title": "Attention-grabbing headline for the post",
  "hooks": ["Viral scroll-stopping hook 1", "Viral hook 2", "Viral hook 3"],
  "captionsAndBody": "Engaging social media caption formatted cleanly for readability and retention",
  "cta": "Strong call to action encouraging comments, saves, clicks, or shares",
  "hashtags": ["#tag1", "#tag2", "#tag3", "#tag4", "#tag5"],
  "seoKeywords": ["keyword1", "keyword2", "keyword3"],
  "benefits": [],
  "introduction": "",
  "conclusion": "",
  "viralScore": 90
}`;
        case 'PRODUCT_DESC':
            return `Generate a high-converting Product Description package matching this exact JSON schema:
{
  "title": "Compelling product headline",
  "benefits": ["Benefit 1", "Benefit 2", "Benefit 3", "Benefit 4"],
  "hooks": ["Value proposition hook 1", "Value proposition hook 2"],
  "captionsAndBody": "Persuasive product description highlighting transformation, features, and buyer trust",
  "cta": "Strong sales call to action",
  "hashtags": ["#tag1", "#tag2", "#tag3"],
  "seoKeywords": ["product keyword 1", "product keyword 2", "product keyword 3"],
  "introduction": "",
  "conclusion": "",
  "viralScore": 89
}`;
        case 'BLOG':
            return `Generate an SEO-optimized Blog Content package matching this exact JSON schema:
{
  "title": "SEO-friendly blog title",
  "introduction": "Compelling introduction paragraph hooking the reader and stating value",
  "captionsAndBody": "Detailed main article body with clear subheadings and practical sections",
  "conclusion": "Concise conclusion summarizing key takeaways and next steps",
  "seoKeywords": ["seo keyword 1", "seo keyword 2", "seo keyword 3", "seo keyword 4", "seo keyword 5"],
  "hooks": ["Article takeaway hook 1", "Article takeaway hook 2"],
  "cta": "Reader engagement or conversion call to action",
  "hashtags": ["#blog", "#seo", "#content"],
  "benefits": [],
  "viralScore": 87
}`;
        default:
            return `Generate a ${contentType} marketing package matching this exact JSON schema:
{
  "title": "Compelling headline",
  "hooks": ["Hook 1", "Hook 2", "Hook 3"],
  "captionsAndBody": "Full persuasive body copy optimized for the target platform and tone",
  "cta": "Strong call to action",
  "hashtags": ["#tag1", "#tag2", "#tag3", "#tag4"],
  "seoKeywords": ["keyword1", "keyword2", "keyword3"],
  "benefits": [],
  "introduction": "",
  "conclusion": "",
  "viralScore": 88
}`;
    }
}
function buildContentGenerationPrompt(input) {
    const brandLines = input.useBrandKit && input.brandKit
        ? [
            input.brandKit.brandName ? `- Brand Name: ${input.brandKit.brandName}` : '',
            input.brandKit.tagline ? `- Tagline: ${input.brandKit.tagline}` : '',
            input.brandKit.voiceTone ? `- Brand Voice: ${input.brandKit.voiceTone}` : '',
            input.brandKit.targetAudience ? `- Target Audience: ${input.brandKit.targetAudience}` : '',
            input.brandKit.ctaTemplate ? `- Preferred Brand CTA: ${input.brandKit.ctaTemplate}` : '',
            input.brandKit.defaultHashtags ? `- Brand Hashtags to include: ${input.brandKit.defaultHashtags}` : '',
            input.brandKit.brandKeywords ? `- Brand Keywords: ${input.brandKit.brandKeywords}` : '',
            input.brandKit.primaryFont ? `- Visual Font Style Reference: ${input.brandKit.primaryFont}` : '',
        ]
            .filter(Boolean)
            .join('\n')
        : '';
    const brandBlock = brandLines ? `\nBRAND KIT SETTINGS:\n${brandLines}\n` : '';
    return `You are a senior viral content strategist and direct-response copywriter.
Topic or Product URL: ${input.topicOrUrl}
Content Type: ${input.contentType}
Target Platform: ${input.platform}
Brand Tone: ${input.tone}
${brandBlock}
Instructions:
- Write authentic, platform-native, non-generic copy tailored specifically to "${input.topicOrUrl}" on ${input.platform} in a ${input.tone} tone.
- Ensure every requested field for ${input.contentType} is thoughtfully populated.
- Return STRICT valid JSON only (no markdown fences, no commentary).

${buildContentTypeInstructions(input.contentType)}`;
}
function normalizeStringArray(value, prefixHash = false) {
    if (!Array.isArray(value))
        return [];
    return value
        .map((item) => String(item ?? '').trim())
        .filter(Boolean)
        .map((item) => (prefixHash && !item.startsWith('#') ? `#${item.replace(/\s+/g, '')}` : item));
}
function parseGeminiContentJson(rawModelText, input) {
    const cleaned = rawModelText
        .trim()
        .replace(/^```json\s*/i, '')
        .replace(/^```\s*/i, '')
        .replace(/\s*```$/i, '')
        .trim();
    if (!cleaned) {
        throw new types_1.UmeServiceError(502, 'GEMINI_EMPTY_RESPONSE', 'Gemini returned an empty response.');
    }
    let obj;
    try {
        obj = JSON.parse(cleaned);
    }
    catch {
        throw new types_1.UmeServiceError(502, 'GEMINI_INVALID_JSON', 'Gemini returned content in an unexpected format. Please retry.');
    }
    const title = String(obj.title ?? '').trim() || `${input.platform}: ${input.topicOrUrl.slice(0, 60)}`;
    const captionsAndBody = String(obj.captionsAndBody ?? '').trim();
    const introduction = String(obj.introduction ?? '').trim();
    const conclusion = String(obj.conclusion ?? '').trim();
    const cta = String(obj.cta ?? '').trim();
    const hooks = normalizeStringArray(obj.hooks);
    const benefits = normalizeStringArray(obj.benefits);
    const hashtags = normalizeStringArray(obj.hashtags, true);
    const seoKeywords = normalizeStringArray(obj.seoKeywords);
    const rawScore = Number(obj.viralScore);
    const viralScore = Number.isFinite(rawScore) ? Math.max(1, Math.min(100, Math.round(rawScore))) : 88;
    const hasSubstantiveBody = Boolean(captionsAndBody) || Boolean(introduction) || benefits.length > 0 || hooks.length > 0;
    if (!hasSubstantiveBody) {
        throw new types_1.UmeServiceError(502, 'GEMINI_EMPTY_CONTENT', 'Gemini did not generate copy fields. Please retry.');
    }
    return {
        title,
        contentType: input.contentType,
        platform: input.platform,
        hooks,
        captionsAndBody: captionsAndBody ||
            [introduction, benefits.join('\n• '), conclusion].filter(Boolean).join('\n\n'),
        cta: cta || 'Share your thoughts below and save this post for later.',
        hashtags,
        seoKeywords,
        benefits,
        introduction,
        conclusion,
        viralScore,
    };
}
class SocialContentGeneratorService {
    constructor(store, vsStore, fetchFn = defaultFetchFn, apiKeyOverride) {
        this.store = store;
        this.vsStore = vsStore;
        this.fetchFn = fetchFn;
        this.apiKeyOverride = apiKeyOverride;
    }
    async generateContentPackage(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const parsed = exports.GenerateContentPackageSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid content generation parameters.');
        }
        const input = parsed.data;
        const nowMs = Date.now();
        const [config, rawSub, wallet] = await Promise.all([
            this.store.getConfig(),
            this.store.getOrCreateSubscription(auth.uid),
            this.store.getOrCreateWallet(auth.uid),
        ]);
        const effectiveSub = (0, handlers_1.getEffectiveTierAndExpiry)(rawSub, nowMs);
        if (effectiveSub.status !== rawSub.status ||
            effectiveSub.planTier !== rawSub.planTier ||
            effectiveSub.priorityProcessing !== rawSub.priorityProcessing) {
            await this.store.saveSubscription(effectiveSub);
        }
        const advancedContentTypes = new Set(['BLOG', 'EMAIL', 'AD_COPY']);
        if (advancedContentTypes.has(input.contentType) &&
            (0, types_1.normalizePlanTierRank)(effectiveSub.planTier) < 2) {
            throw new types_1.UmeServiceError(403, 'SUBSCRIPTION_UPGRADE_REQUIRED', 'Standard ($5/month) or Premium ($10/month) subscription is required for Blog, Email, and Ad Copy tools.');
        }
        const keys = (0, handlers_1.getPeriodKeys)(nowMs);
        const dailyLimit = (0, handlers_1.getDailyLimitForTier)(config, effectiveSub.planTier);
        const usage = await this.store.getDailyUsage(auth.uid, keys.dateKey);
        const usedToday = usage?.generationsUsed ?? 0;
        // Pre-check quota and credits BEFORE calling Gemini (zero credit deduction on failure)
        if (usedToday >= dailyLimit) {
            throw new types_1.UmeServiceError(429, 'DAILY_LIMIT_REACHED', `Daily ${effectiveSub.planTier} generation limit (${dailyLimit}) reached. Upgrade your plan or retry tomorrow.`);
        }
        if (wallet.availableCredits < 1) {
            throw new types_1.UmeServiceError(402, 'INSUFFICIENT_CREDITS', `Insufficient AI credits (${wallet.availableCredits} available, 1 needed). Watch a rewarded ad or purchase credits to continue.`);
        }
        const apiKey = this.apiKeyOverride?.trim() || (await resolveServerGeminiApiKey(this.vsStore));
        if (!apiKey) {
            throw new types_1.UmeServiceError(503, 'GEMINI_UNCONFIGURED', 'Gemini AI backend key (GEMINI_API_KEY) is not configured on the server.');
        }
        const modelId = process.env.GEMINI_CONTENT_MODEL?.trim() || 'gemini-2.5-flash';
        const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(modelId)}:generateContent`;
        const prompt = buildContentGenerationPrompt(input);
        let resp;
        try {
            resp = await this.fetchFn(endpoint, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'x-goog-api-key': apiKey,
                },
                body: JSON.stringify({
                    contents: [
                        {
                            role: 'user',
                            parts: [{ text: prompt }],
                        },
                    ],
                    generationConfig: {
                        temperature: 0.75,
                        responseMimeType: 'application/json',
                    },
                }),
            });
        }
        catch (err) {
            const msg = err instanceof Error ? err.message : 'Network error';
            const isTimeout = (err instanceof Error && err.name === 'AbortError') ||
                msg.toLowerCase().includes('timeout') ||
                msg.toLowerCase().includes('aborted');
            throw new types_1.UmeServiceError(isTimeout ? 504 : 502, isTimeout ? 'GEMINI_TIMEOUT' : 'GEMINI_NETWORK_ERROR', isTimeout
                ? 'Gemini AI request timed out. No credits were deducted. Please retry.'
                : `Unable to reach Gemini AI service (${msg}). No credits were deducted.`);
        }
        const rawText = await resp.text();
        let envelope = {};
        try {
            envelope = rawText ? JSON.parse(rawText) : {};
        }
        catch {
            throw new types_1.UmeServiceError(502, 'GEMINI_PARSE_ERROR', 'Gemini returned an unreadable response. No credits were deducted.');
        }
        if (!resp.ok) {
            const apiErr = envelope.error;
            const errMsg = apiErr?.message || `Gemini API failed with HTTP ${resp.status}.`;
            const mappedStatus = resp.status === 429 ? 429 : resp.status >= 500 ? 502 : 502;
            throw new types_1.UmeServiceError(mappedStatus, resp.status === 429 ? 'GEMINI_RATE_LIMITED' : 'GEMINI_API_ERROR', `${errMsg} No credits were deducted.`);
        }
        const candidates = envelope.candidates;
        const candidateText = candidates?.[0]?.content?.parts?.[0]?.text ?? '';
        const pkg = parseGeminiContentJson(candidateText, input);
        // Deduct 1 credit ONLY after Gemini returns valid parsed content
        const usageResult = await this.store.consumeAiUsageTransaction({
            userId: auth.uid,
            featureType: `social_copy_${input.contentType.toLowerCase()}`,
            creditCost: 1,
            dateKey: keys.dateKey,
            dailyLimit,
            planTier: effectiveSub.planTier,
            txId: `wtx_${crypto.randomUUID()}`,
            nowMs: Date.now(),
        });
        if (!usageResult.allowed) {
            throw new types_1.UmeServiceError(402, 'INSUFFICIENT_CREDITS', usageResult.reason);
        }
        await Promise.all([
            this.store.incrementRevenueReport('DAILY', keys.dateKey, { aiCreditsConsumed: 1 }),
            this.store.incrementRevenueReport('WEEKLY', keys.weekKey, { aiCreditsConsumed: 1 }),
            this.store.incrementRevenueReport('MONTHLY', keys.monthKey, { aiCreditsConsumed: 1 }),
        ]);
        return {
            package: pkg,
            wallet: usageResult.wallet,
            dailyUsage: {
                dateKey: keys.dateKey,
                used: Math.max(0, dailyLimit - usageResult.remainingToday),
                limit: dailyLimit,
            },
        };
    }
    async callGeminiRaw(prompt, opts = {}) {
        const apiKey = this.apiKeyOverride?.trim() || (await resolveServerGeminiApiKey(this.vsStore));
        if (!apiKey) {
            throw new types_1.UmeServiceError(503, 'GEMINI_UNCONFIGURED', 'Gemini AI backend key (GEMINI_API_KEY) is not configured on the server.');
        }
        const modelId = process.env.GEMINI_CONTENT_MODEL?.trim() || 'gemini-2.5-flash';
        const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(modelId)}:generateContent`;
        let resp;
        try {
            resp = await this.fetchFn(endpoint, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'x-goog-api-key': apiKey,
                },
                body: JSON.stringify({
                    contents: [{ role: 'user', parts: [{ text: prompt }] }],
                    generationConfig: {
                        temperature: opts.temperature ?? 0.75,
                        ...(opts.responseMimeType ? { responseMimeType: opts.responseMimeType } : {}),
                    },
                }),
            });
        }
        catch (err) {
            const msg = err instanceof Error ? err.message : 'Network error';
            const isTimeout = (err instanceof Error && err.name === 'AbortError') ||
                msg.toLowerCase().includes('timeout') ||
                msg.toLowerCase().includes('aborted');
            throw new types_1.UmeServiceError(isTimeout ? 504 : 502, isTimeout ? 'GEMINI_TIMEOUT' : 'GEMINI_NETWORK_ERROR', isTimeout
                ? 'Gemini AI request timed out. No credits were deducted. Please retry.'
                : `Unable to reach Gemini AI service (${msg}). No credits were deducted.`);
        }
        const rawText = await resp.text();
        let envelope = {};
        try {
            envelope = rawText ? JSON.parse(rawText) : {};
        }
        catch {
            throw new types_1.UmeServiceError(502, 'GEMINI_PARSE_ERROR', 'Gemini returned an unreadable response. No credits were deducted.');
        }
        if (!resp.ok) {
            const apiErr = envelope.error;
            const errMsg = apiErr?.message || `Gemini API failed with HTTP ${resp.status}.`;
            const mappedStatus = resp.status === 429 ? 429 : 502;
            throw new types_1.UmeServiceError(mappedStatus, resp.status === 429 ? 'GEMINI_RATE_LIMITED' : 'GEMINI_API_ERROR', `${errMsg} No credits were deducted.`);
        }
        const candidates = envelope.candidates;
        const text = candidates?.[0]?.content?.parts?.[0]?.text ?? '';
        if (!text.trim()) {
            throw new types_1.UmeServiceError(502, 'GEMINI_EMPTY_RESPONSE', 'Gemini returned an empty response.');
        }
        return text;
    }
    async generateVideoScriptPackage(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const parsed = exports.GenerateVideoScriptSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid video script parameters.');
        }
        const input = parsed.data;
        const nowMs = Date.now();
        const [config, rawSub, wallet] = await Promise.all([
            this.store.getConfig(),
            this.store.getOrCreateSubscription(auth.uid),
            this.store.getOrCreateWallet(auth.uid),
        ]);
        const effectiveSub = (0, handlers_1.getEffectiveTierAndExpiry)(rawSub, nowMs);
        if (effectiveSub.status !== rawSub.status ||
            effectiveSub.planTier !== rawSub.planTier ||
            effectiveSub.priorityProcessing !== rawSub.priorityProcessing) {
            await this.store.saveSubscription(effectiveSub);
        }
        if ((0, types_1.normalizePlanTierRank)(effectiveSub.planTier) < 2) {
            throw new types_1.UmeServiceError(403, 'SUBSCRIPTION_UPGRADE_REQUIRED', 'Standard ($5/month) or Premium ($10/month) subscription is required for AI Video Script generation.');
        }
        const keys = (0, handlers_1.getPeriodKeys)(nowMs);
        const dailyLimit = (0, handlers_1.getDailyLimitForTier)(config, effectiveSub.planTier);
        const usage = await this.store.getDailyUsage(auth.uid, keys.dateKey);
        const usedToday = usage?.generationsUsed ?? 0;
        if (usedToday >= dailyLimit) {
            throw new types_1.UmeServiceError(429, 'DAILY_LIMIT_REACHED', `Daily ${effectiveSub.planTier} generation limit (${dailyLimit}) reached. Upgrade your plan or retry tomorrow.`);
        }
        if (wallet.availableCredits < 1) {
            throw new types_1.UmeServiceError(402, 'INSUFFICIENT_CREDITS', `Insufficient AI credits (${wallet.availableCredits} available, 1 needed). Watch a rewarded ad or purchase credits to continue.`);
        }
        const prompt = `You are a viral short-form video director and scriptwriter.
Create a ${input.durationSeconds}-second video script for ${input.platform} about: "${input.topic}" with a ${input.tone} tone.
Return STRICT valid JSON only (no markdown fences) matching this exact schema:
{
  "title": "Engaging video title",
  "hooks": ["Scroll-stopping opening hook 1", "Opening hook 2", "Opening hook 3"],
  "captionsAndBody": "Summary caption for the post description",
  "cta": "High-converting call to action",
  "hashtags": ["#hashtag1", "#hashtag2", "#hashtag3", "#hashtag4"],
  "seoKeywords": ["keyword1", "keyword2", "keyword3"],
  "viralScore": 92,
  "videoScenes": [
    {
      "sceneNumber": 1,
      "timeRange": "0:00-0:04",
      "visualCue": "Exact camera framing, movement, lighting, and action description",
      "voiceover": "Spoken script lines",
      "onScreenText": "Bold overlay caption"
    }
  ]
}
Include at least 3 well-paced scenes summing up to roughly ${input.durationSeconds} seconds.`;
        const rawOutput = await this.callGeminiRaw(prompt, {
            temperature: 0.75,
            responseMimeType: 'application/json',
        });
        const cleaned = rawOutput
            .trim()
            .replace(/^```json\s*/i, '')
            .replace(/^```\s*/i, '')
            .replace(/\s*```$/i, '')
            .trim();
        let obj;
        try {
            obj = JSON.parse(cleaned);
        }
        catch {
            throw new types_1.UmeServiceError(502, 'GEMINI_INVALID_JSON', 'Gemini returned video script in an unexpected format. No credits were deducted.');
        }
        const rawScenes = Array.isArray(obj.videoScenes) ? obj.videoScenes : [];
        const videoScenes = rawScenes
            .map((s, idx) => {
            const rec = (s ?? {});
            return {
                sceneNumber: Number(rec.sceneNumber) || idx + 1,
                timeRange: String(rec.timeRange ?? '').trim() || `0:0${idx * 5}-0:0${(idx + 1) * 5}`,
                visualCue: String(rec.visualCue ?? '').trim(),
                voiceover: String(rec.voiceover ?? '').trim(),
                onScreenText: String(rec.onScreenText ?? '').trim(),
            };
        })
            .filter((s) => Boolean(s.visualCue) || Boolean(s.voiceover));
        if (videoScenes.length === 0) {
            throw new types_1.UmeServiceError(502, 'GEMINI_EMPTY_CONTENT', 'Gemini did not generate any video script scenes. No credits were deducted.');
        }
        const rawScore = Number(obj.viralScore);
        const scriptPayload = {
            title: String(obj.title ?? '').trim() || `${input.durationSeconds}s ${input.platform} Script`,
            contentType: 'VIDEO_SCRIPT',
            platform: input.platform,
            hooks: normalizeStringArray(obj.hooks),
            captionsAndBody: String(obj.captionsAndBody ?? '').trim(),
            cta: String(obj.cta ?? '').trim() || 'Follow and save for more!',
            hashtags: normalizeStringArray(obj.hashtags, true),
            seoKeywords: normalizeStringArray(obj.seoKeywords),
            viralScore: Number.isFinite(rawScore) ? Math.max(1, Math.min(100, Math.round(rawScore))) : 90,
            videoScenes,
        };
        const usageResult = await this.store.consumeAiUsageTransaction({
            userId: auth.uid,
            featureType: 'video_script_generation',
            creditCost: 1,
            dateKey: keys.dateKey,
            dailyLimit,
            planTier: effectiveSub.planTier,
            txId: `wtx_${crypto.randomUUID()}`,
            nowMs: Date.now(),
        });
        if (!usageResult.allowed) {
            throw new types_1.UmeServiceError(402, 'INSUFFICIENT_CREDITS', usageResult.reason);
        }
        await Promise.all([
            this.store.incrementRevenueReport('DAILY', keys.dateKey, { aiCreditsConsumed: 1 }),
            this.store.incrementRevenueReport('WEEKLY', keys.weekKey, { aiCreditsConsumed: 1 }),
            this.store.incrementRevenueReport('MONTHLY', keys.monthKey, { aiCreditsConsumed: 1 }),
        ]);
        return {
            package: scriptPayload,
            wallet: usageResult.wallet,
            dailyUsage: {
                dateKey: keys.dateKey,
                used: Math.max(0, dailyLimit - usageResult.remainingToday),
                limit: dailyLimit,
            },
        };
    }
    async generateVideoPromptPlan(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const parsed = exports.GenerateVideoPromptPlanSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid video prompt parameters.');
        }
        const input = parsed.data;
        const nowMs = Date.now();
        const [config, rawSub, wallet] = await Promise.all([
            this.store.getConfig(),
            this.store.getOrCreateSubscription(auth.uid),
            this.store.getOrCreateWallet(auth.uid),
        ]);
        const effectiveSub = (0, handlers_1.getEffectiveTierAndExpiry)(rawSub, nowMs);
        if (effectiveSub.status !== rawSub.status ||
            effectiveSub.planTier !== rawSub.planTier ||
            effectiveSub.priorityProcessing !== rawSub.priorityProcessing) {
            await this.store.saveSubscription(effectiveSub);
        }
        if ((0, types_1.normalizePlanTierRank)(effectiveSub.planTier) < 2) {
            throw new types_1.UmeServiceError(403, 'SUBSCRIPTION_UPGRADE_REQUIRED', 'Standard ($5/month) or Premium ($10/month) subscription is required for AI Video Prompt Plans.');
        }
        const keys = (0, handlers_1.getPeriodKeys)(nowMs);
        const dailyLimit = (0, handlers_1.getDailyLimitForTier)(config, effectiveSub.planTier);
        const usage = await this.store.getDailyUsage(auth.uid, keys.dateKey);
        const usedToday = usage?.generationsUsed ?? 0;
        if (usedToday >= dailyLimit) {
            throw new types_1.UmeServiceError(429, 'DAILY_LIMIT_REACHED', `Daily ${effectiveSub.planTier} generation limit (${dailyLimit}) reached.`);
        }
        if (wallet.availableCredits < 1) {
            throw new types_1.UmeServiceError(402, 'INSUFFICIENT_CREDITS', `Insufficient AI credits (${wallet.availableCredits} available, 1 needed).`);
        }
        const prompt = `You are a cinematographer & AI Video Prompt Engineer (${input.engine}).
Generate a ${input.durationSeconds}s multi-scene video production plan for:
Concept: "${input.prompt}"
Style: ${input.style}
Aspect Ratio: ${input.aspectRatio} | Resolution: ${input.resolution} | Camera Motion: ${input.cameraMotion}

Return STRICT valid JSON only matching this schema:
{
  "title": "Concise 3-6 word production title",
  "viralScore": 91,
  "tags": ["tag1", "tag2", "tag3"],
  "scenes": [
    {
      "sceneNumber": 1,
      "startSec": 0,
      "endSec": 5,
      "visualDescription": "Detailed AI video generator prompt with lighting, composition, texture, and subject action",
      "captionOverlay": "Short impactful overlay caption (max 6 words)",
      "cameraMove": "Specific camera movement cue"
    }
  ]
}
Include 3 to 5 sequential scenes covering 0 to ${input.durationSeconds} seconds.`;
        const rawOutput = await this.callGeminiRaw(prompt, {
            temperature: 0.75,
            responseMimeType: 'application/json',
        });
        const cleaned = rawOutput
            .trim()
            .replace(/^```json\s*/i, '')
            .replace(/^```\s*/i, '')
            .replace(/\s*```$/i, '')
            .trim();
        let obj;
        try {
            obj = JSON.parse(cleaned);
        }
        catch {
            throw new types_1.UmeServiceError(502, 'GEMINI_INVALID_JSON', 'Gemini returned video prompt plan in an unexpected format. No credits were deducted.');
        }
        const rawScenes = Array.isArray(obj.scenes) ? obj.scenes : [];
        const scenes = rawScenes
            .map((s, idx) => {
            const rec = (s ?? {});
            return {
                sceneNumber: Number(rec.sceneNumber) || idx + 1,
                startSec: Number(rec.startSec) || idx * 5,
                endSec: Number(rec.endSec) || (idx + 1) * 5,
                visualDescription: String(rec.visualDescription ?? '').trim(),
                captionOverlay: String(rec.captionOverlay ?? '').trim(),
                cameraMove: String(rec.cameraMove ?? '').trim() || input.cameraMotion,
            };
        })
            .filter((s) => Boolean(s.visualDescription));
        if (scenes.length === 0) {
            throw new types_1.UmeServiceError(502, 'GEMINI_EMPTY_CONTENT', 'Gemini did not return storyboard prompt scenes. No credits were deducted.');
        }
        const usageResult = await this.store.consumeAiUsageTransaction({
            userId: auth.uid,
            featureType: 'video_prompt_plan',
            creditCost: 1,
            dateKey: keys.dateKey,
            dailyLimit,
            planTier: effectiveSub.planTier,
            txId: `wtx_${crypto.randomUUID()}`,
            nowMs: Date.now(),
        });
        if (!usageResult.allowed) {
            throw new types_1.UmeServiceError(402, 'INSUFFICIENT_CREDITS', usageResult.reason);
        }
        await Promise.all([
            this.store.incrementRevenueReport('DAILY', keys.dateKey, { aiCreditsConsumed: 1 }),
            this.store.incrementRevenueReport('WEEKLY', keys.weekKey, { aiCreditsConsumed: 1 }),
            this.store.incrementRevenueReport('MONTHLY', keys.monthKey, { aiCreditsConsumed: 1 }),
        ]);
        const rawScore = Number(obj.viralScore);
        return {
            video: {
                title: String(obj.title ?? '').trim() || `${input.style} AI Production`,
                durationSeconds: input.durationSeconds,
                aspectRatio: input.aspectRatio,
                resolution: input.resolution,
                engine: input.engine,
                style: input.style,
                cameraMotion: input.cameraMotion,
                musicTrack: input.musicTrack,
                voiceoverVoice: input.voiceoverVoice,
                viralScore: Number.isFinite(rawScore) ? Math.max(1, Math.min(100, Math.round(rawScore))) : 90,
                tags: normalizeStringArray(obj.tags),
                scenes,
            },
            wallet: usageResult.wallet,
            dailyUsage: {
                dateKey: keys.dateKey,
                used: Math.max(0, dailyLimit - usageResult.remainingToday),
                limit: dailyLimit,
            },
        };
    }
    async chatAssistant(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const parsed = exports.AiAssistantChatSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid assistant prompt.');
        }
        const nowMs = Date.now();
        const [config, rawSub] = await Promise.all([
            this.store.getConfig(),
            this.store.getOrCreateSubscription(auth.uid),
        ]);
        const effectiveSub = (0, handlers_1.getEffectiveTierAndExpiry)(rawSub, nowMs);
        if (effectiveSub.status !== rawSub.status || effectiveSub.planTier !== rawSub.planTier) {
            await this.store.saveSubscription(effectiveSub);
        }
        const keys = (0, handlers_1.getPeriodKeys)(nowMs);
        const dailyLimit = (0, handlers_1.getDailyLimitForTier)(config, effectiveSub.planTier);
        const usage = await this.store.getDailyUsage(auth.uid, keys.dateKey);
        const usedToday = usage?.generationsUsed ?? 0;
        if (usedToday >= dailyLimit) {
            throw new types_1.UmeServiceError(429, 'DAILY_LIMIT_REACHED', `Daily ${effectiveSub.planTier} limit (${dailyLimit}) reached.`);
        }
        const sys = parsed.data.systemContext ||
            'You are a friendly, expert AI Creative Copilot and Social Growth Strategist helping creators craft viral scripts, hooks, captions, and video direction.';
        const reply = await this.callGeminiRaw(`${sys}\n\nUser: ${parsed.data.prompt}`, {
            temperature: 0.7,
        });
        return {
            reply: reply.trim(),
            dailyUsage: {
                dateKey: keys.dateKey,
                used: usedToday,
                limit: dailyLimit,
            },
        };
    }
}
exports.SocialContentGeneratorService = SocialContentGeneratorService;
function getDefaultContentService() {
    if (!admin.apps.length) {
        admin.initializeApp();
    }
    const db = admin.firestore();
    return new SocialContentGeneratorService(new store_1.FirestoreUmeStore(db), new store_2.FirestoreVideoStudioStore(db));
}
async function verifyBearerToken(authHeader) {
    if (!authHeader || !authHeader.startsWith('Bearer ')) {
        throw new types_1.UmeServiceError(401, 'MISSING_TOKEN', 'Authorization: Bearer <Firebase ID token> header is required.');
    }
    const idToken = authHeader.slice('Bearer '.length).trim();
    if (!idToken) {
        throw new types_1.UmeServiceError(401, 'EMPTY_TOKEN', 'Empty bearer token.');
    }
    try {
        if (!admin.apps.length) {
            admin.initializeApp();
        }
        const decoded = await admin.auth().verifyIdToken(idToken);
        return {
            uid: decoded.uid,
            email: decoded.email,
            emailVerified: Boolean(decoded.email_verified),
            isCustomAdminClaim: decoded.admin === true,
        };
    }
    catch {
        throw new types_1.UmeServiceError(401, 'INVALID_TOKEN', 'Invalid or expired Firebase ID token.');
    }
}
function getDefaultContentRateLimiter() {
    if (!admin.apps.length) {
        admin.initializeApp();
    }
    return new guard_1.FirestoreRateLimiter(admin.firestore());
}
async function processContentEndpoint(req, res, handler, endpointName, deps) {
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Cache-Control', 'no-store');
    if (req.method !== 'POST') {
        res.status(405).json({ ok: false, error: { code: 'METHOD_NOT_ALLOWED', message: 'Use POST.' } });
        return;
    }
    let uid;
    try {
        const auth = await (deps?.tokenVerifier ?? verifyBearerToken)(req.headers.authorization);
        uid = auth.uid;
        await (0, guard_1.enforceRateLimit)(deps?.rateLimiter, endpointName, auth.uid, deps?.rateLimitPerMinute ?? 20, 60_000);
        const body = (0, endpoints_1.parseRequestBody)(req.body);
        const svc = (deps?.serviceFactory ?? getDefaultContentService)();
        const data = await handler(svc, auth, body);
        res.status(200).json({ ok: true, data });
    }
    catch (err) {
        (0, guard_1.logEndpointError)(endpointName, uid, err);
        if (err instanceof types_1.UmeServiceError) {
            res.status(err.statusCode).json({ ok: false, error: { code: err.code, message: err.message } });
            return;
        }
        res.status(500).json({ ok: false, error: { code: 'INTERNAL_ERROR', message: 'Internal server error.' } });
    }
}
async function processContentPackagePost(req, res, deps) {
    await processContentEndpoint(req, res, (svc, auth, body) => svc.generateContentPackage(auth, body), 'cgGenerateContentPackage', deps);
}
exports.cgGenerateContentPackage = (0, https_1.onRequest)(FUNCTION_OPTIONS, async (req, res) => {
    await processContentEndpoint(req, res, (svc, auth, body) => svc.generateContentPackage(auth, body), 'cgGenerateContentPackage', { rateLimiter: getDefaultContentRateLimiter(), rateLimitPerMinute: 20 });
});
exports.cgGenerateVideoScript = (0, https_1.onRequest)(FUNCTION_OPTIONS, async (req, res) => {
    await processContentEndpoint(req, res, (svc, auth, body) => svc.generateVideoScriptPackage(auth, body), 'cgGenerateVideoScript', { rateLimiter: getDefaultContentRateLimiter(), rateLimitPerMinute: 20 });
});
exports.cgGenerateVideoPromptPlan = (0, https_1.onRequest)(FUNCTION_OPTIONS, async (req, res) => {
    await processContentEndpoint(req, res, (svc, auth, body) => svc.generateVideoPromptPlan(auth, body), 'cgGenerateVideoPromptPlan', { rateLimiter: getDefaultContentRateLimiter(), rateLimitPerMinute: 20 });
});
exports.cgAiAssistantChat = (0, https_1.onRequest)(FUNCTION_OPTIONS, async (req, res) => {
    await processContentEndpoint(req, res, (svc, auth, body) => svc.chatAssistant(auth, body), 'cgAiAssistantChat', { rateLimiter: getDefaultContentRateLimiter(), rateLimitPerMinute: 30 });
});
//# sourceMappingURL=contentGenerator.js.map