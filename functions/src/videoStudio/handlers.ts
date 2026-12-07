import * as crypto from 'crypto';
import {
  assertAdminAccess,
  getEffectiveTierAndExpiry,
  getPeriodKeys,
  isAuthorizedAdmin,
  requireAuth,
} from '../monetization/handlers';
import { UmeStore } from '../monetization/store';
import {
  MonetizationConfig,
  normalizePlanTierRank,
  PlanTier,
  UmeAuthContext,
  UmeServiceError,
  UserWallet,
} from '../monetization/types';
import {
  buildTtsCapability,
  callGeminiDirector,
  callGoogleCloudTts,
  DEFAULT_PROVIDER_CONFIGS,
  FetchFn,
  isWorkflowSupported,
  VIDEO_PROVIDER_ADAPTERS,
} from './providers';
import { VideoStudioStore } from './store';
import {
  AdminResolveJobSchema,
  AdminResolveReportSchema,
  AdminSaveProviderConfigSchema,
  ApproveStoryboardSchema,
  CreateFolderSchema,
  CreateVideoJobSchema,
  DeleteFolderSchema,
  DeleteProjectSchema,
  GenerateStoryboardSchema,
  JobIdSchema,
  ProviderConfigRecord,
  ProviderSecretRecord,
  ProviderUsageStat,
  RecordExportSchema,
  ReportContentSchema,
  ReportedContentRecord,
  SaveProjectSchema,
  SynthesizeVoiceoverSchema,
  TtsProviderCapability,
  UpdateStoryboardSchema,
  VideoFolder,
  VideoJob,
  VideoProject,
  VideoProviderCapability,
  VideoStoryboard,
  VideoWorkflow,
} from './types';

const BLOCKED_SAFETY_PATTERNS: RegExp[] = [
  /\b(csam|child\s*porn|underage\s*sex|minor\s*nude)\b/i,
  /\b(how\s+to\s+make\s+a?\s*bomb|build\s+explosive|suicide\s+instructions|self[-\s]?harm\s+guide)\b/i,
  /\b(deepfake\s+porn|non[-\s]?consensual\s+nude)\b/i,
];

const ALLOWED_IMAGE_MIMES = new Set(['image/jpeg', 'image/png', 'image/webp']);
const MAX_REFERENCE_IMAGE_BYTES = 4 * 1024 * 1024;
const DEFAULT_VIDEO_ASSET_BASE_URL =
  'https://us-central1-project-72348341-7835-4323-a34.cloudfunctions.net';

function getDefaultFetch(): FetchFn {
  return (url, init) => fetch(url, init);
}

export function assertPromptSafe(promptText: string): void {
  const normalized = promptText.trim();
  for (const pattern of BLOCKED_SAFETY_PATTERNS) {
    if (pattern.test(normalized)) {
      throw new UmeServiceError(
        400,
        'MODERATION_BLOCKED',
        'Prompt violates content safety policies and was blocked before credit reservation.'
      );
    }
  }
}

export function getVideoDailyLimitForTier(config: MonetizationConfig, tier: PlanTier): number {
  switch (tier) {
    case 'PREMIUM':
    case 'BUSINESS':
      return config.videoStudioCosts.businessDailyVideoLimit;
    case 'STANDARD':
    case 'PRO':
      return config.videoStudioCosts.proDailyVideoLimit;
    case 'BASIC':
    default:
      return config.videoStudioCosts.freeDailyVideoLimit;
  }
}

export function getWorkflowCreditCost(config: MonetizationConfig, workflow: VideoWorkflow): number {
  const c = config.videoStudioCosts;
  switch (workflow) {
    case 'image_to_video':
      return c.imageToVideoCredits;
    case 'script_to_video':
      return c.scriptToVideoCredits;
    case 'product_to_video':
      return c.productToVideoCredits;
    case 'advertisement_to_video':
      return c.advertisementToVideoCredits;
    case 'story_to_video':
      return c.storyToVideoCredits;
    case 'text_to_video':
    default:
      return c.textToVideoCredits;
  }
}

function buildCompiledVideoPrompt(params: {
  workflow: VideoWorkflow;
  prompt: string;
  productDetails: string;
  style: string;
  cameraMotion: string;
  storyboard: VideoStoryboard | null;
}): string {
  const parts: string[] = [];
  parts.push(`Workflow: ${params.workflow.replace(/_/g, ' ')}.`);
  if (params.storyboard) {
    const firstScene = params.storyboard.scenes[0];
    parts.push(`Approved Director Title: ${params.storyboard.title}.`);
    if (params.storyboard.visualConsistencyGuide) {
      parts.push(`Visual Consistency: ${params.storyboard.visualConsistencyGuide}.`);
    }
    if (firstScene) {
      parts.push(
        `Shot Spec: ${firstScene.cameraAngle}, ${firstScene.cameraMovement}, lighting: ${firstScene.lighting}, environment: ${firstScene.environment}.`
      );
      parts.push(`Scene Prompt: ${firstScene.visualPrompt}`);
    }
  }
  parts.push(`Core Prompt: ${params.prompt.trim()}`);
  if (params.productDetails.trim()) {
    parts.push(`Product Focus: ${params.productDetails.trim()}`);
  }
  if (params.style.trim()) {
    parts.push(`Visual Style: ${params.style.trim()}`);
  }
  if (params.cameraMotion.trim()) {
    parts.push(`Camera Motion: ${params.cameraMotion.trim()}`);
  }
  return parts.join(' ').slice(0, 2900);
}

function maskSecretHint(secret: ProviderSecretRecord | null, envFallback: string): {
  configured: boolean;
  maskedHint: string;
} {
  const raw = secret?.apiKey?.trim() || envFallback.trim();
  if (!raw) return { configured: false, maskedHint: 'Not set' };
  const tail = raw.length > 4 ? raw.slice(-4) : '****';
  return { configured: true, maskedHint: `Configured (...${tail})` };
}

export class VideoStudioService {
  constructor(
    private readonly umeStore: UmeStore,
    private readonly vsStore: VideoStudioStore,
    private readonly fetchFn: FetchFn = getDefaultFetch(),
    private readonly adapters = VIDEO_PROVIDER_ADAPTERS,
    private readonly assetBaseUrl: string = process.env.VS_FUNCTIONS_BASE_URL?.trim() ||
      DEFAULT_VIDEO_ASSET_BASE_URL
  ) {}

