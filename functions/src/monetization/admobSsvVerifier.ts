import * as crypto from 'crypto';

export interface AdMobSsvKey {
  keyId: number;
  pem: string;
}

export interface AdMobSsvVerificationResult {
  valid: boolean;
  reason: string;
  transactionId?: string;
  userId?: string;
  customData?: string;
  adUnit?: string;
  rewardAmount?: number;
  rewardItem?: string;
  keyId?: string;
}

const ADMOB_VERIFIER_KEYS_URL = 'https://gstatic.com/admob/reward/verifier-keys.json';

interface CachedKeys {
  keys: Map<string, string>;
  fetchedAtMs: number;
}

let cachedKeys: CachedKeys | null = null;
const KEY_CACHE_TTL_MS = 6 * 60 * 60 * 1000;

export async function fetchGoogleAdMobVerifierKeys(
  forceRefresh = false
): Promise<Map<string, string>> {
  const now = Date.now();
  if (!forceRefresh && cachedKeys && now - cachedKeys.fetchedAtMs < KEY_CACHE_TTL_MS) {
    return cachedKeys.keys;
  }

  const response = await fetch(ADMOB_VERIFIER_KEYS_URL);
  if (!response.ok) {
    throw new Error(`Failed to fetch Google AdMob SSV keys: HTTP ${response.status}`);
  }

  const body = (await response.json()) as {
    keys?: Array<{ keyId?: number | string; pem?: string; base64?: string }>;
  };

  const map = new Map<string, string>();
  for (const entry of body.keys ?? []) {
    if (entry.keyId === undefined || !entry.pem) continue;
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
export async function verifyAdMobSsvQuery(
  rawQueryString: string,
  keyLookup?: (keyId: string) => Promise<string | undefined>
): Promise<AdMobSsvVerificationResult> {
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

  let publicKeyPem: string | undefined;
  if (keyLookup) {
    publicKeyPem = await keyLookup(keyId);
  } else {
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
  } catch (err) {
    return {
      valid: false,
      reason: err instanceof Error ? err.message : 'SSV signature verification error',
      keyId,
    };
  }
}
