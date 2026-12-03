import * as admin from 'firebase-admin';
import { onRequest } from 'firebase-functions/v2/https';
import type { Request, Response } from 'express';
import { parseRequestBody } from '../monetization/endpoints';
import { FirestoreUmeStore } from '../monetization/store';
import { UmeAuthContext, UmeServiceError } from '../monetization/types';
import { VideoStudioService } from './handlers';
import { FirestoreVideoStudioStore } from './store';
import {
  enforceRateLimit,
  FirestoreRateLimiter,
  geminiApiKeySecret,
  logEndpointError,
  RateLimiter,
} from '../security/guard';

const FUNCTION_OPTIONS = {
  region: 'us-central1',
  cors: false,
  invoker: 'public' as const,
};

const GEMINI_FUNCTION_OPTIONS = {
  ...FUNCTION_OPTIONS,
  secrets: [geminiApiKeySecret],
};

function getVideoStudioService(): VideoStudioService {
  if (!admin.apps.length) {
    admin.initializeApp();
  }
  const db = admin.firestore();
  return new VideoStudioService(
    new FirestoreUmeStore(db),
    new FirestoreVideoStudioStore(db)
  );
}

function getVideoRateLimiter(): RateLimiter {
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

function sendError(res: Response, err: unknown, endpointName = 'vsEndpoint', uid?: string): void {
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

export async function processVideoAuthenticatedPost(
  req: Pick<Request, 'method' | 'headers' | 'body'>,
  res: Response,
  handler: (svc: VideoStudioService, auth: UmeAuthContext, body: unknown) => Promise<unknown>,
  deps?: {
    serviceFactory?: () => VideoStudioService;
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
  const endpointName = deps?.endpointName ?? 'vsEndpoint';
  let uid: string | undefined;
  try {
    const auth = await (deps?.tokenVerifier ?? verifyBearerToken)(req.headers.authorization);
    uid = auth.uid;
    if (deps?.rateLimiter && deps?.rateLimitPerMinute) {
      await enforceRateLimit(deps.rateLimiter, endpointName, auth.uid, deps.rateLimitPerMinute, 60_000);
    }
    const body = parseRequestBody(req.body);
    const svc = (deps?.serviceFactory ?? getVideoStudioService)();
    const data = await handler(svc, auth, body);
    sendJson(res, 200, { ok: true, data });
  } catch (err) {
    sendError(res, err, endpointName, uid);
  }
}

function makeEndpoint(
  endpointName: string,
  handler: (svc: VideoStudioService, auth: UmeAuthContext, body: unknown) => Promise<unknown>,
  opts: { withGeminiSecret?: boolean; rateLimitPerMinute?: number } = {}
) {
  return onRequest(opts.withGeminiSecret ? GEMINI_FUNCTION_OPTIONS : FUNCTION_OPTIONS, async (req, res) => {
    await processVideoAuthenticatedPost(req, res, handler, {
      endpointName,
      rateLimiter: opts.rateLimitPerMinute ? getVideoRateLimiter() : undefined,
      rateLimitPerMinute: opts.rateLimitPerMinute,
    });
  });
}

export const vsGetCapabilities = makeEndpoint('vsGetCapabilities', (svc, auth) => svc.getCapabilities(auth), {
  withGeminiSecret: true,
  rateLimitPerMinute: 60,
});

export const vsGenerateStoryboard = makeEndpoint('vsGenerateStoryboard', (svc, auth, body) =>
  svc.generateStoryboard(auth, body), { withGeminiSecret: true, rateLimitPerMinute: 20 }
);

export const vsUpdateStoryboard = makeEndpoint('vsUpdateStoryboard', (svc, auth, body) =>
  svc.updateStoryboard(auth, body)
);

export const vsApproveStoryboard = makeEndpoint('vsApproveStoryboard', (svc, auth, body) =>
  svc.approveStoryboard(auth, body)
);

export const vsListStoryboards = makeEndpoint('vsListStoryboards', (svc, auth) =>
  svc.listStoryboards(auth)
);

export const vsCreateVideoJob = makeEndpoint('vsCreateVideoJob', (svc, auth, body) =>
  svc.createVideoJob(auth, body), { withGeminiSecret: true, rateLimitPerMinute: 12 }
);

export const vsPollVideoJob = makeEndpoint('vsPollVideoJob', (svc, auth, body) =>
  svc.pollVideoJob(auth, body), { withGeminiSecret: true, rateLimitPerMinute: 60 }
);

export const vsCancelVideoJob = makeEndpoint('vsCancelVideoJob', (svc, auth, body) =>
  svc.cancelVideoJob(auth, body)
);

export const vsListVideoJobs = makeEndpoint('vsListVideoJobs', (svc, auth) =>
  svc.listUserJobs(auth)
);

export const vsSynthesizeVoiceover = makeEndpoint('vsSynthesizeVoiceover', (svc, auth, body) =>
  svc.synthesizeVoiceover(auth, body), { rateLimitPerMinute: 20 }
);

export const vsListLibrary = makeEndpoint('vsListLibrary', (svc, auth) => svc.listLibrary(auth));

export const vsSaveProject = makeEndpoint('vsSaveProject', (svc, auth, body) => svc.saveProject(auth, body));

export const vsDeleteProject = makeEndpoint('vsDeleteProject', (svc, auth, body) => svc.deleteProject(auth, body));

export const vsCreateFolder = makeEndpoint('vsCreateFolder', (svc, auth, body) => svc.createFolder(auth, body));

export const vsDeleteFolder = makeEndpoint('vsDeleteFolder', (svc, auth, body) => svc.deleteFolder(auth, body));

export const vsRecordExport = makeEndpoint('vsRecordExport', (svc, auth, body) => svc.recordExport(auth, body));

export const vsReportContent = makeEndpoint('vsReportContent', (svc, auth, body) =>
  svc.reportContent(auth, body), { rateLimitPerMinute: 10 }
);

export const vsAdminGetDashboard = makeEndpoint('vsAdminGetDashboard', (svc, auth) => svc.getAdminDashboard(auth), {
  withGeminiSecret: true,
});

export const vsAdminSaveProviderConfig = makeEndpoint('vsAdminSaveProviderConfig', (svc, auth, body) =>
  svc.adminSaveProviderConfig(auth, body)
);

export const vsAdminResolveJob = makeEndpoint('vsAdminResolveJob', (svc, auth, body) =>
  svc.adminResolveJob(auth, body)
);

export const vsAdminResolveReport = makeEndpoint('vsAdminResolveReport', (svc, auth, body) =>
  svc.adminResolveReport(auth, body)
);

/**
 * Authenticated proxy endpoint streaming a completed generated video to the verified owner
 * without ever exposing upstream provider API keys to the Android client.
 */
export const vsDownloadVideoAsset = onRequest(GEMINI_FUNCTION_OPTIONS, async (req, res) => {
  if (req.method !== 'GET' && req.method !== 'POST') {
    sendJson(res, 405, {
      ok: false,
      error: { code: 'METHOD_NOT_ALLOWED', message: 'Use GET or POST.' },
    });
    return;
  }
  let uid: string | undefined;
  try {
    const auth = await verifyBearerToken(req.headers.authorization);
    uid = auth.uid;
    const jobIdFromQuery = typeof req.query.jobId === 'string' ? req.query.jobId : '';
    const bodyObj = req.method === 'POST' ? (parseRequestBody(req.body) as { jobId?: string }) : {};
    const jobId = (jobIdFromQuery || bodyObj.jobId || '').trim();
    if (!jobId) {
      throw new UmeServiceError(400, 'INVALID_ARGUMENT', 'jobId parameter is required.');
    }
    const svc = getVideoStudioService();
    const asset = await svc.downloadJobAssetBytes(auth, jobId);
    res.setHeader('Content-Type', asset.contentType || 'video/mp4');
    res.setHeader('Content-Length', String(asset.bytes.length));
    res.setHeader('Cache-Control', 'private, max-age=300');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.status(200).send(asset.bytes);
  } catch (err) {
    sendError(res, err, 'vsDownloadVideoAsset', uid);
  }
});