  async getCapabilities(authInput: UmeAuthContext | null | undefined): Promise<{
    providers: VideoProviderCapability[];
    ttsProvider: TtsProviderCapability;
    directorConfigured: boolean;
    directorMissingRequirements: string[];
    costs: MonetizationConfig['videoStudioCosts'];
    wallet: UserWallet;
    planTier: PlanTier;
    dailyVideosUsed: number;
    dailyVideosLimit: number;
    videoGeneratorUnlocked: boolean;
    videoDirectorUnlocked: boolean;
    priorityProcessing: boolean;
    isAdmin: boolean;
  }> {
    const auth = requireAuth(authInput);
    const nowMs = Date.now();
    const { dateKey } = getPeriodKeys(nowMs);

    const [
      config,
      wallet,
      rawSub,
      storedConfigs,
      dailyVideosUsed,
      isAdmin,
      directorCfg,
      directorSecret,
      veoSecret,
      ttsCfg,
      ttsSecret,
    ] = await Promise.all([
      this.umeStore.getConfig(),
      this.umeStore.getOrCreateWallet(auth.uid),
      this.umeStore.getOrCreateSubscription(auth.uid),
      this.vsStore.listProviderConfigs(),
      this.umeStore.getDailyVideoUsageCount(auth.uid, dateKey),
      isAuthorizedAdmin(this.umeStore, auth),
      this.vsStore.getProviderConfig('gemini_director'),
      this.vsStore.getProviderSecret('gemini_director'),
      this.vsStore.getProviderSecret('google_veo_gemini'),
      this.vsStore.getProviderConfig('google_cloud_tts'),
      this.vsStore.getProviderSecret('google_cloud_tts'),
    ]);

    const sub = getEffectiveTierAndExpiry(rawSub, nowMs);
    if (sub.status !== rawSub.status || sub.planTier !== rawSub.planTier) {
      await this.umeStore.saveSubscription(sub);
    }

    const configMap = new Map<string, ProviderConfigRecord>();
    for (const c of storedConfigs) {
      configMap.set(c.providerId, c);
    }

    const providers: VideoProviderCapability[] = [];
    for (const [providerId, adapter] of Object.entries(this.adapters)) {
      const cfg = configMap.get(providerId) ?? DEFAULT_PROVIDER_CONFIGS[providerId] ?? null;
      const secret = await this.vsStore.getProviderSecret(providerId);
      providers.push(adapter.buildCapability(cfg, secret));
    }
    providers.sort((a, b) => a.priority - b.priority);

    const ttsProvider = buildTtsCapability(
      ttsCfg ?? DEFAULT_PROVIDER_CONFIGS.google_cloud_tts,
      ttsSecret
    );

    const hasDirectorKey = Boolean(
      directorSecret?.apiKey?.trim() ||
        veoSecret?.apiKey?.trim() ||
        process.env.GEMINI_API_KEY?.trim() ||
        process.env.GOOGLE_GENAI_API_KEY?.trim() ||
        process.env.VEO_API_KEY?.trim()
    );
    const directorEnabled = (directorCfg ?? DEFAULT_PROVIDER_CONFIGS.gemini_director).enabled;
    const directorMissingRequirements = hasDirectorKey
      ? []
      : ['Server GEMINI_API_KEY is not configured in environment or Admin Provider Secrets.'];

    const rank = normalizePlanTierRank(sub.planTier);
    return {
      providers,
      ttsProvider,
      directorConfigured: directorEnabled && hasDirectorKey,
      directorMissingRequirements,
      costs: config.videoStudioCosts,
      wallet,
      planTier: sub.planTier,
      dailyVideosUsed,
      dailyVideosLimit: getVideoDailyLimitForTier(config, sub.planTier),
      videoGeneratorUnlocked: rank >= 2,
      videoDirectorUnlocked: rank >= 3,
      priorityProcessing: rank >= 3,
      isAdmin,
    };
  }

  async generateStoryboard(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{ storyboard: VideoStoryboard; wallet: UserWallet }> {
    const auth = requireAuth(authInput);
    const parsed = GenerateStoryboardSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid storyboard input');
    }
    const input = parsed.data;
    assertPromptSafe(`${input.ideaOrScript}\n${input.productDetails}`);

    const nowMs = Date.now();
    const { dateKey } = getPeriodKeys(nowMs);
    const [config, rawSub, directorCfg, directorSecret, veoSecret] = await Promise.all([
      this.umeStore.getConfig(),
      this.umeStore.getOrCreateSubscription(auth.uid),
      this.vsStore.getProviderConfig('gemini_director'),
      this.vsStore.getProviderSecret('gemini_director'),
      this.vsStore.getProviderSecret('google_veo_gemini'),
    ]);

    const sub = getEffectiveTierAndExpiry(rawSub, nowMs);
    if (sub.status !== rawSub.status || sub.planTier !== rawSub.planTier) {
      await this.umeStore.saveSubscription(sub);
    }
    if (normalizePlanTierRank(sub.planTier) < 3) {
      throw new UmeServiceError(
        403,
        'SUBSCRIPTION_UPGRADE_REQUIRED',
        'Premium ($10/month) subscription is required to access AI Video Director.'
      );
    }

    const creditCost = config.videoStudioCosts.storyboardDirectorCredits;
    const storyboardId = `sb_${crypto.randomUUID()}`;
    const idemKey = input.idempotencyKey ?? `dir_${crypto.randomUUID()}`;

    const reservationRes = await this.umeStore.reserveCreditsForJob({
      userId: auth.uid,
      jobId: storyboardId,
      reservationId: `${auth.uid}_${idemKey}`,
      idempotencyKey: idemKey,
      featureType: 'video_director_storyboard',
      creditCost,
      dateKey,
      dailyVideoLimit: Math.max(10, getVideoDailyLimitForTier(config, sub.planTier) * 3),
      planTier: sub.planTier,
      txId: `wtx_${crypto.randomUUID()}`,
      nowMs,
    });

    try {
      const directorOutput = await callGeminiDirector({
        workflow: input.workflow,
        ideaOrScript: input.ideaOrScript,
        productDetails: input.productDetails,
        targetAudience: input.targetAudience,
        tone: input.tone,
        sceneCount: input.sceneCount,
        aspectRatio: input.aspectRatio,
        directorConfig: directorCfg,
        directorSecret,
        veoSecret,
        fetchFn: this.fetchFn,
      });

      const storyboard: VideoStoryboard = {
        storyboardId,
        userId: auth.uid,
        workflow: input.workflow,
        title: directorOutput.title,
        sourcePrompt: input.ideaOrScript,
        storyline: directorOutput.storyline,
        screenplay: directorOutput.screenplay,
        characterBible: directorOutput.characterBible,
        visualConsistencyGuide: directorOutput.visualConsistencyGuide,
        recommendedStyle: directorOutput.recommendedStyle,
        recommendedTransitions: directorOutput.recommendedTransitions,
        suggestedMusicAndSfx: directorOutput.suggestedMusicAndSfx,
        scenes: directorOutput.scenes,
        status: 'DRAFT',
        approvedAtMs: 0,
        createdAtMs: nowMs,
        updatedAtMs: nowMs,
      };

      await Promise.all([
        this.vsStore.saveStoryboard(storyboard),
        this.umeStore.settleCreditReservation({
          reservationId: reservationRes.reservation.reservationId,
          userId: auth.uid,
          txId: `wtx_${crypto.randomUUID()}`,
          nowMs: Date.now(),
        }),
      ]);

      const freshWallet = await this.umeStore.getOrCreateWallet(auth.uid);
      return { storyboard, wallet: freshWallet };
    } catch (err) {
      await this.umeStore.refundCreditReservation({
        reservationId: reservationRes.reservation.reservationId,
        userId: auth.uid,
        reason: err instanceof Error ? err.message : 'Director generation failed',
        txId: `wtx_${crypto.randomUUID()}`,
        nowMs: Date.now(),
      });
      throw err;
    }
  }

