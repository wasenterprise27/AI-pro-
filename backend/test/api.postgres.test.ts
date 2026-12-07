import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import type { AddressInfo } from 'node:net';
import { loadConfig } from '../src/config.js';
import { buildPgPoolConfig } from '../src/db/pool.js';
import { resolveMigrationsDir } from '../src/db/migrate.js';
import { createApp } from '../src/app.js';
import { InMemoryTaskStore } from '../src/store/taskStore.js';
import { InMemoryAppStore } from '../src/store/inMemoryAppStore.js';
import { GeminiService } from '../src/services/geminiService.js';

async function startApiTestServer() {
  const config = loadConfig({
    NODE_ENV: 'test',
    PORT: '8080',
    GCP_PROJECT_ID: 'praxis-zoo-501206-t0',
    GCP_REGION: 'europe-west2',
    FIREBASE_PROJECT_ID: 'project-72348341-7835-4323-a34',
    GEMINI_API_KEY: 'server-secret-gemini-key',
    ADMIN_EMAILS: 'stephenampangwapyalenge@gmail.com',
    ALLOW_IN_MEMORY_FALLBACK: 'true',
  });

  const mockFetch: typeof fetch = async (_input, init) => {
    const body = JSON.parse(String(init?.body ?? '{}')) as {
      contents?: Array<{ parts?: Array<{ text?: string }> }>;
    };
    const prompt = body.contents?.[0]?.parts?.[0]?.text ?? '';

    let payload: Record<string, unknown>;
    if (prompt.includes('videoScenes')) {
      payload = {
        title: '30s Creator Growth Script',
        hooks: ['Stop editing manually!'],
        captionsAndBody: 'Quick 30s script breakdown.',
        cta: 'Save this post',
        hashtags: ['#AIPro001'],
        seoKeywords: ['video script'],
        viralScore: 93,
        videoScenes: [
          {
            sceneNumber: 1,
            durationSeconds: 5,
            visualCue: 'Creator holding phone',
            voiceover: 'Stop wasting 3 hours editing.',
            onScreenText: 'STOP EDITING',
          },
        ],
      };
    } else if (prompt.includes('storyboardScenes')) {
      payload = {
        title: 'Director Launch Ad',
        productionNotes: 'Warm rim lighting and crisp voiceover.',
        storyboardScenes: [
          {
            sceneNumber: 1,
            durationSeconds: 6,
            cameraAngle: '35mm Dolly Push',
            lighting: 'Golden Hour',
            transition: 'Whip Pan',
            visualPrompt: 'Studio desk setup',
            voiceover: 'Meet your AI director.',
            onScreenText: 'AI DIRECTOR',
            musicCue: 'Lo-fi bass drop',
          },
        ],
      };
    } else if (prompt.includes('tiktokScript')) {
      payload = {
        title: 'Pro Studio Mic Affiliate Bundle',
        productDescription: 'Broadcast condenser microphone.',
        salesCopy: 'Upgrade your creator audio in 60 seconds.',
        tiktokScript: 'If your audio sounds echoey, watch this...',
        facebookPost: 'Creators: crisp audio converts 2x better.',
        instagramCaption: 'Studio voice anywhere.',
        youtubeDescription: 'Full mic setup guide.',
        seoKeywords: ['creator mic', 'podcast usb mic'],
      };
    } else if (prompt.includes('startSec')) {
      payload = {
        title: 'Veo 2 Product Showcase',
        viralScore: 92,
        tags: ['#Veo2', '#AIPro001'],
        scenes: [
          {
            sceneNumber: 1,
            startSec: 0,
            endSec: 6,
            visualDescription: 'Slow orbit around matte black headphones',
            captionOverlay: 'PURE FOCUS',
            cameraMove: 'Orbital 360',
          },
        ],
      };
    } else {
      payload = {
        title: 'Viral Creator Copy',
        hooks: ['Most creators miss this 1 trick'],
        benefits: ['Save 4 hours daily'],
        introduction: 'Short intro.',
        captionsAndBody: 'High-retention caption body.',
        conclusion: 'Try it today.',
        cta: 'Tap link in bio',
        hashtags: ['#ContentCreator', '#AIPro001'],
        seoKeywords: ['viral captions'],
        viralScore: 91,
      };
    }

    return new Response(
      JSON.stringify({
        candidates: [{ content: { parts: [{ text: JSON.stringify(payload) }] } }],
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } }
    );
  };

  const taskStore = new InMemoryTaskStore();
  const appStore = new InMemoryAppStore();
  const geminiService = new GeminiService(config, mockFetch);

  const app = createApp({
    config,
    taskStore,
    appStore,
    geminiService,
    tokenVerifier: async (token: string) => {
      if (token === 'admin-token') {
        return { uid: 'admin_uid', email: 'stephenampangwapyalenge@gmail.com' };
      }
      if (token === 'user-token') {
        return { uid: 'creator_uid', email: 'creator@example.com' };
      }
      throw new Error('Unauthorized');
    },
  });

  const server = await new Promise<import('node:http').Server>((resolve) => {
    const s = app.listen(0, '127.0.0.1', () => resolve(s));
  });
  const address = server.address() as AddressInfo;
  return {
    baseUrl: `http://127.0.0.1:${address.port}`,
    close: () =>
      new Promise<void>((resolve, reject) => {
        server.close((err) => (err ? reject(err) : resolve()));
      }),
  };
}

