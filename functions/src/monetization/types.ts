import { z } from 'zod';

export type PlanTier = 'FREE' | 'BASIC' | 'STANDARD' | 'PREMIUM' | 'PRO' | 'BUSINESS';
export type BillingCycle = 'NONE' | 'MONTHLY' | 'ANNUAL' | 'LIFETIME';
export type SubscriptionStatus =
  | 'ACTIVE'
  | 'TRIALING'
  | 'GRACE_PERIOD'
  | 'ON_HOLD'
  | 'PAUSED'
  | 'EXPIRED'
  | 'CANCELLED'
  | 'REVOKED'
  | 'PENDING';
export type ReportPeriodType = 'DAILY' | 'WEEKLY' | 'MONTHLY';

export function normalizePlanTierRank(tier: PlanTier | string | undefined): number {
  switch ((tier ?? 'FREE').toUpperCase()) {
    case 'PREMIUM':
    case 'BUSINESS':
      return 3;
    case 'STANDARD':
    case 'PRO':
      return 2;
    case 'BASIC':
      return 1;
    default:
      return 0;
  }
}

export function getUsdMonthlyPriceForTier(tier: PlanTier): number {
  switch (tier) {
    case 'BASIC':
      return 3;
    case 'STANDARD':
    case 'PRO':
      return 5;
    case 'PREMIUM':
    case 'BUSINESS':
      return 10;
    default:
      return 0;
  }
}

export class UmeServiceError extends Error {
  constructor(
    public readonly statusCode: number,
    public readonly code: string,
    message: string
  ) {
    super(message);
    this.name = 'UmeServiceError';
  }
}

export interface UmeAuthContext {
  uid: string;
  email?: string;
  emailVerified?: boolean;
  isCustomAdminClaim?: boolean;
}

export interface UserWallet {
  userId: string;
  availableCredits: number;
  rewardCredits: number;
  purchasedCredits: number;
  lifetimeEarnedCredits: number;
  lifetimeSpentCredits: number;
  updatedAtMs: number;
}

export interface WalletTransaction {
  txId: string;
  userId: string;
  type:
    | 'REWARD_CREDIT'
    | 'PURCHASE_CREDIT'
    | 'USAGE_DEBIT'
    | 'ADMIN_ADJUSTMENT'
    | 'PLAN_BONUS'
    | 'CREDIT_RESERVATION'
    | 'CREDIT_SETTLEMENT'
    | 'CREDIT_REFUND';
  amountDelta: number;
  creditBucket: 'REWARD' | 'PURCHASED' | 'MIXED';
  balanceAfter: number;
  source: string;
  referenceId: string;
  createdAtMs: number;
}

export interface UserSubscription {
  userId: string;
  planTier: PlanTier;
  billingCycle: BillingCycle;
  status: SubscriptionStatus;
  productId: string;
  autoRenewing: boolean;
  currentPeriodEndMs: number;
  lastVerifiedAtMs: number;
  purchaseTokenHash: string;
  priceUsdMonthly?: number;
  trialActive?: boolean;
  paymentIssue?: boolean;
  priorityProcessing?: boolean;
  lastStatusReason?: string;
}

export interface SubscriptionTokenRecord {
  tokenHash: string;
  userId: string;
  productId: string;
  packageName: string;
  purchaseToken: string;
  planTier: PlanTier;
  status: SubscriptionStatus;
  updatedAtMs: number;
}

export interface RewardTransaction {
  rewardId: string;
  userId: string;
  nonce: string;
  ssvTransactionId: string;
  adUnitId: string;
  rewardAmount: number;
  status: 'PENDING' | 'VERIFIED' | 'REJECTED';
  verificationMethod: 'ADMOB_SSV_ECDSA' | 'SIGNED_NONCE_COMPLETION' | 'PENDING';
  createdAtMs: number;
  verifiedAtMs: number;
}

export interface PurchaseTransaction {
  txId: string;
  userId: string;
  productId: string;
  productType: 'INAPP' | 'SUBS';
  billingCycle: BillingCycle;
  orderId: string;
  purchaseTokenHash: string;
  amountUsd: number;
  currencyCode: string;
  creditsGranted: number;
  planGranted: PlanTier | 'NONE';
  verificationStatus: 'VERIFIED_PLAY_API' | 'PENDING_PLAY_API_CREDENTIALS' | 'REFUNDED_REVOKED';
  verifiedAtMs: number;
  createdAtMs: number;
}

