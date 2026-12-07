import crypto from 'node:crypto';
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

const DEFAULT_PLANS: SubscriptionPlanRecord[] = [
  {
    planCode: 'FREE',
    displayName: 'Free Starter',
    productId: null,
    billingCycle: 'NONE',
    priceUsd: 0,
    dailyAiLimit: 10,
    dailyVideoLimit: 2,
    monthlyCredits: 100,
    adsReduced: false,
    adsRemoved: false,
    priorityProcessing: false,
    features: ['10 AI generations/day', '2 video director drafts/day'],
    isActive: true,
  },
  {
    planCode: 'PRO',
    displayName: 'Pro Studio',
    productId: 'pro_monthly_sub',
    billingCycle: 'MONTHLY',
    priceUsd: 9.99,
    dailyAiLimit: 250,
    dailyVideoLimit: 30,
    monthlyCredits: 3000,
    adsReduced: true,
    adsRemoved: false,
    priorityProcessing: true,
    features: ['250 AI generations/day', 'AI Video Director & Veo prompts'],
    isActive: true,
  },
  {
    planCode: 'BUSINESS',
    displayName: 'Business Agency',
    productId: 'business_monthly_sub',
    billingCycle: 'MONTHLY',
    priceUsd: 29.99,
    dailyAiLimit: 5000,
    dailyVideoLimit: 200,
    monthlyCredits: 20000,
    adsReduced: true,
    adsRemoved: true,
    priorityProcessing: true,
    features: ['Unlimited team scale', 'Zero ads', 'Priority processing'],
    isActive: true,
  },
];

export class InMemoryAppStore implements AppDatabaseStore {
  private readonly users = new Map<string, UserRecord>();
  private readonly subscriptions = new Map<string, UserSubscriptionRecord>();
  private readonly dailyUsage = new Map<string, DailyUsageRecord>();
  private readonly transactions: PaymentTransactionRecord[] = [];
  private readonly contents: GeneratedContentRecord[] = [];
  private readonly history: GenerationHistoryRecord[] = [];
  private readonly videoProjects: VideoProjectRecord[] = [];
  private readonly directorProjects: VideoDirectorProjectRecord[] = [];
  private readonly scriptsAndPrompts: ScriptOrPromptRecord[] = [];
  private readonly affiliateContents: AffiliateContentRecord[] = [];
  private readonly appSettings = new Map<string, AppSettingRecord>([
    [
      'monetization_defaults',
      {
        settingKey: 'monetization_defaults',
        settingValue: { rewardedAdCreditAmount: 5, freeDailyAiLimit: 10, proDailyAiLimit: 250 },
        description: 'Default daily quota and rewarded credit thresholds',
        updatedByUid: null,
        updatedAt: new Date().toISOString(),
      },
    ],
  ]);
  private readonly userSettings = new Map<string, UserSettingsRecord>();

  private ensureUser(uid: string, email?: string | null, displayName?: string | null) {
    const now = new Date().toISOString();
    let user = this.users.get(uid);
    if (!user) {
      user = {
        uid,
        email: email ?? null,
        displayName: displayName?.trim() || 'Creator',
        photoUrl: null,
        authProvider: 'firebase',
        creatorNiche: 'Viral Content Creator',
        role: 'USER',
        planTier: 'FREE',
        aiCredits: 100,
        availableCredits: 100,
        rewardCredits: 0,
        purchasedCredits: 0,
        totalGenerations: 0,
        isEmailVerified: true,
        isGuest: false,
        createdAt: now,
        updatedAt: now,
      };
      this.users.set(uid, user);
    }

    let sub = this.subscriptions.get(uid);
    if (!sub) {
      sub = {
        id: crypto.randomUUID(),
        userUid: uid,
        planCode: 'FREE',
        productId: null,
        billingCycle: 'NONE',
        status: 'ACTIVE',
        autoRenewing: false,
        purchaseTokenHash: null,
        currentPeriodStart: null,
        currentPeriodEnd: null,
        lastVerifiedAt: null,
        trialActive: false,
        paymentIssue: false,
        priorityProcessing: false,
        lastStatusReason: '',
      };
      this.subscriptions.set(uid, sub);
    }

    const today = now.slice(0, 10);
    const usageKey = `${uid}:${today}`;
    let usage = this.dailyUsage.get(usageKey);
    const plan = DEFAULT_PLANS.find((p) => p.planCode === sub!.planCode) ?? DEFAULT_PLANS[0]!;
    if (!usage) {
      usage = {
        userUid: uid,
        usageDate: today,
        aiRequestsUsed: 0,
        videoRequestsUsed: 0,
        creditsSpent: 0,
        rewardedAdsWatched: 0,
        dailyAiLimit: plan.dailyAiLimit,
        dailyVideoLimit: plan.dailyVideoLimit,
        availableCredits: user.availableCredits,
        planTier: sub.planCode,
      };
      this.dailyUsage.set(usageKey, usage);
    }

    return { user, subscription: sub, dailyUsage: usage };
  }

