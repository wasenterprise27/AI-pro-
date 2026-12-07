import * as crypto from 'crypto';
import { BillingCycle, SubscriptionStatus } from './types';

export interface PlayPurchaseVerificationRequest {
  packageName: string;
  productId: string;
  productType: 'INAPP' | 'SUBS';
  purchaseToken: string;
}

export interface PlayPurchaseVerificationResult {
  verifiedWithPlayApi: boolean;
  valid: boolean;
  reason: string;
  orderId?: string;
  autoRenewing?: boolean;
  expiryTimeMs?: number;
  subscriptionStatus?: SubscriptionStatus;
  verifiedAmountUsd?: number;
  currencyCode?: string;
  trialActive?: boolean;
  paymentIssue?: boolean;
  linkedPurchaseToken?: string;
  resolvedProductId?: string;
}

export type PlayApiVerifierFn = (
  req: PlayPurchaseVerificationRequest
) => Promise<PlayPurchaseVerificationResult>;

interface ServiceAccountCreds {
  client_email: string;
  private_key: string;
  token_uri?: string;
}

function base64UrlEncode(input: Buffer | string): string {
  const buf = typeof input === 'string' ? Buffer.from(input, 'utf8') : input;
  return buf.toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

async function getAccessTokenFromServiceAccount(creds: ServiceAccountCreds): Promise<string> {
  const nowSec = Math.floor(Date.now() / 1000);
  const tokenUri = creds.token_uri || 'https://oauth2.googleapis.com/token';
  const header = base64UrlEncode(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claim = base64UrlEncode(
    JSON.stringify({
      iss: creds.client_email,
      scope: 'https://www.googleapis.com/auth/androidpublisher',
      aud: tokenUri,
      iat: nowSec,
      exp: nowSec + 3600,
    })
  );
  const unsignedJwt = `${header}.${claim}`;
  const signer = crypto.createSign('RSA-SHA256');
  signer.update(unsignedJwt);
  signer.end();
  const signature = base64UrlEncode(signer.sign(creds.private_key));
  const assertion = `${unsignedJwt}.${signature}`;

  const body = new URLSearchParams({
    grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
    assertion,
  });

  const resp = await fetch(tokenUri, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: body.toString(),
  });

  if (!resp.ok) {
    throw new Error(`OAuth token exchange failed: HTTP ${resp.status}`);
  }
  const data = (await resp.json()) as { access_token?: string };
  if (!data.access_token) {
    throw new Error('OAuth token response missing access_token.');
  }
  return data.access_token;
}

/**
 * Verifies a Google Play Billing purchase token using Google Play Developer API v3
 * when `ANDROID_PUBLISHER_SERVICE_ACCOUNT_JSON` is configured on the server.
 * When credentials are not configured yet, it clearly reports pending backend Play API setup
 * rather than fabricating verification or revenue.
 */
export async function verifyPlayPurchaseWithGoogleApi(
  req: PlayPurchaseVerificationRequest
): Promise<PlayPurchaseVerificationResult> {
  const rawCreds = process.env.ANDROID_PUBLISHER_SERVICE_ACCOUNT_JSON;
  if (!rawCreds || !rawCreds.trim()) {
    return {
      verifiedWithPlayApi: false,
      valid: false,
      reason:
        'ANDROID_PUBLISHER_SERVICE_ACCOUNT_JSON is not set; Google Play Developer API verification is required before granting credits or subscriptions.',
    };
  }

  let creds: ServiceAccountCreds;
  try {
    creds = JSON.parse(rawCreds) as ServiceAccountCreds;
  } catch {
    return {
      verifiedWithPlayApi: false,
      valid: false,
      reason: 'Invalid ANDROID_PUBLISHER_SERVICE_ACCOUNT_JSON format on backend.',
    };
  }

  const accessToken = await getAccessTokenFromServiceAccount(creds);
  const encodedPkg = encodeURIComponent(req.packageName);
  const encodedToken = encodeURIComponent(req.purchaseToken);

  if (req.productType === 'INAPP') {
    const encodedProduct = encodeURIComponent(req.productId);
    const url = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${encodedPkg}/purchases/products/${encodedProduct}/tokens/${encodedToken}`;
    const resp = await fetch(url, {
      headers: { Authorization: `Bearer ${accessToken}` },
    });

    if (!resp.ok) {
      return {
        verifiedWithPlayApi: true,
        valid: false,
        reason: `Play Developer API rejected INAPP token: HTTP ${resp.status}`,
      };
    }

    const payload = (await resp.json()) as {
      purchaseState?: number;
      orderId?: string;
    };

    // purchaseState: 0 = Purchased, 1 = Canceled, 2 = Pending
    const isPurchased = payload.purchaseState === 0;
    return {
      verifiedWithPlayApi: true,
      valid: isPurchased,
      reason: isPurchased
        ? 'Verified PURCHASED state via Google Play Developer API.'
        : `Google Play purchaseState=${payload.purchaseState}`,
      orderId: payload.orderId,
    };
  }

  // SUBS via subscriptionsv2 API
  const subUrl = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${encodedPkg}/purchases/subscriptionsv2/tokens/${encodedToken}`;
  const resp = await fetch(subUrl, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });

  if (!resp.ok) {
    return {
      verifiedWithPlayApi: true,
      valid: false,
      reason: `Play Developer API rejected SUBS token: HTTP ${resp.status}`,
    };
  }

  const payload = (await resp.json()) as {
    subscriptionState?: string;
    latestOrderId?: string;
    linkedPurchaseToken?: string;
    canceledStateContext?: {
      userInitiatedCancellation?: Record<string, unknown>;
      systemInitiatedCancellation?: Record<string, unknown>;
      developerInitiatedCancellation?: Record<string, unknown>;
      replacementCancellation?: Record<string, unknown>;
    };
    lineItems?: Array<{
      productId?: string;
      expiryTime?: string;
      autoRenewingPlan?: { autoRenewEnabled?: boolean };
      offerDetails?: { offerId?: string; basePlanId?: string };
    }>;
  };

  const item = payload.lineItems?.find((li) => li.productId === req.productId) ?? payload.lineItems?.[0];
  const expiryTimeMs = item?.expiryTime ? Date.parse(item.expiryTime) : 0;
  const nowMs = Date.now();
  const state = payload.subscriptionState ?? 'SUBSCRIPTION_STATE_UNSPECIFIED';
  const offerIdLower = (item?.offerDetails?.offerId ?? '').toLowerCase();
  const trialActive = offerIdLower.includes('trial') || offerIdLower.includes('free');

  let subscriptionStatus: SubscriptionStatus = 'ACTIVE';
  let valid = false;
  let paymentIssue = false;

  switch (state) {
    case 'SUBSCRIPTION_STATE_ACTIVE':
      subscriptionStatus = trialActive ? 'TRIALING' : 'ACTIVE';
      valid = true;
      break;
    case 'SUBSCRIPTION_STATE_IN_GRACE_PERIOD':
      subscriptionStatus = 'GRACE_PERIOD';
      paymentIssue = true;
      valid = true;
      break;
    case 'SUBSCRIPTION_STATE_ON_HOLD':
      subscriptionStatus = 'ON_HOLD';
      paymentIssue = true;
      valid = false;
      break;
    case 'SUBSCRIPTION_STATE_PAUSED':
      subscriptionStatus = 'PAUSED';
      paymentIssue = true;
      valid = false;
      break;
    case 'SUBSCRIPTION_STATE_CANCELED':
      if (expiryTimeMs > nowMs) {
        subscriptionStatus = 'CANCELLED';
        valid = true;
      } else {
        subscriptionStatus = 'EXPIRED';
        valid = false;
      }
      break;
    case 'SUBSCRIPTION_STATE_EXPIRED':
      if (
        payload.canceledStateContext?.developerInitiatedCancellation ||
        payload.canceledStateContext?.systemInitiatedCancellation
      ) {
        subscriptionStatus = 'REVOKED';
      } else {
        subscriptionStatus = 'EXPIRED';
      }
      valid = false;
      break;
    case 'SUBSCRIPTION_STATE_PENDING':
    case 'SUBSCRIPTION_STATE_PENDING_PURCHASE_CANCELED':
    default:
      subscriptionStatus = state.includes('CANCELED') ? 'CANCELLED' : 'PENDING';
      valid = false;
      break;
  }

  return {
    verifiedWithPlayApi: true,
    valid,
    reason: `Google Play subscriptionState=${state}`,
    orderId: payload.latestOrderId,
    autoRenewing: Boolean(item?.autoRenewingPlan?.autoRenewEnabled),
    expiryTimeMs: Number.isFinite(expiryTimeMs) ? expiryTimeMs : 0,
    subscriptionStatus,
    trialActive,
    paymentIssue,
    linkedPurchaseToken: payload.linkedPurchaseToken,
    resolvedProductId: item?.productId,
  };
}

export function inferCycleDurationMs(cycle: BillingCycle): number {
  switch (cycle) {
    case 'MONTHLY':
      return 30 * 24 * 60 * 60 * 1000;
    case 'ANNUAL':
      return 365 * 24 * 60 * 60 * 1000;
    case 'LIFETIME':
      return 100 * 365 * 24 * 60 * 60 * 1000;
    default:
      return 0;
  }
}