  async updateStoryboard(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<VideoStoryboard> {
    const auth = requireAuth(authInput);
    const parsed = UpdateStoryboardSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid storyboard update');
    }
    const existing = await this.vsStore.getStoryboard(parsed.data.storyboardId);
    if (!existing) {
      throw new UmeServiceError(404, 'NOT_FOUND', 'Storyboard not found.');
    }
    if (existing.userId !== auth.uid) {
      throw new UmeServiceError(403, 'PERMISSION_DENIED', 'Cannot edit another user storyboard.');
    }
    assertPromptSafe(`${parsed.data.storyline}\n${parsed.data.scenes.map((s) => s.visualPrompt).join(' ')}`);

    const updated: VideoStoryboard = {
      ...existing,
      title: parsed.data.title,
      storyline: parsed.data.storyline,
      screenplay: parsed.data.screenplay,
      characterBible: parsed.data.characterBible,
      visualConsistencyGuide: parsed.data.visualConsistencyGuide,
      recommendedStyle: parsed.data.recommendedStyle,
      recommendedTransitions: parsed.data.recommendedTransitions,
      suggestedMusicAndSfx: parsed.data.suggestedMusicAndSfx,
      scenes: parsed.data.scenes,
      status: 'DRAFT', // Any edit resets approval until explicitly approved again
      approvedAtMs: 0,
      updatedAtMs: Date.now(),
    };
    await this.vsStore.saveStoryboard(updated);
    return updated;
  }

