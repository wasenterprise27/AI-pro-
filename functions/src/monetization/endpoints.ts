import * as admin from 'firebase-admin';
import { onRequest } from 'firebase-functions/v2/https';
import type { Request, Response } from 'express';
import { UmeMonetizationService, UmeServiceError } from './handlers';
import { FirestoreUmeStore } from './store';
import { ReportPeriodType, UmeAuthContext } from './types';
import { enforceRateLimit, FirestoreRateLimiter, logEndpointError, RateLimiter } from '../security/guard';

const FUNCTION_OPTIONS = {
  region: 'us-central1',
  cors: false,
  invoker: 'public' as const,
};

function getService(): UmeMonetizationService {
  if (!admin.apps.length) {
    admin.initializeApp();
  }
  return new UmeMonetizationService(new FirestoreUmeStore(admin.firestore()));
}

function getUmeRateLimiter(): RateLimiter {
  if (!admin.apps.length) {
    admin.initializeApp();
  }
  return new FirestoreRateLimiter(admin.firestore());
}

async function defaultVerifyBearerToken(authHeader: string | undefined): Promise<UmeAuthContext> {
  if (!authHeader || !authHeader.startsWith('Bearer ')) {
    throw new UmeServiceError(
      401,
      'MISSING_TOKEN',
      'Authorization: Bearer <Firebase ID token> header is required.'
    );
  }
  const idToken = authHeader.slice('Bearer '.length).trim();
  if (!idToken) {
    throw new UmeServiceError(401, 'EMPTY_TOKEN', 'Empty bearer token.');
  }

  try {
    if (!admin.apps.length) {
      admin.initializeApp();
    }
    const decoded = await admin.auth().verifyIdToken(idToken);
    return {
      uid: decoded.uid,
      email: decoded.email,
      emailVerified: Boolean(decoded.email_verified),
      isCustomAdminClaim: decoded.admin === true,
    };
  } catch {
    throw new UmeServiceError(401, 'INVALID_TOKEN', 'Invalid or expired Firebase ID token.');
  }
}

export function parseRequestBody(rawBody: unknown): unknown {
  if (rawBody === undefined || rawBody === null || rawBody === '') {
    return {};
  }
  if (Buffer.isBuffer(rawBody)) {
    const asText = rawBody.toString('utf8').trim();
    if (!asText) return {};
    try {
      return JSON.parse(asText);
    } catch {
      throw new UmeServiceError(400, 'INVALID_JSON', 'Request body must be valid JSON.');
    }
  }
  if (typeof rawBody === 'string') {
    const trimmed = rawBody.trim();
    if (!trimmed) return {};
    try {
      return JSON.parse(trimmed);
    } catch {
      throw new UmeServiceError(400, 'INVALID_JSON', 'Request body must be valid JSON.');
    }
  }
  if (typeof rawBody === 'object') {
    return rawBody;
  }
  throw new UmeServiceError(400, 'INVALID_JSON', 'Request body must be a JSON object.');
}

function sendJson(res: Response, statusCode: number, payload: unknown): void {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('Cache-Control', 'no-store');
  res.status(statusCode).json(payload);
}

function sendError(res: Response, err: unknown, endpointName = 'umeEndpoint', uid?: string): void {
  logEndpointError(endpointName, uid, err);
  if (err instanceof UmeServiceError) {
    sendJson(res, err.statusCode, {
      ok: false,
      error: { code: err.code, message: err.message },
    });
    return;
  }
  sendJson(res, 500, {
    ok: false,
    error: { code: 'INTERNAL_ERROR', message: 'Internal server error.' },
  });
}

export async function processAuthenticatedPost(
  req: Pick<Request, 'method' | 'headers' | 'body'>,
  res: Response,
  handler: (svc: UmeMonetizationService, auth: UmeAuthContext, body: unknown) => Promise<unknown>,
  deps?: {
    serviceFactory?: () => UmeMonetizationService;
    tokenVerifier?: (authHeader: string | undefined) => Promise<UmeAuthContext>;
    rateLimiter?: RateLimiter;
    endpointName?: string;
    rateLimitPerMinute?: number;
  }
): Promise<void> {
  if (req.method !== 'POST') {
    sendJson(res, 405, {
      ok: false,
      error: { code: 'METHOD_NOT_ALLOWED', message: 'Use POST.' },
    });
    return;
  }
  const endpointName = deps?.endpointName ?? 'umeEndpoint';
  let uid: string | undefined;
  try {
    const verifyToken = deps?.tokenVerifier ?? defaultVerifyBearerToken;
    const auth = await verifyToken(req.headers.authorization);
    uid = auth.uid;
    if (deps?.rateLimiter && deps?.rateLimitPerMinute) {
      await enforceRateLimit(deps.rateLimiter, endpointName, auth.uid, deps.rateLimitPerMinute, 60_000);
    }
    const body = parseRequestBody(req.body);
    const svc = (deps?.serviceFactory ?? getService)();
    const data = await handler(svc, auth, body);
    sendJson(res, 200, { ok: true, data });
  } catch (err) {
    sendError(res, err, endpointName, uid);
  }
}