export interface AdvertisingEvent {
  eventId: string;
  userId: string;
  adFormat: 'BANNER' | 'INTERSTITIAL' | 'REWARDED' | 'NATIVE' | 'APP_OPEN';
  adUnitId: string;
  eventType: 'IMPRESSION' | 'REWARD_COMPLETED' | 'LOAD_ERROR' | 'CLICK';
  estimatedRevenueUsd: number;
  errorCode: number;
  errorMessage: string;
  createdAtMs: number;
}

export interface AffiliateCampaign {
  campaignId: string;
  userId: string;
  title: string;
  productUrl: string;
  affiliateTag: string;
  trackedUrl: string;
  clicks: number;
  verifiedConversions: number;
  verifiedCommissionUsd: number;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface AffiliateEvent {
  eventId: string;
  campaignId: string;
  userId: string;
  eventType: 'CLICK' | 'VERIFIED_COMMISSION';
  verifiedCommissionUsd: number;
  providerRef: string;
  createdAtMs: number;
}

export interface SubscriptionProductConfig {
  basicMonthlyProductId: string;
  standardMonthlyProductId: string;
  premiumMonthlyProductId: string;
  proMonthlyProductId: string;
  proAnnualProductId: string;
  businessMonthlyProductId: string;
  businessAnnualProductId: string;
}

export interface IapProductConfig {
  credits100ProductId: string;
  proLifetimeProductId: string;
  businessPassProductId: string;
}

export interface VideoStudioCostsConfig {
  textToVideoCredits: number;
  imageToVideoCredits: number;
  scriptToVideoCredits: number;
  productToVideoCredits: number;
  advertisementToVideoCredits: number;
  storyToVideoCredits: number;
  storyboardDirectorCredits: number;
  voiceoverSynthesisCredits: number;
  projectExportCredits: number;
  freeDailyVideoLimit: number;
  proDailyVideoLimit: number;
  businessDailyVideoLimit: number;
}

export const DefaultVideoStudioCosts: VideoStudioCostsConfig = {
  textToVideoCredits: 10,
  imageToVideoCredits: 12,
  scriptToVideoCredits: 12,
  productToVideoCredits: 12,
  advertisementToVideoCredits: 15,
  storyToVideoCredits: 12,
  storyboardDirectorCredits: 3,
  voiceoverSynthesisCredits: 2,
  projectExportCredits: 0,
  freeDailyVideoLimit: 2,
  proDailyVideoLimit: 30,
  businessDailyVideoLimit: 200,
};

export interface MonetizationConfig {
  configId: string;
  monetizationEnabled: boolean;
  adTestModeEnabled: boolean;
  admobAppId: string;
  bannerAdUnitId: string;
  interstitialAdUnitId: string;
  rewardedAdUnitId: string;
  nativeAdUnitId: string;
  interstitialCooldownSeconds: number;
  interstitialEveryNGenerations: number;
  adsReducedForPro: boolean;
  adsRemovedForBusiness: boolean;
  rewardedAdCreditAmount: number;
  dailyRewardedAdCap: number;
  freeDailyAiLimit: number;
  basicDailyAiLimit: number;
  standardDailyAiLimit: number;
  premiumDailyAiLimit: number;
  proDailyAiLimit: number;
  businessDailyAiLimit: number;
  subscriptionProducts: SubscriptionProductConfig;
  iapProducts: IapProductConfig;
  amazonAffiliateTag: string;
  videoStudioCosts: VideoStudioCostsConfig;
  updatedAtMs: number;
  updatedByUid: string;
}

export interface RevenueReport {
  reportId: string;
  periodType: ReportPeriodType;
  periodKey: string;
  estimatedAdMobRevenueUsd: number;
  verifiedSubscriptionRevenueUsd: number;
  verifiedIapRevenueUsd: number;
  verifiedAffiliateCommissionUsd: number;
  adImpressions: number;
  rewardedCompletions: number;
  subscriptionPurchases: number;
  inAppPurchases: number;
  aiCreditsConsumed: number;
  updatedAtMs: number;
}

export interface DailyUsageRecord {
  userId: string;
  dateKey: string;
  generationsUsed: number;
  lastFeatureType: string;
  updatedAtMs: number;
}

export interface AdminUserRecord {
  userId: string;
  email: string;
  role: string;
  grantedAtMs: number;
}

export interface VideoCreditReservation {
  reservationId: string;
  userId: string;
  jobId: string;
  idempotencyKey: string;
  featureType: string;
  dateKey: string;
  creditCost: number;
  rewardDeducted: number;
  purchasedDeducted: number;
  status: 'RESERVED' | 'SETTLED' | 'REFUNDED';
  reason: string;
  createdAtMs: number;
  resolvedAtMs: number;
}

export const DefaultMonetizationConfig: MonetizationConfig = {
  configId: 'global',
  monetizationEnabled: true,
  adTestModeEnabled: true,
  // Real existing AdMob App ID configured in AndroidManifest.xml / strings.xml
  admobAppId: 'ca-app-pub-2572430667748626~1973658266',
  // Leave live ad unit IDs empty until configured by admin in Play/AdMob Console
  bannerAdUnitId: '',
  interstitialAdUnitId: '',
  rewardedAdUnitId: '',
  nativeAdUnitId: '',
  interstitialCooldownSeconds: 120,
  interstitialEveryNGenerations: 2,
  adsReducedForPro: true,
  adsRemovedForBusiness: true,
  rewardedAdCreditAmount: 5,
  dailyRewardedAdCap: 10,
  freeDailyAiLimit: 10,
  basicDailyAiLimit: 50,
  standardDailyAiLimit: 250,
  premiumDailyAiLimit: 2000,
  proDailyAiLimit: 250,
  businessDailyAiLimit: 2000,
  // USD Monthly Google Play Subscription SKUs + legacy admin overrides
  subscriptionProducts: {
    basicMonthlyProductId: 'basic_monthly_usd_3',
    standardMonthlyProductId: 'standard_monthly_usd_5',
    premiumMonthlyProductId: 'premium_monthly_usd_10',
    proMonthlyProductId: '',
    proAnnualProductId: '',
    businessMonthlyProductId: '',
    businessAnnualProductId: '',
  },
  // Existing INAPP IDs already registered in PlayBillingManager
  iapProducts: {
    credits100ProductId: 'credits_100_pack',
    proLifetimeProductId: 'pro_lifetime_access',
    businessPassProductId: 'business_creator_pass',
  },
  amazonAffiliateTag: '',
  videoStudioCosts: { ...DefaultVideoStudioCosts },
  updatedAtMs: 0,
  updatedByUid: 'system',
};

// --- Zod Validation Schemas ---

export const IssueRewardNonceSchema = z.object({
  adUnitId: z.string().min(3).max(120),
});

export const VerifyRewardedAdSchema = z.object({
  nonce: z.string().min(12).max(128),
  adUnitId: z.string().min(3).max(120),
  adPlaybackCompleted: z.boolean(),
  ssvTransactionId: z.string().max(128).optional(),
  estimatedRevenueUsd: z.number().min(0).max(5).optional().default(0),
});

export const CreditRewardSchema = z.object({
  nonce: z.string().min(12).max(128),
  adUnitId: z.string().min(3).max(120).optional(),
  adPlaybackCompleted: z.boolean().optional().default(true),
  ssvTransactionId: z.string().max(128).optional(),
  estimatedRevenueUsd: z.number().min(0).max(5).optional().default(0),
});

export const GetTransactionHistorySchema = z.object({
  filter: z.enum(['ALL', 'REWARD', 'PURCHASE', 'USAGE']).optional().default('ALL'),
  limit: z.number().int().min(1).max(100).optional().default(50),
});

export const VerifyPlayPurchaseSchema = z.object({
  productId: z.string().min(2).max(128),
  productType: z.enum(['INAPP', 'SUBS']),
  billingCycle: z.enum(['NONE', 'MONTHLY', 'ANNUAL', 'LIFETIME']).optional().default('NONE'),
  purchaseToken: z.string().min(8).max(512),
  orderId: z.string().max(128).optional().default(''),
  packageName: z.string().min(3).max(128),
  reportedAmountUsd: z.number().min(0).max(10_000_000).optional().default(0),
  currencyCode: z.string().min(3).max(8).optional().default('USD'),
});

export const PurchaseCreditsSchema = z.object({
  productId: z.string().min(2).max(128),
  purchaseToken: z.string().min(8).max(512),
  orderId: z.string().max(128).optional().default(''),
  packageName: z.string().min(3).max(128),
  reportedAmountUsd: z.number().min(0).max(10_000_000).optional().default(0),
  currencyCode: z.string().min(3).max(8).optional().default('USD'),
});

export const RecordAdEventSchema = z.object({
  adFormat: z.enum(['BANNER', 'INTERSTITIAL', 'REWARDED', 'NATIVE', 'APP_OPEN']),
  adUnitId: z.string().min(3).max(120),
  eventType: z.enum(['IMPRESSION', 'REWARD_COMPLETED', 'LOAD_ERROR', 'CLICK']),
  estimatedRevenueUsd: z.number().min(0).max(5).optional().default(0),
  errorCode: z.number().int().optional().default(0),
  errorMessage: z.string().max(300).optional().default(''),
});

export const CheckAndConsumeUsageSchema = z.object({
  featureType: z.string().min(2).max(64),
  creditCost: z.number().int().min(1).max(20).optional().default(1),
});

export const CreateAffiliateCampaignSchema = z.object({
  title: z.string().min(2).max(120),
  productUrl: z.string().url().max(600),
  affiliateTag: z.string().max(64).optional().default(''),
});

export const TrackAffiliateClickSchema = z.object({
  campaignId: z.string().min(4).max(128),
});

export const AdminRecordAffiliateCommissionSchema = z.object({
  campaignId: z.string().min(4).max(128),
  verifiedCommissionUsd: z.number().positive().max(100000),
  providerRef: z.string().min(3).max(128),
});

export const UpdateMonetizationConfigSchema = z.object({
  monetizationEnabled: z.boolean(),
  adTestModeEnabled: z.boolean(),
  admobAppId: z.string().min(10).max(120),
  bannerAdUnitId: z.string().max(120),
  interstitialAdUnitId: z.string().max(120),
  rewardedAdUnitId: z.string().max(120),
  nativeAdUnitId: z.string().max(120),
  interstitialCooldownSeconds: z.number().int().min(15).max(3600),
  interstitialEveryNGenerations: z.number().int().min(1).max(50),
  adsReducedForPro: z.boolean(),
  adsRemovedForBusiness: z.boolean(),
  rewardedAdCreditAmount: z.number().int().min(1).max(100),
  dailyRewardedAdCap: z.number().int().min(1).max(100),
  freeDailyAiLimit: z.number().int().min(1).max(1000),
  basicDailyAiLimit: z.number().int().min(1).max(10000).optional(),
  standardDailyAiLimit: z.number().int().min(10).max(50000).optional(),
  premiumDailyAiLimit: z.number().int().min(50).max(200000).optional(),
  proDailyAiLimit: z.number().int().min(10).max(50000),
  businessDailyAiLimit: z.number().int().min(50).max(200000),
  subscriptionProducts: z.object({
    basicMonthlyProductId: z.string().max(120).optional(),
    standardMonthlyProductId: z.string().max(120).optional(),
    premiumMonthlyProductId: z.string().max(120).optional(),
    proMonthlyProductId: z.string().max(120),
    proAnnualProductId: z.string().max(120),
    businessMonthlyProductId: z.string().max(120),
    businessAnnualProductId: z.string().max(120),
  }),
  iapProducts: z.object({
    credits100ProductId: z.string().max(120),
    proLifetimeProductId: z.string().max(120),
    businessPassProductId: z.string().max(120),
  }),
  amazonAffiliateTag: z.string().max(64),
  videoStudioCosts: z
    .object({
      textToVideoCredits: z.number().int().min(1).max(200),
      imageToVideoCredits: z.number().int().min(1).max(200),
      scriptToVideoCredits: z.number().int().min(1).max(200),
      productToVideoCredits: z.number().int().min(1).max(200),
      advertisementToVideoCredits: z.number().int().min(1).max(200),
      storyToVideoCredits: z.number().int().min(1).max(200),
      storyboardDirectorCredits: z.number().int().min(0).max(50),
      voiceoverSynthesisCredits: z.number().int().min(0).max(50),
      projectExportCredits: z.number().int().min(0).max(50),
      freeDailyVideoLimit: z.number().int().min(0).max(100),
      proDailyVideoLimit: z.number().int().min(1).max(1000),
      businessDailyVideoLimit: z.number().int().min(1).max(5000),
    })
    .optional(),
});

export const AdminAdjustUserSchema = z.object({
  targetUserId: z.string().min(3).max(128),
  creditDelta: z.number().int().min(-10000).max(100000).optional().default(0),
  planTier: z.enum(['FREE', 'BASIC', 'STANDARD', 'PREMIUM', 'PRO', 'BUSINESS']).optional(),
  reason: z.string().min(3).max(200),
});
