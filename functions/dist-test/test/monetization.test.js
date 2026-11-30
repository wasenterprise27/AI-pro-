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
var __importDefault = (this && this.__importDefault) || function (mod) {
    return (mod && mod.__esModule) ? mod : { "default": mod };
};
Object.defineProperty(exports, "__esModule", { value: true });
const node_test_1 = __importDefault(require("node:test"));
const strict_1 = __importDefault(require("node:assert/strict"));
const crypto = __importStar(require("crypto"));
const store_1 = require("../src/monetization/store");
const handlers_1 = require("../src/monetization/handlers");
const admobSsvVerifier_1 = require("../src/monetization/admobSsvVerifier");
const types_1 = require("../src/monetization/types");
const USER_AUTH = { uid: 'user_123', email: 'creator@example.com', emailVerified: true };
const OTHER_AUTH = { uid: 'user_999', email: 'other@example.com', emailVerified: true };
const ADMIN_AUTH = {
    uid: 'admin_001',
    email: 'stephenampangwapyalenge@gmail.com',
    emailVerified: true,
    isCustomAdminClaim: true,
};
(0, node_test_1.default)('Rewarded ad requires completed playback and blocks duplicate nonce or click-only claims', async () => {
    const store = new store_1.InMemoryUmeStore();
    const svc = new handlers_1.UmeMonetizationService(store);
    const issued = await svc.issueRewardNonce(USER_AUTH, {
        adUnitId: 'ca-app-pub-3940256099942544/5224354917',
    });
    strict_1.default.ok(issued.nonce.length >= 12);
    strict_1.default.equal(issued.rewardAmount, 5);
    // Click-only / incomplete playback must fail
    await strict_1.default.rejects(() => svc.verifyAndCreditRewardedAd(USER_AUTH, {
        nonce: issued.nonce,
        adUnitId: 'ca-app-pub-3940256099942544/5224354917',
        adPlaybackCompleted: false,
    }), (err) => err instanceof handlers_1.UmeServiceError && err.code === 'REWARD_NOT_EARNED');
    // Another user stealing the nonce must fail
    await strict_1.default.rejects(() => svc.verifyAndCreditRewardedAd(OTHER_AUTH, {
        nonce: issued.nonce,
        adUnitId: 'ca-app-pub-3940256099942544/5224354917',
        adPlaybackCompleted: true,
    }), (err) => err instanceof handlers_1.UmeServiceError && err.code === 'PERMISSION_DENIED');
    // Valid completion credits wallet once
    const first = await svc.verifyAndCreditRewardedAd(USER_AUTH, {
        nonce: issued.nonce,
        adUnitId: 'ca-app-pub-3940256099942544/5224354917',
        adPlaybackCompleted: true,
        estimatedRevenueUsd: 0.012,
    });
    strict_1.default.equal(first.wallet.availableCredits, 15); // 10 starter + 5 reward
    strict_1.default.equal(first.wallet.rewardCredits, 15);
    // Replaying same nonce must fail with DUPLICATE_REWARD
    await strict_1.default.rejects(() => svc.verifyAndCreditRewardedAd(USER_AUTH, {
        nonce: issued.nonce,
        adUnitId: 'ca-app-pub-3940256099942544/5224354917',
        adPlaybackCompleted: true,
    }), (err) => err instanceof handlers_1.UmeServiceError && err.code === 'DUPLICATE_REWARD');
});
(0, node_test_1.default)('Official Google AdMob SSV ECDSA-SHA256 verification verifies valid signatures and rejects tampered payloads', async () => {
    const { privateKey, publicKey } = crypto.generateKeyPairSync('ec', {
        namedCurve: 'prime256v1',
    });
    const pubPem = publicKey.export({ type: 'spki', format: 'pem' }).toString();
    const unsignedQuery = 'ad_network=5450213213286189855&ad_unit=1234567890&custom_data=nonce_abc123&reward_amount=5&reward_item=Credits&timestamp=1700000000000&transaction_id=tx_ssv_001&user_id=user_123';
    const signer = crypto.createSign('SHA256');
    signer.update(Buffer.from(unsignedQuery, 'utf8'));
    signer.end();
    const sigUrlSafe = signer
        .sign(privateKey)
        .toString('base64')
        .replace(/\+/g, '-')
        .replace(/\//g, '_')
        .replace(/=+$/g, '');
    const fullQuery = `${unsignedQuery}&signature=${sigUrlSafe}&key_id=101`;
    const validResult = await (0, admobSsvVerifier_1.verifyAdMobSsvQuery)(fullQuery, async (id) => id === '101' ? pubPem : undefined);
    strict_1.default.equal(validResult.valid, true);
    strict_1.default.equal(validResult.transactionId, 'tx_ssv_001');
    strict_1.default.equal(validResult.rewardAmount, 5);
    // Tamper reward_amount -> must reject
    const tamperedQuery = fullQuery.replace('reward_amount=5', 'reward_amount=9999');
    const tamperedResult = await (0, admobSsvVerifier_1.verifyAdMobSsvQuery)(tamperedQuery, async (id) => id === '101' ? pubPem : undefined);
    strict_1.default.equal(tamperedResult.valid, false);
});
(0, node_test_1.default)('Play Billing purchase verification prevents duplicate purchase tokens and handles subscription plans & Play API separation', async () => {
    const store = new store_1.InMemoryUmeStore();
    const svc = new handlers_1.UmeMonetizationService(store, async (req) => ({
        verifiedWithPlayApi: true,
        valid: true,
        reason: 'Mock Play Developer API verified',
        orderId: 'GPA.3333-1111-2222',
        autoRenewing: req.productType === 'SUBS',
        expiryTimeMs: Date.now() + 30 * 86400_000,
        subscriptionStatus: 'ACTIVE',
        verifiedAmountUsd: req.productType === 'INAPP' ? 4.99 : 19.99,
        currencyCode: 'USD',
    }));
    const iapRes = await svc.verifyAndRecordPlayPurchase(USER_AUTH, {
        productId: 'credits_100_pack',
        productType: 'INAPP',
        billingCycle: 'NONE',
        purchaseToken: 'play_token_abcdef_123456',
        packageName: 'com.aistudio.contentgenai.vyrkzp',
        reportedAmountUsd: 4.99,
    });
    strict_1.default.equal(iapRes.wallet.purchasedCredits, 100);
    strict_1.default.equal(iapRes.wallet.availableCredits, 110);
    strict_1.default.equal(iapRes.purchase.verificationStatus, 'VERIFIED_PLAY_API');
    // Replay of identical purchaseToken must fail
    await strict_1.default.rejects(() => svc.verifyAndRecordPlayPurchase(USER_AUTH, {
        productId: 'credits_100_pack',
        productType: 'INAPP',
        billingCycle: 'NONE',
        purchaseToken: 'play_token_abcdef_123456',
        packageName: 'com.aistudio.contentgenai.vyrkzp',
        reportedAmountUsd: 4.99,
    }), (err) => err instanceof handlers_1.UmeServiceError && err.code === 'DUPLICATE_PURCHASE');
    // Wrong package name rejected
    await strict_1.default.rejects(() => svc.verifyAndRecordPlayPurchase(USER_AUTH, {
        productId: 'pro_lifetime_access',
        productType: 'INAPP',
        billingCycle: 'LIFETIME',
        purchaseToken: 'play_token_other_pkg_999',
        packageName: 'com.evil.clone',
        reportedAmountUsd: 19.99,
    }), (err) => err instanceof handlers_1.UmeServiceError && err.code === 'PACKAGE_MISMATCH');
});
(0, node_test_1.default)('UsageControlService enforces daily tier quotas and atomically deducts reward vs purchased credits', async () => {
    const store = new store_1.InMemoryUmeStore();
    const svc = new handlers_1.UmeMonetizationService(store);
    // Default user starts with 10 credits & FREE tier (10 daily AI limit)
    const check1 = await svc.checkAndConsumeAiUsage(USER_AUTH, {
        featureType: 'content_generator',
        creditCost: 3,
    });
    strict_1.default.equal(check1.allowed, true);
    strict_1.default.equal(check1.wallet.availableCredits, 7);
    strict_1.default.equal(check1.remainingToday, 9);
    // Exceed remaining credits
    const checkFail = await svc.checkAndConsumeAiUsage(USER_AUTH, {
        featureType: 'video_studio',
        creditCost: 15,
    });
    strict_1.default.equal(checkFail.allowed, false);
    strict_1.default.match(checkFail.reason, /Insufficient credits/);
});
(0, node_test_1.default)('Admin access strictly rejects non-admin users and separates estimated AdMob from verified payment revenue', async () => {
    const store = new store_1.InMemoryUmeStore();
    const svc = new handlers_1.UmeMonetizationService(store, async () => ({
        verifiedWithPlayApi: true,
        valid: true,
        reason: 'Verified',
        orderId: 'GPA.9999',
        verifiedAmountUsd: 19.99,
    }));
    await strict_1.default.rejects(() => svc.getAdminOverview(USER_AUTH), (err) => err instanceof handlers_1.UmeServiceError && err.code === 'PERMISSION_DENIED');
    await strict_1.default.rejects(() => svc.updateMonetizationConfig(USER_AUTH, types_1.DefaultMonetizationConfig), (err) => err instanceof handlers_1.UmeServiceError && err.code === 'PERMISSION_DENIED');
    // Ad impression updates estimatedAdMobRevenueUsd only (click adds 0)
    await svc.recordAdEvent(USER_AUTH, {
        adFormat: 'BANNER',
        adUnitId: 'ca-app-pub-3940256099942544/6300978111',
        eventType: 'IMPRESSION',
        estimatedRevenueUsd: 0.004,
    });
    await svc.recordAdEvent(USER_AUTH, {
        adFormat: 'BANNER',
        adUnitId: 'ca-app-pub-3940256099942544/6300978111',
        eventType: 'CLICK',
        estimatedRevenueUsd: 5.0, // must be ignored on click
    });
    // Verified Play Billing purchase
    await svc.verifyAndRecordPlayPurchase(USER_AUTH, {
        productId: 'pro_lifetime_access',
        productType: 'INAPP',
        billingCycle: 'LIFETIME',
        purchaseToken: 'play_token_pro_123456',
        packageName: 'com.aistudio.contentgenai.vyrkzp',
        reportedAmountUsd: 19.99,
    });
    // Affiliate click vs verified commission
    const camp = await svc.createAffiliateCampaign(USER_AUTH, {
        title: 'Creator Mic Bundle',
        productUrl: 'https://www.amazon.com/dp/B000EXAMPLE',
        affiliateTag: 'creator-20',
    });
    strict_1.default.ok(camp.trackedUrl.includes('tag=creator-20'));
    const clicked = await svc.trackAffiliateClick(USER_AUTH, { campaignId: camp.campaignId });
    strict_1.default.equal(clicked.clicks, 1);
    strict_1.default.equal(clicked.verifiedCommissionUsd, 0);
    // Only admin can record verified affiliate provider commission
    await strict_1.default.rejects(() => svc.adminRecordAffiliateCommission(USER_AUTH, {
        campaignId: camp.campaignId,
        verifiedCommissionUsd: 12.5,
        providerRef: 'AMZN-ORD-1',
    }), (err) => err instanceof handlers_1.UmeServiceError && err.code === 'PERMISSION_DENIED');
    const commissioned = await svc.adminRecordAffiliateCommission(ADMIN_AUTH, {
        campaignId: camp.campaignId,
        verifiedCommissionUsd: 12.5,
        providerRef: 'AMZN-ORD-1',
    });
    strict_1.default.equal(commissioned.verifiedCommissionUsd, 12.5);
    const overview = await svc.getAdminOverview(ADMIN_AUTH);
    strict_1.default.equal(overview.dailyReport.estimatedAdMobRevenueUsd, 0.004);
    strict_1.default.equal(overview.dailyReport.verifiedIapRevenueUsd, 19.99);
    strict_1.default.equal(overview.dailyReport.verifiedAffiliateCommissionUsd, 12.5);
    strict_1.default.equal(overview.dailyReport.adImpressions, 1);
});
//# sourceMappingURL=monetization.test.js.map