  async approveStoryboard(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<VideoStoryboard> {
    const auth = requireAuth(authInput);
    const parsed = ApproveStoryboardSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'Valid storyboardId required.');
    }
    const existing = await this.vsStore.getStoryboard(parsed.data.storyboardId);
    if (!existing) {
      throw new UmeServiceError(404, 'NOT_FOUND', 'Storyboard not found.');
    }
    if (existing.userId !== auth.uid) {
      throw new UmeServiceError(403, 'PERMISSION_DENIED', 'Cannot approve another user storyboard.');
    }
    const nowMs = Date.now();
    const approved: VideoStoryboard = {
      ...existing,
      status: 'APPROVED',
      approvedAtMs: nowMs,
      updatedAtMs: nowMs,
    };
    await this.vsStore.saveStoryboard(approved);
    return approved;
  }

  async listStoryboards(authInput: UmeAuthContext | null | undefined): Promise<VideoStoryboard[]> {
    const auth = requireAuth(authInput);
    return this.vsStore.listStoryboards(auth.uid, 30);
  }

  async createVideoJob(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{ job: VideoJob; wallet: UserWallet; deduplicated: boolean }> {
    const auth = requireAuth(authInput);
    const parsed = CreateVideoJobSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid video job input');
    }
    const input = parsed.data;

    // 1. Check idempotency early before re-submitting
    const existingJob = await this.vsStore.getVideoJobByIdempotencyKey(auth.uid, input.idempotencyKey);
    if (existingJob) {
      const wallet = await this.umeStore.getOrCreateWallet(auth.uid);
      return { job: existingJob, wallet, deduplicated: true };
    }

    // 2. Moderation BEFORE any reservation
    assertPromptSafe(`${input.prompt}\n${input.productDetails}`);

    // 3. Validate reference image when provided or required by image_to_video
    if (input.workflow === 'image_to_video' && !input.referenceImageBase64.trim()) {
      throw new UmeServiceError(400, 'MISSING_REFERENCE_IMAGE', 'Image-to-Video workflow requires selecting a reference photo.');
    }
    if (input.referenceImageBase64.trim()) {
      if (!ALLOWED_IMAGE_MIMES.has(input.referenceImageMimeType.toLowerCase())) {
        throw new UmeServiceError(400, 'UNSUPPORTED_IMAGE_FORMAT', 'Reference image must be JPEG, PNG, or WebP.');
      }
      const decoded = Buffer.from(input.referenceImageBase64, 'base64');
      if (decoded.length < 64 || decoded.length > MAX_REFERENCE_IMAGE_BYTES) {
        throw new UmeServiceError(
          400,
          'INVALID_IMAGE_SIZE',
          'Reference image must be non-empty and under 4 MB.'
        );
      }
    }

    // 4. Validate storyboard approval gate if storyboard ID is provided
    let approvedStoryboard: VideoStoryboard | null = null;
    if (input.approvedStoryboardId.trim()) {
      const sb = await this.vsStore.getStoryboard(input.approvedStoryboardId.trim());
      if (!sb) {
        throw new UmeServiceError(404, 'STORYBOARD_NOT_FOUND', 'Referenced storyboard does not exist.');
      }
      if (sb.userId !== auth.uid) {
        throw new UmeServiceError(403, 'PERMISSION_DENIED', 'Storyboard belongs to another account.');
      }
      if (sb.status !== 'APPROVED') {
        throw new UmeServiceError(
          409,
          'STORYBOARD_NOT_APPROVED',
          'Approve this AI Director storyboard before generating video clips from it.'
        );
      }
      approvedStoryboard = sb;
    }

    // 5. Validate provider capability & configuration
    const adapter = this.adapters[input.providerId];
    if (!adapter) {
      throw new UmeServiceError(400, 'UNKNOWN_PROVIDER', `Unknown video provider '${input.providerId}'.`);
    }
    const [providerCfg, providerSecret, config, rawSub] = await Promise.all([
      this.vsStore.getProviderConfig(input.providerId),
      this.vsStore.getProviderSecret(input.providerId),
      this.umeStore.getConfig(),
      this.umeStore.getOrCreateSubscription(auth.uid),
    ]);
    const nowMs = Date.now();
    const sub = getEffectiveTierAndExpiry(rawSub, nowMs);
    if (sub.status !== rawSub.status || sub.planTier !== rawSub.planTier) {
      await this.umeStore.saveSubscription(sub);
    }
    if (normalizePlanTierRank(sub.planTier) < 2) {
      throw new UmeServiceError(
        403,
        'SUBSCRIPTION_UPGRADE_REQUIRED',
        'Standard ($5/month) or Premium ($10/month) subscription is required to generate AI videos.'
      );
    }

    const capability = adapter.buildCapability(providerCfg, providerSecret);
    if (!capability.enabled) {
      throw new UmeServiceError(403, 'PROVIDER_DISABLED', `${capability.displayName} is disabled by administrator.`);
    }
    if (!capability.configured) {
      throw new UmeServiceError(
        503,
        'PROVIDER_UNCONFIGURED',
        `${capability.displayName} is not configured: ${capability.missingRequirements.join(' ')}`
      );
    }
    if (!isWorkflowSupported(capability, input.workflow)) {
      throw new UmeServiceError(
        400,
        'UNSUPPORTED_WORKFLOW',
        `${capability.displayName} does not support workflow '${input.workflow}'.`
      );
    }
    if (!capability.supportedDurationsSeconds.includes(input.durationSeconds)) {
      throw new UmeServiceError(
        400,
        'UNSUPPORTED_DURATION',
        `${capability.displayName} only supports durations [${capability.supportedDurationsSeconds.join(', ')}]s.`
      );
    }
    if (!capability.supportedAspectRatios.includes(input.aspectRatio)) {
      throw new UmeServiceError(
        400,
        'UNSUPPORTED_ASPECT_RATIO',
        `${capability.displayName} does not support aspect ratio ${input.aspectRatio}.`
      );
    }
    if (!capability.supportedResolutions.includes(input.resolution)) {
      throw new UmeServiceError(
        400,
        'UNSUPPORTED_RESOLUTION',
        `${capability.displayName} does not support resolution ${input.resolution}.`
      );
    }

    // 6. Atomically reserve UME credits BEFORE provider job submission
    const { dateKey } = getPeriodKeys(nowMs);
    const jobId = `vjob_${crypto.randomUUID()}`;
    const creditCost = getWorkflowCreditCost(config, input.workflow);
    const dailyVideoLimit = getVideoDailyLimitForTier(config, sub.planTier);
    const isPriority = normalizePlanTierRank(sub.planTier) >= 3;

    const reservationRes = await this.umeStore.reserveCreditsForJob({
      userId: auth.uid,
      jobId,
      reservationId: `${auth.uid}_${input.idempotencyKey}`,
      idempotencyKey: input.idempotencyKey,
      featureType: `video_${input.workflow}`,
      creditCost,
      dateKey,
      dailyVideoLimit,
      planTier: sub.planTier,
      txId: `wtx_${crypto.randomUUID()}`,
      nowMs,
    });

    if (reservationRes.alreadyExisted) {
      const priorJob = await this.vsStore.getVideoJob(reservationRes.reservation.jobId);
      if (priorJob) {
        return { job: priorJob, wallet: reservationRes.wallet, deduplicated: true };
      }
    }

    const compiledPrompt = buildCompiledVideoPrompt({
      workflow: input.workflow,
      prompt: input.prompt,
      productDetails: input.productDetails,
      style: input.style,
      cameraMotion: input.cameraMotion,
      storyboard: approvedStoryboard,
    });

    try {
      const submission = await adapter.submitJob(
        {
          prompt: compiledPrompt,
          aspectRatio: input.aspectRatio,
          resolution: input.resolution,
          durationSeconds: input.durationSeconds,
          modelId: capability.modelId,
          referenceImageBase64: input.referenceImageBase64 || undefined,
          referenceImageMimeType: input.referenceImageMimeType || undefined,
        },
        providerCfg,
        providerSecret,
        this.fetchFn
      );

      const job: VideoJob = {
        jobId,
        userId: auth.uid,
        idempotencyKey: input.idempotencyKey,
        workflow: input.workflow,
        providerId: input.providerId,
        providerModel: submission.modelId,
        providerJobName: submission.providerJobName,
        approvedStoryboardId: approvedStoryboard?.storyboardId ?? '',
        prompt: input.prompt.trim(),
        compiledPrompt,
        style: input.style,
        cameraMotion: input.cameraMotion,
        aspectRatio: input.aspectRatio,
        resolution: input.resolution,
        durationSeconds: input.durationSeconds,
        inputImageMimeType: input.referenceImageMimeType,
        status: 'PROCESSING',
        progressPercent: 15,
        retryCount: 0,
        maxRetries: 3,
        creditCost,
        reservationId: reservationRes.reservation.reservationId,
        creditStatus: creditCost === 0 ? 'SETTLED' : 'RESERVED',
        priorityProcessing: isPriority,
        providerAssetUri: '',
        outputVideoUrl: '',
        thumbnailUrl: '',
        projectId: '',
        errorCode: '',
        errorMessage: '',
        createdAtMs: nowMs,
        updatedAtMs: nowMs,
        completedAtMs: 0,
      };

      await Promise.all([
        this.vsStore.saveVideoJob(job),
        this.vsStore.incrementProviderUsage({
          providerId: input.providerId,
          dateKey,
          jobsCreated: 1,
          nowMs,
        }),
      ]);

      return { job, wallet: reservationRes.wallet, deduplicated: false };
    } catch (err) {
      const reason = err instanceof Error ? err.message : 'Provider submission failed';
      const failedNow = Date.now();
      await this.umeStore.refundCreditReservation({
        reservationId: reservationRes.reservation.reservationId,
        userId: auth.uid,
        reason,
        txId: `wtx_${crypto.randomUUID()}`,
        nowMs: failedNow,
      });

      const failedJob: VideoJob = {
        jobId,
        userId: auth.uid,
        idempotencyKey: input.idempotencyKey,
        workflow: input.workflow,
        providerId: input.providerId,
        providerModel: capability.modelId,
        providerJobName: '',
        approvedStoryboardId: approvedStoryboard?.storyboardId ?? '',
        prompt: input.prompt.trim(),
        compiledPrompt,
        style: input.style,
        cameraMotion: input.cameraMotion,
        aspectRatio: input.aspectRatio,
        resolution: input.resolution,
        durationSeconds: input.durationSeconds,
        inputImageMimeType: input.referenceImageMimeType,
        status: 'FAILED',
        progressPercent: 0,
        retryCount: 0,
        maxRetries: 3,
        creditCost,
        reservationId: reservationRes.reservation.reservationId,
        creditStatus: 'REFUNDED',
        providerAssetUri: '',
        outputVideoUrl: '',
        thumbnailUrl: '',
        projectId: '',
        errorCode: err instanceof UmeServiceError ? err.code : 'PROVIDER_ERROR',
        errorMessage: reason,
        createdAtMs: nowMs,
        updatedAtMs: failedNow,
        completedAtMs: 0,
      };

      await Promise.all([
        this.vsStore.saveVideoJob(failedJob),
        this.vsStore.incrementProviderUsage({
          providerId: input.providerId,
          dateKey,
          jobsCreated: 1,
          jobsFailed: 1,
          creditsRefunded: creditCost,
          nowMs: failedNow,
        }),
      ]);

      if (err instanceof UmeServiceError) {
        throw err;
      }
      throw new UmeServiceError(502, 'PROVIDER_SUBMISSION_FAILED', `${reason}. Reserved credits were automatically refunded.`);
    }
  }

  async pollVideoJob(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{ job: VideoJob; wallet: UserWallet; project: VideoProject | null }> {
    const auth = requireAuth(authInput);
    const parsed = JobIdSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'Valid jobId required.');
    }

    const job = await this.vsStore.getVideoJob(parsed.data.jobId);
    if (!job) {
      throw new UmeServiceError(404, 'JOB_NOT_FOUND', 'Video generation job not found.');
    }
    const adminFlag = await isAuthorizedAdmin(this.umeStore, auth);
    if (job.userId !== auth.uid && !adminFlag) {
      throw new UmeServiceError(403, 'PERMISSION_DENIED', 'Cannot access another user video job.');
    }

    if (job.status === 'COMPLETED' || job.status === 'FAILED' || job.status === 'CANCELLED' || job.status === 'MODERATION_BLOCKED') {
      const [wallet, project] = await Promise.all([
        this.umeStore.getOrCreateWallet(job.userId),
        job.projectId ? this.vsStore.getProject(job.projectId) : Promise.resolve(null),
      ]);
      return { job, wallet, project };
    }

    const adapter = this.adapters[job.providerId];
    if (!adapter) {
      throw new UmeServiceError(500, 'UNKNOWN_PROVIDER', `Missing provider adapter ${job.providerId}`);
    }

    const [cfg, secret] = await Promise.all([
      this.vsStore.getProviderConfig(job.providerId),
      this.vsStore.getProviderSecret(job.providerId),
    ]);

    const nowMs = Date.now();
    const { dateKey, weekKey, monthKey } = getPeriodKeys(nowMs);

    try {
      const poll = await adapter.pollJob(job.providerJobName, cfg, secret, this.fetchFn);

      if (poll.status === 'QUEUED' || poll.status === 'PROCESSING') {
        const updated: VideoJob = {
          ...job,
          status: poll.status,
          progressPercent: poll.progressPercent,
          updatedAtMs: nowMs,
        };
        await this.vsStore.saveVideoJob(updated);
        const wallet = await this.umeStore.getOrCreateWallet(job.userId);
        return { job: updated, wallet, project: null };
      }

      if (poll.status === 'FAILED') {
        const reason = poll.errorMessage || 'Provider failed to render video.';
        const refund = await this.umeStore.refundCreditReservation({
          reservationId: job.reservationId,
          userId: job.userId,
          reason,
          txId: `wtx_${crypto.randomUUID()}`,
          nowMs,
        });
        const failedJob: VideoJob = {
          ...job,
          status: 'FAILED',
          progressPercent: 0,
          creditStatus: 'REFUNDED',
          errorCode: poll.errorCode || 'PROVIDER_FAILED',
          errorMessage: reason,
          updatedAtMs: nowMs,
        };
        await Promise.all([
          this.vsStore.saveVideoJob(failedJob),
          this.vsStore.incrementProviderUsage({
            providerId: job.providerId,
            dateKey,
            jobsFailed: 1,
            creditsRefunded: job.creditCost,
            nowMs,
          }),
        ]);
        return { job: failedJob, wallet: refund.wallet, project: null };
      }

      // COMPLETED -> settle reservation + create saved project pointing to authenticated proxy stream
      await this.umeStore.settleCreditReservation({
        reservationId: job.reservationId,
        userId: job.userId,
        txId: `wtx_${crypto.randomUUID()}`,
        nowMs,
      });

      const projectId = job.projectId || `vproj_${crypto.randomUUID()}`;
      const outputVideoUrl = `${this.assetBaseUrl.replace(/\/+$/, '')}/vsDownloadVideoAsset?jobId=${encodeURIComponent(job.jobId)}`;

      const completedJob: VideoJob = {
        ...job,
        status: 'COMPLETED',
        progressPercent: 100,
        creditStatus: 'SETTLED',
        providerAssetUri: poll.assetUri ?? '',
        outputVideoUrl,
        projectId,
        errorCode: '',
        errorMessage: '',
        updatedAtMs: nowMs,
        completedAtMs: nowMs,
      };

      const project: VideoProject = {
        projectId,
        userId: job.userId,
        folderId: '',
        title: job.prompt.slice(0, 64) || 'AI Generated Video',
        workflow: job.workflow,
        providerId: job.providerId,
        jobId: job.jobId,
        storyboardId: job.approvedStoryboardId,
        videoUrl: outputVideoUrl,
        voiceoverUrl: '',
        thumbnailUrl: '',
        aspectRatio: job.aspectRatio,
        durationSeconds: job.durationSeconds,
        clipCount: 1,
        exportedCount: 0,
        status: 'GENERATED',
        tags: [job.workflow, job.style].filter(Boolean),
        createdAtMs: nowMs,
        updatedAtMs: nowMs,
      };

      await Promise.all([
        this.vsStore.saveVideoJob(completedJob),
        this.vsStore.saveProject(project),
        this.vsStore.incrementProviderUsage({
          providerId: job.providerId,
          dateKey,
          jobsSucceeded: 1,
          creditsSettled: job.creditCost,
          nowMs,
        }),
        this.umeStore.incrementRevenueReport('DAILY', dateKey, { aiCreditsConsumed: job.creditCost }),
        this.umeStore.incrementRevenueReport('WEEKLY', weekKey, { aiCreditsConsumed: job.creditCost }),
        this.umeStore.incrementRevenueReport('MONTHLY', monthKey, { aiCreditsConsumed: job.creditCost }),
      ]);

      const wallet = await this.umeStore.getOrCreateWallet(job.userId);
      return { job: completedJob, wallet, project };
    } catch (err) {
      const nextRetries = job.retryCount + 1;
      const errMsg = err instanceof Error ? err.message : 'Polling network failure';
      if (nextRetries < job.maxRetries) {
        const retryingJob: VideoJob = {
          ...job,
          retryCount: nextRetries,
          errorMessage: `Transient poll retry ${nextRetries}/${job.maxRetries}: ${errMsg}`,
          updatedAtMs: nowMs,
        };
        await this.vsStore.saveVideoJob(retryingJob);
        const wallet = await this.umeStore.getOrCreateWallet(job.userId);
        return { job: retryingJob, wallet, project: null };
      }

      const refund = await this.umeStore.refundCreditReservation({
        reservationId: job.reservationId,
        userId: job.userId,
        reason: `Max retries exceeded: ${errMsg}`,
        txId: `wtx_${crypto.randomUUID()}`,
        nowMs,
      });
      const failedJob: VideoJob = {
        ...job,
        status: 'FAILED',
        progressPercent: 0,
        retryCount: nextRetries,
        creditStatus: 'REFUNDED',
        errorCode: 'POLL_RETRY_EXHAUSTED',
        errorMessage: `Polling failed after ${nextRetries} retries. Credits automatically refunded.`,
        updatedAtMs: nowMs,
      };
      await Promise.all([
        this.vsStore.saveVideoJob(failedJob),
        this.vsStore.incrementProviderUsage({
          providerId: job.providerId,
          dateKey,
          jobsFailed: 1,
          creditsRefunded: job.creditCost,
          nowMs,
        }),
      ]);
      return { job: failedJob, wallet: refund.wallet, project: null };
    }
  }

  async cancelVideoJob(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{ job: VideoJob; wallet: UserWallet }> {
    const auth = requireAuth(authInput);
    const parsed = JobIdSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'Valid jobId required.');
    }
    const job = await this.vsStore.getVideoJob(parsed.data.jobId);
    if (!job) {
      throw new UmeServiceError(404, 'JOB_NOT_FOUND', 'Video job not found.');
    }
    const adminFlag = await isAuthorizedAdmin(this.umeStore, auth);
    if (job.userId !== auth.uid && !adminFlag) {
      throw new UmeServiceError(403, 'PERMISSION_DENIED', 'Cannot cancel another user job.');
    }
    if (job.status === 'COMPLETED' || job.status === 'CANCELLED') {
      const wallet = await this.umeStore.getOrCreateWallet(job.userId);
      return { job, wallet };
    }

    const nowMs = Date.now();
    const refund = await this.umeStore.refundCreditReservation({
      reservationId: job.reservationId,
      userId: job.userId,
      reason: 'Cancelled by user before completion',
      txId: `wtx_${crypto.randomUUID()}`,
      nowMs,
    });
    const cancelledJob: VideoJob = {
      ...job,
      status: 'CANCELLED',
      creditStatus: 'REFUNDED',
      errorMessage: 'Cancelled by user. Reserved credits refunded.',
      updatedAtMs: nowMs,
    };
    await this.vsStore.saveVideoJob(cancelledJob);
    return { job: cancelledJob, wallet: refund.wallet };
  }

  async listUserJobs(authInput: UmeAuthContext | null | undefined): Promise<VideoJob[]> {
    const auth = requireAuth(authInput);
    return this.vsStore.listVideoJobs(auth.uid, 30);
  }

  async downloadJobAssetBytes(
    authInput: UmeAuthContext | null | undefined,
    jobId: string
  ): Promise<{ bytes: Buffer; contentType: string; title: string }> {
    const auth = requireAuth(authInput);
    const job = await this.vsStore.getVideoJob(jobId);
    if (!job) {
      throw new UmeServiceError(404, 'JOB_NOT_FOUND', 'Video job not found.');
    }
    const adminFlag = await isAuthorizedAdmin(this.umeStore, auth);
    if (job.userId !== auth.uid && !adminFlag) {
      throw new UmeServiceError(403, 'PERMISSION_DENIED', 'Cannot download another user video asset.');
    }
    if (job.status !== 'COMPLETED' || !job.providerAssetUri) {
      throw new UmeServiceError(409, 'ASSET_NOT_READY', 'Video asset is not available yet.');
    }
    const adapter = this.adapters[job.providerId];
    if (!adapter) {
      throw new UmeServiceError(500, 'UNKNOWN_PROVIDER', 'Missing provider adapter.');
    }
    const secret = await this.vsStore.getProviderSecret(job.providerId);
    const data = await adapter.downloadAssetBytes(job.providerAssetUri, secret, this.fetchFn);
    return { ...data, title: job.prompt.slice(0, 48) || job.jobId };
  }

  async synthesizeVoiceover(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{
    audioBase64: string;
    mimeType: string;
    voiceId: string;
    languageCode: string;
    wallet: UserWallet;
  }> {
    const auth = requireAuth(authInput);
    const parsed = SynthesizeVoiceoverSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid voiceover input');
    }
    const input = parsed.data;
    assertPromptSafe(input.text);

    const nowMs = Date.now();
    const { dateKey } = getPeriodKeys(nowMs);
    const [config, rawSub, ttsCfg, ttsSecret] = await Promise.all([
      this.umeStore.getConfig(),
      this.umeStore.getOrCreateSubscription(auth.uid),
      this.vsStore.getProviderConfig('google_cloud_tts'),
      this.vsStore.getProviderSecret('google_cloud_tts'),
    ]);
    const sub = getEffectiveTierAndExpiry(rawSub, nowMs);

    const creditCost = config.videoStudioCosts.voiceoverSynthesisCredits;
    const idemKey = input.idempotencyKey ?? `tts_${crypto.randomUUID()}`;
    const voId = `vo_${crypto.randomUUID()}`;

    const reservationRes = await this.umeStore.reserveCreditsForJob({
      userId: auth.uid,
      jobId: voId,
      reservationId: `${auth.uid}_${idemKey}`,
      idempotencyKey: idemKey,
      featureType: 'video_voiceover_tts',
      creditCost,
      dateKey,
      dailyVideoLimit: Math.max(20, getVideoDailyLimitForTier(config, sub.planTier) * 5),
      planTier: sub.planTier,
      txId: `wtx_${crypto.randomUUID()}`,
      nowMs,
    });

    try {
      const audio = await callGoogleCloudTts({
        text: input.text,
        voiceId: input.voiceId,
        speakingRate: input.speakingRate,
        pitchSemitones: input.pitchSemitones,
        config: ttsCfg,
        secret: ttsSecret,
        fetchFn: this.fetchFn,
      });

      await this.umeStore.settleCreditReservation({
        reservationId: reservationRes.reservation.reservationId,
        userId: auth.uid,
        txId: `wtx_${crypto.randomUUID()}`,
        nowMs: Date.now(),
      });

      const wallet = await this.umeStore.getOrCreateWallet(auth.uid);
      return { ...audio, wallet };
    } catch (err) {
      await this.umeStore.refundCreditReservation({
        reservationId: reservationRes.reservation.reservationId,
        userId: auth.uid,
        reason: err instanceof Error ? err.message : 'TTS failed',
        txId: `wtx_${crypto.randomUUID()}`,
        nowMs: Date.now(),
      });
      throw err;
    }
  }

  // --- Per-User Project Library & Folders ---

  async listLibrary(authInput: UmeAuthContext | null | undefined): Promise<{
    projects: VideoProject[];
    folders: VideoFolder[];
  }> {
    const auth = requireAuth(authInput);
    const [projects, folders] = await Promise.all([
      this.vsStore.listProjects(auth.uid, 60),
      this.vsStore.listFolders(auth.uid, 30),
    ]);
    return { projects, folders };
  }

  async saveProject(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<VideoProject> {
    const auth = requireAuth(authInput);
    const parsed = SaveProjectSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid project payload');
    }
    const input = parsed.data;
    const nowMs = Date.now();
    const existing = input.projectId ? await this.vsStore.getProject(input.projectId) : null;
    if (existing && existing.userId !== auth.uid) {
      throw new UmeServiceError(403, 'PERMISSION_DENIED', 'Cannot edit another user project.');
    }

    const project: VideoProject = {
      projectId: existing?.projectId ?? (input.projectId?.trim() || `vproj_${crypto.randomUUID()}`),
      userId: auth.uid,
      folderId: input.folderId,
      title: input.title.trim(),
      workflow: existing?.workflow ?? input.workflow,
      providerId: existing?.providerId || input.providerId,
      jobId: existing?.jobId || input.jobId,
      storyboardId: existing?.storyboardId || input.storyboardId,
      videoUrl: input.videoUrl || existing?.videoUrl || '',
      voiceoverUrl: input.voiceoverUrl || existing?.voiceoverUrl || '',
      thumbnailUrl: input.thumbnailUrl || existing?.thumbnailUrl || '',
      aspectRatio: input.aspectRatio,
      durationSeconds: input.durationSeconds,
      clipCount: input.clipCount,
      exportedCount: existing?.exportedCount ?? 0,
      status: input.status,
      tags: input.tags,
      createdAtMs: existing?.createdAtMs ?? nowMs,
      updatedAtMs: nowMs,
    };

    await this.vsStore.saveProject(project);
    return project;
  }

  async deleteProject(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{ deletedProjectId: string }> {
    const auth = requireAuth(authInput);
    const parsed = DeleteProjectSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'Valid projectId required.');
    }
    const project = await this.vsStore.getProject(parsed.data.projectId);
    if (!project) {
      throw new UmeServiceError(404, 'NOT_FOUND', 'Video project not found.');
    }
    if (project.userId !== auth.uid) {
      throw new UmeServiceError(403, 'PERMISSION_DENIED', 'Cannot delete another user project.');
    }
    await this.vsStore.deleteProject(project.projectId);
    return { deletedProjectId: project.projectId };
  }

  async createFolder(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<VideoFolder> {
    const auth = requireAuth(authInput);
    const parsed = CreateFolderSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'Folder name required.');
    }
    const nowMs = Date.now();
    const folder: VideoFolder = {
      folderId: `vfld_${crypto.randomUUID()}`,
      userId: auth.uid,
      name: parsed.data.name.trim(),
      createdAtMs: nowMs,
      updatedAtMs: nowMs,
    };
    await this.vsStore.saveFolder(folder);
    return folder;
  }

  async deleteFolder(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{ deletedFolderId: string }> {
    const auth = requireAuth(authInput);
    const parsed = DeleteFolderSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'Valid folderId required.');
    }
    const folder = await this.vsStore.getFolder(parsed.data.folderId);
    if (!folder) {
      throw new UmeServiceError(404, 'NOT_FOUND', 'Folder not found.');
    }
    if (folder.userId !== auth.uid) {
      throw new UmeServiceError(403, 'PERMISSION_DENIED', 'Cannot delete another user folder.');
    }
    await this.vsStore.deleteFolder(folder.folderId);
    return { deletedFolderId: folder.folderId };
  }

  async recordExport(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{ project: VideoProject; wallet: UserWallet }> {
    const auth = requireAuth(authInput);
    const parsed = RecordExportSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'Valid projectId required.');
    }
    const project = await this.vsStore.getProject(parsed.data.projectId);
    if (!project) {
      throw new UmeServiceError(404, 'NOT_FOUND', 'Project not found.');
    }
    if (project.userId !== auth.uid) {
      throw new UmeServiceError(403, 'PERMISSION_DENIED', 'Cannot export another user project.');
    }

    const nowMs = Date.now();
    const { dateKey } = getPeriodKeys(nowMs);
    const [config, rawSub] = await Promise.all([
      this.umeStore.getConfig(),
      this.umeStore.getOrCreateSubscription(auth.uid),
    ]);
    const sub = getEffectiveTierAndExpiry(rawSub, nowMs);
    const exportCost = config.videoStudioCosts.projectExportCredits;
    if (exportCost > 0) {
      const idemKey = parsed.data.idempotencyKey ?? `exp_${crypto.randomUUID()}`;
      const res = await this.umeStore.reserveCreditsForJob({
        userId: auth.uid,
        jobId: project.projectId,
        reservationId: `${auth.uid}_${idemKey}`,
        idempotencyKey: idemKey,
        featureType: 'video_project_export',
        creditCost: exportCost,
        dateKey,
        dailyVideoLimit: Math.max(50, getVideoDailyLimitForTier(config, sub.planTier) * 5),
        planTier: sub.planTier,
        txId: `wtx_${crypto.randomUUID()}`,
        nowMs,
      });
      await this.umeStore.settleCreditReservation({
        reservationId: res.reservation.reservationId,
        userId: auth.uid,
        txId: `wtx_${crypto.randomUUID()}`,
        nowMs,
      });
    }

    const updatedProject: VideoProject = {
      ...project,
      exportedCount: project.exportedCount + 1,
      status: 'EXPORTED',
      updatedAtMs: nowMs,
    };
    await this.vsStore.saveProject(updatedProject);
    const wallet = await this.umeStore.getOrCreateWallet(auth.uid);
    return { project: updatedProject, wallet };
  }

  // --- Content Reporting & Moderation ---

  async reportContent(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<ReportedContentRecord> {
    const auth = requireAuth(authInput);
    const parsed = ReportContentSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid report');
    }
    if (!parsed.data.jobId && !parsed.data.projectId) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'Provide jobId or projectId to report.');
    }
    const report: ReportedContentRecord = {
      reportId: `vrep_${crypto.randomUUID()}`,
      userId: auth.uid,
      jobId: parsed.data.jobId,
      projectId: parsed.data.projectId,
      reason: parsed.data.reason.trim(),
      details: parsed.data.details.trim(),
      status: 'OPEN',
      reviewedByUid: '',
      reviewNotes: '',
      createdAtMs: Date.now(),
      resolvedAtMs: 0,
    };
    await this.vsStore.saveReportedContent(report);
    return report;
  }

  // --- Admin Controls (Zero-Trust Role Gated) ---

  async getAdminDashboard(authInput: UmeAuthContext | null | undefined): Promise<{
    providerStatuses: Array<{
      config: ProviderConfigRecord;
      configured: boolean;
      maskedKeyHint: string;
    }>;
    costs: MonetizationConfig['videoStudioCosts'];
    recentJobs: VideoJob[];
    usageStats: ProviderUsageStat[];
    reports: ReportedContentRecord[];
  }> {
    await assertAdminAccess(this.umeStore, authInput);

    const [config, storedConfigs, recentJobs, usageStats, reports] = await Promise.all([
      this.umeStore.getConfig(),
      this.vsStore.listProviderConfigs(),
      this.vsStore.listVideoJobs(undefined, 50),
      this.vsStore.listProviderUsage(40),
      this.vsStore.listReportedContent(40),
    ]);

    const cfgMap = new Map(storedConfigs.map((c) => [c.providerId, c]));
    const envHints: Record<string, string> = {
      google_veo_gemini:
        process.env.VEO_API_KEY || process.env.GEMINI_API_KEY || process.env.GOOGLE_GENAI_API_KEY || '',
      vertex_veo: process.env.VERTEX_ACCESS_TOKEN || '',
      runway_ml: process.env.RUNWAY_API_SECRET || '',
      google_cloud_tts: process.env.GOOGLE_TTS_API_KEY || process.env.GOOGLE_CLOUD_TTS_API_KEY || '',
      gemini_director: process.env.GEMINI_API_KEY || process.env.GOOGLE_GENAI_API_KEY || '',
    };

    const providerStatuses = await Promise.all(
      Object.values(DEFAULT_PROVIDER_CONFIGS).map(async (def) => {
        const mergedCfg = cfgMap.get(def.providerId) ?? def;
        const secret = await this.vsStore.getProviderSecret(def.providerId);
        const mask = maskSecretHint(secret, envHints[def.providerId] ?? '');
        return {
          config: mergedCfg,
          configured: mask.configured,
          maskedKeyHint: mask.maskedHint,
        };
      })
    );

    return {
      providerStatuses,
      costs: config.videoStudioCosts,
      recentJobs,
      usageStats,
      reports,
    };
  }

  async adminSaveProviderConfig(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{
    config: ProviderConfigRecord;
    configured: boolean;
    maskedKeyHint: string;
  }> {
    const adminAuth = await assertAdminAccess(this.umeStore, authInput);
    const parsed = AdminSaveProviderConfigSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid provider config');
    }
    const nowMs = Date.now();
    const record: ProviderConfigRecord = {
      providerId: parsed.data.providerId,
      type: parsed.data.type,
      displayName: parsed.data.displayName.trim(),
      enabled: parsed.data.enabled,
      modelId: parsed.data.modelId.trim(),
      endpointOverride: parsed.data.endpointOverride.trim(),
      priority: parsed.data.priority,
      updatedAtMs: nowMs,
      updatedByUid: adminAuth.uid,
    };
    await this.vsStore.saveProviderConfig(record);

    const existingSecret = await this.vsStore.getProviderSecret(parsed.data.providerId);
    if (
      parsed.data.apiKey !== undefined ||
      parsed.data.projectId !== undefined ||
      parsed.data.location !== undefined
    ) {
      const updatedSecret: ProviderSecretRecord = {
        providerId: parsed.data.providerId,
        apiKey: parsed.data.apiKey !== undefined ? parsed.data.apiKey.trim() : existingSecret?.apiKey ?? '',
        projectId:
          parsed.data.projectId !== undefined
            ? parsed.data.projectId.trim()
            : existingSecret?.projectId ?? '',
        location:
          parsed.data.location !== undefined
            ? parsed.data.location.trim()
            : existingSecret?.location ?? 'us-central1',
        updatedAtMs: nowMs,
        updatedByUid: adminAuth.uid,
      };
      await this.vsStore.saveProviderSecret(updatedSecret);
      const mask = maskSecretHint(updatedSecret, '');
      return { config: record, configured: mask.configured, maskedKeyHint: mask.maskedHint };
    }

    const mask = maskSecretHint(existingSecret, '');
    return { config: record, configured: mask.configured, maskedKeyHint: mask.maskedHint };
  }

  async adminResolveJob(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{ job: VideoJob; wallet: UserWallet }> {
    const adminAuth = await assertAdminAccess(this.umeStore, authInput);
    const parsed = AdminResolveJobSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid job action');
    }

    const job = await this.vsStore.getVideoJob(parsed.data.jobId);
    if (!job) {
      throw new UmeServiceError(404, 'JOB_NOT_FOUND', 'Video job not found.');
    }

    const nowMs = Date.now();
    if (parsed.data.action === 'MARK_FAILED_AND_REFUND') {
      const refund = await this.umeStore.refundCreditReservation({
        reservationId: job.reservationId,
        userId: job.userId,
        reason: `Admin refund (${adminAuth.uid}): ${parsed.data.reason}`,
        txId: `wtx_${crypto.randomUUID()}`,
        nowMs,
      });
      const updated: VideoJob = {
        ...job,
        status: 'FAILED',
        creditStatus: 'REFUNDED',
        errorCode: 'ADMIN_REFUNDED',
        errorMessage: `Marked failed & refunded by admin: ${parsed.data.reason}`,
        updatedAtMs: nowMs,
      };
      await this.vsStore.saveVideoJob(updated);
      return { job: updated, wallet: refund.wallet };
    }

    // RETRY action: reset retry counter on active job
    const updated: VideoJob = {
      ...job,
      status: 'PROCESSING',
      retryCount: 0,
      errorMessage: `Retry triggered by admin (${adminAuth.uid})`,
      updatedAtMs: nowMs,
    };
    await this.vsStore.saveVideoJob(updated);
    const wallet = await this.umeStore.getOrCreateWallet(job.userId);
    return { job: updated, wallet };
  }

  async adminResolveReport(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<ReportedContentRecord> {
    const adminAuth = await assertAdminAccess(this.umeStore, authInput);
    const parsed = AdminResolveReportSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'Invalid report resolution input');
    }
    const existing = await this.vsStore.getReportedContent(parsed.data.reportId);
    if (!existing) {
      throw new UmeServiceError(404, 'NOT_FOUND', 'Report not found.');
    }
    const updated: ReportedContentRecord = {
      ...existing,
      status: parsed.data.status,
      reviewedByUid: adminAuth.uid,
      reviewNotes: parsed.data.reviewNotes.trim(),
      resolvedAtMs: Date.now(),
    };
    await this.vsStore.saveReportedContent(updated);
    return updated;
  }
}
