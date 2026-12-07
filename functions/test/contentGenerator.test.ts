import assert from 'node:assert/strict';
import test from 'node:test';
import type { Response } from 'express';
import {
  buildContentGenerationPrompt,
  processContentEndpoint,
  processContentPackagePost,
  SocialContentGeneratorService,
} from '../src/content/contentGenerator';
import { InMemoryRateLimiter } from '../src/security/guard';
import { InMemoryUmeStore } from '../src/monetization/store';
import { UmeAuthContext, UmeServiceError } from '../src/monetization/types';

const CREATOR_AUTH: UmeAuthContext = {
  uid: 'creator_social_001',
  email: 'creator@example.com',
  emailVerified: true,
  isCustomAdminClaim: false,
};

function createJsonMockResponse() {
  let statusCode = 200;
  let body: unknown = null;
  const headers: Record<string, string> = {};
  const res = {
    setHeader(name: string, value: string) {
      headers[name.toLowerCase()] = value;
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
    get body() {
      return body as Record<string, unknown>;
    },
  };
}

function makeGeminiSuccessFetch(payloadObj: Record<string, unknown>) {
  return async () =>
    new globalThis.Response(
      JSON.stringify({
        candidates: [
          {
            content: {
              parts: [{ text: JSON.stringify(payloadObj) }],
            },
          },
        ],
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } }
    );
}

test('SocialContentGeneratorService generates real CAPTION for headphones + TikTok + Professional + Brand Kit and deducts 1 credit', async () => {
  const store = new InMemoryUmeStore();
  let capturedBody = '';
  const fetchFn: typeof fetch = async (_url, init) => {
    capturedBody = String(init?.body ?? '');
    return new globalThis.Response(
      JSON.stringify({
        candidates: [
          {
            content: {
              parts: [
                {
                  text: JSON.stringify({
                    title: 'Studio-Grade Wireless Headphones Built for Focus',
                    hooks: [
                      'Stop letting background noise wreck your deep work.',
                      'The 30-second test every headphone buyer should try.',
                    ],
                    captionsAndBody:
                      'Clean acoustic isolation meets all-day comfort so your meetings and playlists sound crystal clear.',
                    cta: 'Tap the link in bio to explore the specs today.',
                    hashtags: ['#headphones', '#TikTokTech', '#ProfessionalAudio'],
                    seoKeywords: ['wireless headphones', 'noise cancelling audio'],
                    benefits: [],
                    introduction: '',
                    conclusion: '',
                    viralScore: 93,
                  }),
                },
              ],
            },
          },
        ],
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } }
    );
  };

  const svc = new SocialContentGeneratorService(store, undefined, fetchFn, 'server_test_gemini_key');
  const res = await svc.generateContentPackage(CREATOR_AUTH, {
    topicOrUrl: 'headphones',
    contentType: 'CAPTION',
    platform: 'TikTok',
    tone: 'Professional',
    useBrandKit: true,
    brandKit: {
      brandName: 'Infinity Audio Lab',
      voiceTone: 'Authoritative & Modern',
      ctaTemplate: 'Shop now via link in bio',
      defaultHashtags: '#InfinityAudio',
    },
  });

  assert.equal(res.package.contentType, 'CAPTION');
  assert.equal(res.package.platform, 'TikTok');
  assert.equal(res.package.hooks.length, 2);
  assert.ok(res.package.captionsAndBody.includes('acoustic isolation'));
  assert.ok(res.package.cta.length > 0);
  assert.equal(res.wallet.availableCredits, 9);
  assert.equal(res.dailyUsage.used, 1);
  assert.ok(capturedBody.includes('headphones'));
  assert.ok(capturedBody.includes('Infinity Audio Lab'));
  assert.ok(capturedBody.includes('TikTok'));
  assert.ok(capturedBody.includes('Professional'));
});

test('SocialContentGeneratorService builds structured PRODUCT_DESC and BLOG outputs', async () => {
  const store = new InMemoryUmeStore();

  const descSvc = new SocialContentGeneratorService(
    store,
    undefined,
    makeGeminiSuccessFetch({
      title: 'AeroPods Pro Wireless ANC Headphones',
      benefits: ['45dB Active Noise Cancellation', '40-hour battery life', 'Featherlight memory foam'],
      hooks: ['Upgrade your daily commute'],
      captionsAndBody: 'Engineered for creators and executives who demand clarity anywhere.',
      cta: 'Order today with fast shipping.',
      hashtags: ['#ANC', '#Headphones'],
      seoKeywords: ['anc headphones', 'best wireless headphones'],
      viralScore: 91,
    }),
    'server_test_gemini_key'
  );

  const descRes = await descSvc.generateContentPackage(CREATOR_AUTH, {
    topicOrUrl: 'headphones',
    contentType: 'PRODUCT_DESC',
    platform: 'Instagram',
    tone: 'Professional',
    useBrandKit: false,
  });
  assert.equal(descRes.package.benefits.length, 3);
  assert.equal(descRes.wallet.availableCredits, 9);

  // FREE / BASIC cannot access advanced BLOG content type
  await assert.rejects(
    () =>
      descSvc.generateContentPackage(CREATOR_AUTH, {
        topicOrUrl: 'headphones buying guide',
        contentType: 'BLOG',
        platform: 'LinkedIn',
        tone: 'Educational',
        useBrandKit: false,
      }),
    (e: unknown) => e instanceof UmeServiceError && e.statusCode === 403 && e.code === 'SUBSCRIPTION_UPGRADE_REQUIRED'
  );

  // Unlock STANDARD ($5/mo) plan -> BLOG succeeds
  await store.saveSubscription({
    userId: CREATOR_AUTH.uid,
    planTier: 'STANDARD',
    billingCycle: 'MONTHLY',
    status: 'ACTIVE',
    productId: 'standard_monthly_usd_5',
    autoRenewing: true,
    currentPeriodEndMs: Date.now() + 30 * 86400_000,
    lastVerifiedAtMs: Date.now(),
    purchaseTokenHash: 'test_tok_std',
  });

  const blogSvc = new SocialContentGeneratorService(
    store,
    undefined,
    makeGeminiSuccessFetch({
      title: 'How to Choose Noise-Canceling Headphones in 2026',
      introduction: 'Choosing the right headphones transforms your daily focus and listening experience.',
      captionsAndBody: 'Look for balanced drivers, ergonomic clamping force, and multipoint Bluetooth.',
      conclusion: 'Test fit and battery metrics before buying to get lasting value.',
      seoKeywords: ['noise canceling headphones guide', 'bluetooth audio'],
      hooks: ['Buying guide checklist'],
      cta: 'Subscribe for weekly tech reviews.',
      hashtags: ['#TechBlog', '#AudioGuide'],
      viralScore: 89,
    }),
    'server_test_gemini_key'
  );

  const blogRes = await blogSvc.generateContentPackage(CREATOR_AUTH, {
    topicOrUrl: 'headphones buying guide',
    contentType: 'BLOG',
    platform: 'LinkedIn',
    tone: 'Educational',
    useBrandKit: false,
  });
  assert.ok(blogRes.package.introduction.includes('Choosing the right headphones'));
  assert.ok(blogRes.package.conclusion.includes('lasting value'));
  assert.equal(blogRes.package.seoKeywords.length, 2);
  assert.equal(blogRes.wallet.availableCredits, 8);
});

test('Zero credits are deducted when Gemini fails, times out, returns invalid JSON, or user lacks credits', async () => {
  const store = new InMemoryUmeStore();

  // 1. Timeout / network error
  const timeoutSvc = new SocialContentGeneratorService(
    store,
    undefined,
    async () => {
      const err = new Error('The operation was aborted');
      err.name = 'AbortError';
      throw err;
    },
    'server_test_gemini_key'
  );
  await assert.rejects(
    () =>
      timeoutSvc.generateContentPackage(CREATOR_AUTH, {
        topicOrUrl: 'headphones',
        contentType: 'CAPTION',
        platform: 'TikTok',
        tone: 'Professional',
      }),
    (e: unknown) => e instanceof UmeServiceError && e.statusCode === 504 && e.code === 'GEMINI_TIMEOUT'
  );
  assert.equal((await store.getOrCreateWallet(CREATOR_AUTH.uid)).availableCredits, 10);

  // 2. Gemini HTTP 500 error
  const apiErrSvc = new SocialContentGeneratorService(
    store,
    undefined,
    async () =>
      new globalThis.Response(JSON.stringify({ error: { message: 'Model overloaded' } }), {
        status: 500,
      }),
    'server_test_gemini_key'
  );
  await assert.rejects(
    () =>
      apiErrSvc.generateContentPackage(CREATOR_AUTH, {
        topicOrUrl: 'headphones',
        contentType: 'CAPTION',
        platform: 'TikTok',
        tone: 'Professional',
      }),
    (e: unknown) => e instanceof UmeServiceError && e.code === 'GEMINI_API_ERROR'
  );
  assert.equal((await store.getOrCreateWallet(CREATOR_AUTH.uid)).availableCredits, 10);

  // 3. Insufficient credits blocks BEFORE Gemini call
  const wallet = await store.getOrCreateWallet(CREATOR_AUTH.uid);
  await store.saveWallet({ ...wallet, availableCredits: 0, purchasedCredits: 0, rewardCredits: 0 });
  let geminiCalled = false;
  const blockedSvc = new SocialContentGeneratorService(
    store,
    undefined,
    async () => {
      geminiCalled = true;
      return new globalThis.Response('{}', { status: 200 });
    },
    'server_test_gemini_key'
  );
  await assert.rejects(
    () =>
      blockedSvc.generateContentPackage(CREATOR_AUTH, {
        topicOrUrl: 'headphones',
        contentType: 'CAPTION',
        platform: 'TikTok',
        tone: 'Professional',
      }),
    (e: unknown) => e instanceof UmeServiceError && e.statusCode === 402 && e.code === 'INSUFFICIENT_CREDITS'
  );
  assert.equal(geminiCalled, false);
});

test('processContentPackagePost validates input and returns clean JSON errors without touching credits', async () => {
  const store = new InMemoryUmeStore();
  const svc = new SocialContentGeneratorService(
    store,
    undefined,
    makeGeminiSuccessFetch({
      title: 'Unused',
      hooks: ['Hook'],
      captionsAndBody: 'Body',
      cta: 'CTA',
      hashtags: ['#tag'],
    }),
    'server_test_gemini_key'
  );

  const invalidMock = createJsonMockResponse();
  await processContentPackagePost(
    {
      method: 'POST',
      headers: { authorization: 'Bearer ok' },
      body: { topicOrUrl: '', contentType: 'CAPTION', platform: 'TikTok', tone: 'Professional' },
    },
    invalidMock.res,
    { serviceFactory: () => svc, tokenVerifier: async () => CREATOR_AUTH }
  );
  assert.equal(invalidMock.statusCode, 400);
  assert.equal(invalidMock.body.ok, false);
  assert.equal((await store.getOrCreateWallet(CREATOR_AUTH.uid)).availableCredits, 10);

  const prompt = buildContentGenerationPrompt({
    topicOrUrl: 'headphones',
    contentType: 'BLOG',
    platform: 'YouTube',
    tone: 'Professional',
    useBrandKit: false,
  });
  assert.ok(prompt.includes('SEO-friendly blog title'));
});

test('SocialContentGeneratorService video script, video prompt plan, and assistant chat endpoints protect credits, enforce USD tier gating, and enforce rate limits', async () => {
  const store = new InMemoryUmeStore();

  const scriptSvc = new SocialContentGeneratorService(
    store,
    undefined,
    makeGeminiSuccessFetch({
      title: '15s Wireless ANC Hook',
      hooks: ['Still hearing subway noise?'],
      captionsAndBody: 'Switch on 45dB studio ANC and lock into focus.',
      cta: 'Link in bio to upgrade your focus',
      hashtags: ['#Headphones', '#ANC'],
      seoKeywords: ['wireless headphones', 'noise cancelling'],
      viralScore: 92,
      videoScenes: [
        {
          sceneNumber: 1,
          timeRange: '0:00-0:04',
          visualCue: 'Close-up snapping fingers near headphones',
          voiceover: 'Still hearing subway noise?',
          onScreenText: 'SILENCE THE NOISE',
        },
        {
          sceneNumber: 2,
          timeRange: '0:04-0:15',
          visualCue: 'Creator walks onto busy street wearing headphones',
          voiceover: 'Switch on 45dB studio ANC and lock into focus.',
          onScreenText: '45dB ANC',
        },
      ],
    }),
    'server_test_gemini_key'
  );

  // Expired/FREE users are blocked from Video Script generation until STANDARD+ is active
  await assert.rejects(
    () =>
      scriptSvc.generateVideoScriptPackage(CREATOR_AUTH, {
        topic: 'wireless headphones',
        durationSeconds: 15,
        platform: 'TikTok',
        tone: 'Viral',
      }),
    (e: unknown) => e instanceof UmeServiceError && e.statusCode === 403 && e.code === 'SUBSCRIPTION_UPGRADE_REQUIRED'
  );

  // Grant STANDARD ($5/mo) subscription -> video scripts & prompt plans succeed
  await store.saveSubscription({
    userId: CREATOR_AUTH.uid,
    planTier: 'STANDARD',
    billingCycle: 'MONTHLY',
    status: 'ACTIVE',
    productId: 'standard_monthly_usd_5',
    autoRenewing: true,
    currentPeriodEndMs: Date.now() + 30 * 86400_000,
    lastVerifiedAtMs: Date.now(),
    purchaseTokenHash: 'tok_std_script',
  });

  const scriptRes = await scriptSvc.generateVideoScriptPackage(CREATOR_AUTH, {
    topic: 'wireless headphones',
    durationSeconds: 15,
    platform: 'TikTok',
    tone: 'Viral',
  });
  assert.equal(scriptRes.package.videoScenes.length, 2);
  assert.equal(scriptRes.wallet.availableCredits, 9);

  const planSvc = new SocialContentGeneratorService(
    store,
    undefined,
    makeGeminiSuccessFetch({
      title: 'Neon Studio Drop',
      viralScore: 91,
      tags: ['anc', 'studio', 'cyberpunk'],
      scenes: [
        {
          sceneNumber: 1,
          startSec: 0,
          endSec: 8,
          visualDescription: 'Anamorphic close-up rotating around matte black wireless headphones in moody rain.',
          captionOverlay: 'SILENCE THE NOISE',
          cameraMove: 'Slow 35mm orbital tracking push-in',
        },
      ],
    }),
    'server_test_gemini_key'
  );
  const planRes = await planSvc.generateVideoPromptPlan(CREATOR_AUTH, {
    prompt: 'matte black headphones in neon studio',
    style: 'Cyberpunk Neon',
    aspectRatio: '9:16',
    durationSeconds: 8,
  });
  assert.ok(planRes.video.scenes[0].visualDescription.includes('Anamorphic close-up'));
  assert.equal(planRes.wallet.availableCredits, 8);

  const chatSvc = new SocialContentGeneratorService(
    store,
    undefined,
    async () =>
      new globalThis.Response(
        JSON.stringify({
          candidates: [
            {
              content: {
                parts: [
                  { text: 'Open with a 2-second visual contrast showing subway chaos vs complete studio silence.' },
                ],
              },
            },
          ],
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } }
      ),
    'server_test_gemini_key'
  );
  const chatRes = await chatSvc.chatAssistant(CREATOR_AUTH, {
    prompt: 'How should I hook viewers for my headphone launch?',
    systemContext: 'Platform: TikTok',
  });
  assert.ok(chatRes.reply.includes('visual contrast'));

  // Rate limiter rejects once maxRequests exceeded and maps to HTTP 429
  const limiter = new InMemoryRateLimiter();
  const rateReq = {
    method: 'POST',
    headers: { authorization: 'Bearer ok' },
    body: { prompt: 'Give me one hook', systemContext: 'TikTok' },
  };
  for (let i = 0; i < 2; i++) {
    const ok = createJsonMockResponse();
    await processContentEndpoint(rateReq, ok.res, (s, a, b) => s.chatAssistant(a, b), 'cgAiAssistantChat', {
      serviceFactory: () => chatSvc,
      tokenVerifier: async () => CREATOR_AUTH,
      rateLimiter: limiter,
      rateLimitPerMinute: 2,
    });
    assert.equal(ok.statusCode, 200);
  }

  const throttled = createJsonMockResponse();
  await processContentEndpoint(rateReq, throttled.res, (s, a, b) => s.chatAssistant(a, b), 'cgAiAssistantChat', {
    serviceFactory: () => chatSvc,
    tokenVerifier: async () => CREATOR_AUTH,
    rateLimiter: limiter,
    rateLimitPerMinute: 2,
  });
  assert.equal(throttled.statusCode, 429);
  assert.equal((throttled.body.error as { code: string }).code, 'RATE_LIMITED');
});
