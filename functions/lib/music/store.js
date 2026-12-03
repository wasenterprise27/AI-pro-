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
exports.FirestoreMusicStore = exports.InMemoryMusicStore = void 0;
const crypto = __importStar(require("crypto"));
const store_1 = require("../monetization/store");
const types_1 = require("../monetization/types");
const types_2 = require("./types");
function defaultGenresList(nowMs = Date.now()) {
    return ['Afrobeats', 'Hip-Hop', 'Pop', 'R&B', 'Gospel', 'Electronic', 'Acoustic', 'Podcast & Spoken'].map((name) => ({
        genreId: name.toLowerCase().replace(/[^a-z0-9]+/g, '_'),
        name,
        slug: name.toLowerCase().replace(/[^a-z0-9]+/g, '-'),
        active: true,
        trackCount: 0,
        updatedAtMs: nowMs,
    }));
}
function makeDefaultArtistWallet(artistId, nowMs = Date.now()) {
    return {
        artistId,
        pendingEarningsUsd: 0,
        availableBalanceUsd: 0,
        paidEarningsUsd: 0,
        totalAdRevenueUsd: 0,
        totalPaidDownloadUsd: 0,
        totalStreamingUsd: 0,
        totalPremiumPurchaseUsd: 0,
        updatedAtMs: nowMs,
    };
}
class InMemoryMusicStore {
    constructor() {
        this.settings = { ...types_2.DefaultRoyaltySettings };
        this.genres = new Map();
        this.applications = new Map();
        this.artists = new Map();
        this.wallets = new Map();
        this.earnings = new Map();
        this.albums = new Map();
        this.tracks = new Map();
        this.media = new Map();
        this.follows = new Map();
        this.likes = new Map();
        this.playlists = new Map();
        this.history = new Map();
        this.streams = [];
        this.entitlements = new Map();
        this.downloads = new Map();
        this.purchases = new Map();
        this.pools = new Map();
        this.payoutAccounts = new Map();
        this.withdrawals = new Map();
        this.reports = new Map();
        this.auditLogs = [];
        this.livestreams = new Map();
        for (const g of defaultGenresList()) {
            this.genres.set(g.genreId, g);
        }
    }
    async getRoyaltySettings() {
        return { ...this.settings };
    }
    async saveRoyaltySettings(settings) {
        this.settings = { ...settings };
    }
    async listGenres() {
        return [...this.genres.values()].sort((a, b) => a.name.localeCompare(b.name));
    }
    async saveGenre(genre) {
        this.genres.set(genre.genreId, { ...genre });
    }
    async saveArtistApplication(app) {
        this.applications.set(app.applicationId, { ...app });
    }
    async getLatestApplicationForUser(userId) {
        const matches = [...this.applications.values()]
            .filter((a) => a.userId === userId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs);
        return matches[0] ? { ...matches[0] } : null;
    }
    async getArtistApplication(applicationId) {
        const found = this.applications.get(applicationId);
        return found ? { ...found } : null;
    }
    async listArtistApplications(limit = 50) {
        return [...this.applications.values()].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
    }
    async getArtistProfile(artistId) {
        const found = this.artists.get(artistId);
        return found ? { ...found } : null;
    }
    async saveArtistProfile(profile) {
        this.artists.set(profile.artistId, { ...profile });
    }
    async listArtistProfiles(limit = 50) {
        return [...this.artists.values()]
            .filter((a) => a.status === 'APPROVED')
            .sort((a, b) => b.followersCount - a.followersCount || b.totalValidStreams - a.totalValidStreams)
            .slice(0, limit);
    }
    async getOrCreateArtistWallet(artistId) {
        const existing = this.wallets.get(artistId);
        if (existing)
            return { ...existing };
        const created = makeDefaultArtistWallet(artistId);
        this.wallets.set(artistId, created);
        return { ...created };
    }
    async listArtistEarnings(artistId, limit = 60) {
        return [...this.earnings.values()]
            .filter((e) => e.artistId === artistId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit);
    }
    async saveAlbum(album) {
        this.albums.set(album.albumId, { ...album });
    }
    async getAlbum(albumId) {
        const found = this.albums.get(albumId);
        return found ? { ...found } : null;
    }
    async listAlbumsByArtist(artistId) {
        return [...this.albums.values()]
            .filter((a) => a.artistId === artistId)
            .sort((a, b) => b.updatedAtMs - a.updatedAtMs);
    }
    async listApprovedAlbums(limit = 40) {
        return [...this.albums.values()]
            .filter((a) => a.moderationStatus === 'APPROVED')
            .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
            .slice(0, limit);
    }
    async saveTrack(track) {
        this.tracks.set(track.trackId, { ...track });
    }
    async getTrack(trackId) {
        const found = this.tracks.get(trackId);
        return found ? { ...found } : null;
    }
    async findTrackBySha256(artistId, sha256) {
        const found = [...this.tracks.values()].find((t) => t.artistId === artistId && t.audioSha256 === sha256 && t.moderationStatus !== 'REMOVED');
        return found ? { ...found } : null;
    }
    async listTracksByArtist(artistId) {
        return [...this.tracks.values()]
            .filter((t) => t.artistId === artistId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs);
    }
    async listPublicTracks(limit = 60) {
        return [...this.tracks.values()]
            .filter((t) => t.processingStatus === 'READY' && t.moderationStatus === 'APPROVED')
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit);
    }
    async listAllTracks(limit = 80) {
        return [...this.tracks.values()].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
    }
    async deleteTrackRecord(trackId) {
        this.tracks.delete(trackId);
        this.media.delete(trackId);
    }
    async saveTrackMedia(blob) {
        this.media.set(blob.trackId, { ...blob });
    }
    async getTrackMedia(trackId) {
        return this.media.get(trackId) ?? null;
    }
    async toggleFollowTransaction(followerUid, artistId, nowMs) {
        const id = `${followerUid}_${artistId}`;
        const artist = this.artists.get(artistId);
        if (!artist)
            throw new types_1.UmeServiceError(404, 'ARTIST_NOT_FOUND', 'Artist not found.');
        if (this.follows.has(id)) {
            this.follows.delete(id);
            artist.followersCount = Math.max(0, artist.followersCount - 1);
            artist.updatedAtMs = nowMs;
            return { following: false, followersCount: artist.followersCount };
        }
        this.follows.set(id, { followerUid, artistId, createdAtMs: nowMs });
        artist.followersCount += 1;
        artist.updatedAtMs = nowMs;
        return { following: true, followersCount: artist.followersCount };
    }
    async isFollowing(followerUid, artistId) {
        return this.follows.has(`${followerUid}_${artistId}`);
    }
    async listFollowedArtistIds(followerUid) {
        return [...this.follows.values()].filter((f) => f.followerUid === followerUid).map((f) => f.artistId);
    }
    async listFollowersForArtist(artistId, limit = 60) {
        return [...this.follows.values()]
            .filter((f) => f.artistId === artistId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit)
            .map((f) => ({ followerUid: f.followerUid, createdAtMs: f.createdAtMs }));
    }
    async toggleLikeTransaction(userId, trackId, nowMs) {
        const id = `${userId}_${trackId}`;
        const track = this.tracks.get(trackId);
        if (!track)
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
        if (this.likes.has(id)) {
            this.likes.delete(id);
            track.likesCount = Math.max(0, track.likesCount - 1);
            track.updatedAtMs = nowMs;
            return { liked: false, likesCount: track.likesCount };
        }
        this.likes.set(id, { userId, trackId, createdAtMs: nowMs });
        track.likesCount += 1;
        track.updatedAtMs = nowMs;
        return { liked: true, likesCount: track.likesCount };
    }
    async listLikedTrackIds(userId) {
        return [...this.likes.values()].filter((l) => l.userId === userId).map((l) => l.trackId);
    }
    async savePlaylist(playlist) {
        this.playlists.set(playlist.playlistId, { ...playlist });
    }
    async getPlaylist(playlistId) {
        const found = this.playlists.get(playlistId);
        return found ? { ...found } : null;
    }
    async listPlaylistsForUser(userId) {
        return [...this.playlists.values()]
            .filter((p) => p.userId === userId)
            .sort((a, b) => b.updatedAtMs - a.updatedAtMs);
    }
    async deletePlaylist(playlistId) {
        this.playlists.delete(playlistId);
    }
    async recordListeningHistory(entry) {
        this.history.set(entry.historyId, { ...entry });
    }
    async listListeningHistory(userId, limit = 40) {
        return [...this.history.values()]
            .filter((h) => h.userId === userId)
            .sort((a, b) => b.playedAtMs - a.playedAtMs)
            .slice(0, limit);
    }
    async recordStreamTransaction(params) {
        const track = this.tracks.get(params.event.trackId);
        if (!track)
            throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
        const dupSession = this.streams.some((s) => s.userId === params.event.userId && s.sessionId === params.event.sessionId);
        if (dupSession) {
            return { accepted: false, reason: 'Duplicate stream session ignored.', validStreamsCount: track.validStreamsCount };
        }
        const cutoff = params.event.createdAtMs - params.dedupeWindowMs;
        const recentDup = this.streams.some((s) => s.userId === params.event.userId &&
            s.trackId === params.event.trackId &&
            s.isValid &&
            s.createdAtMs >= cutoff);
        const todayValidCount = this.streams.filter((s) => s.userId === params.event.userId &&
            s.trackId === params.event.trackId &&
            s.isValid &&
            s.createdAtMs >= params.startOfDayMs).length;
        let isValid = params.event.isValid;
        let fraudReason = params.event.fraudReason;
        if (isValid && recentDup) {
            isValid = false;
            fraudReason = 'REPEATED_WITHIN_COOLDOWN';
        }
        else if (isValid && todayValidCount >= params.maxDailyPerTrack) {
            isValid = false;
            fraudReason = 'DAILY_USER_TRACK_CAP_EXCEEDED';
        }
        this.streams.push({ ...params.event, isValid, fraudReason });
        if (isValid) {
            track.validStreamsCount += 1;
            const artist = this.artists.get(track.artistId);
            if (artist) {
                artist.totalValidStreams += 1;
                artist.updatedAtMs = params.event.createdAtMs;
            }
            return { accepted: true, reason: 'Valid stream recorded.', validStreamsCount: track.validStreamsCount };
        }
        track.flaggedFraudStreamsCount += 1;
        return {
            accepted: false,
            reason: `Stream filtered (${fraudReason || 'BELOW_MIN_DURATION'}).`,
            validStreamsCount: track.validStreamsCount,
        };
    }
    async getEntitlement(userId, targetType, targetId) {
        const found = this.entitlements.get(`${userId}_${targetType}_${targetId}`);
        return found ? { ...found } : null;
    }
    async listEntitlementsForUser(userId) {
        return [...this.entitlements.values()].filter((e) => e.userId === userId && e.active);
    }
    async grantDownloadEntitlementTransaction(params) {
        this.entitlements.set(params.entitlement.entitlementId, { ...params.entitlement });
        if (!this.downloads.has(params.downloadEvent.downloadId)) {
            this.downloads.set(params.downloadEvent.downloadId, { ...params.downloadEvent });
            const track = this.tracks.get(params.downloadEvent.trackId);
            if (track) {
                track.eligibleDownloadsCount += 1;
                const artist = this.artists.get(track.artistId);
                if (artist) {
                    artist.totalEligibleDownloads += 1;
                }
            }
        }
        return { entitlement: params.entitlement, downloadEvent: params.downloadEvent };
    }
    async listDownloadsForUser(userId) {
        return [...this.downloads.values()].filter((d) => d.userId === userId).sort((a, b) => b.createdAtMs - a.createdAtMs);
    }
    async listUnallocatedAdEligibleDownloads() {
        return [...this.downloads.values()].filter((d) => d.adPoolEligible && !d.adPoolAllocated);
    }
    async getPurchaseByTokenHash(tokenHash) {
        const found = [...this.purchases.values()].find((p) => p.purchaseTokenHash === tokenHash);
        return found ? { ...found } : null;
    }
    async getPurchaseById(purchaseTxId) {
        const found = this.purchases.get(purchaseTxId);
        return found ? { ...found } : null;
    }
    async listPurchasesForUser(userId) {
        return [...this.purchases.values()].filter((p) => p.userId === userId).sort((a, b) => b.createdAtMs - a.createdAtMs);
    }
    async listAllPurchases(limit = 60) {
        return [...this.purchases.values()].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
    }
    async recordPaidPurchaseTransaction(params) {
        const existing = await this.getPurchaseByTokenHash(params.purchase.purchaseTokenHash);
        if (existing) {
            throw new types_1.UmeServiceError(409, 'DUPLICATE_PURCHASE', 'This Play purchase token was already verified.');
        }
        this.purchases.set(params.purchase.purchaseTxId, { ...params.purchase });
        this.entitlements.set(params.entitlement.entitlementId, { ...params.entitlement });
        this.downloads.set(params.downloadEvent.downloadId, { ...params.downloadEvent });
        this.earnings.set(params.earning.entryId, { ...params.earning });
        const wallet = await this.getOrCreateArtistWallet(params.purchase.artistId);
        if (params.earning.status === 'AVAILABLE') {
            wallet.availableBalanceUsd = (0, store_1.roundCurrency)(wallet.availableBalanceUsd + params.earning.netArtistAmountUsd);
        }
        else {
            wallet.pendingEarningsUsd = (0, store_1.roundCurrency)(wallet.pendingEarningsUsd + params.earning.netArtistAmountUsd);
        }
        wallet.totalPaidDownloadUsd = (0, store_1.roundCurrency)(wallet.totalPaidDownloadUsd + params.earning.netArtistAmountUsd);
        wallet.updatedAtMs = params.purchase.createdAtMs;
        this.wallets.set(wallet.artistId, wallet);
        const track = this.tracks.get(params.purchase.targetId);
        if (track) {
            track.paidPurchasesCount += 1;
            track.eligibleDownloadsCount += 1;
            const artist = this.artists.get(track.artistId);
            if (artist)
                artist.totalEligibleDownloads += 1;
        }
        return params.purchase;
    }
    async reversePurchaseTransaction(params) {
        const existing = this.purchases.get(params.purchaseTxId);
        if (!existing)
            throw new types_1.UmeServiceError(404, 'PURCHASE_NOT_FOUND', 'Music purchase transaction not found.');
        if (existing.verificationStatus === 'REFUNDED' || existing.verificationStatus === 'CHARGEBACK') {
            throw new types_1.UmeServiceError(409, 'ALREADY_REVERSED', 'Purchase has already been refunded or reversed.');
        }
        existing.verificationStatus = params.newStatus;
        existing.updatedAtMs = params.nowMs;
        this.purchases.set(existing.purchaseTxId, existing);
        // Revoke listener entitlement
        const entKey = `${existing.userId}_${existing.targetType}_${existing.targetId}`;
        const ent = this.entitlements.get(entKey);
        if (ent) {
            ent.active = false;
            ent.revokedAtMs = params.nowMs;
            this.entitlements.set(entKey, ent);
        }
        // Reverse artist wallet balance transparently
        const wallet = await this.getOrCreateArtistWallet(existing.artistId);
        const reverseAmount = existing.artistNetUsd;
        if (wallet.availableBalanceUsd >= reverseAmount) {
            wallet.availableBalanceUsd = (0, store_1.roundCurrency)(wallet.availableBalanceUsd - reverseAmount);
        }
        else {
            const rem = (0, store_1.roundCurrency)(reverseAmount - wallet.availableBalanceUsd);
            wallet.availableBalanceUsd = 0;
            wallet.pendingEarningsUsd = (0, store_1.roundCurrency)(Math.max(0, wallet.pendingEarningsUsd - rem));
        }
        wallet.totalPaidDownloadUsd = (0, store_1.roundCurrency)(Math.max(0, wallet.totalPaidDownloadUsd - reverseAmount));
        wallet.updatedAtMs = params.nowMs;
        this.wallets.set(wallet.artistId, wallet);
        const revEntry = {
            entryId: `rev_${crypto.randomUUID()}`,
            artistId: existing.artistId,
            trackId: existing.targetId,
            source: params.newStatus === 'CHARGEBACK' ? 'CHARGEBACK_REVERSAL' : 'REFUND_REVERSAL',
            grossAmountUsd: -existing.grossAmountUsd,
            feeAndTaxUsd: -(existing.platformFeeUsd + existing.taxWithheldUsd),
            artistSharePct: existing.artistSharePct,
            netArtistAmountUsd: -reverseAmount,
            status: 'REVERSED',
            referenceId: existing.purchaseTxId,
            statementNote: `${params.newStatus}: ${params.reason}`,
            createdAtMs: params.nowMs,
        };
        this.earnings.set(revEntry.entryId, revEntry);
        return { ...existing };
    }
    async allocateAdRevenuePoolTransaction(params) {
        this.pools.set(params.distribution.poolId, { ...params.distribution });
        for (const item of params.allocations) {
            this.earnings.set(item.earning.entryId, { ...item.earning });
            const wallet = await this.getOrCreateArtistWallet(item.artistId);
            wallet.availableBalanceUsd = (0, store_1.roundCurrency)(wallet.availableBalanceUsd + item.earning.netArtistAmountUsd);
            wallet.totalAdRevenueUsd = (0, store_1.roundCurrency)(wallet.totalAdRevenueUsd + item.earning.netArtistAmountUsd);
            wallet.updatedAtMs = params.distribution.createdAtMs;
            this.wallets.set(wallet.artistId, wallet);
            for (const dId of item.downloadIds) {
                const dl = this.downloads.get(dId);
                if (dl) {
                    dl.adPoolAllocated = true;
                    dl.adPoolId = params.distribution.poolId;
                }
            }
        }
        return { ...params.distribution };
    }
    async listAdRevenuePools(limit = 30) {
        return [...this.pools.values()].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
    }
    async savePayoutAccount(account) {
        this.payoutAccounts.set(account.accountId, { ...account });
    }
    async getPayoutAccount(accountId) {
        const found = this.payoutAccounts.get(accountId);
        return found ? { ...found } : null;
    }
    async listPayoutAccounts(artistId) {
        return [...this.payoutAccounts.values()].filter((a) => a.artistId === artistId);
    }
    async createWithdrawalTransaction(req) {
        const dup = [...this.withdrawals.values()].find((w) => w.artistId === req.artistId && w.idempotencyKey === req.idempotencyKey);
        const wallet = await this.getOrCreateArtistWallet(req.artistId);
        if (dup)
            return { withdrawal: { ...dup }, wallet };
        if (wallet.availableBalanceUsd < req.amountUsd) {
            throw new types_1.UmeServiceError(400, 'INSUFFICIENT_BALANCE', 'Requested withdrawal exceeds available artist balance.');
        }
        wallet.availableBalanceUsd = (0, store_1.roundCurrency)(wallet.availableBalanceUsd - req.amountUsd);
        wallet.updatedAtMs = req.createdAtMs;
        this.wallets.set(wallet.artistId, wallet);
        this.withdrawals.set(req.withdrawalId, { ...req });
        const debitEntry = {
            entryId: `wdb_${crypto.randomUUID()}`,
            artistId: req.artistId,
            trackId: '',
            source: 'WITHDRAWAL_DEBIT',
            grossAmountUsd: req.amountUsd,
            feeAndTaxUsd: 0,
            artistSharePct: 100,
            netArtistAmountUsd: -req.amountUsd,
            status: 'PENDING',
            referenceId: req.withdrawalId,
            statementNote: `Withdrawal requested via ${req.providerId}`,
            createdAtMs: req.createdAtMs,
        };
        this.earnings.set(debitEntry.entryId, debitEntry);
        return { withdrawal: { ...req }, wallet };
    }
    async getWithdrawal(withdrawalId) {
        const found = this.withdrawals.get(withdrawalId);
        return found ? { ...found } : null;
    }
    async listWithdrawalsForArtist(artistId) {
        return [...this.withdrawals.values()].filter((w) => w.artistId === artistId).sort((a, b) => b.createdAtMs - a.createdAtMs);
    }
    async listAllWithdrawals(limit = 60) {
        return [...this.withdrawals.values()].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
    }
    async updateWithdrawalStatusTransaction(params) {
        const existing = this.withdrawals.get(params.withdrawalId);
        if (!existing)
            throw new types_1.UmeServiceError(404, 'WITHDRAWAL_NOT_FOUND', 'Withdrawal request not found.');
        if (existing.status === 'PAID' || existing.status === 'REJECTED') {
            throw new types_1.UmeServiceError(409, 'WITHDRAWAL_FINALIZED', `Withdrawal already finalized (${existing.status}).`);
        }
        if (params.nextStatus === 'PAID' && (!params.providerConfirmed || !params.providerPayoutRef.trim())) {
            throw new types_1.UmeServiceError(400, 'PAYOUT_CONFIRMATION_REQUIRED', 'Cannot mark a withdrawal PAID without confirmed payout-provider settlement and reference ID.');
        }
        existing.status = params.nextStatus;
        existing.providerPayoutRef = params.providerPayoutRef || existing.providerPayoutRef;
        existing.providerConfirmed = params.nextStatus === 'PAID' ? true : existing.providerConfirmed;
        existing.adminNotes = params.adminNotes || existing.adminNotes;
        existing.reviewedByUid = params.actorUid;
        existing.updatedAtMs = params.nowMs;
        if (params.nextStatus === 'PAID') {
            existing.paidAtMs = params.nowMs;
        }
        this.withdrawals.set(existing.withdrawalId, existing);
        const wallet = await this.getOrCreateArtistWallet(existing.artistId);
        if (params.nextStatus === 'PAID') {
            wallet.paidEarningsUsd = (0, store_1.roundCurrency)(wallet.paidEarningsUsd + existing.amountUsd);
            wallet.updatedAtMs = params.nowMs;
            this.wallets.set(wallet.artistId, wallet);
        }
        else if (params.nextStatus === 'REJECTED') {
            wallet.availableBalanceUsd = (0, store_1.roundCurrency)(wallet.availableBalanceUsd + existing.amountUsd);
            wallet.updatedAtMs = params.nowMs;
            this.wallets.set(wallet.artistId, wallet);
            const refundEntry = {
                entryId: `wrev_${crypto.randomUUID()}`,
                artistId: existing.artistId,
                trackId: '',
                source: 'WITHDRAWAL_REVERSAL',
                grossAmountUsd: existing.amountUsd,
                feeAndTaxUsd: 0,
                artistSharePct: 100,
                netArtistAmountUsd: existing.amountUsd,
                status: 'AVAILABLE',
                referenceId: existing.withdrawalId,
                statementNote: `Withdrawal rejected & refunded: ${params.adminNotes || 'See admin review'}`,
                createdAtMs: params.nowMs,
            };
            this.earnings.set(refundEntry.entryId, refundEntry);
        }
        return { withdrawal: { ...existing }, wallet };
    }
    async saveReport(report) {
        this.reports.set(report.reportId, { ...report });
    }
    async getReport(reportId) {
        const found = this.reports.get(reportId);
        return found ? { ...found } : null;
    }
    async listReports(limit = 60) {
        return [...this.reports.values()].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
    }
    async appendAuditLog(log) {
        this.auditLogs.push({ ...log });
    }
    async listAuditLogs(limit = 80) {
        return [...this.auditLogs].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
    }
    async saveLivestream(stream) {
        this.livestreams.set(stream.streamId, { ...stream });
    }
    async getLivestream(streamId) {
        const found = this.livestreams.get(streamId);
        return found ? { ...found } : null;
    }
    async listActiveLivestreams(limit = 30) {
        return [...this.livestreams.values()]
            .filter((s) => s.status === 'LIVE')
            .sort((a, b) => b.startedAtMs - a.startedAtMs)
            .slice(0, limit);
    }
    async listLivestreamsByArtist(artistId, limit = 20) {
        return [...this.livestreams.values()]
            .filter((s) => s.artistId === artistId)
            .sort((a, b) => b.startedAtMs - a.startedAtMs)
            .slice(0, limit);
    }
    async joinLivestreamTransaction(streamId, nowMs) {
        const existing = this.livestreams.get(streamId);
        if (!existing || existing.status !== 'LIVE') {
            throw new types_1.UmeServiceError(404, 'LIVESTREAM_NOT_ACTIVE', 'Livestream is not currently live.');
        }
        const nextViewers = existing.viewerCount + 1;
        const updated = {
            ...existing,
            viewerCount: nextViewers,
            peakViewers: Math.max(existing.peakViewers, nextViewers),
            updatedAtMs: nowMs,
        };
        this.livestreams.set(streamId, updated);
        return { ...updated };
    }
}
exports.InMemoryMusicStore = InMemoryMusicStore;
class FirestoreMusicStore {
    constructor(db) {
        this.db = db;
    }
    async getRoyaltySettings() {
        const doc = await this.db.collection('royalty_settings').doc('global').get();
        if (!doc.exists)
            return { ...types_2.DefaultRoyaltySettings };
        return { ...types_2.DefaultRoyaltySettings, ...doc.data() };
    }
    async saveRoyaltySettings(settings) {
        await this.db.collection('royalty_settings').doc('global').set(settings, { merge: true });
    }
    async listGenres() {
        const snap = await this.db.collection('music_genres').get();
        if (snap.empty) {
            const defaults = defaultGenresList();
            await Promise.all(defaults.map((g) => this.saveGenre(g)));
            return defaults;
        }
        return snap.docs.map((d) => d.data()).sort((a, b) => a.name.localeCompare(b.name));
    }
    async saveGenre(genre) {
        await this.db.collection('music_genres').doc(genre.genreId).set(genre, { merge: true });
    }
    async saveArtistApplication(app) {
        await this.db.collection('artist_applications').doc(app.applicationId).set(app, { merge: true });
    }
    async getLatestApplicationForUser(userId) {
        const snap = await this.db
            .collection('artist_applications')
            .where('userId', '==', userId)
            .orderBy('createdAtMs', 'desc')
            .limit(1)
            .get();
        return snap.empty ? null : snap.docs[0].data();
    }
    async getArtistApplication(applicationId) {
        const doc = await this.db.collection('artist_applications').doc(applicationId).get();
        return doc.exists ? doc.data() : null;
    }
    async listArtistApplications(limit = 50) {
        const snap = await this.db
            .collection('artist_applications')
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async getArtistProfile(artistId) {
        const doc = await this.db.collection('artist_profiles').doc(artistId).get();
        return doc.exists ? doc.data() : null;
    }
    async saveArtistProfile(profile) {
        await this.db.collection('artist_profiles').doc(profile.artistId).set(profile, { merge: true });
    }
    async listArtistProfiles(limit = 50) {
        const snap = await this.db
            .collection('artist_profiles')
            .where('status', '==', 'APPROVED')
            .limit(limit)
            .get();
        return snap.docs
            .map((d) => d.data())
            .sort((a, b) => b.followersCount - a.followersCount || b.totalValidStreams - a.totalValidStreams);
    }
    async getOrCreateArtistWallet(artistId) {
        const ref = this.db.collection('artist_wallets').doc(artistId);
        const snap = await ref.get();
        if (snap.exists)
            return snap.data();
        const created = makeDefaultArtistWallet(artistId);
        await ref.set(created);
        return created;
    }
    async listArtistEarnings(artistId, limit = 60) {
        const snap = await this.db
            .collection('artist_earnings')
            .where('artistId', '==', artistId)
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async saveAlbum(album) {
        await this.db.collection('music_albums').doc(album.albumId).set(album, { merge: true });
    }
    async getAlbum(albumId) {
        const doc = await this.db.collection('music_albums').doc(albumId).get();
        return doc.exists ? doc.data() : null;
    }
    async listAlbumsByArtist(artistId) {
        const snap = await this.db
            .collection('music_albums')
            .where('artistId', '==', artistId)
            .orderBy('updatedAtMs', 'desc')
            .get();
        return snap.docs.map((d) => d.data());
    }
    async listApprovedAlbums(limit = 40) {
        const snap = await this.db
            .collection('music_albums')
            .where('moderationStatus', '==', 'APPROVED')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data()).sort((a, b) => b.updatedAtMs - a.updatedAtMs);
    }
    async saveTrack(track) {
        await this.db.collection('music_tracks').doc(track.trackId).set(track, { merge: true });
    }
    async getTrack(trackId) {
        const doc = await this.db.collection('music_tracks').doc(trackId).get();
        return doc.exists ? doc.data() : null;
    }
    async findTrackBySha256(artistId, sha256) {
        const snap = await this.db
            .collection('music_tracks')
            .where('artistId', '==', artistId)
            .where('audioSha256', '==', sha256)
            .limit(3)
            .get();
        const match = snap.docs.map((d) => d.data()).find((t) => t.moderationStatus !== 'REMOVED');
        return match ?? null;
    }
    async listTracksByArtist(artistId) {
        const snap = await this.db
            .collection('music_tracks')
            .where('artistId', '==', artistId)
            .orderBy('createdAtMs', 'desc')
            .get();
        return snap.docs.map((d) => d.data());
    }
    async listPublicTracks(limit = 60) {
        const snap = await this.db
            .collection('music_tracks')
            .where('moderationStatus', '==', 'APPROVED')
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs
            .map((d) => d.data())
            .filter((t) => t.processingStatus === 'READY');
    }
    async listAllTracks(limit = 80) {
        const snap = await this.db
            .collection('music_tracks')
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async deleteTrackRecord(trackId) {
        await Promise.all([
            this.db.collection('music_tracks').doc(trackId).delete(),
            this.db.collection('music_media_blobs').doc(trackId).delete(),
        ]);
    }
    async saveTrackMedia(blob) {
        await this.db.collection('music_media_blobs').doc(blob.trackId).set(blob, { merge: true });
    }
    async getTrackMedia(trackId) {
        const doc = await this.db.collection('music_media_blobs').doc(trackId).get();
        return doc.exists ? doc.data() : null;
    }
    async toggleFollowTransaction(followerUid, artistId, nowMs) {
        const followRef = this.db.collection('user_follows').doc(`${followerUid}_${artistId}`);
        const artistRef = this.db.collection('artist_profiles').doc(artistId);
        return this.db.runTransaction(async (tx) => {
            const artistSnap = await tx.get(artistRef);
            if (!artistSnap.exists)
                throw new types_1.UmeServiceError(404, 'ARTIST_NOT_FOUND', 'Artist not found.');
            const artist = artistSnap.data();
            const followSnap = await tx.get(followRef);
            if (followSnap.exists) {
                tx.delete(followRef);
                const nextCount = Math.max(0, (artist.followersCount ?? 0) - 1);
                tx.update(artistRef, { followersCount: nextCount, updatedAtMs: nowMs });
                return { following: false, followersCount: nextCount };
            }
            tx.set(followRef, { followId: `${followerUid}_${artistId}`, followerUid, artistId, createdAtMs: nowMs });
            const nextCount = (artist.followersCount ?? 0) + 1;
            tx.update(artistRef, { followersCount: nextCount, updatedAtMs: nowMs });
            return { following: true, followersCount: nextCount };
        });
    }
    async isFollowing(followerUid, artistId) {
        const doc = await this.db.collection('user_follows').doc(`${followerUid}_${artistId}`).get();
        return doc.exists;
    }
    async listFollowedArtistIds(followerUid) {
        const snap = await this.db.collection('user_follows').where('followerUid', '==', followerUid).get();
        return snap.docs.map((d) => String(d.data().artistId || '')).filter(Boolean);
    }
    async listFollowersForArtist(artistId, limit = 60) {
        const snap = await this.db.collection('user_follows').where('artistId', '==', artistId).limit(limit).get();
        return snap.docs
            .map((d) => ({
            followerUid: String(d.data().followerUid || ''),
            createdAtMs: Number(d.data().createdAtMs || 0),
        }))
            .sort((a, b) => b.createdAtMs - a.createdAtMs);
    }
    async toggleLikeTransaction(userId, trackId, nowMs) {
        const likeRef = this.db.collection('music_track_likes').doc(`${userId}_${trackId}`);
        const trackRef = this.db.collection('music_tracks').doc(trackId);
        return this.db.runTransaction(async (tx) => {
            const trackSnap = await tx.get(trackRef);
            if (!trackSnap.exists)
                throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
            const track = trackSnap.data();
            const likeSnap = await tx.get(likeRef);
            if (likeSnap.exists) {
                tx.delete(likeRef);
                const nextCount = Math.max(0, (track.likesCount ?? 0) - 1);
                tx.update(trackRef, { likesCount: nextCount, updatedAtMs: nowMs });
                return { liked: false, likesCount: nextCount };
            }
            tx.set(likeRef, { likeId: `${userId}_${trackId}`, userId, trackId, createdAtMs: nowMs });
            const nextCount = (track.likesCount ?? 0) + 1;
            tx.update(trackRef, { likesCount: nextCount, updatedAtMs: nowMs });
            return { liked: true, likesCount: nextCount };
        });
    }
    async listLikedTrackIds(userId) {
        const snap = await this.db.collection('music_track_likes').where('userId', '==', userId).get();
        return snap.docs.map((d) => String(d.data().trackId || '')).filter(Boolean);
    }
    async savePlaylist(playlist) {
        await this.db.collection('playlists').doc(playlist.playlistId).set(playlist, { merge: true });
    }
    async getPlaylist(playlistId) {
        const doc = await this.db.collection('playlists').doc(playlistId).get();
        return doc.exists ? doc.data() : null;
    }
    async listPlaylistsForUser(userId) {
        const snap = await this.db
            .collection('playlists')
            .where('userId', '==', userId)
            .orderBy('updatedAtMs', 'desc')
            .get();
        return snap.docs.map((d) => d.data());
    }
    async deletePlaylist(playlistId) {
        await this.db.collection('playlists').doc(playlistId).delete();
    }
    async recordListeningHistory(entry) {
        await this.db.collection('listening_history').doc(entry.historyId).set(entry, { merge: true });
    }
    async listListeningHistory(userId, limit = 40) {
        const snap = await this.db
            .collection('listening_history')
            .where('userId', '==', userId)
            .orderBy('playedAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async recordStreamTransaction(params) {
        const trackRef = this.db.collection('music_tracks').doc(params.event.trackId);
        const recentSnap = await this.db
            .collection('stream_events')
            .where('userId', '==', params.event.userId)
            .where('trackId', '==', params.event.trackId)
            .where('createdAtMs', '>=', Math.min(params.startOfDayMs, params.event.createdAtMs - params.dedupeWindowMs))
            .get();
        const prior = recentSnap.docs.map((d) => d.data());
        return this.db.runTransaction(async (tx) => {
            const trackSnap = await tx.get(trackRef);
            if (!trackSnap.exists)
                throw new types_1.UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
            const track = trackSnap.data();
            const artistRef = this.db.collection('artist_profiles').doc(track.artistId);
            const artistSnap = await tx.get(artistRef);
            if (prior.some((p) => p.sessionId === params.event.sessionId)) {
                return { accepted: false, reason: 'Duplicate stream session ignored.', validStreamsCount: track.validStreamsCount };
            }
            const cutoff = params.event.createdAtMs - params.dedupeWindowMs;
            const hasRecentValid = prior.some((p) => p.isValid && p.createdAtMs >= cutoff);
            const todayValid = prior.filter((p) => p.isValid && p.createdAtMs >= params.startOfDayMs).length;
            let isValid = params.event.isValid;
            let fraudReason = params.event.fraudReason;
            if (isValid && hasRecentValid) {
                isValid = false;
                fraudReason = 'REPEATED_WITHIN_COOLDOWN';
            }
            else if (isValid && todayValid >= params.maxDailyPerTrack) {
                isValid = false;
                fraudReason = 'DAILY_USER_TRACK_CAP_EXCEEDED';
            }
            const eventRef = this.db.collection('stream_events').doc(params.event.eventId);
            tx.set(eventRef, { ...params.event, isValid, fraudReason });
            if (isValid) {
                const nextStreams = (track.validStreamsCount ?? 0) + 1;
                tx.update(trackRef, { validStreamsCount: nextStreams, updatedAtMs: params.event.createdAtMs });
                if (artistSnap.exists) {
                    const ap = artistSnap.data();
                    tx.update(artistRef, {
                        totalValidStreams: (ap.totalValidStreams ?? 0) + 1,
                        updatedAtMs: params.event.createdAtMs,
                    });
                }
                return { accepted: true, reason: 'Valid stream recorded.', validStreamsCount: nextStreams };
            }
            tx.update(trackRef, {
                flaggedFraudStreamsCount: (track.flaggedFraudStreamsCount ?? 0) + 1,
                updatedAtMs: params.event.createdAtMs,
            });
            return {
                accepted: false,
                reason: `Stream filtered (${fraudReason || 'BELOW_MIN_DURATION'}).`,
                validStreamsCount: track.validStreamsCount,
            };
        });
    }
    async getEntitlement(userId, targetType, targetId) {
        const doc = await this.db.collection('music_entitlements').doc(`${userId}_${targetType}_${targetId}`).get();
        return doc.exists ? doc.data() : null;
    }
    async listEntitlementsForUser(userId) {
        const snap = await this.db
            .collection('music_entitlements')
            .where('userId', '==', userId)
            .where('active', '==', true)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async grantDownloadEntitlementTransaction(params) {
        const entRef = this.db.collection('music_entitlements').doc(params.entitlement.entitlementId);
        const dlRef = this.db.collection('download_events').doc(params.downloadEvent.downloadId);
        const trackRef = this.db.collection('music_tracks').doc(params.downloadEvent.trackId);
        await this.db.runTransaction(async (tx) => {
            const dlSnap = await tx.get(dlRef);
            const trackSnap = await tx.get(trackRef);
            const track = trackSnap.exists ? trackSnap.data() : null;
            const artistRef = track ? this.db.collection('artist_profiles').doc(track.artistId) : null;
            const artistSnap = artistRef ? await tx.get(artistRef) : null;
            tx.set(entRef, params.entitlement, { merge: true });
            if (!dlSnap.exists) {
                tx.set(dlRef, params.downloadEvent);
                if (track) {
                    tx.update(trackRef, {
                        eligibleDownloadsCount: (track.eligibleDownloadsCount ?? 0) + 1,
                        updatedAtMs: params.downloadEvent.createdAtMs,
                    });
                }
                if (artistRef && artistSnap?.exists) {
                    const ap = artistSnap.data();
                    tx.update(artistRef, {
                        totalEligibleDownloads: (ap.totalEligibleDownloads ?? 0) + 1,
                        updatedAtMs: params.downloadEvent.createdAtMs,
                    });
                }
            }
        });
        return params;
    }
    async listDownloadsForUser(userId) {
        const snap = await this.db
            .collection('download_events')
            .where('userId', '==', userId)
            .orderBy('createdAtMs', 'desc')
            .limit(50)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async listUnallocatedAdEligibleDownloads() {
        const snap = await this.db
            .collection('download_events')
            .where('adPoolEligible', '==', true)
            .where('adPoolAllocated', '==', false)
            .limit(500)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async getPurchaseByTokenHash(tokenHash) {
        const snap = await this.db
            .collection('music_purchase_transactions')
            .where('purchaseTokenHash', '==', tokenHash)
            .limit(1)
            .get();
        return snap.empty ? null : snap.docs[0].data();
    }
    async getPurchaseById(purchaseTxId) {
        const doc = await this.db.collection('music_purchase_transactions').doc(purchaseTxId).get();
        return doc.exists ? doc.data() : null;
    }
    async listPurchasesForUser(userId) {
        const snap = await this.db
            .collection('music_purchase_transactions')
            .where('userId', '==', userId)
            .orderBy('createdAtMs', 'desc')
            .limit(40)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async listAllPurchases(limit = 60) {
        const snap = await this.db
            .collection('music_purchase_transactions')
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async recordPaidPurchaseTransaction(params) {
        const dup = await this.getPurchaseByTokenHash(params.purchase.purchaseTokenHash);
        if (dup)
            throw new types_1.UmeServiceError(409, 'DUPLICATE_PURCHASE', 'This Play purchase token was already verified.');
        const purchaseRef = this.db.collection('music_purchase_transactions').doc(params.purchase.purchaseTxId);
        const walletRef = this.db.collection('artist_wallets').doc(params.purchase.artistId);
        const earningRef = this.db.collection('artist_earnings').doc(params.earning.entryId);
        const entRef = this.db.collection('music_entitlements').doc(params.entitlement.entitlementId);
        const dlRef = this.db.collection('download_events').doc(params.downloadEvent.downloadId);
        const trackRef = this.db.collection('music_tracks').doc(params.purchase.targetId);
        const artistRef = this.db.collection('artist_profiles').doc(params.purchase.artistId);
        await this.db.runTransaction(async (tx) => {
            const walletSnap = await tx.get(walletRef);
            const trackSnap = await tx.get(trackRef);
            const artistSnap = await tx.get(artistRef);
            const wallet = walletSnap.exists
                ? walletSnap.data()
                : makeDefaultArtistWallet(params.purchase.artistId, params.purchase.createdAtMs);
            if (params.earning.status === 'AVAILABLE') {
                wallet.availableBalanceUsd = (0, store_1.roundCurrency)(wallet.availableBalanceUsd + params.earning.netArtistAmountUsd);
            }
            else {
                wallet.pendingEarningsUsd = (0, store_1.roundCurrency)(wallet.pendingEarningsUsd + params.earning.netArtistAmountUsd);
            }
            wallet.totalPaidDownloadUsd = (0, store_1.roundCurrency)(wallet.totalPaidDownloadUsd + params.earning.netArtistAmountUsd);
            wallet.updatedAtMs = params.purchase.createdAtMs;
            tx.set(purchaseRef, params.purchase);
            tx.set(earningRef, params.earning);
            tx.set(walletRef, wallet);
            tx.set(entRef, params.entitlement, { merge: true });
            tx.set(dlRef, params.downloadEvent);
            if (trackSnap.exists) {
                const t = trackSnap.data();
                tx.update(trackRef, {
                    paidPurchasesCount: (t.paidPurchasesCount ?? 0) + 1,
                    eligibleDownloadsCount: (t.eligibleDownloadsCount ?? 0) + 1,
                    updatedAtMs: params.purchase.createdAtMs,
                });
            }
            if (artistSnap.exists) {
                const a = artistSnap.data();
                tx.update(artistRef, {
                    totalEligibleDownloads: (a.totalEligibleDownloads ?? 0) + 1,
                    updatedAtMs: params.purchase.createdAtMs,
                });
            }
        });
        return params.purchase;
    }
    async reversePurchaseTransaction(params) {
        const purchaseRef = this.db.collection('music_purchase_transactions').doc(params.purchaseTxId);
        return this.db.runTransaction(async (tx) => {
            const pSnap = await tx.get(purchaseRef);
            if (!pSnap.exists)
                throw new types_1.UmeServiceError(404, 'PURCHASE_NOT_FOUND', 'Purchase transaction not found.');
            const existing = pSnap.data();
            if (existing.verificationStatus === 'REFUNDED' || existing.verificationStatus === 'CHARGEBACK') {
                throw new types_1.UmeServiceError(409, 'ALREADY_REVERSED', 'Purchase already refunded or chargeback reversed.');
            }
            const walletRef = this.db.collection('artist_wallets').doc(existing.artistId);
            const entRef = this.db
                .collection('music_entitlements')
                .doc(`${existing.userId}_${existing.targetType}_${existing.targetId}`);
            const walletSnap = await tx.get(walletRef);
            const entSnap = await tx.get(entRef);
            const wallet = walletSnap.exists
                ? walletSnap.data()
                : makeDefaultArtistWallet(existing.artistId, params.nowMs);
            const revUsd = existing.artistNetUsd;
            if (wallet.availableBalanceUsd >= revUsd) {
                wallet.availableBalanceUsd = (0, store_1.roundCurrency)(wallet.availableBalanceUsd - revUsd);
            }
            else {
                const rem = (0, store_1.roundCurrency)(revUsd - wallet.availableBalanceUsd);
                wallet.availableBalanceUsd = 0;
                wallet.pendingEarningsUsd = (0, store_1.roundCurrency)(Math.max(0, wallet.pendingEarningsUsd - rem));
            }
            wallet.totalPaidDownloadUsd = (0, store_1.roundCurrency)(Math.max(0, wallet.totalPaidDownloadUsd - revUsd));
            wallet.updatedAtMs = params.nowMs;
            const updated = {
                ...existing,
                verificationStatus: params.newStatus,
                updatedAtMs: params.nowMs,
            };
            tx.set(purchaseRef, updated, { merge: true });
            tx.set(walletRef, wallet);
            if (entSnap.exists) {
                tx.update(entRef, { active: false, revokedAtMs: params.nowMs });
            }
            const revEntry = {
                entryId: `rev_${crypto.randomUUID()}`,
                artistId: existing.artistId,
                trackId: existing.targetId,
                source: params.newStatus === 'CHARGEBACK' ? 'CHARGEBACK_REVERSAL' : 'REFUND_REVERSAL',
                grossAmountUsd: -existing.grossAmountUsd,
                feeAndTaxUsd: -(existing.platformFeeUsd + existing.taxWithheldUsd),
                artistSharePct: existing.artistSharePct,
                netArtistAmountUsd: -revUsd,
                status: 'REVERSED',
                referenceId: existing.purchaseTxId,
                statementNote: `${params.newStatus}: ${params.reason}`,
                createdAtMs: params.nowMs,
            };
            tx.set(this.db.collection('artist_earnings').doc(revEntry.entryId), revEntry);
            return updated;
        });
    }
    async allocateAdRevenuePoolTransaction(params) {
        await this.db.runTransaction(async (tx) => {
            const distRef = this.db.collection('ad_revenue_pools').doc(params.distribution.poolId);
            const artistWallets = new Map();
            for (const item of params.allocations) {
                if (!artistWallets.has(item.artistId)) {
                    const wSnap = await tx.get(this.db.collection('artist_wallets').doc(item.artistId));
                    artistWallets.set(item.artistId, wSnap.exists ? wSnap.data() : makeDefaultArtistWallet(item.artistId, params.distribution.createdAtMs));
                }
            }
            tx.set(distRef, params.distribution);
            for (const item of params.allocations) {
                const wallet = artistWallets.get(item.artistId);
                wallet.availableBalanceUsd = (0, store_1.roundCurrency)(wallet.availableBalanceUsd + item.earning.netArtistAmountUsd);
                wallet.totalAdRevenueUsd = (0, store_1.roundCurrency)(wallet.totalAdRevenueUsd + item.earning.netArtistAmountUsd);
                wallet.updatedAtMs = params.distribution.createdAtMs;
                tx.set(this.db.collection('artist_earnings').doc(item.earning.entryId), item.earning);
                for (const dId of item.downloadIds) {
                    tx.update(this.db.collection('download_events').doc(dId), {
                        adPoolAllocated: true,
                        adPoolId: params.distribution.poolId,
                    });
                }
            }
            for (const [artistId, w] of artistWallets.entries()) {
                tx.set(this.db.collection('artist_wallets').doc(artistId), w);
            }
        });
        return params.distribution;
    }
    async listAdRevenuePools(limit = 30) {
        const snap = await this.db
            .collection('ad_revenue_pools')
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async savePayoutAccount(account) {
        await this.db.collection('payout_accounts').doc(account.accountId).set(account, { merge: true });
    }
    async getPayoutAccount(accountId) {
        const doc = await this.db.collection('payout_accounts').doc(accountId).get();
        return doc.exists ? doc.data() : null;
    }
    async listPayoutAccounts(artistId) {
        const snap = await this.db.collection('payout_accounts').where('artistId', '==', artistId).get();
        return snap.docs.map((d) => d.data());
    }
    async createWithdrawalTransaction(req) {
        const existingSnap = await this.db
            .collection('withdrawal_requests')
            .where('artistId', '==', req.artistId)
            .where('idempotencyKey', '==', req.idempotencyKey)
            .limit(1)
            .get();
        if (!existingSnap.empty) {
            const existing = existingSnap.docs[0].data();
            const wallet = await this.getOrCreateArtistWallet(req.artistId);
            return { withdrawal: existing, wallet };
        }
        const walletRef = this.db.collection('artist_wallets').doc(req.artistId);
        const reqRef = this.db.collection('withdrawal_requests').doc(req.withdrawalId);
        return this.db.runTransaction(async (tx) => {
            const wSnap = await tx.get(walletRef);
            const wallet = wSnap.exists
                ? wSnap.data()
                : makeDefaultArtistWallet(req.artistId, req.createdAtMs);
            if (wallet.availableBalanceUsd < req.amountUsd) {
                throw new types_1.UmeServiceError(400, 'INSUFFICIENT_BALANCE', 'Requested withdrawal exceeds available artist balance.');
            }
            wallet.availableBalanceUsd = (0, store_1.roundCurrency)(wallet.availableBalanceUsd - req.amountUsd);
            wallet.updatedAtMs = req.createdAtMs;
            tx.set(walletRef, wallet);
            tx.set(reqRef, req);
            const debitEntry = {
                entryId: `wdb_${crypto.randomUUID()}`,
                artistId: req.artistId,
                trackId: '',
                source: 'WITHDRAWAL_DEBIT',
                grossAmountUsd: req.amountUsd,
                feeAndTaxUsd: 0,
                artistSharePct: 100,
                netArtistAmountUsd: -req.amountUsd,
                status: 'PENDING',
                referenceId: req.withdrawalId,
                statementNote: `Withdrawal requested via ${req.providerId}`,
                createdAtMs: req.createdAtMs,
            };
            tx.set(this.db.collection('artist_earnings').doc(debitEntry.entryId), debitEntry);
            return { withdrawal: req, wallet };
        });
    }
    async getWithdrawal(withdrawalId) {
        const doc = await this.db.collection('withdrawal_requests').doc(withdrawalId).get();
        return doc.exists ? doc.data() : null;
    }
    async listWithdrawalsForArtist(artistId) {
        const snap = await this.db
            .collection('withdrawal_requests')
            .where('artistId', '==', artistId)
            .orderBy('createdAtMs', 'desc')
            .get();
        return snap.docs.map((d) => d.data());
    }
    async listAllWithdrawals(limit = 60) {
        const snap = await this.db
            .collection('withdrawal_requests')
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async updateWithdrawalStatusTransaction(params) {
        const reqRef = this.db.collection('withdrawal_requests').doc(params.withdrawalId);
        return this.db.runTransaction(async (tx) => {
            const snap = await tx.get(reqRef);
            if (!snap.exists)
                throw new types_1.UmeServiceError(404, 'WITHDRAWAL_NOT_FOUND', 'Withdrawal request not found.');
            const existing = snap.data();
            if (existing.status === 'PAID' || existing.status === 'REJECTED') {
                throw new types_1.UmeServiceError(409, 'WITHDRAWAL_FINALIZED', `Withdrawal already finalized (${existing.status}).`);
            }
            if (params.nextStatus === 'PAID' && (!params.providerConfirmed || !params.providerPayoutRef.trim())) {
                throw new types_1.UmeServiceError(400, 'PAYOUT_CONFIRMATION_REQUIRED', 'Cannot mark a withdrawal PAID without confirmed payout-provider settlement and reference ID.');
            }
            const walletRef = this.db.collection('artist_wallets').doc(existing.artistId);
            const wSnap = await tx.get(walletRef);
            const wallet = wSnap.exists
                ? wSnap.data()
                : makeDefaultArtistWallet(existing.artistId, params.nowMs);
            const updated = {
                ...existing,
                status: params.nextStatus,
                providerPayoutRef: params.providerPayoutRef || existing.providerPayoutRef,
                providerConfirmed: params.nextStatus === 'PAID' ? true : existing.providerConfirmed,
                adminNotes: params.adminNotes || existing.adminNotes,
                reviewedByUid: params.actorUid,
                updatedAtMs: params.nowMs,
                paidAtMs: params.nextStatus === 'PAID' ? params.nowMs : existing.paidAtMs,
            };
            tx.set(reqRef, updated, { merge: true });
            if (params.nextStatus === 'PAID') {
                wallet.paidEarningsUsd = (0, store_1.roundCurrency)(wallet.paidEarningsUsd + existing.amountUsd);
                wallet.updatedAtMs = params.nowMs;
                tx.set(walletRef, wallet);
            }
            else if (params.nextStatus === 'REJECTED') {
                wallet.availableBalanceUsd = (0, store_1.roundCurrency)(wallet.availableBalanceUsd + existing.amountUsd);
                wallet.updatedAtMs = params.nowMs;
                tx.set(walletRef, wallet);
                const refundEntry = {
                    entryId: `wrev_${crypto.randomUUID()}`,
                    artistId: existing.artistId,
                    trackId: '',
                    source: 'WITHDRAWAL_REVERSAL',
                    grossAmountUsd: existing.amountUsd,
                    feeAndTaxUsd: 0,
                    artistSharePct: 100,
                    netArtistAmountUsd: existing.amountUsd,
                    status: 'AVAILABLE',
                    referenceId: existing.withdrawalId,
                    statementNote: `Withdrawal rejected & refunded: ${params.adminNotes || 'See admin review'}`,
                    createdAtMs: params.nowMs,
                };
                tx.set(this.db.collection('artist_earnings').doc(refundEntry.entryId), refundEntry);
            }
            return { withdrawal: updated, wallet };
        });
    }
    async saveReport(report) {
        await this.db.collection('music_reports').doc(report.reportId).set(report, { merge: true });
    }
    async getReport(reportId) {
        const doc = await this.db.collection('music_reports').doc(reportId).get();
        return doc.exists ? doc.data() : null;
    }
    async listReports(limit = 60) {
        const snap = await this.db.collection('music_reports').orderBy('createdAtMs', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async appendAuditLog(log) {
        await this.db.collection('admin_audit_logs').doc(log.logId).set(log);
    }
    async listAuditLogs(limit = 80) {
        const snap = await this.db.collection('admin_audit_logs').orderBy('createdAtMs', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async saveLivestream(stream) {
        await this.db.collection('music_livestreams').doc(stream.streamId).set(stream, { merge: true });
    }
    async getLivestream(streamId) {
        const doc = await this.db.collection('music_livestreams').doc(streamId).get();
        return doc.exists ? doc.data() : null;
    }
    async listActiveLivestreams(limit = 30) {
        const snap = await this.db
            .collection('music_livestreams')
            .where('status', '==', 'LIVE')
            .orderBy('startedAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async listLivestreamsByArtist(artistId, limit = 20) {
        const snap = await this.db
            .collection('music_livestreams')
            .where('artistId', '==', artistId)
            .orderBy('startedAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async joinLivestreamTransaction(streamId, nowMs) {
        const ref = this.db.collection('music_livestreams').doc(streamId);
        return this.db.runTransaction(async (tx) => {
            const snap = await tx.get(ref);
            if (!snap.exists) {
                throw new types_1.UmeServiceError(404, 'LIVESTREAM_NOT_ACTIVE', 'Livestream not found.');
            }
            const existing = snap.data();
            if (existing.status !== 'LIVE') {
                throw new types_1.UmeServiceError(404, 'LIVESTREAM_NOT_ACTIVE', 'Livestream has already ended.');
            }
            const nextViewers = (existing.viewerCount ?? 0) + 1;
            const peakViewers = Math.max(existing.peakViewers ?? 0, nextViewers);
            const updated = {
                ...existing,
                viewerCount: nextViewers,
                peakViewers,
                updatedAtMs: nowMs,
            };
            tx.set(ref, updated, { merge: true });
            return updated;
        });
    }
}
exports.FirestoreMusicStore = FirestoreMusicStore;
//# sourceMappingURL=store.js.map