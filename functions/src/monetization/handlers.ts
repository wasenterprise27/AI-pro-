import * as crypto from 'crypto';
import { verifyAdMobSsvQuery } from './admobSsvVerifier';
import {
  inferCycleDurationMs,
  PlayApiVerifierFn,
  verifyPlayPurchaseWithGoogleApi,
} from './playVerifier';
import { roundCurrency, UmeStore } from './store';
import {
  AdminAdjustUserSchema,
  AdminRecordAffiliateCommissionSchema,
  AdvertisingEvent,
  AffiliateCampaign,
  CheckAndConsumeUsageSchema,
  CreateAffiliateCampaignSchema,
  IssueRewardNonceSchema,
  MonetizationConfig,
  PlanTier,
  PurchaseTransaction,
  RecordAdEventSchema,
  ReportPeriodType,
  RevenueReport,
  RewardTransaction,
  TrackAffiliateClickSchema,
  UmeAuthContext,
  UpdateMonetizationConfigSchema,
  UserSubscription,
  UserWallet,
  VerifyPlayPurchaseSchema,
  VerifyRewardedAdSchema,
  WalletTransaction,
} from './types';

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

const EXPECTED_PACKAGE_NAME = 'com.aistudio.contentgenai.vyrkzp';

function getConfiguredAdminEmails(): Set<string> {
  const raw = process.env.UME_ADMIN_EMAILS ?? 'stephenampangwapyalenge@gmail.com';
  return new Set(
    raw
      .split(',')
      .map((s) => s.trim().toLowerCase())
      .filter(Boolean)
  );
}