export async function processSsvCallback(
  req: Pick<Request, 'method' | 'originalUrl'>,
  res: Response,
  serviceFactory: () => UmeMonetizationService = getService
): Promise<void> {
  if (req.method !== 'GET') {
    sendJson(res, 405, {
      ok: false,
      error: { code: 'METHOD_NOT_ALLOWED', message: 'Use GET.' },
    });
    return;
  }
  try {
    const originalUrl = req.originalUrl ?? '';
    const queryIdx = originalUrl.indexOf('?');
    const rawQuery = queryIdx >= 0 ? originalUrl.slice(queryIdx + 1) : '';
    const svc = serviceFactory();
    const result = await svc.handleAdMobSsvCallback(rawQuery);
    sendJson(res, 200, { ok: true, ...result });
  } catch (err) {
    sendError(res, err, 'umeAdMobSsvCallback');
  }
}

export async function processPlayRtdnPost(
  req: Pick<Request, 'method' | 'body'>,
  res: Response,
  serviceFactory: () => UmeMonetizationService = getService
): Promise<void> {
  if (req.method !== 'POST') {
    sendJson(res, 405, {
      ok: false,
      error: { code: 'METHOD_NOT_ALLOWED', message: 'Use POST.' },
    });
    return;
  }
  try {
    const body = parseRequestBody(req.body);
    const svc = serviceFactory();
    const result = await svc.handlePlayRtdnNotification(body);
    sendJson(res, 200, { ok: true, data: result });
  } catch (err) {
    sendError(res, err, 'umePlayRtdnWebhook');
  }
}

function makeAuthenticatedPostEndpoint(
  endpointName: string,
  handler: (svc: UmeMonetizationService, auth: UmeAuthContext, body: unknown) => Promise<unknown>,
  rateLimitPerMinute?: number
) {
  return onRequest(FUNCTION_OPTIONS, async (req, res) => {
    await processAuthenticatedPost(req, res, handler, {
      endpointName,
      rateLimiter: rateLimitPerMinute ? getUmeRateLimiter() : undefined,
      rateLimitPerMinute,
    });
  });
}

export const umeGetUserState = makeAuthenticatedPostEndpoint('umeGetUserState', (svc, auth) =>
  svc.getUserState(auth), 60
);

export const getWalletBalance = makeAuthenticatedPostEndpoint('getWalletBalance', (svc, auth) =>
  svc.getWalletBalance(auth), 60
);

export const umeGetWalletBalance = makeAuthenticatedPostEndpoint('getWalletBalance', (svc, auth) =>
  svc.getWalletBalance(auth), 60
);

export const getTransactionHistory = makeAuthenticatedPostEndpoint('getTransactionHistory', (svc, auth, body) =>
  svc.getTransactionHistory(auth, body), 60
);

export const umeGetTransactionHistory = makeAuthenticatedPostEndpoint('getTransactionHistory', (svc, auth, body) =>
  svc.getTransactionHistory(auth, body), 60
);

export const issueRewardNonce = makeAuthenticatedPostEndpoint('issueRewardNonce', (svc, auth, body) =>
  svc.issueRewardNonce(auth, body), 15
);

export const umeIssueRewardNonce = makeAuthenticatedPostEndpoint('issueRewardNonce', (svc, auth, body) =>
  svc.issueRewardNonce(auth, body), 15
);

export const verifyRewardedAd = makeAuthenticatedPostEndpoint('verifyRewardedAd', (svc, auth, body) =>
  svc.verifyAndCreditRewardedAd(auth, body), 15
);

