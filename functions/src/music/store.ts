import * as admin from 'firebase-admin';
import * as crypto from 'crypto';
import { roundCurrency } from '../monetization/store';
import { UmeServiceError } from '../monetization/types';
import {
  AdRevenuePoolDistribution,
  AdminAuditLog,
  ArtistApplication,
  ArtistEarningEntry,
  ArtistProfile,
  ArtistWallet,
  DefaultRoyaltySettings,
  DownloadEvent,
  ListeningHistoryEntry,
  MusicAlbum,
  MusicEntitlement,
  MusicGenre,
  MusicLivestream,
  MusicPlaylist,
  MusicPurchaseTransaction,
  MusicReport,
  MusicTrack,
  PayoutAccount,
  RoyaltySettings,
  StreamEvent,
  TrackUploadChunkRecord,
  WithdrawalRequest,
} from './types';

export interface MusicStore {
  getRoyaltySettings(): Promise<RoyaltySettings>;
  saveRoyaltySettings(settings: RoyaltySettings): Promise<void>;

  listGenres(): Promise<MusicGenre[]>;
  saveGenre(genre: MusicGenre): Promise<void>;

  saveArtistApplication(app: ArtistApplication): Promise<void>;
  getLatestApplicationForUser(userId: string): Promise<ArtistApplication | null>;
  getArtistApplication(applicationId: string): Promise<ArtistApplication | null>;
  listArtistApplications(limit?: number): Promise<ArtistApplication[]>;

  getArtistProfile(artistId: string): Promise<ArtistProfile | null>;
  saveArtistProfile(profile: ArtistProfile): Promise<void>;
  listArtistProfiles(limit?: number): Promise<ArtistProfile[]>;

  getOrCreateArtistWallet(artistId: string): Promise<ArtistWallet>;
  listArtistEarnings(artistId: string, limit?: number): Promise<ArtistEarningEntry[]>;

  saveAlbum(album: MusicAlbum): Promise<void>;
  getAlbum(albumId: string): Promise<MusicAlbum | null>;
  listAlbumsByArtist(artistId: string): Promise<MusicAlbum[]>;
  listApprovedAlbums(limit?: number): Promise<MusicAlbum[]>;

  saveTrack(track: MusicTrack): Promise<void>;
  getTrack(trackId: string): Promise<MusicTrack | null>;
  findTrackBySha256(artistId: string, sha256: string): Promise<MusicTrack | null>;
  listTracksByArtist(artistId: string): Promise<MusicTrack[]>;
  listPublicTracks(limit?: number): Promise<MusicTrack[]>;
  listAllTracks(limit?: number): Promise<MusicTrack[]>;
  deleteTrackRecord(trackId: string): Promise<void>;

  saveTrackMedia(blob: TrackUploadChunkRecord): Promise<void>;
  getTrackMedia(trackId: string): Promise<TrackUploadChunkRecord | null>;

  toggleFollowTransaction(followerUid: string, artistId: string, nowMs: number): Promise<{ following: boolean; followersCount: number }>;
  isFollowing(followerUid: string, artistId: string): Promise<boolean>;
  listFollowedArtistIds(followerUid: string): Promise<string[]>;
  listFollowersForArtist(artistId: string, limit?: number): Promise<Array<{ followerUid: string; createdAtMs: number }>>;

  toggleLikeTransaction(userId: string, trackId: string, nowMs: number): Promise<{ liked: boolean; likesCount: number }>;
  listLikedTrackIds(userId: string): Promise<string[]>;

  savePlaylist(playlist: MusicPlaylist): Promise<void>;
  getPlaylist(playlistId: string): Promise<MusicPlaylist | null>;
  listPlaylistsForUser(userId: string): Promise<MusicPlaylist[]>;
  deletePlaylist(playlistId: string): Promise<void>;

  recordListeningHistory(entry: ListeningHistoryEntry): Promise<void>;
  listListeningHistory(userId: string, limit?: number): Promise<ListeningHistoryEntry[]>;

  recordStreamTransaction(params: {
    event: StreamEvent;
    dedupeWindowMs: number;
    maxDailyPerTrack: number;
    startOfDayMs: number;
  }): Promise<{ accepted: boolean; reason: string; validStreamsCount: number }>;

  getEntitlement(userId: string, targetType: 'TRACK' | 'ALBUM', targetId: string): Promise<MusicEntitlement | null>;
  listEntitlementsForUser(userId: string): Promise<MusicEntitlement[]>;
  grantDownloadEntitlementTransaction(params: {
    entitlement: MusicEntitlement;
    downloadEvent: DownloadEvent;
  }): Promise<{ entitlement: MusicEntitlement; downloadEvent: DownloadEvent }>;
  listDownloadsForUser(userId: string): Promise<DownloadEvent[]>;
  listUnallocatedAdEligibleDownloads(): Promise<DownloadEvent[]>;

  getPurchaseByTokenHash(tokenHash: string): Promise<MusicPurchaseTransaction | null>;
  getPurchaseById(purchaseTxId: string): Promise<MusicPurchaseTransaction | null>;
  listPurchasesForUser(userId: string): Promise<MusicPurchaseTransaction[]>;
  listAllPurchases(limit?: number): Promise<MusicPurchaseTransaction[]>;
  recordPaidPurchaseTransaction(params: {
    purchase: MusicPurchaseTransaction;
    earning: ArtistEarningEntry;
    entitlement: MusicEntitlement;
    downloadEvent: DownloadEvent;
  }): Promise<MusicPurchaseTransaction>;
  reversePurchaseTransaction(params: {
    purchaseTxId: string;
    newStatus: 'REFUNDED' | 'CHARGEBACK' | 'FAILED';
    reason: string;
    actorUid: string;
    nowMs: number;
  }): Promise<MusicPurchaseTransaction>;

  allocateAdRevenuePoolTransaction(params: {
    distribution: AdRevenuePoolDistribution;
    allocations: Array<{
      artistId: string;
      trackId: string;
      downloadIds: string[];
      earning: ArtistEarningEntry;
    }>;
  }): Promise<AdRevenuePoolDistribution>;
  listAdRevenuePools(limit?: number): Promise<AdRevenuePoolDistribution[]>;

  savePayoutAccount(account: PayoutAccount): Promise<void>;
  getPayoutAccount(accountId: string): Promise<PayoutAccount | null>;
  listPayoutAccounts(artistId: string): Promise<PayoutAccount[]>;

  createWithdrawalTransaction(req: WithdrawalRequest): Promise<{ withdrawal: WithdrawalRequest; wallet: ArtistWallet }>;
  getWithdrawal(withdrawalId: string): Promise<WithdrawalRequest | null>;
  listWithdrawalsForArtist(artistId: string): Promise<WithdrawalRequest[]>;
  listAllWithdrawals(limit?: number): Promise<WithdrawalRequest[]>;
  updateWithdrawalStatusTransaction(params: {
    withdrawalId: string;
    nextStatus: 'PROCESSING' | 'PAID' | 'REJECTED';
    providerPayoutRef: string;
    providerConfirmed: boolean;
    adminNotes: string;
    actorUid: string;
    nowMs: number;
  }): Promise<{ withdrawal: WithdrawalRequest; wallet: ArtistWallet }>;

  saveReport(report: MusicReport): Promise<void>;
  getReport(reportId: string): Promise<MusicReport | null>;
  listReports(limit?: number): Promise<MusicReport[]>;

  appendAuditLog(log: AdminAuditLog): Promise<void>;
  listAuditLogs(limit?: number): Promise<AdminAuditLog[]>;

