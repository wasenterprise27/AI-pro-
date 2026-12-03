import * as admin from 'firebase-admin';
import { defineSecret } from 'firebase-functions/params';
import { UmeServiceError } from '../monetization/types';

export const geminiApiKeySecret = defineSecret('GEMINI_API_KEY');

export interface RateLimitResult {
  allowed: boolean;
  remaining: number;
  retryAfterSeconds: number;
}

export interface RateLimiter {
  checkAndConsume(
    key: string,
    limit: number,
    windowMs: number,
    nowMs?: number
  ): Promise<RateLimitResult>;
}

export class InMemoryRateLimiter implements RateLimiter {
  private readonly buckets = new Map<string, { count: number; windowStartMs: number }>();

  async checkAndConsume(
    key: string,
    limit: number,
    windowMs: number,
    nowMs = Date.now()
  ): Promise<RateLimitResult> {
    const windowStart = Math.floor(nowMs / windowMs) * windowMs;
    const existing = this.buckets.get(key);
    if (!existing || existing.windowStartMs !== windowStart) {
      this.buckets.set(key, { count: 1, windowStartMs: windowStart });
      return { allowed: true, remaining: Math.max(0, limit - 1), retryAfterSeconds: 0 };
    }
    if (existing.count >= limit) {
      const retryAfterSeconds = Math.max(1, Math.ceil((windowStart + windowMs - nowMs) / 1000));
      return { allowed: false, remaining: 0, retryAfterSeconds };
    }
    existing.count += 1;
    return {
      allowed: true,
      remaining: Math.max(0, limit - existing.count),
      retryAfterSeconds: 0,
    };
  }
}

export class FirestoreRateLimiter implements RateLimiter {
  constructor(private readonly db: admin.firestore.Firestore) {}

  async checkAndConsume(
    key: string,
    limit: number,
    windowMs: number,
    nowMs = Date.now()
  ): Promise<RateLimitResult> {
    const safeKey = key.replace(/[^a-zA-Z0-9:_-]/g, '_').slice(0, 140);
    const docRef = this.db.collection('rate_limits').doc(safeKey);
    const windowStart = Math.floor(nowMs / windowMs) * windowMs;

    return this.db.runTransaction(async (tx) => {
      const snap = await tx.get(docRef);
      const data = snap.exists ? (snap.data() as { count?: number; windowStartMs?: number }) : null;
      if (!data || data.windowStartMs !== windowStart) {
        tx.set(docRef, {
          key: safeKey,
          count: 1,
          windowStartMs: windowStart,
          updatedAtMs: nowMs,
        });
        return { allowed: true, remaining: Math.max(0, limit - 1), retryAfterSeconds: 0 };
      }

      const currentCount = Number(data.count ?? 0);
      if (currentCount >= limit) {
        const retryAfterSeconds = Math.max(1, Math.ceil((windowStart + windowMs - nowMs) / 1000));
        return { allowed: false, remaining: 0, retryAfterSeconds };
      }

      const nextCount = currentCount + 1;
      tx.set(
        docRef,
        {
          key: safeKey,
          count: nextCount,
          windowStartMs: windowStart,
          updatedAtMs: nowMs,
        },
        { merge: true }
      );
      return {
        allowed: true,
        remaining: Math.max(0, limit - nextCount),
        retryAfterSeconds: 0,
      };
    });
  }
}

export async function enforceRateLimit(
  limiter: RateLimiter | undefined,
  endpoint: string,
  uid: string,
  limit: number,
  windowMs = 60_000
): Promise<void> {
  if (!limiter) return;
  const result = await limiter.checkAndConsume(`${endpoint}:${uid}`, limit, windowMs);
  if (!result.allowed) {
    throw new UmeServiceError(
      429,
      'RATE_LIMITED',
      `Too many requests to ${endpoint}. Please retry in ${result.retryAfterSeconds}s.`
    );
  }
}

export function logEndpointError(endpoint: string, uid: string | undefined, err: unknown): void {
  const safeUid = uid ? uid.slice(0, 64) : 'anonymous';
  if (err instanceof UmeServiceError) {
    if (err.statusCode >= 500 || err.statusCode === 429 || err.statusCode === 403) {
      console.error(
        JSON.stringify({
          severity: err.statusCode >= 500 ? 'ERROR' : 'WARNING',
          endpoint,
          uid: safeUid,
          code: err.code,
          statusCode: err.statusCode,
          message: err.message,
          timestamp: new Date().toISOString(),
        })
      );
    }
    return;
  }
  const message = err instanceof Error ? err.message : String(err);
  const name = err instanceof Error ? err.name : 'UnknownError';
  console.error(
    JSON.stringify({
      severity: 'ERROR',
      endpoint,
      uid: safeUid,
      code: 'INTERNAL_ERROR',
      statusCode: 500,
      errorName: name,
      message,
      timestamp: new Date().toISOString(),
    })
  );
}
