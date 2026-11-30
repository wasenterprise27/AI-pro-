import test from 'node:test';
import assert from 'node:assert/strict';
import * as crypto from 'crypto';
import { InMemoryUmeStore } from '../src/monetization/store';
import { UmeMonetizationService, UmeServiceError } from '../src/monetization/handlers';
import { verifyAdMobSsvQuery } from '../src/monetization/admobSsvVerifier';
import { DefaultMonetizationConfig } from '../src/monetization/types';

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