  saveLivestream(stream: MusicLivestream): Promise<void>;
  getLivestream(streamId: string): Promise<MusicLivestream | null>;
  listActiveLivestreams(limit?: number): Promise<MusicLivestream[]>;
  listLivestreamsByArtist(artistId: string, limit?: number): Promise<MusicLivestream[]>;
  joinLivestreamTransaction(streamId: string, nowMs: number): Promise<MusicLivestream>;
}

function defaultGenresList(nowMs = Date.now()): MusicGenre[] {
  return ['Afrobeats', 'Hip-Hop', 'Pop', 'R&B', 'Gospel', 'Electronic', 'Acoustic', 'Podcast & Spoken'].map(
    (name) => ({
      genreId: name.toLowerCase().replace(/[^a-z0-9]+/g, '_'),
      name,
      slug: name.toLowerCase().replace(/[^a-z0-9]+/g, '-'),
      active: true,
      trackCount: 0,
      updatedAtMs: nowMs,
    })
  );
}

function makeDefaultArtistWallet(artistId: string, nowMs = Date.now()): ArtistWallet {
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

export class InMemoryMusicStore implements MusicStore {
  private settings: RoyaltySettings = { ...DefaultRoyaltySettings };
  private genres = new Map<string, MusicGenre>();
  private applications = new Map<string, ArtistApplication>();
  private artists = new Map<string, ArtistProfile>();
  private wallets = new Map<string, ArtistWallet>();
  private earnings = new Map<string, ArtistEarningEntry>();
  private albums = new Map<string, MusicAlbum>();
  private tracks = new Map<string, MusicTrack>();
  private media = new Map<string, TrackUploadChunkRecord>();
  private follows = new Map<string, { followerUid: string; artistId: string; createdAtMs: number }>();
  private likes = new Map<string, { userId: string; trackId: string; createdAtMs: number }>();
  private playlists = new Map<string, MusicPlaylist>();
  private history = new Map<string, ListeningHistoryEntry>();
  private streams: StreamEvent[] = [];
  private entitlements = new Map<string, MusicEntitlement>();
  private downloads = new Map<string, DownloadEvent>();
  private purchases = new Map<string, MusicPurchaseTransaction>();
  private pools = new Map<string, AdRevenuePoolDistribution>();
  private payoutAccounts = new Map<string, PayoutAccount>();
  private withdrawals = new Map<string, WithdrawalRequest>();
  private reports = new Map<string, MusicReport>();
  private auditLogs: AdminAuditLog[] = [];
  private livestreams = new Map<string, MusicLivestream>();

  constructor() {
    for (const g of defaultGenresList()) {
      this.genres.set(g.genreId, g);
    }
  }

  async getRoyaltySettings(): Promise<RoyaltySettings> {
    return { ...this.settings };
  }
  async saveRoyaltySettings(settings: RoyaltySettings): Promise<void> {
    this.settings = { ...settings };
  }

  async listGenres(): Promise<MusicGenre[]> {
    return [...this.genres.values()].sort((a, b) => a.name.localeCompare(b.name));
  }
  async saveGenre(genre: MusicGenre): Promise<void> {
    this.genres.set(genre.genreId, { ...genre });
  }

  async saveArtistApplication(app: ArtistApplication): Promise<void> {
    this.applications.set(app.applicationId, { ...app });
  }
  async getLatestApplicationForUser(userId: string): Promise<ArtistApplication | null> {
    const matches = [...this.applications.values()]
      .filter((a) => a.userId === userId)
      .sort((a, b) => b.createdAtMs - a.createdAtMs);
    return matches[0] ? { ...matches[0] } : null;
  }
  async getArtistApplication(applicationId: string): Promise<ArtistApplication | null> {
    const found = this.applications.get(applicationId);
    return found ? { ...found } : null;
  }
  async listArtistApplications(limit = 50): Promise<ArtistApplication[]> {
    return [...this.applications.values()].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
  }

  async getArtistProfile(artistId: string): Promise<ArtistProfile | null> {
    const found = this.artists.get(artistId);
    return found ? { ...found } : null;
  }
  async saveArtistProfile(profile: ArtistProfile): Promise<void> {
    this.artists.set(profile.artistId, { ...profile });
  }
  async listArtistProfiles(limit = 50): Promise<ArtistProfile[]> {
    return [...this.artists.values()]
      .filter((a) => a.status === 'APPROVED')
      .sort((a, b) => b.followersCount - a.followersCount || b.totalValidStreams - a.totalValidStreams)
      .slice(0, limit);
  }

  async getOrCreateArtistWallet(artistId: string): Promise<ArtistWallet> {
    const existing = this.wallets.get(artistId);
    if (existing) return { ...existing };
    const created = makeDefaultArtistWallet(artistId);
    this.wallets.set(artistId, created);
    return { ...created };
  }

  async listArtistEarnings(artistId: string, limit = 60): Promise<ArtistEarningEntry[]> {
    return [...this.earnings.values()]
      .filter((e) => e.artistId === artistId)
      .sort((a, b) => b.createdAtMs - a.createdAtMs)
      .slice(0, limit);
  }

  async saveAlbum(album: MusicAlbum): Promise<void> {
    this.albums.set(album.albumId, { ...album });
  }
  async getAlbum(albumId: string): Promise<MusicAlbum | null> {
    const found = this.albums.get(albumId);
    return found ? { ...found } : null;
  }
  async listAlbumsByArtist(artistId: string): Promise<MusicAlbum[]> {
    return [...this.albums.values()]
      .filter((a) => a.artistId === artistId)
      .sort((a, b) => b.updatedAtMs - a.updatedAtMs);
  }
  async listApprovedAlbums(limit = 40): Promise<MusicAlbum[]> {
    return [...this.albums.values()]
      .filter((a) => a.moderationStatus === 'APPROVED')
      .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
      .slice(0, limit);
  }

  async saveTrack(track: MusicTrack): Promise<void> {
    this.tracks.set(track.trackId, { ...track });
  }
  async getTrack(trackId: string): Promise<MusicTrack | null> {
    const found = this.tracks.get(trackId);
    return found ? { ...found } : null;
  }
  async findTrackBySha256(artistId: string, sha256: string): Promise<MusicTrack | null> {
    const found = [...this.tracks.values()].find(
      (t) => t.artistId === artistId && t.audioSha256 === sha256 && t.moderationStatus !== 'REMOVED'
    );
    return found ? { ...found } : null;
  }
  async listTracksByArtist(artistId: string): Promise<MusicTrack[]> {
    return [...this.tracks.values()]
      .filter((t) => t.artistId === artistId)
      .sort((a, b) => b.createdAtMs - a.createdAtMs);
  }
  async listPublicTracks(limit = 60): Promise<MusicTrack[]> {
    return [...this.tracks.values()]
      .filter((t) => t.processingStatus === 'READY' && t.moderationStatus === 'APPROVED')
      .sort((a, b) => b.createdAtMs - a.createdAtMs)
      .slice(0, limit);
  }
  async listAllTracks(limit = 80): Promise<MusicTrack[]> {
    return [...this.tracks.values()].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
  }
  async deleteTrackRecord(trackId: string): Promise<void> {
    this.tracks.delete(trackId);
    this.media.delete(trackId);
  }

  async saveTrackMedia(blob: TrackUploadChunkRecord): Promise<void> {
    this.media.set(blob.trackId, { ...blob });
  }
  async getTrackMedia(trackId: string): Promise<TrackUploadChunkRecord | null> {
    return this.media.get(trackId) ?? null;
  }

  async toggleFollowTransaction(followerUid: string, artistId: string, nowMs: number) {
    const id = `${followerUid}_${artistId}`;
    const artist = this.artists.get(artistId);
    if (!artist) throw new UmeServiceError(404, 'ARTIST_NOT_FOUND', 'Artist not found.');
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
  async isFollowing(followerUid: string, artistId: string): Promise<boolean> {
    return this.follows.has(`${followerUid}_${artistId}`);
  }
  async listFollowedArtistIds(followerUid: string): Promise<string[]> {
    return [...this.follows.values()].filter((f) => f.followerUid === followerUid).map((f) => f.artistId);
  }
  async listFollowersForArtist(artistId: string, limit = 60) {
    return [...this.follows.values()]
      .filter((f) => f.artistId === artistId)
      .sort((a, b) => b.createdAtMs - a.createdAtMs)
      .slice(0, limit)
      .map((f) => ({ followerUid: f.followerUid, createdAtMs: f.createdAtMs }));
  }

  async toggleLikeTransaction(userId: string, trackId: string, nowMs: number) {
    const id = `${userId}_${trackId}`;
    const track = this.tracks.get(trackId);
    if (!track) throw new UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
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
  async listLikedTrackIds(userId: string): Promise<string[]> {
    return [...this.likes.values()].filter((l) => l.userId === userId).map((l) => l.trackId);
  }

  async savePlaylist(playlist: MusicPlaylist): Promise<void> {
    this.playlists.set(playlist.playlistId, { ...playlist });
  }
  async getPlaylist(playlistId: string): Promise<MusicPlaylist | null> {
    const found = this.playlists.get(playlistId);
    return found ? { ...found } : null;
  }
  async listPlaylistsForUser(userId: string): Promise<MusicPlaylist[]> {
    return [...this.playlists.values()]
      .filter((p) => p.userId === userId)
      .sort((a, b) => b.updatedAtMs - a.updatedAtMs);
  }
  async deletePlaylist(playlistId: string): Promise<void> {
    this.playlists.delete(playlistId);
  }

  async recordListeningHistory(entry: ListeningHistoryEntry): Promise<void> {
    this.history.set(entry.historyId, { ...entry });
  }
  async listListeningHistory(userId: string, limit = 40): Promise<ListeningHistoryEntry[]> {
    return [...this.history.values()]
      .filter((h) => h.userId === userId)
      .sort((a, b) => b.playedAtMs - a.playedAtMs)
      .slice(0, limit);
  }

  async recordStreamTransaction(params: {
    event: StreamEvent;
    dedupeWindowMs: number;
    maxDailyPerTrack: number;
    startOfDayMs: number;
  }): Promise<{ accepted: boolean; reason: string; validStreamsCount: number }> {
    const track = this.tracks.get(params.event.trackId);
    if (!track) throw new UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');

    const dupSession = this.streams.some(
      (s) => s.userId === params.event.userId && s.sessionId === params.event.sessionId
    );
    if (dupSession) {
      return { accepted: false, reason: 'Duplicate stream session ignored.', validStreamsCount: track.validStreamsCount };
    }

    const cutoff = params.event.createdAtMs - params.dedupeWindowMs;
    const recentDup = this.streams.some(
      (s) =>
        s.userId === params.event.userId &&
        s.trackId === params.event.trackId &&
        s.isValid &&
        s.createdAtMs >= cutoff
    );
    const todayValidCount = this.streams.filter(
      (s) =>
        s.userId === params.event.userId &&
        s.trackId === params.event.trackId &&
        s.isValid &&
        s.createdAtMs >= params.startOfDayMs
    ).length;

    let isValid = params.event.isValid;
    let fraudReason = params.event.fraudReason;
    if (isValid && recentDup) {
      isValid = false;
      fraudReason = 'REPEATED_WITHIN_COOLDOWN';
    } else if (isValid && todayValidCount >= params.maxDailyPerTrack) {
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

  async getEntitlement(userId: string, targetType: 'TRACK' | 'ALBUM', targetId: string): Promise<MusicEntitlement | null> {
    const found = this.entitlements.get(`${userId}_${targetType}_${targetId}`);
    return found ? { ...found } : null;
  }
  async listEntitlementsForUser(userId: string): Promise<MusicEntitlement[]> {
    return [...this.entitlements.values()].filter((e) => e.userId === userId && e.active);
  }
  async grantDownloadEntitlementTransaction(params: {
    entitlement: MusicEntitlement;
    downloadEvent: DownloadEvent;
  }) {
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
  async listDownloadsForUser(userId: string): Promise<DownloadEvent[]> {
    return [...this.downloads.values()].filter((d) => d.userId === userId).sort((a, b) => b.createdAtMs - a.createdAtMs);
  }
  async listUnallocatedAdEligibleDownloads(): Promise<DownloadEvent[]> {
    return [...this.downloads.values()].filter((d) => d.adPoolEligible && !d.adPoolAllocated);
  }

  async getPurchaseByTokenHash(tokenHash: string): Promise<MusicPurchaseTransaction | null> {
    const found = [...this.purchases.values()].find((p) => p.purchaseTokenHash === tokenHash);
    return found ? { ...found } : null;
  }
  async getPurchaseById(purchaseTxId: string): Promise<MusicPurchaseTransaction | null> {
    const found = this.purchases.get(purchaseTxId);
    return found ? { ...found } : null;
  }
  async listPurchasesForUser(userId: string): Promise<MusicPurchaseTransaction[]> {
    return [...this.purchases.values()].filter((p) => p.userId === userId).sort((a, b) => b.createdAtMs - a.createdAtMs);
  }
  async listAllPurchases(limit = 60): Promise<MusicPurchaseTransaction[]> {
    return [...this.purchases.values()].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
  }

  async recordPaidPurchaseTransaction(params: {
    purchase: MusicPurchaseTransaction;
    earning: ArtistEarningEntry;
    entitlement: MusicEntitlement;
    downloadEvent: DownloadEvent;
  }): Promise<MusicPurchaseTransaction> {
    const existing = await this.getPurchaseByTokenHash(params.purchase.purchaseTokenHash);
    if (existing) {
      throw new UmeServiceError(409, 'DUPLICATE_PURCHASE', 'This Play purchase token was already verified.');
    }
    this.purchases.set(params.purchase.purchaseTxId, { ...params.purchase });
    this.entitlements.set(params.entitlement.entitlementId, { ...params.entitlement });
    this.downloads.set(params.downloadEvent.downloadId, { ...params.downloadEvent });
    this.earnings.set(params.earning.entryId, { ...params.earning });

    const wallet = await this.getOrCreateArtistWallet(params.purchase.artistId);
    if (params.earning.status === 'AVAILABLE') {
      wallet.availableBalanceUsd = roundCurrency(wallet.availableBalanceUsd + params.earning.netArtistAmountUsd);
    } else {
      wallet.pendingEarningsUsd = roundCurrency(wallet.pendingEarningsUsd + params.earning.netArtistAmountUsd);
    }
    wallet.totalPaidDownloadUsd = roundCurrency(wallet.totalPaidDownloadUsd + params.earning.netArtistAmountUsd);
    wallet.updatedAtMs = params.purchase.createdAtMs;
    this.wallets.set(wallet.artistId, wallet);

    const track = this.tracks.get(params.purchase.targetId);
    if (track) {
      track.paidPurchasesCount += 1;
      track.eligibleDownloadsCount += 1;
      const artist = this.artists.get(track.artistId);
      if (artist) artist.totalEligibleDownloads += 1;
    }
    return params.purchase;
  }

  async reversePurchaseTransaction(params: {
    purchaseTxId: string;
    newStatus: 'REFUNDED' | 'CHARGEBACK' | 'FAILED';
    reason: string;
    actorUid: string;
    nowMs: number;
  }): Promise<MusicPurchaseTransaction> {
    const existing = this.purchases.get(params.purchaseTxId);
    if (!existing) throw new UmeServiceError(404, 'PURCHASE_NOT_FOUND', 'Music purchase transaction not found.');
    if (existing.verificationStatus === 'REFUNDED' || existing.verificationStatus === 'CHARGEBACK') {
      throw new UmeServiceError(409, 'ALREADY_REVERSED', 'Purchase has already been refunded or reversed.');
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
      wallet.availableBalanceUsd = roundCurrency(wallet.availableBalanceUsd - reverseAmount);
    } else {
      const rem = roundCurrency(reverseAmount - wallet.availableBalanceUsd);
      wallet.availableBalanceUsd = 0;
      wallet.pendingEarningsUsd = roundCurrency(Math.max(0, wallet.pendingEarningsUsd - rem));
    }
    wallet.totalPaidDownloadUsd = roundCurrency(Math.max(0, wallet.totalPaidDownloadUsd - reverseAmount));
    wallet.updatedAtMs = params.nowMs;
    this.wallets.set(wallet.artistId, wallet);

    const revEntry: ArtistEarningEntry = {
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

  async allocateAdRevenuePoolTransaction(params: {
    distribution: AdRevenuePoolDistribution;
    allocations: Array<{
      artistId: string;
      trackId: string;
      downloadIds: string[];
      earning: ArtistEarningEntry;
    }>;
  }): Promise<AdRevenuePoolDistribution> {
    this.pools.set(params.distribution.poolId, { ...params.distribution });
    for (const item of params.allocations) {
      this.earnings.set(item.earning.entryId, { ...item.earning });
      const wallet = await this.getOrCreateArtistWallet(item.artistId);
      wallet.availableBalanceUsd = roundCurrency(wallet.availableBalanceUsd + item.earning.netArtistAmountUsd);
      wallet.totalAdRevenueUsd = roundCurrency(wallet.totalAdRevenueUsd + item.earning.netArtistAmountUsd);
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
  async listAdRevenuePools(limit = 30): Promise<AdRevenuePoolDistribution[]> {
    return [...this.pools.values()].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
  }

  async savePayoutAccount(account: PayoutAccount): Promise<void> {
    this.payoutAccounts.set(account.accountId, { ...account });
  }
  async getPayoutAccount(accountId: string): Promise<PayoutAccount | null> {
    const found = this.payoutAccounts.get(accountId);
    return found ? { ...found } : null;
  }
  async listPayoutAccounts(artistId: string): Promise<PayoutAccount[]> {
    return [...this.payoutAccounts.values()].filter((a) => a.artistId === artistId);
  }

  async createWithdrawalTransaction(req: WithdrawalRequest): Promise<{ withdrawal: WithdrawalRequest; wallet: ArtistWallet }> {
    const dup = [...this.withdrawals.values()].find(
      (w) => w.artistId === req.artistId && w.idempotencyKey === req.idempotencyKey
    );
    const wallet = await this.getOrCreateArtistWallet(req.artistId);
    if (dup) return { withdrawal: { ...dup }, wallet };

    if (wallet.availableBalanceUsd < req.amountUsd) {
      throw new UmeServiceError(400, 'INSUFFICIENT_BALANCE', 'Requested withdrawal exceeds available artist balance.');
    }
    wallet.availableBalanceUsd = roundCurrency(wallet.availableBalanceUsd - req.amountUsd);
    wallet.updatedAtMs = req.createdAtMs;
    this.wallets.set(wallet.artistId, wallet);
    this.withdrawals.set(req.withdrawalId, { ...req });

    const debitEntry: ArtistEarningEntry = {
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

  async getWithdrawal(withdrawalId: string): Promise<WithdrawalRequest | null> {
    const found = this.withdrawals.get(withdrawalId);
    return found ? { ...found } : null;
  }
  async listWithdrawalsForArtist(artistId: string): Promise<WithdrawalRequest[]> {
    return [...this.withdrawals.values()].filter((w) => w.artistId === artistId).sort((a, b) => b.createdAtMs - a.createdAtMs);
  }
  async listAllWithdrawals(limit = 60): Promise<WithdrawalRequest[]> {
    return [...this.withdrawals.values()].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
  }

  async updateWithdrawalStatusTransaction(params: {
    withdrawalId: string;
    nextStatus: 'PROCESSING' | 'PAID' | 'REJECTED';
    providerPayoutRef: string;
    providerConfirmed: boolean;
    adminNotes: string;
    actorUid: string;
    nowMs: number;
  }): Promise<{ withdrawal: WithdrawalRequest; wallet: ArtistWallet }> {
    const existing = this.withdrawals.get(params.withdrawalId);
    if (!existing) throw new UmeServiceError(404, 'WITHDRAWAL_NOT_FOUND', 'Withdrawal request not found.');
    if (existing.status === 'PAID' || existing.status === 'REJECTED') {
      throw new UmeServiceError(409, 'WITHDRAWAL_FINALIZED', `Withdrawal already finalized (${existing.status}).`);
    }
    if (params.nextStatus === 'PAID' && (!params.providerConfirmed || !params.providerPayoutRef.trim())) {
      throw new UmeServiceError(
        400,
        'PAYOUT_CONFIRMATION_REQUIRED',
        'Cannot mark a withdrawal PAID without confirmed payout-provider settlement and reference ID.'
      );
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
      wallet.paidEarningsUsd = roundCurrency(wallet.paidEarningsUsd + existing.amountUsd);
      wallet.updatedAtMs = params.nowMs;
      this.wallets.set(wallet.artistId, wallet);
    } else if (params.nextStatus === 'REJECTED') {
      wallet.availableBalanceUsd = roundCurrency(wallet.availableBalanceUsd + existing.amountUsd);
      wallet.updatedAtMs = params.nowMs;
      this.wallets.set(wallet.artistId, wallet);
      const refundEntry: ArtistEarningEntry = {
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

  async saveReport(report: MusicReport): Promise<void> {
    this.reports.set(report.reportId, { ...report });
  }
  async getReport(reportId: string): Promise<MusicReport | null> {
    const found = this.reports.get(reportId);
    return found ? { ...found } : null;
  }
  async listReports(limit = 60): Promise<MusicReport[]> {
    return [...this.reports.values()].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
  }

  async appendAuditLog(log: AdminAuditLog): Promise<void> {
    this.auditLogs.push({ ...log });
  }
  async listAuditLogs(limit = 80): Promise<AdminAuditLog[]> {
    return [...this.auditLogs].sort((a, b) => b.createdAtMs - a.createdAtMs).slice(0, limit);
  }

  async saveLivestream(stream: MusicLivestream): Promise<void> {
    this.livestreams.set(stream.streamId, { ...stream });
  }
  async getLivestream(streamId: string): Promise<MusicLivestream | null> {
    const found = this.livestreams.get(streamId);
    return found ? { ...found } : null;
  }
  async listActiveLivestreams(limit = 30): Promise<MusicLivestream[]> {
    return [...this.livestreams.values()]
      .filter((s) => s.status === 'LIVE')
      .sort((a, b) => b.startedAtMs - a.startedAtMs)
      .slice(0, limit);
  }
  async listLivestreamsByArtist(artistId: string, limit = 20): Promise<MusicLivestream[]> {
    return [...this.livestreams.values()]
      .filter((s) => s.artistId === artistId)
      .sort((a, b) => b.startedAtMs - a.startedAtMs)
      .slice(0, limit);
  }
  async joinLivestreamTransaction(streamId: string, nowMs: number): Promise<MusicLivestream> {
    const existing = this.livestreams.get(streamId);
    if (!existing || existing.status !== 'LIVE') {
      throw new UmeServiceError(404, 'LIVESTREAM_NOT_ACTIVE', 'Livestream is not currently live.');
    }
    const nextViewers = existing.viewerCount + 1;
    const updated: MusicLivestream = {
      ...existing,
      viewerCount: nextViewers,
      peakViewers: Math.max(existing.peakViewers, nextViewers),
      updatedAtMs: nowMs,
    };
    this.livestreams.set(streamId, updated);
    return { ...updated };
  }
}

export class FirestoreMusicStore implements MusicStore {
  constructor(private readonly db: admin.firestore.Firestore) {}

  async getRoyaltySettings(): Promise<RoyaltySettings> {
    const doc = await this.db.collection('royalty_settings').doc('global').get();
    if (!doc.exists) return { ...DefaultRoyaltySettings };
    return { ...DefaultRoyaltySettings, ...(doc.data() as Partial<RoyaltySettings>) };
  }

  async saveRoyaltySettings(settings: RoyaltySettings): Promise<void> {
    await this.db.collection('royalty_settings').doc('global').set(settings, { merge: true });
  }

  async listGenres(): Promise<MusicGenre[]> {
    const snap = await this.db.collection('music_genres').get();
    if (snap.empty) {
      const defaults = defaultGenresList();
      await Promise.all(defaults.map((g) => this.saveGenre(g)));
      return defaults;
    }
    return snap.docs.map((d) => d.data() as MusicGenre).sort((a, b) => a.name.localeCompare(b.name));
  }

  async saveGenre(genre: MusicGenre): Promise<void> {
    await this.db.collection('music_genres').doc(genre.genreId).set(genre, { merge: true });
  }

  async saveArtistApplication(app: ArtistApplication): Promise<void> {
    await this.db.collection('artist_applications').doc(app.applicationId).set(app, { merge: true });
  }

  async getLatestApplicationForUser(userId: string): Promise<ArtistApplication | null> {
    const snap = await this.db
      .collection('artist_applications')
      .where('userId', '==', userId)
      .orderBy('createdAtMs', 'desc')
      .limit(1)
      .get();
    return snap.empty ? null : (snap.docs[0].data() as ArtistApplication);
  }

  async getArtistApplication(applicationId: string): Promise<ArtistApplication | null> {
    const doc = await this.db.collection('artist_applications').doc(applicationId).get();
    return doc.exists ? (doc.data() as ArtistApplication) : null;
  }

  async listArtistApplications(limit = 50): Promise<ArtistApplication[]> {
    const snap = await this.db
      .collection('artist_applications')
      .orderBy('createdAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as ArtistApplication);
  }

  async getArtistProfile(artistId: string): Promise<ArtistProfile | null> {
    const doc = await this.db.collection('artist_profiles').doc(artistId).get();
    return doc.exists ? (doc.data() as ArtistProfile) : null;
  }

  async saveArtistProfile(profile: ArtistProfile): Promise<void> {
    await this.db.collection('artist_profiles').doc(profile.artistId).set(profile, { merge: true });
  }

  async listArtistProfiles(limit = 50): Promise<ArtistProfile[]> {
    const snap = await this.db
      .collection('artist_profiles')
      .where('status', '==', 'APPROVED')
      .limit(limit)
      .get();
    return snap.docs
      .map((d) => d.data() as ArtistProfile)
      .sort((a, b) => b.followersCount - a.followersCount || b.totalValidStreams - a.totalValidStreams);
  }

  async getOrCreateArtistWallet(artistId: string): Promise<ArtistWallet> {
    const ref = this.db.collection('artist_wallets').doc(artistId);
    const snap = await ref.get();
    if (snap.exists) return snap.data() as ArtistWallet;
    const created = makeDefaultArtistWallet(artistId);
    await ref.set(created);
    return created;
  }

  async listArtistEarnings(artistId: string, limit = 60): Promise<ArtistEarningEntry[]> {
    const snap = await this.db
      .collection('artist_earnings')
      .where('artistId', '==', artistId)
      .orderBy('createdAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as ArtistEarningEntry);
  }

  async saveAlbum(album: MusicAlbum): Promise<void> {
    await this.db.collection('music_albums').doc(album.albumId).set(album, { merge: true });
  }

  async getAlbum(albumId: string): Promise<MusicAlbum | null> {
    const doc = await this.db.collection('music_albums').doc(albumId).get();
    return doc.exists ? (doc.data() as MusicAlbum) : null;
  }

  async listAlbumsByArtist(artistId: string): Promise<MusicAlbum[]> {
    const snap = await this.db
      .collection('music_albums')
      .where('artistId', '==', artistId)
      .orderBy('updatedAtMs', 'desc')
      .get();
    return snap.docs.map((d) => d.data() as MusicAlbum);
  }

  async listApprovedAlbums(limit = 40): Promise<MusicAlbum[]> {
    const snap = await this.db
      .collection('music_albums')
      .where('moderationStatus', '==', 'APPROVED')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as MusicAlbum).sort((a, b) => b.updatedAtMs - a.updatedAtMs);
  }

  async saveTrack(track: MusicTrack): Promise<void> {
    await this.db.collection('music_tracks').doc(track.trackId).set(track, { merge: true });
  }

  async getTrack(trackId: string): Promise<MusicTrack | null> {
    const doc = await this.db.collection('music_tracks').doc(trackId).get();
    return doc.exists ? (doc.data() as MusicTrack) : null;
  }

  async findTrackBySha256(artistId: string, sha256: string): Promise<MusicTrack | null> {
    const snap = await this.db
      .collection('music_tracks')
      .where('artistId', '==', artistId)
      .where('audioSha256', '==', sha256)
      .limit(3)
      .get();
    const match = snap.docs.map((d) => d.data() as MusicTrack).find((t) => t.moderationStatus !== 'REMOVED');
    return match ?? null;
  }

  async listTracksByArtist(artistId: string): Promise<MusicTrack[]> {
    const snap = await this.db
      .collection('music_tracks')
      .where('artistId', '==', artistId)
      .orderBy('createdAtMs', 'desc')
      .get();
    return snap.docs.map((d) => d.data() as MusicTrack);
  }

  async listPublicTracks(limit = 60): Promise<MusicTrack[]> {
    const snap = await this.db
      .collection('music_tracks')
      .where('moderationStatus', '==', 'APPROVED')
      .orderBy('createdAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs
      .map((d) => d.data() as MusicTrack)
      .filter((t) => t.processingStatus === 'READY');
  }

  async listAllTracks(limit = 80): Promise<MusicTrack[]> {
    const snap = await this.db
      .collection('music_tracks')
      .orderBy('createdAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as MusicTrack);
  }

  async deleteTrackRecord(trackId: string): Promise<void> {
    await Promise.all([
      this.db.collection('music_tracks').doc(trackId).delete(),
      this.db.collection('music_media_blobs').doc(trackId).delete(),
    ]);
  }

  async saveTrackMedia(blob: TrackUploadChunkRecord): Promise<void> {
    await this.db.collection('music_media_blobs').doc(blob.trackId).set(blob, { merge: true });
  }

  async getTrackMedia(trackId: string): Promise<TrackUploadChunkRecord | null> {
    const doc = await this.db.collection('music_media_blobs').doc(trackId).get();
    return doc.exists ? (doc.data() as TrackUploadChunkRecord) : null;
  }

  async toggleFollowTransaction(followerUid: string, artistId: string, nowMs: number) {
    const followRef = this.db.collection('user_follows').doc(`${followerUid}_${artistId}`);
    const artistRef = this.db.collection('artist_profiles').doc(artistId);
    return this.db.runTransaction(async (tx) => {
      const artistSnap = await tx.get(artistRef);
      if (!artistSnap.exists) throw new UmeServiceError(404, 'ARTIST_NOT_FOUND', 'Artist not found.');
      const artist = artistSnap.data() as ArtistProfile;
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

  async isFollowing(followerUid: string, artistId: string): Promise<boolean> {
    const doc = await this.db.collection('user_follows').doc(`${followerUid}_${artistId}`).get();
    return doc.exists;
  }

  async listFollowedArtistIds(followerUid: string): Promise<string[]> {
    const snap = await this.db.collection('user_follows').where('followerUid', '==', followerUid).get();
    return snap.docs.map((d) => String(d.data().artistId || '')).filter(Boolean);
  }

  async listFollowersForArtist(artistId: string, limit = 60) {
    const snap = await this.db.collection('user_follows').where('artistId', '==', artistId).limit(limit).get();
    return snap.docs
      .map((d) => ({
        followerUid: String(d.data().followerUid || ''),
        createdAtMs: Number(d.data().createdAtMs || 0),
      }))
      .sort((a, b) => b.createdAtMs - a.createdAtMs);
  }

  async toggleLikeTransaction(userId: string, trackId: string, nowMs: number) {
    const likeRef = this.db.collection('music_track_likes').doc(`${userId}_${trackId}`);
    const trackRef = this.db.collection('music_tracks').doc(trackId);
    return this.db.runTransaction(async (tx) => {
      const trackSnap = await tx.get(trackRef);
      if (!trackSnap.exists) throw new UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
      const track = trackSnap.data() as MusicTrack;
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

  async listLikedTrackIds(userId: string): Promise<string[]> {
    const snap = await this.db.collection('music_track_likes').where('userId', '==', userId).get();
    return snap.docs.map((d) => String(d.data().trackId || '')).filter(Boolean);
  }

  async savePlaylist(playlist: MusicPlaylist): Promise<void> {
    await this.db.collection('playlists').doc(playlist.playlistId).set(playlist, { merge: true });
  }

  async getPlaylist(playlistId: string): Promise<MusicPlaylist | null> {
    const doc = await this.db.collection('playlists').doc(playlistId).get();
    return doc.exists ? (doc.data() as MusicPlaylist) : null;
  }

  async listPlaylistsForUser(userId: string): Promise<MusicPlaylist[]> {
    const snap = await this.db
      .collection('playlists')
      .where('userId', '==', userId)
      .orderBy('updatedAtMs', 'desc')
      .get();
    return snap.docs.map((d) => d.data() as MusicPlaylist);
  }

  async deletePlaylist(playlistId: string): Promise<void> {
    await this.db.collection('playlists').doc(playlistId).delete();
  }

  async recordListeningHistory(entry: ListeningHistoryEntry): Promise<void> {
    await this.db.collection('listening_history').doc(entry.historyId).set(entry, { merge: true });
  }

  async listListeningHistory(userId: string, limit = 40): Promise<ListeningHistoryEntry[]> {
    const snap = await this.db
      .collection('listening_history')
      .where('userId', '==', userId)
      .orderBy('playedAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as ListeningHistoryEntry);
  }

  async recordStreamTransaction(params: {
    event: StreamEvent;
    dedupeWindowMs: number;
    maxDailyPerTrack: number;
    startOfDayMs: number;
  }): Promise<{ accepted: boolean; reason: string; validStreamsCount: number }> {
    const trackRef = this.db.collection('music_tracks').doc(params.event.trackId);
    const recentSnap = await this.db
      .collection('stream_events')
      .where('userId', '==', params.event.userId)
      .where('trackId', '==', params.event.trackId)
      .where('createdAtMs', '>=', Math.min(params.startOfDayMs, params.event.createdAtMs - params.dedupeWindowMs))
      .get();
    const prior = recentSnap.docs.map((d) => d.data() as StreamEvent);

    return this.db.runTransaction(async (tx) => {
      const trackSnap = await tx.get(trackRef);
      if (!trackSnap.exists) throw new UmeServiceError(404, 'TRACK_NOT_FOUND', 'Track not found.');
      const track = trackSnap.data() as MusicTrack;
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
      } else if (isValid && todayValid >= params.maxDailyPerTrack) {
        isValid = false;
        fraudReason = 'DAILY_USER_TRACK_CAP_EXCEEDED';
      }

      const eventRef = this.db.collection('stream_events').doc(params.event.eventId);
      tx.set(eventRef, { ...params.event, isValid, fraudReason });

      if (isValid) {
        const nextStreams = (track.validStreamsCount ?? 0) + 1;
        tx.update(trackRef, { validStreamsCount: nextStreams, updatedAtMs: params.event.createdAtMs });
        if (artistSnap.exists) {
          const ap = artistSnap.data() as ArtistProfile;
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

  async getEntitlement(userId: string, targetType: 'TRACK' | 'ALBUM', targetId: string): Promise<MusicEntitlement | null> {
    const doc = await this.db.collection('music_entitlements').doc(`${userId}_${targetType}_${targetId}`).get();
    return doc.exists ? (doc.data() as MusicEntitlement) : null;
  }

  async listEntitlementsForUser(userId: string): Promise<MusicEntitlement[]> {
    const snap = await this.db
      .collection('music_entitlements')
      .where('userId', '==', userId)
      .where('active', '==', true)
      .get();
    return snap.docs.map((d) => d.data() as MusicEntitlement);
  }

  async grantDownloadEntitlementTransaction(params: {
    entitlement: MusicEntitlement;
    downloadEvent: DownloadEvent;
  }) {
    const entRef = this.db.collection('music_entitlements').doc(params.entitlement.entitlementId);
    const dlRef = this.db.collection('download_events').doc(params.downloadEvent.downloadId);
    const trackRef = this.db.collection('music_tracks').doc(params.downloadEvent.trackId);

    await this.db.runTransaction(async (tx) => {
      const dlSnap = await tx.get(dlRef);
      const trackSnap = await tx.get(trackRef);
      const track = trackSnap.exists ? (trackSnap.data() as MusicTrack) : null;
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
          const ap = artistSnap.data() as ArtistProfile;
          tx.update(artistRef, {
            totalEligibleDownloads: (ap.totalEligibleDownloads ?? 0) + 1,
            updatedAtMs: params.downloadEvent.createdAtMs,
          });
        }
      }
    });
    return params;
  }

  async listDownloadsForUser(userId: string): Promise<DownloadEvent[]> {
    const snap = await this.db
      .collection('download_events')
      .where('userId', '==', userId)
      .orderBy('createdAtMs', 'desc')
      .limit(50)
      .get();
    return snap.docs.map((d) => d.data() as DownloadEvent);
  }

  async listUnallocatedAdEligibleDownloads(): Promise<DownloadEvent[]> {
    const snap = await this.db
      .collection('download_events')
      .where('adPoolEligible', '==', true)
      .where('adPoolAllocated', '==', false)
      .limit(500)
      .get();
    return snap.docs.map((d) => d.data() as DownloadEvent);
  }

  async getPurchaseByTokenHash(tokenHash: string): Promise<MusicPurchaseTransaction | null> {
    const snap = await this.db
      .collection('music_purchase_transactions')
      .where('purchaseTokenHash', '==', tokenHash)
      .limit(1)
      .get();
    return snap.empty ? null : (snap.docs[0].data() as MusicPurchaseTransaction);
  }

  async getPurchaseById(purchaseTxId: string): Promise<MusicPurchaseTransaction | null> {
    const doc = await this.db.collection('music_purchase_transactions').doc(purchaseTxId).get();
    return doc.exists ? (doc.data() as MusicPurchaseTransaction) : null;
  }

  async listPurchasesForUser(userId: string): Promise<MusicPurchaseTransaction[]> {
    const snap = await this.db
      .collection('music_purchase_transactions')
      .where('userId', '==', userId)
      .orderBy('createdAtMs', 'desc')
      .limit(40)
      .get();
    return snap.docs.map((d) => d.data() as MusicPurchaseTransaction);
  }

  async listAllPurchases(limit = 60): Promise<MusicPurchaseTransaction[]> {
    const snap = await this.db
      .collection('music_purchase_transactions')
      .orderBy('createdAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as MusicPurchaseTransaction);
  }

  async recordPaidPurchaseTransaction(params: {
    purchase: MusicPurchaseTransaction;
    earning: ArtistEarningEntry;
    entitlement: MusicEntitlement;
    downloadEvent: DownloadEvent;
  }): Promise<MusicPurchaseTransaction> {
    const dup = await this.getPurchaseByTokenHash(params.purchase.purchaseTokenHash);
    if (dup) throw new UmeServiceError(409, 'DUPLICATE_PURCHASE', 'This Play purchase token was already verified.');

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
        ? (walletSnap.data() as ArtistWallet)
        : makeDefaultArtistWallet(params.purchase.artistId, params.purchase.createdAtMs);

      if (params.earning.status === 'AVAILABLE') {
        wallet.availableBalanceUsd = roundCurrency(wallet.availableBalanceUsd + params.earning.netArtistAmountUsd);
      } else {
        wallet.pendingEarningsUsd = roundCurrency(wallet.pendingEarningsUsd + params.earning.netArtistAmountUsd);
      }
      wallet.totalPaidDownloadUsd = roundCurrency(wallet.totalPaidDownloadUsd + params.earning.netArtistAmountUsd);
      wallet.updatedAtMs = params.purchase.createdAtMs;

      tx.set(purchaseRef, params.purchase);
      tx.set(earningRef, params.earning);
      tx.set(walletRef, wallet);
      tx.set(entRef, params.entitlement, { merge: true });
      tx.set(dlRef, params.downloadEvent);

      if (trackSnap.exists) {
        const t = trackSnap.data() as MusicTrack;
        tx.update(trackRef, {
          paidPurchasesCount: (t.paidPurchasesCount ?? 0) + 1,
          eligibleDownloadsCount: (t.eligibleDownloadsCount ?? 0) + 1,
          updatedAtMs: params.purchase.createdAtMs,
        });
      }
      if (artistSnap.exists) {
        const a = artistSnap.data() as ArtistProfile;
        tx.update(artistRef, {
          totalEligibleDownloads: (a.totalEligibleDownloads ?? 0) + 1,
          updatedAtMs: params.purchase.createdAtMs,
        });
      }
    });
    return params.purchase;
  }

  async reversePurchaseTransaction(params: {
    purchaseTxId: string;
    newStatus: 'REFUNDED' | 'CHARGEBACK' | 'FAILED';
    reason: string;
    actorUid: string;
    nowMs: number;
  }): Promise<MusicPurchaseTransaction> {
    const purchaseRef = this.db.collection('music_purchase_transactions').doc(params.purchaseTxId);
    return this.db.runTransaction(async (tx) => {
      const pSnap = await tx.get(purchaseRef);
      if (!pSnap.exists) throw new UmeServiceError(404, 'PURCHASE_NOT_FOUND', 'Purchase transaction not found.');
      const existing = pSnap.data() as MusicPurchaseTransaction;
      if (existing.verificationStatus === 'REFUNDED' || existing.verificationStatus === 'CHARGEBACK') {
        throw new UmeServiceError(409, 'ALREADY_REVERSED', 'Purchase already refunded or chargeback reversed.');
      }

      const walletRef = this.db.collection('artist_wallets').doc(existing.artistId);
      const entRef = this.db
        .collection('music_entitlements')
        .doc(`${existing.userId}_${existing.targetType}_${existing.targetId}`);
      const walletSnap = await tx.get(walletRef);
      const entSnap = await tx.get(entRef);

      const wallet = walletSnap.exists
        ? (walletSnap.data() as ArtistWallet)
        : makeDefaultArtistWallet(existing.artistId, params.nowMs);
      const revUsd = existing.artistNetUsd;
      if (wallet.availableBalanceUsd >= revUsd) {
        wallet.availableBalanceUsd = roundCurrency(wallet.availableBalanceUsd - revUsd);
      } else {
        const rem = roundCurrency(revUsd - wallet.availableBalanceUsd);
        wallet.availableBalanceUsd = 0;
        wallet.pendingEarningsUsd = roundCurrency(Math.max(0, wallet.pendingEarningsUsd - rem));
      }
      wallet.totalPaidDownloadUsd = roundCurrency(Math.max(0, wallet.totalPaidDownloadUsd - revUsd));
      wallet.updatedAtMs = params.nowMs;

      const updated: MusicPurchaseTransaction = {
        ...existing,
        verificationStatus: params.newStatus,
        updatedAtMs: params.nowMs,
      };
      tx.set(purchaseRef, updated, { merge: true });
      tx.set(walletRef, wallet);
      if (entSnap.exists) {
        tx.update(entRef, { active: false, revokedAtMs: params.nowMs });
      }
      const revEntry: ArtistEarningEntry = {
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

  async allocateAdRevenuePoolTransaction(params: {
    distribution: AdRevenuePoolDistribution;
    allocations: Array<{
      artistId: string;
      trackId: string;
      downloadIds: string[];
      earning: ArtistEarningEntry;
    }>;
  }): Promise<AdRevenuePoolDistribution> {
    await this.db.runTransaction(async (tx) => {
      const distRef = this.db.collection('ad_revenue_pools').doc(params.distribution.poolId);
      const artistWallets = new Map<string, ArtistWallet>();
      for (const item of params.allocations) {
        if (!artistWallets.has(item.artistId)) {
          const wSnap = await tx.get(this.db.collection('artist_wallets').doc(item.artistId));
          artistWallets.set(
            item.artistId,
            wSnap.exists ? (wSnap.data() as ArtistWallet) : makeDefaultArtistWallet(item.artistId, params.distribution.createdAtMs)
          );
        }
      }
      tx.set(distRef, params.distribution);
      for (const item of params.allocations) {
        const wallet = artistWallets.get(item.artistId)!;
        wallet.availableBalanceUsd = roundCurrency(wallet.availableBalanceUsd + item.earning.netArtistAmountUsd);
        wallet.totalAdRevenueUsd = roundCurrency(wallet.totalAdRevenueUsd + item.earning.netArtistAmountUsd);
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

  async listAdRevenuePools(limit = 30): Promise<AdRevenuePoolDistribution[]> {
    const snap = await this.db
      .collection('ad_revenue_pools')
      .orderBy('createdAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as AdRevenuePoolDistribution);
  }

  async savePayoutAccount(account: PayoutAccount): Promise<void> {
    await this.db.collection('payout_accounts').doc(account.accountId).set(account, { merge: true });
  }

  async getPayoutAccount(accountId: string): Promise<PayoutAccount | null> {
    const doc = await this.db.collection('payout_accounts').doc(accountId).get();
    return doc.exists ? (doc.data() as PayoutAccount) : null;
  }

  async listPayoutAccounts(artistId: string): Promise<PayoutAccount[]> {
    const snap = await this.db.collection('payout_accounts').where('artistId', '==', artistId).get();
    return snap.docs.map((d) => d.data() as PayoutAccount);
  }

  async createWithdrawalTransaction(req: WithdrawalRequest): Promise<{ withdrawal: WithdrawalRequest; wallet: ArtistWallet }> {
    const existingSnap = await this.db
      .collection('withdrawal_requests')
      .where('artistId', '==', req.artistId)
      .where('idempotencyKey', '==', req.idempotencyKey)
      .limit(1)
      .get();
    if (!existingSnap.empty) {
      const existing = existingSnap.docs[0].data() as WithdrawalRequest;
      const wallet = await this.getOrCreateArtistWallet(req.artistId);
      return { withdrawal: existing, wallet };
    }

    const walletRef = this.db.collection('artist_wallets').doc(req.artistId);
    const reqRef = this.db.collection('withdrawal_requests').doc(req.withdrawalId);

    return this.db.runTransaction(async (tx) => {
      const wSnap = await tx.get(walletRef);
      const wallet = wSnap.exists
        ? (wSnap.data() as ArtistWallet)
        : makeDefaultArtistWallet(req.artistId, req.createdAtMs);
      if (wallet.availableBalanceUsd < req.amountUsd) {
        throw new UmeServiceError(400, 'INSUFFICIENT_BALANCE', 'Requested withdrawal exceeds available artist balance.');
      }
      wallet.availableBalanceUsd = roundCurrency(wallet.availableBalanceUsd - req.amountUsd);
      wallet.updatedAtMs = req.createdAtMs;

      tx.set(walletRef, wallet);
      tx.set(reqRef, req);

      const debitEntry: ArtistEarningEntry = {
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

  async getWithdrawal(withdrawalId: string): Promise<WithdrawalRequest | null> {
    const doc = await this.db.collection('withdrawal_requests').doc(withdrawalId).get();
    return doc.exists ? (doc.data() as WithdrawalRequest) : null;
  }

  async listWithdrawalsForArtist(artistId: string): Promise<WithdrawalRequest[]> {
    const snap = await this.db
      .collection('withdrawal_requests')
      .where('artistId', '==', artistId)
      .orderBy('createdAtMs', 'desc')
      .get();
    return snap.docs.map((d) => d.data() as WithdrawalRequest);
  }

  async listAllWithdrawals(limit = 60): Promise<WithdrawalRequest[]> {
    const snap = await this.db
      .collection('withdrawal_requests')
      .orderBy('createdAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as WithdrawalRequest);
  }

  async updateWithdrawalStatusTransaction(params: {
    withdrawalId: string;
    nextStatus: 'PROCESSING' | 'PAID' | 'REJECTED';
    providerPayoutRef: string;
    providerConfirmed: boolean;
    adminNotes: string;
    actorUid: string;
    nowMs: number;
  }): Promise<{ withdrawal: WithdrawalRequest; wallet: ArtistWallet }> {
    const reqRef = this.db.collection('withdrawal_requests').doc(params.withdrawalId);
    return this.db.runTransaction(async (tx) => {
      const snap = await tx.get(reqRef);
      if (!snap.exists) throw new UmeServiceError(404, 'WITHDRAWAL_NOT_FOUND', 'Withdrawal request not found.');
      const existing = snap.data() as WithdrawalRequest;
      if (existing.status === 'PAID' || existing.status === 'REJECTED') {
        throw new UmeServiceError(409, 'WITHDRAWAL_FINALIZED', `Withdrawal already finalized (${existing.status}).`);
      }
      if (params.nextStatus === 'PAID' && (!params.providerConfirmed || !params.providerPayoutRef.trim())) {
        throw new UmeServiceError(
          400,
          'PAYOUT_CONFIRMATION_REQUIRED',
          'Cannot mark a withdrawal PAID without confirmed payout-provider settlement and reference ID.'
        );
      }

      const walletRef = this.db.collection('artist_wallets').doc(existing.artistId);
      const wSnap = await tx.get(walletRef);
      const wallet = wSnap.exists
        ? (wSnap.data() as ArtistWallet)
        : makeDefaultArtistWallet(existing.artistId, params.nowMs);

      const updated: WithdrawalRequest = {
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
        wallet.paidEarningsUsd = roundCurrency(wallet.paidEarningsUsd + existing.amountUsd);
        wallet.updatedAtMs = params.nowMs;
        tx.set(walletRef, wallet);
      } else if (params.nextStatus === 'REJECTED') {
        wallet.availableBalanceUsd = roundCurrency(wallet.availableBalanceUsd + existing.amountUsd);
        wallet.updatedAtMs = params.nowMs;
        tx.set(walletRef, wallet);
        const refundEntry: ArtistEarningEntry = {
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

  async saveReport(report: MusicReport): Promise<void> {
    await this.db.collection('music_reports').doc(report.reportId).set(report, { merge: true });
  }

  async getReport(reportId: string): Promise<MusicReport | null> {
    const doc = await this.db.collection('music_reports').doc(reportId).get();
    return doc.exists ? (doc.data() as MusicReport) : null;
  }

  async listReports(limit = 60): Promise<MusicReport[]> {
    const snap = await this.db.collection('music_reports').orderBy('createdAtMs', 'desc').limit(limit).get();
    return snap.docs.map((d) => d.data() as MusicReport);
  }

  async appendAuditLog(log: AdminAuditLog): Promise<void> {
    await this.db.collection('admin_audit_logs').doc(log.logId).set(log);
  }

  async listAuditLogs(limit = 80): Promise<AdminAuditLog[]> {
    const snap = await this.db.collection('admin_audit_logs').orderBy('createdAtMs', 'desc').limit(limit).get();
    return snap.docs.map((d) => d.data() as AdminAuditLog);
  }

  async saveLivestream(stream: MusicLivestream): Promise<void> {
    await this.db.collection('music_livestreams').doc(stream.streamId).set(stream, { merge: true });
  }

  async getLivestream(streamId: string): Promise<MusicLivestream | null> {
    const doc = await this.db.collection('music_livestreams').doc(streamId).get();
    return doc.exists ? (doc.data() as MusicLivestream) : null;
  }

  async listActiveLivestreams(limit = 30): Promise<MusicLivestream[]> {
    const snap = await this.db
      .collection('music_livestreams')
      .where('status', '==', 'LIVE')
      .orderBy('startedAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as MusicLivestream);
  }

  async listLivestreamsByArtist(artistId: string, limit = 20): Promise<MusicLivestream[]> {
    const snap = await this.db
      .collection('music_livestreams')
      .where('artistId', '==', artistId)
      .orderBy('startedAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as MusicLivestream);
  }

  async joinLivestreamTransaction(streamId: string, nowMs: number): Promise<MusicLivestream> {
    const ref = this.db.collection('music_livestreams').doc(streamId);
    return this.db.runTransaction(async (tx) => {
      const snap = await tx.get(ref);
      if (!snap.exists) {
        throw new UmeServiceError(404, 'LIVESTREAM_NOT_ACTIVE', 'Livestream not found.');
      }
      const existing = snap.data() as MusicLivestream;
      if (existing.status !== 'LIVE') {
        throw new UmeServiceError(404, 'LIVESTREAM_NOT_ACTIVE', 'Livestream has already ended.');
      }
      const nextViewers = (existing.viewerCount ?? 0) + 1;
      const peakViewers = Math.max(existing.peakViewers ?? 0, nextViewers);
      const updated: MusicLivestream = {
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
