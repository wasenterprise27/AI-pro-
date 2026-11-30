"use strict";
var __createBinding = (this && this.__createBinding) || (Object.create ? (function(o, m, k, k2) {
    if (k2 === undefined) k2 = k;
    var desc = Object.getOwnPropertyDescriptor(m, k);
    if (!desc || ("get" in desc ? !m.__esModule : desc.writable || desc.configurable)) {
      desc = { enumerable: true, get: function() { return m[k]; } };
    }
    Object.defineProperty(o, k2, desc);
}) : (function(o, m, k, k2) {
    if (k2 === undefined) k2 = k;
    o[k2] = m[k];
}));
var __setModuleDefault = (this && this.__setModuleDefault) || (Object.create ? (function(o, v) {
    Object.defineProperty(o, "default", { enumerable: true, value: v });
}) : function(o, v) {
    o["default"] = v;
});
var __importStar = (this && this.__importStar) || (function () {
    var ownKeys = function(o) {
        ownKeys = Object.getOwnPropertyNames || function (o) {
            var ar = [];
            for (var k in o) if (Object.prototype.hasOwnProperty.call(o, k)) ar[ar.length] = k;
            return ar;
        };
        return ownKeys(o);
    };
    return function (mod) {
        if (mod && mod.__esModule) return mod;
        var result = {};
        if (mod != null) for (var k = ownKeys(mod), i = 0; i < k.length; i++) if (k[i] !== "default") __createBinding(result, mod, k[i]);
        __setModuleDefault(result, mod);
        return result;
    };
})();
Object.defineProperty(exports, "__esModule", { value: true });
exports.fetchGoogleAdMobVerifierKeys = fetchGoogleAdMobVerifierKeys;
exports.verifyAdMobSsvQuery = verifyAdMobSsvQuery;
const crypto = __importStar(require("crypto"));
const ADMOB_VERIFIER_KEYS_URL = 'https://gstatic.com/admob/reward/verifier-keys.json';
let cachedKeys = null;
const KEY_CACHE_TTL_MS = 6 * 60 * 60 * 1000;
async function fetchGoogleAdMobVerifierKeys(forceRefresh = false) {
    const now = Date.now();
    if (!forceRefresh && cachedKeys && now - cachedKeys.fetchedAtMs < KEY_CACHE_TTL_MS) {
        return cachedKeys.keys;
    }
    const response = await fetch(ADMOB_VERIFIER_KEYS_URL);
    if (!response.ok) {
        throw new Error(`Failed to fetch Google AdMob SSV keys: HTTP ${response.status}`);
    }
    const body = (await response.json());
    const map = new Map();
    for (const entry of body.keys ?? []) {
        if (entry.keyId === undefined || !entry.pem)
            continue;
        map.set(String(entry.keyId), entry.pem);
    }
    cachedKeys = { keys: map, fetchedAtMs: now };
    return map;
}
/**
 * Official Google AdMob Rewarded SSV verification:
 * Per Google AdMob SSV documentation, the signed payload is the raw query string
 * up to (and excluding) `&signature=...`, verified with ECDSA-SHA256 using
 * Google's public key matching `key_id`.
 */
async function verifyAdMobSsvQuery(rawQueryString, keyLookup) {
    const cleaned = rawQueryString.startsWith('?') ? rawQueryString.slice(1) : rawQueryString;
    const sigMarkerIndex = cleaned.indexOf('&signature=');
    if (sigMarkerIndex <= 0) {
        return { valid: false, reason: 'Missing signature parameter position in SSV callback.' };
    }
    const signedContent = cleaned.slice(0, sigMarkerIndex);
    const params = new URLSearchParams(cleaned);
    const signature = params.get('signature');
    const keyId = params.get('key_id');
    const transactionId = params.get('transaction_id') ?? '';
    const userId = params.get('user_id') ?? undefined;
    const customData = params.get('custom_data') ?? undefined;
    const adUnit = params.get('ad_unit') ?? undefined;
    const rewardItem = params.get('reward_item') ?? undefined;
    const rewardAmountRaw = params.get('reward_amount');
    const rewardAmount = rewardAmountRaw ? Number(rewardAmountRaw) : undefined;
    if (!signature || !keyId || !transactionId) {
        return { valid: false, reason: 'Missing signature, key_id, or transaction_id.' };
    }
    let publicKeyPem;
    if (keyLookup) {
        publicKeyPem = await keyLookup(keyId);
    }
    else {
        const keys = await fetchGoogleAdMobVerifierKeys(false);
        publicKeyPem = keys.get(keyId);
        if (!publicKeyPem) {
            const refreshed = await fetchGoogleAdMobVerifierKeys(true);
            publicKeyPem = refreshed.get(keyId);
        }
    }
    if (!publicKeyPem) {
        return { valid: false, reason: `Unknown AdMob SSV key_id: ${keyId}`, keyId };
    }
    try {
        // Convert URL-safe base64 to standard base64
        let b64 = signature.replace(/-/g, '+').replace(/_/g, '/');
        while (b64.length % 4 !== 0) {
            b64 += '=';
        }
        const sigBuffer = Buffer.from(b64, 'base64');
        const verifier = crypto.createVerify('SHA256');
        verifier.update(Buffer.from(signedContent, 'utf8'));
        verifier.end();
        const isValid = verifier.verify(publicKeyPem, sigBuffer);
        if (!isValid) {
            return { valid: false, reason: 'Invalid AdMob SSV ECDSA signature.', keyId };
        }
        return {
            valid: true,
            reason: 'Verified via Google AdMob SSV ECDSA-SHA256.',
            transactionId,
            userId,
            customData,
            adUnit,
            rewardAmount: Number.isFinite(rewardAmount) ? rewardAmount : undefined,
            rewardItem,
            keyId,
        };
    }
    catch (err) {
        return {
            valid: false,
            reason: err instanceof Error ? err.message : 'SSV signature verification error',
            keyId,
        };
    }
}
//# sourceMappingURL=admobSsvVerifier.js.map