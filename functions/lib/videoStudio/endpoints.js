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
exports.vsDownloadVideoAsset = exports.vsAdminResolveReport = exports.vsAdminResolveJob = exports.vsAdminSaveProviderConfig = exports.vsAdminGetDashboard = exports.vsReportContent = exports.vsRecordExport = exports.vsDeleteFolder = exports.vsCreateFolder = exports.vsDeleteProject = exports.vsSaveProject = exports.vsListLibrary = exports.vsSynthesizeVoiceover = exports.vsListVideoJobs = exports.vsCancelVideoJob = exports.vsPollVideoJob = exports.vsCreateVideoJob = exports.vsListStoryboards = exports.vsApproveStoryboard = exports.vsUpdateStoryboard = exports.vsGenerateStoryboard = exports.vsGetCapabilities = void 0;
exports.processVideoAuthenticatedPost = processVideoAuthenticatedPost;
const admin = __importStar(require("firebase-admin"));
const https_1 = require("firebase-functions/v2/https");
const endpoints_1 = require("../monetization/endpoints");
const store_1 = require("../monetization/store");
const types_1 = require("../monetization/types");
const handlers_1 = require("./handlers");
const store_2 = require("./store");
const guard_1 = require("../security/guard");
const FUNCTION_OPTIONS = {
    region: 'us-central1',
    cors: false,
    invoker: 'public',
};
const GEMINI_FUNCTION_OPTIONS = {
    ...FUNCTION_OPTIONS,
    secrets: [guard_1.geminiApiKeySecret],
};
function getVideoStudioService() {
    if (!admin.apps.length) {
        admin.initializeApp();
    }
    const db = admin.firestore();
    return new handlers_1.VideoStudioService(new store_1.FirestoreUmeStore(db), new store_2.FirestoreVideoStudioStore(db));
}
function getVideoRateLimiter() {
    if (!admin.apps.length) {
        admin.initializeApp();
    }
    return new guard_1.FirestoreRateLimiter(admin.firestore());
}
async function verifyBearerToken(authHeader) {
    if (!authHeader || !authHeader.startsWith('Bearer ')) {
        throw new types_1.UmeServiceError(401, 'MISSING_TOKEN', 'Authorization: Bearer <Firebase ID token> header is required.');
    }
    const idToken = authHeader.slice('Bearer '.length).trim();
    if (!idToken) {
        throw new types_1.UmeServiceError(401, 'EMPTY_TOKEN', 'Empty bearer token.');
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
    }
    catch {
        throw new types_1.UmeServiceError(401, 'INVALID_TOKEN', 'Invalid or expired Firebase ID token.');
    }
}
function sendJson(res, statusCode, payload) {
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Cache-Control', 'no-store');
    res.status(statusCode).json(payload);
}
function sendError(res, err, endpointName = 'vsEndpoint', uid) {
    (0, guard_1.logEndpointError)(endpointName, uid, err);
    if (err instanceof types_1.UmeServiceError) {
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
async function processVideoAuthenticatedPost(req, res, handler, deps) {
    if (req.method !== 'POST') {
        sendJson(res, 405, {
            ok: false,
            error: { code: 'METHOD_NOT_ALLOWED', message: 'Use POST.' },
        });
        return;
    }
    const endpointName = deps?.endpointName ?? 'vsEndpoint';
    let uid;
    try {
        const auth = await (deps?.tokenVerifier ?? verifyBearerToken)(req.headers.authorization);
        uid = auth.uid;
        if (deps?.rateLimiter && deps?.rateLimitPerMinute) {
            await (0, guard_1.enforceRateLimit)(deps.rateLimiter, endpointName, auth.uid, deps.rateLimitPerMinute, 60_000);
        }
        const body = (0, endpoints_1.parseRequestBody)(req.body);
        const svc = (deps?.serviceFactory ?? getVideoStudioService)();
        const data = await handler(svc, auth, body);
        sendJson(res, 200, { ok: true, data });
    }
    catch (err) {
        sendError(res, err, endpointName, uid);
    }
}
function makeEndpoint(endpointName, handler, opts = {}) {
    return (0, https_1.onRequest)(opts.withGeminiSecret ? GEMINI_FUNCTION_OPTIONS : FUNCTION_OPTIONS, async (req, res) => {
        await processVideoAuthenticatedPost(req, res, handler, {
            endpointName,
            rateLimiter: opts.rateLimitPerMinute ? getVideoRateLimiter() : undefined,
            rateLimitPerMinute: opts.rateLimitPerMinute,
        });
    });
}
exports.vsGetCapabilities = makeEndpoint('vsGetCapabilities', (svc, auth) => svc.getCapabilities(auth), {
    withGeminiSecret: true,
    rateLimitPerMinute: 60,
});
exports.vsGenerateStoryboard = makeEndpoint('vsGenerateStoryboard', (svc, auth, body) => svc.generateStoryboard(auth, body), { withGeminiSecret: true, rateLimitPerMinute: 20 });
exports.vsUpdateStoryboard = makeEndpoint('vsUpdateStoryboard', (svc, auth, body) => svc.updateStoryboard(auth, body));
exports.vsApproveStoryboard = makeEndpoint('vsApproveStoryboard', (svc, auth, body) => svc.approveStoryboard(auth, body));
exports.vsListStoryboards = makeEndpoint('vsListStoryboards', (svc, auth) => svc.listStoryboards(auth));
exports.vsCreateVideoJob = makeEndpoint('vsCreateVideoJob', (svc, auth, body) => svc.createVideoJob(auth, body), { withGeminiSecret: true, rateLimitPerMinute: 12 });
exports.vsPollVideoJob = makeEndpoint('vsPollVideoJob', (svc, auth, body) => svc.pollVideoJob(auth, body), { withGeminiSecret: true, rateLimitPerMinute: 60 });
exports.vsCancelVideoJob = makeEndpoint('vsCancelVideoJob', (svc, auth, body) => svc.cancelVideoJob(auth, body));
exports.vsListVideoJobs = makeEndpoint('vsListVideoJobs', (svc, auth) => svc.listUserJobs(auth));
exports.vsSynthesizeVoiceover = makeEndpoint('vsSynthesizeVoiceover', (svc, auth, body) => svc.synthesizeVoiceover(auth, body), { rateLimitPerMinute: 20 });
exports.vsListLibrary = makeEndpoint('vsListLibrary', (svc, auth) => svc.listLibrary(auth));
exports.vsSaveProject = makeEndpoint('vsSaveProject', (svc, auth, body) => svc.saveProject(auth, body));
exports.vsDeleteProject = makeEndpoint('vsDeleteProject', (svc, auth, body) => svc.deleteProject(auth, body));
exports.vsCreateFolder = makeEndpoint('vsCreateFolder', (svc, auth, body) => svc.createFolder(auth, body));
exports.vsDeleteFolder = makeEndpoint('vsDeleteFolder', (svc, auth, body) => svc.deleteFolder(auth, body));
exports.vsRecordExport = makeEndpoint('vsRecordExport', (svc, auth, body) => svc.recordExport(auth, body));
exports.vsReportContent = makeEndpoint('vsReportContent', (svc, auth, body) => svc.reportContent(auth, body), { rateLimitPerMinute: 10 });
exports.vsAdminGetDashboard = makeEndpoint('vsAdminGetDashboard', (svc, auth) => svc.getAdminDashboard(auth), {
    withGeminiSecret: true,
});
exports.vsAdminSaveProviderConfig = makeEndpoint('vsAdminSaveProviderConfig', (svc, auth, body) => svc.adminSaveProviderConfig(auth, body));
exports.vsAdminResolveJob = makeEndpoint('vsAdminResolveJob', (svc, auth, body) => svc.adminResolveJob(auth, body));
exports.vsAdminResolveReport = makeEndpoint('vsAdminResolveReport', (svc, auth, body) => svc.adminResolveReport(auth, body));
/**
 * Authenticated proxy endpoint streaming a completed generated video to the verified owner
 * without ever exposing upstream provider API keys to the Android client.
 */
exports.vsDownloadVideoAsset = (0, https_1.onRequest)(GEMINI_FUNCTION_OPTIONS, async (req, res) => {
    if (req.method !== 'GET' && req.method !== 'POST') {
        sendJson(res, 405, {
            ok: false,
            error: { code: 'METHOD_NOT_ALLOWED', message: 'Use GET or POST.' },
        });
        return;
    }
    let uid;
    try {
        const auth = await verifyBearerToken(req.headers.authorization);
        uid = auth.uid;
        const jobIdFromQuery = typeof req.query.jobId === 'string' ? req.query.jobId : '';
        const bodyObj = req.method === 'POST' ? (0, endpoints_1.parseRequestBody)(req.body) : {};
        const jobId = (jobIdFromQuery || bodyObj.jobId || '').trim();
        if (!jobId) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'jobId parameter is required.');
        }
        const svc = getVideoStudioService();
        const asset = await svc.downloadJobAssetBytes(auth, jobId);
        res.setHeader('Content-Type', asset.contentType || 'video/mp4');
        res.setHeader('Content-Length', String(asset.bytes.length));
        res.setHeader('Cache-Control', 'private, max-age=300');
        res.setHeader('X-Content-Type-Options', 'nosniff');
        res.status(200).send(asset.bytes);
    }
    catch (err) {
        sendError(res, err, 'vsDownloadVideoAsset', uid);
    }
});
//# sourceMappingURL=endpoints.js.map