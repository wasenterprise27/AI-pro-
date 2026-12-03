import { z } from 'zod';

export type MusicRole = 'LISTENER' | 'ARTIST' | 'ADMIN';
export type ArtistStatus = 'NONE' | 'PENDING' | 'APPROVED' | 'REJECTED' | 'SUSPENDED';
export type TrackAccessRule = 'FREE' | 'REWARDED_AD' | 'PAID';
export type AudioFormat = 'MP3' | 'WAV' | 'FLAC' | 'AAC';
export type TrackProcessingStatus =
  | 'AWAITING_UPLOAD'
  | 'UPLOADING'
  | 'VALIDATING'
  | 'PROCESSING'
  | 'READY'
  | 'FAILED';
export type TrackModerationStatus = 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED' | 'REMOVED';
export type EarningSource =
  | 'AD_REVENUE_POOL'
  | 'PAID_DOWNLOAD'
  | 'STREAMING_BONUS'
  | 'PREMIUM_PURCHASE'
  | 'REFUND_REVERSAL'
  | 'CHARGEBACK_REVERSAL'
  | 'WITHDRAWAL_DEBIT'
  | 'WITHDRAWAL_REVERSAL';
export type WithdrawalStatus = 'PENDING' | 'PROCESSING' | 'PAID' | 'REJECTED';
export type MusicReportReason =
  | 'COPYRIGHT_INFRINGEMENT'
  | 'UNAUTHORIZED_DISTRIBUTION'
  | 'EXPLICIT_OR_UNSAFE'
  | 'STREAM_FRAUD'
  | 'OTHER';
export type MusicReportStatus = 'OPEN' | 'UNDER_REVIEW' | 'CONTENT_REMOVED' | 'DISMISSED';

export interface MusicGenre {
  genreId: string;
  name: string;
  slug: string;
  active: boolean;
  trackCount: number;
  updatedAtMs: number;
}

export interface ArtistApplication {
  applicationId: string;
  userId: string;
  stageName: string;
  legalName: string;
  bio: string;
  countryCode: string;
  preferredCurrency: string;
  primaryGenre: string;
  portfolioUrl: string;
  distributionRightsConfirmed: boolean;
  status: 'PENDING' | 'APPROVED' | 'REJECTED';
  reviewNotes: string;
  reviewedByUid: string;
  createdAtMs: number;
  reviewedAtMs: number;
}

