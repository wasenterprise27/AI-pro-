import crypto from 'node:crypto';
import { createRemoteJWKSet, jwtVerify, type JWTVerifyGetKey } from 'jose';

export interface WebhookVerificationOptions {
  mode: 'auto' | 'static' | 'dynamic';
  webhookSecret?: string;
  jwksUrl: string;
  expectedAudience?: string;
  toleranceSeconds: number;
  nowSeconds?: () => number;
  customJwksResolver?: JWTVerifyGetKey;
}

export interface WebhookHeadersInput {
  webhookId?: string;
  webhookTimestamp?: string;
  webhookSignature?: string;
}

export interface VerifiedWebhookResult {
  method: 'static_hmac_sha256' | 'dynamic_rs256_jwt';
  webhookId: string;
  timestampSeconds: number;
  jwtClaims?: Record<string, unknown>;
}

export class WebhookVerificationError extends Error {
  public readonly statusCode: number;
  public readonly code: string;

  constructor(message: string, statusCode = 401, code = 'WEBHOOK_VERIFICATION_FAILED') {
    super(message);
    this.name = 'WebhookVerificationError';
    this.statusCode = statusCode;
    this.code = code;
  }
}

const JWT_COMPACT_REGEX = /^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/;
const jwksCache = new Map<string, JWTVerifyGetKey>();

function getRemoteJwks(jwksUrl: string): JWTVerifyGetKey {
  const existing = jwksCache.get(jwksUrl);
  if (existing) return existing;
  const resolver = createRemoteJWKSet(new URL(jwksUrl), {
    cooldownDuration: 30_000,
    cacheMaxAge: 600_000,
  });
  jwksCache.set(jwksUrl, resolver);
  return resolver;
}

function decodeWebhookSecret(secret: string): Buffer {
  const trimmed = secret.trim();
  if (trimmed.startsWith('whsec_')) {
    return Buffer.from(trimmed.slice('whsec_'.length), 'base64');
  }
  return Buffer.from(trimmed, 'utf8');
}

function constantTimeBufferEquals(a: Buffer, b: Buffer): boolean {
  if (a.length !== b.length || a.length === 0) {
    return false;
  }
  return crypto.timingSafeEqual(a, b);
}

function extractJwtCandidates(signatureHeader: string): string[] {
  const tokens = signatureHeader.trim().split(/\s+/).filter(Boolean);
  const candidates: string[] = [];
  for (const token of tokens) {
    if (JWT_COMPACT_REGEX.test(token)) {
      candidates.push(token);
      continue;
    }
    if (token.startsWith('v1,')) {
      const value = token.slice(3);
      if (JWT_COMPACT_REGEX.test(value)) {
        candidates.push(value);
      }
    }
  }
  return candidates;
}

function extractHmacV1Candidates(signatureHeader: string): string[] {
  const tokens = signatureHeader.trim().split(/\s+/).filter(Boolean);
  const candidates: string[] = [];
  for (const token of tokens) {
    if (token.startsWith('v1,')) {
      const value = token.slice(3);
      if (value && !JWT_COMPACT_REGEX.test(value)) {
        candidates.push(value);
      }
    }
  }
  return candidates;
}

export class GeminiWebhookVerifier {
  private readonly options: WebhookVerificationOptions;
  private readonly jwksResolver: JWTVerifyGetKey;

  constructor(options: WebhookVerificationOptions) {
    this.options = options;
    this.jwksResolver = options.customJwksResolver ?? getRemoteJwks(options.jwksUrl);
  }

  public async verify(
    headers: WebhookHeadersInput,
    rawBody: Buffer
  ): Promise<VerifiedWebhookResult> {
    const webhookId = headers.webhookId?.trim() ?? '';
    const timestampRaw = headers.webhookTimestamp?.trim() ?? '';
    const signatureHeader = headers.webhookSignature?.trim() ?? '';

    if (!webhookId || !timestampRaw || !signatureHeader) {
      throw new WebhookVerificationError(
        'Missing required Standard Webhooks headers (webhook-id, webhook-timestamp, webhook-signature).',
        400,
        'MISSING_WEBHOOK_HEADERS'
      );
    }

    if (!/^\d+$/.test(timestampRaw)) {
      throw new WebhookVerificationError(
        'Invalid webhook-timestamp header format.',
        400,
        'INVALID_TIMESTAMP'
      );
    }

    const timestampSeconds = Number.parseInt(timestampRaw, 10);
    const nowSeconds = this.options.nowSeconds
      ? this.options.nowSeconds()
      : Math.floor(Date.now() / 1000);

    if (Math.abs(nowSeconds - timestampSeconds) > this.options.toleranceSeconds) {
      throw new WebhookVerificationError(
        'Webhook timestamp outside allowed replay tolerance window.',
        401,
        'TIMESTAMP_EXPIRED'
      );
    }

    const jwtCandidates = extractJwtCandidates(signatureHeader);
    const hmacCandidates = extractHmacV1Candidates(signatureHeader);

    if (this.options.mode === 'static') {
      return this.verifyStaticHmac(webhookId, timestampRaw, timestampSeconds, hmacCandidates, rawBody);
    }

    if (this.options.mode === 'dynamic') {
      return this.verifyDynamicJwt(webhookId, timestampSeconds, jwtCandidates, rawBody);
    }

    // Auto mode: dispatch strictly based on cryptographic token format present
    if (jwtCandidates.length > 0) {
      return this.verifyDynamicJwt(webhookId, timestampSeconds, jwtCandidates, rawBody);
    }

    if (hmacCandidates.length > 0) {
      return this.verifyStaticHmac(webhookId, timestampRaw, timestampSeconds, hmacCandidates, rawBody);
    }

    throw new WebhookVerificationError(
      'Unrecognized webhook-signature header format.',
      401,
      'INVALID_SIGNATURE_FORMAT'
    );
  }

