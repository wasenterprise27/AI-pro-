import * as admin from 'firebase-admin';
import { onRequest } from 'firebase-functions/v2/https';
import type { Request, Response } from 'express';
import { parseRequestBody } from '../monetization/endpoints';
import { FirestoreUmeStore } from '../monetization/store';
import { UmeAuthContext, UmeServiceError } from '../monetization/types';
import { MusicService } from './handlers';
import { FirestoreMusicStore } from './store';
import { enforceRateLimit, FirestoreRateLimiter, logEndpointError, RateLimiter } from '../security/guard';

const FUNCTION_OPTIONS = {
  region: 'us-central1',
  cors: false,
  invoker: 'public' as const,
};

function getMusicService(): MusicService {
  if (!admin.apps.length) {
    admin.initializeApp();
  }
  const db = admin.firestore();
  return new MusicService(
    new FirestoreUmeStore(db),
    new FirestoreMusicStore(db)
  );
}

function getMusicRateLimiter(): RateLimiter {
  if (!admin.apps.length) {
    admin.initializeApp();
  }
  return new FirestoreRateLimiter(admin.firestore());
}

async function verifyBearerToken(authHeader: string | undefined): Promise<UmeAuthContext> {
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

function sendJson(res: Response, statusCode: number, payload: unknown): void {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('Cache-Control', 'no-store');
  res.status(statusCode).json(payload);
}

function sendError(res: Response, err: unknown, endpointName = 'msEndpoint', uid?: string): void {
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

export async function processMusicAuthenticatedPost(
  req: Pick<Request, 'method' | 'headers' | 'body'>,
  res: Response,
  handler: (svc: MusicService, auth: UmeAuthContext, body: unknown) => Promise<unknown>,
  deps?: {
    serviceFactory?: () => MusicService;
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
  const endpointName = deps?.endpointName ?? 'msEndpoint';
  let uid: string | undefined;
  try {
    const auth = await (deps?.tokenVerifier ?? verifyBearerToken)(req.headers.authorization);
    uid = auth.uid;
    if (deps?.rateLimiter && deps?.rateLimitPerMinute) {
      await enforceRateLimit(deps.rateLimiter, endpointName, auth.uid, deps.rateLimitPerMinute, 60_000);
    }
    const body = parseRequestBody(req.body);
    const svc = (deps?.serviceFactory ?? getMusicService)();
    const data = await handler(svc, auth, body);
    sendJson(res, 200, { ok: true, data });
  } catch (err) {
    sendError(res, err, endpointName, uid);
  }
}

function makeEndpoint(
  endpointName: string,
  handler: (svc: MusicService, auth: UmeAuthContext, body: unknown) => Promise<unknown>,
  rateLimitPerMinute?: number
) {
  return onRequest(FUNCTION_OPTIONS, async (req, res) => {
    await processMusicAuthenticatedPost(req, res, handler, {
      endpointName,
      rateLimiter: rateLimitPerMinute ? getMusicRateLimiter() : undefined,
      rateLimitPerMinute,
    });
  });
}

// ===================== LISTENER DISCOVERY, SOCIAL & LIBRARY =====================

export const msGetHome = makeEndpoint('msGetHome', (svc, auth, body) =>
  svc.getHome(auth, (body ?? {}) as { query?: string; genre?: string }), 60
);

export const msGetArtistPage = makeEndpoint('msGetArtistPage', (svc, auth, body) =>
  svc.getArtistPage(auth, body), 60
);

export const msToggleFollow = makeEndpoint('msToggleFollow', (svc, auth, body) =>
  svc.toggleFollow(auth, body), 30
);

export const msToggleLike = makeEndpoint('msToggleLike', (svc, auth, body) =>
  svc.toggleLike(auth, body), 40
);

export const msManagePlaylist = makeEndpoint('msManagePlaylist', (svc, auth, body) =>
  svc.managePlaylist(auth, body), 30
);

// ===================== ARTIST APPLICATION & STUDIO =====================

export const msApplyArtist = makeEndpoint('msApplyArtist', (svc, auth, body) =>
  svc.applyAsArtist(auth, body), 10
);

export const msGetArtistDashboard = makeEndpoint('msGetArtistDashboard', (svc, auth) =>
  svc.getArtistDashboard(auth), 60
);

export const msUpdateArtistProfile = makeEndpoint('msUpdateArtistProfile', (svc, auth, body) =>
  svc.updateArtistProfile(auth, body), 20
);

export const msSaveAlbum = makeEndpoint('msSaveAlbum', (svc, auth, body) =>
  svc.saveAlbum(auth, body), 20
);

export const msInitiateTrackUpload = makeEndpoint('msInitiateTrackUpload', (svc, auth, body) =>
  svc.initiateTrackUpload(auth, body), 15
);

export const msUploadTrackMedia = makeEndpoint('msUploadTrackMedia', (svc, auth, body) =>
  svc.uploadTrackMedia(auth, body), 15
);

export const msRetryTrackUpload = makeEndpoint('msRetryTrackUpload', (svc, auth, body) =>
  svc.retryTrackProcessing(auth, body), 15
);

export const msUpdateTrack = makeEndpoint('msUpdateTrack', (svc, auth, body) =>
  svc.updateTrack(auth, body), 20
);

export const msDeleteTrack = makeEndpoint('msDeleteTrack', (svc, auth, body) =>
  svc.deleteTrack(auth, body), 15
);

// ===================== STREAMS, DOWNLOADS & PURCHASES =====================

export const msRecordStreamEvent = makeEndpoint('msRecordStreamEvent', (svc, auth, body) =>
  svc.recordStreamEvent(auth, body), 60
);

export const msVerifyRewardedDownload = makeEndpoint('msVerifyRewardedDownload', (svc, auth, body) =>
  svc.verifyRewardedAdDownload(auth, body), 15
);

export const msVerifyMusicPurchase = makeEndpoint('msVerifyMusicPurchase', (svc, auth, body) =>
  svc.verifyMusicPurchase(auth, body), 15
);

export const msRequestDownload = makeEndpoint('msRequestDownload', (svc, auth, body) =>
  svc.requestFreeOrEntitledDownload(auth, body), 30
);

// ===================== ARTIST LIVESTREAMS =====================

export const msStartLivestream = makeEndpoint('msStartLivestream', (svc, auth, body) =>
  svc.startLivestream(auth, body), 10
);

export const msEndLivestream = makeEndpoint('msEndLivestream', (svc, auth, body) =>
  svc.endLivestream(auth, body), 20
);

export const msListLivestreams = makeEndpoint('msListLivestreams', (svc, auth) =>
  svc.listLivestreams(auth), 60
);

export const msJoinLivestream = makeEndpoint('msJoinLivestream', (svc, auth, body) =>
  svc.joinLivestream(auth, body), 30
);

// ===================== PAYOUTS & REPORTING =====================

export const msSavePayoutAccount = makeEndpoint('msSavePayoutAccount', (svc, auth, body) =>
  svc.savePayoutAccount(auth, body), 10
);

export const msRequestWithdrawal = makeEndpoint('msRequestWithdrawal', (svc, auth, body) =>
  svc.requestWithdrawal(auth, body), 10
);

export const msReportContent = makeEndpoint('msReportContent', (svc, auth, body) =>
  svc.reportContent(auth, body), 10
);

// ===================== ADMIN CONSOLE =====================

export const msAdminGetOverview = makeEndpoint('msAdminGetOverview', (svc, auth) =>
  svc.adminGetOverview(auth)
);

export const msAdminReviewArtist = makeEndpoint('msAdminReviewArtist', (svc, auth, body) =>
  svc.adminReviewArtist(auth, body)
);

export const msAdminModerateTrack = makeEndpoint('msAdminModerateTrack', (svc, auth, body) =>
  svc.adminModerateTrack(auth, body)
);

export const msAdminSaveGenre = makeEndpoint('msAdminSaveGenre', (svc, auth, body) =>
  svc.adminSaveGenre(auth, body)
);

export const msAdminUpdateRoyaltySettings = makeEndpoint('msAdminUpdateRoyaltySettings', (svc, auth, body) =>
  svc.adminUpdateRoyaltySettings(auth, body)
);

export const msAdminRecordAdRevenuePool = makeEndpoint('msAdminRecordAdRevenuePool', (svc, auth, body) =>
  svc.adminRecordAdRevenuePool(auth, body)
);

export const msAdminPaymentAdjustment = makeEndpoint('msAdminPaymentAdjustment', (svc, auth, body) =>
  svc.adminHandlePaymentAdjustment(auth, body)
);

export const msAdminProcessWithdrawal = makeEndpoint('msAdminProcessWithdrawal', (svc, auth, body) =>
  svc.adminProcessWithdrawal(auth, body)
);

export const msAdminResolveReport = makeEndpoint('msAdminResolveReport', (svc, auth, body) =>
  svc.adminResolveReport(auth, body)
);

// ===================== AUTHENTICATED MEDIA DELIVERY =====================

export const msStreamAudio = onRequest(FUNCTION_OPTIONS, async (req, res) => {
  if (req.method !== 'GET' && req.method !== 'POST') {
    sendJson(res, 405, { ok: false, error: { code: 'METHOD_NOT_ALLOWED', message: 'Use GET or POST.' } });
    return;
  }
  try {
    const auth = await verifyBearerToken(req.headers.authorization);
    const trackIdFromQuery = typeof req.query.trackId === 'string' ? req.query.trackId : '';
    const bodyObj = req.method === 'POST' ? (parseRequestBody(req.body) as { trackId?: string }) : {};
    const trackId = (trackIdFromQuery || bodyObj.trackId || '').trim();
    if (!trackId) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'trackId parameter is required.');
    }
    const svc = getMusicService();
    const asset = await svc.getTrackStreamBytes(auth, trackId);
    const totalLength = asset.bytes.length;
    res.setHeader('Content-Type', asset.contentType || 'audio/mpeg');
    res.setHeader('Accept-Ranges', 'bytes');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Cache-Control', 'private, max-age=120');

    const rangeHeader = typeof req.headers.range === 'string' ? req.headers.range : '';
    const match = /^bytes=(\d*)-(\d*)$/i.exec(rangeHeader.trim());
    if (match && totalLength > 0) {
      const start = match[1] ? parseInt(match[1], 10) : 0;
      const endRaw = match[2] ? parseInt(match[2], 10) : totalLength - 1;
      const clampedStart = Math.max(0, Math.min(start, totalLength - 1));
      const clampedEnd = Math.max(clampedStart, Math.min(endRaw, totalLength - 1));
      const slice = asset.bytes.subarray(clampedStart, clampedEnd + 1);
      res.setHeader('Content-Range', `bytes ${clampedStart}-${clampedEnd}/${totalLength}`);
      res.setHeader('Content-Length', String(slice.length));
      res.status(206).send(slice);
      return;
    }

    res.setHeader('Content-Length', String(totalLength));
    res.status(200).send(asset.bytes);
  } catch (err) {
    sendError(res, err);
  }
});

export const msDownloadAudio = onRequest(FUNCTION_OPTIONS, async (req, res) => {
  if (req.method !== 'GET' && req.method !== 'POST') {
    sendJson(res, 405, { ok: false, error: { code: 'METHOD_NOT_ALLOWED', message: 'Use GET or POST.' } });
    return;
  }
  try {
    const auth = await verifyBearerToken(req.headers.authorization);
    const trackIdFromQuery = typeof req.query.trackId === 'string' ? req.query.trackId : '';
    const bodyObj = req.method === 'POST' ? (parseRequestBody(req.body) as { trackId?: string }) : {};
    const trackId = (trackIdFromQuery || bodyObj.trackId || '').trim();
    if (!trackId) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'trackId parameter is required.');
    }
    const svc = getMusicService();
    const asset = await svc.getTrackDownloadBytes(auth, trackId);
    res.setHeader('Content-Type', asset.contentType || 'audio/mpeg');
    res.setHeader('Content-Disposition', `attachment; filename="${asset.filename}"`);
    res.setHeader('Content-Length', String(asset.bytes.length));
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.status(200).send(asset.bytes);
  } catch (err) {
    sendError(res, err);
  }
});

export const msGetArtwork = onRequest(FUNCTION_OPTIONS, async (req, res) => {
  if (req.method !== 'GET' && req.method !== 'POST') {
    sendJson(res, 405, { ok: false, error: { code: 'METHOD_NOT_ALLOWED', message: 'Use GET or POST.' } });
    return;
  }
  try {
    const auth = await verifyBearerToken(req.headers.authorization);
    const trackIdFromQuery = typeof req.query.trackId === 'string' ? req.query.trackId : '';
    const bodyObj = req.method === 'POST' ? (parseRequestBody(req.body) as { trackId?: string }) : {};
    const trackId = (trackIdFromQuery || bodyObj.trackId || '').trim();
    if (!trackId) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'trackId parameter is required.');
    }
    const svc = getMusicService();
    const asset = await svc.getTrackArtworkBytes(auth, trackId);
    res.setHeader('Content-Type', asset.contentType || 'image/jpeg');
    res.setHeader('Content-Length', String(asset.bytes.length));
    res.setHeader('Cache-Control', 'private, max-age=600');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.status(200).send(asset.bytes);
  } catch (err) {
    sendError(res, err);
  }
});
