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
exports.UmeMonetizationService = exports.UmeServiceError = void 0;
exports.getPeriodKeys = getPeriodKeys;
exports.hashToken = hashToken;
exports.requireAuth = requireAuth;
exports.isAuthorizedAdmin = isAuthorizedAdmin;
exports.assertAdminAccess = assertAdminAccess;
exports.getEffectiveTierAndExpiry = getEffectiveTierAndExpiry;
exports.getDailyLimitForTier = getDailyLimitForTier;
exports.resolvePlanFromProductId = resolvePlanFromProductId;
const crypto = __importStar(require("crypto"));
const admobSsvVerifier_1 = require("./admobSsvVerifier");
const playVerifier_1 = require("./playVerifier");
const store_1 = require("./store");
const types_1 = require("./types");
Object.defineProperty(exports, "UmeServiceError", { enumerable: true, get: function () { return types_1.UmeServiceError; } });
const EXPECTED_PACKAGE_NAME = 'com.aistudio.contentgenai.vyrkzp';
function getConfiguredAdminEmails() {
    const raw = process.env.UME_ADMIN_EMAILS ?? 'stephenampangwapyalenge@gmail.com';
    return new Set(raw
        .split(',')
        .map((s) => s.trim().toLowerCase())
        .filter(Boolean));
}
function getPeriodKeys(timestampMs = Date.now()) {
    const d = new Date(timestampMs);
    const year = d.getUTCFullYear();
    const month = String(d.getUTCMonth() + 1).padStart(2, '0');
    const day = String(d.getUTCDate()).padStart(2, '0');
    const dateKey = `${year}-${month}-${day}`;
    const monthKey = `${year}-${month}`;
    // ISO week calculation
    const temp = new Date(Date.UTC(year, d.getUTCMonth(), d.getUTCDate()));
    const dayNum = temp.getUTCDay() || 7;
    temp.setUTCDate(temp.getUTCDate() + 4 - dayNum);
    const yearStart = new Date(Date.UTC(temp.getUTCFullYear(), 0, 1));
    const weekNo = Math.ceil(((temp.getTime() - yearStart.getTime()) / 86400000 + 1) / 7);
    const weekKey = `${temp.getUTCFullYear()}-W${String(weekNo).padStart(2, '0')}`;
    const startOfDayMs = Date.UTC(year, d.getUTCMonth(), d.getUTCDate());
    return { dateKey, weekKey, monthKey, startOfDayMs };
}
function hashToken(rawToken) {
    return crypto.createHash('sha256').update(rawToken).digest('hex');
}
function requireAuth(auth) {
    if (!auth || !auth.uid) {
        throw new types_1.UmeServiceError(401, 'UNAUTHENTICATED', 'Authentication is required.');
    }
    return auth;
}
async function isAuthorizedAdmin(store, auth) {
    if (auth.isCustomAdminClaim === true)
        return true;
    if (await store.isAdminUser(auth.uid))
        return true;
    if (auth.emailVerified && auth.email) {
        return getConfiguredAdminEmails().has(auth.email.trim().toLowerCase());
    }
    return false;
}
async function assertAdminAccess(store, auth) {
    const authed = requireAuth(auth);
    const ok = await isAuthorizedAdmin(store, authed);
    if (!ok) {
        throw new types_1.UmeServiceError(403, 'PERMISSION_DENIED', 'Administrator privileges are required to access monetization administration.');
    }
    return authed;
}
async function incrementAllPeriodReports(store, timestampMs, deltas) {
    const keys = getPeriodKeys(timestampMs);
    await Promise.all([
        store.incrementRevenueReport('DAILY', keys.dateKey, deltas),
        store.incrementRevenueReport('WEEKLY', keys.weekKey, deltas),
        store.incrementRevenueReport('MONTHLY', keys.monthKey, deltas),
    ]);
}
function getEffectiveTierAndExpiry(sub, nowMs = Date.now()) {
    if (sub.status === 'REVOKED') {
        return {
            ...sub,
            planTier: 'FREE',
            status: 'REVOKED',
            autoRenewing: false,
            paymentIssue: false,
            priorityProcessing: false,
        };
    }
    if (sub.status === 'ON_HOLD' || sub.status === 'PAUSED') {
        return {
            ...sub,
            planTier: 'FREE',
            paymentIssue: true,
            priorityProcessing: false,
        };
    }
    if (sub.status === 'EXPIRED') {
        return {
            ...sub,
            planTier: 'FREE',
            status: 'EXPIRED',
            autoRenewing: false,
            priorityProcessing: false,
        };
    }
    if (sub.planTier !== 'FREE' &&
        sub.billingCycle !== 'LIFETIME' &&
        sub.currentPeriodEndMs > 0 &&
        sub.currentPeriodEndMs <= nowMs) {
        return {
            ...sub,
            planTier: 'FREE',
            status: 'EXPIRED',
            autoRenewing: false,
            priorityProcessing: false,
            lastStatusReason: 'Subscription period ended.',
        };
    }
    if (sub.planTier === 'FREE') {
        return {
            ...sub,
            priorityProcessing: false,
        };
    }
    return {
        ...sub,
        priceUsdMonthly: sub.priceUsdMonthly ?? (0, types_1.getUsdMonthlyPriceForTier)(sub.planTier),
        priorityProcessing: (0, types_1.normalizePlanTierRank)(sub.planTier) >= 3,
    };
}
function getDailyLimitForTier(config, tier) {
    switch (tier) {
        case 'PREMIUM':
            return config.premiumDailyAiLimit ?? config.businessDailyAiLimit;
        case 'BUSINESS':
            return config.businessDailyAiLimit;
        case 'STANDARD':
            return config.standardDailyAiLimit ?? config.proDailyAiLimit;
        case 'PRO':
            return config.proDailyAiLimit;
        case 'BASIC':
            return config.basicDailyAiLimit ?? 50;
        default:
            return config.freeDailyAiLimit;
    }
}
function resolvePlanFromProductId(productId, productType, requestedCycle, config) {
    const trimmedId = productId.trim();
    const normalized = trimmedId.toLowerCase();
    let cycle = requestedCycle;
    if (trimmedId === config.iapProducts.credits100ProductId || normalized.includes('credits')) {
        return { creditsGranted: 100, planGranted: 'NONE', resolvedCycle: cycle };
    }
    if ((config.subscriptionProducts.premiumMonthlyProductId &&
        trimmedId === config.subscriptionProducts.premiumMonthlyProductId) ||
        normalized.includes('premium')) {
        if (cycle === 'NONE') {
            cycle = normalized.includes('annual') || normalized.includes('year') ? 'ANNUAL' : 'MONTHLY';
        }
        return { creditsGranted: 1000, planGranted: 'PREMIUM', resolvedCycle: cycle };
    }
    if (trimmedId === config.iapProducts.businessPassProductId ||
        (config.subscriptionProducts.businessMonthlyProductId &&
            trimmedId === config.subscriptionProducts.businessMonthlyProductId) ||
        (config.subscriptionProducts.businessAnnualProductId &&
            trimmedId === config.subscriptionProducts.businessAnnualProductId) ||
        normalized.includes('business') ||
        normalized.includes('agency') ||
        normalized.includes('enterprise') ||
        normalized.includes('vip')) {
        if (cycle === 'NONE') {
            cycle =
                trimmedId === config.iapProducts.businessPassProductId || normalized.includes('lifetime')
                    ? 'LIFETIME'
                    : trimmedId === config.subscriptionProducts.businessAnnualProductId ||
                        normalized.includes('annual') ||
                        normalized.includes('year')
                        ? 'ANNUAL'
                        : 'MONTHLY';
        }
        return { creditsGranted: 1000, planGranted: 'BUSINESS', resolvedCycle: cycle };
    }
    if ((config.subscriptionProducts.standardMonthlyProductId &&
        trimmedId === config.subscriptionProducts.standardMonthlyProductId) ||
        normalized.includes('standard')) {
        if (cycle === 'NONE') {
            cycle = normalized.includes('annual') || normalized.includes('year') ? 'ANNUAL' : 'MONTHLY';
        }
        return { creditsGranted: 300, planGranted: 'STANDARD', resolvedCycle: cycle };
    }
    if ((config.subscriptionProducts.basicMonthlyProductId &&
        trimmedId === config.subscriptionProducts.basicMonthlyProductId) ||
        normalized.includes('basic')) {
        if (cycle === 'NONE') {
            cycle = normalized.includes('annual') || normalized.includes('year') ? 'ANNUAL' : 'MONTHLY';
        }
        return { creditsGranted: 100, planGranted: 'BASIC', resolvedCycle: cycle };
    }
    if (trimmedId === config.iapProducts.proLifetimeProductId ||
        (config.subscriptionProducts.proMonthlyProductId &&
            trimmedId === config.subscriptionProducts.proMonthlyProductId) ||
        (config.subscriptionProducts.proAnnualProductId &&
            trimmedId === config.subscriptionProducts.proAnnualProductId) ||
        normalized.includes('pro') ||
        productType === 'SUBS') {
        if (cycle === 'NONE') {
            cycle =
                trimmedId === config.iapProducts.proLifetimeProductId || normalized.includes('lifetime')
                    ? 'LIFETIME'
                    : trimmedId === config.subscriptionProducts.proAnnualProductId ||
                        normalized.includes('annual') ||
                        normalized.includes('year')
                        ? 'ANNUAL'
                        : 'MONTHLY';
        }
        return { creditsGranted: 250, planGranted: 'PRO', resolvedCycle: cycle };
    }
    throw new types_1.UmeServiceError(400, 'UNKNOWN_PRODUCT_ID', `Product ID "${productId}" is not configured in monetization_config.`);
}
class UmeMonetizationService {
    constructor(store, playVerifier = playVerifier_1.verifyPlayPurchaseWithGoogleApi, ssvKeyLookup) {
        this.store = store;
        this.playVerifier = playVerifier;
        this.ssvKeyLookup = ssvKeyLookup;
    }
    async getUserState(authInput) {
        const auth = requireAuth(authInput);
        const nowMs = Date.now();
        const config = await this.store.getConfig();
        const wallet = await this.store.getOrCreateWallet(auth.uid);
        const rawSub = await this.store.getOrCreateSubscription(auth.uid);
        const effectiveSub = getEffectiveTierAndExpiry(rawSub, nowMs);
        if (effectiveSub.status !== rawSub.status || effectiveSub.planTier !== rawSub.planTier) {
            await this.store.saveSubscription(effectiveSub);
        }
        const keys = getPeriodKeys(nowMs);
        const usage = await this.store.getDailyUsage(auth.uid, keys.dateKey);
        const [transactions, rewards, purchases, adminFlag] = await Promise.all([
            this.store.listWalletTransactions(auth.uid, 30),
            this.store.listRewards(auth.uid, 20),
            this.store.listPurchases(auth.uid, 20),
            isAuthorizedAdmin(this.store, auth),
        ]);
        return {
            wallet,
            subscription: effectiveSub,
            transactions,
            rewards,
            purchases,
            config,
            isAdmin: adminFlag,
            dailyUsage: {
                dateKey: keys.dateKey,
                used: usage?.generationsUsed ?? 0,
                limit: getDailyLimitForTier(config, effectiveSub.planTier),
            },
        };
    }
    async getWalletBalance(authInput) {
        const auth = requireAuth(authInput);
        const nowMs = Date.now();
        const [config, wallet, rawSub] = await Promise.all([
            this.store.getConfig(),
            this.store.getOrCreateWallet(auth.uid),
            this.store.getOrCreateSubscription(auth.uid),
        ]);
        const effectiveSub = getEffectiveTierAndExpiry(rawSub, nowMs);
        if (effectiveSub.status !== rawSub.status || effectiveSub.planTier !== rawSub.planTier) {
            await this.store.saveSubscription(effectiveSub);
        }
        const keys = getPeriodKeys(nowMs);
        const usage = await this.store.getDailyUsage(auth.uid, keys.dateKey);
        return {
            wallet,
            subscription: effectiveSub,
            dailyUsage: {
                dateKey: keys.dateKey,
                used: usage?.generationsUsed ?? 0,
                limit: getDailyLimitForTier(config, effectiveSub.planTier),
            },
            config: {
                monetizationEnabled: config.monetizationEnabled,
                rewardedAdCreditAmount: config.rewardedAdCreditAmount,
                dailyRewardedAdCap: config.dailyRewardedAdCap,
            },
        };
    }
    async getTransactionHistory(authInput, rawBody) {
        const auth = requireAuth(authInput);
        const parsed = types_1.GetTransactionHistorySchema.safeParse(rawBody ?? {});
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid history filter');
        }
        const { filter, limit } = parsed.data;
        const [wallet, allTxs, rewards, purchases] = await Promise.all([
            this.store.getOrCreateWallet(auth.uid),
            this.store.listWalletTransactions(auth.uid, limit),
            this.store.listRewards(auth.uid, limit),
            this.store.listPurchases(auth.uid, limit),
        ]);
        const transactions = filter === 'REWARD'
            ? allTxs.filter((tx) => tx.type === 'REWARD_CREDIT')
            : filter === 'PURCHASE'
                ? allTxs.filter((tx) => tx.type === 'PURCHASE_CREDIT')
                : filter === 'USAGE'
                    ? allTxs.filter((tx) => tx.type === 'USAGE_DEBIT' ||
                        tx.type === 'CREDIT_RESERVATION' ||
                        tx.type === 'CREDIT_SETTLEMENT' ||
                        tx.type === 'CREDIT_REFUND')
                    : allTxs;
        return {
            wallet,
            filter,
            transactions,
            rewards,
            purchases,
        };
    }
    async issueRewardNonce(authInput, rawBody) {
        const auth = requireAuth(authInput);
        const parsed = types_1.IssueRewardNonceSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid input');
        }
        const config = await this.store.getConfig();
        if (!config.monetizationEnabled) {
            throw new types_1.UmeServiceError(403, 'MONETIZATION_DISABLED', 'Monetization rewards are currently disabled.');
        }
        const nowMs = Date.now();
        const { startOfDayMs } = getPeriodKeys(nowMs);
        const todayVerified = await this.store.countVerifiedRewardsForDay(auth.uid, startOfDayMs);
        if (todayVerified >= config.dailyRewardedAdCap) {
            throw new types_1.UmeServiceError(429, 'DAILY_REWARD_CAP_REACHED', `Daily rewarded ad limit (${config.dailyRewardedAdCap}) reached. Come back tomorrow!`);
        }
        const nonce = crypto.randomBytes(18).toString('hex');
        const rewardId = `rew_${crypto.randomUUID()}`;
        await this.store.createRewardNonce({
            rewardId,
            userId: auth.uid,
            nonce,
            ssvTransactionId: '',
            adUnitId: parsed.data.adUnitId,
            rewardAmount: config.rewardedAdCreditAmount,
            status: 'PENDING',
            verificationMethod: 'PENDING',
            createdAtMs: nowMs,
            verifiedAtMs: 0,
        });
        return {
            nonce,
            rewardAmount: config.rewardedAdCreditAmount,
            expiresInSeconds: 600,
        };
    }
    async verifyAndCreditRewardedAd(authInput, rawBody) {
        const auth = requireAuth(authInput);
        const parsed = types_1.VerifyRewardedAdSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid input');
        }
        const input = parsed.data;
        if (!input.adPlaybackCompleted) {
            throw new types_1.UmeServiceError(400, 'REWARD_NOT_EARNED', 'Rewarded ads only grant credits after full video playback completion (never on clicks).');
        }
        const nowMs = Date.now();
        const config = await this.store.getConfig();
        if (!config.monetizationEnabled) {
            throw new types_1.UmeServiceError(403, 'MONETIZATION_DISABLED', 'Monetization rewards are currently disabled.');
        }
        const { startOfDayMs } = getPeriodKeys(nowMs);
        const { reward: verifiedReward, wallet: updatedWallet, transaction: tx } = await this.store.claimAndCreditRewardTransaction({
            nonce: input.nonce,
            userId: auth.uid,
            adUnitId: input.adUnitId,
            ssvTransactionId: input.ssvTransactionId,
            nowMs,
            dailyCap: config.dailyRewardedAdCap,
            startOfDayMs,
            txId: `wtx_${crypto.randomUUID()}`,
        });
        const adEvent = {
            eventId: `adv_${crypto.randomUUID()}`,
            userId: auth.uid,
            adFormat: 'REWARDED',
            adUnitId: input.adUnitId,
            eventType: 'REWARD_COMPLETED',
            estimatedRevenueUsd: (0, store_1.roundCurrency)(input.estimatedRevenueUsd),
            errorCode: 0,
            errorMessage: '',
            createdAtMs: nowMs,
        };
        await Promise.all([
            this.store.saveAdvertisingEvent(adEvent),
            incrementAllPeriodReports(this.store, nowMs, {
                rewardedCompletions: 1,
                adImpressions: 1,
                estimatedAdMobRevenueUsd: (0, store_1.roundCurrency)(input.estimatedRevenueUsd),
            }),
        ]);
        return { reward: verifiedReward, wallet: updatedWallet, transaction: tx };
    }
    async creditReward(authInput, rawBody) {
        const auth = requireAuth(authInput);
        const parsed = types_1.CreditRewardSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid reward payload');
        }
        const input = parsed.data;
        let resolvedAdUnitId = input.adUnitId?.trim() || '';
        if (!resolvedAdUnitId) {
            const nonceRec = await this.store.getRewardByNonce(input.nonce);
            if (!nonceRec) {
                throw new types_1.UmeServiceError(404, 'NONCE_NOT_FOUND', 'Reward verification nonce not found.');
            }
            if (nonceRec.userId !== auth.uid) {
                throw new types_1.UmeServiceError(403, 'PERMISSION_DENIED', 'Reward nonce does not belong to this user.');
            }
            resolvedAdUnitId = nonceRec.adUnitId;
        }
        return this.verifyAndCreditRewardedAd(auth, {
            nonce: input.nonce,
            adUnitId: resolvedAdUnitId,
            adPlaybackCompleted: input.adPlaybackCompleted,
            ssvTransactionId: input.ssvTransactionId,
            estimatedRevenueUsd: input.estimatedRevenueUsd,
        });
    }
    /**
     * Handles official Google AdMob Server-Side Verification (SSV) GET callback.
     */
    async handleAdMobSsvCallback(rawQueryString) {
        const ssv = await (0, admobSsvVerifier_1.verifyAdMobSsvQuery)(rawQueryString, this.ssvKeyLookup);
        if (!ssv.valid || !ssv.transactionId) {
            throw new types_1.UmeServiceError(403, 'INVALID_SSV_SIGNATURE', ssv.reason);
        }
        const existing = await this.store.getRewardBySsvTransactionId(ssv.transactionId);
        if (existing) {
            return { verified: true, message: 'Duplicate SSV callback ignored (idempotent).' };
        }
        const nonce = ssv.customData?.trim() || '';
        const nonceRecord = nonce ? await this.store.getRewardByNonce(nonce) : null;
        if (!nonceRecord) {
            // SSV arrived without a pre-issued nonce or for user_id directly
            if (!ssv.userId) {
                return { verified: true, message: 'SSV signature verified (no matching user_id/nonce).' };
            }
            const config = await this.store.getConfig();
            if (!config.monetizationEnabled) {
                throw new types_1.UmeServiceError(403, 'MONETIZATION_DISABLED', 'Monetization rewards are currently disabled.');
            }
            const amount = ssv.rewardAmount && ssv.rewardAmount > 0 ? ssv.rewardAmount : config.rewardedAdCreditAmount;
            const nowMs = Date.now();
            const { startOfDayMs } = getPeriodKeys(nowMs);
            const ssvRes = await this.store.creditSsvRewardTransaction({
                userId: ssv.userId,
                adUnitId: ssv.adUnit || config.rewardedAdUnitId || 'admob_ssv',
                ssvTransactionId: ssv.transactionId,
                rewardAmount: amount,
                nowMs,
                dailyCap: config.dailyRewardedAdCap,
                startOfDayMs,
                rewardId: `rew_${crypto.randomUUID()}`,
                txId: `wtx_${crypto.randomUUID()}`,
            });
            if (ssvRes.duplicate) {
                return { verified: true, message: 'Duplicate SSV callback ignored (idempotent).' };
            }
            await incrementAllPeriodReports(this.store, nowMs, { rewardedCompletions: 1 });
            return { verified: true, message: 'Reward credited via AdMob SSV callback.' };
        }
        // Complete pending nonce via SSV
        if (nonceRecord.status === 'PENDING') {
            await this.verifyAndCreditRewardedAd({ uid: nonceRecord.userId }, {
                nonce: nonceRecord.nonce,
                adUnitId: ssv.adUnit || nonceRecord.adUnitId,
                adPlaybackCompleted: true,
                ssvTransactionId: ssv.transactionId,
            });
        }
        return { verified: true, message: 'Pending reward confirmed via AdMob SSV.' };
    }
    async purchaseCredits(authInput, rawBody) {
        const auth = requireAuth(authInput);
        const parsed = types_1.PurchaseCreditsSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid credit pack payload');
        }
        const config = await this.store.getConfig();
        const resolved = resolvePlanFromProductId(parsed.data.productId, 'INAPP', 'NONE', config);
        if (resolved.planGranted !== 'NONE' || resolved.creditsGranted <= 0) {
            throw new types_1.UmeServiceError(400, 'INVALID_CREDIT_PRODUCT', `Product "${parsed.data.productId}" is not a credit pack SKU. Use verifyGooglePlayPurchase for subscriptions or passes.`);
        }
        return this.verifyAndRecordPlayPurchase(auth, {
            productId: parsed.data.productId,
            productType: 'INAPP',
            billingCycle: 'NONE',
            purchaseToken: parsed.data.purchaseToken,
            orderId: parsed.data.orderId,
            packageName: parsed.data.packageName,
            reportedAmountUsd: parsed.data.reportedAmountUsd,
            currencyCode: parsed.data.currencyCode,
        });
    }
    async verifyGooglePlayPurchase(authInput, rawBody) {
        return this.verifyAndRecordPlayPurchase(authInput, rawBody);
    }
    async verifyAndRecordPlayPurchase(authInput, rawBody) {
        const auth = requireAuth(authInput);
        const parsed = types_1.VerifyPlayPurchaseSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid purchase payload');
        }
        const input = parsed.data;
        if (input.packageName !== EXPECTED_PACKAGE_NAME) {
            throw new types_1.UmeServiceError(403, 'PACKAGE_MISMATCH', `Invalid package name ${input.packageName}. Expected ${EXPECTED_PACKAGE_NAME}.`);
        }
        const tokenHash = hashToken(input.purchaseToken);
        const existing = await this.store.getPurchaseByTokenHash(tokenHash);
        if (existing) {
            throw new types_1.UmeServiceError(409, 'DUPLICATE_PURCHASE', 'Purchase token has already been verified and recorded.');
        }
        const playCheck = await this.playVerifier({
            packageName: input.packageName,
            productId: input.productId,
            productType: input.productType,
            purchaseToken: input.purchaseToken,
        });
        if (!playCheck.verifiedWithPlayApi) {
            throw new types_1.UmeServiceError(503, 'PLAY_API_VERIFICATION_REQUIRED', 'Google Play Developer API credentials (ANDROID_PUBLISHER_SERVICE_ACCOUNT_JSON) must be configured on Cloud Functions before purchased credits or plans can be granted.');
        }
        if (!playCheck.valid) {
            throw new types_1.UmeServiceError(403, 'INVALID_PURCHASE', playCheck.reason);
        }
        const config = await this.store.getConfig();
        const nowMs = Date.now();
        const effectiveProductId = playCheck.resolvedProductId?.trim() || input.productId;
        const { creditsGranted, planGranted, resolvedCycle } = resolvePlanFromProductId(effectiveProductId, input.productType, input.billingCycle, config);
        let subscriptionUpdate;
        if (planGranted !== 'NONE') {
            const expiryMs = playCheck.expiryTimeMs && playCheck.expiryTimeMs > 0
                ? playCheck.expiryTimeMs
                : nowMs + (0, playVerifier_1.inferCycleDurationMs)(resolvedCycle);
            const rawStatus = playCheck.subscriptionStatus ?? 'ACTIVE';
            const candidateSub = {
                userId: auth.uid,
                planTier: planGranted,
                billingCycle: resolvedCycle,
                status: rawStatus,
                productId: effectiveProductId,
                autoRenewing: playCheck.autoRenewing ?? input.productType === 'SUBS',
                currentPeriodEndMs: expiryMs,
                lastVerifiedAtMs: nowMs,
                purchaseTokenHash: tokenHash,
                priceUsdMonthly: (0, types_1.getUsdMonthlyPriceForTier)(planGranted),
                trialActive: Boolean(playCheck.trialActive),
                paymentIssue: Boolean(playCheck.paymentIssue),
                priorityProcessing: (0, types_1.normalizePlanTierRank)(planGranted) >= 3,
                lastStatusReason: playCheck.reason,
            };
            subscriptionUpdate = getEffectiveTierAndExpiry(candidateSub, nowMs);
        }
        // Only count verified payment USD in revenue_reports when verified via Google Play API
        const verifiedUsd = playCheck.verifiedWithPlayApi
            ? (0, store_1.roundCurrency)(playCheck.verifiedAmountUsd ?? input.reportedAmountUsd)
            : 0;
        const purchase = {
            txId: `ptx_${crypto.randomUUID()}`,
            userId: auth.uid,
            productId: effectiveProductId,
            productType: input.productType,
            billingCycle: resolvedCycle,
            orderId: playCheck.orderId || input.orderId || `pending_${tokenHash.slice(0, 12)}`,
            purchaseTokenHash: tokenHash,
            amountUsd: (0, store_1.roundCurrency)(input.reportedAmountUsd),
            currencyCode: input.currencyCode,
            creditsGranted,
            planGranted,
            verificationStatus: playCheck.verifiedWithPlayApi
                ? 'VERIFIED_PLAY_API'
                : 'PENDING_PLAY_API_CREDENTIALS',
            verifiedAtMs: playCheck.verifiedWithPlayApi ? nowMs : 0,
            createdAtMs: nowMs,
        };
        const txResult = await this.store.recordPlayPurchaseTransaction({
            userId: auth.uid,
            tokenHash,
            purchase,
            subscriptionUpdate,
            txId: `wtx_${crypto.randomUUID()}`,
            nowMs,
        });
        if (subscriptionUpdate && input.productType === 'SUBS') {
            await this.store.saveSubscriptionToken({
                tokenHash,
                userId: auth.uid,
                productId: effectiveProductId,
                packageName: input.packageName,
                purchaseToken: input.purchaseToken,
                planTier: planGranted === 'NONE' ? subscriptionUpdate.planTier : planGranted,
                status: subscriptionUpdate.status,
                updatedAtMs: nowMs,
            });
        }
        await incrementAllPeriodReports(this.store, nowMs, {
            subscriptionPurchases: input.productType === 'SUBS' ? 1 : 0,
            inAppPurchases: input.productType === 'INAPP' ? 1 : 0,
            verifiedSubscriptionRevenueUsd: input.productType === 'SUBS' ? verifiedUsd : 0,
            verifiedIapRevenueUsd: input.productType === 'INAPP' ? verifiedUsd : 0,
        });
        return txResult;
    }
    async syncSubscriptionStatus(authInput) {
        const auth = requireAuth(authInput);
        const nowMs = Date.now();
        const [config, wallet, rawSub, tokenRec] = await Promise.all([
            this.store.getConfig(),
            this.store.getOrCreateWallet(auth.uid),
            this.store.getOrCreateSubscription(auth.uid),
            this.store.getLatestSubscriptionTokenForUser(auth.uid),
        ]);
        let candidateSub = rawSub;
        let syncedWithPlayApi = false;
        if (tokenRec && rawSub.billingCycle !== 'LIFETIME') {
            const playCheck = await this.playVerifier({
                packageName: tokenRec.packageName || EXPECTED_PACKAGE_NAME,
                productId: tokenRec.productId || rawSub.productId,
                productType: 'SUBS',
                purchaseToken: tokenRec.purchaseToken,
            });
            if (playCheck.verifiedWithPlayApi) {
                syncedWithPlayApi = true;
                const resolvedProduct = playCheck.resolvedProductId?.trim() || tokenRec.productId;
                const planResolved = resolvePlanFromProductId(resolvedProduct, 'SUBS', rawSub.billingCycle === 'NONE' ? 'MONTHLY' : rawSub.billingCycle, config);
                const nextTier = planResolved.planGranted === 'NONE' ? rawSub.planTier : planResolved.planGranted;
                const nextStatus = playCheck.subscriptionStatus ?? rawSub.status;
                candidateSub = {
                    ...rawSub,
                    planTier: nextTier,
                    billingCycle: planResolved.resolvedCycle,
                    productId: resolvedProduct,
                    status: nextStatus,
                    autoRenewing: playCheck.autoRenewing ?? rawSub.autoRenewing,
                    currentPeriodEndMs: playCheck.expiryTimeMs && playCheck.expiryTimeMs > 0
                        ? playCheck.expiryTimeMs
                        : rawSub.currentPeriodEndMs,
                    lastVerifiedAtMs: nowMs,
                    trialActive: Boolean(playCheck.trialActive),
                    paymentIssue: Boolean(playCheck.paymentIssue),
                    priceUsdMonthly: (0, types_1.getUsdMonthlyPriceForTier)(nextTier),
                    priorityProcessing: (0, types_1.normalizePlanTierRank)(nextTier) >= 3,
                    lastStatusReason: playCheck.reason,
                };
                if (nextStatus === 'REVOKED') {
                    await this.store.markPurchaseRevoked(tokenRec.tokenHash, nowMs);
                }
                await this.store.saveSubscriptionToken({
                    ...tokenRec,
                    productId: resolvedProduct,
                    planTier: nextTier,
                    status: nextStatus,
                    updatedAtMs: nowMs,
                });
            }
        }
        const effectiveSub = getEffectiveTierAndExpiry(candidateSub, nowMs);
        if (syncedWithPlayApi ||
            effectiveSub.status !== rawSub.status ||
            effectiveSub.planTier !== rawSub.planTier ||
            effectiveSub.priorityProcessing !== rawSub.priorityProcessing) {
            await this.store.saveSubscription(effectiveSub);
        }
        const keys = getPeriodKeys(nowMs);
        const usage = await this.store.getDailyUsage(auth.uid, keys.dateKey);
        return {
            subscription: effectiveSub,
            wallet,
            syncedWithPlayApi,
            dailyUsage: {
                dateKey: keys.dateKey,
                used: usage?.generationsUsed ?? 0,
                limit: getDailyLimitForTier(config, effectiveSub.planTier),
            },
        };
    }
    /**
     * Handles Google Play Real-Time Developer Notifications (RTDN) via Cloud Pub/Sub HTTP push
     * or direct notification JSON for renewals, cancellations, payment holds, expirations, and refunds.
     */
    async handlePlayRtdnNotification(rawBody) {
        let payloadObj = {};
        if (rawBody && typeof rawBody === 'object') {
            const rec = rawBody;
            const pubSubMsg = rec.message;
            if (pubSubMsg?.data && typeof pubSubMsg.data === 'string') {
                try {
                    const decoded = Buffer.from(pubSubMsg.data, 'base64').toString('utf8');
                    payloadObj = JSON.parse(decoded);
                }
                catch {
                    throw new types_1.UmeServiceError(400, 'INVALID_RTDN_PAYLOAD', 'Invalid base64 RTDN Pub/Sub message.');
                }
            }
            else {
                payloadObj = rec;
            }
        }
        const packageName = String(payloadObj.packageName ?? '').trim();
        if (packageName && packageName !== EXPECTED_PACKAGE_NAME) {
            throw new types_1.UmeServiceError(403, 'PACKAGE_MISMATCH', `Unexpected RTDN package ${packageName}.`);
        }
        const nowMs = Date.now();
        const voided = payloadObj.voidedPurchaseNotification;
        if (voided?.purchaseToken) {
            const tokenHash = hashToken(voided.purchaseToken);
            const tokenRec = await this.store.getSubscriptionToken(tokenHash);
            await this.store.markPurchaseRevoked(tokenHash, nowMs);
            if (!tokenRec) {
                return {
                    processed: true,
                    userId: '',
                    status: 'REVOKED',
                    message: 'Voided purchase marked revoked (no active subscription token mapped).',
                };
            }
            const existingSub = await this.store.getOrCreateSubscription(tokenRec.userId);
            const revokedSub = getEffectiveTierAndExpiry({
                ...existingSub,
                status: 'REVOKED',
                autoRenewing: false,
                paymentIssue: false,
                lastVerifiedAtMs: nowMs,
                lastStatusReason: 'Refunded / voided in Google Play',
            }, nowMs);
            await Promise.all([
                this.store.saveSubscription(revokedSub),
                this.store.saveSubscriptionToken({
                    ...tokenRec,
                    status: 'REVOKED',
                    updatedAtMs: nowMs,
                }),
            ]);
            return {
                processed: true,
                userId: tokenRec.userId,
                status: 'REVOKED',
                message: 'Subscription revoked following Google Play refund notification.',
            };
        }
        const subNotif = payloadObj.subscriptionNotification;
        if (!subNotif?.purchaseToken) {
            return {
                processed: false,
                userId: '',
                status: 'IGNORED',
                message: 'RTDN test or non-subscription event acknowledged.',
            };
        }
        const tokenHash = hashToken(subNotif.purchaseToken);
        const tokenRec = await this.store.getSubscriptionToken(tokenHash);
        if (!tokenRec) {
            return {
                processed: false,
                userId: '',
                status: 'IGNORED',
                message: 'No user mapped to RTDN purchase token.',
            };
        }
        const [config, existingSub] = await Promise.all([
            this.store.getConfig(),
            this.store.getOrCreateSubscription(tokenRec.userId),
        ]);
        const productId = subNotif.subscriptionId?.trim() || tokenRec.productId;
        const playCheck = await this.playVerifier({
            packageName: EXPECTED_PACKAGE_NAME,
            productId,
            productType: 'SUBS',
            purchaseToken: subNotif.purchaseToken,
        });
        const planResolved = resolvePlanFromProductId(playCheck.resolvedProductId?.trim() || productId, 'SUBS', existingSub.billingCycle === 'NONE' ? 'MONTHLY' : existingSub.billingCycle, config);
        const activeTier = planResolved.planGranted === 'NONE' ? tokenRec.planTier : planResolved.planGranted;
        let nextStatus = existingSub.status;
        let nextAutoRenew = existingSub.autoRenewing;
        let nextExpiry = existingSub.currentPeriodEndMs;
        let nextPaymentIssue = Boolean(existingSub.paymentIssue);
        let reason = `Play RTDN event type=${subNotif.notificationType ?? 'unknown'}`;
        if (playCheck.verifiedWithPlayApi && playCheck.subscriptionStatus) {
            nextStatus = playCheck.subscriptionStatus;
            nextAutoRenew = playCheck.autoRenewing ?? nextAutoRenew;
            if (playCheck.expiryTimeMs && playCheck.expiryTimeMs > 0) {
                nextExpiry = playCheck.expiryTimeMs;
            }
            nextPaymentIssue = Boolean(playCheck.paymentIssue);
            reason = playCheck.reason;
        }
        else {
            switch (subNotif.notificationType) {
                case 1: // RECOVERED
                case 2: // RENEWED
                case 7: // RESTARTED
                case 4: // PURCHASED
                    nextStatus = 'ACTIVE';
                    nextAutoRenew = true;
                    nextPaymentIssue = false;
                    nextExpiry = Math.max(nextExpiry, nowMs) + (0, playVerifier_1.inferCycleDurationMs)(planResolved.resolvedCycle);
                    break;
                case 3: // CANCELED
                    nextStatus = nextExpiry > nowMs ? 'CANCELLED' : 'EXPIRED';
                    nextAutoRenew = false;
                    break;
                case 5: // ON_HOLD
                    nextStatus = 'ON_HOLD';
                    nextPaymentIssue = true;
                    break;
                case 6: // IN_GRACE_PERIOD
                    nextStatus = 'GRACE_PERIOD';
                    nextPaymentIssue = true;
                    break;
                case 10: // PAUSED
                    nextStatus = 'PAUSED';
                    nextPaymentIssue = true;
                    break;
                case 12: // REVOKED
                    nextStatus = 'REVOKED';
                    nextAutoRenew = false;
                    nextPaymentIssue = false;
                    break;
                case 13: // EXPIRED
                    nextStatus = 'EXPIRED';
                    nextAutoRenew = false;
                    nextPaymentIssue = false;
                    break;
                default:
                    break;
            }
        }
        if (nextStatus === 'REVOKED') {
            await this.store.markPurchaseRevoked(tokenHash, nowMs);
        }
        const effectiveSub = getEffectiveTierAndExpiry({
            ...existingSub,
            planTier: activeTier,
            billingCycle: planResolved.resolvedCycle,
            productId: playCheck.resolvedProductId?.trim() || productId,
            status: nextStatus,
            autoRenewing: nextAutoRenew,
            currentPeriodEndMs: nextExpiry,
            lastVerifiedAtMs: nowMs,
            purchaseTokenHash: tokenHash,
            priceUsdMonthly: (0, types_1.getUsdMonthlyPriceForTier)(activeTier),
            trialActive: Boolean(playCheck.trialActive),
            paymentIssue: nextPaymentIssue,
            priorityProcessing: (0, types_1.normalizePlanTierRank)(activeTier) >= 3,
            lastStatusReason: reason,
        }, nowMs);
        await Promise.all([
            this.store.saveSubscription(effectiveSub),
            this.store.saveSubscriptionToken({
                ...tokenRec,
                productId: effectiveSub.productId,
                planTier: activeTier,
                status: effectiveSub.status,
                updatedAtMs: nowMs,
            }),
        ]);
        return {
            processed: true,
            userId: tokenRec.userId,
            status: effectiveSub.status,
            message: reason,
        };
    }
    async recordAdEvent(authInput, rawBody) {
        const auth = requireAuth(authInput);
        const parsed = types_1.RecordAdEventSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid ad event');
        }
        const input = parsed.data;
        const nowMs = Date.now();
        // Never award revenue or credits on clicks
        const safeEstimatedUsd = input.eventType === 'IMPRESSION' ? (0, store_1.roundCurrency)(input.estimatedRevenueUsd) : 0;
        const event = {
            eventId: `adv_${crypto.randomUUID()}`,
            userId: auth.uid,
            adFormat: input.adFormat,
            adUnitId: input.adUnitId,
            eventType: input.eventType,
            estimatedRevenueUsd: safeEstimatedUsd,
            errorCode: input.errorCode,
            errorMessage: input.errorMessage,
            createdAtMs: nowMs,
        };
        await this.store.saveAdvertisingEvent(event);
        if (input.eventType === 'IMPRESSION') {
            await incrementAllPeriodReports(this.store, nowMs, {
                adImpressions: 1,
                estimatedAdMobRevenueUsd: safeEstimatedUsd,
            });
        }
        return event;
    }
    /**
     * Independent UsageControlService:
     * Enforces Free / Pro / Business AI limits and debits wallet credits without
     * altering the protected /api/gemini-webhook integration.
     */
    async checkAndConsumeAiUsage(authInput, rawBody) {
        const auth = requireAuth(authInput);
        const parsed = types_1.CheckAndConsumeUsageSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid usage check');
        }
        const nowMs = Date.now();
        const config = await this.store.getConfig();
        const rawSub = await this.store.getOrCreateSubscription(auth.uid);
        const sub = getEffectiveTierAndExpiry(rawSub, nowMs);
        if (sub.status !== rawSub.status || sub.planTier !== rawSub.planTier) {
            await this.store.saveSubscription(sub);
        }
        const keys = getPeriodKeys(nowMs);
        const dailyLimit = getDailyLimitForTier(config, sub.planTier);
        const cost = parsed.data.creditCost;
        const usageResult = await this.store.consumeAiUsageTransaction({
            userId: auth.uid,
            featureType: parsed.data.featureType,
            creditCost: cost,
            dateKey: keys.dateKey,
            dailyLimit,
            planTier: sub.planTier,
            txId: `wtx_${crypto.randomUUID()}`,
            nowMs,
        });
        if (usageResult.allowed) {
            await incrementAllPeriodReports(this.store, nowMs, {
                aiCreditsConsumed: cost,
            });
        }
        return usageResult;
    }
    async createAffiliateCampaign(authInput, rawBody) {
        const auth = requireAuth(authInput);
        const parsed = types_1.CreateAffiliateCampaignSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid campaign');
        }
        const config = await this.store.getConfig();
        const tag = parsed.data.affiliateTag.trim() || config.amazonAffiliateTag.trim();
        let trackedUrl = parsed.data.productUrl;
        if (tag) {
            const urlObj = new URL(parsed.data.productUrl);
            urlObj.searchParams.set('tag', tag);
            trackedUrl = urlObj.toString();
        }
        const nowMs = Date.now();
        const campaign = {
            campaignId: `aff_${crypto.randomUUID()}`,
            userId: auth.uid,
            title: parsed.data.title.trim(),
            productUrl: parsed.data.productUrl,
            affiliateTag: tag,
            trackedUrl,
            clicks: 0,
            verifiedConversions: 0,
            verifiedCommissionUsd: 0,
            createdAtMs: nowMs,
            updatedAtMs: nowMs,
        };
        await this.store.saveAffiliateCampaign(campaign);
        return campaign;
    }
    async trackAffiliateClick(authInput, rawBody) {
        const auth = requireAuth(authInput);
        const parsed = types_1.TrackAffiliateClickSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid campaignId');
        }
        const campaign = await this.store.getAffiliateCampaign(parsed.data.campaignId);
        if (!campaign) {
            throw new types_1.UmeServiceError(404, 'NOT_FOUND', 'Affiliate campaign not found.');
        }
        if (campaign.userId !== auth.uid && !(await isAuthorizedAdmin(this.store, auth))) {
            throw new types_1.UmeServiceError(403, 'PERMISSION_DENIED', 'Cannot modify another user campaign.');
        }
        const nowMs = Date.now();
        const updated = {
            ...campaign,
            clicks: campaign.clicks + 1,
            updatedAtMs: nowMs,
        };
        await Promise.all([
            this.store.saveAffiliateCampaign(updated),
            this.store.saveAffiliateEvent({
                eventId: `afe_${crypto.randomUUID()}`,
                campaignId: updated.campaignId,
                userId: auth.uid,
                eventType: 'CLICK',
                verifiedCommissionUsd: 0,
                providerRef: '',
                createdAtMs: nowMs,
            }),
        ]);
        return updated;
    }
    async adminRecordAffiliateCommission(authInput, rawBody) {
        await assertAdminAccess(this.store, authInput);
        const parsed = types_1.AdminRecordAffiliateCommissionSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid commission');
        }
        const campaign = await this.store.getAffiliateCampaign(parsed.data.campaignId);
        if (!campaign) {
            throw new types_1.UmeServiceError(404, 'NOT_FOUND', 'Affiliate campaign not found.');
        }
        const nowMs = Date.now();
        const updated = {
            ...campaign,
            verifiedConversions: campaign.verifiedConversions + 1,
            verifiedCommissionUsd: (0, store_1.roundCurrency)(campaign.verifiedCommissionUsd + parsed.data.verifiedCommissionUsd),
            updatedAtMs: nowMs,
        };
        await Promise.all([
            this.store.saveAffiliateCampaign(updated),
            this.store.saveAffiliateEvent({
                eventId: `afe_${crypto.randomUUID()}`,
                campaignId: updated.campaignId,
                userId: campaign.userId,
                eventType: 'VERIFIED_COMMISSION',
                verifiedCommissionUsd: (0, store_1.roundCurrency)(parsed.data.verifiedCommissionUsd),
                providerRef: parsed.data.providerRef,
                createdAtMs: nowMs,
            }),
            incrementAllPeriodReports(this.store, nowMs, {
                verifiedAffiliateCommissionUsd: (0, store_1.roundCurrency)(parsed.data.verifiedCommissionUsd),
            }),
        ]);
        return updated;
    }
    async listAffiliateCampaigns(authInput) {
        const auth = requireAuth(authInput);
        return this.store.listAffiliateCampaigns(auth.uid, 50);
    }
    async getRevenueDashboard(authInput, periodType = 'DAILY') {
        const auth = requireAuth(authInput);
        const keys = getPeriodKeys(Date.now());
        const adminFlag = await isAuthorizedAdmin(this.store, auth);
        const [wallet, sub, userAds, userRewards, userPurchases, userCampaigns] = await Promise.all([
            this.store.getOrCreateWallet(auth.uid),
            this.store.getOrCreateSubscription(auth.uid),
            this.store.listAdvertisingEvents(auth.uid, 100),
            this.store.listRewards(auth.uid, 100),
            this.store.listPurchases(auth.uid, 100),
            this.store.listAffiliateCampaigns(auth.uid, 50),
        ]);
        const userAdImpressions = userAds.filter((e) => e.eventType === 'IMPRESSION').length;
        const userRewardedCompletions = userRewards.filter((r) => r.status === 'VERIFIED').length;
        const userVerifiedPurchasesUsd = (0, store_1.roundCurrency)(userPurchases
            .filter((p) => p.verificationStatus === 'VERIFIED_PLAY_API')
            .reduce((acc, p) => acc + p.amountUsd, 0));
        const userAffiliateClicks = userCampaigns.reduce((acc, c) => acc + c.clicks, 0);
        const userAffiliateCommissionUsd = (0, store_1.roundCurrency)(userCampaigns.reduce((acc, c) => acc + c.verifiedCommissionUsd, 0));
        if (!adminFlag) {
            // Regular creators only see their own real connected metrics (zero global leakage, zero invented revenue)
            const userEstimatedAdUsd = (0, store_1.roundCurrency)(userAds
                .filter((e) => e.eventType === 'IMPRESSION')
                .reduce((acc, e) => acc + e.estimatedRevenueUsd, 0));
            const userSubUsd = (0, store_1.roundCurrency)(userPurchases
                .filter((p) => p.verificationStatus === 'VERIFIED_PLAY_API' && p.productType === 'SUBS')
                .reduce((acc, p) => acc + p.amountUsd, 0));
            const userIapUsd = (0, store_1.roundCurrency)(userPurchases
                .filter((p) => p.verificationStatus === 'VERIFIED_PLAY_API' && p.productType === 'INAPP')
                .reduce((acc, p) => acc + p.amountUsd, 0));
            const personalReport = {
                reportId: `personal_${keys.dateKey}`,
                periodType,
                periodKey: periodType === 'DAILY' ? keys.dateKey : periodType === 'WEEKLY' ? keys.weekKey : keys.monthKey,
                estimatedAdMobRevenueUsd: userEstimatedAdUsd,
                verifiedSubscriptionRevenueUsd: userSubUsd,
                verifiedIapRevenueUsd: userIapUsd,
                verifiedAffiliateCommissionUsd: userAffiliateCommissionUsd,
                adImpressions: userAdImpressions,
                rewardedCompletions: userRewardedCompletions,
                subscriptionPurchases: userPurchases.filter((p) => p.productType === 'SUBS').length,
                inAppPurchases: userPurchases.filter((p) => p.productType === 'INAPP').length,
                aiCreditsConsumed: wallet.lifetimeSpentCredits,
                updatedAtMs: Date.now(),
            };
            return {
                currentPeriod: personalReport,
                dailyReport: personalReport,
                weeklyReport: personalReport,
                monthlyReport: personalReport,
                activeUsers: 1,
                premiumSubscribers: sub.planTier === 'FREE' ? 0 : 1,
                userSummary: {
                    availableCredits: wallet.availableCredits,
                    planTier: sub.planTier,
                    userAdImpressions,
                    userRewardedCompletions,
                    userVerifiedPurchasesUsd,
                    userAffiliateClicks,
                    userAffiliateCommissionUsd,
                },
            };
        }
        const [dailyReport, weeklyReport, monthlyReport, activeUsers, subs] = await Promise.all([
            this.store.getRevenueReport('DAILY', keys.dateKey),
            this.store.getRevenueReport('WEEKLY', keys.weekKey),
            this.store.getRevenueReport('MONTHLY', keys.monthKey),
            this.store.countWallets(),
            this.store.listSubscriptions(500),
        ]);
        const premiumSubscribers = subs.filter((s) => s.planTier !== 'FREE' && s.status === 'ACTIVE').length;
        const currentPeriod = periodType === 'WEEKLY'
            ? weeklyReport
            : periodType === 'MONTHLY'
                ? monthlyReport
                : dailyReport;
        return {
            currentPeriod,
            dailyReport,
            weeklyReport,
            monthlyReport,
            activeUsers,
            premiumSubscribers,
            userSummary: {
                availableCredits: wallet.availableCredits,
                planTier: sub.planTier,
                userAdImpressions,
                userRewardedCompletions,
                userVerifiedPurchasesUsd,
                userAffiliateClicks,
                userAffiliateCommissionUsd,
            },
        };
    }
    async getAdminOverview(authInput) {
        await assertAdminAccess(this.store, authInput);
        const keys = getPeriodKeys(Date.now());
        const [config, dailyReport, weeklyReport, monthlyReport, activeUsers, recentPurchases, recentRewards, recentWalletTransactions, subscriptions, wallets,] = await Promise.all([
            this.store.getConfig(),
            this.store.getRevenueReport('DAILY', keys.dateKey),
            this.store.getRevenueReport('WEEKLY', keys.weekKey),
            this.store.getRevenueReport('MONTHLY', keys.monthKey),
            this.store.countWallets(),
            this.store.listPurchases(undefined, 50),
            this.store.listRewards(undefined, 50),
            this.store.listAllWalletTransactions(50),
            this.store.listSubscriptions(100),
            this.store.listWallets(100),
        ]);
        const premiumSubscribers = subscriptions.filter((s) => s.planTier !== 'FREE' && s.status === 'ACTIVE').length;
        return {
            config,
            dailyReport,
            weeklyReport,
            monthlyReport,
            activeUsers,
            premiumSubscribers,
            recentPurchases,
            recentRewards,
            recentWalletTransactions,
            subscriptions,
            wallets,
        };
    }
    async updateMonetizationConfig(authInput, rawBody) {
        const adminAuth = await assertAdminAccess(this.store, authInput);
        const parsed = types_1.UpdateMonetizationConfigSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid config');
        }
        const existing = await this.store.getConfig();
        const updated = {
            ...existing,
            ...parsed.data,
            configId: 'global',
            basicDailyAiLimit: parsed.data.basicDailyAiLimit ?? existing.basicDailyAiLimit,
            standardDailyAiLimit: parsed.data.standardDailyAiLimit ?? existing.standardDailyAiLimit,
            premiumDailyAiLimit: parsed.data.premiumDailyAiLimit ?? existing.premiumDailyAiLimit,
            subscriptionProducts: {
                ...existing.subscriptionProducts,
                ...parsed.data.subscriptionProducts,
            },
            iapProducts: {
                ...existing.iapProducts,
                ...parsed.data.iapProducts,
            },
            videoStudioCosts: parsed.data.videoStudioCosts ?? existing.videoStudioCosts,
            updatedAtMs: Date.now(),
            updatedByUid: adminAuth.uid,
        };
        await this.store.saveConfig(updated);
        return updated;
    }
    async adminAdjustUser(authInput, rawBody) {
        const adminAuth = await assertAdminAccess(this.store, authInput);
        const parsed = types_1.AdminAdjustUserSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid adjustment');
        }
        const { targetUserId, creditDelta, planTier, reason } = parsed.data;
        const nowMs = Date.now();
        const wallet = await this.store.getOrCreateWallet(targetUserId);
        const nextBalance = Math.max(0, wallet.availableCredits + creditDelta);
        const appliedDelta = nextBalance - wallet.availableCredits;
        const updatedWallet = {
            ...wallet,
            availableCredits: nextBalance,
            rewardCredits: Math.max(0, wallet.rewardCredits + (appliedDelta > 0 ? appliedDelta : 0)),
            lifetimeEarnedCredits: wallet.lifetimeEarnedCredits + (appliedDelta > 0 ? appliedDelta : 0),
            lifetimeSpentCredits: wallet.lifetimeSpentCredits + (appliedDelta < 0 ? Math.abs(appliedDelta) : 0),
            updatedAtMs: nowMs,
        };
        if (appliedDelta !== 0) {
            await Promise.all([
                this.store.saveWallet(updatedWallet),
                this.store.recordWalletTransaction({
                    txId: `wtx_${crypto.randomUUID()}`,
                    userId: targetUserId,
                    type: 'ADMIN_ADJUSTMENT',
                    amountDelta: appliedDelta,
                    creditBucket: 'REWARD',
                    balanceAfter: updatedWallet.availableCredits,
                    source: `admin:${adminAuth.uid}:${reason}`,
                    referenceId: `adj_${nowMs}`,
                    createdAtMs: nowMs,
                }),
            ]);
        }
        let subscription = await this.store.getOrCreateSubscription(targetUserId);
        if (planTier) {
            subscription = {
                ...subscription,
                planTier,
                status: 'ACTIVE',
                billingCycle: planTier === 'FREE' ? 'NONE' : subscription.billingCycle === 'NONE' ? 'MONTHLY' : subscription.billingCycle,
                priceUsdMonthly: (0, types_1.getUsdMonthlyPriceForTier)(planTier),
                priorityProcessing: (0, types_1.normalizePlanTierRank)(planTier) >= 3,
                paymentIssue: false,
                lastVerifiedAtMs: nowMs,
            };
            await this.store.saveSubscription(subscription);
        }
        return { wallet: updatedWallet, subscription };
    }
}
exports.UmeMonetizationService = UmeMonetizationService;
//# sourceMappingURL=handlers.js.map