export const umeVerifyRewardedAd = makeAuthenticatedPostEndpoint('verifyRewardedAd', (svc, auth, body) =>
  svc.verifyAndCreditRewardedAd(auth, body), 15
);

export const creditReward = makeAuthenticatedPostEndpoint('creditReward', (svc, auth, body) =>
  svc.creditReward(auth, body), 15
);

export const umeCreditReward = makeAuthenticatedPostEndpoint('creditReward', (svc, auth, body) =>
  svc.creditReward(auth, body), 15
);

export const purchaseCredits = makeAuthenticatedPostEndpoint('purchaseCredits', (svc, auth, body) =>
  svc.purchaseCredits(auth, body), 15
);

export const umePurchaseCredits = makeAuthenticatedPostEndpoint('purchaseCredits', (svc, auth, body) =>
  svc.purchaseCredits(auth, body), 15
);

export const verifyGooglePlayPurchase = makeAuthenticatedPostEndpoint('verifyGooglePlayPurchase', (svc, auth, body) =>
  svc.verifyGooglePlayPurchase(auth, body), 15
);

export const umeVerifyPlayPurchase = makeAuthenticatedPostEndpoint('verifyGooglePlayPurchase', (svc, auth, body) =>
  svc.verifyGooglePlayPurchase(auth, body), 15
);

export const umeSyncSubscriptionStatus = makeAuthenticatedPostEndpoint('umeSyncSubscriptionStatus', (svc, auth) =>
  svc.syncSubscriptionStatus(auth), 30
);

export const umeRecordAdEvent = makeAuthenticatedPostEndpoint('umeRecordAdEvent', (svc, auth, body) =>
  svc.recordAdEvent(auth, body), 60
);

export const umeCheckAndConsumeAiUsage = makeAuthenticatedPostEndpoint('umeCheckAndConsumeAiUsage', (svc, auth, body) =>
  svc.checkAndConsumeAiUsage(auth, body), 60
);

export const umeCreateAffiliateCampaign = makeAuthenticatedPostEndpoint('umeCreateAffiliateCampaign', (svc, auth, body) =>
  svc.createAffiliateCampaign(auth, body), 30
);

export const umeTrackAffiliateClick = makeAuthenticatedPostEndpoint('umeTrackAffiliateClick', (svc, auth, body) =>
  svc.trackAffiliateClick(auth, body), 60
);

export const umeListAffiliateCampaigns = makeAuthenticatedPostEndpoint('umeListAffiliateCampaigns', (svc, auth) =>
  svc.listAffiliateCampaigns(auth)
);

export const umeAdminRecordAffiliateCommission = makeAuthenticatedPostEndpoint('umeAdminRecordAffiliateCommission', (svc, auth, body) =>
  svc.adminRecordAffiliateCommission(auth, body)
);

export const umeGetRevenueDashboard = makeAuthenticatedPostEndpoint('umeGetRevenueDashboard', (svc, auth, body) => {
  const rawPeriod = (body as { periodType?: string })?.periodType;
  const periodType: ReportPeriodType =
    rawPeriod === 'WEEKLY' || rawPeriod === 'MONTHLY' ? rawPeriod : 'DAILY';
  return svc.getRevenueDashboard(auth, periodType);
});

export const umeGetAdminOverview = makeAuthenticatedPostEndpoint('umeGetAdminOverview', (svc, auth) =>
  svc.getAdminOverview(auth)
);

export const umeUpdateMonetizationConfig = makeAuthenticatedPostEndpoint('umeUpdateMonetizationConfig', (svc, auth, body) =>
  svc.updateMonetizationConfig(auth, body)
);

export const umeAdminAdjustUser = makeAuthenticatedPostEndpoint('umeAdminAdjustUser', (svc, auth, body) =>
  svc.adminAdjustUser(auth, body)
);

/**
 * Official Google AdMob Rewarded Video Server-Side Verification (SSV) webhook callback.
 * Google invokes this GET endpoint with an ECDSA-SHA256 signed query string.
 */
export const umeAdMobSsvCallback = onRequest(FUNCTION_OPTIONS, async (req, res) => {
  await processSsvCallback(req, res);
});

/**
 * Google Play Real-Time Developer Notifications (RTDN) webhook receiver for Pub/Sub push.
 */
export const umePlayRtdnWebhook = onRequest(FUNCTION_OPTIONS, async (req, res) => {
  await processPlayRtdnPost(req, res);
});