  private verifyStaticHmac(
    webhookId: string,
    timestampRaw: string,
    timestampSeconds: number,
    hmacCandidates: string[],
    rawBody: Buffer
  ): VerifiedWebhookResult {
    const secret = this.options.webhookSecret?.trim() ?? '';
    if (!secret) {
      throw new WebhookVerificationError(
        'Server webhook secret is not configured for static HMAC verification.',
        503,
        'WEBHOOK_SECRET_UNCONFIGURED'
      );
    }

    if (hmacCandidates.length === 0) {
      throw new WebhookVerificationError(
        'Missing v1 HMAC signature in webhook-signature header.',
        401,
        'MISSING_HMAC_SIGNATURE'
      );
    }

    const keyBytes = decodeWebhookSecret(secret);
    const signedPayload = Buffer.concat([
      Buffer.from(`${webhookId}.${timestampRaw}.`, 'utf8'),
      rawBody,
    ]);
    const expectedDigest = crypto.createHmac('sha256', keyBytes).update(signedPayload).digest();

    for (const candidateBase64 of hmacCandidates) {
      const candidateBytes = Buffer.from(candidateBase64, 'base64');
      if (constantTimeBufferEquals(expectedDigest, candidateBytes)) {
        return {
          method: 'static_hmac_sha256',
          webhookId,
          timestampSeconds,
        };
      }
    }

    throw new WebhookVerificationError(
      'Invalid webhook HMAC signature.',
      401,
      'INVALID_HMAC_SIGNATURE'
    );
  }

  private async verifyDynamicJwt(
    webhookId: string,
    timestampSeconds: number,
    jwtCandidates: string[],
    rawBody: Buffer
  ): Promise<VerifiedWebhookResult> {
    if (jwtCandidates.length === 0) {
      throw new WebhookVerificationError(
        'Missing RS256 JWT in webhook-signature header.',
        401,
        'MISSING_JWT_SIGNATURE'
      );
    }

    let lastError: unknown;
    for (const token of jwtCandidates) {
      try {
        const verifyOptions: Parameters<typeof jwtVerify>[2] = {
          algorithms: ['RS256'],
          clockTolerance: this.options.toleranceSeconds,
        };
        if (this.options.expectedAudience) {
          verifyOptions.audience = this.options.expectedAudience;
        }

        const { payload } = await jwtVerify(token, this.jwksResolver, verifyOptions);

        // If JWT embeds a body digest claim, verify it matches the raw payload bytes
        const digestClaim =
          (typeof payload.body_sha256 === 'string' && payload.body_sha256) ||
          (typeof payload.content_sha256 === 'string' && payload.content_sha256) ||
          (typeof payload.sha256 === 'string' && payload.sha256) ||
          null;

        if (digestClaim) {
          const actualHex = crypto.createHash('sha256').update(rawBody).digest('hex');
          const actualB64 = crypto.createHash('sha256').update(rawBody).digest('base64');
          const matchesHex = constantTimeBufferEquals(
            Buffer.from(digestClaim.toLowerCase(), 'utf8'),
            Buffer.from(actualHex, 'utf8')
          );
          const matchesB64 = constantTimeBufferEquals(
            Buffer.from(digestClaim, 'utf8'),
            Buffer.from(actualB64, 'utf8')
          );
          if (!matchesHex && !matchesB64) {
            throw new WebhookVerificationError(
              'Webhook payload digest does not match signed JWT claim.',
              401,
              'PAYLOAD_DIGEST_MISMATCH'
            );
          }
        }

        return {
          method: 'dynamic_rs256_jwt',
          webhookId,
          timestampSeconds,
          jwtClaims: payload as Record<string, unknown>,
        };
      } catch (err) {
        lastError = err;
      }
    }

    if (lastError instanceof WebhookVerificationError) {
      throw lastError;
    }

    throw new WebhookVerificationError(
      'Invalid or untrusted Gemini webhook JWT signature.',
      401,
      'INVALID_JWT_SIGNATURE'
    );
  }
}