  public async syncUserAndAuthRecord(input: SyncUserInput) {
    const { user, subscription, dailyUsage } = this.ensureUser(
      input.uid,
      input.email,
      input.displayName
    );
    const updatedUser: UserRecord = {
      ...user,
      email: input.email ?? user.email,
      displayName: input.displayName?.trim() || user.displayName,
      photoUrl: input.photoUrl ?? user.photoUrl,
      authProvider: input.authProvider ?? user.authProvider,
      role: input.isAdmin ? 'ADMIN' : user.role,
      isEmailVerified: input.isEmailVerified ?? user.isEmailVerified,
      isGuest: input.isGuest ?? user.isGuest,
      updatedAt: new Date().toISOString(),
    };
    this.users.set(input.uid, updatedUser);
    return { user: updatedUser, subscription, dailyUsage };
  }

  public async getUserState(uid: string) {
    const ensured = this.ensureUser(uid);
    return {
      ...ensured,
      recentTransactions: this.transactions.filter((t) => t.userUid === uid).slice(0, 20),
    };
  }

  public async updateUserProfile(
    uid: string,
    patch: { displayName?: string; creatorNiche?: string }
  ): Promise<UserRecord | null> {
    const { user } = this.ensureUser(uid);
    const updated: UserRecord = {
      ...user,
      displayName: patch.displayName ?? user.displayName,
      creatorNiche: patch.creatorNiche ?? user.creatorNiche,
      updatedAt: new Date().toISOString(),
    };
    this.users.set(uid, updated);
    return updated;
  }

  public async consumeQuotaAndLogActivity(input: ConsumeQuotaInput): Promise<ConsumeQuotaResult> {
    const cost = Math.max(0, input.creditCost);
    const { user, subscription, dailyUsage } = this.ensureUser(input.userUid);
    if (input.isVideo && dailyUsage.videoRequestsUsed >= dailyUsage.dailyVideoLimit) {
      return {
        allowed: false,
        reason: `Daily video limit (${dailyUsage.dailyVideoLimit}) reached for ${subscription.planCode}.`,
        usage: dailyUsage,
      };
    }
    if (user.availableCredits < cost) {
      return { allowed: false, reason: 'Insufficient AI credits.', usage: dailyUsage };
    }
    user.availableCredits -= cost;
    user.aiCredits = user.availableCredits;
    user.totalGenerations += 1;
    dailyUsage.aiRequestsUsed += 1;
    if (input.isVideo) dailyUsage.videoRequestsUsed += 1;
    dailyUsage.creditsSpent += cost;
    dailyUsage.availableCredits = user.availableCredits;
    return { allowed: true, reason: 'OK', usage: { ...dailyUsage } };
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
    const rec: GenerationHistoryRecord = {
      id: crypto.randomUUID(),
      userUid: entry.userUid,
      contentId: entry.contentId ?? null,
      featureType: entry.featureType,
      modelName: entry.modelName,
      promptText: entry.promptText,
      platform: entry.platform ?? null,
      tone: entry.tone ?? null,
      creditsCharged: entry.creditsCharged,
      status: entry.status,
      errorMessage: entry.errorMessage ?? null,
      latencyMs: entry.latencyMs ?? null,
      createdAt: new Date().toISOString(),
    };
    this.history.unshift(rec);
    return rec;
  }

