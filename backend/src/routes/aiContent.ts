import { Router, type Response } from 'express';
import { z } from 'zod';
import type { AuthenticatedRequest } from '../middleware/auth.js';
import type { AppDatabaseStore } from '../store/appStoreTypes.js';
import { GeminiApiError, type GeminiService } from '../services/geminiService.js';
import { logger } from '../utils/logger.js';

const ContentPackageSchema = z.object({
  topicOrUrl: z.string().trim().min(2).max(2_000),
  contentType: z.enum(['CAPTION', 'PRODUCT_DESC', 'BLOG', 'EMAIL', 'AD_COPY', 'STORY']),
  platform: z.string().trim().min(1).max(60),
  tone: z.string().trim().min(1).max(60),
  useBrandKit: z.boolean().optional().default(true),
  brandKit: z
    .object({
      brandName: z.string().max(120).optional(),
      tagline: z.string().max(240).optional(),
      voiceTone: z.string().max(120).optional(),
      targetAudience: z.string().max(240).optional(),
      ctaTemplate: z.string().max(400).optional(),
      defaultHashtags: z.string().max(400).optional(),
      brandKeywords: z.string().max(400).optional(),
      primaryFont: z.string().max(120).optional(),
    })
    .optional()
    .nullable(),
});

const VideoScriptSchema = z.object({
  topic: z.string().trim().min(2).max(2_000),
  platform: z.string().trim().min(1).max(60).default('TikTok'),
  tone: z.string().trim().min(1).max(60).default('Viral'),
  durationSeconds: z.coerce.number().int().min(5).max(1800).default(30),
});

const VideoGeneratorSchema = z.object({
  prompt: z.string().trim().min(3).max(4_000),
  engine: z.string().trim().max(120).default('Veo 2 (Google DeepMind)'),
  style: z.string().trim().max(120).default('Cinematic 4K Ultra-Realism'),
  durationSeconds: z.coerce.number().int().min(5).max(300).default(30),
  aspectRatio: z.string().trim().max(60).default('9:16'),
  resolution: z.string().trim().max(40).default('1080p Full HD'),
  cameraMotion: z.string().trim().max(120).default('Dynamic Pan & Dolly Tracking'),
  voiceoverVoice: z.string().trim().max(120).default('Kore (High-Energy Pro)'),
  musicTrack: z.string().trim().max(120).default('Upbeat Electronic Lo-Fi'),
});

const VideoDirectorSchema = z.object({
  workflowType: z.string().trim().min(2).max(60).default('TEXT_TO_VIDEO'),
  ideaOrScript: z.string().trim().min(3).max(6_000),
  productDetails: z.string().trim().max(2_000).optional().default(''),
  targetAudience: z.string().trim().max(400).optional().default(''),
  tone: z.string().trim().max(60).default('Viral'),
  sceneCount: z.coerce.number().int().min(1).max(20).default(5),
  aspectRatio: z.string().trim().max(60).default('9:16'),
});

const AffiliateSchema = z.object({
  productUrl: z.string().trim().url().max(2_000),
  productTitle: z.string().trim().max(240).optional(),
  affiliateTag: z.string().trim().max(120).optional().default(''),
  targetAudience: z.string().trim().max(400).optional(),
});

const AssistantChatSchema = z.object({
  prompt: z.string().trim().min(1).max(6_000),
  systemContext: z.string().trim().max(4_000).optional(),
});

function isPublicHttpUrl(rawUrl: string): boolean {
  try {
    const u = new URL(rawUrl);
    if (u.protocol !== 'https:' && u.protocol !== 'http:') return false;
    const host = u.hostname.toLowerCase();
    if (
      host === 'localhost' ||
      host === '127.0.0.1' ||
      host === '0.0.0.0' ||
      host === '169.254.169.254' ||
      host.startsWith('10.') ||
      host.startsWith('192.168.') ||
      /^172\.(1[6-9]|2\d|3[0-1])\./.test(host)
    ) {
      return false;
    }
    return true;
  } catch {
    return false;
  }
}

