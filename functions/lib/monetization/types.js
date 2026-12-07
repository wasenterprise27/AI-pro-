"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.AdminAdjustUserSchema = exports.UpdateMonetizationConfigSchema = exports.AdminRecordAffiliateCommissionSchema = exports.TrackAffiliateClickSchema = exports.CreateAffiliateCampaignSchema = exports.CheckAndConsumeUsageSchema = exports.RecordAdEventSchema = exports.PurchaseCreditsSchema = exports.VerifyPlayPurchaseSchema = exports.GetTransactionHistorySchema = exports.CreditRewardSchema = exports.VerifyRewardedAdSchema = exports.IssueRewardNonceSchema = exports.DefaultMonetizationConfig = exports.DefaultVideoStudioCosts = exports.UmeServiceError = void 0;
exports.normalizePlanTierRank = normalizePlanTierRank;
exports.getUsdMonthlyPriceForTier = getUsdMonthlyPriceForTier;
const zod_1 = require("zod");
function normalizePlanTierRank(tier) {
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
function getUsdMonthlyPriceForTier(tier) {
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
class UmeServiceError extends Error {
    constructor(statusCode, code, message) {
        super(message);
        this.statusCode = statusCode;
        this.code = code;
        this.name = 'UmeServiceError';
    }
}
exports.UmeServiceError = UmeServiceError;
exports.DefaultVideoStudioCosts = {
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
exports.DefaultMonetizationConfig = {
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
    videoStudioCosts: { ...exports.DefaultVideoStudioCosts },
    updatedAtMs: 0,
    updatedByUid: 'system',
};
// --- Zod Validation Schemas ---
exports.IssueRewardNonceSchema = zod_1.z.object({
    adUnitId: zod_1.z.string().min(3).max(120),
});
exports.VerifyRewardedAdSchema = zod_1.z.object({
    nonce: zod_1.z.string().min(12).max(128),
    adUnitId: zod_1.z.string().min(3).max(120),
    adPlaybackCompleted: zod_1.z.boolean(),
    ssvTransactionId: zod_1.z.string().max(128).optional(),
    estimatedRevenueUsd: zod_1.z.number().min(0).max(5).optional().default(0),
});
exports.CreditRewardSchema = zod_1.z.object({
    nonce: zod_1.z.string().min(12).max(128),
    adUnitId: zod_1.z.string().min(3).max(120).optional(),
    adPlaybackCompleted: zod_1.z.boolean().optional().default(true),
    ssvTransactionId: zod_1.z.string().max(128).optional(),
    estimatedRevenueUsd: zod_1.z.number().min(0).max(5).optional().default(0),
});
exports.GetTransactionHistorySchema = zod_1.z.object({
    filter: zod_1.z.enum(['ALL', 'REWARD', 'PURCHASE', 'USAGE']).optional().default('ALL'),
    limit: zod_1.z.number().int().min(1).max(100).optional().default(50),
});
exports.VerifyPlayPurchaseSchema = zod_1.z.object({
    productId: zod_1.z.string().min(2).max(128),
    productType: zod_1.z.enum(['INAPP', 'SUBS']),
    billingCycle: zod_1.z.enum(['NONE', 'MONTHLY', 'ANNUAL', 'LIFETIME']).optional().default('NONE'),
    purchaseToken: zod_1.z.string().min(8).max(512),
    orderId: zod_1.z.string().max(128).optional().default(''),
    packageName: zod_1.z.string().min(3).max(128),
    reportedAmountUsd: zod_1.z.number().min(0).max(10_000_000).optional().default(0),
    currencyCode: zod_1.z.string().min(3).max(8).optional().default('USD'),
});
exports.PurchaseCreditsSchema = zod_1.z.object({
    productId: zod_1.z.string().min(2).max(128),
    purchaseToken: zod_1.z.string().min(8).max(512),
    orderId: zod_1.z.string().max(128).optional().default(''),
    packageName: zod_1.z.string().min(3).max(128),
    reportedAmountUsd: zod_1.z.number().min(0).max(10_000_000).optional().default(0),
    currencyCode: zod_1.z.string().min(3).max(8).optional().default('USD'),
});
exports.RecordAdEventSchema = zod_1.z.object({
    adFormat: zod_1.z.enum(['BANNER', 'INTERSTITIAL', 'REWARDED', 'NATIVE', 'APP_OPEN']),
    adUnitId: zod_1.z.string().min(3).max(120),
    eventType: zod_1.z.enum(['IMPRESSION', 'REWARD_COMPLETED', 'LOAD_ERROR', 'CLICK']),
    estimatedRevenueUsd: zod_1.z.number().min(0).max(5).optional().default(0),
    errorCode: zod_1.z.number().int().optional().default(0),
    errorMessage: zod_1.z.string().max(300).optional().default(''),
});
exports.CheckAndConsumeUsageSchema = zod_1.z.object({
    featureType: zod_1.z.string().min(2).max(64),
    creditCost: zod_1.z.number().int().min(1).max(20).optional().default(1),
});
exports.CreateAffiliateCampaignSchema = zod_1.z.object({
    title: zod_1.z.string().min(2).max(120),
    productUrl: zod_1.z.string().url().max(600),
    affiliateTag: zod_1.z.string().max(64).optional().default(''),
});
exports.TrackAffiliateClickSchema = zod_1.z.object({
    campaignId: zod_1.z.string().min(4).max(128),
});
exports.AdminRecordAffiliateCommissionSchema = zod_1.z.object({
    campaignId: zod_1.z.string().min(4).max(128),
    verifiedCommissionUsd: zod_1.z.number().positive().max(100000),
    providerRef: zod_1.z.string().min(3).max(128),
});
exports.UpdateMonetizationConfigSchema = zod_1.z.object({
    monetizationEnabled: zod_1.z.boolean(),
    adTestModeEnabled: zod_1.z.boolean(),
    admobAppId: zod_1.z.string().min(10).max(120),
    bannerAdUnitId: zod_1.z.string().max(120),
    interstitialAdUnitId: zod_1.z.string().max(120),
    rewardedAdUnitId: zod_1.z.string().max(120),
    nativeAdUnitId: zod_1.z.string().max(120),
    interstitialCooldownSeconds: zod_1.z.number().int().min(15).max(3600),
    interstitialEveryNGenerations: zod_1.z.number().int().min(1).max(50),
    adsReducedForPro: zod_1.z.boolean(),
    adsRemovedForBusiness: zod_1.z.boolean(),
    rewardedAdCreditAmount: zod_1.z.number().int().min(1).max(100),
    dailyRewardedAdCap: zod_1.z.number().int().min(1).max(100),
    freeDailyAiLimit: zod_1.z.number().int().min(1).max(1000),
    basicDailyAiLimit: zod_1.z.number().int().min(1).max(10000).optional(),
    standardDailyAiLimit: zod_1.z.number().int().min(10).max(50000).optional(),
    premiumDailyAiLimit: zod_1.z.number().int().min(50).max(200000).optional(),
    proDailyAiLimit: zod_1.z.number().int().min(10).max(50000),
    businessDailyAiLimit: zod_1.z.number().int().min(50).max(200000),
    subscriptionProducts: zod_1.z.object({
        basicMonthlyProductId: zod_1.z.string().max(120).optional(),
        standardMonthlyProductId: zod_1.z.string().max(120).optional(),
        premiumMonthlyProductId: zod_1.z.string().max(120).optional(),
        proMonthlyProductId: zod_1.z.string().max(120),
        proAnnualProductId: zod_1.z.string().max(120),
        businessMonthlyProductId: zod_1.z.string().max(120),
        businessAnnualProductId: zod_1.z.string().max(120),
    }),
    iapProducts: zod_1.z.object({
        credits100ProductId: zod_1.z.string().max(120),
        proLifetimeProductId: zod_1.z.string().max(120),
        businessPassProductId: zod_1.z.string().max(120),
    }),
    amazonAffiliateTag: zod_1.z.string().max(64),
    videoStudioCosts: zod_1.z
        .object({
        textToVideoCredits: zod_1.z.number().int().min(1).max(200),
        imageToVideoCredits: zod_1.z.number().int().min(1).max(200),
        scriptToVideoCredits: zod_1.z.number().int().min(1).max(200),
        productToVideoCredits: zod_1.z.number().int().min(1).max(200),
        advertisementToVideoCredits: zod_1.z.number().int().min(1).max(200),
        storyToVideoCredits: zod_1.z.number().int().min(1).max(200),
        storyboardDirectorCredits: zod_1.z.number().int().min(0).max(50),
        voiceoverSynthesisCredits: zod_1.z.number().int().min(0).max(50),
        projectExportCredits: zod_1.z.number().int().min(0).max(50),
        freeDailyVideoLimit: zod_1.z.number().int().min(0).max(100),
        proDailyVideoLimit: zod_1.z.number().int().min(1).max(1000),
        businessDailyVideoLimit: zod_1.z.number().int().min(1).max(5000),
    })
        .optional(),
});
exports.AdminAdjustUserSchema = zod_1.z.object({
    targetUserId: zod_1.z.string().min(3).max(128),
    creditDelta: zod_1.z.number().int().min(-10000).max(100000).optional().default(0),
    planTier: zod_1.z.enum(['FREE', 'BASIC', 'STANDARD', 'PREMIUM', 'PRO', 'BUSINESS']).optional(),
    reason: zod_1.z.string().min(3).max(200),
});
//# sourceMappingURL=types.js.map