  public async listGenerationHistory(uid: string, limit = 30) {
    return this.history.filter((h) => h.userUid === uid).slice(0, limit);
  }

  public async saveGeneratedContent(
    uid: string,
    input: Omit<GeneratedContentRecord, 'id' | 'userUid' | 'createdAt' | 'updatedAt'>
  ): Promise<GeneratedContentRecord> {
    const now = new Date().toISOString();
    const rec: GeneratedContentRecord = {
      ...input,
      id: crypto.randomUUID(),
      userUid: uid,
      createdAt: now,
      updatedAt: now,
    };
    this.contents.unshift(rec);
    return rec;
  }

  public async listGeneratedContent(uid: string, limit = 50) {
    return this.contents.filter((c) => c.userUid === uid).slice(0, limit);
  }

  public async toggleContentFavorite(uid: string, contentId: string, isFavorite: boolean) {
    const found = this.contents.find((c) => c.id === contentId && c.userUid === uid);
    if (!found) return null;
    found.isFavorite = isFavorite;
    found.updatedAt = new Date().toISOString();
    return found;
  }

  public async deleteGeneratedContent(uid: string, contentId: string) {
    const idx = this.contents.findIndex((c) => c.id === contentId && c.userUid === uid);
    if (idx === -1) return false;
    this.contents.splice(idx, 1);
    return true;
  }

  public async saveVideoProject(
    uid: string,
    input: Omit<VideoProjectRecord, 'id' | 'userUid' | 'createdAt' | 'updatedAt'>
  ): Promise<VideoProjectRecord> {
    const now = new Date().toISOString();
    const rec: VideoProjectRecord = {
      ...input,
      id: crypto.randomUUID(),
      userUid: uid,
      createdAt: now,
      updatedAt: now,
    };
    this.videoProjects.unshift(rec);
    return rec;
  }

  public async listVideoProjects(uid: string, limit = 30) {
    return this.videoProjects.filter((v) => v.userUid === uid).slice(0, limit);
  }

  public async deleteVideoProject(uid: string, projectId: string) {
    const idx = this.videoProjects.findIndex((v) => v.id === projectId && v.userUid === uid);
    if (idx === -1) return false;
    this.videoProjects.splice(idx, 1);
    return true;
  }

  public async saveDirectorProject(
    uid: string,
    input: Omit<VideoDirectorProjectRecord, 'id' | 'userUid' | 'createdAt' | 'updatedAt'>
  ): Promise<VideoDirectorProjectRecord> {
    const now = new Date().toISOString();
    const rec: VideoDirectorProjectRecord = {
      ...input,
      id: crypto.randomUUID(),
      userUid: uid,
      createdAt: now,
      updatedAt: now,
    };
    this.directorProjects.unshift(rec);
    return rec;
  }

  public async listDirectorProjects(uid: string, limit = 30) {
    return this.directorProjects.filter((d) => d.userUid === uid).slice(0, limit);
  }

  public async approveDirectorProject(uid: string, projectId: string) {
    const found = this.directorProjects.find((d) => d.id === projectId && d.userUid === uid);
    if (!found) return null;
    found.approved = true;
    found.status = 'APPROVED';
    found.updatedAt = new Date().toISOString();
    return found;
  }

  public async saveScriptOrPrompt(
    uid: string,
    input: Omit<ScriptOrPromptRecord, 'id' | 'userUid' | 'createdAt' | 'updatedAt'>
  ): Promise<ScriptOrPromptRecord> {
    const now = new Date().toISOString();
    const rec: ScriptOrPromptRecord = {
      ...input,
      id: crypto.randomUUID(),
      userUid: uid,
      createdAt: now,
      updatedAt: now,
    };
    this.scriptsAndPrompts.unshift(rec);
    return rec;
  }

  public async listScriptsAndPrompts(uid: string, kind?: string, limit = 30) {
    return this.scriptsAndPrompts
      .filter((s) => s.userUid === uid && (!kind || s.kind === kind))
      .slice(0, limit);
  }

