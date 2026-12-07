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
exports.vsDeleteFolder = exports.vsCreateFolder = exports.vsDeleteProject = exports.vsSaveProject = exports.vsListLibrary = exports.vsSynthesizeVoiceover = exports.vsListVideoJobs = exports.vsCancelVideoJob = exports.vsPollVideoJob = exports.vsCreateVideoJob = exports.vsListStoryboards = exports.vsApproveStoryboard = exports.vsUpdateStoryboard = exports.vsGenerateStoryboard = exports.vsGetCapabilities = exports.umePlayRtdnWebhook = exports.umeAdMobSsvCallback = exports.umeAdminAdjustUser = exports.umeUpdateMonetizationConfig = exports.umeGetAdminOverview = exports.umeGetRevenueDashboard = exports.umeAdminRecordAffiliateCommission = exports.umeListAffiliateCampaigns = exports.umeTrackAffiliateClick = exports.umeCreateAffiliateCampaign = exports.umeCheckAndConsumeAiUsage = exports.umeRecordAdEvent = exports.umeSyncSubscriptionStatus = exports.umeVerifyPlayPurchase = exports.verifyGooglePlayPurchase = exports.umePurchaseCredits = exports.purchaseCredits = exports.umeCreditReward = exports.creditReward = exports.umeVerifyRewardedAd = exports.verifyRewardedAd = exports.umeIssueRewardNonce = exports.issueRewardNonce = exports.umeGetTransactionHistory = exports.getTransactionHistory = exports.umeGetWalletBalance = exports.getWalletBalance = exports.umeGetUserState = exports.cgAiAssistantChat = exports.cgGenerateVideoPromptPlan = exports.cgGenerateVideoScript = exports.cgGenerateContentPackage = exports.generateVideoScript = exports.generateViralContent = exports.ai = void 0;
exports.msJoinLivestream = exports.msListLivestreams = exports.msEndLivestream = exports.msStartLivestream = exports.msGetArtwork = exports.msDownloadAudio = exports.msStreamAudio = exports.msAdminResolveReport = exports.msAdminProcessWithdrawal = exports.msAdminPaymentAdjustment = exports.msAdminRecordAdRevenuePool = exports.msAdminUpdateRoyaltySettings = exports.msAdminSaveGenre = exports.msAdminModerateTrack = exports.msAdminReviewArtist = exports.msAdminGetOverview = exports.msReportContent = exports.msRequestWithdrawal = exports.msSavePayoutAccount = exports.msRequestDownload = exports.msVerifyMusicPurchase = exports.msVerifyRewardedDownload = exports.msRecordStreamEvent = exports.msDeleteTrack = exports.msUpdateTrack = exports.msRetryTrackUpload = exports.msUploadTrackMedia = exports.msInitiateTrackUpload = exports.msSaveAlbum = exports.msUpdateArtistProfile = exports.msGetArtistDashboard = exports.msApplyArtist = exports.msManagePlaylist = exports.msToggleLike = exports.msToggleFollow = exports.msGetArtistPage = exports.msGetHome = exports.vsDownloadVideoAsset = exports.vsAdminResolveReport = exports.vsAdminResolveJob = exports.vsAdminSaveProviderConfig = exports.vsAdminGetDashboard = exports.vsReportContent = exports.vsRecordExport = void 0;
const firebase_1 = require("@genkit-ai/firebase");
const genkit_1 = require("genkit");
const googleai_1 = require("@genkit-ai/googleai");
const https_1 = require("firebase-functions/https");
const admin = __importStar(require("firebase-admin"));
const guard_1 = require("./security/guard");
// Initialize Firebase OpenTelemetry tracing and metrics for Cloud Monitoring
(0, firebase_1.enableFirebaseTelemetry)();
if (!admin.apps.length) {
    admin.initializeApp();
}
// Initialize Genkit instance with Gemini models
exports.ai = (0, genkit_1.genkit)({
    plugins: [(0, googleai_1.googleAI)()],
    model: googleai_1.googleAI.model('gemini-2.5-flash'),
});
/**
 * Genkit Flow: Generate Multiplatform Viral Social Content
 */
