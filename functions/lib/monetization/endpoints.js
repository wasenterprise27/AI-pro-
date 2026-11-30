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
exports.umeAdMobSsvCallback = exports.umeAdminAdjustUser = exports.umeUpdateMonetizationConfig = exports.umeGetAdminOverview = exports.umeGetRevenueDashboard = exports.umeAdminRecordAffiliateCommission = exports.umeListAffiliateCampaigns = exports.umeTrackAffiliateClick = exports.umeCreateAffiliateCampaign = exports.umeCheckAndConsumeAiUsage = exports.umeRecordAdEvent = exports.umeVerifyPlayPurchase = exports.umeVerifyRewardedAd = exports.umeIssueRewardNonce = exports.umeGetUserState = void 0;
const admin = __importStar(require("firebase-admin"));
const https_1 = require("firebase-functions/v2/https");
const handlers_1 = require("./handlers");
const store_1 = require("./store");
function getService() {
    if (!admin.apps.length) {
        admin.initializeApp();
    }
    return new handlers_1.UmeMonetizationService(new store_1.FirestoreUmeStore(admin.firestore()));
}
async function authenticateBearerRequest(req) {
    const authHeader = req.headers.authorization;
    if (!authHeader || !authHeader.startsWith('Bearer ')) {
        throw new handlers_1.UmeServiceError(401, 'MISSING_TOKEN', 'Authorization: Bearer <Firebase ID token> header is required.');
    }
    const idToken = authHeader.slice('Bearer '.length).trim();
    if (!idToken) {
        throw new handlers_1.UmeServiceError(401, 'EMPTY_TOKEN', 'Empty bearer token.');
    }
    try {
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
function sendError(res, err) {
    if (err instanceof handlers_1.UmeServiceError) {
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
function setSecurityHeaders(res) {
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Cache-Control', 'no-store');
}
function makeAuthenticatedPostEndpoint(handler) {
    return (0, https_1.onRequest)({ cors: false }, async (req, res) => {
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
        }
        catch (err) {
            sendError(res, err);
        }
    });
}
exports.umeGetUserState = makeAuthenticatedPostEndpoint((svc, auth) => svc.getUserState(auth));
exports.umeIssueRewardNonce = makeAuthenticatedPostEndpoint((svc, auth, body) => svc.issueRewardNonce(auth, body));
exports.umeVerifyRewardedAd = makeAuthenticatedPostEndpoint((svc, auth, body) => svc.verifyAndCreditRewardedAd(auth, body));
exports.umeVerifyPlayPurchase = makeAuthenticatedPostEndpoint((svc, auth, body) => svc.verifyAndRecordPlayPurchase(auth, body));
exports.umeRecordAdEvent = makeAuthenticatedPostEndpoint((svc, auth, body) => svc.recordAdEvent(auth, body));
exports.umeCheckAndConsumeAiUsage = makeAuthenticatedPostEndpoint((svc, auth, body) => svc.checkAndConsumeAiUsage(auth, body));
exports.umeCreateAffiliateCampaign = makeAuthenticatedPostEndpoint((svc, auth, body) => svc.createAffiliateCampaign(auth, body));
exports.umeTrackAffiliateClick = makeAuthenticatedPostEndpoint((svc, auth, body) => svc.trackAffiliateClick(auth, body));
exports.umeListAffiliateCampaigns = makeAuthenticatedPostEndpoint((svc, auth) => svc.listAffiliateCampaigns(auth));
exports.umeAdminRecordAffiliateCommission = makeAuthenticatedPostEndpoint((svc, auth, body) => svc.adminRecordAffiliateCommission(auth, body));
exports.umeGetRevenueDashboard = makeAuthenticatedPostEndpoint((svc, auth, body) => {
    const rawPeriod = body?.periodType;
    const periodType = rawPeriod === 'WEEKLY' || rawPeriod === 'MONTHLY' ? rawPeriod : 'DAILY';
    return svc.getRevenueDashboard(auth, periodType);
});
exports.umeGetAdminOverview = makeAuthenticatedPostEndpoint((svc, auth) => svc.getAdminOverview(auth));
exports.umeUpdateMonetizationConfig = makeAuthenticatedPostEndpoint((svc, auth, body) => svc.updateMonetizationConfig(auth, body));
exports.umeAdminAdjustUser = makeAuthenticatedPostEndpoint((svc, auth, body) => svc.adminAdjustUser(auth, body));
/**
 * Official Google AdMob Rewarded Video Server-Side Verification (SSV) webhook callback.
 * Google invokes this GET endpoint with an ECDSA-SHA256 signed query string.
 */
exports.umeAdMobSsvCallback = (0, https_1.onRequest)({ cors: false }, async (req, res) => {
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
    }
    catch (err) {
        sendError(res, err);
    }
});
//# sourceMappingURL=endpoints.js.map