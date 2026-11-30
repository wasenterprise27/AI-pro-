import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import type { AddressInfo } from 'node:net';
import { createLocalJWKSet, exportJWK, generateKeyPair, SignJWT } from 'jose';
import { loadConfig } from '../src/config.js';
import { createApp } from '../src/app.js';
import { InMemoryTaskStore } from '../src/store/taskStore.js';
import { GeminiWebhookVerifier } from '../src/security/webhookVerifier.js';
import { GeminiService } from '../src/services/geminiService.js';

function signStaticWebhook(
  secretWithPrefix: string,
  webhookId: string,
  timestampSeconds: number,
  rawBody: string
): string {
  const key = Buffer.from(secretWithPrefix.replace(/^whsec_/, ''), 'base64');
  const signedPayload = `${webhookId}.${timestampSeconds}.${rawBody}`;
  const sigBase64 = crypto.createHmac('sha256', key).update(signedPayload, 'utf8').digest('base64');
  return `v1,${sigBase64}`;
}

async function startTestServer(options?: {
  webhookSecret?: string;
  customJwksResolver?: ReturnType<typeof createLocalJWKSet>;
  mockFetch?: typeof fetch;
}) {
  const secretBytes = crypto.randomBytes(32);
  const webhookSecret = options?.webhookSecret ?? `whsec_${secretBytes.toString('base64')}`;

  const config = loadConfig({
    NODE_ENV: 'test',
    PORT: '8080',
    PUBLIC_BASE_URL: 'https://ai-pro-001-webhook-test.a.run.app',
    GEMINI_API_KEY: 'test-server-only-gemini-key',
    GEMINI_WEBHOOK_SECRET: webhookSecret,
    GEMINI_WEBHOOK_VERIFICATION_MODE: 'auto',
    FIREBASE_PROJECT_ID: 'project-72348341-7835-4323-a34',
    ALLOW_IN_MEMORY_FALLBACK: 'true',
  });

  const taskStore = new InMemoryTaskStore();
  const verifier = new GeminiWebhookVerifier({
    mode: 'auto',
    webhookSecret,
    jwksUrl: config.geminiJwksUrl,
    toleranceSeconds: 300,
    customJwksResolver: options?.customJwksResolver,
  });
  const geminiService = new GeminiService(config, options?.mockFetch);

  const app = createApp({
    config,
    taskStore,
    verifier,
    geminiService,
    tokenVerifier: async (token: string) => {
      if (token === 'valid-user-1-token') {
        return { uid: 'user_1', email: 'creator1@example.com' };
      }
      if (token === 'valid-user-2-token') {
        return { uid: 'user_2', email: 'creator2@example.com' };
      }
      throw new Error('Invalid Firebase ID token');
    },
  });

  const server = await new Promise<import('node:http').Server>((resolve) => {
    const s = app.listen(0, '127.0.0.1', () => resolve(s));
  });
  const address = server.address() as AddressInfo;
  const baseUrl = `http://127.0.0.1:${address.port}`;

  return {
    baseUrl,
    webhookSecret,
    taskStore,
    close: () =>
      new Promise<void>((resolve, reject) => {
        server.close((err) => (err ? reject(err) : resolve()));
      }),
  };
}

test('GET /health returns operational status without exposing secrets', async () => {
  const ctx = await startTestServer();
  try {
    const res = await fetch(`${ctx.baseUrl}/health`);
    assert.equal(res.status, 200);
    const body = (await res.json()) as Record<string, unknown>;
    assert.equal(body.status, 'ok');
    assert.equal(body.geminiConfigured, true);
    assert.equal(body.webhookSecretConfigured, true);
    assert.equal(JSON.stringify(body).includes(ctx.webhookSecret), false);
    assert.equal(JSON.stringify(body).includes('test-server-only-gemini-key'), false);
  } finally {
    await ctx.close();
  }
});

test('POST /api/gemini-webhook rejects missing headers and invalid HMAC signatures', async () => {
  const ctx = await startTestServer();
  try {
    const payload = JSON.stringify({
      type: 'batch.succeeded',
      data: { name: 'batches/abc' },
    });

    const missingHeadersRes = await fetch(`${ctx.baseUrl}/api/gemini-webhook`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: payload,
    });
    assert.equal(missingHeadersRes.status, 400);

    const nowSec = Math.floor(Date.now() / 1000);
    const badSigRes = await fetch(`${ctx.baseUrl}/api/gemini-webhook`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'webhook-id': 'msg_bad_sig',
        'webhook-timestamp': String(nowSec),
        'webhook-signature': 'v1,AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=',
      },
      body: payload,
    });
    assert.equal(badSigRes.status, 401);

    // Replay attack (10 minutes old)
    const staleTs = nowSec - 600;
    const staleSig = signStaticWebhook(ctx.webhookSecret, 'msg_stale', staleTs, payload);
    const staleRes = await fetch(`${ctx.baseUrl}/api/gemini-webhook`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'webhook-id': 'msg_stale',
        'webhook-timestamp': String(staleTs),
        'webhook-signature': staleSig,
      },
      body: payload,
    });
    assert.equal(staleRes.status, 401);
  } finally {
    await ctx.close();
  }
});

