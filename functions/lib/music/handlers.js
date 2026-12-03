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
exports.MusicService = void 0;
exports.computePaidPurchaseSplit = computePaidPurchaseSplit;
const crypto = __importStar(require("crypto"));
const handlers_1 = require("../monetization/handlers");
const playVerifier_1 = require("../monetization/playVerifier");
const store_1 = require("../monetization/store");
const types_1 = require("../monetization/types");
const audioUtils_1 = require("./audioUtils");
const payoutProvider_1 = require("./payoutProvider");
const types_2 = require("./types");
const EXPECTED_PACKAGE_NAME = 'com.aistudio.contentgenai.vyrkzp';
function computePaidPurchaseSplit(params) {
    const gross = (0, store_1.roundCurrency)(Math.max(0, params.grossAmountUsd));
    const storeFee = (0, store_1.roundCurrency)(gross * (params.settings.estimatedStoreFeePct / 100));
    const taxWithheld = (0, store_1.roundCurrency)(gross * (params.settings.estimatedTaxReservePct / 100));
    const netDistributable = (0, store_1.roundCurrency)(Math.max(0, gross - storeFee - taxWithheld));
    const artistNet = (0, store_1.roundCurrency)(netDistributable * (params.settings.paidDownloadArtistPct / 100));
    const platformNet = (0, store_1.roundCurrency)(Math.max(0, netDistributable - artistNet));
    return {
        grossAmountUsd: gross,
        platformFeeUsd: storeFee,
        taxWithheldUsd: taxWithheld,
        netDistributableUsd: netDistributable,
        artistNetUsd: artistNet,
        platformNetUsd: platformNet,
    };
}
class MusicService {
    constructor(umeStore, store, playVerifier = playVerifier_1.verifyPlayPurchaseWithGoogleApi) {
        this.umeStore = umeStore;
        this.store = store;
        this.playVerifier = playVerifier;
    }
    async resolveRoleAndArtistState(auth) {
        const isAdmin = await (0, handlers_1.isAuthorizedAdmin)(this.umeStore, auth);
        const [artistProfile, latestApplication] = await Promise.all([
            this.store.getArtistProfile(auth.uid),
            this.store.getLatestApplicationForUser(auth.uid),
        ]);
        let artistStatus = 'NONE';
        if (artistProfile) {
            artistStatus = artistProfile.status;
        }
        else if (latestApplication) {
            artistStatus = latestApplication.status;
        }
        const role = isAdmin
            ? 'ADMIN'
            : artistProfile?.status === 'APPROVED'
                ? 'ARTIST'
                : 'LISTENER';
        return { role, artistStatus, artistProfile, latestApplication, isAdmin };
    }
    async assertApprovedArtist(authInput) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const profile = await this.store.getArtistProfile(auth.uid);
        if (!profile) {
            throw new types_1.UmeServiceError(403, 'ARTIST_APPROVAL_REQUIRED', 'Approved Artist status is required. Submit an Artist Application and await admin approval.');
        }
        if (profile.status === 'SUSPENDED') {
            throw new types_1.UmeServiceError(403, 'ARTIST_SUSPENDED', 'Your artist account is currently suspended. Contact platform administration.');
        }
        return { auth, profile };
    }
    async writeAudit(actorUid, action, targetType, targetId, summary, metadata = {}) {
        const log = {
            logId: `audit_${crypto.randomUUID()}`,
            actorUid,
            action,
            targetType,
            targetId,
            summary,
            metadataJson: JSON.stringify(metadata),
            createdAtMs: Date.now(),
        };
        await this.store.appendAuditLog(log);
    }
    // ===================== DISCOVERY & LISTENER =====================
    async getHome(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const [roleInfo, settings, genres, allPublicTracks, artists, albums, likedIds, followedIds, playlists, history, entitlements, downloads, livestreams] = await Promise.all([
            this.resolveRoleAndArtistState(auth),
            this.store.getRoyaltySettings(),
            this.store.listGenres(),
            this.store.listPublicTracks(120),
            this.store.listArtistProfiles(40),
            this.store.listApprovedAlbums(40),
            this.store.listLikedTrackIds(auth.uid),
            this.store.listFollowedArtistIds(auth.uid),
            this.store.listPlaylistsForUser(auth.uid),
            this.store.listListeningHistory(auth.uid, 30),
            this.store.listEntitlementsForUser(auth.uid),
            this.store.listDownloadsForUser(auth.uid),
            this.store.listActiveLivestreams(20),
        ]);
        const queryText = (rawBody?.query ?? '').trim().toLowerCase();
        const genreFilter = (rawBody?.genre ?? '').trim().toLowerCase();
        const matchesFilter = (t) => {
            const gMatch = !genreFilter || genreFilter === 'all' || t.genre.toLowerCase() === genreFilter;
            const qMatch = !queryText ||
                t.title.toLowerCase().includes(queryText) ||
                t.artistName.toLowerCase().includes(queryText) ||
                t.albumTitle.toLowerCase().includes(queryText) ||
                t.genre.toLowerCase().includes(queryText);
            return gMatch && qMatch;
        };
        const filteredTracks = allPublicTracks.filter(matchesFilter);
        const recentTracks = [...filteredTracks].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, 20);
        const trendingTracks = [...filteredTracks]
            .sort((a, b) => b.validStreamsCount * 2 +
            b.eligibleDownloadsCount * 3 +
            b.likesCount -
            (a.validStreamsCount * 2 + a.eligibleDownloadsCount * 3 + a.likesCount))
            .slice(0, 20);
        const mostDownloadedTracks = [...filteredTracks]
            .sort((a, b) => b.eligibleDownloadsCount - a.eligibleDownloadsCount)
            .slice(0, 15);
        const mostStreamedTracks = [...filteredTracks]
            .sort((a, b) => b.validStreamsCount - a.validStreamsCount)
            .slice(0, 15);
        // Recommendations based on followed artists + history genres
        const historyTrackIds = new Set(history.map((h) => h.trackId));
        const preferredGenres = new Set(allPublicTracks.filter((t) => historyTrackIds.has(t.trackId)).map((t) => t.genre.toLowerCase()));
        const recommendations = filteredTracks
            .filter((t) => followedIds.includes(t.artistId) ||
            preferredGenres.has(t.genre.toLowerCase()) ||
            t.validStreamsCount >= 0)
            .slice(0, 12);
        return {
            role: roleInfo.role,
            artistStatus: roleInfo.artistStatus,
            isAdmin: roleInfo.isAdmin,
            artistProfile: roleInfo.artistProfile,
            latestApplication: roleInfo.latestApplication,
            royaltySettings: settings,
            genres: genres.filter((g) => g.active),
            trendingTracks,
            recentTracks,
            mostDownloadedTracks,
            mostStreamedTracks,
            recommendations,
            popularArtists: artists,
            albums,
            livestreams,
            likedTrackIds: likedIds,
            followedArtistIds: followedIds,
            playlists,
            listeningHistory: history,
            entitledTrackIds: entitlements.filter((e) => e.targetType === 'TRACK').map((e) => e.targetId),
            downloads,
        };
    }
    async getArtistPage(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const artistId = String(rawBody?.artistId ?? '').trim();
        if (!artistId)
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'artistId is required.');
        const artist = await this.store.getArtistProfile(artistId);
        if (!artist)
            throw new types_1.UmeServiceError(404, 'ARTIST_NOT_FOUND', 'Artist profile not found.');
        const [tracks, albums, isFollowing] = await Promise.all([
            this.store.listTracksByArtist(artistId),
            this.store.listAlbumsByArtist(artistId),
            this.store.isFollowing(auth.uid, artistId),
        ]);
        return {
            artist,
            isFollowing,
            tracks: tracks.filter((t) => t.processingStatus === 'READY' && t.moderationStatus === 'APPROVED'),
            albums: albums.filter((a) => a.moderationStatus === 'APPROVED'),
        };
    }
    async toggleFollow(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const artistId = String(rawBody?.artistId ?? '').trim();
        if (!artistId)
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'artistId is required.');
        if (artistId === auth.uid) {
            throw new types_1.UmeServiceError(400, 'SELF_FOLLOW_NOT_ALLOWED', 'You cannot follow your own artist profile.');
        }
        return this.store.toggleFollowTransaction(auth.uid, artistId, Date.now());
    }
    async toggleLike(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const trackId = String(rawBody?.trackId ?? '').trim();
        if (!trackId)
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'trackId is required.');
        return this.store.toggleLikeTransaction(auth.uid, trackId, Date.now());
    }
    async managePlaylist(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const parsed = types_2.ManagePlaylistSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid playlist request.');
        }
        const { action, playlistId, name, description, trackId } = parsed.data;
        const nowMs = Date.now();
        if (action === 'CREATE') {
            if (name.length < 2)
                throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'Playlist name must be at least 2 characters.');
            const playlist = {
                playlistId: `pl_${crypto.randomUUID()}`,
                userId: auth.uid,
                name,
                description,
                trackIds: trackId ? [trackId] : [],
                createdAtMs: nowMs,
                updatedAtMs: nowMs,
            };
            await this.store.savePlaylist(playlist);
            return { playlist };
        }
        if (!playlistId)
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'playlistId is required.');
        const existing = await this.store.getPlaylist(playlistId);
        if (!existing || existing.userId !== auth.uid) {
            throw new types_1.UmeServiceError(404, 'PLAYLIST_NOT_FOUND', 'Playlist not found.');
        }
        if (action === 'DELETE') {
            await this.store.deletePlaylist(playlistId);
            return { deleted: true, playlistId };
        }
        if (action === 'RENAME') {
            if (name.length < 2)
                throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'Playlist name too short.');
            existing.name = name;
            existing.description = description || existing.description;
        }
        else if (action === 'ADD_TRACK') {
            if (!trackId)
                throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'trackId is required.');
            if (!existing.trackIds.includes(trackId)) {
                existing.trackIds = [...existing.trackIds, trackId];
            }
        }
        else if (action === 'REMOVE_TRACK') {
            existing.trackIds = existing.trackIds.filter((id) => id !== trackId);
        }
        existing.updatedAtMs = nowMs;
        await this.store.savePlaylist(existing);
        return { playlist: existing };
    }
    // ===================== ARTIST APPLICATION & PROFILE =====================
    async applyAsArtist(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const parsed = types_2.ApplyArtistSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid artist application.');
        }
        const existingArtist = await this.store.getArtistProfile(auth.uid);
        if (existingArtist?.status === 'APPROVED') {
            throw new types_1.UmeServiceError(409, 'ALREADY_APPROVED', 'You are already an approved artist.');
        }
        if (existingArtist?.status === 'SUSPENDED') {
            throw new types_1.UmeServiceError(403, 'ARTIST_SUSPENDED', 'Suspended accounts cannot submit new applications.');
        }
        const latestApp = await this.store.getLatestApplicationForUser(auth.uid);
        if (latestApp?.status === 'PENDING') {
            throw new types_1.UmeServiceError(409, 'APPLICATION_PENDING', 'Your artist application is already awaiting admin review.');
        }
        const nowMs = Date.now();
        const app = {
            applicationId: `app_${crypto.randomUUID()}`,
            userId: auth.uid,
            stageName: parsed.data.stageName,
            legalName: parsed.data.legalName,
            bio: parsed.data.bio,
            countryCode: parsed.data.countryCode,
            preferredCurrency: parsed.data.preferredCurrency,
            primaryGenre: parsed.data.primaryGenre,
            portfolioUrl: parsed.data.portfolioUrl,
            distributionRightsConfirmed: parsed.data.distributionRightsConfirmed,
            status: 'PENDING',
            reviewNotes: '',
            reviewedByUid: '',
            createdAtMs: nowMs,
            reviewedAtMs: 0,
        };
        await this.store.saveArtistApplication(app);
        return { application: app };
    }
    async getArtistDashboard(authInput) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const roleInfo = await this.resolveRoleAndArtistState(auth);
        if (!roleInfo.artistProfile) {
            return {
                artistStatus: roleInfo.artistStatus,
                latestApplication: roleInfo.latestApplication,
                profile: null,
                wallet: null,
                tracks: [],
                albums: [],
                earnings: [],
                withdrawals: [],
                payoutAccounts: [],
                payoutProviders: (0, payoutProvider_1.listPayoutProviderCapabilities)(),
                followers: [],
                royaltySettings: await this.store.getRoyaltySettings(),
                adRevenuePools: [],
                monthlyPerformance: [],
                popularTracks: [],
                livestreams: [],
            };
        }
        const artistId = roleInfo.artistProfile.artistId;
        const [wallet, tracks, albums, earnings, withdrawals, payoutAccounts, followers, settings, pools, livestreams] = await Promise.all([
            this.store.getOrCreateArtistWallet(artistId),
            this.store.listTracksByArtist(artistId),
            this.store.listAlbumsByArtist(artistId),
            this.store.listArtistEarnings(artistId, 80),
            this.store.listWithdrawalsForArtist(artistId),
            this.store.listPayoutAccounts(artistId),
            this.store.listFollowersForArtist(artistId, 60),
            this.store.getRoyaltySettings(),
            this.store.listAdRevenuePools(12),
            this.store.listLivestreamsByArtist(artistId, 20),
        ]);
        const popularTracks = [...tracks]
            .sort((a, b) => b.validStreamsCount - a.validStreamsCount || b.eligibleDownloadsCount - a.eligibleDownloadsCount)
            .slice(0, 10);
        // Aggregate monthly earnings performance accurately from server-verified earnings ledger
        const monthlyMap = new Map();
        for (const e of earnings) {
            if (e.source === 'WITHDRAWAL_DEBIT' || e.source === 'WITHDRAWAL_REVERSAL')
                continue;
            const monthKey = (0, handlers_1.getPeriodKeys)(e.createdAtMs).monthKey;
            const prev = monthlyMap.get(monthKey) ?? { monthKey, earningsUsd: 0, streams: 0, downloads: 0 };
            prev.earningsUsd = (0, store_1.roundCurrency)(prev.earningsUsd + e.netArtistAmountUsd);
            monthlyMap.set(monthKey, prev);
        }
        const currentMonth = (0, handlers_1.getPeriodKeys)(Date.now()).monthKey;
        const curStats = monthlyMap.get(currentMonth) ?? {
            monthKey: currentMonth,
            earningsUsd: 0,
            streams: 0,
            downloads: 0,
        };
        curStats.streams = roleInfo.artistProfile.totalValidStreams;
        curStats.downloads = roleInfo.artistProfile.totalEligibleDownloads;
        monthlyMap.set(currentMonth, curStats);
        return {
            artistStatus: roleInfo.artistStatus,
            latestApplication: roleInfo.latestApplication,
            profile: roleInfo.artistProfile,
            wallet,
            tracks,
            albums,
            earnings,
            withdrawals,
            payoutAccounts,
            payoutProviders: (0, payoutProvider_1.listPayoutProviderCapabilities)(),
            followers,
            royaltySettings: settings,
            adRevenuePools: pools,
            monthlyPerformance: [...monthlyMap.values()].sort((a, b) => b.monthKey.localeCompare(a.monthKey)),
            popularTracks,
            livestreams,
        };
    }
    async updateArtistProfile(authInput, rawBody) {
        const { profile } = await this.assertApprovedArtist(authInput);
        const parsed = types_2.UpdateArtistProfileSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid profile update.');
        }
        const updated = {
            ...profile,
            stageName: parsed.data.stageName ?? profile.stageName,
            bio: parsed.data.bio ?? profile.bio,
            countryCode: parsed.data.countryCode?.toUpperCase() ?? profile.countryCode,
            preferredCurrency: parsed.data.preferredCurrency?.toUpperCase() ?? profile.preferredCurrency,
            primaryGenre: parsed.data.primaryGenre ?? profile.primaryGenre,
            socialLink: parsed.data.socialLink ?? profile.socialLink,
            notifyOnEarning: parsed.data.notifyOnEarning ?? profile.notifyOnEarning,
            notifyOnModeration: parsed.data.notifyOnModeration ?? profile.notifyOnModeration,
            updatedAtMs: Date.now(),
        };
        await this.store.saveArtistProfile(updated);
        return { profile: updated };
    }
    // ===================== ALBUMS & MUSIC UPLOADS =====================
    async saveAlbum(authInput, rawBody) {
        const { profile } = await this.assertApprovedArtist(authInput);
        const parsed = types_2.SaveAlbumSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid album data.');
        }
        const nowMs = Date.now();
        const isUpdate = parsed.data.albumId.length > 0;
        const existing = isUpdate ? await this.store.getAlbum(parsed.data.albumId) : null;
        if (isUpdate && (!existing || existing.artistId !== profile.artistId)) {
            throw new types_1.UmeServiceError(404, 'ALBUM_NOT_FOUND', 'Album not found for artist.');
        }
        if (parsed.data.accessRule === 'PAID' && parsed.data.priceUsd <= 0) {
            throw new types_1.UmeServiceError(400, 'INVALID_PRICE', 'Paid albums must specify a positive priceUsd.');
        }
        const album = {
            albumId: existing?.albumId ?? `alb_${crypto.randomUUID()}`,
            artistId: profile.artistId,
            artistName: profile.stageName,
            title: parsed.data.title,
            description: parsed.data.description,
            genre: parsed.data.genre,
            releaseDate: parsed.data.releaseDate,
            artworkStoragePath: existing?.artworkStoragePath ?? '',
            artworkUrl: existing?.artworkUrl ?? '',
            accessRule: parsed.data.accessRule,
            priceUsd: parsed.data.accessRule === 'PAID' ? (0, store_1.roundCurrency)(parsed.data.priceUsd) : 0,
            playProductId: parsed.data.playProductId,
            trackIds: parsed.data.trackIds,
            moderationStatus: existing?.moderationStatus ?? 'APPROVED',
            createdAtMs: existing?.createdAtMs ?? nowMs,
            updatedAtMs: nowMs,
        };
        await this.store.saveAlbum(album);
        return { album };
    }
    async initiateTrackUpload(authInput, rawBody) {
        const { profile } = await this.assertApprovedArtist(authInput);
        const parsed = types_2.InitiateTrackUploadSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid track metadata.');
        }
        const data = parsed.data;
        if (data.accessRule === 'PAID') {
            if (data.priceUsd <= 0) {
                throw new types_1.UmeServiceError(400, 'INVALID_PRICE', 'Paid tracks require a positive USD price.');
            }
            if (!data.playProductId) {
                throw new types_1.UmeServiceError(400, 'PLAY_PRODUCT_ID_REQUIRED', 'Paid Android tracks must reference an active Google Play Console product ID.');
            }
        }
        const duplicate = await this.store.findTrackBySha256(profile.artistId, data.audioSha256);
        if (duplicate) {
            throw new types_1.UmeServiceError(409, 'DUPLICATE_AUDIO_DETECTED', `Duplicate audio detected matching existing track '${duplicate.title}' (${duplicate.trackId}).`);
        }
        const nowMs = Date.now();
        const trackId = `trk_${crypto.randomUUID()}`;
        const storageAudioPath = `users/${profile.artistId}/music/uploads/${trackId}/audio.${data.audioFormat.toLowerCase()}`;
        const mimeByFormat = data.audioFormat === 'WAV'
            ? 'audio/wav'
            : data.audioFormat === 'FLAC'
                ? 'audio/flac'
                : data.audioFormat === 'AAC'
                    ? 'audio/aac'
                    : 'audio/mpeg';
        const track = {
            trackId,
            artistId: profile.artistId,
            artistName: profile.stageName,
            albumId: data.albumId,
            albumTitle: data.albumTitle || 'Single',
            title: data.title,
            genre: data.genre,
            description: data.description,
            releaseDate: data.releaseDate,
            audioFormat: data.audioFormat,
            mimeType: mimeByFormat,
            fileSizeBytes: data.fileSizeBytes,
            durationSeconds: data.durationSeconds,
            audioSha256: data.audioSha256,
            storageAudioPath,
            storageArtworkPath: '',
            streamUrl: `msStreamAudio?trackId=${encodeURIComponent(trackId)}`,
            artworkUrl: '',
            accessRule: data.accessRule,
            priceUsd: data.accessRule === 'PAID' ? (0, store_1.roundCurrency)(data.priceUsd) : 0,
            currencyCode: 'USD',
            playProductId: data.accessRule === 'PAID' ? data.playProductId : '',
            distributionRightsConfirmed: data.distributionRightsConfirmed,
            processingStatus: 'AWAITING_UPLOAD',
            processingError: '',
            moderationStatus: 'PENDING_REVIEW',
            moderationNotes: 'Awaiting upload completion and admin moderation review.',
            validStreamsCount: 0,
            flaggedFraudStreamsCount: 0,
            eligibleDownloadsCount: 0,
            paidPurchasesCount: 0,
            likesCount: 0,
            createdAtMs: nowMs,
            updatedAtMs: nowMs,
        };
        await this.store.saveTrack(track);
        profile.totalUploads += 1;
        profile.updatedAtMs = nowMs;
        await this.store.saveArtistProfile(profile);
        return { track };
    }
    async uploadTrackMedia(authInput, rawBody) {
        const { profile } = await this.assertApprovedArtist(authInput);
        const parsed = types_2.UploadTrackMediaSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid media upload payload.');
        }
        const track = await this.store.getTrack(parsed.data.trackId);
        if (!track || track.artistId !== profile.artistId) {
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found for this artist.');
        }
        const nowMs = Date.now();
        track.processingStatus = 'VALIDATING';
        await this.store.saveTrack(track);
        const audioBytes = Buffer.from(parsed.data.audioBase64, 'base64');
        const audioValidation = (0, audioUtils_1.validateAudioBuffer)(audioBytes, track.audioFormat, parsed.data.audioMimeType);
        if (!audioValidation.valid) {
            track.processingStatus = 'FAILED';
            track.processingError = audioValidation.error ?? 'Audio validation failed.';
            track.updatedAtMs = nowMs;
            await this.store.saveTrack(track);
            throw new types_1.UmeServiceError(400, 'INVALID_AUDIO_FILE', track.processingError);
        }
        // Duplicate binary signature check
        const dup = await this.store.findTrackBySha256(profile.artistId, audioValidation.sha256);
        if (dup && dup.trackId !== track.trackId) {
            track.processingStatus = 'FAILED';
            track.processingError = `Duplicate audio fingerprint matches '${dup.title}'.`;
            track.updatedAtMs = nowMs;
            await this.store.saveTrack(track);
            throw new types_1.UmeServiceError(409, 'DUPLICATE_AUDIO_DETECTED', track.processingError);
        }
        const artBytes = parsed.data.artworkBase64 ? Buffer.from(parsed.data.artworkBase64, 'base64') : Buffer.alloc(0);
        const artValidation = (0, audioUtils_1.validateArtworkBuffer)(artBytes, parsed.data.artworkMimeType);
        if (!artValidation.valid) {
            track.processingStatus = 'FAILED';
            track.processingError = artValidation.error ?? 'Invalid artwork format.';
            track.updatedAtMs = nowMs;
            await this.store.saveTrack(track);
            throw new types_1.UmeServiceError(400, 'INVALID_ARTWORK', track.processingError);
        }
        await this.store.saveTrackMedia({
            trackId: track.trackId,
            userId: profile.artistId,
            audioBase64: parsed.data.audioBase64,
            audioContentType: audioValidation.contentType,
            artworkBase64: parsed.data.artworkBase64,
            artworkContentType: artValidation.contentType,
            updatedAtMs: nowMs,
        });
        const detectedFormat = audioValidation.detectedFormat ?? track.audioFormat;
        const processedTrack = {
            ...track,
            audioFormat: detectedFormat,
            mimeType: audioValidation.contentType,
            fileSizeBytes: audioValidation.sizeBytes,
            audioSha256: audioValidation.sha256,
            durationSeconds: track.durationSeconds > 0
                ? track.durationSeconds
                : Math.max(1, audioValidation.estimatedDurationSeconds),
            storageArtworkPath: artBytes.length > 0 ? `users/${profile.artistId}/music/uploads/${track.trackId}/cover` : '',
            artworkUrl: artBytes.length > 0 ? `msGetArtwork?trackId=${encodeURIComponent(track.trackId)}` : '',
            processingStatus: 'READY',
            processingError: '',
            moderationNotes: track.moderationStatus === 'APPROVED'
                ? track.moderationNotes
                : 'Processed & ready; pending admin approval.',
            updatedAtMs: nowMs,
        };
        await this.store.saveTrack(processedTrack);
        return { track: processedTrack };
    }
    async retryTrackProcessing(authInput, rawBody) {
        const { profile } = await this.assertApprovedArtist(authInput);
        const trackId = String(rawBody?.trackId ?? '').trim();
        const track = await this.store.getTrack(trackId);
        if (!track || track.artistId !== profile.artistId) {
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
        }
        const media = await this.store.getTrackMedia(trackId);
        if (!media || !media.audioBase64) {
            track.processingStatus = 'AWAITING_UPLOAD';
            track.processingError = 'No audio binary stored yet. Re-select your audio file to upload.';
            track.updatedAtMs = Date.now();
            await this.store.saveTrack(track);
            return { track, needsReupload: true };
        }
        const bytes = Buffer.from(media.audioBase64, 'base64');
        const check = (0, audioUtils_1.validateAudioBuffer)(bytes, track.audioFormat, media.audioContentType);
        if (!check.valid) {
            track.processingStatus = 'FAILED';
            track.processingError = check.error ?? 'Audio retry failed.';
            track.updatedAtMs = Date.now();
            await this.store.saveTrack(track);
            throw new types_1.UmeServiceError(400, 'INVALID_AUDIO_FILE', track.processingError);
        }
        track.processingStatus = 'READY';
        track.processingError = '';
        track.updatedAtMs = Date.now();
        await this.store.saveTrack(track);
        return { track, needsReupload: false };
    }
    async updateTrack(authInput, rawBody) {
        const { profile } = await this.assertApprovedArtist(authInput);
        const parsed = types_2.UpdateTrackSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid track update.');
        }
        const track = await this.store.getTrack(parsed.data.trackId);
        if (!track || track.artistId !== profile.artistId) {
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
        }
        const nextRule = parsed.data.accessRule ?? track.accessRule;
        const nextPrice = nextRule === 'PAID' ? (0, store_1.roundCurrency)(parsed.data.priceUsd ?? track.priceUsd) : 0;
        const nextSku = nextRule === 'PAID' ? (parsed.data.playProductId ?? track.playProductId) : '';
        if (nextRule === 'PAID' && (nextPrice <= 0 || !nextSku)) {
            throw new types_1.UmeServiceError(400, 'INVALID_PAID_TRACK', 'Paid tracks require both a positive priceUsd and an active Play Product SKU.');
        }
        const updated = {
            ...track,
            title: parsed.data.title ?? track.title,
            genre: parsed.data.genre ?? track.genre,
            description: parsed.data.description ?? track.description,
            albumId: parsed.data.albumId ?? track.albumId,
            accessRule: nextRule,
            priceUsd: nextPrice,
            playProductId: nextSku,
            updatedAtMs: Date.now(),
        };
        await this.store.saveTrack(updated);
        return { track: updated };
    }
    async deleteTrack(authInput, rawBody) {
        const { profile } = await this.assertApprovedArtist(authInput);
        const trackId = String(rawBody?.trackId ?? '').trim();
        const track = await this.store.getTrack(trackId);
        if (!track || track.artistId !== profile.artistId) {
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
        }
        await this.store.deleteTrackRecord(trackId);
        return { deleted: true, trackId };
    }
    // ===================== STREAMS, DOWNLOADS & MONETIZATION =====================
    async recordStreamEvent(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const parsed = types_2.RecordStreamEventSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid stream payload.');
        }
        const track = await this.store.getTrack(parsed.data.trackId);
        if (!track || track.moderationStatus !== 'APPROVED' || track.processingStatus !== 'READY') {
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_AVAILABLE', 'Track is not available for public streaming.');
        }
        const settings = await this.store.getRoyaltySettings();
        const nowMs = Date.now();
        const { startOfDayMs } = (0, handlers_1.getPeriodKeys)(nowMs);
        const belowMin = parsed.data.playedSeconds < settings.minValidStreamSeconds;
        const historyEntry = {
            historyId: `${auth.uid}_${track.trackId}`,
            userId: auth.uid,
            trackId: track.trackId,
            trackTitle: track.title,
            artistId: track.artistId,
            artistName: track.artistName,
            playedSeconds: Math.round(parsed.data.playedSeconds),
            playedAtMs: nowMs,
        };
        await this.store.recordListeningHistory(historyEntry);
        const streamEvent = {
            eventId: `str_${crypto.randomUUID()}`,
            userId: auth.uid,
            trackId: track.trackId,
            artistId: track.artistId,
            sessionId: parsed.data.sessionId,
            playedSeconds: parsed.data.playedSeconds,
            isValid: !belowMin,
            fraudReason: belowMin ? `BELOW_${settings.minValidStreamSeconds}S` : '',
            createdAtMs: nowMs,
        };
        const result = await this.store.recordStreamTransaction({
            event: streamEvent,
            dedupeWindowMs: settings.streamDedupeWindowSeconds * 1000,
            maxDailyPerTrack: settings.maxDailyStreamsPerUserPerTrack,
            startOfDayMs,
        });
        return result;
    }
    async verifyRewardedAdDownload(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const parsed = types_2.VerifyRewardedDownloadSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid rewarded download input.');
        }
        if (!parsed.data.adPlaybackCompleted) {
            throw new types_1.UmeServiceError(403, 'AD_NOT_COMPLETED', 'Rewarded video must finish before unlocking download.');
        }
        const track = await this.store.getTrack(parsed.data.trackId);
        if (!track || track.moderationStatus !== 'APPROVED' || track.processingStatus !== 'READY') {
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_AVAILABLE', 'Track is not available.');
        }
        if (track.accessRule !== 'REWARDED_AD' && track.accessRule !== 'FREE') {
            throw new types_1.UmeServiceError(403, 'PAID_TRACK_REQUIRES_PURCHASE', 'This track requires a verified paid purchase to download.');
        }
        // Verify reward nonce against UME Rewarded Ad verification store
        const reward = await this.umeStore.getRewardByNonce(parsed.data.nonce);
        if (!reward || reward.userId !== auth.uid) {
            throw new types_1.UmeServiceError(403, 'INVALID_AD_NONCE', 'Unrecognized or mismatched rewarded ad verification nonce.');
        }
        if (reward.status !== 'VERIFIED') {
            throw new types_1.UmeServiceError(403, 'AD_NOT_VERIFIED', 'Ad completion has not been verified by server yet.');
        }
        const nowMs = Date.now();
        const entitlementId = `${auth.uid}_TRACK_${track.trackId}`;
        const entitlement = {
            entitlementId,
            userId: auth.uid,
            targetType: 'TRACK',
            targetId: track.trackId,
            grantSource: 'REWARDED_AD',
            referenceId: reward.rewardId,
            active: true,
            createdAtMs: nowMs,
            revokedAtMs: 0,
        };
        const dlEvent = {
            downloadId: `dl_${reward.rewardId}_${track.trackId}`,
            userId: auth.uid,
            trackId: track.trackId,
            artistId: track.artistId,
            accessRule: 'REWARDED_AD',
            entitlementId,
            ssvTransactionId: reward.ssvTransactionId || reward.rewardId,
            purchaseTxId: '',
            adPoolEligible: reward.verificationMethod === 'ADMOB_SSV_ECDSA' || reward.status === 'VERIFIED',
            adPoolAllocated: false,
            adPoolId: '',
            createdAtMs: nowMs,
        };
        await this.store.grantDownloadEntitlementTransaction({
            entitlement,
            downloadEvent: dlEvent,
        });
        return {
            unlocked: true,
            entitlement,
            downloadEvent: dlEvent,
            downloadUrl: `msDownloadAudio?trackId=${encodeURIComponent(track.trackId)}`,
            note: 'Rewarded ad verified. Eligible ad revenue is allocated transparently from the verified Artist Ad Revenue Pool (no fixed per-view payment).',
        };
    }
    async verifyMusicPurchase(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const parsed = types_2.VerifyMusicPurchaseSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid purchase request.');
        }
        const { targetType, targetId, productId, purchaseToken, orderId, packageName, reportedAmountUsd, currencyCode } = parsed.data;
        if (packageName !== EXPECTED_PACKAGE_NAME) {
            throw new types_1.UmeServiceError(400, 'PACKAGE_MISMATCH', 'Package name does not match application ID.');
        }
        const tokenHash = (0, handlers_1.hashToken)(purchaseToken);
        const existing = await this.store.getPurchaseByTokenHash(tokenHash);
        if (existing) {
            throw new types_1.UmeServiceError(409, 'DUPLICATE_PURCHASE', 'This Google Play purchase token was already verified.');
        }
        const track = targetType === 'TRACK' ? await this.store.getTrack(targetId) : null;
        const album = targetType === 'ALBUM' ? await this.store.getAlbum(targetId) : null;
        if (targetType === 'TRACK' && !track) {
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
        }
        if (targetType === 'ALBUM' && !album) {
            throw new types_1.UmeServiceError(404, 'ALBUM_NOT_FOUND', 'Album not found.');
        }
        const artistId = track ? track.artistId : album.artistId;
        const configuredPriceUsd = track ? track.priceUsd : album.priceUsd;
        const expectedSku = track ? track.playProductId : album.playProductId;
        if (expectedSku && expectedSku !== productId) {
            throw new types_1.UmeServiceError(400, 'SKU_MISMATCH', 'Product ID does not match the track or album SKU.');
        }
        // Strict server-side Google Play Developer API verification BEFORE unlocking!
        const playRes = await this.playVerifier({
            packageName,
            productId,
            productType: 'INAPP',
            purchaseToken,
        });
        if (!playRes.verifiedWithPlayApi) {
            throw new types_1.UmeServiceError(503, 'PLAY_API_VERIFICATION_REQUIRED', 'Google Play Developer API credentials (ANDROID_PUBLISHER_SERVICE_ACCOUNT_JSON) must be configured on Cloud Functions before unlocking paid music downloads.');
        }
        if (!playRes.valid) {
            throw new types_1.UmeServiceError(403, 'PURCHASE_NOT_VALID', `Google Play verification rejected purchase: ${playRes.reason}`);
        }
        const settings = await this.store.getRoyaltySettings();
        const authoritativeGross = playRes.verifiedAmountUsd && playRes.verifiedAmountUsd > 0
            ? playRes.verifiedAmountUsd
            : configuredPriceUsd > 0
                ? configuredPriceUsd
                : reportedAmountUsd;
        const split = computePaidPurchaseSplit({
            grossAmountUsd: authoritativeGross,
            settings,
        });
        const nowMs = Date.now();
        const purchaseTxId = `mpx_${crypto.randomUUID()}`;
        const purchase = {
            purchaseTxId,
            userId: auth.uid,
            artistId,
            targetType,
            targetId,
            productId,
            orderId: playRes.orderId || orderId,
            purchaseTokenHash: tokenHash,
            grossAmountUsd: split.grossAmountUsd,
            platformFeeUsd: split.platformFeeUsd,
            taxWithheldUsd: split.taxWithheldUsd,
            netDistributableUsd: split.netDistributableUsd,
            artistSharePct: settings.paidDownloadArtistPct,
            platformSharePct: settings.paidDownloadPlatformPct,
            artistNetUsd: split.artistNetUsd,
            platformNetUsd: split.platformNetUsd,
            currencyCode: playRes.currencyCode || currencyCode,
            verificationStatus: 'VERIFIED_PLAY_API',
            createdAtMs: nowMs,
            updatedAtMs: nowMs,
        };
        const earning = {
            entryId: `ern_${crypto.randomUUID()}`,
            artistId,
            trackId: targetId,
            source: 'PAID_DOWNLOAD',
            grossAmountUsd: split.grossAmountUsd,
            feeAndTaxUsd: (0, store_1.roundCurrency)(split.platformFeeUsd + split.taxWithheldUsd),
            artistSharePct: settings.paidDownloadArtistPct,
            netArtistAmountUsd: split.artistNetUsd,
            status: 'AVAILABLE',
            referenceId: purchaseTxId,
            statementNote: `Paid ${targetType.toLowerCase()} download: Gross $${split.grossAmountUsd} - Fees/Tax $${(0, store_1.roundCurrency)(split.platformFeeUsd + split.taxWithheldUsd)} -> ${settings.paidDownloadArtistPct}% Artist Share ($${split.artistNetUsd})`,
            createdAtMs: nowMs,
        };
        const entitlementId = `${auth.uid}_${targetType}_${targetId}`;
        const entitlement = {
            entitlementId,
            userId: auth.uid,
            targetType,
            targetId,
            grantSource: 'PAID_PURCHASE',
            referenceId: purchaseTxId,
            active: true,
            createdAtMs: nowMs,
            revokedAtMs: 0,
        };
        const dlEvent = {
            downloadId: `dl_${purchaseTxId}`,
            userId: auth.uid,
            trackId: targetId,
            artistId,
            accessRule: 'PAID',
            entitlementId,
            ssvTransactionId: '',
            purchaseTxId,
            adPoolEligible: false,
            adPoolAllocated: false,
            adPoolId: '',
            createdAtMs: nowMs,
        };
        await this.store.recordPaidPurchaseTransaction({
            purchase,
            earning,
            entitlement,
            downloadEvent: dlEvent,
        });
        return {
            purchase,
            earning,
            unlocked: true,
            downloadUrl: `msDownloadAudio?trackId=${encodeURIComponent(targetId)}`,
        };
    }
    async requestFreeOrEntitledDownload(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const trackId = String(rawBody?.trackId ?? '').trim();
        if (!trackId)
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'trackId is required.');
        const track = await this.store.getTrack(trackId);
        if (!track || track.moderationStatus !== 'APPROVED' || track.processingStatus !== 'READY') {
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_AVAILABLE', 'Track not available.');
        }
        const existing = await this.store.getEntitlement(auth.uid, 'TRACK', trackId);
        if (existing?.active) {
            return {
                unlocked: true,
                entitlement: existing,
                downloadUrl: `msDownloadAudio?trackId=${encodeURIComponent(track.trackId)}`,
            };
        }
        if (track.accessRule !== 'FREE') {
            throw new types_1.UmeServiceError(403, track.accessRule === 'REWARDED_AD' ? 'REWARDED_AD_REQUIRED' : 'PURCHASE_REQUIRED', track.accessRule === 'REWARDED_AD'
                ? 'Watch a verified rewarded ad to unlock this free download.'
                : 'Complete verified purchase before downloading this track.');
        }
        const nowMs = Date.now();
        const entitlementId = `${auth.uid}_TRACK_${track.trackId}`;
        const entitlement = {
            entitlementId,
            userId: auth.uid,
            targetType: 'TRACK',
            targetId: track.trackId,
            grantSource: 'FREE',
            referenceId: track.trackId,
            active: true,
            createdAtMs: nowMs,
            revokedAtMs: 0,
        };
        const dlEvent = {
            downloadId: `dl_free_${auth.uid}_${track.trackId}`,
            userId: auth.uid,
            trackId: track.trackId,
            artistId: track.artistId,
            accessRule: 'FREE',
            entitlementId,
            ssvTransactionId: '',
            purchaseTxId: '',
            adPoolEligible: false,
            adPoolAllocated: false,
            adPoolId: '',
            createdAtMs: nowMs,
        };
        await this.store.grantDownloadEntitlementTransaction({
            entitlement,
            downloadEvent: dlEvent,
        });
        return {
            unlocked: true,
            entitlement,
            downloadUrl: `msDownloadAudio?trackId=${encodeURIComponent(track.trackId)}`,
        };
    }
    async getTrackStreamBytes(authInput, trackId) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const track = await this.store.getTrack(trackId);
        if (!track)
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
        const isAdmin = await (0, handlers_1.isAuthorizedAdmin)(this.umeStore, auth);
        const isOwner = track.artistId === auth.uid;
        if (!isOwner && !isAdmin && (track.moderationStatus !== 'APPROVED' || track.processingStatus !== 'READY')) {
            throw new types_1.UmeServiceError(403, 'TRACK_UNAVAILABLE', 'Track is not approved for streaming.');
        }
        const media = await this.store.getTrackMedia(trackId);
        if (!media || !media.audioBase64) {
            throw new types_1.UmeServiceError(404, 'AUDIO_MISSING', 'Audio binary not uploaded yet.');
        }
        return {
            bytes: Buffer.from(media.audioBase64, 'base64'),
            contentType: media.audioContentType || track.mimeType || 'audio/mpeg',
            track,
        };
    }
    async getTrackDownloadBytes(authInput, trackId) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const track = await this.store.getTrack(trackId);
        if (!track)
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
        const isOwner = track.artistId === auth.uid;
        if (!isOwner && (track.moderationStatus !== 'APPROVED' || track.processingStatus !== 'READY')) {
            throw new types_1.UmeServiceError(403, 'TRACK_UNAVAILABLE', 'Track is unavailable for download.');
        }
        if (!isOwner && track.accessRule !== 'FREE') {
            const ent = await this.store.getEntitlement(auth.uid, 'TRACK', track.trackId);
            if (!ent || !ent.active) {
                throw new types_1.UmeServiceError(403, 'ENTITLEMENT_REQUIRED', 'Download requires an active rewarded-ad or paid-purchase entitlement.');
            }
        }
        const media = await this.store.getTrackMedia(trackId);
        if (!media || !media.audioBase64) {
            throw new types_1.UmeServiceError(404, 'AUDIO_MISSING', 'Audio file not available.');
        }
        return {
            bytes: Buffer.from(media.audioBase64, 'base64'),
            contentType: media.audioContentType || track.mimeType || 'audio/mpeg',
            filename: `${track.title.replace(/[^a-zA-Z0-9._-]+/g, '_')}.${track.audioFormat.toLowerCase()}`,
        };
    }
    async getTrackArtworkBytes(authInput, trackId) {
        (0, handlers_1.requireAuth)(authInput);
        const media = await this.store.getTrackMedia(trackId);
        if (!media || !media.artworkBase64) {
            throw new types_1.UmeServiceError(404, 'ARTWORK_MISSING', 'Cover artwork not found.');
        }
        return {
            bytes: Buffer.from(media.artworkBase64, 'base64'),
            contentType: media.artworkContentType || 'image/jpeg',
        };
    }
    // ===================== PAYOUT ACCOUNTS & WITHDRAWALS =====================
    async savePayoutAccount(authInput, rawBody) {
        const { profile } = await this.assertApprovedArtist(authInput);
        const parsed = types_2.SavePayoutAccountSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid payout account.');
        }
        const validation = (0, payoutProvider_1.validateCountryAndCurrencyForProvider)(parsed.data.providerId, parsed.data.countryCode, parsed.data.currencyCode);
        if (!validation.valid) {
            throw new types_1.UmeServiceError(400, 'UNSUPPORTED_PAYOUT_REGION', validation.reason ?? 'Unsupported payout region.');
        }
        const providerCap = (0, payoutProvider_1.listPayoutProviderCapabilities)().find((p) => p.providerId === parsed.data.providerId);
        const isVerified = Boolean(providerCap?.configured);
        const nowMs = Date.now();
        const account = {
            accountId: `poa_${crypto.randomUUID()}`,
            artistId: profile.artistId,
            countryCode: parsed.data.countryCode,
            currencyCode: parsed.data.currencyCode,
            providerId: parsed.data.providerId,
            accountHolderName: parsed.data.accountHolderName,
            maskedDestination: (0, audioUtils_1.maskDestination)(parsed.data.accountIdentifier),
            isVerified,
            createdAtMs: nowMs,
            updatedAtMs: nowMs,
        };
        await this.store.savePayoutAccount(account);
        return { account };
    }
    async requestWithdrawal(authInput, rawBody) {
        const { profile } = await this.assertApprovedArtist(authInput);
        const parsed = types_2.RequestWithdrawalSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid withdrawal request.');
        }
        const account = await this.store.getPayoutAccount(parsed.data.payoutAccountId);
        if (!account || account.artistId !== profile.artistId) {
            throw new types_1.UmeServiceError(404, 'PAYOUT_ACCOUNT_NOT_FOUND', 'Payout account not found.');
        }
        const settings = await this.store.getRoyaltySettings();
        if (settings.requireVerifiedPayoutAccount && !account.isVerified) {
            throw new types_1.UmeServiceError(400, 'PAYOUT_PROVIDER_UNCONFIGURED', `Payout provider ${account.providerId} requires server credentials or verification before withdrawals.`);
        }
        const amountUsd = (0, store_1.roundCurrency)(parsed.data.amountUsd);
        if (amountUsd < settings.minimumWithdrawalUsd) {
            throw new types_1.UmeServiceError(400, 'BELOW_MINIMUM_WITHDRAWAL', `Minimum withdrawal threshold is $${settings.minimumWithdrawalUsd.toFixed(2)}.`);
        }
        const nowMs = Date.now();
        const req = {
            withdrawalId: `wdr_${crypto.randomUUID()}`,
            artistId: profile.artistId,
            payoutAccountId: account.accountId,
            countryCode: account.countryCode,
            currencyCode: account.currencyCode,
            providerId: account.providerId,
            amountUsd,
            status: 'PENDING',
            idempotencyKey: parsed.data.idempotencyKey,
            providerPayoutRef: '',
            providerConfirmed: false,
            adminNotes: '',
            reviewedByUid: '',
            createdAtMs: nowMs,
            updatedAtMs: nowMs,
            paidAtMs: 0,
        };
        return this.store.createWithdrawalTransaction(req);
    }
    // ===================== REPORTS & MODERATION =====================
    async reportContent(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const parsed = types_2.ReportMusicContentSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid report.');
        }
        const track = await this.store.getTrack(parsed.data.trackId);
        if (!track)
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Reported track not found.');
        const report = {
            reportId: `mrep_${crypto.randomUUID()}`,
            reporterUid: auth.uid,
            trackId: track.trackId,
            artistId: track.artistId,
            reason: parsed.data.reason,
            details: parsed.data.details,
            rightsOwnerContact: parsed.data.rightsOwnerContact,
            status: 'OPEN',
            reviewNotes: '',
            reviewedByUid: '',
            createdAtMs: Date.now(),
            reviewedAtMs: 0,
        };
        await this.store.saveReport(report);
        return { report };
    }
    // ===================== ADMIN GOVERNANCE =====================
    async adminGetOverview(authInput) {
        await (0, handlers_1.assertAdminAccess)(this.umeStore, authInput);
        const [applications, artists, tracks, genres, settings, purchases, withdrawals, reports, adRevenuePools, auditLogs, unallocatedDownloads,] = await Promise.all([
            this.store.listArtistApplications(60),
            this.store.listArtistProfiles(80),
            this.store.listAllTracks(100),
            this.store.listGenres(),
            this.store.getRoyaltySettings(),
            this.store.listAllPurchases(60),
            this.store.listAllWithdrawals(60),
            this.store.listReports(60),
            this.store.listAdRevenuePools(30),
            this.store.listAuditLogs(80),
            this.store.listUnallocatedAdEligibleDownloads(),
        ]);
        return {
            applications,
            artists,
            tracks,
            genres,
            royaltySettings: settings,
            purchases,
            withdrawals,
            reports,
            adRevenuePools,
            auditLogs,
            unallocatedAdDownloadsCount: unallocatedDownloads.length,
            payoutProviders: (0, payoutProvider_1.listPayoutProviderCapabilities)(),
        };
    }
    async adminReviewArtist(authInput, rawBody) {
        const adminAuth = await (0, handlers_1.assertAdminAccess)(this.umeStore, authInput);
        const parsed = types_2.AdminReviewArtistSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid artist review input.');
        }
        const { applicationId, artistId, action, notes } = parsed.data;
        const nowMs = Date.now();
        if (action === 'APPROVE' || action === 'REJECT') {
            if (!applicationId)
                throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'applicationId is required.');
            const app = await this.store.getArtistApplication(applicationId);
            if (!app)
                throw new types_1.UmeServiceError(404, 'APPLICATION_NOT_FOUND', 'Artist application not found.');
            app.status = action === 'APPROVE' ? 'APPROVED' : 'REJECTED';
            app.reviewNotes = notes;
            app.reviewedByUid = adminAuth.uid;
            app.reviewedAtMs = nowMs;
            await this.store.saveArtistApplication(app);
            if (action === 'APPROVE') {
                const existing = await this.store.getArtistProfile(app.userId);
                const profile = existing
                    ? { ...existing, status: 'APPROVED', updatedAtMs: nowMs }
                    : {
                        artistId: app.userId,
                        userId: app.userId,
                        stageName: app.stageName,
                        bio: app.bio,
                        countryCode: app.countryCode,
                        preferredCurrency: app.preferredCurrency,
                        primaryGenre: app.primaryGenre,
                        avatarUrl: '',
                        bannerUrl: '',
                        socialLink: app.portfolioUrl,
                        status: 'APPROVED',
                        distributionRightsConfirmed: app.distributionRightsConfirmed,
                        followersCount: 0,
                        totalUploads: 0,
                        totalValidStreams: 0,
                        totalEligibleDownloads: 0,
                        notifyOnEarning: true,
                        notifyOnModeration: true,
                        createdAtMs: nowMs,
                        updatedAtMs: nowMs,
                    };
                await this.store.saveArtistProfile(profile);
                await this.store.getOrCreateArtistWallet(profile.artistId);
            }
            await this.writeAudit(adminAuth.uid, `ARTIST_${action}`, 'ARTIST_APPLICATION', app.applicationId, `${action} artist application for ${app.stageName}`, { userId: app.userId, notes });
            return { application: app };
        }
        if (!artistId)
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', 'artistId is required.');
        const profile = await this.store.getArtistProfile(artistId);
        if (!profile)
            throw new types_1.UmeServiceError(404, 'ARTIST_NOT_FOUND', 'Artist profile not found.');
        profile.status = action === 'SUSPEND' ? 'SUSPENDED' : 'APPROVED';
        profile.updatedAtMs = nowMs;
        await this.store.saveArtistProfile(profile);
        await this.writeAudit(adminAuth.uid, `ARTIST_${action}`, 'ARTIST_PROFILE', profile.artistId, `${action} artist ${profile.stageName}`, { notes });
        return { profile };
    }
    async adminModerateTrack(authInput, rawBody) {
        const adminAuth = await (0, handlers_1.assertAdminAccess)(this.umeStore, authInput);
        const parsed = types_2.AdminModerateTrackSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid moderation input.');
        }
        const track = await this.store.getTrack(parsed.data.trackId);
        if (!track)
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
        track.moderationStatus = parsed.data.status;
        track.moderationNotes = parsed.data.notes || `Reviewed (${parsed.data.status})`;
        track.updatedAtMs = Date.now();
        await this.store.saveTrack(track);
        await this.writeAudit(adminAuth.uid, `TRACK_${parsed.data.status}`, 'MUSIC_TRACK', track.trackId, `${parsed.data.status} track '${track.title}' by ${track.artistName}`, { notes: parsed.data.notes });
        return { track };
    }
    async adminSaveGenre(authInput, rawBody) {
        const adminAuth = await (0, handlers_1.assertAdminAccess)(this.umeStore, authInput);
        const parsed = types_2.AdminSaveGenreSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid genre.');
        }
        const slug = parsed.data.name.toLowerCase().replace(/[^a-z0-9]+/g, '-');
        const genreId = parsed.data.name.toLowerCase().replace(/[^a-z0-9]+/g, '_');
        const genre = {
            genreId,
            name: parsed.data.name,
            slug,
            active: parsed.data.active,
            trackCount: 0,
            updatedAtMs: Date.now(),
        };
        await this.store.saveGenre(genre);
        await this.writeAudit(adminAuth.uid, 'SAVE_GENRE', 'MUSIC_GENRE', genreId, `Genre '${genre.name}' active=${genre.active}`);
        return { genre };
    }
    async adminUpdateRoyaltySettings(authInput, rawBody) {
        const adminAuth = await (0, handlers_1.assertAdminAccess)(this.umeStore, authInput);
        const parsed = types_2.AdminUpdateRoyaltySettingsSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid royalty settings.');
        }
        const d = parsed.data;
        if (Math.round(d.adRevenueArtistPoolPct + d.adRevenuePlatformPct) !== 100) {
            throw new types_1.UmeServiceError(400, 'INVALID_SPLIT', 'Ad revenue artist pool + platform share must equal 100%.');
        }
        if (Math.round(d.paidDownloadArtistPct + d.paidDownloadPlatformPct) !== 100) {
            throw new types_1.UmeServiceError(400, 'INVALID_SPLIT', 'Paid download artist + platform share must equal 100%.');
        }
        const settings = {
            settingsId: 'global',
            ...d,
            updatedAtMs: Date.now(),
            updatedByUid: adminAuth.uid,
        };
        await this.store.saveRoyaltySettings(settings);
        await this.writeAudit(adminAuth.uid, 'UPDATE_ROYALTY_SETTINGS', 'ROYALTY_SETTINGS', 'global', `Updated splits: Ad ${d.adRevenueArtistPoolPct}/${d.adRevenuePlatformPct}, Paid ${d.paidDownloadArtistPct}/${d.paidDownloadPlatformPct}, Min Withdrawal $${d.minimumWithdrawalUsd}`);
        return { royaltySettings: settings };
    }
    async adminRecordAdRevenuePool(authInput, rawBody) {
        const adminAuth = await (0, handlers_1.assertAdminAccess)(this.umeStore, authInput);
        const parsed = types_2.AdminRecordAdRevenuePoolSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid ad pool payload.');
        }
        const settings = await this.store.getRoyaltySettings();
        const unallocated = await this.store.listUnallocatedAdEligibleDownloads();
        if (unallocated.length === 0) {
            throw new types_1.UmeServiceError(400, 'NO_ELIGIBLE_DOWNLOADS', 'No unallocated rewarded-ad eligible downloads available to distribute.');
        }
        const totalEligible = unallocated.length;
        const verifiedRev = (0, store_1.roundCurrency)(parsed.data.verifiedAdMobRevenueUsd);
        const artistPoolTotal = (0, store_1.roundCurrency)(verifiedRev * (settings.adRevenueArtistPoolPct / 100));
        const platformNet = (0, store_1.roundCurrency)(verifiedRev - artistPoolTotal);
        const nowMs = Date.now();
        const poolId = `pool_${crypto.randomUUID()}`;
        // Group eligible downloads by artistId + trackId for transparent pro-rata allocation
        const grouped = new Map();
        for (const dl of unallocated) {
            const key = `${dl.artistId}::${dl.trackId}`;
            const bucket = grouped.get(key) ?? { artistId: dl.artistId, trackId: dl.trackId, downloadIds: [] };
            bucket.downloadIds.push(dl.downloadId);
            grouped.set(key, bucket);
        }
        const artistIds = new Set();
        const formula = `Pro-rata: (trackEligibleDownloads / ${totalEligible}) * ${settings.adRevenueArtistPoolPct}% of verified AdMob revenue ($${verifiedRev})`;
        const allocations = [];
        for (const item of grouped.values()) {
            artistIds.add(item.artistId);
            const shareRatio = item.downloadIds.length / totalEligible;
            const trackShareUsd = (0, store_1.roundCurrency)(artistPoolTotal * shareRatio);
            const grossSlice = (0, store_1.roundCurrency)(verifiedRev * shareRatio);
            const earning = {
                entryId: `ern_${crypto.randomUUID()}`,
                artistId: item.artistId,
                trackId: item.trackId,
                source: 'AD_REVENUE_POOL',
                grossAmountUsd: grossSlice,
                feeAndTaxUsd: (0, store_1.roundCurrency)(grossSlice - trackShareUsd),
                artistSharePct: settings.adRevenueArtistPoolPct,
                netArtistAmountUsd: trackShareUsd,
                status: 'AVAILABLE',
                referenceId: poolId,
                statementNote: `${parsed.data.periodKey} Ad Pool: ${item.downloadIds.length}/${totalEligible} eligible downloads -> $${trackShareUsd} (${settings.adRevenueArtistPoolPct}% artist pool)`,
                createdAtMs: nowMs,
            };
            allocations.push({
                artistId: item.artistId,
                trackId: item.trackId,
                downloadIds: item.downloadIds,
                earning,
            });
        }
        const distribution = {
            poolId,
            periodKey: parsed.data.periodKey,
            verifiedAdMobRevenueUsd: verifiedRev,
            artistPoolSharePct: settings.adRevenueArtistPoolPct,
            platformSharePct: settings.adRevenuePlatformPct,
            artistPoolTotalUsd: artistPoolTotal,
            platformNetUsd: platformNet,
            totalEligibleDownloads: totalEligible,
            distributionFormula: formula,
            allocatedArtistCount: artistIds.size,
            createdByUid: adminAuth.uid,
            createdAtMs: nowMs,
        };
        await this.store.allocateAdRevenuePoolTransaction({ distribution, allocations });
        await this.writeAudit(adminAuth.uid, 'ALLOCATE_AD_REVENUE_POOL', 'AD_REVENUE_POOL', poolId, `Distributed $${artistPoolTotal} (${settings.adRevenueArtistPoolPct}%) across ${totalEligible} eligible downloads.`, { periodKey: parsed.data.periodKey, verifiedAdMobRevenueUsd: verifiedRev });
        return { distribution, allocationsCount: allocations.length };
    }
    async adminHandlePaymentAdjustment(authInput, rawBody) {
        const adminAuth = await (0, handlers_1.assertAdminAccess)(this.umeStore, authInput);
        const parsed = types_2.PaymentAdjustmentSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid adjustment input.');
        }
        const updated = await this.store.reversePurchaseTransaction({
            purchaseTxId: parsed.data.purchaseTxId,
            newStatus: parsed.data.status,
            reason: parsed.data.reason,
            actorUid: adminAuth.uid,
            nowMs: Date.now(),
        });
        await this.writeAudit(adminAuth.uid, `PAYMENT_${parsed.data.status}`, 'MUSIC_PURCHASE', updated.purchaseTxId, `${parsed.data.status} applied ($${updated.artistNetUsd} artist debit, entitlement revoked).`, { reason: parsed.data.reason });
        return { purchase: updated };
    }
    async adminProcessWithdrawal(authInput, rawBody) {
        const adminAuth = await (0, handlers_1.assertAdminAccess)(this.umeStore, authInput);
        const parsed = types_2.AdminProcessWithdrawalSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid withdrawal action.');
        }
        const nextStatus = parsed.data.action === 'SET_PROCESSING'
            ? 'PROCESSING'
            : parsed.data.action === 'CONFIRM_PAID'
                ? 'PAID'
                : 'REJECTED';
        const res = await this.store.updateWithdrawalStatusTransaction({
            withdrawalId: parsed.data.withdrawalId,
            nextStatus,
            providerPayoutRef: parsed.data.providerPayoutRef,
            providerConfirmed: parsed.data.providerConfirmed,
            adminNotes: parsed.data.adminNotes,
            actorUid: adminAuth.uid,
            nowMs: Date.now(),
        });
        await this.writeAudit(adminAuth.uid, `WITHDRAWAL_${nextStatus}`, 'WITHDRAWAL_REQUEST', res.withdrawal.withdrawalId, `Withdrawal $${res.withdrawal.amountUsd} -> ${nextStatus} (ref: ${res.withdrawal.providerPayoutRef || 'none'})`);
        return res;
    }
    async adminResolveReport(authInput, rawBody) {
        const adminAuth = await (0, handlers_1.assertAdminAccess)(this.umeStore, authInput);
        const parsed = types_2.AdminResolveReportSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid report action.');
        }
        const report = await this.store.getReport(parsed.data.reportId);
        if (!report)
            throw new types_1.UmeServiceError(404, 'REPORT_NOT_FOUND', 'Report not found.');
        const nowMs = Date.now();
        report.status = parsed.data.status;
        report.reviewNotes = parsed.data.reviewNotes;
        report.reviewedByUid = adminAuth.uid;
        report.reviewedAtMs = nowMs;
        await this.store.saveReport(report);
        if (parsed.data.status === 'CONTENT_REMOVED') {
            const track = await this.store.getTrack(report.trackId);
            if (track) {
                track.moderationStatus = 'REMOVED';
                track.moderationNotes = `Removed following report ${report.reportId}: ${parsed.data.reviewNotes || report.reason}`;
                track.updatedAtMs = nowMs;
                await this.store.saveTrack(track);
            }
        }
        await this.writeAudit(adminAuth.uid, `REPORT_${parsed.data.status}`, 'MUSIC_REPORT', report.reportId, `Resolved report for track ${report.trackId} -> ${parsed.data.status}`);
        return { report };
    }
    // ===================== ARTIST LIVESTREAMS =====================
    validateSafeStreamUrl(rawUrl) {
        const trimmed = rawUrl.trim();
        if (!trimmed)
            return '';
        let parsedUrl;
        try {
            parsedUrl = new URL(trimmed);
        }
        catch {
            throw new types_1.UmeServiceError(400, 'INVALID_STREAM_URL', 'Stream URL must be a valid HTTPS URL.');
        }
        if (parsedUrl.protocol !== 'https:') {
            throw new types_1.UmeServiceError(400, 'INVALID_STREAM_URL', 'Stream URL must use HTTPS.');
        }
        const host = parsedUrl.hostname.toLowerCase();
        if (host === 'localhost' ||
            host.endsWith('.local') ||
            host === '127.0.0.1' ||
            host === '::1' ||
            host.startsWith('10.') ||
            host.startsWith('192.168.') ||
            /^169\.254\./.test(host) ||
            /^172\.(1[6-9]|2[0-9]|3[01])\./.test(host)) {
            throw new types_1.UmeServiceError(400, 'INVALID_STREAM_URL', 'Private or local network stream URLs are not allowed.');
        }
        return parsedUrl.toString();
    }
    async startLivestream(authInput, rawBody) {
        const { profile } = await this.assertApprovedArtist(authInput);
        const parsed = types_2.StartLivestreamSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid livestream payload.');
        }
        const safeUrl = this.validateSafeStreamUrl(parsed.data.streamUrl);
        const nowMs = Date.now();
        // End any previously active livestream belonging to this artist so only one active stream runs per artist
        const existingStreams = await this.store.listLivestreamsByArtist(profile.artistId, 10);
        await Promise.all(existingStreams
            .filter((s) => s.status === 'LIVE')
            .map((s) => this.store.saveLivestream({
            ...s,
            status: 'ENDED',
            endedAtMs: nowMs,
            updatedAtMs: nowMs,
        })));
        const livestream = {
            streamId: `live_${crypto.randomUUID()}`,
            artistId: profile.artistId,
            artistName: profile.stageName,
            title: parsed.data.title,
            genre: parsed.data.genre,
            streamUrl: safeUrl,
            status: 'LIVE',
            viewerCount: 1,
            peakViewers: 1,
            startedAtMs: nowMs,
            endedAtMs: 0,
            updatedAtMs: nowMs,
        };
        await this.store.saveLivestream(livestream);
        return { livestream };
    }
    async endLivestream(authInput, rawBody) {
        const auth = (0, handlers_1.requireAuth)(authInput);
        const parsed = types_2.EndLivestreamSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid livestream ID.');
        }
        const existing = await this.store.getLivestream(parsed.data.streamId);
        if (!existing) {
            throw new types_1.UmeServiceError(404, 'LIVESTREAM_NOT_FOUND', 'Livestream not found.');
        }
        const isAdmin = await (0, handlers_1.isAuthorizedAdmin)(this.umeStore, auth);
        if (existing.artistId !== auth.uid && !isAdmin) {
            throw new types_1.UmeServiceError(403, 'FORBIDDEN', 'Only the host artist or admin can end this livestream.');
        }
        if (existing.status === 'ENDED') {
            return { livestream: existing };
        }
        const nowMs = Date.now();
        const updated = {
            ...existing,
            status: 'ENDED',
            endedAtMs: nowMs,
            updatedAtMs: nowMs,
        };
        await this.store.saveLivestream(updated);
        return { livestream: updated };
    }
    async listLivestreams(authInput) {
        (0, handlers_1.requireAuth)(authInput);
        const livestreams = await this.store.listActiveLivestreams(30);
        return { livestreams };
    }
    async joinLivestream(authInput, rawBody) {
        (0, handlers_1.requireAuth)(authInput);
        const parsed = types_2.JoinLivestreamSchema.safeParse(rawBody);
        if (!parsed.success) {
            throw new types_1.UmeServiceError(400, 'INVALID_ARGUMENT', parsed.error.issues[0]?.message ?? 'Invalid streamId.');
        }
        const livestream = await this.store.joinLivestreamTransaction(parsed.data.streamId, Date.now());
        return { livestream };
    }
}
exports.MusicService = MusicService;
//# sourceMappingURL=handlers.js.map