test('Cloud SQL pool builder configures Cloud Run Unix socket and TCP modes cleanly', () => {
  const socketConfig = loadConfig({
    GCP_PROJECT_ID: 'praxis-zoo-501206-t0',
    GCP_REGION: 'europe-west2',
    INSTANCE_CONNECTION_NAME: 'praxis-zoo-501206-t0:europe-west2:ai-pro-oo1-db',
    DB_NAME: 'ai_pro_oo1',
    DB_USER: 'ai_pro_oo1_user',
    DB_PASSWORD: 'super-secret-password',
  });
  const builtSocket = buildPgPoolConfig(socketConfig);
  assert.ok(builtSocket);
  assert.equal(builtSocket.connectionMode, 'unix_socket');
  assert.equal(
    builtSocket.poolConfig.host,
    '/cloudsql/praxis-zoo-501206-t0:europe-west2:ai-pro-oo1-db'
  );
  assert.equal(builtSocket.poolConfig.database, 'ai_pro_oo1');
  assert.equal(builtSocket.poolConfig.user, 'ai_pro_oo1_user');

  const tcpConfig = loadConfig({
    DB_HOST: '34.89.10.20',
    DB_PORT: '5432',
    DB_NAME: 'ai_pro_oo1',
    DB_USER: 'ai_pro_oo1_user',
    DB_PASSWORD: 'super-secret-password',
    DB_SSL: 'true',
  });
  const builtTcp = buildPgPoolConfig(tcpConfig);
  assert.ok(builtTcp);
  assert.equal(builtTcp.connectionMode, 'tcp');
  assert.deepEqual(builtTcp.poolConfig.ssl, { rejectUnauthorized: false });
});

test('SQL migration 001_initial_schema.sql includes all 12 core tables', () => {
  const dir = resolveMigrationsDir();
  const sql = fs.readFileSync(path.join(dir, '001_initial_schema.sql'), 'utf8');
  const requiredTables = [
    'users',
    'user_auth_records',
    'ai_generated_content',
    'content_generation_history',
    'ai_video_projects',
    'ai_video_director_projects',
    'video_scripts_and_prompts',
    'affiliate_marketing_content',
    'subscription_plans',
    'user_subscriptions',
    'payment_transactions',
    'user_daily_usage',
    'user_activity_logs',
    'application_settings',
    'user_settings',
  ];
  for (const table of requiredTables) {
    assert.ok(sql.includes(`CREATE TABLE IF NOT EXISTS ${table}`), `Missing table: ${table}`);
  }
});

