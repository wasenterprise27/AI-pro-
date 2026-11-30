import * as admin from 'firebase-admin';
import { onRequest } from 'firebase-functions/v2/https';
import type { Request, Response } from 'express';
import { UmeMonetizationService, UmeServiceError } from './handlers';
import { FirestoreUmeStore } from './store';
import { ReportPeriodType, UmeAuthContext } from './types';

function getService(): UmeMonetizationService {
  if (!admin.apps.length) {
    admin.initializeApp();
  }
  return new UmeMonetizationService(new FirestoreUmeStore(admin.firestore()));
}

async function authenticateBearerRequest(req: Request): Promise<UmeAuthContext> {
  const authHeader = req.headers.authorization;
  if (!authHeader || !authHeader.startsWith('Bearer ')) {
    throw new UmeServiceError(401, 'MISSING_TOKEN', 'Authorization: Bearer <Firebase ID token> header is required.');
  }
  const idToken = authHeader.slice('Bearer '.length).trim();
  if (!idToken) {
    throw new UmeServiceError(401, 'EMPTY_TOKEN', 'Empty bearer token.');
  }

  try {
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

function sendError(res: Response, err: unknown): void {
  if (err instanceof UmeServiceError) {
    res.status(err.statusCode).json({
      ok: false,
      error: { code: err.code, message: err.message },
    });
    return;
  }
  const message = err instanceof Error ? err.message : 'Internal server error';
  res.status(500).json({
    ok: false,
    error: { code: 'INTERNAL_ERROR', message },
  });
}

function setSecurityHeaders(res: Response): void {
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('Cache-Control', 'no-store');
}

function makeAuthenticatedPostEndpoint(
  handler: (svc: UmeMonetizationService, auth: UmeAuthContext, body: unknown) => Promise<unknown>
) {
  return onRequest({ cors: false }, async (req, res) => {
    setSecurityHeaders(res);
    if (req.method !== 'POST') {
      res.status(405).json({ ok: false, error: { code: 'METHOD_NOT_ALLOWED', message: 'Use POST.' } });
      return;
    }
    try {
      const auth = await authenticateBearerRequest(req);
      const svc = getService();
      const data = await handler(svc, auth, req.body ?? {});
      res.status(200).json({ ok: true, data });
    } catch (err) {
      sendError(res, err);
    }
  });
}

export const umeGetUserState = makeAuthenticatedPostEndpoint((svc, auth) =>
  svc.getUserState(auth)
);

export const umeIssueRewardNonce = makeAuthenticatedPostEndpoint((svc, auth, body) =>
  svc.issueRewardNonce(auth, body)
);

export const umeVerifyRewardedAd = makeAuthenticatedPostEndpoint((svc, auth, body) =>
  svc.verifyAndCreditRewardedAd(auth, body)
);

export const umeVerifyPlayPurchase = makeAuthenticatedPostEndpoint((svc, auth, body) =>
  svc.verifyAndRecordPlayPurchase(auth, body)
);

export const umeRecordAdEvent = makeAuthenticatedPostEndpoint((svc, auth, body) =>
  svc.recordAdEvent(auth, body)
);

export const umeCheckAndConsumeAiUsage = makeAuthenticatedPostEndpoint((svc, auth, body) =>
  svc.checkAndConsumeAiUsage(auth, body)
);

export const umeCreateAffiliateCampaign = makeAuthenticatedPostEndpoint((svc, auth, body) =>
  svc.createAffiliateCampaign(auth, body)
);

export const umeTrackAffiliateClick = makeAuthenticatedPostEndpoint((svc, auth, body) =>
  svc.trackAffiliateClick(auth, body)
);

export const umeListAffiliateCampaigns = makeAuthenticatedPostEndpoint((svc, auth) =>
  svc.listAffiliateCampaigns(auth)
);

export const umeAdminRecordAffiliateCommission = makeAuthenticatedPostEndpoint((svc, auth, body) =>
  svc.adminRecordAffiliateCommission(auth, body)
);

export const umeGetRevenueDashboard = makeAuthenticatedPostEndpoint((svc, auth, body) => {
  const rawPeriod = (body as { periodType?: string })?.periodType;
  const periodType: ReportPeriodType =
    rawPeriod === 'WEEKLY' || rawPeriod === 'MONTHLY' ? rawPeriod : 'DAILY';
  return svc.getRevenueDashboard(auth, periodType);
});

export const umeGetAdminOverview = makeAuthenticatedPostEndpoint((svc, auth) =>
  svc.getAdminOverview(auth)
);

export const umeUpdateMonetizationConfig = makeAuthenticatedPostEndpoint((svc, auth, body) =>
  svc.updateMonetizationConfig(auth, body)
);

export const umeAdminAdjustUser = makeAuthenticatedPostEndpoint((svc, auth, body) =>
  svc.adminAdjustUser(auth, body)
);

/**
 * Official Google AdMob Rewarded Video Server-Side Verification (SSV) webhook callback.
 * Google invokes this GET endpoint with an ECDSA-SHA256 signed query string.
 */
export const umeAdMobSsvCallback = onRequest({ cors: false }, async (req, res) => {
  setSecurityHeaders(res);
  if (req.method !== 'GET') {
    res.status(405).json({ ok: false, error: { code: 'METHOD_NOT_ALLOWED', message: 'Use GET.' } });
    return;
  }
  try {
    const queryIdx = req.originalUrl.indexOf('?');
    const rawQuery = queryIdx >= 0 ? req.originalUrl.slice(queryIdx + 1) : '';
    const svc = getService();
    const result = await svc.handleAdMobSsvCallback(rawQuery);
    res.status(200).json({ ok: true, ...result });
  } catch (err) {
    sendError(res, err);
  }
});