test('POST /api/gemini-webhook verifies Static HMAC, handles succeeded/failed/pending, and enforces idempotency', async () => {
  const ctx = await startTestServer();
  try {
    await ctx.taskStore.createTask({
      taskId: 'task_batch_1',
      userId: 'user_1',
      taskType: 'BATCH',
      model: 'gemini-2.5-flash',
      promptSummary: 'Generate TikTok hooks',
      status: 'PENDING',
      externalResourceName: 'batches/batch_1',
      createdAtMs: Date.now(),
      updatedAtMs: Date.now(),
    });

    await ctx.taskStore.createTask({
      taskId: 'task_interaction_1',
      userId: 'user_1',
      taskType: 'INTERACTION',
      model: 'gemini-2.5-flash',
      promptSummary: 'Multi-step campaign strategy',
      status: 'PENDING',
      externalResourceName: 'interactions/int_1',
      createdAtMs: Date.now(),
      updatedAtMs: Date.now(),
    });

    const nowSec = Math.floor(Date.now() / 1000);

    // 1. Pending / requires_action event
    const pendingPayload = JSON.stringify({
      type: 'interaction.requires_action',
      version: '1.0',
      timestamp: new Date().toISOString(),
      data: {
        id: 'interactions/int_1',
        user_metadata: { taskId: 'task_interaction_1' },
      },
    });
    const pendingRes = await fetch(`${ctx.baseUrl}/api/gemini-webhook`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'webhook-id': 'msg_int_action_1',
        'webhook-timestamp': String(nowSec),
        'webhook-signature': signStaticWebhook(
          ctx.webhookSecret,
          'msg_int_action_1',
          nowSec,
          pendingPayload
        ),
      },
      body: pendingPayload,
    });
    assert.equal(pendingRes.status, 200);
    const interactionAfterPending = await ctx.taskStore.getTask('task_interaction_1');
    assert.equal(interactionAfterPending?.status, 'REQUIRES_ACTION');

    // 2. Succeeded event
    const successPayload = JSON.stringify({
      type: 'batch.succeeded',
      version: '1.0',
      timestamp: new Date().toISOString(),
      data: {
        name: 'batches/batch_1',
        output: { responsesFile: 'files/batch_1_out' },
        user_metadata: { taskId: 'task_batch_1' },
      },
    });
    const successSig = signStaticWebhook(ctx.webhookSecret, 'msg_batch_ok_1', nowSec, successPayload);
    const successRes = await fetch(`${ctx.baseUrl}/api/gemini-webhook`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'webhook-id': 'msg_batch_ok_1',
        'webhook-timestamp': String(nowSec),
        'webhook-signature': successSig,
      },
      body: successPayload,
    });
    assert.equal(successRes.status, 200);
    const successJson = (await successRes.json()) as Record<string, unknown>;
    assert.equal(successJson.duplicate, false);
    assert.equal(successJson.status, 'SUCCEEDED');

    const batchAfterSuccess = await ctx.taskStore.getTask('task_batch_1');
    assert.equal(batchAfterSuccess?.status, 'SUCCEEDED');
    assert.equal(batchAfterSuccess?.outputUri, 'files/batch_1_out');

    // 3. Duplicate delivery of same webhook-id must be idempotent
    const duplicateRes = await fetch(`${ctx.baseUrl}/api/gemini-webhook`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'webhook-id': 'msg_batch_ok_1',
        'webhook-timestamp': String(nowSec),
        'webhook-signature': successSig,
      },
      body: successPayload,
    });
    assert.equal(duplicateRes.status, 200);
    const duplicateJson = (await duplicateRes.json()) as Record<string, unknown>;
    assert.equal(duplicateJson.duplicate, true);

    // 4. Failed event
    const failPayload = JSON.stringify({
      type: 'interaction.failed',
      version: '1.0',
      data: {
        id: 'interactions/int_1',
        error: { code: 400, message: 'Safety policy blocked prompt' },
        user_metadata: { taskId: 'task_interaction_1' },
      },
    });
    const failRes = await fetch(`${ctx.baseUrl}/api/gemini-webhook`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'webhook-id': 'msg_int_fail_1',
        'webhook-timestamp': String(nowSec),
        'webhook-signature': signStaticWebhook(
          ctx.webhookSecret,
          'msg_int_fail_1',
          nowSec,
          failPayload
        ),
      },
      body: failPayload,
    });
    assert.equal(failRes.status, 200);
    const interactionAfterFail = await ctx.taskStore.getTask('task_interaction_1');
    assert.equal(interactionAfterFail?.status, 'FAILED');
    assert.equal(interactionAfterFail?.errorMessage, 'Safety policy blocked prompt');
  } finally {
    await ctx.close();
  }
});