function sendAiError(res: Response, error: unknown, fallbackMsg: string): void {
  if (error instanceof GeminiApiError) {
    res.status(error.statusCode).json({
      ok: false,
      error: { code: 'GEMINI_API_ERROR', message: error.message },
    });
    return;
  }
  logger.error(fallbackMsg, {
    error: error instanceof Error ? error.message : 'Unknown error',
  });
  res.status(500).json({
    ok: false,
    error: { code: 'INTERNAL_ERROR', message: fallbackMsg },
  });
}

export interface AiContentRouterDeps {
  appStore: AppDatabaseStore;
  geminiService: GeminiService;
}

export function createAiContentRouter(deps: AiContentRouterDeps): Router {
  const router = Router();

  const handleContentPackage = async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const parsed = ContentPackageSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({
        ok: false,
        error: { code: 'VALIDATION_ERROR', message: parsed.error.issues[0]?.message ?? 'Invalid request.' },
      });
      return;
    }

    const quota = await deps.appStore.consumeQuotaAndLogActivity({
      userUid: uid,
      featureType: 'CONTENT_PACKAGE',
      creditCost: 1,
      metadata: { platform: parsed.data.platform, contentType: parsed.data.contentType },
    });
    if (!quota.allowed) {
      res.status(402).json({ ok: false, error: { code: 'INSUFFICIENT_CREDITS', message: quota.reason } });
      return;
    }

    const start = Date.now();
    try {
      const pkg = await deps.geminiService.generateContentPackage(parsed.data);
      const saved = await deps.appStore.saveGeneratedContent(uid, {
        title: String(pkg.title ?? parsed.data.topicOrUrl),
        contentType: parsed.data.contentType,
        platform: parsed.data.platform,
        topicOrUrl: parsed.data.topicOrUrl,
        tone: parsed.data.tone,
        hooks: Array.isArray(pkg.hooks) ? (pkg.hooks as string[]) : [],
        captionsAndBody: String(pkg.captionsAndBody ?? ''),
        cta: String(pkg.cta ?? ''),
        hashtags: Array.isArray(pkg.hashtags) ? (pkg.hashtags as string[]) : [],
        seoKeywords: Array.isArray(pkg.seoKeywords) ? (pkg.seoKeywords as string[]) : [],
        benefits: Array.isArray(pkg.benefits) ? (pkg.benefits as string[]) : [],
        introduction: String(pkg.introduction ?? ''),
        conclusion: String(pkg.conclusion ?? ''),
        viralScore: Number(pkg.viralScore ?? 89),
        isFavorite: false,
        rawPayload: pkg,
      });

      await deps.appStore.recordGenerationHistory({
        userUid: uid,
        contentId: saved.id,
        featureType: 'CONTENT_PACKAGE',
        modelName: 'gemini-2.5-flash',
        promptText: parsed.data.topicOrUrl,
        platform: parsed.data.platform,
        tone: parsed.data.tone,
        creditsCharged: 1,
        status: 'SUCCEEDED',
        latencyMs: Date.now() - start,
      });

      res.status(200).json({
        ok: true,
        data: {
          package: pkg,
          savedContentId: saved.id,
          wallet: { availableCredits: quota.usage.availableCredits },
          dailyUsage: { used: quota.usage.aiRequestsUsed, limit: quota.usage.dailyAiLimit },
        },
      });
    } catch (error) {
      await deps.appStore.recordGenerationHistory({
        userUid: uid,
        featureType: 'CONTENT_PACKAGE',
        modelName: 'gemini-2.5-flash',
        promptText: parsed.data.topicOrUrl,
        platform: parsed.data.platform,
        tone: parsed.data.tone,
        creditsCharged: 0,
        status: 'FAILED',
        errorMessage: error instanceof Error ? error.message : 'Generation failed',
        latencyMs: Date.now() - start,
      });
      sendAiError(res, error, 'Failed to generate AI content package.');
    }
  };

  router.post('/api/ai/content-package', handleContentPackage);
  router.post('/api/gemini/content-package', handleContentPackage);

  router.post('/api/ai/video-script', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const parsed = VideoScriptSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({
        ok: false,
        error: { code: 'VALIDATION_ERROR', message: parsed.error.issues[0]?.message ?? 'Invalid video script request.' },
      });
      return;
    }

    const quota = await deps.appStore.consumeQuotaAndLogActivity({
      userUid: uid,
      featureType: 'VIDEO_SCRIPT',
      creditCost: 1,
      metadata: { platform: parsed.data.platform, durationSeconds: parsed.data.durationSeconds },
    });
    if (!quota.allowed) {
      res.status(402).json({ ok: false, error: { code: 'INSUFFICIENT_CREDITS', message: quota.reason } });
      return;
    }

    const start = Date.now();
    try {
      const pkg = await deps.geminiService.generateVideoScript(parsed.data);
      const savedContent = await deps.appStore.saveGeneratedContent(uid, {
        title: String(pkg.title ?? parsed.data.topic),
        contentType: 'VIDEO_SCRIPT',
        platform: parsed.data.platform,
        topicOrUrl: parsed.data.topic,
        tone: parsed.data.tone,
        hooks: Array.isArray(pkg.hooks) ? (pkg.hooks as string[]) : [],
        captionsAndBody: String(pkg.captionsAndBody ?? ''),
        cta: String(pkg.cta ?? ''),
        hashtags: Array.isArray(pkg.hashtags) ? (pkg.hashtags as string[]) : [],
        seoKeywords: Array.isArray(pkg.seoKeywords) ? (pkg.seoKeywords as string[]) : [],
        benefits: [],
        introduction: '',
        conclusion: '',
        viralScore: Number(pkg.viralScore ?? 90),
        isFavorite: false,
        rawPayload: pkg,
      });

      const savedScript = await deps.appStore.saveScriptOrPrompt(uid, {
        videoProjectId: null,
        directorProjectId: null,
        kind: 'VIDEO_SCRIPT',
        title: String(pkg.title ?? parsed.data.topic),
        platform: parsed.data.platform,
        durationSeconds: parsed.data.durationSeconds,
        promptText: parsed.data.topic,
        scriptBody: String(pkg.captionsAndBody ?? ''),
        scenes: Array.isArray(pkg.videoScenes) ? (pkg.videoScenes as Array<Record<string, unknown>>) : [],
        cameraDirections: [],
        voiceoverText: '',
        audioCues: '',
      });

      await deps.appStore.recordGenerationHistory({
        userUid: uid,
        contentId: savedContent.id,
        featureType: 'VIDEO_SCRIPT',
        modelName: 'gemini-2.5-flash',
        promptText: parsed.data.topic,
        platform: parsed.data.platform,
        tone: parsed.data.tone,
        creditsCharged: 1,
        status: 'SUCCEEDED',
        latencyMs: Date.now() - start,
      });

      res.status(200).json({
        ok: true,
        data: {
          package: pkg,
          savedContentId: savedContent.id,
          scriptId: savedScript.id,
          wallet: { availableCredits: quota.usage.availableCredits },
          dailyUsage: { used: quota.usage.aiRequestsUsed, limit: quota.usage.dailyAiLimit },
        },
      });
    } catch (error) {
      sendAiError(res, error, 'Failed to generate video script.');
    }
  });

  router.post('/api/ai/video-generator', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const parsed = VideoGeneratorSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({
        ok: false,
        error: { code: 'VALIDATION_ERROR', message: parsed.error.issues[0]?.message ?? 'Invalid video generator request.' },
      });
      return;
    }

    const quota = await deps.appStore.consumeQuotaAndLogActivity({
      userUid: uid,
      featureType: 'AI_VIDEO_GENERATOR',
      creditCost: 3,
      isVideo: true,
      metadata: { engine: parsed.data.engine, durationSeconds: parsed.data.durationSeconds },
    });
    if (!quota.allowed) {
      res.status(402).json({ ok: false, error: { code: 'INSUFFICIENT_CREDITS', message: quota.reason } });
      return;
    }

    const start = Date.now();
    try {
      const video = await deps.geminiService.generateVideoPromptPlan(parsed.data);
      const savedProject = await deps.appStore.saveVideoProject(uid, {
        title: String(video.title ?? parsed.data.prompt.slice(0, 48)),
        prompt: parsed.data.prompt,
        engine: parsed.data.engine,
        style: parsed.data.style,
        aspectRatio: parsed.data.aspectRatio,
        resolution: parsed.data.resolution,
        durationSeconds: parsed.data.durationSeconds,
        cameraMotion: parsed.data.cameraMotion,
        musicTrack: parsed.data.musicTrack,
        voiceoverVoice: parsed.data.voiceoverVoice,
        scenes: Array.isArray(video.scenes) ? (video.scenes as Array<Record<string, unknown>>) : [],
        tags: Array.isArray(video.tags) ? (video.tags as string[]) : [],
        viralScore: Number(video.viralScore ?? 91),
        status: 'COMPLETED',
        outputVideoUrl: null,
        externalTaskId: null,
      });

      await deps.appStore.saveScriptOrPrompt(uid, {
        videoProjectId: savedProject.id,
        directorProjectId: null,
        kind: 'VIDEO_PROMPT',
        title: savedProject.title,
        platform: parsed.data.aspectRatio,
        durationSeconds: parsed.data.durationSeconds,
        promptText: parsed.data.prompt,
        scriptBody: '',
        scenes: savedProject.scenes,
        cameraDirections: [parsed.data.cameraMotion],
        voiceoverText: parsed.data.voiceoverVoice,
        audioCues: parsed.data.musicTrack,
      });

      await deps.appStore.recordGenerationHistory({
        userUid: uid,
        featureType: 'AI_VIDEO_GENERATOR',
        modelName: 'gemini-2.5-flash',
        promptText: parsed.data.prompt,
        platform: parsed.data.aspectRatio,
        tone: parsed.data.style,
        creditsCharged: 3,
        status: 'SUCCEEDED',
        latencyMs: Date.now() - start,
      });

      res.status(200).json({
        ok: true,
        data: {
          video,
          projectId: savedProject.id,
          wallet: { availableCredits: quota.usage.availableCredits },
          dailyUsage: { used: quota.usage.videoRequestsUsed, limit: quota.usage.dailyVideoLimit },
        },
      });
    } catch (error) {
      sendAiError(res, error, 'Failed to generate AI video project.');
    }
  });

  router.post('/api/ai/video-director', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const parsed = VideoDirectorSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({
        ok: false,
        error: { code: 'VALIDATION_ERROR', message: parsed.error.issues[0]?.message ?? 'Invalid video director request.' },
      });
      return;
    }

    const quota = await deps.appStore.consumeQuotaAndLogActivity({
      userUid: uid,
      featureType: 'AI_VIDEO_DIRECTOR',
      creditCost: 3,
      isVideo: true,
      metadata: { workflowType: parsed.data.workflowType },
    });
    if (!quota.allowed) {
      res.status(402).json({ ok: false, error: { code: 'INSUFFICIENT_CREDITS', message: quota.reason } });
      return;
    }

    const start = Date.now();
    try {
      const storyboard = await deps.geminiService.generateDirectorStoryboard(parsed.data);
      const savedDirector = await deps.appStore.saveDirectorProject(uid, {
        title: String(storyboard.title ?? parsed.data.ideaOrScript.slice(0, 48)),
        workflowType: parsed.data.workflowType,
        ideaOrScript: parsed.data.ideaOrScript,
        productDetails: parsed.data.productDetails,
        targetAudience: parsed.data.targetAudience,
        tone: parsed.data.tone,
        aspectRatio: parsed.data.aspectRatio,
        sceneCount: parsed.data.sceneCount,
        storyboardScenes: Array.isArray(storyboard.storyboardScenes)
          ? (storyboard.storyboardScenes as Array<Record<string, unknown>>)
          : [],
        productionNotes: String(storyboard.productionNotes ?? ''),
        approved: false,
        status: 'DRAFT',
      });

      await deps.appStore.saveScriptOrPrompt(uid, {
        videoProjectId: null,
        directorProjectId: savedDirector.id,
        kind: 'VIDEO_PROMPT',
        title: savedDirector.title,
        platform: parsed.data.aspectRatio,
        durationSeconds: parsed.data.sceneCount * 5,
        promptText: parsed.data.ideaOrScript,
        scriptBody: savedDirector.productionNotes,
        scenes: savedDirector.storyboardScenes,
        cameraDirections: [],
        voiceoverText: '',
        audioCues: '',
      });

      await deps.appStore.recordGenerationHistory({
        userUid: uid,
        featureType: 'AI_VIDEO_DIRECTOR',
        modelName: 'gemini-2.5-flash',
        promptText: parsed.data.ideaOrScript,
        platform: parsed.data.aspectRatio,
        tone: parsed.data.tone,
        creditsCharged: 3,
        status: 'SUCCEEDED',
        latencyMs: Date.now() - start,
      });

      res.status(200).json({
        ok: true,
        data: {
          directorProject: savedDirector,
          wallet: { availableCredits: quota.usage.availableCredits },
          dailyUsage: { used: quota.usage.videoRequestsUsed, limit: quota.usage.dailyVideoLimit },
        },
      });
    } catch (error) {
      sendAiError(res, error, 'Failed to generate AI Video Director storyboard.');
    }
  });

  router.post('/api/ai/affiliate', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const parsed = AffiliateSchema.safeParse(req.body);
    if (!parsed.success || !isPublicHttpUrl(parsed.data.productUrl)) {
      res.status(400).json({
        ok: false,
        error: { code: 'VALIDATION_ERROR', message: 'Provide a valid public http(s) product URL.' },
      });
      return;
    }

    const quota = await deps.appStore.consumeQuotaAndLogActivity({
      userUid: uid,
      featureType: 'AFFILIATE_BUNDLE',
      creditCost: 1,
      metadata: { productUrl: parsed.data.productUrl },
    });
    if (!quota.allowed) {
      res.status(402).json({ ok: false, error: { code: 'INSUFFICIENT_CREDITS', message: quota.reason } });
      return;
    }

    const start = Date.now();
    try {
      const bundle = await deps.geminiService.generateAffiliateBundle(parsed.data);
      const urlObj = new URL(parsed.data.productUrl);
      if (parsed.data.affiliateTag) {
        urlObj.searchParams.set('tag', parsed.data.affiliateTag);
      }

      const savedAffiliate = await deps.appStore.saveAffiliateContent(uid, {
        title: String(bundle.title ?? parsed.data.productTitle ?? 'Affiliate Campaign'),
        productUrl: parsed.data.productUrl,
        affiliateTag: parsed.data.affiliateTag,
        trackedUrl: urlObj.toString(),
        productDescription: String(bundle.productDescription ?? ''),
        salesCopy: String(bundle.salesCopy ?? ''),
        tiktokScript: String(bundle.tiktokScript ?? ''),
        facebookPost: String(bundle.facebookPost ?? ''),
        instagramCaption: String(bundle.instagramCaption ?? ''),
        youtubeDescription: String(bundle.youtubeDescription ?? ''),
        seoKeywords: Array.isArray(bundle.seoKeywords) ? (bundle.seoKeywords as string[]) : [],
      });

      await deps.appStore.recordGenerationHistory({
        userUid: uid,
        featureType: 'AFFILIATE_BUNDLE',
        modelName: 'gemini-2.5-flash',
        promptText: parsed.data.productUrl,
        platform: 'Multi-Platform',
        creditsCharged: 1,
        status: 'SUCCEEDED',
        latencyMs: Date.now() - start,
      });

      res.status(200).json({
        ok: true,
        data: {
          affiliate: savedAffiliate,
          wallet: { availableCredits: quota.usage.availableCredits },
          dailyUsage: { used: quota.usage.aiRequestsUsed, limit: quota.usage.dailyAiLimit },
        },
      });
    } catch (error) {
      sendAiError(res, error, 'Failed to generate affiliate marketing content.');
    }
  });

  router.post('/api/ai/assistant', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const parsed = AssistantChatSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({
        ok: false,
        error: { code: 'VALIDATION_ERROR', message: parsed.error.issues[0]?.message ?? 'Invalid assistant prompt.' },
      });
      return;
    }

    const start = Date.now();
    try {
      const reply = await deps.geminiService.chatAssistant(parsed.data);
      await deps.appStore.recordGenerationHistory({
        userUid: uid,
        featureType: 'AI_ASSISTANT',
        modelName: 'gemini-2.5-flash',
        promptText: parsed.data.prompt,
        creditsCharged: 0,
        status: 'SUCCEEDED',
        latencyMs: Date.now() - start,
      });
      res.status(200).json({ ok: true, data: { reply } });
    } catch (error) {
      sendAiError(res, error, 'Failed to get AI assistant response.');
    }
  });

  return router;
}
