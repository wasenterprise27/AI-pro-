import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import type { AddressInfo } from 'node:net';
import { loadConfig } from '../src/config.js';
import { createApp } from '../src/app.js';
import { InMemoryTaskStore } from '../src/store/taskStore.js';
import { GeminiWebhookVerifier } from '../src/security/webhookVerifier.js';
import { GeminiService } from '../src/services/geminiService.js';

async function startCloudflareTestServer(envOverrides: Record<string, string> = {}) {
  const webhookSecret = `whsec_${crypto.randomBytes(32).toString('base64')}`;
  const config = loadConfig({
    NODE_ENV: 'test',
    PORT: '8080',
    PUBLIC_BASE_URL: 'https://ai-pro-001-webhook-test.a.run.app',
    GEMINI_API_KEY: 'test-server-only-gemini-key',
    GEMINI_WEBHOOK_SECRET: webhookSecret,
    GEMINI_WEBHOOK_VERIFICATION_MODE: 'static',
    FIREBASE_PROJECT_ID: 'project-72348341-7835-4323-a34',
    ALLOW_IN_MEMORY_FALLBACK: 'true',
    CLOUDFLARE_WORKER_URL: 'https://ai-pro-001-edge.example.workers.dev',
    ...envOverrides,
  });

  const app = createApp({
    config,
    taskStore: new InMemoryTaskStore(),
    verifier: new GeminiWebhookVerifier({
      mode: 'static',
      webhookSecret,
      jwksUrl: config.geminiJwksUrl,
      toleranceSeconds: 300,
    }),
    geminiService: new GeminiService(config),
    tokenVerifier: async (token: string) => {
      if (token === 'valid-user-token') {
        return { uid: 'cf_user_1', email: 'creator@example.com' };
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

test('GET /api/cloudflare/status requires auth and reports Cloudflare proxy headers', async () => {
  const ctx = await startCloudflareTestServer();
  try {
    const unauth = await fetch(`${ctx.baseUrl}/api/cloudflare/status`);
    assert.equal(unauth.status, 401);

    const res = await fetch(`${ctx.baseUrl}/api/cloudflare/status`, {
      headers: {
        Authorization: 'Bearer valid-user-token',
        'CF-Ray': '9a8b7c6d5e4f3a2b-LHR',
        'X-Cloudflare-Colo': 'LHR',
        'CF-IPCountry': 'GB',
        'CF-Connecting-IP': '203.0.113.42',
      },
    });
    assert.equal(res.status, 200);
    const body = (await res.json()) as Record<string, unknown>;
    assert.equal(body.provider, 'Cloudflare');
    assert.equal(body.edgeDetected, true);
    assert.equal(body.cfRay, '9a8b7c6d5e4f3a2b-LHR');
    assert.equal(body.cfColo, 'LHR');
    assert.equal(body.cfCountry, 'GB');
    assert.equal(body.workerUrl, 'https://ai-pro-001-edge.example.workers.dev');
  } finally {
    await ctx.close();
  }
});

test('POST /api/cloudflare/purge-cache validates payload and reports unconfigured credentials safely', async () => {
  const ctx = await startCloudflareTestServer();
  try {
    const invalidRes = await fetch(`${ctx.baseUrl}/api/cloudflare/purge-cache`, {
      method: 'POST',
      headers: {
        Authorization: 'Bearer valid-user-token',
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ files: ['not-a-valid-url'] }),
    });
    assert.equal(invalidRes.status, 400);

    const unconfiguredRes = await fetch(`${ctx.baseUrl}/api/cloudflare/purge-cache`, {
      method: 'POST',
      headers: {
        Authorization: 'Bearer valid-user-token',
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({}),
    });
    assert.equal(unconfiguredRes.status, 400);
    const body = (await unconfiguredRes.json()) as Record<string, unknown>;
    assert.equal(body.success, false);
    assert.equal(body.purged, false);
  } finally {
    await ctx.close();
  }
});

test('CLOUDFLARE_EDGE_SECRET rejects direct origin requests without shared edge header while keeping /health open', async () => {
  const ctx = await startCloudflareTestServer({
    CLOUDFLARE_EDGE_SECRET: 'edge-shared-secret-value',
  });
  try {
    const healthRes = await fetch(`${ctx.baseUrl}/health`);
    assert.equal(healthRes.status, 200);

    const directBypassRes = await fetch(`${ctx.baseUrl}/api/cloudflare/status`, {
      headers: { Authorization: 'Bearer valid-user-token' },
    });
    assert.equal(directBypassRes.status, 403);

    const validEdgeRes = await fetch(`${ctx.baseUrl}/api/cloudflare/status`, {
      headers: {
        Authorization: 'Bearer valid-user-token',
        'X-Cloudflare-Edge-Secret': 'edge-shared-secret-value',
      },
    });
    assert.equal(validEdgeRes.status, 200);
  } finally {
    await ctx.close();
  }
});