exports.generateViralContent = (0, https_1.onCallGenkit)({
    authPolicy: (auth) => !!auth,
    secrets: [guard_1.geminiApiKeySecret],
}, exports.ai.defineFlow({
    name: 'generateViralContent',
    inputSchema: genkit_1.z.object({
        topic: genkit_1.z.string(),
        platform: genkit_1.z.string().default('TikTok'),
        tone: genkit_1.z.string().default('Viral'),
    }),
    outputSchema: genkit_1.z.object({
        hooks: genkit_1.z.array(genkit_1.z.string()),
        caption: genkit_1.z.string(),
        hashtags: genkit_1.z.array(genkit_1.z.string()),
        cta: genkit_1.z.string(),
    }),
}, async (input) => {
    const response = await exports.ai.generate({
        prompt: `You are an expert social media copywriter.
Target Platform: ${input.platform}
Tone: ${input.tone}
Topic: ${input.topic}

Generate:
1. 3 high-retention pattern-interrupt hooks.
2. A viral caption optimized for engagement.
3. 5 trending, niche-specific hashtags.
4. A high-converting call to action (CTA).`,
        output: {
            schema: genkit_1.z.object({
                hooks: genkit_1.z.array(genkit_1.z.string()),
                caption: genkit_1.z.string(),
                hashtags: genkit_1.z.array(genkit_1.z.string()),
                cta: genkit_1.z.string(),
            }),
        },
    });
    if (!response.output) {
        throw new Error('Gemini did not return structured viral content output.');
    }
    return response.output;
}));
/**
 * Genkit Flow: Generate Scene-by-Scene Video Script
 */
