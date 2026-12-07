import type { Pool } from 'pg';
import type {
  AffiliateContentRecord,
  AppDatabaseStore,
  AppSettingRecord,
  ConsumeQuotaInput,
  ConsumeQuotaResult,
  DailyUsageRecord,
  GeneratedContentRecord,
  GenerationHistoryRecord,
  PaymentTransactionRecord,
  ScriptOrPromptRecord,
  SubscriptionPlanRecord,
  SyncUserInput,
  UserRecord,
  UserSettingsRecord,
  UserSubscriptionRecord,
  VideoDirectorProjectRecord,
  VideoProjectRecord,
} from './appStoreTypes.js';

function mapUser(row: Record<string, any>): UserRecord {
  return {
    uid: String(row.uid),
    email: row.email ? String(row.email) : null,
    displayName: String(row.display_name ?? 'Creator'),
    photoUrl: row.photo_url ? String(row.photo_url) : null,
    authProvider: String(row.auth_provider ?? 'firebase'),
    creatorNiche: String(row.creator_niche ?? 'Viral Content Creator'),
    role: String(row.role ?? 'USER'),
    planTier: String(row.plan_tier ?? 'FREE'),
    aiCredits: Number(row.ai_credits ?? 0),
    availableCredits: Number(row.available_credits ?? 0),
    rewardCredits: Number(row.reward_credits ?? 0),
    purchasedCredits: Number(row.purchased_credits ?? 0),
    totalGenerations: Number(row.total_generations ?? 0),
    isEmailVerified: Boolean(row.is_email_verified),
    isGuest: Boolean(row.is_guest),
    createdAt: new Date(row.created_at).toISOString(),
    updatedAt: new Date(row.updated_at).toISOString(),
  };
}

function mapSubscription(row: Record<string, any>): UserSubscriptionRecord {
  return {
    id: String(row.id),
    userUid: String(row.user_uid),
    planCode: String(row.plan_code ?? 'FREE'),
    productId: row.product_id ? String(row.product_id) : null,
    billingCycle: String(row.billing_cycle ?? 'NONE'),
    status: String(row.status ?? 'ACTIVE'),
    autoRenewing: Boolean(row.auto_renewing),
    purchaseTokenHash: row.purchase_token_hash ? String(row.purchase_token_hash) : null,
    currentPeriodStart: row.current_period_start
      ? new Date(row.current_period_start).toISOString()
      : null,
    currentPeriodEnd: row.current_period_end
      ? new Date(row.current_period_end).toISOString()
      : null,
    lastVerifiedAt: row.last_verified_at
      ? new Date(row.last_verified_at).toISOString()
      : null,
    trialActive: Boolean(row.trial_active),
    paymentIssue: Boolean(row.payment_issue),
    priorityProcessing: Boolean(row.priority_processing),
    lastStatusReason: String(row.last_status_reason ?? ''),
  };
}

function mapGeneratedContent(row: Record<string, any>): GeneratedContentRecord {
  return {
    id: String(row.id),
    userUid: String(row.user_uid),
    title: String(row.title),
    contentType: String(row.content_type),
    platform: String(row.platform),
    topicOrUrl: String(row.topic_or_url ?? ''),
    tone: String(row.tone ?? 'Viral'),
    hooks: Array.isArray(row.hooks) ? row.hooks : [],
    captionsAndBody: String(row.captions_and_body ?? ''),
    cta: String(row.cta ?? ''),
    hashtags: Array.isArray(row.hashtags) ? row.hashtags : [],
    seoKeywords: Array.isArray(row.seo_keywords) ? row.seo_keywords : [],
    benefits: Array.isArray(row.benefits) ? row.benefits : [],
    introduction: String(row.introduction ?? ''),
    conclusion: String(row.conclusion ?? ''),
    viralScore: Number(row.viral_score ?? 88),
    isFavorite: Boolean(row.is_favorite),
    rawPayload: (row.raw_payload as Record<string, unknown>) ?? {},
    createdAt: new Date(row.created_at).toISOString(),
    updatedAt: new Date(row.updated_at).toISOString(),
  };
}

function mapVideoProject(row: Record<string, any>): VideoProjectRecord {
  return {
    id: String(row.id),
    userUid: String(row.user_uid),
    title: String(row.title),
    prompt: String(row.prompt),
    engine: String(row.engine),
    style: String(row.style),
    aspectRatio: String(row.aspect_ratio),
    resolution: String(row.resolution),
    durationSeconds: Number(row.duration_seconds),
    cameraMotion: row.camera_motion ? String(row.camera_motion) : null,
    musicTrack: row.music_track ? String(row.music_track) : null,
    voiceoverVoice: row.voiceover_voice ? String(row.voiceover_voice) : null,
    scenes: Array.isArray(row.scenes) ? row.scenes : [],
    tags: Array.isArray(row.tags) ? row.tags : [],
    viralScore: Number(row.viral_score ?? 90),
    status: String(row.status ?? 'COMPLETED'),
    outputVideoUrl: row.output_video_url ? String(row.output_video_url) : null,
    externalTaskId: row.external_task_id ? String(row.external_task_id) : null,
    createdAt: new Date(row.created_at).toISOString(),
    updatedAt: new Date(row.updated_at).toISOString(),
  };
}

