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
exports.msGetArtwork = exports.msDownloadAudio = exports.msStreamAudio = exports.msAdminResolveReport = exports.msAdminProcessWithdrawal = exports.msAdminPaymentAdjustment = exports.msAdminRecordAdRevenuePool = exports.msAdminUpdateRoyaltySettings = exports.msAdminSaveGenre = exports.msAdminModerateTrack = exports.msAdminReviewArtist = exports.msAdminGetOverview = exports.msReportContent = exports.msRequestWithdrawal = exports.msSavePayoutAccount = exports.msJoinLivestream = exports.msListLivestreams = exports.msEndLivestream = exports.msStartLivestream = exports.msRequestDownload = exports.msVerifyMusicPurchase = exports.msVerifyRewardedDownload = exports.msRecordStreamEvent = exports.msDeleteTrack = exports.msUpdateTrack = exports.msRetryTrackUpload = exports.msUploadTrackMedia = exports.msInitiateTrackUpload = exports.msSaveAlbum = exports.msUpdateArtistProfile = exports.msGetArtistDashboard = exports.msApplyArtist = exports.msManagePlaylist = exports.msToggleLike = exports.msToggleFollow = exports.msGetArtistPage = exports.msGetHome = void 0;
exports.processMusicAuthenticatedPost = processMusicAuthenticatedPost;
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
function getMusicService() {
    if (!admin.apps.length) {
        admin.initializeApp();
    }
    const db = admin.firestore();
    return new handlers_1.MusicService(new store_1.FirestoreUmeStore(db), new store_2.FirestoreMusicStore(db));
}
function getMusicRateLimiter() {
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
function sendError(res, err, endpointName = 'msEndpoint', uid) {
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
async function processMusicAuthenticatedPost(req, res, handler, deps) {
    if (req.method !== 'POST') {
        sendJson(res, 405, {
            ok: false,
            error: { code: 'METHOD_NOT_ALLOWED', message: 'Use POST.' },
        });
        return;
    }
    const endpointName = deps?.endpointName ?? 'msEndpoint';
    let uid;
    try {
        const auth = await (deps?.tokenVerifier ?? verifyBearerToken)(req.headers.authorization);
        uid = auth.uid;
        if (deps?.rateLimiter && deps?.rateLimitPerMinute) {
            await (0, guard_1.enforceRateLimit)(deps.rateLimiter, endpointName, auth.uid, deps.rateLimitPerMinute, 60_000);
        }
        const body = (0, endpoints_1.parseRequestBody)(req.body);
        const svc = (deps?.serviceFactory ?? getMusicService)();
        const data = await handler(svc, auth, body);
        sendJson(res, 200, { ok: true, data });
    }
    catch (err) {
        sendError(res, err, endpointName, uid);
    }
}
function makeEndpoint(endpointName, handler, rateLimitPerMinute) {
    return (0, https_1.onRequest)(FUNCTION_OPTIONS, async (req, res) => {
        await processMusicAuthenticatedPost(req, res, handler, {
            endpointName,
            rateLimiter: rateLimitPerMinute ? getMusicRateLimiter() : undefined,
            rateLimitPerMinute,
        });
    });
}
// ===================== LISTENER DISCOVERY, SOCIAL & LIBRARY =====================
exports.msGetHome = makeEndpoint('msGetHome', (svc, auth, body) => svc.getHome(auth, (body ?? {})), 60);
exports.msGetArtistPage = makeEndpoint('msGetArtistPage', (svc, auth, body) => svc.getArtistPage(auth, body), 60);
exports.msToggleFollow = makeEndpoint('msToggleFollow', (svc, auth, body) => svc.toggleFollow(auth, body), 30);
exports.msToggleLike = makeEndpoint('msToggleLike', (svc, auth, body) => svc.toggleLike(auth, body), 40);
exports.msManagePlaylist = makeEndpoint('msManagePlaylist', (svc, auth, body) => svc.managePlaylist(auth, body), 30);
// ===================== ARTIST APPLICATION & STUDIO =====================
exports.msApplyArtist = makeEndpoint('msApplyArtist', (svc, auth, body) => svc.applyAsArtist(auth, body), 10);
exports.msGetArtistDashboard = makeEndpoint('msGetArtistDashboard', (svc, auth) => svc.getArtistDashboard(auth), 60);
exports.msUpdateArtistProfile = makeEndpoint('msUpdateArtistProfile', (svc, auth, body) => svc.updateArtistProfile(auth, body), 20);
exports.msSaveAlbum = makeEndpoint('msSaveAlbum', (svc, auth, body) => svc.saveAlbum(auth, body), 20);
exports.msInitiateTrackUpload = makeEndpoint('msInitiateTrackUpload', (svc, auth, body) => svc.initiateTrackUpload(auth, body), 15);
exports.msUploadTrackMedia = makeEndpoint('msUploadTrackMedia', (svc, auth, body) => svc.uploadTrackMedia(auth, body), 15);
exports.msRetryTrackUpload = makeEndpoint('msRetryTrackUpload', (svc, auth, body) => svc.retryTrackProcessing(auth, body), 15);
exports.msUpdateTrack = makeEndpoint('msUpdateTrack', (svc, auth, body) => svc.updateTrack(auth, body), 20);
exports.msDeleteTrack = makeEndpoint('msDeleteTrack', (svc, auth, body) => svc.deleteTrack(auth, body), 15);
// ===================== STREAMS, DOWNLOADS & PURCHASES =====================
exports.msRecordStreamEvent = makeEndpoint('msRecordStreamEvent', (svc, auth, body) => svc.recordStreamEvent(auth, body), 60);
exports.msVerifyRewardedDownload = makeEndpoint('msVerifyRewardedDownload', (svc, auth, body) => svc.verifyRewardedAdDownload(auth, body), 15);
exports.msVerifyMusicPurchase = makeEndpoint('msVerifyMusicPurchase', (svc, auth, body) => svc.verifyMusicPurchase(auth, body), 15);
exports.msRequestDownload = makeEndpoint('msRequestDownload', (svc, auth, body) => svc.requestFreeOrEntitledDownload(auth, body), 30);
// ===================== ARTIST LIVESTREAMS =====================
exports.msStartLivestream = makeEndpoint('msStartLivestream', (svc, auth, body) => svc.startLivestream(auth, body), 10);
exports.msEndLivestream = makeEndpoint('msEndLivestream', (svc, auth, body) => svc.endLivestream(auth, body), 20);
exports.msListLivestreams = makeEndpoint('msListLivestreams', (svc, auth) => svc.listLivestreams(auth), 60);
exports.msJoinLivestream = makeEndpoint('msJoinLivestream', (svc, auth, body) => svc.joinLivestream(auth, body), 30);
// ===================== PAYOUTS & REPORTING =====================
exports.msSavePayoutAccount = makeEndpoint('msSavePayoutAccount', (svc, auth, body) => svc.savePayoutAccount(auth, body), 10);
exports.msRequestWithdrawal = makeEndpoint('msRequestWithdrawal', (svc, auth, body) => svc.requestWithdrawal(auth, body), 10);
exports.msReportContent = makeEndpoint('msReportContent', (svc, auth, body) => svc.reportContent(auth, body), 10);
// ===================== ADMIN CONSOLE =====================
exports.msAdminGetOverview = makeEndpoint('msAdminGetOverview', (svc, auth) => svc.adminGetOverview(auth));
exports.msAdminReviewArtist = makeEndpoint('msAdminReviewArtist', (svc, auth, body) => svc.adminReviewArtist(auth, body));
exports.msAdminModerateTrack = makeEndpoint('msAdminModerateTrack', (svc, auth, body) => svc.adminModerateTrack(auth, body));
exports.msAdminSaveGenre = makeEndpoint('msAdminSaveGenre', (svc, auth, body) => svc.adminSaveGenre(auth, body));
exports.msAdminUpdateRoyaltySettings = makeEndpoint('msAdminUpdateRoyaltySettings', (svc, auth, body) => svc.adminUpdateRoyaltySettings(auth, body));
exports.msAdminRecordAdRevenuePool = makeEndpoint('msAdminRecordAdRevenuePool', (svc, auth, body) => svc.adminRecordAdRevenuePool(auth, body));
exports.msAdminPaymentAdjustment = makeEndpoint('msAdminPaymentAdjustment', (svc, auth, body) => svc.adminHandlePaymentAdjustment(auth, body));
exports.msAdminProcessWithdrawal = makeEndpoint('msAdminProcessWithdrawal', (svc, auth, body) => svc.adminProcessWithdrawal(auth, body));
exports.msAdminResolveReport = makeEndpoint('msAdminResolveReport', (svc, auth, body) => svc.adminResolveReport(auth, body));
// ===================== AUTHENTICATED MEDIA DELIVERY =====================
exports.msStreamAudio = (0, https_1.onRequest)(FUNCTION_OPTIONS, async (req, res) => {
    if (req.method !== 'GET' && req.method !== 'POST') {
        sendJson(res, 405, { ok: false, error: { code: 'METHOD_NOT_ALLOWED', message: 'Use GET or POST.' } });
        return;
    }
    try {
        const auth = await verifyBearerToken(req.headers.authorization);
        const trackIdFromQuery = typeof req.query.trackId === 'string' ? req.query.trackId : '';
        const bodyObj = req.method === 'POST' ? (0, endpoints_1.parseRequestBody)(req.body) : {};
        const trackId = (trackIdFromQuery || bodyObj.trackId || '').trim();
        if (!trackId) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'trackId parameter is required.');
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
    }
    catch (err) {
        sendError(res, err);
    }
});
exports.msDownloadAudio = (0, https_1.onRequest)(FUNCTION_OPTIONS, async (req, res) => {
    if (req.method !== 'GET' && req.method !== 'POST') {
        sendJson(res, 405, { ok: false, error: { code: 'METHOD_NOT_ALLOWED', message: 'Use GET or POST.' } });
        return;
    }
    try {
        const auth = await verifyBearerToken(req.headers.authorization);
        const trackIdFromQuery = typeof req.query.trackId === 'string' ? req.query.trackId : '';
        const bodyObj = req.method === 'POST' ? (0, endpoints_1.parseRequestBody)(req.body) : {};
        const trackId = (trackIdFromQuery || bodyObj.trackId || '').trim();
        if (!trackId) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'trackId parameter is required.');
        }
        const svc = getMusicService();
        const asset = await svc.getTrackDownloadBytes(auth, trackId);
        res.setHeader('Content-Type', asset.contentType || 'audio/mpeg');
        res.setHeader('Content-Disposition', `attachment; filename="${asset.filename}"`);
        res.setHeader('Content-Length', String(asset.bytes.length));
        res.setHeader('Cache-Control', 'no-store');
        res.setHeader('X-Content-Type-Options', 'nosniff');
        res.status(200).send(asset.bytes);
    }
    catch (err) {
        sendError(res, err);
    }
});
exports.msGetArtwork = (0, https_1.onRequest)(FUNCTION_OPTIONS, async (req, res) => {
    if (req.method !== 'GET' && req.method !== 'POST') {
        sendJson(res, 405, { ok: false, error: { code: 'METHOD_NOT_ALLOWED', message: 'Use GET or POST.' } });
        return;
    }
    try {
        const auth = await verifyBearerToken(req.headers.authorization);
        const trackIdFromQuery = typeof req.query.trackId === 'string' ? req.query.trackId : '';
        const bodyObj = req.method === 'POST' ? (0, endpoints_1.parseRequestBody)(req.body) : {};
        const trackId = (trackIdFromQuery || bodyObj.trackId || '').trim();
        if (!trackId) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'trackId parameter is required.');
        }
        const svc = getMusicService();
        const asset = await svc.getTrackArtworkBytes(auth, trackId);
        res.setHeader('Content-Type', asset.contentType || 'image/jpeg');
        res.setHeader('Content-Length', String(asset.bytes.length));
        res.setHeader('Cache-Control', 'private, max-age=600');
        res.setHeader('X-Content-Type-Options', 'nosniff');
        res.status(200).send(asset.bytes);
    }
    catch (err) {
        sendError(res, err);
    }
});
//# sourceMappingURL=endpoints.js.map