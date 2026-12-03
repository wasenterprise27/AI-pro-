"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.FirestoreRateLimiter = exports.InMemoryRateLimiter = exports.geminiApiKeySecret = void 0;
exports.enforceRateLimit = enforceRateLimit;
exports.logEndpointError = logEndpointError;
const params_1 = require("firebase-functions/params");
const types_1 = require("../monetization/types");
exports.geminiApiKeySecret = (0, params_1.defineSecret)('GEMINI_API_KEY');
class InMemoryRateLimiter {
    constructor() {
        this.buckets = new Map();
    }
    async checkAndConsume(key, limit, windowMs, nowMs = Date.now()) {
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
exports.InMemoryRateLimiter = InMemoryRateLimiter;
class FirestoreRateLimiter {
    constructor(db) {
        this.db = db;
    }
    async checkAndConsume(key, limit, windowMs, nowMs = Date.now()) {
        const safeKey = key.replace(/[^a-zA-Z0-9:_-]/g, '_').slice(0, 140);
        const docRef = this.db.collection('rate_limits').doc(safeKey);
        const windowStart = Math.floor(nowMs / windowMs) * windowMs;
        return this.db.runTransaction(async (tx) => {
            const snap = await tx.get(docRef);
            const data = snap.exists ? snap.data() : null;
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
            tx.set(docRef, {
                key: safeKey,
                count: nextCount,
                windowStartMs: windowStart,
                updatedAtMs: nowMs,
            }, { merge: true });
            return {
                allowed: true,
                remaining: Math.max(0, limit - nextCount),
                retryAfterSeconds: 0,
            };
        });
    }
}
exports.FirestoreRateLimiter = FirestoreRateLimiter;
async function enforceRateLimit(limiter, endpoint, uid, limit, windowMs = 60_000) {
    if (!limiter)
        return;
    const result = await limiter.checkAndConsume(`${endpoint}:${uid}`, limit, windowMs);
    if (!result.allowed) {
        throw new types_1.UmeServiceError(429, 'RATE_LIMITED', `Too many requests to ${endpoint}. Please retry in ${result.retryAfterSeconds}s.`);
    }
}
function logEndpointError(endpoint, uid, err) {
    const safeUid = uid ? uid.slice(0, 64) : 'anonymous';
    if (err instanceof types_1.UmeServiceError) {
        if (err.statusCode >= 500 || err.statusCode === 429 || err.statusCode === 403) {
            console.error(JSON.stringify({
                severity: err.statusCode >= 500 ? 'ERROR' : 'WARNING',
                endpoint,
                uid: safeUid,
                code: err.code,
                statusCode: err.statusCode,
                message: err.message,
                timestamp: new Date().toISOString(),
            }));
        }
        return;
    }
    const message = err instanceof Error ? err.message : String(err);
    const name = err instanceof Error ? err.name : 'UnknownError';
    console.error(JSON.stringify({
        severity: 'ERROR',
        endpoint,
        uid: safeUid,
        code: 'INTERNAL_ERROR',
        statusCode: 500,
        errorName: name,
        message,
        timestamp: new Date().toISOString(),
    }));
}
//# sourceMappingURL=guard.js.map