function mapDirectorProject(row: Record<string, any>): VideoDirectorProjectRecord {
  return {
    id: String(row.id),
    userUid: String(row.user_uid),
    title: String(row.title),
    workflowType: String(row.workflow_type),
    ideaOrScript: String(row.idea_or_script),
    productDetails: String(row.product_details ?? ''),
    targetAudience: String(row.target_audience ?? ''),
    tone: String(row.tone ?? 'Viral'),
    aspectRatio: String(row.aspect_ratio ?? '9:16'),
    sceneCount: Number(row.scene_count ?? 5),
    storyboardScenes: Array.isArray(row.storyboard_scenes) ? row.storyboard_scenes : [],
    productionNotes: String(row.production_notes ?? ''),
    approved: Boolean(row.approved),
    status: String(row.status ?? 'DRAFT'),
    createdAt: new Date(row.created_at).toISOString(),
    updatedAt: new Date(row.updated_at).toISOString(),
  };
}

function mapScriptOrPrompt(row: Record<string, any>): ScriptOrPromptRecord {
  return {
    id: String(row.id),
    userUid: String(row.user_uid),
    videoProjectId: row.video_project_id ? String(row.video_project_id) : null,
    directorProjectId: row.director_project_id ? String(row.director_project_id) : null,
    kind: row.kind as ScriptOrPromptRecord['kind'],
    title: String(row.title),
    platform: String(row.platform ?? 'TikTok'),
    durationSeconds: row.duration_seconds !== null ? Number(row.duration_seconds) : null,
    promptText: String(row.prompt_text),
    scriptBody: String(row.script_body ?? ''),
    scenes: Array.isArray(row.scenes) ? row.scenes : [],
    cameraDirections: Array.isArray(row.camera_directions) ? row.camera_directions : [],
    voiceoverText: String(row.voiceover_text ?? ''),
    audioCues: String(row.audio_cues ?? ''),
    createdAt: new Date(row.created_at).toISOString(),
    updatedAt: new Date(row.updated_at).toISOString(),
  };
}

function mapAffiliate(row: Record<string, any>): AffiliateContentRecord {
  return {
    id: String(row.id),
    userUid: String(row.user_uid),
    title: String(row.title),
    productUrl: String(row.product_url),
    affiliateTag: String(row.affiliate_tag ?? ''),
    trackedUrl: String(row.tracked_url ?? ''),
    productDescription: String(row.product_description ?? ''),
    salesCopy: String(row.sales_copy ?? ''),
    tiktokScript: String(row.tiktok_script ?? ''),
    facebookPost: String(row.facebook_post ?? ''),
    instagramCaption: String(row.instagram_caption ?? ''),
    youtubeDescription: String(row.youtube_description ?? ''),
    seoKeywords: Array.isArray(row.seo_keywords) ? row.seo_keywords : [],
    clicks: Number(row.clicks ?? 0),
    verifiedConversions: Number(row.verified_conversions ?? 0),
    verifiedCommissionUsd: Number(row.verified_commission_usd ?? 0),
    createdAt: new Date(row.created_at).toISOString(),
    updatedAt: new Date(row.updated_at).toISOString(),
  };
}

function mapTransaction(row: Record<string, any>): PaymentTransactionRecord {
  return {
    id: String(row.id),
    userUid: String(row.user_uid),
    orderId: row.order_id ? String(row.order_id) : null,
    purchaseTokenHash: row.purchase_token_hash ? String(row.purchase_token_hash) : null,
    productId: String(row.product_id),
    productType: String(row.product_type),
    billingCycle: String(row.billing_cycle),
    amountUsd: Number(row.amount_usd ?? 0),
    currencyCode: String(row.currency_code ?? 'USD'),
    creditsGranted: Number(row.credits_granted ?? 0),
    planGranted: String(row.plan_granted ?? 'FREE'),
    verificationStatus: String(row.verification_status ?? 'VERIFIED'),
    verifiedAt: new Date(row.verified_at).toISOString(),
    createdAt: new Date(row.created_at).toISOString(),
  };
}

export class PostgresAppStore implements AppDatabaseStore {
  private readonly pool: Pool;

  constructor(pool: Pool) {
    this.pool = pool;
  }

