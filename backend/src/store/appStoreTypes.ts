export interface UserRecord {
  uid: string;
  email: string | null;
  displayName: string;
  photoUrl: string | null;
  authProvider: string;
  creatorNiche: string;
  role: string;
  planTier: string;
  aiCredits: number;
  availableCredits: number;
  rewardCredits: number;
  purchasedCredits: number;
  totalGenerations: number;
  isEmailVerified: boolean;
  isGuest: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface SubscriptionPlanRecord {
  planCode: string;
  displayName: string;
  productId: string | null;
  billingCycle: string;
  priceUsd: number;
  dailyAiLimit: number;
  dailyVideoLimit: number;
  monthlyCredits: number;
  adsReduced: boolean;
  adsRemoved: boolean;
  priorityProcessing: boolean;
  features: string[];
  isActive: boolean;
}

export interface UserSubscriptionRecord {
  id: string;
  userUid: string;
  planCode: string;
  productId: string | null;
  billingCycle: string;
  status: string;
  autoRenewing: boolean;
  purchaseTokenHash: string | null;
  currentPeriodStart: string | null;
  currentPeriodEnd: string | null;
  lastVerifiedAt: string | null;
  trialActive: boolean;
  paymentIssue: boolean;
  priorityProcessing: boolean;
  lastStatusReason: string;
}

export interface DailyUsageRecord {
  userUid: string;
  usageDate: string;
  aiRequestsUsed: number;
  videoRequestsUsed: number;
  creditsSpent: number;
  rewardedAdsWatched: number;
  dailyAiLimit: number;
  dailyVideoLimit: number;
  availableCredits: number;
  planTier: string;
}

export interface PaymentTransactionRecord {
  id: string;
  userUid: string;
  orderId: string | null;
  purchaseTokenHash: string | null;
  productId: string;
  productType: string;
  billingCycle: string;
  amountUsd: number;
  currencyCode: string;
  creditsGranted: number;
  planGranted: string;
  verificationStatus: string;
  verifiedAt: string;
  createdAt: string;
}

export interface GeneratedContentRecord {
  id: string;
  userUid: string;
  title: string;
  contentType: string;
  platform: string;
  topicOrUrl: string;
  tone: string;
  hooks: string[];
  captionsAndBody: string;
  cta: string;
  hashtags: string[];
  seoKeywords: string[];
  benefits: string[];
  introduction: string;
  conclusion: string;
  viralScore: number;
  isFavorite: boolean;
  rawPayload: Record<string, unknown>;
  createdAt: string;
  updatedAt: string;
}

export interface GenerationHistoryRecord {
  id: string;
  userUid: string;
  contentId: string | null;
  featureType: string;
  modelName: string;
  promptText: string;
  platform: string | null;
  tone: string | null;
  creditsCharged: number;
  status: string;
  errorMessage: string | null;
  latencyMs: number | null;
  createdAt: string;
}

export interface VideoProjectRecord {
  id: string;
  userUid: string;
  title: string;
  prompt: string;
  engine: string;
  style: string;
  aspectRatio: string;
  resolution: string;
  durationSeconds: number;
  cameraMotion: string | null;
  musicTrack: string | null;
  voiceoverVoice: string | null;
  scenes: Array<Record<string, unknown>>;
  tags: string[];
  viralScore: number;
  status: string;
  outputVideoUrl: string | null;
  externalTaskId: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface VideoDirectorProjectRecord {
  id: string;
  userUid: string;
  title: string;
  workflowType: string;
  ideaOrScript: string;
  productDetails: string;
  targetAudience: string;
  tone: string;
  aspectRatio: string;
  sceneCount: number;
  storyboardScenes: Array<Record<string, unknown>>;
  productionNotes: string;
  approved: boolean;
  status: string;
  createdAt: string;
  updatedAt: string;
}

export interface ScriptOrPromptRecord {
  id: string;
  userUid: string;
  videoProjectId: string | null;
  directorProjectId: string | null;
  kind: 'VIDEO_SCRIPT' | 'VIDEO_PROMPT' | 'IMAGE_PROMPT';
  title: string;
  platform: string;
  durationSeconds: number | null;
  promptText: string;
  scriptBody: string;
  scenes: Array<Record<string, unknown>>;
  cameraDirections: string[];
  voiceoverText: string;
  audioCues: string;
  createdAt: string;
  updatedAt: string;
}

export interface AffiliateContentRecord {
  id: string;
  userUid: string;
  title: string;
  productUrl: string;
  affiliateTag: string;
  trackedUrl: string;
  productDescription: string;
  salesCopy: string;
  tiktokScript: string;
  facebookPost: string;
  instagramCaption: string;
  youtubeDescription: string;
  seoKeywords: string[];
  clicks: number;
  verifiedConversions: number;
  verifiedCommissionUsd: number;
  createdAt: string;
  updatedAt: string;
}

export interface AppSettingRecord {
  settingKey: string;
  settingValue: Record<string, unknown>;
  description: string;
  updatedByUid: string | null;
  updatedAt: string;
}

export interface UserSettingsRecord {
  userUid: string;
  defaultPlatform: string;
  defaultTone: string;
  brandKit: Record<string, unknown>;
  preferences: Record<string, unknown>;
  updatedAt: string;
}

export interface SyncUserInput {
  uid: string;
  email?: string | null;
  displayName?: string | null;
  photoUrl?: string | null;
  authProvider?: string;
  providerUid?: string | null;
  firebaseProjectId?: string;
  appVersion?: string | null;
  isEmailVerified?: boolean;
  isGuest?: boolean;
  creatorNiche?: string;
  isAdmin?: boolean;
}

export interface ConsumeQuotaInput {
  userUid: string;
  featureType: string;
  creditCost: number;
  isVideo?: boolean;
  metadata?: Record<string, unknown>;
}

export interface ConsumeQuotaResult {
  allowed: boolean;
  reason: string;
  usage: DailyUsageRecord;
}

export interface AppDatabaseStore {
  syncUserAndAuthRecord(input: SyncUserInput): Promise<{
    user: UserRecord;
    subscription: UserSubscriptionRecord;
    dailyUsage: DailyUsageRecord;
  }>;
  getUserState(uid: string): Promise<{
    user: UserRecord;
    subscription: UserSubscriptionRecord;
    dailyUsage: DailyUsageRecord;
    recentTransactions: PaymentTransactionRecord[];
  } | null>;
  updateUserProfile(
    uid: string,
    patch: { displayName?: string; creatorNiche?: string }
  ): Promise<UserRecord | null>;

  consumeQuotaAndLogActivity(input: ConsumeQuotaInput): Promise<ConsumeQuotaResult>;
  recordGenerationHistory(entry: {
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
  }): Promise<GenerationHistoryRecord>;
  listGenerationHistory(uid: string, limit?: number): Promise<GenerationHistoryRecord[]>;

  saveGeneratedContent(
    uid: string,
    input: Omit<GeneratedContentRecord, 'id' | 'userUid' | 'createdAt' | 'updatedAt'>
  ): Promise<GeneratedContentRecord>;
  listGeneratedContent(uid: string, limit?: number): Promise<GeneratedContentRecord[]>;
  toggleContentFavorite(uid: string, contentId: string, isFavorite: boolean): Promise<GeneratedContentRecord | null>;
  deleteGeneratedContent(uid: string, contentId: string): Promise<boolean>;

  saveVideoProject(
    uid: string,
    input: Omit<VideoProjectRecord, 'id' | 'userUid' | 'createdAt' | 'updatedAt'>
  ): Promise<VideoProjectRecord>;
  listVideoProjects(uid: string, limit?: number): Promise<VideoProjectRecord[]>;
  deleteVideoProject(uid: string, projectId: string): Promise<boolean>;

  saveDirectorProject(
    uid: string,
    input: Omit<VideoDirectorProjectRecord, 'id' | 'userUid' | 'createdAt' | 'updatedAt'>
  ): Promise<VideoDirectorProjectRecord>;
  listDirectorProjects(uid: string, limit?: number): Promise<VideoDirectorProjectRecord[]>;
  approveDirectorProject(uid: string, projectId: string): Promise<VideoDirectorProjectRecord | null>;

  saveScriptOrPrompt(
    uid: string,
    input: Omit<ScriptOrPromptRecord, 'id' | 'userUid' | 'createdAt' | 'updatedAt'>
  ): Promise<ScriptOrPromptRecord>;
  listScriptsAndPrompts(uid: string, kind?: string, limit?: number): Promise<ScriptOrPromptRecord[]>;

  saveAffiliateContent(
    uid: string,
    input: Omit<
      AffiliateContentRecord,
      'id' | 'userUid' | 'clicks' | 'verifiedConversions' | 'verifiedCommissionUsd' | 'createdAt' | 'updatedAt'
    >
  ): Promise<AffiliateContentRecord>;
  listAffiliateContent(uid: string, limit?: number): Promise<AffiliateContentRecord[]>;
  incrementAffiliateClick(uid: string, affiliateId: string): Promise<AffiliateContentRecord | null>;

  listSubscriptionPlans(): Promise<SubscriptionPlanRecord[]>;
  recordVerifiedPurchase(input: {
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
  }): Promise<{
    duplicate: boolean;
    transaction: PaymentTransactionRecord;
    user: UserRecord;
    subscription: UserSubscriptionRecord;
  }>;

  getApplicationSettings(): Promise<AppSettingRecord[]>;
  upsertApplicationSetting(
    key: string,
    value: Record<string, unknown>,
    description: string,
    updatedByUid: string
  ): Promise<AppSettingRecord>;
  getUserSettings(uid: string): Promise<UserSettingsRecord>;
  upsertUserSettings(
    uid: string,
    patch: {
      defaultPlatform?: string;
      defaultTone?: string;
      brandKit?: Record<string, unknown>;
      preferences?: Record<string, unknown>;
    }
  ): Promise<UserSettingsRecord>;
}
