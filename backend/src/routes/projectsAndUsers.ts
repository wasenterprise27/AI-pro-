import crypto from 'node:crypto';
import { Router, type Response } from 'express';
import { z } from 'zod';
import type { AppConfig } from '../config.js';
import type { AuthenticatedRequest } from '../middleware/auth.js';
import type { AppDatabaseStore } from '../store/appStoreTypes.js';

const SyncUserSchema = z.object({
  displayName: z.string().trim().max(120).optional(),
  photoUrl: z.string().trim().url().max(1_000).optional().nullable(),
  authProvider: z.string().trim().max(60).optional(),
  creatorNiche: z.string().trim().max(120).optional(),
  appVersion: z.string().trim().max(40).optional(),
  isEmailVerified: z.boolean().optional(),
  isGuest: z.boolean().optional(),
});

const UpdateUserSchema = z.object({
  displayName: z.string().trim().min(1).max(120).optional(),
  creatorNiche: z.string().trim().min(1).max(120).optional(),
});

const SaveContentSchema = z.object({
  title: z.string().trim().min(1).max(240),
  contentType: z.string().trim().min(1).max(60),
  platform: z.string().trim().min(1).max(60),
  topicOrUrl: z.string().trim().max(2_000).optional().default(''),
  tone: z.string().trim().max(60).optional().default('Viral'),
  hooks: z.array(z.string()).optional().default([]),
  captionsAndBody: z.string().max(40_000).optional().default(''),
  cta: z.string().max(1_000).optional().default(''),
  hashtags: z.array(z.string()).optional().default([]),
  seoKeywords: z.array(z.string()).optional().default([]),
  benefits: z.array(z.string()).optional().default([]),
  introduction: z.string().max(10_000).optional().default(''),
  conclusion: z.string().max(10_000).optional().default(''),
  viralScore: z.coerce.number().int().min(1).max(100).optional().default(88),
  isFavorite: z.boolean().optional().default(false),
});

const VerifyPurchaseSchema = z.object({
  orderId: z.string().trim().max(120).optional().nullable(),
  purchaseToken: z.string().trim().min(8).max(2_000),
  productId: z.string().trim().min(2).max(120),
  productType: z.enum(['SUBS', 'INAPP']).default('SUBS'),
  billingCycle: z.enum(['MONTHLY', 'ANNUAL', 'LIFETIME', 'NONE']).default('MONTHLY'),
  amountUsd: z.coerce.number().min(0).max(10_000).default(0),
  currencyCode: z.string().trim().min(3).max(8).default('USD'),
});

const ConsumeQuotaSchema = z.object({
  featureType: z.string().trim().min(1).max(80),
  creditCost: z.coerce.number().int().min(0).max(100).default(1),
  isVideo: z.boolean().optional().default(false),
});

const UpdateUserSettingsSchema = z.object({
  defaultPlatform: z.string().trim().max(60).optional(),
  defaultTone: z.string().trim().max(60).optional(),
  brandKit: z.record(z.string(), z.unknown()).optional(),
  preferences: z.record(z.string(), z.unknown()).optional(),
});

const UpsertAppSettingSchema = z.object({
  settingKey: z.string().trim().min(2).max(80).regex(/^[a-zA-Z0-9_.-]+$/),
  settingValue: z.record(z.string(), z.unknown()),
  description: z.string().trim().max(400).optional().default(''),
});

const UuidSchema = z.string().uuid();

function inferPlanAndCredits(productId: string): { planCode: string; credits: number } {
  const p = productId.toLowerCase();
  if (p.includes('business')) return { planCode: 'BUSINESS', credits: 20_000 };
  if (p.includes('premium')) return { planCode: 'PREMIUM', credits: 8_000 };
  if (p.includes('pro')) return { planCode: 'PRO', credits: 3_000 };
  if (p.includes('standard')) return { planCode: 'STANDARD', credits: 1_500 };
  if (p.includes('basic')) return { planCode: 'BASIC', credits: 500 };
  if (p.includes('credits_100')) return { planCode: 'FREE', credits: 100 };
  return { planCode: 'PRO', credits: 1_000 };
}