test('POST /api/gemini-webhook verifies Dynamic RS256 JWT signatures via JWKS', async () => {
  const { publicKey, privateKey } = await generateKeyPair('RS256');
  const publicJwk = await exportJWK(publicKey);
  publicJwk.kid = 'gemini-test-key-1';
  publicJwk.alg = 'RS256';
  publicJwk.use = 'sig';

  const localJwks = createLocalJWKSet({ keys: [publicJwk] });
  const ctx = await startTestServer({ customJwksResolver: localJwks });

  try {
    await ctx.taskStore.createTask({
      taskId: 'task_video_1',
      userId: 'user_1',
      taskType: 'VIDEO',
      model: 'veo-2.0-generate-001',
      promptSummary: '30s vertical skincare ad',
      status: 'IN_PROGRESS',
      externalResourceName: 'operations/veo_op_99',
      createdAtMs: Date.now(),
      updatedAtMs: Date.now(),
    });

    const payload = JSON.stringify({
      type: 'video.generated',
      version: '1.0',
      data: {
        name: 'operations/veo_op_99',
        operation: {
          name: 'operations/veo_op_99',
          done: true,
          response: {
            generatedVideos: { uri: 'https://generativelanguage.googleapis.com/v1beta/files/video_99' },
          },
        },
        user_metadata: { taskId: 'task_video_1' },
      },
    });

    const bodySha256 = crypto.createHash('sha256').update(payload, 'utf8').digest('hex');
    const jwt = await new SignJWT({
      sub: 'gemini-webhook-dispatcher',
      body_sha256: bodySha256,
    })
      .setProtectedHeader({ alg: 'RS256', kid: 'gemini-test-key-1' })
      .setIssuedAt()
      .setExpirationTime('5m')
      .sign(privateKey);

    const nowSec = Math.floor(Date.now() / 1000);
    const res = await fetch(`${ctx.baseUrl}/api/gemini-webhook`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'webhook-id': 'msg_video_jwt_1',
        'webhook-timestamp': String(nowSec),
        'webhook-signature': jwt,
      },
      body: payload,
    });

    assert.equal(res.status, 200);
    const body = (await res.json()) as Record<string, unknown>;
    assert.equal(body.status, 'SUCCEEDED');

    const updated = await ctx.taskStore.getTask('task_video_1');
    assert.equal(updated?.status, 'SUCCEEDED');
    assert.equal(
      updated?.outputUri,
      'https://generativelanguage.googleapis.com/v1beta/files/video_99'
    );
  } finally {
    await ctx.close();
  }
});

test('Authenticated Android task endpoints enforce Firebase auth, submit webhook_config, and isolate users', async () => {
  const capturedPayloads: Array<{ url: string; body: unknown; apiKeyHeader: string | null }> = [];
  const mockFetch: typeof fetch = async (input, init) => {
    const url = typeof input === 'string' ? input : input.toString();
    const headers = new Headers(init?.headers);
    capturedPayloads.push({
      url,
      body: init?.body ? JSON.parse(String(init.body)) : null,
      apiKeyHeader: headers.get('x-goog-api-key'),
    });
    return new Response(JSON.stringify({ name: 'batches/gemini_remote_123' }), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    });
  };

  const ctx = await startTestServer({ mockFetch });
  try {
    // 1. Unauthenticated request rejected
    const unauthRes = await fetch(`${ctx.baseUrl}/api/gemini/tasks/batch`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ prompt: 'Create a viral hook' }),
    });
    assert.equal(unauthRes.status, 401);

    // 2. Authenticated user submits async batch job
    const createRes = await fetch(`${ctx.baseUrl}/api/gemini/tasks/batch`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: 'Bearer valid-user-1-token',
      },
      body: JSON.stringify({
        prompt: 'Write 5 viral TikTok hooks for AI Pro 001 creators',
        model: 'gemini-2.5-flash',
      }),
    });
    assert.equal(createRes.status, 202);
    const createdJson = (await createRes.json()) as {
      task: { taskId: string; userId: string; status: string; externalResourceName: string };
      webhookAttached: boolean;
    };
    assert.equal(createdJson.webhookAttached, true);
    assert.equal(createdJson.task.userId, 'user_1');
    assert.equal(createdJson.task.status, 'PENDING');
    assert.equal(createdJson.task.externalResourceName, 'batches/gemini_remote_123');

    // Verify Gemini API received server-side key & official webhookConfig
    assert.equal(capturedPayloads.length, 1);
    assert.equal(capturedPayloads[0]!.apiKeyHeader, 'test-server-only-gemini-key');
    const sentBatch = (capturedPayloads[0]!.body as Record<string, any>).batch;
    assert.deepEqual(sentBatch.webhookConfig.uris, [
      'https://ai-pro-001-webhook-test.a.run.app/api/gemini-webhook',
    ]);

    // 3. Cross-user access denied (403)
    const crossUserRes = await fetch(
      `${ctx.baseUrl}/api/gemini/tasks/${createdJson.task.taskId}`,
      {
        headers: { Authorization: 'Bearer valid-user-2-token' },
      }
    );
    assert.equal(crossUserRes.status, 403);

    // 4. Owner access succeeds (200)
    const ownerRes = await fetch(
      `${ctx.baseUrl}/api/gemini/tasks/${createdJson.task.taskId}`,
      {
        headers: { Authorization: 'Bearer valid-user-1-token' },
      }
    );
    assert.equal(ownerRes.status, 200);
  } finally {
    await ctx.close();
  }
});
