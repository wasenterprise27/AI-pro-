"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.JoinLivestreamSchema = exports.EndLivestreamSchema = exports.StartLivestreamSchema = exports.AdminResolveReportSchema = exports.AdminProcessWithdrawalSchema = exports.AdminRecordAdRevenuePoolSchema = exports.AdminUpdateRoyaltySettingsSchema = exports.AdminSaveGenreSchema = exports.AdminModerateTrackSchema = exports.AdminReviewArtistSchema = exports.ReportMusicContentSchema = exports.RequestWithdrawalSchema = exports.SavePayoutAccountSchema = exports.PaymentAdjustmentSchema = exports.VerifyMusicPurchaseSchema = exports.VerifyRewardedDownloadSchema = exports.RecordStreamEventSchema = exports.ManagePlaylistSchema = exports.UpdateTrackSchema = exports.UploadTrackMediaSchema = exports.InitiateTrackUploadSchema = exports.SaveAlbumSchema = exports.UpdateArtistProfileSchema = exports.ApplyArtistSchema = exports.DefaultRoyaltySettings = void 0;
const zod_1 = require("zod");
exports.DefaultRoyaltySettings = {
    settingsId: 'global',
    adRevenueArtistPoolPct: 70,
    adRevenuePlatformPct: 30,
    paidDownloadArtistPct: 80,
    paidDownloadPlatformPct: 20,
    estimatedStoreFeePct: 15,
    estimatedTaxReservePct: 0,
    minimumWithdrawalUsd: 20,
    requireVerifiedPayoutAccount: true,
    minValidStreamSeconds: 30,
    streamDedupeWindowSeconds: 600,
    maxDailyStreamsPerUserPerTrack: 5,
    updatedAtMs: 0,
    updatedByUid: 'system',
};
// Validation Schemas
exports.ApplyArtistSchema = zod_1.z.object({
    stageName: zod_1.z.string().trim().min(2).max(80),
    legalName: zod_1.z.string().trim().min(2).max(120),
    bio: zod_1.z.string().trim().min(10).max(600),
    countryCode: zod_1.z.string().trim().min(2).max(4).transform((s) => s.toUpperCase()),
    preferredCurrency: zod_1.z.string().trim().min(3).max(4).transform((s) => s.toUpperCase()),
    primaryGenre: zod_1.z.string().trim().min(2).max(60),
    portfolioUrl: zod_1.z.string().trim().max(300).optional().default(''),
    distributionRightsConfirmed: zod_1.z.boolean().refine((v) => v === true, {
        message: 'You must confirm ownership or distribution rights.',
    }),
});
exports.UpdateArtistProfileSchema = zod_1.z.object({
    stageName: zod_1.z.string().trim().min(2).max(80).optional(),
    bio: zod_1.z.string().trim().max(600).optional(),
    countryCode: zod_1.z.string().trim().min(2).max(4).optional(),
    preferredCurrency: zod_1.z.string().trim().min(3).max(4).optional(),
    primaryGenre: zod_1.z.string().trim().min(2).max(60).optional(),
    socialLink: zod_1.z.string().trim().max(300).optional(),
    notifyOnEarning: zod_1.z.boolean().optional(),
    notifyOnModeration: zod_1.z.boolean().optional(),
});
exports.SaveAlbumSchema = zod_1.z.object({
    albumId: zod_1.z.string().trim().max(120).optional().default(''),
    title: zod_1.z.string().trim().min(2).max(120),
    description: zod_1.z.string().trim().max(800).optional().default(''),
    genre: zod_1.z.string().trim().min(2).max(60),
    releaseDate: zod_1.z.string().trim().min(4).max(30).optional().default(() => new Date().toISOString().slice(0, 10)),
    accessRule: zod_1.z.enum(['FREE', 'REWARDED_AD', 'PAID']).default('FREE'),
    priceUsd: zod_1.z.number().min(0).max(500).optional().default(0),
    playProductId: zod_1.z.string().trim().max(120).optional().default(''),
    trackIds: zod_1.z.array(zod_1.z.string().trim()).max(100).optional().default([]),
});
exports.InitiateTrackUploadSchema = zod_1.z.object({
    title: zod_1.z.string().trim().min(2).max(120),
    albumId: zod_1.z.string().trim().max(120).optional().default(''),
    albumTitle: zod_1.z.string().trim().max(120).optional().default('Single'),
    genre: zod_1.z.string().trim().min(2).max(60),
    description: zod_1.z.string().trim().max(1000).optional().default(''),
    releaseDate: zod_1.z.string().trim().min(4).max(30).optional().default(() => new Date().toISOString().slice(0, 10)),
    audioFormat: zod_1.z.enum(['MP3', 'WAV', 'FLAC', 'AAC']),
    fileSizeBytes: zod_1.z.number().int().min(128).max(25 * 1024 * 1024),
    audioSha256: zod_1.z.string().trim().min(16).max(128),
    durationSeconds: zod_1.z.number().int().min(1).max(7200).optional().default(0),
    accessRule: zod_1.z.enum(['FREE', 'REWARDED_AD', 'PAID']),
    priceUsd: zod_1.z.number().min(0).max(200).optional().default(0),
    playProductId: zod_1.z.string().trim().max(120).optional().default(''),
    distributionRightsConfirmed: zod_1.z.boolean().refine((v) => v === true, {
        message: 'Distribution rights confirmation is required.',
    }),
});
exports.UploadTrackMediaSchema = zod_1.z.object({
    trackId: zod_1.z.string().trim().min(4).max(120),
    audioBase64: zod_1.z.string().min(16),
    audioMimeType: zod_1.z.string().trim().min(5).max(80),
    artworkBase64: zod_1.z.string().optional().default(''),
    artworkMimeType: zod_1.z.string().trim().max(80).optional().default(''),
});
exports.UpdateTrackSchema = zod_1.z.object({
    trackId: zod_1.z.string().trim().min(4).max(120),
    title: zod_1.z.string().trim().min(2).max(120).optional(),
    genre: zod_1.z.string().trim().min(2).max(60).optional(),
    description: zod_1.z.string().trim().max(1000).optional(),
    accessRule: zod_1.z.enum(['FREE', 'REWARDED_AD', 'PAID']).optional(),
    priceUsd: zod_1.z.number().min(0).max(200).optional(),
    playProductId: zod_1.z.string().trim().max(120).optional(),
    albumId: zod_1.z.string().trim().max(120).optional(),
});
exports.ManagePlaylistSchema = zod_1.z.object({
    action: zod_1.z.enum(['CREATE', 'RENAME', 'DELETE', 'ADD_TRACK', 'REMOVE_TRACK']),
    playlistId: zod_1.z.string().trim().max(120).optional().default(''),
    name: zod_1.z.string().trim().max(100).optional().default(''),
    description: zod_1.z.string().trim().max(400).optional().default(''),
    trackId: zod_1.z.string().trim().max(120).optional().default(''),
});
exports.RecordStreamEventSchema = zod_1.z.object({
    trackId: zod_1.z.string().trim().min(4).max(120),
    sessionId: zod_1.z.string().trim().min(6).max(120),
    playedSeconds: zod_1.z.number().min(1).max(10800),
});
exports.VerifyRewardedDownloadSchema = zod_1.z.object({
    trackId: zod_1.z.string().trim().min(4).max(120),
    nonce: zod_1.z.string().trim().min(8).max(120),
    adUnitId: zod_1.z.string().trim().min(4).max(120),
    adPlaybackCompleted: zod_1.z.boolean(),
});
exports.VerifyMusicPurchaseSchema = zod_1.z.object({
    targetType: zod_1.z.enum(['TRACK', 'ALBUM']).default('TRACK'),
    targetId: zod_1.z.string().trim().min(4).max(120),
    productId: zod_1.z.string().trim().min(2).max(120),
    purchaseToken: zod_1.z.string().trim().min(6).max(512),
    orderId: zod_1.z.string().trim().max(160).optional().default(''),
    packageName: zod_1.z.string().trim().min(3).max(120),
    reportedAmountUsd: zod_1.z.number().min(0).max(1000).optional().default(0),
    currencyCode: zod_1.z.string().trim().min(3).max(8).optional().default('USD'),
});
exports.PaymentAdjustmentSchema = zod_1.z.object({
    purchaseTxId: zod_1.z.string().trim().min(4).max(120),
    status: zod_1.z.enum(['REFUNDED', 'CHARGEBACK', 'FAILED']),
    reason: zod_1.z.string().trim().min(3).max(400),
});
exports.SavePayoutAccountSchema = zod_1.z.object({
    countryCode: zod_1.z.string().trim().min(2).max(4).transform((s) => s.toUpperCase()),
    currencyCode: zod_1.z.string().trim().min(3).max(4).transform((s) => s.toUpperCase()),
    providerId: zod_1.z.enum(['STRIPE_CONNECT', 'PAYSTACK', 'WISE', 'BANK_MANUAL_REVIEW']),
    accountHolderName: zod_1.z.string().trim().min(2).max(120),
    accountIdentifier: zod_1.z.string().trim().min(4).max(120),
});
exports.RequestWithdrawalSchema = zod_1.z.object({
    payoutAccountId: zod_1.z.string().trim().min(4).max(120),
    amountUsd: zod_1.z.number().min(1).max(100000),
    idempotencyKey: zod_1.z.string().trim().min(6).max(120),
});
exports.ReportMusicContentSchema = zod_1.z.object({
    trackId: zod_1.z.string().trim().min(4).max(120),
    reason: zod_1.z.enum([
        'COPYRIGHT_INFRINGEMENT',
        'UNAUTHORIZED_DISTRIBUTION',
        'EXPLICIT_OR_UNSAFE',
        'STREAM_FRAUD',
        'OTHER',
    ]),
    details: zod_1.z.string().trim().min(5).max(1000),
    rightsOwnerContact: zod_1.z.string().trim().max(200).optional().default(''),
});
exports.AdminReviewArtistSchema = zod_1.z.object({
    applicationId: zod_1.z.string().trim().max(120).optional().default(''),
    artistId: zod_1.z.string().trim().max(120).optional().default(''),
    action: zod_1.z.enum(['APPROVE', 'REJECT', 'SUSPEND', 'REINSTATE']),
    notes: zod_1.z.string().trim().max(400).optional().default(''),
});
exports.AdminModerateTrackSchema = zod_1.z.object({
    trackId: zod_1.z.string().trim().min(4).max(120),
    status: zod_1.z.enum(['APPROVED', 'REJECTED', 'REMOVED']),
    notes: zod_1.z.string().trim().max(500).optional().default(''),
});
exports.AdminSaveGenreSchema = zod_1.z.object({
    name: zod_1.z.string().trim().min(2).max(60),
    active: zod_1.z.boolean().optional().default(true),
});
exports.AdminUpdateRoyaltySettingsSchema = zod_1.z.object({
    adRevenueArtistPoolPct: zod_1.z.number().min(0).max(100),
    adRevenuePlatformPct: zod_1.z.number().min(0).max(100),
    paidDownloadArtistPct: zod_1.z.number().min(0).max(100),
    paidDownloadPlatformPct: zod_1.z.number().min(0).max(100),
    estimatedStoreFeePct: zod_1.z.number().min(0).max(50),
    estimatedTaxReservePct: zod_1.z.number().min(0).max(50),
    minimumWithdrawalUsd: zod_1.z.number().min(1).max(10000),
    requireVerifiedPayoutAccount: zod_1.z.boolean(),
    minValidStreamSeconds: zod_1.z.number().int().min(10).max(120),
    streamDedupeWindowSeconds: zod_1.z.number().int().min(30).max(86400),
    maxDailyStreamsPerUserPerTrack: zod_1.z.number().int().min(1).max(100),
});
exports.AdminRecordAdRevenuePoolSchema = zod_1.z.object({
    periodKey: zod_1.z.string().trim().min(4).max(40),
    verifiedAdMobRevenueUsd: zod_1.z.number().positive().max(1000000),
});
exports.AdminProcessWithdrawalSchema = zod_1.z.object({
    withdrawalId: zod_1.z.string().trim().min(4).max(120),
    action: zod_1.z.enum(['SET_PROCESSING', 'CONFIRM_PAID', 'REJECT']),
    providerPayoutRef: zod_1.z.string().trim().max(160).optional().default(''),
    providerConfirmed: zod_1.z.boolean().optional().default(false),
    adminNotes: zod_1.z.string().trim().max(500).optional().default(''),
});
exports.AdminResolveReportSchema = zod_1.z.object({
    reportId: zod_1.z.string().trim().min(4).max(120),
    status: zod_1.z.enum(['UNDER_REVIEW', 'CONTENT_REMOVED', 'DISMISSED']),
    reviewNotes: zod_1.z.string().trim().max(500).optional().default(''),
});
exports.StartLivestreamSchema = zod_1.z.object({
    title: zod_1.z.string().trim().min(2, 'Livestream title must be at least 2 characters.').max(120),
    genre: zod_1.z.string().trim().min(2).max(60).optional().default('Afrobeats'),
    streamUrl: zod_1.z.string().trim().max(400).optional().default(''),
});
exports.EndLivestreamSchema = zod_1.z.object({
    streamId: zod_1.z.string().trim().min(4).max(120),
});
exports.JoinLivestreamSchema = zod_1.z.object({
    streamId: zod_1.z.string().trim().min(4).max(120),
});
//# sourceMappingURL=types.js.map