  public async saveAffiliateContent(
    uid: string,
    input: Omit<
      AffiliateContentRecord,
      'id' | 'userUid' | 'clicks' | 'verifiedConversions' | 'verifiedCommissionUsd' | 'createdAt' | 'updatedAt'
    >
  ): Promise<AffiliateContentRecord> {
    const now = new Date().toISOString();
    const rec: AffiliateContentRecord = {
      ...input,
      id: crypto.randomUUID(),
      userUid: uid,
      clicks: 0,
      verifiedConversions: 0,
      verifiedCommissionUsd: 0,
      createdAt: now,
      updatedAt: now,
    };
    this.affiliateContents.unshift(rec);
    return rec;
  }

  public async listAffiliateContent(uid: string, limit = 30) {
    return this.affiliateContents.filter((a) => a.userUid === uid).slice(0, limit);
  }

  public async incrementAffiliateClick(uid: string, affiliateId: string) {
    const found = this.affiliateContents.find((a) => a.id === affiliateId && a.userUid === uid);
    if (!found) return null;
    found.clicks += 1;
    found.updatedAt = new Date().toISOString();
    return found;
  }

  public async listSubscriptionPlans() {
    return DEFAULT_PLANS;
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
  }) {
    const { user, subscription } = this.ensureUser(input.userUid);
    const existing = this.transactions.find(
      (t) => t.purchaseTokenHash === input.purchaseTokenHash
    );
    if (existing) {
      return { duplicate: true, transaction: existing, user, subscription };
    }
    const now = new Date().toISOString();
    const tx: PaymentTransactionRecord = {
      id: crypto.randomUUID(),
      userUid: input.userUid,
      orderId: input.orderId ?? null,
      purchaseTokenHash: input.purchaseTokenHash,
      productId: input.productId,
      productType: input.productType,
      billingCycle: input.billingCycle,
      amountUsd: input.amountUsd,
      currencyCode: input.currencyCode,
      creditsGranted: input.creditsGranted,
      planGranted: input.planCode,
      verificationStatus: 'VERIFIED',
      verifiedAt: now,
      createdAt: now,
    };
    this.transactions.unshift(tx);
    user.planTier = input.planCode;
    user.availableCredits += input.creditsGranted;
    user.aiCredits = user.availableCredits;
    user.purchasedCredits += input.creditsGranted;
    subscription.planCode = input.planCode;
    subscription.productId = input.productId;
    subscription.billingCycle = input.billingCycle;
    subscription.status = 'ACTIVE';
    subscription.lastVerifiedAt = now;
    return { duplicate: false, transaction: tx, user, subscription };
  }

  public async getApplicationSettings() {
    return Array.from(this.appSettings.values());
  }

  public async upsertApplicationSetting(
    key: string,
    value: Record<string, unknown>,
    description: string,
    updatedByUid: string
  ): Promise<AppSettingRecord> {
    const rec: AppSettingRecord = {
      settingKey: key,
      settingValue: value,
      description,
      updatedByUid,
      updatedAt: new Date().toISOString(),
    };
    this.appSettings.set(key, rec);
    return rec;
  }

  public async getUserSettings(uid: string): Promise<UserSettingsRecord> {
    this.ensureUser(uid);
    const existing = this.userSettings.get(uid);
    if (existing) return existing;
    const created: UserSettingsRecord = {
      userUid: uid,
      defaultPlatform: 'TikTok',
      defaultTone: 'Viral',
      brandKit: {},
      preferences: {},
      updatedAt: new Date().toISOString(),
    };
    this.userSettings.set(uid, created);
    return created;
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
    const updated: UserSettingsRecord = {
      userUid: uid,
      defaultPlatform: patch.defaultPlatform ?? current.defaultPlatform,
      defaultTone: patch.defaultTone ?? current.defaultTone,
      brandKit: patch.brandKit ?? current.brandKit,
      preferences: patch.preferences ?? current.preferences,
      updatedAt: new Date().toISOString(),
    };
    this.userSettings.set(uid, updated);
    return updated;
  }
}
