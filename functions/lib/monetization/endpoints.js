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
exports.umePlayRtdnWebhook = exports.umeAdMobSsvCallback = exports.umeAdminAdjustUser = exports.umeUpdateMonetizationConfig = exports.umeGetAdminOverview = exports.umeGetRevenueDashboard = exports.umeAdminRecordAffiliateCommission = exports.umeListAffiliateCampaigns = exports.umeTrackAffiliateClick = exports.umeCreateAffiliateCampaign = exports.umeCheckAndConsumeAiUsage = exports.umeRecordAdEvent = exports.umeSyncSubscriptionStatus = exports.umeVerifyPlayPurchase = exports.verifyGooglePlayPurchase = exports.umePurchaseCredits = exports.purchaseCredits = exports.umeCreditReward = exports.creditReward = exports.umeVerifyRewardedAd = exports.verifyRewardedAd = exports.umeIssueRewardNonce = exports.issueRewardNonce = exports.umeGetTransactionHistory = exports.getTransactionHistory = exports.umeGetWalletBalance = exports.getWalletBalance = exports.umeGetUserState = void 0;
exports.parseRequestBody = parseRequestBody;
exports.processAuthenticatedPost = processAuthenticatedPost;
exports.processSsvCallback = processSsvCallback;
exports.processPlayRtdnPost = processPlayRtdnPost;
const admin = __importStar(require("firebase-admin"));
const https_1 = require("firebase-functions/v2/https");
const handlers_1 = require("./handlers");
const store_1 = require("./store");
const guard_1 = require("../security/guard");
const FUNCTION_OPTIONS = {
    region: 'us-central1',
    cors: false,
    invoker: 'public',
};
function getService() {
    if (!admin.apps.length) {
        admin.initializeApp();
    }
    return new handlers_1.UmeMonetizationService(new store_1.FirestoreUmeStore(admin.firestore()));
}
function getUmeRateLimiter() {
    if (!admin.apps.length) {
        admin.initializeApp();
    }
    return new guard_1.FirestoreRateLimiter(admin.firestore());
}
async function defaultVerifyBearerToken(authHeader) {
    if (!authHeader || !authHeader.startsWith('Bearer ')) {
        throw new handlers_1.UmeServiceError(401, 'MISSING_TOKEN', 'Authorization: Bearer <Firebase ID token> header is required.');
    }
    const idToken = authHeader.slice('Bearer '.length).trim();
    if (!idToken) {
        throw new handlers_1.UmeServiceError(401, 'EMPTY_TOKEN', 'Empty bearer token.');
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
        throw new handlers_1.UmeServiceError(401, 'INVALID_TOKEN', 'Invalid or expired Firebase ID token.');
    }
}
function parseRequestBody(rawBody) {
    if (rawBody === undefined || rawBody === null || rawBody === '') {
        return {};
    }
    if (Buffer.isBuffer(rawBody)) {
        const asText = rawBody.toString('utf8').trim();
        if (!asText)
            return {};
        try {
            return JSON.parse(asText);
        }
        catch {
            throw new handlers_1.UmeServiceError(400, 'INVALID_JSON', 'Request body must be valid JSON.');
        }
    }
    if (typeof rawBody === 'string') {
        const trimmed = rawBody.trim();
        if (!trimmed)
            return {};
        try {
            return JSON.parse(trimmed);
        }
        catch {
            throw new handlers_1.UmeServiceError(400, 'INVALID_JSON', 'Request body must be valid JSON.');
        }
    }
    if (typeof rawBody === 'object') {
        return rawBody;
    }
    throw new handlers_1.UmeServiceError(400, 'INVALID_JSON', 'Request body must be a JSON object.');
}
function sendJson(res, statusCode, payload) {
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Cache-Control', 'no-store');
    res.status(statusCode).json(payload);
}
function sendError(res, err, endpointName = 'umeEndpoint', uid) {
    (0, guard_1.logEndpointError)(endpointName, uid, err);
    if (err instanceof handlers_1.UmeServiceError) {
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
async function processAuthenticatedPost(req, res, handler, deps) {
    if (req.method !== 'POST') {
        sendJson(res, 405, {
            ok: false,
            error: { code: 'METHOD_NOT_ALLOWED', message: 'Use POST.' },
        });
        return;
    }
    const endpointName = deps?.endpointName ?? 'umeEndpoint';
    let uid;
    try {
        const verifyToken = deps?.tokenVerifier ?? defaultVerifyBearerToken;
        const auth = await verifyToken(req.headers.authorization);
        uid = auth.uid;
        if (deps?.rateLimiter && deps?.rateLimitPerMinute) {
            await (0, guard_1.enforceRateLimit)(deps.rateLimiter, endpointName, auth.uid, deps.rateLimitPerMinute, 60_000);
        }
        const body = parseRequestBody(req.body);
        const svc = (deps?.serviceFactory ?? getService)();
        const data = await handler(svc, auth, body);
        sendJson(res, 200, { ok: true, data });
    }
    catch (err) {
        sendError(res, err, endpointName, uid);
    }
}
async function processSsvCallback(req, res, serviceFactory = getService) {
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
    }
    catch (err) {
        sendError(res, err, 'umeAdMobSsvCallback');
    }
}
async function processPlayRtdnPost(req, res, serviceFactory = getService) {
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
    }
    catch (err) {
        sendError(res, err, 'umePlayRtdnWebhook');
    }
}
function makeAuthenticatedPostEndpoint(endpointName, handler, rateLimitPerMinute) {
    return (0, https_1.onRequest)(FUNCTION_OPTIONS, async (req, res) => {
        await processAuthenticatedPost(req, res, handler, {
            endpointName,
            rateLimiter: rateLimitPerMinute ? getUmeRateLimiter() : undefined,
            rateLimitPerMinute,
        });
    });
}
exports.umeGetUserState = makeAuthenticatedPostEndpoint('umeGetUserState', (svc, auth) => svc.getUserState(auth), 60);
exports.getWalletBalance = makeAuthenticatedPostEndpoint('getWalletBalance', (svc, auth) => svc.getWalletBalance(auth), 60);
exports.umeGetWalletBalance = makeAuthenticatedPostEndpoint('getWalletBalance', (svc, auth) => svc.getWalletBalance(auth), 60);
exports.getTransactionHistory = makeAuthenticatedPostEndpoint('getTransactionHistory', (svc, auth, body) => svc.getTransactionHistory(auth, body), 60);
exports.umeGetTransactionHistory = makeAuthenticatedPostEndpoint('getTransactionHistory', (svc, auth, body) => svc.getTransactionHistory(auth, body), 60);
exports.issueRewardNonce = makeAuthenticatedPostEndpoint('issueRewardNonce', (svc, auth, body) => svc.issueRewardNonce(auth, body), 15);
exports.umeIssueRewardNonce = makeAuthenticatedPostEndpoint('issueRewardNonce', (svc, auth, body) => svc.issueRewardNonce(auth, body), 15);
exports.verifyRewardedAd = makeAuthenticatedPostEndpoint('verifyRewardedAd', (svc, auth, body) => svc.verifyAndCreditRewardedAd(auth, body), 15);
exports.umeVerifyRewardedAd = makeAuthenticatedPostEndpoint('verifyRewardedAd', (svc, auth, body) => svc.verifyAndCreditRewardedAd(auth, body), 15);
exports.creditReward = makeAuthenticatedPostEndpoint('creditReward', (svc, auth, body) => svc.creditReward(auth, body), 15);
exports.umeCreditReward = makeAuthenticatedPostEndpoint('creditReward', (svc, auth, body) => svc.creditReward(auth, body), 15);
exports.purchaseCredits = makeAuthenticatedPostEndpoint('purchaseCredits', (svc, auth, body) => svc.purchaseCredits(auth, body), 15);
exports.umePurchaseCredits = makeAuthenticatedPostEndpoint('purchaseCredits', (svc, auth, body) => svc.purchaseCredits(auth, body), 15);
exports.verifyGooglePlayPurchase = makeAuthenticatedPostEndpoint('verifyGooglePlayPurchase', (svc, auth, body) => svc.verifyGooglePlayPurchase(auth, body), 15);
exports.umeVerifyPlayPurchase = makeAuthenticatedPostEndpoint('verifyGooglePlayPurchase', (svc, auth, body) => svc.verifyGooglePlayPurchase(auth, body), 15);
exports.umeSyncSubscriptionStatus = makeAuthenticatedPostEndpoint('umeSyncSubscriptionStatus', (svc, auth) => svc.syncSubscriptionStatus(auth), 30);
exports.umeRecordAdEvent = makeAuthenticatedPostEndpoint('umeRecordAdEvent', (svc, auth, body) => svc.recordAdEvent(auth, body), 60);
exports.umeCheckAndConsumeAiUsage = makeAuthenticatedPostEndpoint('umeCheckAndConsumeAiUsage', (svc, auth, body) => svc.checkAndConsumeAiUsage(auth, body), 60);
exports.umeCreateAffiliateCampaign = makeAuthenticatedPostEndpoint('umeCreateAffiliateCampaign', (svc, auth, body) => svc.createAffiliateCampaign(auth, body), 30);
exports.umeTrackAffiliateClick = makeAuthenticatedPostEndpoint('umeTrackAffiliateClick', (svc, auth, body) => svc.trackAffiliateClick(auth, body), 60);
exports.umeListAffiliateCampaigns = makeAuthenticatedPostEndpoint('umeListAffiliateCampaigns', (svc, auth) => svc.listAffiliateCampaigns(auth));
exports.umeAdminRecordAffiliateCommission = makeAuthenticatedPostEndpoint('umeAdminRecordAffiliateCommission', (svc, auth, body) => svc.adminRecordAffiliateCommission(auth, body));
exports.umeGetRevenueDashboard = makeAuthenticatedPostEndpoint('umeGetRevenueDashboard', (svc, auth, body) => {
    const rawPeriod = body?.periodType;
    const periodType = rawPeriod === 'WEEKLY' || rawPeriod === 'MONTHLY' ? rawPeriod : 'DAILY';
    return svc.getRevenueDashboard(auth, periodType);
});
exports.umeGetAdminOverview = makeAuthenticatedPostEndpoint('umeGetAdminOverview', (svc, auth) => svc.getAdminOverview(auth));
exports.umeUpdateMonetizationConfig = makeAuthenticatedPostEndpoint('umeUpdateMonetizationConfig', (svc, auth, body) => svc.updateMonetizationConfig(auth, body));
exports.umeAdminAdjustUser = makeAuthenticatedPostEndpoint('umeAdminAdjustUser', (svc, auth, body) => svc.adminAdjustUser(auth, body));
/**
 * Official Google AdMob Rewarded Video Server-Side Verification (SSV) webhook callback.
 * Google invokes this GET endpoint with an ECDSA-SHA256 signed query string.
 */
exports.umeAdMobSsvCallback = (0, https_1.onRequest)(FUNCTION_OPTIONS, async (req, res) => {
    await processSsvCallback(req, res);
});
/**
 * Google Play Real-Time Developer Notifications (RTDN) webhook receiver for Pub/Sub push.
 */
exports.umePlayRtdnWebhook = (0, https_1.onRequest)(FUNCTION_OPTIONS, async (req, res) => {
    await processPlayRtdnPost(req, res);
});
//# sourceMappingURL=endpoints.js.map