export interface ArtistProfile {
  artistId: string; // matches Firebase UID
  userId: string;
  stageName: string;
  bio: string;
  countryCode: string;
  preferredCurrency: string;
  primaryGenre: string;
  avatarUrl: string;
  bannerUrl: string;
  socialLink: string;
  status: 'APPROVED' | 'SUSPENDED';
  distributionRightsConfirmed: boolean;
  followersCount: number;
  totalUploads: number;
  totalValidStreams: number;
  totalEligibleDownloads: number;
  notifyOnEarning: boolean;
  notifyOnModeration: boolean;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface MusicAlbum {
  albumId: string;
  artistId: string;
  artistName: string;
  title: string;
  description: string;
  genre: string;
  releaseDate: string;
  artworkStoragePath: string;
  artworkUrl: string;
  accessRule: TrackAccessRule;
  priceUsd: number;
  playProductId: string;
  trackIds: string[];
  moderationStatus: TrackModerationStatus;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface MusicTrack {
  trackId: string;
  artistId: string;
  artistName: string;
  albumId: string;
  albumTitle: string;
  title: string;
  genre: string;
  description: string;
  releaseDate: string;
  audioFormat: AudioFormat;
  mimeType: string;
  fileSizeBytes: number;
  durationSeconds: number;
  audioSha256: string;
  storageAudioPath: string;
  storageArtworkPath: string;
  streamUrl: string;
  artworkUrl: string;
  accessRule: TrackAccessRule;
  priceUsd: number;
  currencyCode: string;
  playProductId: string;
  distributionRightsConfirmed: boolean;
  processingStatus: TrackProcessingStatus;
  processingError: string;
  moderationStatus: TrackModerationStatus;
  moderationNotes: string;
  validStreamsCount: number;
  flaggedFraudStreamsCount: number;
  eligibleDownloadsCount: number;
  paidPurchasesCount: number;
  likesCount: number;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface MusicPlaylist {
  playlistId: string;
  userId: string;
  name: string;
  description: string;
  trackIds: string[];
  createdAtMs: number;
  updatedAtMs: number;
}

export interface ListeningHistoryEntry {
  historyId: string;
  userId: string;
  trackId: string;
  trackTitle: string;
  artistId: string;
  artistName: string;
  playedSeconds: number;
  playedAtMs: number;
}

export interface StreamEvent {
  eventId: string;
  userId: string;
  trackId: string;
  artistId: string;
  sessionId: string;
  playedSeconds: number;
  isValid: boolean;
  fraudReason: string;
  createdAtMs: number;
}

export interface MusicEntitlement {
  entitlementId: string;
  userId: string;
  targetType: 'TRACK' | 'ALBUM';
  targetId: string;
  grantSource: 'FREE' | 'REWARDED_AD' | 'PAID_PURCHASE' | 'ADMIN';
  referenceId: string;
  active: boolean;
  createdAtMs: number;
  revokedAtMs: number;
}

export interface DownloadEvent {
  downloadId: string;
  userId: string;
  trackId: string;
  artistId: string;
  accessRule: TrackAccessRule;
  entitlementId: string;
  ssvTransactionId: string;
  purchaseTxId: string;
  adPoolEligible: boolean;
  adPoolAllocated: boolean;
  adPoolId: string;
  createdAtMs: number;
}

export interface MusicPurchaseTransaction {
  purchaseTxId: string;
  userId: string;
  artistId: string;
  targetType: 'TRACK' | 'ALBUM';
  targetId: string;
  productId: string;
  orderId: string;
  purchaseTokenHash: string;
  grossAmountUsd: number;
  platformFeeUsd: number; // Store / Play fee e.g. 15% deducted transparently
  taxWithheldUsd: number;
  netDistributableUsd: number;
  artistSharePct: number;
  platformSharePct: number;
  artistNetUsd: number;
  platformNetUsd: number;
  currencyCode: string;
  verificationStatus:
    | 'VERIFIED_PLAY_API'
    | 'PENDING_PLAY_API_CREDENTIALS'
    | 'REFUNDED'
    | 'CHARGEBACK'
    | 'FAILED';
  createdAtMs: number;
  updatedAtMs: number;
}

export interface ArtistWallet {
  artistId: string;
  pendingEarningsUsd: number;
  availableBalanceUsd: number;
  paidEarningsUsd: number;
  totalAdRevenueUsd: number;
  totalPaidDownloadUsd: number;
  totalStreamingUsd: number;
  totalPremiumPurchaseUsd: number;
  updatedAtMs: number;
}

export interface ArtistEarningEntry {
  entryId: string;
  artistId: string;
  trackId: string;
  source: EarningSource;
  grossAmountUsd: number;
  feeAndTaxUsd: number;
  artistSharePct: number;
  netArtistAmountUsd: number;
  status: 'PENDING' | 'AVAILABLE' | 'REVERSED' | 'PAID';
  referenceId: string;
  statementNote: string;
  createdAtMs: number;
}

export interface AdRevenuePoolDistribution {
  poolId: string;
  periodKey: string;
  verifiedAdMobRevenueUsd: number;
  artistPoolSharePct: number;
  platformSharePct: number;
  artistPoolTotalUsd: number;
  platformNetUsd: number;
  totalEligibleDownloads: number;
  distributionFormula: string;
  allocatedArtistCount: number;
  createdByUid: string;
  createdAtMs: number;
}

export interface PayoutAccount {
  accountId: string;
  artistId: string;
  countryCode: string;
  currencyCode: string;
  providerId: 'STRIPE_CONNECT' | 'PAYSTACK' | 'WISE' | 'BANK_MANUAL_REVIEW';
  accountHolderName: string;
  maskedDestination: string;
  isVerified: boolean;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface WithdrawalRequest {
  withdrawalId: string;
  artistId: string;
  payoutAccountId: string;
  countryCode: string;
  currencyCode: string;
  providerId: string;
  amountUsd: number;
  status: WithdrawalStatus;
  idempotencyKey: string;
  providerPayoutRef: string;
  providerConfirmed: boolean;
  adminNotes: string;
  reviewedByUid: string;
  createdAtMs: number;
  updatedAtMs: number;
  paidAtMs: number;
}

export interface RoyaltySettings {
  settingsId: string;
  adRevenueArtistPoolPct: number; // default 70
  adRevenuePlatformPct: number; // default 30
  paidDownloadArtistPct: number; // default 80
  paidDownloadPlatformPct: number; // default 20
  estimatedStoreFeePct: number; // e.g. 15% Play fee on gross
  estimatedTaxReservePct: number; // e.g. 0% unless regional tax set
  minimumWithdrawalUsd: number; // default 20
  requireVerifiedPayoutAccount: boolean;
  minValidStreamSeconds: number; // default 30
  streamDedupeWindowSeconds: number; // default 600 (10 mins)
  maxDailyStreamsPerUserPerTrack: number; // default 5
  updatedAtMs: number;
  updatedByUid: string;
}

export const DefaultRoyaltySettings: RoyaltySettings = {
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

export interface MusicReport {
  reportId: string;
  reporterUid: string;
  trackId: string;
  artistId: string;
  reason: MusicReportReason;
  details: string;
  rightsOwnerContact: string;
  status: MusicReportStatus;
  reviewNotes: string;
  reviewedByUid: string;
  createdAtMs: number;
  reviewedAtMs: number;
}

export interface AdminAuditLog {
  logId: string;
  actorUid: string;
  action: string;
  targetType: string;
  targetId: string;
  summary: string;
  metadataJson: string;
  createdAtMs: number;
}

export interface TrackUploadChunkRecord {
  trackId: string;
  userId: string;
  audioBase64: string;
  audioContentType: string;
  artworkBase64: string;
  artworkContentType: string;
  updatedAtMs: number;
}

// Validation Schemas
export const ApplyArtistSchema = z.object({
  stageName: z.string().trim().min(2).max(80),
  legalName: z.string().trim().min(2).max(120),
  bio: z.string().trim().min(10).max(600),
  countryCode: z.string().trim().min(2).max(4).transform((s) => s.toUpperCase()),
  preferredCurrency: z.string().trim().min(3).max(4).transform((s) => s.toUpperCase()),
  primaryGenre: z.string().trim().min(2).max(60),
  portfolioUrl: z.string().trim().max(300).optional().default(''),
  distributionRightsConfirmed: z.boolean().refine((v) => v === true, {
    message: 'You must confirm ownership or distribution rights.',
  }),
});

export const UpdateArtistProfileSchema = z.object({
  stageName: z.string().trim().min(2).max(80).optional(),
  bio: z.string().trim().max(600).optional(),
  countryCode: z.string().trim().min(2).max(4).optional(),
  preferredCurrency: z.string().trim().min(3).max(4).optional(),
  primaryGenre: z.string().trim().min(2).max(60).optional(),
  socialLink: z.string().trim().max(300).optional(),
  notifyOnEarning: z.boolean().optional(),
  notifyOnModeration: z.boolean().optional(),
});

export const SaveAlbumSchema = z.object({
  albumId: z.string().trim().max(120).optional().default(''),
  title: z.string().trim().min(2).max(120),
  description: z.string().trim().max(800).optional().default(''),
  genre: z.string().trim().min(2).max(60),
  releaseDate: z.string().trim().min(4).max(30).optional().default(() => new Date().toISOString().slice(0, 10)),
  accessRule: z.enum(['FREE', 'REWARDED_AD', 'PAID']).default('FREE'),
  priceUsd: z.number().min(0).max(500).optional().default(0),
  playProductId: z.string().trim().max(120).optional().default(''),
  trackIds: z.array(z.string().trim()).max(100).optional().default([]),
});

export const InitiateTrackUploadSchema = z.object({
  title: z.string().trim().min(2).max(120),
  albumId: z.string().trim().max(120).optional().default(''),
  albumTitle: z.string().trim().max(120).optional().default('Single'),
  genre: z.string().trim().min(2).max(60),
  description: z.string().trim().max(1000).optional().default(''),
  releaseDate: z.string().trim().min(4).max(30).optional().default(() => new Date().toISOString().slice(0, 10)),
  audioFormat: z.enum(['MP3', 'WAV', 'FLAC', 'AAC']),
  fileSizeBytes: z.number().int().min(128).max(25 * 1024 * 1024),
  audioSha256: z.string().trim().min(16).max(128),
  durationSeconds: z.number().int().min(1).max(7200).optional().default(0),
  accessRule: z.enum(['FREE', 'REWARDED_AD', 'PAID']),
  priceUsd: z.number().min(0).max(200).optional().default(0),
  playProductId: z.string().trim().max(120).optional().default(''),
  distributionRightsConfirmed: z.boolean().refine((v) => v === true, {
    message: 'Distribution rights confirmation is required.',
  }),
});

export const UploadTrackMediaSchema = z.object({
  trackId: z.string().trim().min(4).max(120),
  audioBase64: z.string().min(16),
  audioMimeType: z.string().trim().min(5).max(80),
  artworkBase64: z.string().optional().default(''),
  artworkMimeType: z.string().trim().max(80).optional().default(''),
});

export const UpdateTrackSchema = z.object({
  trackId: z.string().trim().min(4).max(120),
  title: z.string().trim().min(2).max(120).optional(),
  genre: z.string().trim().min(2).max(60).optional(),
  description: z.string().trim().max(1000).optional(),
  accessRule: z.enum(['FREE', 'REWARDED_AD', 'PAID']).optional(),
  priceUsd: z.number().min(0).max(200).optional(),
  playProductId: z.string().trim().max(120).optional(),
  albumId: z.string().trim().max(120).optional(),
});

export const ManagePlaylistSchema = z.object({
  action: z.enum(['CREATE', 'RENAME', 'DELETE', 'ADD_TRACK', 'REMOVE_TRACK']),
  playlistId: z.string().trim().max(120).optional().default(''),
  name: z.string().trim().max(100).optional().default(''),
  description: z.string().trim().max(400).optional().default(''),
  trackId: z.string().trim().max(120).optional().default(''),
});

export const RecordStreamEventSchema = z.object({
  trackId: z.string().trim().min(4).max(120),
  sessionId: z.string().trim().min(6).max(120),
  playedSeconds: z.number().min(1).max(10800),
});

export const VerifyRewardedDownloadSchema = z.object({
  trackId: z.string().trim().min(4).max(120),
  nonce: z.string().trim().min(8).max(120),
  adUnitId: z.string().trim().min(4).max(120),
  adPlaybackCompleted: z.boolean(),
});

export const VerifyMusicPurchaseSchema = z.object({
  targetType: z.enum(['TRACK', 'ALBUM']).default('TRACK'),
  targetId: z.string().trim().min(4).max(120),
  productId: z.string().trim().min(2).max(120),
  purchaseToken: z.string().trim().min(6).max(512),
  orderId: z.string().trim().max(160).optional().default(''),
  packageName: z.string().trim().min(3).max(120),
  reportedAmountUsd: z.number().min(0).max(1000).optional().default(0),
  currencyCode: z.string().trim().min(3).max(8).optional().default('USD'),
});

export const PaymentAdjustmentSchema = z.object({
  purchaseTxId: z.string().trim().min(4).max(120),
  status: z.enum(['REFUNDED', 'CHARGEBACK', 'FAILED']),
  reason: z.string().trim().min(3).max(400),
});

export const SavePayoutAccountSchema = z.object({
  countryCode: z.string().trim().min(2).max(4).transform((s) => s.toUpperCase()),
  currencyCode: z.string().trim().min(3).max(4).transform((s) => s.toUpperCase()),
  providerId: z.enum(['STRIPE_CONNECT', 'PAYSTACK', 'WISE', 'BANK_MANUAL_REVIEW']),
  accountHolderName: z.string().trim().min(2).max(120),
  accountIdentifier: z.string().trim().min(4).max(120),
});

export const RequestWithdrawalSchema = z.object({
  payoutAccountId: z.string().trim().min(4).max(120),
  amountUsd: z.number().min(1).max(100000),
  idempotencyKey: z.string().trim().min(6).max(120),
});

export const ReportMusicContentSchema = z.object({
  trackId: z.string().trim().min(4).max(120),
  reason: z.enum([
    'COPYRIGHT_INFRINGEMENT',
    'UNAUTHORIZED_DISTRIBUTION',
    'EXPLICIT_OR_UNSAFE',
    'STREAM_FRAUD',
    'OTHER',
  ]),
  details: z.string().trim().min(5).max(1000),
  rightsOwnerContact: z.string().trim().max(200).optional().default(''),
});

export const AdminReviewArtistSchema = z.object({
  applicationId: z.string().trim().max(120).optional().default(''),
  artistId: z.string().trim().max(120).optional().default(''),
  action: z.enum(['APPROVE', 'REJECT', 'SUSPEND', 'REINSTATE']),
  notes: z.string().trim().max(400).optional().default(''),
});

export const AdminModerateTrackSchema = z.object({
  trackId: z.string().trim().min(4).max(120),
  status: z.enum(['APPROVED', 'REJECTED', 'REMOVED']),
  notes: z.string().trim().max(500).optional().default(''),
});

export const AdminSaveGenreSchema = z.object({
  name: z.string().trim().min(2).max(60),
  active: z.boolean().optional().default(true),
});

export const AdminUpdateRoyaltySettingsSchema = z.object({
  adRevenueArtistPoolPct: z.number().min(0).max(100),
  adRevenuePlatformPct: z.number().min(0).max(100),
  paidDownloadArtistPct: z.number().min(0).max(100),
  paidDownloadPlatformPct: z.number().min(0).max(100),
  estimatedStoreFeePct: z.number().min(0).max(50),
  estimatedTaxReservePct: z.number().min(0).max(50),
  minimumWithdrawalUsd: z.number().min(1).max(10000),
  requireVerifiedPayoutAccount: z.boolean(),
  minValidStreamSeconds: z.number().int().min(10).max(120),
  streamDedupeWindowSeconds: z.number().int().min(30).max(86400),
  maxDailyStreamsPerUserPerTrack: z.number().int().min(1).max(100),
});

export const AdminRecordAdRevenuePoolSchema = z.object({
  periodKey: z.string().trim().min(4).max(40),
  verifiedAdMobRevenueUsd: z.number().positive().max(1000000),
});

export const AdminProcessWithdrawalSchema = z.object({
  withdrawalId: z.string().trim().min(4).max(120),
  action: z.enum(['SET_PROCESSING', 'CONFIRM_PAID', 'REJECT']),
  providerPayoutRef: z.string().trim().max(160).optional().default(''),
  providerConfirmed: z.boolean().optional().default(false),
  adminNotes: z.string().trim().max(500).optional().default(''),
});

export const AdminResolveReportSchema = z.object({
  reportId: z.string().trim().min(4).max(120),
  status: z.enum(['UNDER_REVIEW', 'CONTENT_REMOVED', 'DISMISSED']),
  reviewNotes: z.string().trim().max(500).optional().default(''),
});

export type LivestreamStatus = 'LIVE' | 'ENDED';

export interface MusicLivestream {
  streamId: string;
  artistId: string;
  artistName: string;
  title: string;
  genre: string;
  streamUrl: string;
  status: LivestreamStatus;
  viewerCount: number;
  peakViewers: number;
  startedAtMs: number;
  endedAtMs: number;
  updatedAtMs: number;
}

export const StartLivestreamSchema = z.object({
  title: z.string().trim().min(2, 'Livestream title must be at least 2 characters.').max(120),
  genre: z.string().trim().min(2).max(60).optional().default('Afrobeats'),
  streamUrl: z.string().trim().max(400).optional().default(''),
});

export const EndLivestreamSchema = z.object({
  streamId: z.string().trim().min(4).max(120),
});

export const JoinLivestreamSchema = z.object({
  streamId: z.string().trim().min(4).max(120),
});
