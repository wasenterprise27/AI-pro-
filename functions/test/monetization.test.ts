import test from 'node:test';
import assert from 'node:assert/strict';
import * as crypto from 'crypto';
import { InMemoryUmeStore } from '../src/monetization/store';
import { UmeMonetizationService, UmeServiceError } from '../src/monetization/handlers';
import { verifyAdMobSsvQuery } from '../src/monetization/admobSsvVerifier';
import { processAuthenticatedPost, processSsvCallback } from '../src/monetization/endpoints';
import { DefaultMonetizationConfig } from '../src/monetization/types';
import type { Response } from 'express';

const USER_AUTH = { uid: 'user_123', email: 'creator@example.com', emailVerified: true };
const OTHER_AUTH = { uid: 'user_999', email: 'other@example.com', emailVerified: true };
const ADMIN_AUTH = {
  uid: 'admin_001',
  email: 'stephenampangwapyalenge@gmail.com',
  emailVerified: true,
  isCustomAdminClaim: true,
};

test('Rewarded ad requires completed playback and blocks duplicate nonce or click-only claims', async () => {
  const store = new InMemoryUmeStore();
  const svc = new UmeMonetizationService(store);

  const issued = await svc.issueRewardNonce(USER_AUTH, {
    adUnitId: 'ca-app-pub-3940256099942544/5224354917',
  });
  assert.ok(issued.nonce.length >= 12);
  assert.equal(issued.rewardAmount, 5);

  // Click-only / incomplete playback must fail
  await assert.rejects(
    () =>
      svc.verifyAndCreditRewardedAd(USER_AUTH, {
        nonce: issued.nonce,
        adUnitId: 'ca-app-pub-3940256099942544/5224354917',
        adPlaybackCompleted: false,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'REWARD_NOT_EARNED'
  );

  // Another user stealing the nonce must fail
  await assert.rejects(
    () =>
      svc.verifyAndCreditRewardedAd(OTHER_AUTH, {
        nonce: issued.nonce,
        adUnitId: 'ca-app-pub-3940256099942544/5224354917',
        adPlaybackCompleted: true,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'PERMISSION_DENIED'
  );

  // Valid completion credits wallet once
  const first = await svc.verifyAndCreditRewardedAd(USER_AUTH, {
    nonce: issued.nonce,
    adUnitId: 'ca-app-pub-3940256099942544/5224354917',
    adPlaybackCompleted: true,
    estimatedRevenueUsd: 0.012,
  });
  assert.equal(first.wallet.availableCredits, 15); // 10 starter + 5 reward
  assert.equal(first.wallet.rewardCredits, 15);

  // Replaying same nonce must fail with DUPLICATE_REWARD
  await assert.rejects(
    () =>
      svc.verifyAndCreditRewardedAd(USER_AUTH, {
        nonce: issued.nonce,
        adUnitId: 'ca-app-pub-3940256099942544/5224354917',
        adPlaybackCompleted: true,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'DUPLICATE_REWARD'
  );
});

test('Official Google AdMob SSV ECDSA-SHA256 verification verifies valid signatures and rejects tampered payloads', async () => {
  const { privateKey, publicKey } = crypto.generateKeyPairSync('ec', {
    namedCurve: 'prime256v1',
  });
  const pubPem = publicKey.export({ type: 'spki', format: 'pem' }).toString();

  const unsignedQuery =
    'ad_network=5450213213286189855&ad_unit=1234567890&custom_data=nonce_abc123&reward_amount=5&reward_item=Credits&timestamp=1700000000000&transaction_id=tx_ssv_001&user_id=user_123';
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
  const validResult = await verifyAdMobSsvQuery(fullQuery, async (id) =>
    id === '101' ? pubPem : undefined
  );
  assert.equal(validResult.valid, true);
  assert.equal(validResult.transactionId, 'tx_ssv_001');
  assert.equal(validResult.rewardAmount, 5);

  // Tamper reward_amount -> must reject
  const tamperedQuery = fullQuery.replace('reward_amount=5', 'reward_amount=9999');
  const tamperedResult = await verifyAdMobSsvQuery(tamperedQuery, async (id) =>
    id === '101' ? pubPem : undefined
  );
  assert.equal(tamperedResult.valid, false);
});

test('Play Billing purchase verification prevents duplicate purchase tokens and handles subscription plans & Play API separation', async () => {
  const store = new InMemoryUmeStore();
  const svc = new UmeMonetizationService(store, async (req) => ({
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
  assert.equal(iapRes.wallet.purchasedCredits, 100);
  assert.equal(iapRes.wallet.availableCredits, 110);
  assert.equal(iapRes.purchase.verificationStatus, 'VERIFIED_PLAY_API');

  // Replay of identical purchaseToken must fail
  await assert.rejects(
    () =>
      svc.verifyAndRecordPlayPurchase(USER_AUTH, {
        productId: 'credits_100_pack',
        productType: 'INAPP',
        billingCycle: 'NONE',
        purchaseToken: 'play_token_abcdef_123456',
        packageName: 'com.aistudio.contentgenai.vyrkzp',
        reportedAmountUsd: 4.99,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'DUPLICATE_PURCHASE'
  );

  // Wrong package name rejected
  await assert.rejects(
    () =>
      svc.verifyAndRecordPlayPurchase(USER_AUTH, {
        productId: 'pro_lifetime_access',
        productType: 'INAPP',
        billingCycle: 'LIFETIME',
        purchaseToken: 'play_token_other_pkg_999',
        packageName: 'com.evil.clone',
        reportedAmountUsd: 19.99,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'PACKAGE_MISMATCH'
  );
});

test('UsageControlService enforces daily tier quotas and atomically deducts reward vs purchased credits', async () => {
  const store = new InMemoryUmeStore();
  const svc = new UmeMonetizationService(store);

  // Default user starts with 10 credits & FREE tier (10 daily AI limit)
  const check1 = await svc.checkAndConsumeAiUsage(USER_AUTH, {
    featureType: 'content_generator',
    creditCost: 3,
  });
  assert.equal(check1.allowed, true);
  assert.equal(check1.wallet.availableCredits, 7);
  assert.equal(check1.remainingToday, 9);

  // Exceed remaining credits
  const checkFail = await svc.checkAndConsumeAiUsage(USER_AUTH, {
    featureType: 'video_studio',
    creditCost: 15,
  });
  assert.equal(checkFail.allowed, false);
  assert.match(checkFail.reason, /Insufficient credits/);
});

test('Admin access strictly rejects non-admin users and separates estimated AdMob from verified payment revenue', async () => {
  const store = new InMemoryUmeStore();
  const svc = new UmeMonetizationService(store, async () => ({
    verifiedWithPlayApi: true,
    valid: true,
    reason: 'Verified',
    orderId: 'GPA.9999',
    verifiedAmountUsd: 19.99,
  }));

  await assert.rejects(
    () => svc.getAdminOverview(USER_AUTH),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'PERMISSION_DENIED'
  );

  await assert.rejects(
    () => svc.updateMonetizationConfig(USER_AUTH, DefaultMonetizationConfig),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'PERMISSION_DENIED'
  );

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
  assert.ok(camp.trackedUrl.includes('tag=creator-20'));

  const clicked = await svc.trackAffiliateClick(USER_AUTH, { campaignId: camp.campaignId });
  assert.equal(clicked.clicks, 1);
  assert.equal(clicked.verifiedCommissionUsd, 0);

  // Only admin can record verified affiliate provider commission
  await assert.rejects(
    () =>
      svc.adminRecordAffiliateCommission(USER_AUTH, {
        campaignId: camp.campaignId,
        verifiedCommissionUsd: 12.5,
        providerRef: 'AMZN-ORD-1',
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'PERMISSION_DENIED'
  );

  const commissioned = await svc.adminRecordAffiliateCommission(ADMIN_AUTH, {
    campaignId: camp.campaignId,
    verifiedCommissionUsd: 12.5,
    providerRef: 'AMZN-ORD-1',
  });
  assert.equal(commissioned.verifiedCommissionUsd, 12.5);

  const overview = await svc.getAdminOverview(ADMIN_AUTH);
  assert.equal(overview.dailyReport.estimatedAdMobRevenueUsd, 0.004);
  assert.equal(overview.dailyReport.verifiedIapRevenueUsd, 19.99);
  assert.equal(overview.dailyReport.verifiedAffiliateCommissionUsd, 12.5);
  assert.equal(overview.dailyReport.adImpressions, 1);
});

test('Atomic transactions prevent duplicate reward credits, duplicate Play purchases, and negative AI credit balances under concurrency', async () => {
  const store = new InMemoryUmeStore();
  const svc = new UmeMonetizationService(store, async () => ({
    verifiedWithPlayApi: true,
    valid: true,
    reason: 'Verified',
    orderId: 'GPA.7777-8888',
    verifiedAmountUsd: 4.99,
    currencyCode: 'USD',
  }));

  const issued = await svc.issueRewardNonce(USER_AUTH, {
    adUnitId: 'ca-app-pub-3940256099942544/5224354917',
  });

  const rewardAttempts = await Promise.allSettled([
    svc.verifyAndCreditRewardedAd(USER_AUTH, {
      nonce: issued.nonce,
      adUnitId: 'ca-app-pub-3940256099942544/5224354917',
      adPlaybackCompleted: true,
    }),
    svc.verifyAndCreditRewardedAd(USER_AUTH, {
      nonce: issued.nonce,
      adUnitId: 'ca-app-pub-3940256099942544/5224354917',
      adPlaybackCompleted: true,
    }),
  ]);

  const fulfilledRewards = rewardAttempts.filter((r) => r.status === 'fulfilled');
  const rejectedRewards = rewardAttempts.filter((r) => r.status === 'rejected') as PromiseRejectedResult[];
  assert.equal(fulfilledRewards.length, 1);
  assert.equal(rejectedRewards.length, 1);
  assert.ok(rejectedRewards[0].reason instanceof UmeServiceError);
  assert.equal((rejectedRewards[0].reason as UmeServiceError).code, 'DUPLICATE_REWARD');

  const purchaseAttempts = await Promise.allSettled([
    svc.verifyAndRecordPlayPurchase(USER_AUTH, {
      productId: 'credits_100_pack',
      productType: 'INAPP',
      billingCycle: 'NONE',
      purchaseToken: 'concurrent_token_99999999',
      packageName: 'com.aistudio.contentgenai.vyrkzp',
      reportedAmountUsd: 4.99,
    }),
    svc.verifyAndRecordPlayPurchase(USER_AUTH, {
      productId: 'credits_100_pack',
      productType: 'INAPP',
      billingCycle: 'NONE',
      purchaseToken: 'concurrent_token_99999999',
      packageName: 'com.aistudio.contentgenai.vyrkzp',
      reportedAmountUsd: 4.99,
    }),
  ]);
  assert.equal(purchaseAttempts.filter((r) => r.status === 'fulfilled').length, 1);
  assert.equal(purchaseAttempts.filter((r) => r.status === 'rejected').length, 1);

  const stateBeforeDebit = await svc.getUserState(USER_AUTH);
  assert.equal(stateBeforeDebit.wallet.availableCredits, 115); // 10 starter + 5 reward + 100 purchase

  // Debit attempts exceeding balance must never go negative
  const debits = await Promise.all(
    Array.from({ length: 8 }, () =>
      svc.checkAndConsumeAiUsage(USER_AUTH, {
        featureType: 'video_studio',
        creditCost: 20,
      })
    )
  );
  const allowedDebits = debits.filter((d) => d.allowed);
  assert.equal(allowedDebits.length, 5); // 5 * 20 = 100 <= 115, 6th needs 120 > 115
  const stateAfterDebit = await svc.getUserState(USER_AUTH);
  assert.equal(stateAfterDebit.wallet.availableCredits, 15);
  assert.ok(stateAfterDebit.wallet.availableCredits >= 0);
});

function createMockResponse() {
  const headers: Record<string, string> = {};
  let statusCode = 200;
  let body: unknown = null;
  const res = {
    setHeader(k: string, v: string) {
      headers[k.toLowerCase()] = v;
      return this;
    },
    status(code: number) {
      statusCode = code;
      return this;
    },
    json(payload: unknown) {
      body = payload;
      return this;
    },
  } as unknown as Response;
  return {
    res,
    get statusCode() {
      return statusCode;
    },
    get headers() {
      return headers;
    },
    get body() {
      return body as Record<string, unknown>;
    },
  };
}

test('HTTP endpoint wrappers always emit strict JSON responses for success, auth, method, and server errors', async () => {
  const store = new InMemoryUmeStore();
  const svc = new UmeMonetizationService(store);

  // 1. Wrong HTTP method -> 405 JSON
  const methodMock = createMockResponse();
  await processAuthenticatedPost(
    { method: 'GET', headers: {}, body: {} },
    methodMock.res,
    (s, auth) => s.getUserState(auth),
    { serviceFactory: () => svc, tokenVerifier: async () => USER_AUTH }
  );
  assert.equal(methodMock.statusCode, 405);
  assert.equal(methodMock.headers['content-type'], 'application/json; charset=utf-8');
  assert.equal(methodMock.body.ok, false);

  // 2. Missing bearer token -> 401 JSON (default token verifier)
  const unauthMock = createMockResponse();
  await processAuthenticatedPost(
    { method: 'POST', headers: {}, body: {} },
    unauthMock.res,
    (s, auth) => s.getUserState(auth),
    { serviceFactory: () => svc }
  );
  assert.equal(unauthMock.statusCode, 401);
  assert.equal(unauthMock.headers['content-type'], 'application/json; charset=utf-8');
  assert.equal((unauthMock.body.error as { code: string }).code, 'MISSING_TOKEN');

  // 3. Invalid raw JSON string body -> 400 JSON
  const badJsonMock = createMockResponse();
  await processAuthenticatedPost(
    { method: 'POST', headers: { authorization: 'Bearer ok' }, body: '{not-json' },
    badJsonMock.res,
    (s, auth) => s.getUserState(auth),
    { serviceFactory: () => svc, tokenVerifier: async () => USER_AUTH }
  );
  assert.equal(badJsonMock.statusCode, 400);
  assert.equal((badJsonMock.body.error as { code: string }).code, 'INVALID_JSON');

  // 4. Valid request -> 200 JSON with wallet & config
  const okMock = createMockResponse();
  await processAuthenticatedPost(
    { method: 'POST', headers: { authorization: 'Bearer ok' }, body: '{}' },
    okMock.res,
    (s, auth) => s.getUserState(auth),
    { serviceFactory: () => svc, tokenVerifier: async () => USER_AUTH }
  );
  assert.equal(okMock.statusCode, 200);
  assert.equal(okMock.headers['content-type'], 'application/json; charset=utf-8');
  assert.equal(okMock.body.ok, true);
  assert.equal(
    ((okMock.body.data as { wallet: { availableCredits: number } }).wallet.availableCredits),
    10
  );

  // 5. Unexpected crash -> sanitized 500 JSON (never leaks internal details)
  const errMock = createMockResponse();
  await processAuthenticatedPost(
    { method: 'POST', headers: { authorization: 'Bearer ok' }, body: {} },
    errMock.res,
    async () => {
      throw new Error('Sensitive database stack detail');
    },
    { serviceFactory: () => svc, tokenVerifier: async () => USER_AUTH }
  );
  assert.equal(errMock.statusCode, 500);
  assert.equal((errMock.body.error as { message: string }).message, 'Internal server error.');

  // 6. SSV callback wrong method -> 405 JSON
  const ssvMethodMock = createMockResponse();
  await processSsvCallback({ method: 'POST', originalUrl: '/' }, ssvMethodMock.res, () => svc);
  assert.equal(ssvMethodMock.statusCode, 405);
  assert.equal(ssvMethodMock.headers['content-type'], 'application/json; charset=utf-8');
});

test('Play SUBS purchase with localized NGN 15000 price and unconfigured SKU unlocks PRO tier and credits cleanly', async () => {
  const store = new InMemoryUmeStore();
  const svc = new UmeMonetizationService(store, async () => ({
    verifiedWithPlayApi: true,
    valid: true,
    reason: 'Verified via Google Play Developer API',
    orderId: 'GPA.1500-0NGN-0001',
    verifiedAmountUsd: 15000,
    currencyCode: 'NGN',
    subscriptionStatus: 'ACTIVE',
    autoRenewing: true,
    expiryTimeMs: Date.now() + 30 * 24 * 60 * 60 * 1000,
  }));

  const verified = await svc.verifyAndRecordPlayPurchase(USER_AUTH, {
    productId: 'creator_monthly_15000',
    productType: 'SUBS',
    billingCycle: 'NONE',
    purchaseToken: 'play_ngn_15000_sub_token_abcdef',
    packageName: 'com.aistudio.contentgenai.vyrkzp',
    reportedAmountUsd: 15000,
    currencyCode: 'NGN',
  });

  assert.equal(verified.purchase.planGranted, 'PRO');
  assert.equal(verified.purchase.currencyCode, 'NGN');
  assert.equal(verified.subscription.planTier, 'PRO');
  assert.equal(verified.subscription.billingCycle, 'MONTHLY');
  assert.equal(verified.subscription.status, 'ACTIVE');
  assert.equal(verified.wallet.availableCredits, 260); // 10 starter + 250 Pro allocation
});

test('USD BASIC ($3), STANDARD ($5), and PREMIUM ($10) plans grant exact tiers, prices, limits, and priority flags', async () => {
  const store = new InMemoryUmeStore();
  const svc = new UmeMonetizationService(store, async (req) => ({
    verifiedWithPlayApi: true,
    valid: true,
    reason: 'Play Developer API active',
    orderId: `GPA.${req.productId}`,
    autoRenewing: true,
    expiryTimeMs: Date.now() + 30 * 86400_000,
    subscriptionStatus: 'ACTIVE',
    currencyCode: 'USD',
  }));

  const basicRes = await svc.verifyAndRecordPlayPurchase(USER_AUTH, {
    productId: 'basic_monthly_usd_3',
    productType: 'SUBS',
    billingCycle: 'MONTHLY',
    purchaseToken: 'tok_basic_usd_3_123456',
    packageName: 'com.aistudio.contentgenai.vyrkzp',
    reportedAmountUsd: 3,
    currencyCode: 'USD',
  });
  assert.equal(basicRes.subscription.planTier, 'BASIC');
  assert.equal(basicRes.subscription.priceUsdMonthly, 3);
  assert.equal(basicRes.subscription.priorityProcessing, false);
  const basicState = await svc.getUserState(USER_AUTH);
  assert.equal(basicState.dailyUsage.limit, 50);

  const stdRes = await svc.verifyAndRecordPlayPurchase(OTHER_AUTH, {
    productId: 'standard_monthly_usd_5',
    productType: 'SUBS',
    billingCycle: 'MONTHLY',
    purchaseToken: 'tok_standard_usd_5_123456',
    packageName: 'com.aistudio.contentgenai.vyrkzp',
    reportedAmountUsd: 5,
    currencyCode: 'USD',
  });
  assert.equal(stdRes.subscription.planTier, 'STANDARD');
  assert.equal(stdRes.subscription.priceUsdMonthly, 5);
  assert.equal(stdRes.subscription.priorityProcessing, false);
  const stdState = await svc.getUserState(OTHER_AUTH);
  assert.equal(stdState.dailyUsage.limit, 250);

  // Upgrade USER_AUTH from BASIC ($3) to PREMIUM ($10)
  const premRes = await svc.verifyAndRecordPlayPurchase(USER_AUTH, {
    productId: 'premium_monthly_usd_10',
    productType: 'SUBS',
    billingCycle: 'MONTHLY',
    purchaseToken: 'tok_premium_usd_10_654321',
    packageName: 'com.aistudio.contentgenai.vyrkzp',
    reportedAmountUsd: 10,
    currencyCode: 'USD',
  });
  assert.equal(premRes.subscription.planTier, 'PREMIUM');
  assert.equal(premRes.subscription.priceUsdMonthly, 10);
  assert.equal(premRes.subscription.priorityProcessing, true);
  const premState = await svc.getUserState(USER_AUTH);
  assert.equal(premState.dailyUsage.limit, 2000);
});

test('syncSubscriptionStatus and Play RTDN webhook handle payment holds, cancellations, expiry, and refunds', async () => {
  const store = new InMemoryUmeStore();
  let mockPlayState: {
    status: 'ACTIVE' | 'CANCELLED' | 'ON_HOLD' | 'EXPIRED' | 'REVOKED';
    autoRenewing: boolean;
    expiryOffsetMs: number;
    paymentIssue?: boolean;
  } = {
    status: 'ACTIVE',
    autoRenewing: true,
    expiryOffsetMs: 30 * 86400_000,
  };

  const svc = new UmeMonetizationService(store, async () => ({
    verifiedWithPlayApi: true,
    valid: mockPlayState.status === 'ACTIVE' || mockPlayState.status === 'CANCELLED',
    reason: `Mock state=${mockPlayState.status}`,
    orderId: 'GPA.SYNC-TEST-1',
    autoRenewing: mockPlayState.autoRenewing,
    expiryTimeMs: Date.now() + mockPlayState.expiryOffsetMs,
    subscriptionStatus: mockPlayState.status,
    paymentIssue: mockPlayState.paymentIssue,
    currencyCode: 'USD',
  }));

  await svc.verifyAndRecordPlayPurchase(USER_AUTH, {
    productId: 'premium_monthly_usd_10',
    productType: 'SUBS',
    billingCycle: 'MONTHLY',
    purchaseToken: 'tok_rtdn_premium_001',
    packageName: 'com.aistudio.contentgenai.vyrkzp',
    reportedAmountUsd: 10,
    currencyCode: 'USD',
  });

  // 1. User cancels but period still active -> keeps PREMIUM until period end
  mockPlayState = { status: 'CANCELLED', autoRenewing: false, expiryOffsetMs: 5 * 86400_000 };
  const canceledSync = await svc.syncSubscriptionStatus(USER_AUTH);
  assert.equal(canceledSync.subscription.status, 'CANCELLED');
  assert.equal(canceledSync.subscription.autoRenewing, false);
  assert.equal(canceledSync.subscription.planTier, 'PREMIUM');

  // 2. Payment failure -> ON_HOLD restricts entitlements to FREE immediately
  mockPlayState = {
    status: 'ON_HOLD',
    autoRenewing: true,
    expiryOffsetMs: 5 * 86400_000,
    paymentIssue: true,
  };
  const holdSync = await svc.syncSubscriptionStatus(USER_AUTH);
  assert.equal(holdSync.subscription.status, 'ON_HOLD');
  assert.equal(holdSync.subscription.paymentIssue, true);
  assert.equal(holdSync.subscription.planTier, 'FREE');
  assert.equal(holdSync.subscription.priorityProcessing, false);

  // 3. Recovered -> restores PREMIUM
  mockPlayState = { status: 'ACTIVE', autoRenewing: true, expiryOffsetMs: 30 * 86400_000 };
  const recoveredSync = await svc.syncSubscriptionStatus(USER_AUTH);
  assert.equal(recoveredSync.subscription.planTier, 'PREMIUM');
  assert.equal(recoveredSync.subscription.priorityProcessing, true);

  // 4. Play RTDN voidedPurchaseNotification (refund) revokes subscription & marks transaction REFUNDED_REVOKED
  const pubsubData = Buffer.from(
    JSON.stringify({
      packageName: 'com.aistudio.contentgenai.vyrkzp',
      voidedPurchaseNotification: {
        purchaseToken: 'tok_rtdn_premium_001',
        orderId: 'GPA.SYNC-TEST-1',
      },
    }),
    'utf8'
  ).toString('base64');

  const rtdnRes = await svc.handlePlayRtdnNotification({ message: { data: pubsubData } });
  assert.equal(rtdnRes.processed, true);
  assert.equal(rtdnRes.userId, USER_AUTH.uid);
  assert.equal(rtdnRes.status, 'REVOKED');

  const postRefundState = await svc.getUserState(USER_AUTH);
  assert.equal(postRefundState.subscription.status, 'REVOKED');
  assert.equal(postRefundState.subscription.planTier, 'FREE');
  assert.equal(postRefundState.purchases[0].verificationStatus, 'REFUNDED_REVOKED');
});

test('Canonical endpoints creditReward, getWalletBalance, getTransactionHistory, purchaseCredits, verifyGooglePlayPurchase enforce strict server verification', async () => {
  const store = new InMemoryUmeStore();
  // 1. Missing Play API credentials must strictly block granting credits or subscriptions (503 PLAY_API_VERIFICATION_REQUIRED)
  const unconfiguredPlaySvc = new UmeMonetizationService(store, async () => ({
    verifiedWithPlayApi: false,
    valid: false,
    reason: 'ANDROID_PUBLISHER_SERVICE_ACCOUNT_JSON is not configured on this server.',
  }));

  await assert.rejects(
    () =>
      unconfiguredPlaySvc.purchaseCredits(USER_AUTH, {
        productId: 'credits_100_pack',
        purchaseToken: 'play_unverified_pack_token_1',
        packageName: 'com.aistudio.contentgenai.vyrkzp',
        reportedAmountUsd: 4.99,
      }),
    (err: unknown) =>
      err instanceof UmeServiceError &&
      err.statusCode === 503 &&
      err.code === 'PLAY_API_VERIFICATION_REQUIRED'
  );

  // Confirm wallet remained at starter balance (10)
  const balanceBefore = await unconfiguredPlaySvc.getWalletBalance(USER_AUTH);
  assert.equal(balanceBefore.wallet.availableCredits, 10);
  assert.equal(balanceBefore.wallet.purchasedCredits, 0);

  // 2. Verified Play API allows purchaseCredits for credit pack SKUs and rejects subscription SKUs
  const svc = new UmeMonetizationService(store, async (req) => ({
    verifiedWithPlayApi: true,
    valid: true,
    reason: 'Verified via Google Play Developer API',
    orderId: `GPA.${req.productId}`,
    verifiedAmountUsd: req.productId === 'credits_100_pack' ? 4.99 : 3.0,
    currencyCode: 'USD',
    subscriptionStatus: req.productType === 'SUBS' ? 'ACTIVE' : undefined,
    autoRenewing: req.productType === 'SUBS',
    expiryTimeMs: Date.now() + 30 * 86400_000,
  }));

  await assert.rejects(
    () =>
      svc.purchaseCredits(USER_AUTH, {
        productId: 'basic_monthly_usd_3',
        purchaseToken: 'play_wrong_sku_for_credits_1',
        packageName: 'com.aistudio.contentgenai.vyrkzp',
        reportedAmountUsd: 3.0,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'INVALID_CREDIT_PRODUCT'
  );

  const creditPurchase = await svc.purchaseCredits(USER_AUTH, {
    productId: 'credits_100_pack',
    purchaseToken: 'play_credits_pack_verified_1234',
    packageName: 'com.aistudio.contentgenai.vyrkzp',
    reportedAmountUsd: 4.99,
  });
  assert.equal(creditPurchase.wallet.purchasedCredits, 100);
  assert.equal(creditPurchase.wallet.availableCredits, 110);

  // 3. verifyGooglePlayPurchase verifies subscriptions cleanly
  const subPurchase = await svc.verifyGooglePlayPurchase(USER_AUTH, {
    productId: 'basic_monthly_usd_3',
    productType: 'SUBS',
    billingCycle: 'MONTHLY',
    purchaseToken: 'play_basic_sub_verified_5678',
    packageName: 'com.aistudio.contentgenai.vyrkzp',
    reportedAmountUsd: 3.0,
  });
  assert.equal(subPurchase.subscription.planTier, 'BASIC');
  assert.equal(subPurchase.wallet.availableCredits, 210); // 110 + 100 basic grant

  // 4. issueRewardNonce + creditReward grants +5 credits once and blocks replay
  const nonceRes = await svc.issueRewardNonce(USER_AUTH, {
    adUnitId: 'ca-app-pub-3940256099942544/5224354917',
  });
  const rewardRes = await svc.creditReward(USER_AUTH, {
    nonce: nonceRes.nonce,
    adPlaybackCompleted: true,
    estimatedRevenueUsd: 0.015,
  });
  assert.equal(rewardRes.wallet.rewardCredits, 15);
  assert.equal(rewardRes.wallet.availableCredits, 215);

  await assert.rejects(
    () =>
      svc.creditReward(USER_AUTH, {
        nonce: nonceRes.nonce,
        adPlaybackCompleted: true,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'DUPLICATE_REWARD'
  );

  // 5. Consume usage & verify getWalletBalance + filtered getTransactionHistory
  await svc.checkAndConsumeAiUsage(USER_AUTH, {
    featureType: 'content_generator',
    creditCost: 2,
  });
  const finalBalance = await svc.getWalletBalance(USER_AUTH);
  assert.equal(finalBalance.wallet.availableCredits, 213);

  const rewardHistory = await svc.getTransactionHistory(USER_AUTH, { filter: 'REWARD', limit: 20 });
  assert.equal(rewardHistory.transactions.length, 1);
  assert.equal(rewardHistory.transactions[0].type, 'REWARD_CREDIT');

  const purchaseHistory = await svc.getTransactionHistory(USER_AUTH, { filter: 'PURCHASE', limit: 20 });
  assert.equal(purchaseHistory.transactions.length, 2);

  const usageHistory = await svc.getTransactionHistory(USER_AUTH, { filter: 'USAGE', limit: 20 });
  assert.equal(usageHistory.transactions.length, 1);
  assert.equal(usageHistory.transactions[0].type, 'USAGE_DEBIT');

  // 6. Expired nonce (>10 minutes) must be rejected
  const staleNonce = 'stale_nonce_1234567890';
  await store.createRewardNonce({
    rewardId: 'rew_stale_001',
    userId: USER_AUTH.uid,
    nonce: staleNonce,
    ssvTransactionId: '',
    adUnitId: 'ca-app-pub-3940256099942544/5224354917',
    rewardAmount: 5,
    status: 'PENDING',
    verificationMethod: 'PENDING',
    createdAtMs: Date.now() - 11 * 60 * 1000,
    verifiedAtMs: 0,
  });
  await assert.rejects(
    () =>
      svc.verifyAndCreditRewardedAd(USER_AUTH, {
        nonce: staleNonce,
        adUnitId: 'ca-app-pub-3940256099942544/5224354917',
        adPlaybackCompleted: true,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'NONCE_EXPIRED'
  );
});

test('Standalone AdMob SSV callback credits atomically, respects daily cap, and prevents replay', async () => {
  const { privateKey, publicKey } = crypto.generateKeyPairSync('ec', {
    namedCurve: 'prime256v1',
  });
  const pubPem = publicKey.export({ type: 'spki', format: 'pem' }).toString();

  const store = new InMemoryUmeStore();
  const svc = new UmeMonetizationService(store, undefined, async (id) =>
    id === '101' ? pubPem : undefined
  );

  const signQuery = (unsigned: string) => {
    const signer = crypto.createSign('SHA256');
    signer.update(Buffer.from(unsigned, 'utf8'));
    signer.end();
    const sig = signer
      .sign(privateKey)
      .toString('base64')
      .replace(/\+/g, '-')
      .replace(/\//g, '_')
      .replace(/=+$/g, '');
    return `${unsigned}&signature=${sig}&key_id=101`;
  };

  const q1 = signQuery(
    `ad_network=5450213213286189855&ad_unit=1234567890&reward_amount=5&reward_item=Credits&timestamp=${Date.now()}&transaction_id=ssv_standalone_001&user_id=${USER_AUTH.uid}`
  );

  const first = await svc.handleAdMobSsvCallback(q1);
  assert.equal(first.verified, true);

  const balanceAfterFirst = await svc.getWalletBalance(USER_AUTH);
  assert.equal(balanceAfterFirst.wallet.availableCredits, 15);

  // Replay exact SSV callback -> idempotent, no extra credit
  const second = await svc.handleAdMobSsvCallback(q1);
  assert.equal(second.verified, true);
  assert.match(second.message, /Duplicate/);

  const balanceAfterSecond = await svc.getWalletBalance(USER_AUTH);
  assert.equal(balanceAfterSecond.wallet.availableCredits, 15);
});