export function createProjectsAndUsersRouter(
  appStore: AppDatabaseStore,
  config: AppConfig
): Router {
  const router = Router();

  const isAdminUser = (email?: string): boolean =>
    Boolean(email && config.adminEmails.includes(email.toLowerCase()));

  // --- Users & Auth Sync ---

  router.post('/api/users/sync', async (req: AuthenticatedRequest, res: Response) => {
    const authUser = req.authUser;
    if (!authUser?.uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const parsed = SyncUserSchema.safeParse(req.body ?? {});
    if (!parsed.success) {
      res.status(400).json({ ok: false, error: { code: 'VALIDATION_ERROR', message: parsed.error.issues[0]?.message ?? 'Invalid profile payload.' } });
      return;
    }
    const result = await appStore.syncUserAndAuthRecord({
      uid: authUser.uid,
      email: authUser.email ?? null,
      displayName: parsed.data.displayName,
      photoUrl: parsed.data.photoUrl ?? null,
      authProvider: parsed.data.authProvider ?? 'firebase',
      providerUid: authUser.uid,
      firebaseProjectId: config.firebaseProjectId,
      appVersion: parsed.data.appVersion ?? null,
      isEmailVerified: parsed.data.isEmailVerified ?? true,
      isGuest: parsed.data.isGuest ?? false,
      creatorNiche: parsed.data.creatorNiche,
      isAdmin: isAdminUser(authUser.email),
    });
    res.status(200).json({ ok: true, data: result });
  });

  router.get('/api/users/me', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const state = await appStore.getUserState(uid);
    res.status(200).json({ ok: true, data: state });
  });

  router.put('/api/users/me', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const parsed = UpdateUserSchema.safeParse(req.body ?? {});
    if (!parsed.success) {
      res.status(400).json({ ok: false, error: { code: 'VALIDATION_ERROR', message: 'Invalid profile update.' } });
      return;
    }
    const user = await appStore.updateUserProfile(uid, parsed.data);
    res.status(200).json({ ok: true, data: { user } });
  });

  // --- Projects & Generated Content Retrieval ---

  router.get('/api/projects', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const [contents, videoProjects, directorProjects, scriptsAndPrompts, affiliateContents, history] =
      await Promise.all([
        appStore.listGeneratedContent(uid, 50),
        appStore.listVideoProjects(uid, 30),
        appStore.listDirectorProjects(uid, 30),
        appStore.listScriptsAndPrompts(uid, undefined, 30),
        appStore.listAffiliateContent(uid, 30),
        appStore.listGenerationHistory(uid, 30),
      ]);
    res.status(200).json({
      ok: true,
      data: {
        contents,
        videoProjects,
        directorProjects,
        scriptsAndPrompts,
        affiliateContents,
        history,
      },
    });
  });

  router.post('/api/projects/content', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const parsed = SaveContentSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({ ok: false, error: { code: 'VALIDATION_ERROR', message: parsed.error.issues[0]?.message ?? 'Invalid content payload.' } });
      return;
    }
    const saved = await appStore.saveGeneratedContent(uid, {
      ...parsed.data,
      rawPayload: parsed.data,
    });
    res.status(201).json({ ok: true, data: { content: saved } });
  });

  router.patch('/api/projects/content/:id/favorite', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const idCheck = UuidSchema.safeParse(req.params.id);
    if (!idCheck.success) {
      res.status(400).json({ ok: false, error: { code: 'INVALID_ID', message: 'Invalid content ID.' } });
      return;
    }
    const isFavorite = Boolean(req.body?.isFavorite);
    const updated = await appStore.toggleContentFavorite(uid, idCheck.data, isFavorite);
    if (!updated) {
      res.status(404).json({ ok: false, error: { code: 'NOT_FOUND', message: 'Content not found.' } });
      return;
    }
    res.status(200).json({ ok: true, data: { content: updated } });
  });

  router.delete('/api/projects/content/:id', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const idCheck = UuidSchema.safeParse(req.params.id);
    if (!idCheck.success) {
      res.status(400).json({ ok: false, error: { code: 'INVALID_ID', message: 'Invalid content ID.' } });
      return;
    }
    const deleted = await appStore.deleteGeneratedContent(uid, idCheck.data);
    if (!deleted) {
      res.status(404).json({ ok: false, error: { code: 'NOT_FOUND', message: 'Content not found.' } });
      return;
    }
    res.status(200).json({ ok: true, data: { deleted: true } });
  });

  router.get('/api/projects/videos', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const videos = await appStore.listVideoProjects(uid, 50);
    res.status(200).json({ ok: true, data: { videos } });
  });

  router.delete('/api/projects/videos/:id', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const idCheck = UuidSchema.safeParse(req.params.id);
    if (!idCheck.success) {
      res.status(400).json({ ok: false, error: { code: 'INVALID_ID', message: 'Invalid project ID.' } });
      return;
    }
    const deleted = await appStore.deleteVideoProject(uid, idCheck.data);
    if (!deleted) {
      res.status(404).json({ ok: false, error: { code: 'NOT_FOUND', message: 'Video project not found.' } });
      return;
    }
    res.status(200).json({ ok: true, data: { deleted: true } });
  });

  router.get('/api/projects/director', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const projects = await appStore.listDirectorProjects(uid, 50);
    res.status(200).json({ ok: true, data: { directorProjects: projects } });
  });

  router.patch('/api/projects/director/:id/approve', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const idCheck = UuidSchema.safeParse(req.params.id);
    if (!idCheck.success) {
      res.status(400).json({ ok: false, error: { code: 'INVALID_ID', message: 'Invalid director project ID.' } });
      return;
    }
    const updated = await appStore.approveDirectorProject(uid, idCheck.data);
    if (!updated) {
      res.status(404).json({ ok: false, error: { code: 'NOT_FOUND', message: 'Director project not found.' } });
      return;
    }
    res.status(200).json({ ok: true, data: { directorProject: updated } });
  });

  router.get('/api/projects/scripts', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const kind = typeof req.query.kind === 'string' ? req.query.kind : undefined;
    const items = await appStore.listScriptsAndPrompts(uid, kind, 50);
    res.status(200).json({ ok: true, data: { scriptsAndPrompts: items } });
  });

  router.get('/api/projects/affiliate', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const items = await appStore.listAffiliateContent(uid, 50);
    res.status(200).json({ ok: true, data: { affiliateContents: items } });
  });

  router.post('/api/projects/affiliate/:id/click', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const idCheck = UuidSchema.safeParse(req.params.id);
    if (!idCheck.success) {
      res.status(400).json({ ok: false, error: { code: 'INVALID_ID', message: 'Invalid affiliate ID.' } });
      return;
    }
    const updated = await appStore.incrementAffiliateClick(uid, idCheck.data);
    if (!updated) {
      res.status(404).json({ ok: false, error: { code: 'NOT_FOUND', message: 'Affiliate record not found.' } });
      return;
    }
    res.status(200).json({ ok: true, data: { affiliate: updated } });
  });

  router.get('/api/history', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const history = await appStore.listGenerationHistory(uid, 50);
    res.status(200).json({ ok: true, data: { history } });
  });

  // --- Subscriptions, Payments & Usage Tracking ---

  router.get('/api/subscriptions/plans', async (_req, res: Response) => {
    const plans = await appStore.listSubscriptionPlans();
    res.status(200).json({ ok: true, data: { plans } });
  });

  router.get('/api/subscriptions/me', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const state = await appStore.getUserState(uid);
    res.status(200).json({
      ok: true,
      data: {
        subscription: state?.subscription,
        dailyUsage: state?.dailyUsage,
        transactions: state?.recentTransactions ?? [],
      },
    });
  });

  router.post('/api/subscriptions/verify-purchase', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const parsed = VerifyPurchaseSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({
        ok: false,
        error: { code: 'VALIDATION_ERROR', message: parsed.error.issues[0]?.message ?? 'Invalid purchase payload.' },
      });
      return;
    }
    // Hash purchase token server-side so raw Play Billing tokens are never persisted in plaintext
    const purchaseTokenHash = crypto
      .createHash('sha256')
      .update(parsed.data.purchaseToken, 'utf8')
      .digest('hex');

    const { planCode, credits } = inferPlanAndCredits(parsed.data.productId);
    const result = await appStore.recordVerifiedPurchase({
      userUid: uid,
      orderId: parsed.data.orderId ?? null,
      purchaseTokenHash,
      productId: parsed.data.productId,
      productType: parsed.data.productType,
      billingCycle: parsed.data.billingCycle,
      amountUsd: parsed.data.amountUsd,
      currencyCode: parsed.data.currencyCode,
      planCode,
      creditsGranted: credits,
      providerPayload: { verifiedSource: 'cloud_run_billing_endpoint' },
    });

    res.status(200).json({ ok: true, data: result });
  });

  router.get('/api/usage/summary', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const state = await appStore.getUserState(uid);
    res.status(200).json({ ok: true, data: { dailyUsage: state?.dailyUsage } });
  });

  router.post('/api/usage/consume', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const parsed = ConsumeQuotaSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({ ok: false, error: { code: 'VALIDATION_ERROR', message: 'Invalid usage request.' } });
      return;
    }
    const result = await appStore.consumeQuotaAndLogActivity({
      userUid: uid,
      featureType: parsed.data.featureType,
      creditCost: parsed.data.creditCost,
      isVideo: parsed.data.isVideo,
    });
    res.status(result.allowed ? 200 : 402).json({
      ok: result.allowed,
      data: result,
    });
  });

  // --- Application & User Settings ---

  router.get('/api/settings/app', async (_req, res: Response) => {
    const settings = await appStore.getApplicationSettings();
    res.status(200).json({ ok: true, data: { settings } });
  });

  router.put('/api/settings/app', async (req: AuthenticatedRequest, res: Response) => {
    const authUser = req.authUser;
    if (!authUser?.uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    if (!isAdminUser(authUser.email)) {
      res.status(403).json({ ok: false, error: { code: 'FORBIDDEN', message: 'Admin privileges required.' } });
      return;
    }
    const parsed = UpsertAppSettingSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({ ok: false, error: { code: 'VALIDATION_ERROR', message: parsed.error.issues[0]?.message ?? 'Invalid setting payload.' } });
      return;
    }
    const setting = await appStore.upsertApplicationSetting(
      parsed.data.settingKey,
      parsed.data.settingValue,
      parsed.data.description,
      authUser.uid
    );
    res.status(200).json({ ok: true, data: { setting } });
  });

  router.get('/api/settings/me', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const settings = await appStore.getUserSettings(uid);
    res.status(200).json({ ok: true, data: { settings } });
  });

  router.put('/api/settings/me', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const parsed = UpdateUserSettingsSchema.safeParse(req.body ?? {});
    if (!parsed.success) {
      res.status(400).json({ ok: false, error: { code: 'VALIDATION_ERROR', message: 'Invalid user settings payload.' } });
      return;
    }
    const settings = await appStore.upsertUserSettings(uid, parsed.data);
    res.status(200).json({ ok: true, data: { settings } });
  });

  // --- Dataset & Cloud SQL Metadata ---

  router.get('/api/dataset/info', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ ok: false, error: { code: 'UNAUTHORIZED', message: 'Authentication required.' } });
      return;
    }
    const cloudSqlConnectionName =
      config.instanceConnectionName || `${config.gcpProjectId}:${config.gcpRegion}:ai-pro-oo1-db`;
    res.status(200).json({
      ok: true,
      data: {
        datasetId: config.bigqueryDatasetId,
        fullDatasetReference: `${config.gcpProjectId}.${config.bigqueryDatasetId}`,
        gcpProjectId: config.gcpProjectId,
        location: config.gcpRegion,
        databaseName: config.dbName,
        cloudSqlConnectionName,
        bigqueryConnectionId: config.bigqueryConnectionId,
        tables: [
          'users',
          'user_auth_records',
          'ai_generated_content',
          'content_generation_history',
          'ai_video_projects',
          'ai_video_director_projects',
          'video_scripts_and_prompts',
          'affiliate_marketing_content',
          'subscription_plans',
          'user_subscriptions',
          'payment_transactions',
          'user_daily_usage',
          'user_activity_logs',
          'application_settings',
          'user_settings',
        ],
      },
    });
  });

  return router;
}