  private async ensureUserExistsAndUsage(
    uid: string,
    email?: string | null,
    displayName?: string | null
  ): Promise<{
    user: UserRecord;
    subscription: UserSubscriptionRecord;
    dailyUsage: DailyUsageRecord;
  }> {
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');

      const uRes = await client.query(
        `INSERT INTO users (uid, email, display_name)
         VALUES ($1, $2, $3)
         ON CONFLICT (uid) DO UPDATE SET
           email = COALESCE(EXCLUDED.email, users.email),
           updated_at = NOW()
         RETURNING *`,
        [uid, email ?? null, displayName ?? 'Creator']
      );
      const user = mapUser(uRes.rows[0]!);

      const sRes = await client.query(
        `INSERT INTO user_subscriptions (user_uid, plan_code, billing_cycle, status)
         VALUES ($1, 'FREE', 'NONE', 'ACTIVE')
         ON CONFLICT (user_uid) DO UPDATE SET updated_at = NOW()
         RETURNING *`,
        [uid]
      );
      const subscription = mapSubscription(sRes.rows[0]!);

      const planRes = await client.query(
        'SELECT daily_ai_limit, daily_video_limit FROM subscription_plans WHERE plan_code = $1 LIMIT 1',
        [subscription.planCode]
      );
      const dailyAiLimit = Number(planRes.rows[0]?.daily_ai_limit ?? 10);
      const dailyVideoLimit = Number(planRes.rows[0]?.daily_video_limit ?? 2);

      const usageRes = await client.query(
        `INSERT INTO user_daily_usage (user_uid, usage_date)
         VALUES ($1, CURRENT_DATE)
         ON CONFLICT (user_uid, usage_date) DO UPDATE SET updated_at = NOW()
         RETURNING *`,
        [uid]
      );
      const rowUsage = usageRes.rows[0]!;

      await client.query('COMMIT');
      return {
        user,
        subscription,
        dailyUsage: {
          userUid: uid,
          usageDate: new Date(rowUsage.usage_date).toISOString().slice(0, 10),
          aiRequestsUsed: Number(rowUsage.ai_requests_used ?? 0),
          videoRequestsUsed: Number(rowUsage.video_requests_used ?? 0),
          creditsSpent: Number(rowUsage.credits_spent ?? 0),
          rewardedAdsWatched: Number(rowUsage.rewarded_ads_watched ?? 0),
          dailyAiLimit,
          dailyVideoLimit,
          availableCredits: user.availableCredits,
          planTier: subscription.planCode,
        },
      };
    } catch (error) {
      await client.query('ROLLBACK');
      throw error;
    } finally {
      client.release();
    }
  }

  public async syncUserAndAuthRecord(input: SyncUserInput) {
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');
      const role = input.isAdmin ? 'ADMIN' : 'USER';
      const uRes = await client.query(
        `INSERT INTO users (
           uid, email, display_name, photo_url, auth_provider,
           creator_niche, role, is_email_verified, is_guest
         ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9)
         ON CONFLICT (uid) DO UPDATE SET
           email = COALESCE(EXCLUDED.email, users.email),
           display_name = CASE WHEN EXCLUDED.display_name <> '' THEN EXCLUDED.display_name ELSE users.display_name END,
           photo_url = COALESCE(EXCLUDED.photo_url, users.photo_url),
           auth_provider = EXCLUDED.auth_provider,
           role = CASE WHEN EXCLUDED.role = 'ADMIN' THEN 'ADMIN' ELSE users.role END,
           is_email_verified = EXCLUDED.is_email_verified,
           is_guest = EXCLUDED.is_guest,
           updated_at = NOW()
         RETURNING *`,
        [
          input.uid,
          input.email ?? null,
          input.displayName?.trim() || 'Creator',
          input.photoUrl ?? null,
          input.authProvider ?? 'firebase',
          input.creatorNiche?.trim() || 'Viral Content Creator',
          role,
          Boolean(input.isEmailVerified),
          Boolean(input.isGuest),
        ]
      );

      await client.query(
        `INSERT INTO user_auth_records (
           user_uid, provider_id, provider_uid, firebase_project_id, app_version
         ) VALUES ($1,$2,$3,$4,$5)`,
        [
          input.uid,
          input.authProvider ?? 'firebase',
          input.providerUid ?? input.uid,
          input.firebaseProjectId ?? 'project-72348341-7835-4323-a34',
          input.appVersion ?? null,
        ]
      );

      const sRes = await client.query(
        `INSERT INTO user_subscriptions (user_uid, plan_code, billing_cycle, status)
         VALUES ($1, 'FREE', 'NONE', 'ACTIVE')
         ON CONFLICT (user_uid) DO UPDATE SET updated_at = NOW()
         RETURNING *`,
        [input.uid]
      );

      const sub = mapSubscription(sRes.rows[0]!);
      const planRes = await client.query(
        'SELECT daily_ai_limit, daily_video_limit FROM subscription_plans WHERE plan_code = $1 LIMIT 1',
        [sub.planCode]
      );

      const usageRes = await client.query(
        `INSERT INTO user_daily_usage (user_uid, usage_date)
         VALUES ($1, CURRENT_DATE)
         ON CONFLICT (user_uid, usage_date) DO UPDATE SET updated_at = NOW()
         RETURNING *`,
        [input.uid]
      );

      await client.query('COMMIT');
      const user = mapUser(uRes.rows[0]!);
      const uRow = usageRes.rows[0]!;
      return {
        user,
        subscription: sub,
        dailyUsage: {
          userUid: input.uid,
          usageDate: new Date(uRow.usage_date).toISOString().slice(0, 10),
          aiRequestsUsed: Number(uRow.ai_requests_used ?? 0),
          videoRequestsUsed: Number(uRow.video_requests_used ?? 0),
          creditsSpent: Number(uRow.credits_spent ?? 0),
          rewardedAdsWatched: Number(uRow.rewarded_ads_watched ?? 0),
          dailyAiLimit: Number(planRes.rows[0]?.daily_ai_limit ?? 10),
          dailyVideoLimit: Number(planRes.rows[0]?.daily_video_limit ?? 2),
          availableCredits: user.availableCredits,
          planTier: sub.planCode,
        },
      };
    } catch (error) {
      await client.query('ROLLBACK');
      throw error;
    } finally {
      client.release();
    }
  }

  public async getUserState(uid: string) {
    const ensured = await this.ensureUserExistsAndUsage(uid);
    const txRes = await this.pool.query(
      'SELECT * FROM payment_transactions WHERE user_uid = $1 ORDER BY created_at DESC LIMIT 20',
      [uid]
    );
    return {
      ...ensured,
      recentTransactions: txRes.rows.map(mapTransaction),
    };
  }

  public async updateUserProfile(
    uid: string,
    patch: { displayName?: string; creatorNiche?: string }
  ): Promise<UserRecord | null> {
    await this.ensureUserExistsAndUsage(uid);
    const res = await this.pool.query(
      `UPDATE users SET
         display_name = COALESCE($2, display_name),
         creator_niche = COALESCE($3, creator_niche),
         updated_at = NOW()
       WHERE uid = $1
       RETURNING *`,
      [uid, patch.displayName ?? null, patch.creatorNiche ?? null]
    );
    return res.rows[0] ? mapUser(res.rows[0]) : null;
  }

  public async consumeQuotaAndLogActivity(input: ConsumeQuotaInput): Promise<ConsumeQuotaResult> {
    const cost = Math.max(0, input.creditCost);
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');

      await client.query(
        `INSERT INTO users (uid) VALUES ($1) ON CONFLICT (uid) DO NOTHING`,
        [input.userUid]
      );
      await client.query(
        `INSERT INTO user_subscriptions (user_uid, plan_code, billing_cycle, status)
         VALUES ($1, 'FREE', 'NONE', 'ACTIVE')
         ON CONFLICT (user_uid) DO NOTHING`,
        [input.userUid]
      );
      await client.query(
        `INSERT INTO user_daily_usage (user_uid, usage_date)
         VALUES ($1, CURRENT_DATE)
         ON CONFLICT (user_uid, usage_date) DO NOTHING`,
        [input.userUid]
      );

      const userRes = await client.query('SELECT * FROM users WHERE uid = $1 FOR UPDATE', [
        input.userUid,
      ]);
      const subRes = await client.query(
        `SELECT us.plan_code, sp.daily_ai_limit, sp.daily_video_limit
         FROM user_subscriptions us
         JOIN subscription_plans sp ON sp.plan_code = us.plan_code
         WHERE us.user_uid = $1`,
        [input.userUid]
      );
      const usageRes = await client.query(
        'SELECT * FROM user_daily_usage WHERE user_uid = $1 AND usage_date = CURRENT_DATE FOR UPDATE',
        [input.userUid]
      );

      const userRow = userRes.rows[0]!;
      const planCode = String(subRes.rows[0]?.plan_code ?? 'FREE');
      const dailyAiLimit = Number(subRes.rows[0]?.daily_ai_limit ?? 10);
      const dailyVideoLimit = Number(subRes.rows[0]?.daily_video_limit ?? 2);
      const usageRow = usageRes.rows[0]!;

      const aiUsed = Number(usageRow.ai_requests_used ?? 0);
      const videoUsed = Number(usageRow.video_requests_used ?? 0);
      const availableCredits = Number(userRow.available_credits ?? 0);

      if (input.isVideo && videoUsed >= dailyVideoLimit) {
        await client.query('COMMIT');
        return {
          allowed: false,
          reason: `Daily video generation limit (${dailyVideoLimit}) reached for plan ${planCode}.`,
          usage: {
            userUid: input.userUid,
            usageDate: new Date(usageRow.usage_date).toISOString().slice(0, 10),
            aiRequestsUsed: aiUsed,
            videoRequestsUsed: videoUsed,
            creditsSpent: Number(usageRow.credits_spent ?? 0),
            rewardedAdsWatched: Number(usageRow.rewarded_ads_watched ?? 0),
            dailyAiLimit,
            dailyVideoLimit,
            availableCredits,
            planTier: planCode,
          },
        };
      }

      if (aiUsed >= dailyAiLimit && availableCredits < cost) {
        await client.query('COMMIT');
        return {
          allowed: false,
          reason: `Daily limit (${dailyAiLimit}) and available credits exhausted.`,
          usage: {
            userUid: input.userUid,
            usageDate: new Date(usageRow.usage_date).toISOString().slice(0, 10),
            aiRequestsUsed: aiUsed,
            videoRequestsUsed: videoUsed,
            creditsSpent: Number(usageRow.credits_spent ?? 0),
            rewardedAdsWatched: Number(usageRow.rewarded_ads_watched ?? 0),
            dailyAiLimit,
            dailyVideoLimit,
            availableCredits,
            planTier: planCode,
          },
        };
      }

      if (availableCredits < cost) {
        await client.query('COMMIT');
        return {
          allowed: false,
          reason: 'Insufficient AI credits.',
          usage: {
            userUid: input.userUid,
            usageDate: new Date(usageRow.usage_date).toISOString().slice(0, 10),
            aiRequestsUsed: aiUsed,
            videoRequestsUsed: videoUsed,
            creditsSpent: Number(usageRow.credits_spent ?? 0),
            rewardedAdsWatched: Number(usageRow.rewarded_ads_watched ?? 0),
            dailyAiLimit,
            dailyVideoLimit,
            availableCredits,
            planTier: planCode,
          },
        };
      }

      const updatedUserRes = await client.query(
        `UPDATE users SET
           available_credits = GREATEST(0, available_credits - $2),
           ai_credits = GREATEST(0, ai_credits - $2),
           total_generations = total_generations + 1,
           updated_at = NOW()
         WHERE uid = $1
         RETURNING *`,
        [input.userUid, cost]
      );

      const updatedUsageRes = await client.query(
        `UPDATE user_daily_usage SET
           ai_requests_used = ai_requests_used + 1,
           video_requests_used = video_requests_used + $2,
           credits_spent = credits_spent + $3,
           updated_at = NOW()
         WHERE user_uid = $1 AND usage_date = CURRENT_DATE
         RETURNING *`,
        [input.userUid, input.isVideo ? 1 : 0, cost]
      );

      await client.query(
        `INSERT INTO user_activity_logs (user_uid, activity_type, feature_name, credit_delta, metadata)
         VALUES ($1, 'AI_GENERATION', $2, $3, $4::jsonb)`,
        [
          input.userUid,
          input.featureType,
          -cost,
          JSON.stringify(input.metadata ?? {}),
        ]
      );

      await client.query('COMMIT');
      const u2 = updatedUsageRes.rows[0]!;
      return {
        allowed: true,
        reason: 'OK',
        usage: {
          userUid: input.userUid,
          usageDate: new Date(u2.usage_date).toISOString().slice(0, 10),
          aiRequestsUsed: Number(u2.ai_requests_used ?? 0),
          videoRequestsUsed: Number(u2.video_requests_used ?? 0),
          creditsSpent: Number(u2.credits_spent ?? 0),
          rewardedAdsWatched: Number(u2.rewarded_ads_watched ?? 0),
          dailyAiLimit,
          dailyVideoLimit,
          availableCredits: Number(updatedUserRes.rows[0]!.available_credits ?? 0),
          planTier: planCode,
        },
      };
    } catch (error) {
      await client.query('ROLLBACK');
      throw error;
    } finally {
      client.release();
    }
  }

  public async recordGenerationHistory(entry: {
    userUid: string;
    contentId?: string | null;
    featureType: string;
    modelName: string;
    promptText: string;
    platform?: string | null;
    tone?: string | null;
    creditsCharged: number;
    status: string;
    errorMessage?: string | null;
    latencyMs?: number | null;
  }): Promise<GenerationHistoryRecord> {
    await this.ensureUserExistsAndUsage(entry.userUid);
    const res = await this.pool.query(
      `INSERT INTO content_generation_history (
         user_uid, content_id, feature_type, model_name, prompt_text,
         platform, tone, credits_charged, status, error_message, latency_ms
       ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11)
       RETURNING *`,
      [
        entry.userUid,
        entry.contentId ?? null,
        entry.featureType,
        entry.modelName,
        entry.promptText,
        entry.platform ?? null,
        entry.tone ?? null,
        entry.creditsCharged,
        entry.status,
        entry.errorMessage ?? null,
        entry.latencyMs ?? null,
      ]
    );
    const row = res.rows[0]!;
    return {
      id: String(row.id),
      userUid: String(row.user_uid),
      contentId: row.content_id ? String(row.content_id) : null,
      featureType: String(row.feature_type),
      modelName: String(row.model_name),
      promptText: String(row.prompt_text),
      platform: row.platform ? String(row.platform) : null,
      tone: row.tone ? String(row.tone) : null,
      creditsCharged: Number(row.credits_charged ?? 0),
      status: String(row.status),
      errorMessage: row.error_message ? String(row.error_message) : null,
      latencyMs: row.latency_ms !== null ? Number(row.latency_ms) : null,
      createdAt: new Date(row.created_at).toISOString(),
    };
  }

  public async listGenerationHistory(uid: string, limit = 30): Promise<GenerationHistoryRecord[]> {
    const safeLimit = Math.max(1, Math.min(100, limit));
    const res = await this.pool.query(
      'SELECT * FROM content_generation_history WHERE user_uid = $1 ORDER BY created_at DESC LIMIT $2',
      [uid, safeLimit]
    );
    return res.rows.map((row) => ({
      id: String(row.id),
      userUid: String(row.user_uid),
      contentId: row.content_id ? String(row.content_id) : null,
      featureType: String(row.feature_type),
      modelName: String(row.model_name),
      promptText: String(row.prompt_text),
      platform: row.platform ? String(row.platform) : null,
      tone: row.tone ? String(row.tone) : null,
      creditsCharged: Number(row.credits_charged ?? 0),
      status: String(row.status),
      errorMessage: row.error_message ? String(row.error_message) : null,
      latencyMs: row.latency_ms !== null ? Number(row.latency_ms) : null,
      createdAt: new Date(row.created_at).toISOString(),
    }));
  }

  public async saveGeneratedContent(
    uid: string,
    input: Omit<GeneratedContentRecord, 'id' | 'userUid' | 'createdAt' | 'updatedAt'>
  ): Promise<GeneratedContentRecord> {
    await this.ensureUserExistsAndUsage(uid);
    const res = await this.pool.query(
      `INSERT INTO ai_generated_content (
         user_uid, title, content_type, platform, topic_or_url, tone,
         hooks, captions_and_body, cta, hashtags, seo_keywords, benefits,
         introduction, conclusion, viral_score, is_favorite, raw_payload
       ) VALUES ($1,$2,$3,$4,$5,$6,$7::jsonb,$8,$9,$10::jsonb,$11::jsonb,$12::jsonb,$13,$14,$15,$16,$17::jsonb)
       RETURNING *`,
      [
        uid,
        input.title,
        input.contentType,
        input.platform,
        input.topicOrUrl,
        input.tone,
        JSON.stringify(input.hooks),
        input.captionsAndBody,
        input.cta,
        JSON.stringify(input.hashtags),
        JSON.stringify(input.seoKeywords),
        JSON.stringify(input.benefits),
        input.introduction,
        input.conclusion,
        input.viralScore,
        input.isFavorite,
        JSON.stringify(input.rawPayload ?? {}),
      ]
    );
    return mapGeneratedContent(res.rows[0]!);
  }

  public async listGeneratedContent(uid: string, limit = 50): Promise<GeneratedContentRecord[]> {
    const safeLimit = Math.max(1, Math.min(100, limit));
    const res = await this.pool.query(
      'SELECT * FROM ai_generated_content WHERE user_uid = $1 ORDER BY created_at DESC LIMIT $2',
      [uid, safeLimit]
    );
    return res.rows.map(mapGeneratedContent);
  }

  public async toggleContentFavorite(
    uid: string,
    contentId: string,
    isFavorite: boolean
  ): Promise<GeneratedContentRecord | null> {
    const res = await this.pool.query(
      `UPDATE ai_generated_content
       SET is_favorite = $3, updated_at = NOW()
       WHERE id = $1 AND user_uid = $2
       RETURNING *`,
      [contentId, uid, isFavorite]
    );
    return res.rows[0] ? mapGeneratedContent(res.rows[0]) : null;
  }

  public async deleteGeneratedContent(uid: string, contentId: string): Promise<boolean> {
    const res = await this.pool.query(
      'DELETE FROM ai_generated_content WHERE id = $1 AND user_uid = $2',
      [contentId, uid]
    );
    return (res.rowCount ?? 0) > 0;
  }

  public async saveVideoProject(
    uid: string,
    input: Omit<VideoProjectRecord, 'id' | 'userUid' | 'createdAt' | 'updatedAt'>
  ): Promise<VideoProjectRecord> {
    await this.ensureUserExistsAndUsage(uid);
    const res = await this.pool.query(
      `INSERT INTO ai_video_projects (
         user_uid, title, prompt, engine, style, aspect_ratio, resolution,
         duration_seconds, camera_motion, music_track, voiceover_voice,
         scenes, tags, viral_score, status, output_video_url, external_task_id
       ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12::jsonb,$13::jsonb,$14,$15,$16,$17)
       RETURNING *`,
      [
        uid,
        input.title,
        input.prompt,
        input.engine,
        input.style,
        input.aspectRatio,
        input.resolution,
        input.durationSeconds,
        input.cameraMotion,
        input.musicTrack,
        input.voiceoverVoice,
        JSON.stringify(input.scenes),
        JSON.stringify(input.tags),
        input.viralScore,
        input.status,
        input.outputVideoUrl,
        input.externalTaskId,
      ]
    );
    return mapVideoProject(res.rows[0]!);
  }

  public async listVideoProjects(uid: string, limit = 30): Promise<VideoProjectRecord[]> {
    const safeLimit = Math.max(1, Math.min(100, limit));
    const res = await this.pool.query(
      'SELECT * FROM ai_video_projects WHERE user_uid = $1 ORDER BY created_at DESC LIMIT $2',
      [uid, safeLimit]
    );
    return res.rows.map(mapVideoProject);
  }

  public async deleteVideoProject(uid: string, projectId: string): Promise<boolean> {
    const res = await this.pool.query(
      'DELETE FROM ai_video_projects WHERE id = $1 AND user_uid = $2',
      [projectId, uid]
    );
    return (res.rowCount ?? 0) > 0;
  }

  public async saveDirectorProject(
    uid: string,
    input: Omit<VideoDirectorProjectRecord, 'id' | 'userUid' | 'createdAt' | 'updatedAt'>
  ): Promise<VideoDirectorProjectRecord> {
    await this.ensureUserExistsAndUsage(uid);
    const res = await this.pool.query(
      `INSERT INTO ai_video_director_projects (
         user_uid, title, workflow_type, idea_or_script, product_details,
         target_audience, tone, aspect_ratio, scene_count,
         storyboard_scenes, production_notes, approved, status
       ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10::jsonb,$11,$12,$13)
       RETURNING *`,
      [
        uid,
        input.title,
        input.workflowType,
        input.ideaOrScript,
        input.productDetails,
        input.targetAudience,
        input.tone,
        input.aspectRatio,
        input.sceneCount,
        JSON.stringify(input.storyboardScenes),
        input.productionNotes,
        input.approved,
        input.status,
      ]
    );
    return mapDirectorProject(res.rows[0]!);
  }

  public async listDirectorProjects(uid: string, limit = 30): Promise<VideoDirectorProjectRecord[]> {
    const safeLimit = Math.max(1, Math.min(100, limit));
    const res = await this.pool.query(
      'SELECT * FROM ai_video_director_projects WHERE user_uid = $1 ORDER BY created_at DESC LIMIT $2',
      [uid, safeLimit]
    );
    return res.rows.map(mapDirectorProject);
  }

  public async approveDirectorProject(
    uid: string,
    projectId: string
  ): Promise<VideoDirectorProjectRecord | null> {
    const res = await this.pool.query(
      `UPDATE ai_video_director_projects
       SET approved = TRUE, status = 'APPROVED', updated_at = NOW()
       WHERE id = $1 AND user_uid = $2
       RETURNING *`,
      [projectId, uid]
    );
    return res.rows[0] ? mapDirectorProject(res.rows[0]) : null;
  }

  public async saveScriptOrPrompt(
    uid: string,
    input: Omit<ScriptOrPromptRecord, 'id' | 'userUid' | 'createdAt' | 'updatedAt'>
  ): Promise<ScriptOrPromptRecord> {
    await this.ensureUserExistsAndUsage(uid);
    const res = await this.pool.query(
      `INSERT INTO video_scripts_and_prompts (
         user_uid, video_project_id, director_project_id, kind, title,
         platform, duration_seconds, prompt_text, script_body,
         scenes, camera_directions, voiceover_text, audio_cues
       ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10::jsonb,$11::jsonb,$12,$13)
       RETURNING *`,
      [
        uid,
        input.videoProjectId,
        input.directorProjectId,
        input.kind,
        input.title,
        input.platform,
        input.durationSeconds,
        input.promptText,
        input.scriptBody,
        JSON.stringify(input.scenes),
        JSON.stringify(input.cameraDirections),
        input.voiceoverText,
        input.audioCues,
      ]
    );
    return mapScriptOrPrompt(res.rows[0]!);
  }

  public async listScriptsAndPrompts(
    uid: string,
    kind?: string,
    limit = 30
  ): Promise<ScriptOrPromptRecord[]> {
    const safeLimit = Math.max(1, Math.min(100, limit));
    if (kind) {
      const res = await this.pool.query(
        'SELECT * FROM video_scripts_and_prompts WHERE user_uid = $1 AND kind = $2 ORDER BY created_at DESC LIMIT $3',
        [uid, kind, safeLimit]
      );
      return res.rows.map(mapScriptOrPrompt);
    }
    const res = await this.pool.query(
      'SELECT * FROM video_scripts_and_prompts WHERE user_uid = $1 ORDER BY created_at DESC LIMIT $2',
      [uid, safeLimit]
    );
    return res.rows.map(mapScriptOrPrompt);
  }

  public async saveAffiliateContent(
    uid: string,
    input: Omit<
      AffiliateContentRecord,
      'id' | 'userUid' | 'clicks' | 'verifiedConversions' | 'verifiedCommissionUsd' | 'createdAt' | 'updatedAt'
    >
  ): Promise<AffiliateContentRecord> {
    await this.ensureUserExistsAndUsage(uid);
    const res = await this.pool.query(
      `INSERT INTO affiliate_marketing_content (
         user_uid, title, product_url, affiliate_tag, tracked_url,
         product_description, sales_copy, tiktok_script, facebook_post,
         instagram_caption, youtube_description, seo_keywords
       ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12::jsonb)
       RETURNING *`,
      [
        uid,
        input.title,
        input.productUrl,
        input.affiliateTag,
        input.trackedUrl,
        input.productDescription,
        input.salesCopy,
        input.tiktokScript,
        input.facebookPost,
        input.instagramCaption,
        input.youtubeDescription,
        JSON.stringify(input.seoKeywords),
      ]
    );
    return mapAffiliate(res.rows[0]!);
  }

  public async listAffiliateContent(uid: string, limit = 30): Promise<AffiliateContentRecord[]> {
    const safeLimit = Math.max(1, Math.min(100, limit));
    const res = await this.pool.query(
      'SELECT * FROM affiliate_marketing_content WHERE user_uid = $1 ORDER BY created_at DESC LIMIT $2',
      [uid, safeLimit]
    );
    return res.rows.map(mapAffiliate);
  }

  public async incrementAffiliateClick(
    uid: string,
    affiliateId: string
  ): Promise<AffiliateContentRecord | null> {
    const res = await this.pool.query(
      `UPDATE affiliate_marketing_content
       SET clicks = clicks + 1, updated_at = NOW()
       WHERE id = $1 AND user_uid = $2
       RETURNING *`,
      [affiliateId, uid]
    );
    return res.rows[0] ? mapAffiliate(res.rows[0]) : null;
  }

  public async listSubscriptionPlans(): Promise<SubscriptionPlanRecord[]> {
    const res = await this.pool.query(
      'SELECT * FROM subscription_plans WHERE is_active = TRUE ORDER BY price_usd ASC'
    );
    return res.rows.map((row) => ({
      planCode: String(row.plan_code),
      displayName: String(row.display_name),
      productId: row.product_id ? String(row.product_id) : null,
      billingCycle: String(row.billing_cycle),
      priceUsd: Number(row.price_usd),
      dailyAiLimit: Number(row.daily_ai_limit),
      dailyVideoLimit: Number(row.daily_video_limit),
      monthlyCredits: Number(row.monthly_credits),
      adsReduced: Boolean(row.ads_reduced),
      adsRemoved: Boolean(row.ads_removed),
      priorityProcessing: Boolean(row.priority_processing),
      features: Array.isArray(row.features) ? row.features : [],
      isActive: Boolean(row.is_active),
    }));
  }

  public async recordVerifiedPurchase(input: {
    userUid: string;
    orderId?: string | null;
    purchaseTokenHash: string;
    productId: string;
    productType: string;
    billingCycle: string;
    amountUsd: number;
    currencyCode: string;
    planCode: string;
    creditsGranted: number;
    providerPayload?: Record<string, unknown>;
  }) {
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');
      await client.query('INSERT INTO users (uid) VALUES ($1) ON CONFLICT (uid) DO NOTHING', [
        input.userUid,
      ]);

      const existingTx = await client.query(
        'SELECT * FROM payment_transactions WHERE purchase_token_hash = $1 LIMIT 1',
        [input.purchaseTokenHash]
      );
      if (existingTx.rows[0]) {
        const uRes = await client.query('SELECT * FROM users WHERE uid = $1', [input.userUid]);
        const sRes = await client.query(
          'SELECT * FROM user_subscriptions WHERE user_uid = $1',
          [input.userUid]
        );
        await client.query('COMMIT');
        return {
          duplicate: true,
          transaction: mapTransaction(existingTx.rows[0]),
          user: mapUser(uRes.rows[0]!),
          subscription: mapSubscription(sRes.rows[0]!),
        };
      }

      const txRes = await client.query(
        `INSERT INTO payment_transactions (
           user_uid, order_id, purchase_token_hash, product_id, product_type,
           billing_cycle, amount_usd, currency_code, credits_granted,
           plan_granted, verification_status, provider_payload
         ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,'VERIFIED',$11::jsonb)
         RETURNING *`,
        [
          input.userUid,
          input.orderId ?? null,
          input.purchaseTokenHash,
          input.productId,
          input.productType,
          input.billingCycle,
          input.amountUsd,
          input.currencyCode,
          input.creditsGranted,
          input.planCode,
          JSON.stringify(input.providerPayload ?? {}),
        ]
      );

      const userRes = await client.query(
        `UPDATE users SET
           plan_tier = $2,
           available_credits = available_credits + $3,
           ai_credits = ai_credits + $3,
           purchased_credits = purchased_credits + $3,
           updated_at = NOW()
         WHERE uid = $1
         RETURNING *`,
        [input.userUid, input.planCode, input.creditsGranted]
      );

      const periodDays = input.billingCycle === 'ANNUAL' ? 365 : 30;
      const subRes = await client.query(
        `INSERT INTO user_subscriptions (
           user_uid, plan_code, product_id, billing_cycle, status,
           auto_renewing, purchase_token_hash, current_period_start,
           current_period_end, last_verified_at, priority_processing
         ) VALUES (
           $1, $2, $3, $4, 'ACTIVE',
           $5, $6, NOW(),
           NOW() + ($7 || ' days')::interval, NOW(), $8
         )
         ON CONFLICT (user_uid) DO UPDATE SET
           plan_code = EXCLUDED.plan_code,
           product_id = EXCLUDED.product_id,
           billing_cycle = EXCLUDED.billing_cycle,
           status = 'ACTIVE',
           auto_renewing = EXCLUDED.auto_renewing,
           purchase_token_hash = EXCLUDED.purchase_token_hash,
           current_period_start = NOW(),
           current_period_end = EXCLUDED.current_period_end,
           last_verified_at = NOW(),
           priority_processing = EXCLUDED.priority_processing,
           updated_at = NOW()
         RETURNING *`,
        [
          input.userUid,
          input.planCode,
          input.productId,
          input.billingCycle,
          input.productType === 'SUBS',
          input.purchaseTokenHash,
          String(periodDays),
          input.planCode !== 'FREE' && input.planCode !== 'BASIC',
        ]
      );

      await client.query('COMMIT');
      return {
        duplicate: false,
        transaction: mapTransaction(txRes.rows[0]!),
        user: mapUser(userRes.rows[0]!),
        subscription: mapSubscription(subRes.rows[0]!),
      };
    } catch (error) {
      await client.query('ROLLBACK');
      throw error;
    } finally {
      client.release();
    }
  }

  public async getApplicationSettings(): Promise<AppSettingRecord[]> {
    const res = await this.pool.query('SELECT * FROM application_settings ORDER BY setting_key ASC');
    return res.rows.map((r) => ({
      settingKey: String(r.setting_key),
      settingValue: (r.setting_value as Record<string, unknown>) ?? {},
      description: String(r.description ?? ''),
      updatedByUid: r.updated_by_uid ? String(r.updated_by_uid) : null,
      updatedAt: new Date(r.updated_at).toISOString(),
    }));
  }

  public async upsertApplicationSetting(
    key: string,
    value: Record<string, unknown>,
    description: string,
    updatedByUid: string
  ): Promise<AppSettingRecord> {
    const res = await this.pool.query(
      `INSERT INTO application_settings (setting_key, setting_value, description, updated_by_uid, updated_at)
       VALUES ($1, $2::jsonb, $3, $4, NOW())
       ON CONFLICT (setting_key) DO UPDATE SET
         setting_value = EXCLUDED.setting_value,
         description = COALESCE(NULLIF(EXCLUDED.description, ''), application_settings.description),
         updated_by_uid = EXCLUDED.updated_by_uid,
         updated_at = NOW()
       RETURNING *`,
      [key, JSON.stringify(value), description, updatedByUid]
    );
    const r = res.rows[0]!;
    return {
      settingKey: String(r.setting_key),
      settingValue: (r.setting_value as Record<string, unknown>) ?? {},
      description: String(r.description ?? ''),
      updatedByUid: r.updated_by_uid ? String(r.updated_by_uid) : null,
      updatedAt: new Date(r.updated_at).toISOString(),
    };
  }

  public async getUserSettings(uid: string): Promise<UserSettingsRecord> {
    await this.ensureUserExistsAndUsage(uid);
    const res = await this.pool.query(
      `INSERT INTO user_settings (user_uid)
       VALUES ($1)
       ON CONFLICT (user_uid) DO UPDATE SET user_uid = EXCLUDED.user_uid
       RETURNING *`,
      [uid]
    );
    const r = res.rows[0]!;
    return {
      userUid: String(r.user_uid),
      defaultPlatform: String(r.default_platform ?? 'TikTok'),
      defaultTone: String(r.default_tone ?? 'Viral'),
      brandKit: (r.brand_kit as Record<string, unknown>) ?? {},
      preferences: (r.preferences as Record<string, unknown>) ?? {},
      updatedAt: new Date(r.updated_at).toISOString(),
    };
  }

  public async upsertUserSettings(
    uid: string,
    patch: {
      defaultPlatform?: string;
      defaultTone?: string;
      brandKit?: Record<string, unknown>;
      preferences?: Record<string, unknown>;
    }
  ): Promise<UserSettingsRecord> {
    const current = await this.getUserSettings(uid);
    const res = await this.pool.query(
      `UPDATE user_settings SET
         default_platform = $2,
         default_tone = $3,
         brand_kit = $4::jsonb,
         preferences = $5::jsonb,
         updated_at = NOW()
       WHERE user_uid = $1
       RETURNING *`,
      [
        uid,
        patch.defaultPlatform ?? current.defaultPlatform,
        patch.defaultTone ?? current.defaultTone,
        JSON.stringify(patch.brandKit ?? current.brandKit),
        JSON.stringify(patch.preferences ?? current.preferences),
      ]
    );
    const r = res.rows[0]!;
    return {
      userUid: String(r.user_uid),
      defaultPlatform: String(r.default_platform ?? 'TikTok'),
      defaultTone: String(r.default_tone ?? 'Viral'),
      brandKit: (r.brand_kit as Record<string, unknown>) ?? {},
      preferences: (r.preferences as Record<string, unknown>) ?? {},
      updatedAt: new Date(r.updated_at).toISOString(),
    };
  }
}