export function getPeriodKeys(timestampMs = Date.now()): {
  dateKey: string;
  weekKey: string;
  monthKey: string;
  startOfDayMs: number;
} {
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

export function hashToken(rawToken: string): string {
  return crypto.createHash('sha256').update(rawToken).digest('hex');
}

export function requireAuth(auth: UmeAuthContext | null | undefined): UmeAuthContext {
  if (!auth || !auth.uid) {
    throw new UmeServiceError(401, 'UNAUTHENTICATED', 'Authentication is required.');
  }
  return auth;
}

export async function isAuthorizedAdmin(
  store: UmeStore,
  auth: UmeAuthContext
): Promise<boolean> {
  if (auth.isCustomAdminClaim === true) return true;
  if (await store.isAdminUser(auth.uid)) return true;
  if (auth.emailVerified && auth.email) {
    return getConfiguredAdminEmails().has(auth.email.trim().toLowerCase());
  }
  return false;
}

export async function assertAdminAccess(
  store: UmeStore,
  auth: UmeAuthContext | null | undefined
): Promise<UmeAuthContext> {
  const authed = requireAuth(auth);
  const ok = await isAuthorizedAdmin(store, authed);
  if (!ok) {
    throw new UmeServiceError(
      403,
      'PERMISSION_DENIED',
      'Administrator privileges are required to access monetization administration.'
    );
  }
  return authed;
}

async function incrementAllPeriodReports(
  store: UmeStore,
  timestampMs: number,
  deltas: Parameters<UmeStore['incrementRevenueReport']>[2]
): Promise<void> {
  const keys = getPeriodKeys(timestampMs);
  await Promise.all([
    store.incrementRevenueReport('DAILY', keys.dateKey, deltas),
    store.incrementRevenueReport('WEEKLY', keys.weekKey, deltas),
    store.incrementRevenueReport('MONTHLY', keys.monthKey, deltas),
  ]);
}

function getEffectiveTierAndExpiry(sub: UserSubscription, nowMs = Date.now()): UserSubscription {
  if (
    sub.planTier !== 'FREE' &&
    sub.billingCycle !== 'LIFETIME' &&
    sub.currentPeriodEndMs > 0 &&
    sub.currentPeriodEndMs <= nowMs
  ) {
    return {
      ...sub,
      planTier: 'FREE',
      status: 'EXPIRED',
      autoRenewing: false,
    };
  }
  return sub;
}

function getDailyLimitForTier(config: MonetizationConfig, tier: PlanTier): number {
  switch (tier) {
    case 'BUSINESS':
      return config.businessDailyAiLimit;
    case 'PRO':
      return config.proDailyAiLimit;
    default:
      return config.freeDailyAiLimit;
  }
}

export class UmeMonetizationService {
  constructor(
    private readonly store: UmeStore,
    private readonly playVerifier: PlayApiVerifierFn = verifyPlayPurchaseWithGoogleApi,
    private readonly ssvKeyLookup?: (keyId: string) => Promise<string | undefined>
  ) {}

  async getUserState(authInput: UmeAuthContext | null | undefined): Promise<{
    wallet: UserWallet;
    subscription: UserSubscription;
    transactions: WalletTransaction[];
    rewards: RewardTransaction[];
    purchases: PurchaseTransaction[];
    config: MonetizationConfig;
    isAdmin: boolean;
    dailyUsage: { dateKey: string; used: number; limit: number };
  }> {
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

  async issueRewardNonce(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{ nonce: string; rewardAmount: number; expiresInSeconds: number }> {
    const auth = requireAuth(authInput);
    const parsed = IssueRewardNonceSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid input');
    }

    const config = await this.store.getConfig();
    if (!config.monetizationEnabled) {
      throw new UmeServiceError(403, 'MONETIZATION_DISABLED', 'Monetization rewards are currently disabled.');
    }

    const nowMs = Date.now();
    const { startOfDayMs } = getPeriodKeys(nowMs);
    const todayVerified = await this.store.countVerifiedRewardsForDay(auth.uid, startOfDayMs);
    if (todayVerified >= config.dailyRewardedAdCap) {
      throw new UmeServiceError(
        429,
        'DAILY_REWARD_CAP_REACHED',
        `Daily rewarded ad limit (${config.dailyRewardedAdCap}) reached. Come back tomorrow!`
      );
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

  async verifyAndCreditRewardedAd(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{
    reward: RewardTransaction;
    wallet: UserWallet;
    transaction: WalletTransaction;
  }> {
    const auth = requireAuth(authInput);
    const parsed = VerifyRewardedAdSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid input');
    }

    const input = parsed.data;
    if (!input.adPlaybackCompleted) {
      throw new UmeServiceError(
        400,
        'REWARD_NOT_EARNED',
        'Rewarded ads only grant credits after full video playback completion (never on clicks).'
      );
    }

    const pending = await this.store.getRewardByNonce(input.nonce);
    if (!pending) {
      throw new UmeServiceError(404, 'NONCE_NOT_FOUND', 'Reward verification nonce not found.');
    }
    if (pending.userId !== auth.uid) {
      throw new UmeServiceError(403, 'PERMISSION_DENIED', 'Reward nonce does not belong to this user.');
    }
    if (pending.status !== 'PENDING') {
      throw new UmeServiceError(409, 'DUPLICATE_REWARD', 'Reward nonce has already been processed.');
    }

    const nowMs = Date.now();
    if (nowMs - pending.createdAtMs > 15 * 60 * 1000) {
      await this.store.saveRewardTransaction({ ...pending, status: 'REJECTED' });
      throw new UmeServiceError(410, 'NONCE_EXPIRED', 'Reward nonce expired before completion.');
    }

    if (input.ssvTransactionId) {
      const dupSsv = await this.store.getRewardBySsvTransactionId(input.ssvTransactionId);
      if (dupSsv && dupSsv.rewardId !== pending.rewardId) {
        throw new UmeServiceError(409, 'DUPLICATE_SSV_TRANSACTION', 'Duplicate AdMob SSV transaction ID.');
      }
    }

    const config = await this.store.getConfig();
    const { startOfDayMs } = getPeriodKeys(nowMs);
    const todayVerified = await this.store.countVerifiedRewardsForDay(auth.uid, startOfDayMs);
    if (todayVerified >= config.dailyRewardedAdCap) {
      throw new UmeServiceError(429, 'DAILY_REWARD_CAP_REACHED', 'Daily rewarded ad cap exceeded.');
    }

    const verifiedReward: RewardTransaction = {
      ...pending,
      ssvTransactionId: input.ssvTransactionId ?? '',
      adUnitId: input.adUnitId,
      status: 'VERIFIED',
      verificationMethod: input.ssvTransactionId ? 'ADMOB_SSV_ECDSA' : 'SIGNED_NONCE_COMPLETION',
      verifiedAtMs: nowMs,
    };

    const wallet = await this.store.getOrCreateWallet(auth.uid);
    const updatedWallet: UserWallet = {
      ...wallet,
      availableCredits: wallet.availableCredits + verifiedReward.rewardAmount,
      rewardCredits: wallet.rewardCredits + verifiedReward.rewardAmount,
      lifetimeEarnedCredits: wallet.lifetimeEarnedCredits + verifiedReward.rewardAmount,
      updatedAtMs: nowMs,
    };

    const tx: WalletTransaction = {
      txId: `wtx_${crypto.randomUUID()}`,
      userId: auth.uid,
      type: 'REWARD_CREDIT',
      amountDelta: verifiedReward.rewardAmount,
      creditBucket: 'REWARD',
      balanceAfter: updatedWallet.availableCredits,
      source: 'admob_rewarded_video',
      referenceId: verifiedReward.rewardId,
      createdAtMs: nowMs,
    };

    const adEvent: AdvertisingEvent = {
      eventId: `adv_${crypto.randomUUID()}`,
      userId: auth.uid,
      adFormat: 'REWARDED',
      adUnitId: input.adUnitId,
      eventType: 'REWARD_COMPLETED',
      estimatedRevenueUsd: roundCurrency(input.estimatedRevenueUsd),
      errorCode: 0,
      errorMessage: '',
      createdAtMs: nowMs,
    };

    await Promise.all([
      this.store.saveRewardTransaction(verifiedReward),
      this.store.saveWallet(updatedWallet),
      this.store.recordWalletTransaction(tx),
      this.store.saveAdvertisingEvent(adEvent),
      incrementAllPeriodReports(this.store, nowMs, {
        rewardedCompletions: 1,
        adImpressions: 1,
        estimatedAdMobRevenueUsd: roundCurrency(input.estimatedRevenueUsd),
      }),
    ]);

    return { reward: verifiedReward, wallet: updatedWallet, transaction: tx };
  }

  /**
   * Handles official Google AdMob Server-Side Verification (SSV) GET callback.
   */
  async handleAdMobSsvCallback(rawQueryString: string): Promise<{
    verified: boolean;
    message: string;
  }> {
    const ssv = await verifyAdMobSsvQuery(rawQueryString, this.ssvKeyLookup);
    if (!ssv.valid || !ssv.transactionId) {
      throw new UmeServiceError(403, 'INVALID_SSV_SIGNATURE', ssv.reason);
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
      const amount = ssv.rewardAmount && ssv.rewardAmount > 0 ? ssv.rewardAmount : config.rewardedAdCreditAmount;
      const nowMs = Date.now();
      const reward: RewardTransaction = {
        rewardId: `rew_${crypto.randomUUID()}`,
        userId: ssv.userId,
        nonce: `ssv_${ssv.transactionId}`,
        ssvTransactionId: ssv.transactionId,
        adUnitId: ssv.adUnit || config.rewardedAdUnitId || 'admob_ssv',
        rewardAmount: amount,
        status: 'VERIFIED',
        verificationMethod: 'ADMOB_SSV_ECDSA',
        createdAtMs: nowMs,
        verifiedAtMs: nowMs,
      };
      const wallet = await this.store.getOrCreateWallet(ssv.userId);
      const updatedWallet: UserWallet = {
        ...wallet,
        availableCredits: wallet.availableCredits + amount,
        rewardCredits: wallet.rewardCredits + amount,
        lifetimeEarnedCredits: wallet.lifetimeEarnedCredits + amount,
        updatedAtMs: nowMs,
      };
      await Promise.all([
        this.store.saveRewardTransaction(reward),
        this.store.saveWallet(updatedWallet),
        this.store.recordWalletTransaction({
          txId: `wtx_${crypto.randomUUID()}`,
          userId: ssv.userId,
          type: 'REWARD_CREDIT',
          amountDelta: amount,
          creditBucket: 'REWARD',
          balanceAfter: updatedWallet.availableCredits,
          source: 'admob_ssv_callback',
          referenceId: reward.rewardId,
          createdAtMs: nowMs,
        }),
        incrementAllPeriodReports(this.store, nowMs, { rewardedCompletions: 1 }),
      ]);
      return { verified: true, message: 'Reward credited via AdMob SSV callback.' };
    }

    // Complete pending nonce via SSV
    if (nonceRecord.status === 'PENDING') {
      await this.verifyAndCreditRewardedAd(
        { uid: nonceRecord.userId },
        {
          nonce: nonceRecord.nonce,
          adUnitId: ssv.adUnit || nonceRecord.adUnitId,
          adPlaybackCompleted: true,
          ssvTransactionId: ssv.transactionId,
        }
      );
    }
    return { verified: true, message: 'Pending reward confirmed via AdMob SSV.' };
  }

  async verifyAndRecordPlayPurchase(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{
    purchase: PurchaseTransaction;
    wallet: UserWallet;
    subscription: UserSubscription;
  }> {
    const auth = requireAuth(authInput);
    const parsed = VerifyPlayPurchaseSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid purchase payload');
    }

    const input = parsed.data;
    if (input.packageName !== EXPECTED_PACKAGE_NAME) {
      throw new UmeServiceError(
        403,
        'PACKAGE_MISMATCH',
        `Invalid package name ${input.packageName}. Expected ${EXPECTED_PACKAGE_NAME}.`
      );
    }

    const tokenHash = hashToken(input.purchaseToken);
    const existing = await this.store.getPurchaseByTokenHash(tokenHash);
    if (existing) {
      throw new UmeServiceError(
        409,
        'DUPLICATE_PURCHASE',
        'Purchase token has already been verified and recorded.'
      );
    }

    const playCheck = await this.playVerifier({
      packageName: input.packageName,
      productId: input.productId,
      productType: input.productType,
      purchaseToken: input.purchaseToken,
    });

    if (playCheck.verifiedWithPlayApi && !playCheck.valid) {
      throw new UmeServiceError(403, 'INVALID_PURCHASE', playCheck.reason);
    }

    const config = await this.store.getConfig();
    const nowMs = Date.now();
    const wallet = await this.store.getOrCreateWallet(auth.uid);
    let subscription = await this.store.getOrCreateSubscription(auth.uid);

    let creditsGranted = 0;
    let planGranted: PlanTier | 'NONE' = 'NONE';
    let resolvedCycle = input.billingCycle;

    if (input.productId === config.iapProducts.credits100ProductId || input.productId.includes('credits')) {
      creditsGranted = 100;
    } else if (
      input.productId === config.iapProducts.proLifetimeProductId ||
      input.productId === config.subscriptionProducts.proMonthlyProductId ||
      input.productId === config.subscriptionProducts.proAnnualProductId ||
      input.productId.toLowerCase().includes('pro')
    ) {
      planGranted = 'PRO';
      if (resolvedCycle === 'NONE') {
        resolvedCycle =
          input.productId === config.iapProducts.proLifetimeProductId
            ? 'LIFETIME'
            : input.productId === config.subscriptionProducts.proAnnualProductId
              ? 'ANNUAL'
              : 'MONTHLY';
      }
      creditsGranted = 250;
    } else if (
      input.productId === config.iapProducts.businessPassProductId ||
      input.productId === config.subscriptionProducts.businessMonthlyProductId ||
      input.productId === config.subscriptionProducts.businessAnnualProductId ||
      input.productId.toLowerCase().includes('business')
    ) {
      planGranted = 'BUSINESS';
      if (resolvedCycle === 'NONE') {
        resolvedCycle =
          input.productId === config.iapProducts.businessPassProductId
            ? 'LIFETIME'
            : input.productId === config.subscriptionProducts.businessAnnualProductId
              ? 'ANNUAL'
              : 'MONTHLY';
      }
      creditsGranted = 1000;
    } else {
      throw new UmeServiceError(
        400,
        'UNKNOWN_PRODUCT_ID',
        `Product ID "${input.productId}" is not configured in monetization_config.`
      );
    }

    const updatedWallet: UserWallet = {
      ...wallet,
      availableCredits: wallet.availableCredits + creditsGranted,
      purchasedCredits: wallet.purchasedCredits + creditsGranted,
      lifetimeEarnedCredits: wallet.lifetimeEarnedCredits + creditsGranted,
      updatedAtMs: nowMs,
    };

    if (planGranted !== 'NONE') {
      const expiryMs =
        playCheck.expiryTimeMs && playCheck.expiryTimeMs > 0
          ? playCheck.expiryTimeMs
          : nowMs + inferCycleDurationMs(resolvedCycle);
      subscription = {
        userId: auth.uid,
        planTier: planGranted,
        billingCycle: resolvedCycle,
        status: playCheck.subscriptionStatus ?? 'ACTIVE',
        productId: input.productId,
        autoRenewing: playCheck.autoRenewing ?? input.productType === 'SUBS',
        currentPeriodEndMs: expiryMs,
        lastVerifiedAtMs: nowMs,
        purchaseTokenHash: tokenHash,
      };
      await this.store.saveSubscription(subscription);
    }

    // Only count verified payment USD in revenue_reports when verified via Google Play API
    const verifiedUsd = playCheck.verifiedWithPlayApi
      ? roundCurrency(playCheck.verifiedAmountUsd ?? input.reportedAmountUsd)
      : 0;

    const purchase: PurchaseTransaction = {
      txId: `ptx_${crypto.randomUUID()}`,
      userId: auth.uid,
      productId: input.productId,
      productType: input.productType,
      billingCycle: resolvedCycle,
      orderId: playCheck.orderId || input.orderId || `pending_${tokenHash.slice(0, 12)}`,
      purchaseTokenHash: tokenHash,
      amountUsd: roundCurrency(input.reportedAmountUsd),
      currencyCode: input.currencyCode,
      creditsGranted,
      planGranted,
      verificationStatus: playCheck.verifiedWithPlayApi
        ? 'VERIFIED_PLAY_API'
        : 'PENDING_PLAY_API_CREDENTIALS',
      verifiedAtMs: playCheck.verifiedWithPlayApi ? nowMs : 0,
      createdAtMs: nowMs,
    };

    await Promise.all([
      this.store.savePurchaseTransaction(purchase),
      this.store.saveWallet(updatedWallet),
      this.store.recordWalletTransaction({
        txId: `wtx_${crypto.randomUUID()}`,
        userId: auth.uid,
        type: 'PURCHASE_CREDIT',
        amountDelta: creditsGranted,
        creditBucket: 'PURCHASED',
        balanceAfter: updatedWallet.availableCredits,
        source: `play_${input.productType.toLowerCase()}_${input.productId}`,
        referenceId: purchase.txId,
        createdAtMs: nowMs,
      }),
      incrementAllPeriodReports(this.store, nowMs, {
        subscriptionPurchases: input.productType === 'SUBS' ? 1 : 0,
        inAppPurchases: input.productType === 'INAPP' ? 1 : 0,
        verifiedSubscriptionRevenueUsd: input.productType === 'SUBS' ? verifiedUsd : 0,
        verifiedIapRevenueUsd: input.productType === 'INAPP' ? verifiedUsd : 0,
      }),
    ]);

    return { purchase, wallet: updatedWallet, subscription };
  }

  async recordAdEvent(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<AdvertisingEvent> {
    const auth = requireAuth(authInput);
    const parsed = RecordAdEventSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid ad event');
    }

    const input = parsed.data;
    const nowMs = Date.now();
    // Never award revenue or credits on clicks
    const safeEstimatedUsd =
      input.eventType === 'IMPRESSION' ? roundCurrency(input.estimatedRevenueUsd) : 0;

    const event: AdvertisingEvent = {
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
  async checkAndConsumeAiUsage(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{
    allowed: boolean;
    remainingToday: number;
    dailyLimit: number;
    wallet: UserWallet;
    planTier: PlanTier;
    reason: string;
  }> {
    const auth = requireAuth(authInput);
    const parsed = CheckAndConsumeUsageSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid usage check');
    }

    const nowMs = Date.now();
    const config = await this.store.getConfig();
    const wallet = await this.store.getOrCreateWallet(auth.uid);
    const rawSub = await this.store.getOrCreateSubscription(auth.uid);
    const sub = getEffectiveTierAndExpiry(rawSub, nowMs);
    if (sub.status !== rawSub.status || sub.planTier !== rawSub.planTier) {
      await this.store.saveSubscription(sub);
    }

    const keys = getPeriodKeys(nowMs);
    const usage = await this.store.getDailyUsage(auth.uid, keys.dateKey);
    const usedToday = usage?.generationsUsed ?? 0;
    const dailyLimit = getDailyLimitForTier(config, sub.planTier);
    const cost = parsed.data.creditCost;

    if (usedToday >= dailyLimit) {
      return {
        allowed: false,
        remainingToday: 0,
        dailyLimit,
        wallet,
        planTier: sub.planTier,
        reason: `Daily ${sub.planTier} limit (${dailyLimit}) reached. Upgrade your plan or retry tomorrow.`,
      };
    }

    if (wallet.availableCredits < cost) {
      return {
        allowed: false,
        remainingToday: Math.max(0, dailyLimit - usedToday),
        dailyLimit,
        wallet,
        planTier: sub.planTier,
        reason: `Insufficient credits (${wallet.availableCredits} available, ${cost} needed). Watch a rewarded ad or top up credits.`,
      };
    }

    // Deduct rewardCredits first, then purchasedCredits
    const rewardDebit = Math.min(wallet.rewardCredits, cost);
    const purchasedDebit = cost - rewardDebit;
    const updatedWallet: UserWallet = {
      ...wallet,
      availableCredits: wallet.availableCredits - cost,
      rewardCredits: wallet.rewardCredits - rewardDebit,
      purchasedCredits: wallet.purchasedCredits - purchasedDebit,
      lifetimeSpentCredits: wallet.lifetimeSpentCredits + cost,
      updatedAtMs: nowMs,
    };

    const creditBucket =
      rewardDebit > 0 && purchasedDebit > 0
        ? 'MIXED'
        : rewardDebit > 0
          ? 'REWARD'
          : 'PURCHASED';

    await Promise.all([
      this.store.saveWallet(updatedWallet),
      this.store.recordWalletTransaction({
        txId: `wtx_${crypto.randomUUID()}`,
        userId: auth.uid,
        type: 'USAGE_DEBIT',
        amountDelta: -cost,
        creditBucket,
        balanceAfter: updatedWallet.availableCredits,
        source: parsed.data.featureType,
        referenceId: `use_${keys.dateKey}_${usedToday + 1}`,
        createdAtMs: nowMs,
      }),
      this.store.saveDailyUsage({
        userId: auth.uid,
        dateKey: keys.dateKey,
        generationsUsed: usedToday + 1,
        lastFeatureType: parsed.data.featureType,
        updatedAtMs: nowMs,
      }),
      incrementAllPeriodReports(this.store, nowMs, {
        aiCreditsConsumed: cost,
      }),
    ]);

    return {
      allowed: true,
      remainingToday: Math.max(0, dailyLimit - (usedToday + 1)),
      dailyLimit,
      wallet: updatedWallet,
      planTier: sub.planTier,
      reason: 'Approved',
    };
  }

  async createAffiliateCampaign(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<AffiliateCampaign> {
    const auth = requireAuth(authInput);
    const parsed = CreateAffiliateCampaignSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid campaign');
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
    const campaign: AffiliateCampaign = {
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

  async trackAffiliateClick(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<AffiliateCampaign> {
    const auth = requireAuth(authInput);
    const parsed = TrackAffiliateClickSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid campaignId');
    }

    const campaign = await this.store.getAffiliateCampaign(parsed.data.campaignId);
    if (!campaign) {
      throw new UmeServiceError(404, 'NOT_FOUND', 'Affiliate campaign not found.');
    }
    if (campaign.userId !== auth.uid && !(await isAuthorizedAdmin(this.store, auth))) {
      throw new UmeServiceError(403, 'PERMISSION_DENIED', 'Cannot modify another user campaign.');
    }

    const nowMs = Date.now();
    const updated: AffiliateCampaign = {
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

  async adminRecordAffiliateCommission(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<AffiliateCampaign> {
    await assertAdminAccess(this.store, authInput);
    const parsed = AdminRecordAffiliateCommissionSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid commission');
    }

    const campaign = await this.store.getAffiliateCampaign(parsed.data.campaignId);
    if (!campaign) {
      throw new UmeServiceError(404, 'NOT_FOUND', 'Affiliate campaign not found.');
    }

    const nowMs = Date.now();
    const updated: AffiliateCampaign = {
      ...campaign,
      verifiedConversions: campaign.verifiedConversions + 1,
      verifiedCommissionUsd: roundCurrency(
        campaign.verifiedCommissionUsd + parsed.data.verifiedCommissionUsd
      ),
      updatedAtMs: nowMs,
    };

    await Promise.all([
      this.store.saveAffiliateCampaign(updated),
      this.store.saveAffiliateEvent({
        eventId: `afe_${crypto.randomUUID()}`,
        campaignId: updated.campaignId,
        userId: campaign.userId,
        eventType: 'VERIFIED_COMMISSION',
        verifiedCommissionUsd: roundCurrency(parsed.data.verifiedCommissionUsd),
        providerRef: parsed.data.providerRef,
        createdAtMs: nowMs,
      }),
      incrementAllPeriodReports(this.store, nowMs, {
        verifiedAffiliateCommissionUsd: roundCurrency(parsed.data.verifiedCommissionUsd),
      }),
    ]);

    return updated;
  }

  async listAffiliateCampaigns(
    authInput: UmeAuthContext | null | undefined
  ): Promise<AffiliateCampaign[]> {
    const auth = requireAuth(authInput);
    return this.store.listAffiliateCampaigns(auth.uid, 50);
  }

  async getRevenueDashboard(
    authInput: UmeAuthContext | null | undefined,
    periodType: ReportPeriodType = 'DAILY'
  ): Promise<{
    currentPeriod: RevenueReport;
    dailyReport: RevenueReport;
    weeklyReport: RevenueReport;
    monthlyReport: RevenueReport;
    activeUsers: number;
    premiumSubscribers: number;
    userSummary: {
      availableCredits: number;
      planTier: PlanTier;
      userAdImpressions: number;
      userRewardedCompletions: number;
      userVerifiedPurchasesUsd: number;
      userAffiliateClicks: number;
      userAffiliateCommissionUsd: number;
    };
  }> {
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
    const userVerifiedPurchasesUsd = roundCurrency(
      userPurchases
        .filter((p) => p.verificationStatus === 'VERIFIED_PLAY_API')
        .reduce((acc, p) => acc + p.amountUsd, 0)
    );
    const userAffiliateClicks = userCampaigns.reduce((acc, c) => acc + c.clicks, 0);
    const userAffiliateCommissionUsd = roundCurrency(
      userCampaigns.reduce((acc, c) => acc + c.verifiedCommissionUsd, 0)
    );

    if (!adminFlag) {
      // Regular creators only see their own real connected metrics (zero global leakage, zero invented revenue)
      const userEstimatedAdUsd = roundCurrency(
        userAds
          .filter((e) => e.eventType === 'IMPRESSION')
          .reduce((acc, e) => acc + e.estimatedRevenueUsd, 0)
      );
      const userSubUsd = roundCurrency(
        userPurchases
          .filter((p) => p.verificationStatus === 'VERIFIED_PLAY_API' && p.productType === 'SUBS')
          .reduce((acc, p) => acc + p.amountUsd, 0)
      );
      const userIapUsd = roundCurrency(
        userPurchases
          .filter((p) => p.verificationStatus === 'VERIFIED_PLAY_API' && p.productType === 'INAPP')
          .reduce((acc, p) => acc + p.amountUsd, 0)
      );
      const personalReport: RevenueReport = {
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

    const premiumSubscribers = subs.filter(
      (s) => s.planTier !== 'FREE' && s.status === 'ACTIVE'
    ).length;
    const currentPeriod =
      periodType === 'WEEKLY'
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

  async getAdminOverview(authInput: UmeAuthContext | null | undefined): Promise<{
    config: MonetizationConfig;
    dailyReport: RevenueReport;
    weeklyReport: RevenueReport;
    monthlyReport: RevenueReport;
    activeUsers: number;
    premiumSubscribers: number;
    recentPurchases: PurchaseTransaction[];
    recentRewards: RewardTransaction[];
    recentWalletTransactions: WalletTransaction[];
    subscriptions: UserSubscription[];
    wallets: UserWallet[];
  }> {
    await assertAdminAccess(this.store, authInput);
    const keys = getPeriodKeys(Date.now());
    const [
      config,
      dailyReport,
      weeklyReport,
      monthlyReport,
      activeUsers,
      recentPurchases,
      recentRewards,
      recentWalletTransactions,
      subscriptions,
      wallets,
    ] = await Promise.all([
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

    const premiumSubscribers = subscriptions.filter(
      (s) => s.planTier !== 'FREE' && s.status === 'ACTIVE'
    ).length;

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

  async updateMonetizationConfig(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<MonetizationConfig> {
    const adminAuth = await assertAdminAccess(this.store, authInput);
    const parsed = UpdateMonetizationConfigSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid config');
    }

    const updated: MonetizationConfig = {
      configId: 'global',
      ...parsed.data,
      updatedAtMs: Date.now(),
      updatedByUid: adminAuth.uid,
    };

    await this.store.saveConfig(updated);
    return updated;
  }

  async adminAdjustUser(
    authInput: UmeAuthContext | null | undefined,
    rawBody: unknown
  ): Promise<{ wallet: UserWallet; subscription: UserSubscription }> {
    const adminAuth = await assertAdminAccess(this.store, authInput);
    const parsed = AdminAdjustUserSchema.safeParse(rawBody);
    if (!parsed.success) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid adjustment');
    }

    const { targetUserId, creditDelta, planTier, reason } = parsed.data;
    const nowMs = Date.now();
    const wallet = await this.store.getOrCreateWallet(targetUserId);
    const nextBalance = Math.max(0, wallet.availableCredits + creditDelta);
    const appliedDelta = nextBalance - wallet.availableCredits;

    const updatedWallet: UserWallet = {
      ...wallet,
      availableCredits: nextBalance,
      rewardCredits: Math.max(0, wallet.rewardCredits + (appliedDelta > 0 ? appliedDelta : 0)),
      lifetimeEarnedCredits:
        wallet.lifetimeEarnedCredits + (appliedDelta > 0 ? appliedDelta : 0),
      lifetimeSpentCredits:
        wallet.lifetimeSpentCredits + (appliedDelta < 0 ? Math.abs(appliedDelta) : 0),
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
        lastVerifiedAtMs: nowMs,
      };
      await this.store.saveSubscription(subscription);
    }

    return { wallet: updatedWallet, subscription };
  }
}