exports.generateVideoScript = (0, https_1.onCallGenkit)({
    authPolicy: (auth) => !!auth,
    secrets: [guard_1.geminiApiKeySecret],
}, exports.ai.defineFlow({
    name: 'generateVideoScript',
    inputSchema: genkit_1.z.object({
        topic: genkit_1.z.string(),
        durationSeconds: genkit_1.z.number().default(30),
    }),
    outputSchema: genkit_1.z.object({
        title: genkit_1.z.string(),
        scenes: genkit_1.z.array(genkit_1.z.object({
            sceneNumber: genkit_1.z.number(),
            durationSeconds: genkit_1.z.number(),
            visualDescription: genkit_1.z.string(),
            voiceoverText: genkit_1.z.string(),
            onScreenText: genkit_1.z.string(),
        })),
    }),
}, async (input) => {
    const response = await exports.ai.generate({
        prompt: `Write a viral ${input.durationSeconds}-second short-form video script about "${input.topic}".
Include shot directions, punchy voiceover lines, and on-screen text directives.`,
        output: {
            schema: genkit_1.z.object({
                title: genkit_1.z.string(),
                scenes: genkit_1.z.array(genkit_1.z.object({
                    sceneNumber: genkit_1.z.number(),
                    durationSeconds: genkit_1.z.number(),
                    visualDescription: genkit_1.z.string(),
                    voiceoverText: genkit_1.z.string(),
                    onScreenText: genkit_1.z.string(),
                })),
            }),
        },
    });
    if (!response.output) {
        throw new Error('Gemini did not return structured video script output.');
    }
    return response.output;
}));
// Social Copy, Scripts, Video Prompts & AI Copilot Cloud Functions
var contentGenerator_1 = require("./content/contentGenerator");
Object.defineProperty(exports, "cgGenerateContentPackage", { enumerable: true, get: function () { return contentGenerator_1.cgGenerateContentPackage; } });
Object.defineProperty(exports, "cgGenerateVideoScript", { enumerable: true, get: function () { return contentGenerator_1.cgGenerateVideoScript; } });
Object.defineProperty(exports, "cgGenerateVideoPromptPlan", { enumerable: true, get: function () { return contentGenerator_1.cgGenerateVideoPromptPlan; } });
Object.defineProperty(exports, "cgAiAssistantChat", { enumerable: true, get: function () { return contentGenerator_1.cgAiAssistantChat; } });
// Universal Monetization Engine (UME 1.0) Cloud Functions
var endpoints_1 = require("./monetization/endpoints");
Object.defineProperty(exports, "umeGetUserState", { enumerable: true, get: function () { return endpoints_1.umeGetUserState; } });
Object.defineProperty(exports, "getWalletBalance", { enumerable: true, get: function () { return endpoints_1.getWalletBalance; } });
Object.defineProperty(exports, "umeGetWalletBalance", { enumerable: true, get: function () { return endpoints_1.umeGetWalletBalance; } });
Object.defineProperty(exports, "getTransactionHistory", { enumerable: true, get: function () { return endpoints_1.getTransactionHistory; } });
Object.defineProperty(exports, "umeGetTransactionHistory", { enumerable: true, get: function () { return endpoints_1.umeGetTransactionHistory; } });
Object.defineProperty(exports, "issueRewardNonce", { enumerable: true, get: function () { return endpoints_1.issueRewardNonce; } });
Object.defineProperty(exports, "umeIssueRewardNonce", { enumerable: true, get: function () { return endpoints_1.umeIssueRewardNonce; } });
Object.defineProperty(exports, "verifyRewardedAd", { enumerable: true, get: function () { return endpoints_1.verifyRewardedAd; } });
Object.defineProperty(exports, "umeVerifyRewardedAd", { enumerable: true, get: function () { return endpoints_1.umeVerifyRewardedAd; } });
Object.defineProperty(exports, "creditReward", { enumerable: true, get: function () { return endpoints_1.creditReward; } });
Object.defineProperty(exports, "umeCreditReward", { enumerable: true, get: function () { return endpoints_1.umeCreditReward; } });
Object.defineProperty(exports, "purchaseCredits", { enumerable: true, get: function () { return endpoints_1.purchaseCredits; } });
Object.defineProperty(exports, "umePurchaseCredits", { enumerable: true, get: function () { return endpoints_1.umePurchaseCredits; } });
Object.defineProperty(exports, "verifyGooglePlayPurchase", { enumerable: true, get: function () { return endpoints_1.verifyGooglePlayPurchase; } });
Object.defineProperty(exports, "umeVerifyPlayPurchase", { enumerable: true, get: function () { return endpoints_1.umeVerifyPlayPurchase; } });
Object.defineProperty(exports, "umeSyncSubscriptionStatus", { enumerable: true, get: function () { return endpoints_1.umeSyncSubscriptionStatus; } });
Object.defineProperty(exports, "umeRecordAdEvent", { enumerable: true, get: function () { return endpoints_1.umeRecordAdEvent; } });
Object.defineProperty(exports, "umeCheckAndConsumeAiUsage", { enumerable: true, get: function () { return endpoints_1.umeCheckAndConsumeAiUsage; } });
Object.defineProperty(exports, "umeCreateAffiliateCampaign", { enumerable: true, get: function () { return endpoints_1.umeCreateAffiliateCampaign; } });
Object.defineProperty(exports, "umeTrackAffiliateClick", { enumerable: true, get: function () { return endpoints_1.umeTrackAffiliateClick; } });
Object.defineProperty(exports, "umeListAffiliateCampaigns", { enumerable: true, get: function () { return endpoints_1.umeListAffiliateCampaigns; } });
Object.defineProperty(exports, "umeAdminRecordAffiliateCommission", { enumerable: true, get: function () { return endpoints_1.umeAdminRecordAffiliateCommission; } });
Object.defineProperty(exports, "umeGetRevenueDashboard", { enumerable: true, get: function () { return endpoints_1.umeGetRevenueDashboard; } });
Object.defineProperty(exports, "umeGetAdminOverview", { enumerable: true, get: function () { return endpoints_1.umeGetAdminOverview; } });
Object.defineProperty(exports, "umeUpdateMonetizationConfig", { enumerable: true, get: function () { return endpoints_1.umeUpdateMonetizationConfig; } });
Object.defineProperty(exports, "umeAdminAdjustUser", { enumerable: true, get: function () { return endpoints_1.umeAdminAdjustUser; } });
Object.defineProperty(exports, "umeAdMobSsvCallback", { enumerable: true, get: function () { return endpoints_1.umeAdMobSsvCallback; } });
Object.defineProperty(exports, "umePlayRtdnWebhook", { enumerable: true, get: function () { return endpoints_1.umePlayRtdnWebhook; } });
// AI Video Studio Cloud Functions
var endpoints_2 = require("./videoStudio/endpoints");
Object.defineProperty(exports, "vsGetCapabilities", { enumerable: true, get: function () { return endpoints_2.vsGetCapabilities; } });
Object.defineProperty(exports, "vsGenerateStoryboard", { enumerable: true, get: function () { return endpoints_2.vsGenerateStoryboard; } });
Object.defineProperty(exports, "vsUpdateStoryboard", { enumerable: true, get: function () { return endpoints_2.vsUpdateStoryboard; } });
Object.defineProperty(exports, "vsApproveStoryboard", { enumerable: true, get: function () { return endpoints_2.vsApproveStoryboard; } });
Object.defineProperty(exports, "vsListStoryboards", { enumerable: true, get: function () { return endpoints_2.vsListStoryboards; } });
Object.defineProperty(exports, "vsCreateVideoJob", { enumerable: true, get: function () { return endpoints_2.vsCreateVideoJob; } });
Object.defineProperty(exports, "vsPollVideoJob", { enumerable: true, get: function () { return endpoints_2.vsPollVideoJob; } });
Object.defineProperty(exports, "vsCancelVideoJob", { enumerable: true, get: function () { return endpoints_2.vsCancelVideoJob; } });
Object.defineProperty(exports, "vsListVideoJobs", { enumerable: true, get: function () { return endpoints_2.vsListVideoJobs; } });
Object.defineProperty(exports, "vsSynthesizeVoiceover", { enumerable: true, get: function () { return endpoints_2.vsSynthesizeVoiceover; } });
Object.defineProperty(exports, "vsListLibrary", { enumerable: true, get: function () { return endpoints_2.vsListLibrary; } });
Object.defineProperty(exports, "vsSaveProject", { enumerable: true, get: function () { return endpoints_2.vsSaveProject; } });
Object.defineProperty(exports, "vsDeleteProject", { enumerable: true, get: function () { return endpoints_2.vsDeleteProject; } });
Object.defineProperty(exports, "vsCreateFolder", { enumerable: true, get: function () { return endpoints_2.vsCreateFolder; } });
Object.defineProperty(exports, "vsDeleteFolder", { enumerable: true, get: function () { return endpoints_2.vsDeleteFolder; } });
Object.defineProperty(exports, "vsRecordExport", { enumerable: true, get: function () { return endpoints_2.vsRecordExport; } });
Object.defineProperty(exports, "vsReportContent", { enumerable: true, get: function () { return endpoints_2.vsReportContent; } });
Object.defineProperty(exports, "vsAdminGetDashboard", { enumerable: true, get: function () { return endpoints_2.vsAdminGetDashboard; } });
Object.defineProperty(exports, "vsAdminSaveProviderConfig", { enumerable: true, get: function () { return endpoints_2.vsAdminSaveProviderConfig; } });
Object.defineProperty(exports, "vsAdminResolveJob", { enumerable: true, get: function () { return endpoints_2.vsAdminResolveJob; } });
Object.defineProperty(exports, "vsAdminResolveReport", { enumerable: true, get: function () { return endpoints_2.vsAdminResolveReport; } });
Object.defineProperty(exports, "vsDownloadVideoAsset", { enumerable: true, get: function () { return endpoints_2.vsDownloadVideoAsset; } });
// Artist Music Upload, Streaming & Dual Monetization Cloud Functions
var endpoints_3 = require("./music/endpoints");
Object.defineProperty(exports, "msGetHome", { enumerable: true, get: function () { return endpoints_3.msGetHome; } });
Object.defineProperty(exports, "msGetArtistPage", { enumerable: true, get: function () { return endpoints_3.msGetArtistPage; } });
Object.defineProperty(exports, "msToggleFollow", { enumerable: true, get: function () { return endpoints_3.msToggleFollow; } });
Object.defineProperty(exports, "msToggleLike", { enumerable: true, get: function () { return endpoints_3.msToggleLike; } });
Object.defineProperty(exports, "msManagePlaylist", { enumerable: true, get: function () { return endpoints_3.msManagePlaylist; } });
Object.defineProperty(exports, "msApplyArtist", { enumerable: true, get: function () { return endpoints_3.msApplyArtist; } });
Object.defineProperty(exports, "msGetArtistDashboard", { enumerable: true, get: function () { return endpoints_3.msGetArtistDashboard; } });
Object.defineProperty(exports, "msUpdateArtistProfile", { enumerable: true, get: function () { return endpoints_3.msUpdateArtistProfile; } });
Object.defineProperty(exports, "msSaveAlbum", { enumerable: true, get: function () { return endpoints_3.msSaveAlbum; } });
Object.defineProperty(exports, "msInitiateTrackUpload", { enumerable: true, get: function () { return endpoints_3.msInitiateTrackUpload; } });
Object.defineProperty(exports, "msUploadTrackMedia", { enumerable: true, get: function () { return endpoints_3.msUploadTrackMedia; } });
Object.defineProperty(exports, "msRetryTrackUpload", { enumerable: true, get: function () { return endpoints_3.msRetryTrackUpload; } });
Object.defineProperty(exports, "msUpdateTrack", { enumerable: true, get: function () { return endpoints_3.msUpdateTrack; } });
Object.defineProperty(exports, "msDeleteTrack", { enumerable: true, get: function () { return endpoints_3.msDeleteTrack; } });
Object.defineProperty(exports, "msRecordStreamEvent", { enumerable: true, get: function () { return endpoints_3.msRecordStreamEvent; } });
Object.defineProperty(exports, "msVerifyRewardedDownload", { enumerable: true, get: function () { return endpoints_3.msVerifyRewardedDownload; } });
Object.defineProperty(exports, "msVerifyMusicPurchase", { enumerable: true, get: function () { return endpoints_3.msVerifyMusicPurchase; } });
Object.defineProperty(exports, "msRequestDownload", { enumerable: true, get: function () { return endpoints_3.msRequestDownload; } });
Object.defineProperty(exports, "msSavePayoutAccount", { enumerable: true, get: function () { return endpoints_3.msSavePayoutAccount; } });
Object.defineProperty(exports, "msRequestWithdrawal", { enumerable: true, get: function () { return endpoints_3.msRequestWithdrawal; } });
Object.defineProperty(exports, "msReportContent", { enumerable: true, get: function () { return endpoints_3.msReportContent; } });
Object.defineProperty(exports, "msAdminGetOverview", { enumerable: true, get: function () { return endpoints_3.msAdminGetOverview; } });
Object.defineProperty(exports, "msAdminReviewArtist", { enumerable: true, get: function () { return endpoints_3.msAdminReviewArtist; } });
Object.defineProperty(exports, "msAdminModerateTrack", { enumerable: true, get: function () { return endpoints_3.msAdminModerateTrack; } });
Object.defineProperty(exports, "msAdminSaveGenre", { enumerable: true, get: function () { return endpoints_3.msAdminSaveGenre; } });
Object.defineProperty(exports, "msAdminUpdateRoyaltySettings", { enumerable: true, get: function () { return endpoints_3.msAdminUpdateRoyaltySettings; } });
Object.defineProperty(exports, "msAdminRecordAdRevenuePool", { enumerable: true, get: function () { return endpoints_3.msAdminRecordAdRevenuePool; } });
Object.defineProperty(exports, "msAdminPaymentAdjustment", { enumerable: true, get: function () { return endpoints_3.msAdminPaymentAdjustment; } });
Object.defineProperty(exports, "msAdminProcessWithdrawal", { enumerable: true, get: function () { return endpoints_3.msAdminProcessWithdrawal; } });
Object.defineProperty(exports, "msAdminResolveReport", { enumerable: true, get: function () { return endpoints_3.msAdminResolveReport; } });
Object.defineProperty(exports, "msStreamAudio", { enumerable: true, get: function () { return endpoints_3.msStreamAudio; } });
Object.defineProperty(exports, "msDownloadAudio", { enumerable: true, get: function () { return endpoints_3.msDownloadAudio; } });
Object.defineProperty(exports, "msGetArtwork", { enumerable: true, get: function () { return endpoints_3.msGetArtwork; } });
Object.defineProperty(exports, "msStartLivestream", { enumerable: true, get: function () { return endpoints_3.msStartLivestream; } });
Object.defineProperty(exports, "msEndLivestream", { enumerable: true, get: function () { return endpoints_3.msEndLivestream; } });
Object.defineProperty(exports, "msListLivestreams", { enumerable: true, get: function () { return endpoints_3.msListLivestreams; } });
Object.defineProperty(exports, "msJoinLivestream", { enumerable: true, get: function () { return endpoints_3.msJoinLivestream; } });
//# sourceMappingURL=index.js.map