test('Full authenticated backend flow: users, Gemini AI generation, projects retrieval, billing, and admin settings', async () => {
  const ctx = await startApiTestServer();
  try {
    // 1. User sync & auth record
    const syncRes = await fetch(`${ctx.baseUrl}/api/users/sync`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer user-token' },
      body: JSON.stringify({ displayName: 'Alex Creator', authProvider: 'google.com' }),
    });
    assert.equal(syncRes.status, 200);
    const syncJson = (await syncRes.json()) as { ok: boolean; data: { user: { uid: string } } };
    assert.equal(syncJson.ok, true);
    assert.equal(syncJson.data.user.uid, 'creator_uid');

    // 2. Content Package generation & persistence
    const contentRes = await fetch(`${ctx.baseUrl}/api/ai/content-package`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer user-token' },
      body: JSON.stringify({
        topicOrUrl: 'Wireless creator microphone',
        contentType: 'CAPTION',
        platform: 'TikTok',
        tone: 'Viral',
      }),
    });
    assert.equal(contentRes.status, 200);
    const contentJson = (await contentRes.json()) as {
      ok: boolean;
      data: { savedContentId: string; wallet: { availableCredits: number } };
    };
    assert.equal(contentJson.ok, true);
    assert.ok(contentJson.data.savedContentId);
    assert.equal(contentJson.data.wallet.availableCredits, 99);

    // 3. Video Script + Video Generator + Video Director
    const scriptRes = await fetch(`${ctx.baseUrl}/api/ai/video-script`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer user-token' },
      body: JSON.stringify({ topic: 'Podcast setup', platform: 'YouTube Shorts', durationSeconds: 30 }),
    });
    assert.equal(scriptRes.status, 200);

    const videoGenRes = await fetch(`${ctx.baseUrl}/api/ai/video-generator`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer user-token' },
      body: JSON.stringify({ prompt: 'Studio headphones reveal', durationSeconds: 30 }),
    });
    assert.equal(videoGenRes.status, 200);

    const directorRes = await fetch(`${ctx.baseUrl}/api/ai/video-director`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer user-token' },
      body: JSON.stringify({ ideaOrScript: 'Launch ad for AI Pro oo1', sceneCount: 4 }),
    });
    assert.equal(directorRes.status, 200);

    // 4. Affiliate Marketing (SSRF check blocks localhost, allows public URLs)
    const ssrfRes = await fetch(`${ctx.baseUrl}/api/ai/affiliate`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer user-token' },
      body: JSON.stringify({ productUrl: 'http://127.0.0.1:8080/internal' }),
    });
    assert.equal(ssrfRes.status, 400);

    const affiliateRes = await fetch(`${ctx.baseUrl}/api/ai/affiliate`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer user-token' },
      body: JSON.stringify({
        productUrl: 'https://www.amazon.com/dp/B0EXAMPLE1',
        affiliateTag: 'aipro001-20',
      }),
    });
    assert.equal(affiliateRes.status, 200);

    // 5. Retrieve all saved projects & generation history
    const projectsRes = await fetch(`${ctx.baseUrl}/api/projects`, {
      headers: { Authorization: 'Bearer user-token' },
    });
    assert.equal(projectsRes.status, 200);
    const projectsJson = (await projectsRes.json()) as {
      data: {
        contents: unknown[];
        videoProjects: unknown[];
        directorProjects: unknown[];
        scriptsAndPrompts: unknown[];
        affiliateContents: unknown[];
        history: unknown[];
      };
    };
    assert.equal(projectsJson.data.contents.length, 2);
    assert.equal(projectsJson.data.videoProjects.length, 1);
    assert.equal(projectsJson.data.directorProjects.length, 1);
    assert.equal(projectsJson.data.scriptsAndPrompts.length, 3);
    assert.equal(projectsJson.data.affiliateContents.length, 1);
    assert.equal(projectsJson.data.history.length, 5);

    // 6. Verify purchase (idempotent)
    const purchaseBody = JSON.stringify({
      orderId: 'GPA.1234-5678',
      purchaseToken: 'tok_google_play_verified_abc123456',
      productId: 'pro_monthly_sub',
      productType: 'SUBS',
      billingCycle: 'MONTHLY',
      amountUsd: 9.99,
      currencyCode: 'USD',
    });
    const buy1 = await fetch(`${ctx.baseUrl}/api/subscriptions/verify-purchase`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer user-token' },
      body: purchaseBody,
    });
    assert.equal(buy1.status, 200);
    const buy1Json = (await buy1.json()) as { data: { duplicate: boolean; user: { planTier: string } } };
    assert.equal(buy1Json.data.duplicate, false);
    assert.equal(buy1Json.data.user.planTier, 'PRO');

    const buy2 = await fetch(`${ctx.baseUrl}/api/subscriptions/verify-purchase`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer user-token' },
      body: purchaseBody,
    });
    const buy2Json = (await buy2.json()) as { data: { duplicate: boolean } };
    assert.equal(buy2Json.data.duplicate, true);

    // 7. Admin settings authorization guard
    const userSettingsPut = await fetch(`${ctx.baseUrl}/api/settings/app`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer user-token' },
      body: JSON.stringify({
        settingKey: 'feature_flags',
        settingValue: { aiVideoDirector: true },
      }),
    });
    assert.equal(userSettingsPut.status, 403);

    const adminSettingsPut = await fetch(`${ctx.baseUrl}/api/settings/app`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer admin-token' },
      body: JSON.stringify({
        settingKey: 'feature_flags',
        settingValue: { aiVideoDirector: true },
      }),
    });
    assert.equal(adminSettingsPut.status, 200);

    // 8. Dataset ID integration check (/health & /api/dataset/info)
    const healthRes = await fetch(`${ctx.baseUrl}/health`);
    assert.equal(healthRes.status, 200);
    const healthJson = (await healthRes.json()) as {
      dataset: { datasetId: string; fullDatasetReference: string; location: string };
    };
    assert.equal(healthJson.dataset.datasetId, 'ai_pro_oo1');
    assert.equal(healthJson.dataset.fullDatasetReference, 'praxis-zoo-501206-t0.ai_pro_oo1');
    assert.equal(healthJson.dataset.location, 'europe-west2');

    const datasetRes = await fetch(`${ctx.baseUrl}/api/dataset/info`, {
      headers: { Authorization: 'Bearer user-token' },
    });
    assert.equal(datasetRes.status, 200);
    const datasetJson = (await datasetRes.json()) as {
      ok: boolean;
      data: { datasetId: string; cloudSqlConnectionName: string; tables: string[] };
    };
    assert.equal(datasetJson.ok, true);
    assert.equal(datasetJson.data.datasetId, 'ai_pro_oo1');
    assert.equal(
      datasetJson.data.cloudSqlConnectionName,
      'praxis-zoo-501206-t0:europe-west2:ai-pro-oo1-db'
    );
    assert.ok(datasetJson.data.tables.includes('ai_generated_content'));
  } finally {
    await ctx.close();
  }
});
