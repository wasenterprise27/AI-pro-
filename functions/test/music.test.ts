import test from 'node:test';
import assert from 'node:assert/strict';
import * as crypto from 'crypto';
import { InMemoryUmeStore } from '../src/monetization/store';
import { UmeMonetizationService } from '../src/monetization/handlers';
import { UmeServiceError } from '../src/monetization/types';
import { MusicService, computePaidPurchaseSplit } from '../src/music/handlers';
import { InMemoryMusicStore } from '../src/music/store';
import { DefaultRoyaltySettings } from '../src/music/types';

const LISTENER_AUTH = { uid: 'listener_001', email: 'fan@example.com', emailVerified: true };
const ARTIST_A_AUTH = { uid: 'artist_a', email: 'artista@example.com', emailVerified: true };
const ARTIST_B_AUTH = { uid: 'artist_b', email: 'artistb@example.com', emailVerified: true };
const ADMIN_AUTH = {
  uid: 'admin_001',
  email: 'stephenampangwapyalenge@gmail.com',
  emailVerified: true,
  isCustomAdminClaim: true,
};

function makeValidWavBuffer(durationBytes = 8000): Buffer {
  const header = Buffer.alloc(44);
  header.write('RIFF', 0);
  header.writeUInt32LE(36 + durationBytes, 4);
  header.write('WAVE', 8);
  header.write('fmt ', 12);
  header.writeUInt32LE(16, 16);
  header.writeUInt16LE(1, 20); // PCM
  header.writeUInt16LE(1, 22); // mono
  header.writeUInt32LE(8000, 24); // sample rate
  header.writeUInt32LE(16000, 28); // byte rate
  header.writeUInt16LE(2, 32);
  header.writeUInt16LE(16, 34);
  header.write('data', 36);
  header.writeUInt32LE(durationBytes, 40);
  const body = crypto.randomBytes(durationBytes);
  return Buffer.concat([header, body]);
}

function makeValidMp3Buffer(size = 2048): Buffer {
  const header = Buffer.from([0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00]); // ID3v2
  return Buffer.concat([header, crypto.randomBytes(size)]);
}

function makeValidPngBuffer(): Buffer {
  return Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0x00, 0x00, 0x00, 0x0d]);
}

test('Artist role workflow: non-approved listener cannot upload; admin approval & suspension enforce access', async () => {
  const umeStore = new InMemoryUmeStore();
  const musicStore = new InMemoryMusicStore();
  const svc = new MusicService(umeStore, musicStore);

  const mp3 = makeValidMp3Buffer();
  const sha = crypto.createHash('sha256').update(mp3).digest('hex');

  // Unapproved user blocked
  await assert.rejects(
    () =>
      svc.initiateTrackUpload(ARTIST_A_AUTH, {
        title: 'First Beat',
        genre: 'Afrobeats',
        audioFormat: 'MP3',
        fileSizeBytes: mp3.length,
        durationSeconds: 120,
        audioSha256: sha,
        accessRule: 'FREE',
        distributionRightsConfirmed: true,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'ARTIST_APPROVAL_REQUIRED'
  );

  // Submit application
  const applied = await svc.applyAsArtist(ARTIST_A_AUTH, {
    stageName: 'DJ Nova',
    legalName: 'Nova K',
    bio: 'Afrobeats producer and composer',
    countryCode: 'US',
    preferredCurrency: 'USD',
    primaryGenre: 'Afrobeats',
    distributionRightsConfirmed: true,
  });
  assert.equal(applied.application.status, 'PENDING');

  // Non-admin cannot approve
  await assert.rejects(
    () =>
      svc.adminReviewArtist(LISTENER_AUTH, {
        applicationId: applied.application.applicationId,
        action: 'APPROVE',
      }),
    (err: unknown) => err instanceof UmeServiceError && err.statusCode === 403
  );

  // Admin approves
  const approved = await svc.adminReviewArtist(ADMIN_AUTH, {
    applicationId: applied.application.applicationId,
    action: 'APPROVE',
    notes: 'Verified creator rights.',
  });
  assert.equal(approved.application?.status, 'APPROVED');

  const home = await svc.getHome(ARTIST_A_AUTH);
  assert.equal(home.role, 'ARTIST');

  // Suspend then block upload
  await svc.adminReviewArtist(ADMIN_AUTH, {
    artistId: ARTIST_A_AUTH.uid,
    action: 'SUSPEND',
    notes: 'Policy review',
  });
  await assert.rejects(
    () =>
      svc.initiateTrackUpload(ARTIST_A_AUTH, {
        title: 'Blocked Beat',
        genre: 'Afrobeats',
        audioFormat: 'MP3',
        fileSizeBytes: mp3.length,
        durationSeconds: 120,
        audioSha256: sha,
        accessRule: 'FREE',
        distributionRightsConfirmed: true,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'ARTIST_SUSPENDED'
  );
});

test('Audio upload validation: validates WAV/MP3 binaries, rejects corrupt data, detects duplicate SHA-256 & supports retry', async () => {
  const umeStore = new InMemoryUmeStore();
  const musicStore = new InMemoryMusicStore();
  const svc = new MusicService(umeStore, musicStore);

  const app = await svc.applyAsArtist(ARTIST_A_AUTH, {
    stageName: 'SoundWave',
    legalName: 'Sam W',
    bio: 'Independent electronic artist',
    countryCode: 'GB',
    preferredCurrency: 'GBP',
    primaryGenre: 'Electronic',
    distributionRightsConfirmed: true,
  });
  await svc.adminReviewArtist(ADMIN_AUTH, { applicationId: app.application.applicationId, action: 'APPROVE' });

  const wav = makeValidWavBuffer();
  const sha = crypto.createHash('sha256').update(wav).digest('hex');

  const init = await svc.initiateTrackUpload(ARTIST_A_AUTH, {
    title: 'Horizon Synth',
    genre: 'Electronic',
    audioFormat: 'WAV',
    fileSizeBytes: wav.length,
    durationSeconds: 45,
    audioSha256: sha,
    accessRule: 'REWARDED_AD',
    distributionRightsConfirmed: true,
  });

  // Corrupt audio fails & moves track to FAILED
  await assert.rejects(
    () =>
      svc.uploadTrackMedia(ARTIST_A_AUTH, {
        trackId: init.track.trackId,
        audioBase64: Buffer.from('NOT_A_VALID_AUDIO_FILE_HEADER_1234567890').toString('base64'),
        audioMimeType: 'audio/wav',
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'INVALID_AUDIO_FILE'
  );

  // Retry before valid upload flags needsReupload
  const retryBefore = await svc.retryTrackProcessing(ARTIST_A_AUTH, { trackId: init.track.trackId });
  assert.equal(retryBefore.needsReupload, true);

  // Upload valid WAV + PNG artwork succeeds
  const uploaded = await svc.uploadTrackMedia(ARTIST_A_AUTH, {
    trackId: init.track.trackId,
    audioBase64: wav.toString('base64'),
    audioMimeType: 'audio/wav',
    artworkBase64: makeValidPngBuffer().toString('base64'),
    artworkMimeType: 'image/png',
  });
  assert.equal(uploaded.track.processingStatus, 'READY');
  assert.equal(uploaded.track.audioSha256, sha);

  // Retry with stored valid audio succeeds cleanly
  const retryAfter = await svc.retryTrackProcessing(ARTIST_A_AUTH, { trackId: init.track.trackId });
  assert.equal(retryAfter.track.processingStatus, 'READY');
  assert.equal(retryAfter.needsReupload, false);

  // Duplicate upload rejected by SHA-256 signature
  await assert.rejects(
    () =>
      svc.initiateTrackUpload(ARTIST_A_AUTH, {
        title: 'Horizon Synth Copy',
        genre: 'Electronic',
        audioFormat: 'WAV',
        fileSizeBytes: wav.length,
        durationSeconds: 45,
        audioSha256: sha,
        accessRule: 'FREE',
        distributionRightsConfirmed: true,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'DUPLICATE_AUDIO_DETECTED'
  );
});

test('Stream deduplication & fraud filtering: enforces min duration and cooldown without double counting', async () => {
  const umeStore = new InMemoryUmeStore();
  const musicStore = new InMemoryMusicStore();
  const svc = new MusicService(umeStore, musicStore);

  const app = await svc.applyAsArtist(ARTIST_A_AUTH, {
    stageName: 'Lumen',
    legalName: 'Lumen R',
    bio: 'Acoustic songwriter',
    countryCode: 'US',
    preferredCurrency: 'USD',
    primaryGenre: 'Acoustic',
    distributionRightsConfirmed: true,
  });
  await svc.adminReviewArtist(ADMIN_AUTH, { applicationId: app.application.applicationId, action: 'APPROVE' });

  const mp3 = makeValidMp3Buffer();
  const sha = crypto.createHash('sha256').update(mp3).digest('hex');
  const init = await svc.initiateTrackUpload(ARTIST_A_AUTH, {
    title: 'Morning Coffee',
    genre: 'Acoustic',
    audioFormat: 'MP3',
    fileSizeBytes: mp3.length,
    durationSeconds: 180,
    audioSha256: sha,
    accessRule: 'FREE',
    distributionRightsConfirmed: true,
  });
  await svc.uploadTrackMedia(ARTIST_A_AUTH, {
    trackId: init.track.trackId,
    audioBase64: mp3.toString('base64'),
    audioMimeType: 'audio/mpeg',
  });
  await svc.adminModerateTrack(ADMIN_AUTH, { trackId: init.track.trackId, status: 'APPROVED' });

  // Under 15s ignored
  const shortPlay = await svc.recordStreamEvent(LISTENER_AUTH, {
    trackId: init.track.trackId,
    sessionId: 'sess_short_001',
    playedSeconds: 5,
  });
  assert.equal(shortPlay.accepted, false);
  assert.equal(shortPlay.validStreamsCount, 0);

  // >= 30s accepted once
  const validPlay = await svc.recordStreamEvent(LISTENER_AUTH, {
    trackId: init.track.trackId,
    sessionId: 'sess_valid_001',
    playedSeconds: 35,
  });
  assert.equal(validPlay.accepted, true);
  assert.equal(validPlay.validStreamsCount, 1);

  // Rapid replay filtered by cooldown
  const cooldownReplay = await svc.recordStreamEvent(LISTENER_AUTH, {
    trackId: init.track.trackId,
    sessionId: 'sess_valid_002',
    playedSeconds: 36,
  });
  assert.equal(cooldownReplay.accepted, false);
  assert.equal(cooldownReplay.validStreamsCount, 1);
});

test('Rewarded-ad download & 70/30 Ad Revenue Pool allocation across verified downloads (no fixed per-view payout)', async () => {
  const umeStore = new InMemoryUmeStore();
  const musicStore = new InMemoryMusicStore();
  const umeSvc = new UmeMonetizationService(umeStore);
  const musicSvc = new MusicService(umeStore, musicStore);

  // Approve two artists
  for (const [auth, name] of [
    [ARTIST_A_AUTH, 'Artist Alpha'],
    [ARTIST_B_AUTH, 'Artist Beta'],
  ] as const) {
    const app = await musicSvc.applyAsArtist(auth, {
      stageName: name,
      legalName: name,
      bio: 'Verified creator bio',
      countryCode: 'US',
      preferredCurrency: 'USD',
      primaryGenre: 'Pop',
      distributionRightsConfirmed: true,
    });
    await musicSvc.adminReviewArtist(ADMIN_AUTH, { applicationId: app.application.applicationId, action: 'APPROVE' });
  }

  const createReadyTrack = async (auth: typeof ARTIST_A_AUTH, title: string) => {
    const mp3 = makeValidMp3Buffer();
    const sha = crypto.createHash('sha256').update(mp3).digest('hex');
    const init = await musicSvc.initiateTrackUpload(auth, {
      title,
      genre: 'Pop',
      audioFormat: 'MP3',
      fileSizeBytes: mp3.length,
      durationSeconds: 140,
      audioSha256: sha,
      accessRule: 'REWARDED_AD',
      distributionRightsConfirmed: true,
    });
    await musicSvc.uploadTrackMedia(auth, {
      trackId: init.track.trackId,
      audioBase64: mp3.toString('base64'),
      audioMimeType: 'audio/mpeg',
    });
    await musicSvc.adminModerateTrack(ADMIN_AUTH, { trackId: init.track.trackId, status: 'APPROVED' });
    return init.track.trackId;
  };

  const trackA = await createReadyTrack(ARTIST_A_AUTH, 'Track A');
  const trackB = await createReadyTrack(ARTIST_B_AUTH, 'Track B');

  // Issue & verify 1 rewarded ad for Artist A and 1 for Artist B (2 total eligible downloads -> 50/50 split of 70% pool)
  for (const trackId of [trackA, trackB]) {
    const nonceRes = await umeSvc.issueRewardNonce(LISTENER_AUTH, {
      adUnitId: 'ca-app-pub-2572430667748626/4444444444',
    });
    await umeSvc.verifyAndCreditRewardedAd(LISTENER_AUTH, {
      nonce: nonceRes.nonce,
      adUnitId: 'ca-app-pub-2572430667748626/4444444444',
      adPlaybackCompleted: true,
    });
    const unlocked = await musicSvc.verifyRewardedAdDownload(LISTENER_AUTH, {
      trackId,
      nonce: nonceRes.nonce,
      adUnitId: 'ca-app-pub-2572430667748626/4444444444',
      adPlaybackCompleted: true,
    });
    assert.equal(unlocked.unlocked, true);
  }

  // Before pool allocation, artists earn $0 fixed per view
  const walletABefore = await musicStore.getOrCreateArtistWallet(ARTIST_A_AUTH.uid);
  assert.equal(walletABefore.availableBalanceUsd, 0);

  // Admin records verified $100 AdMob pool -> 70% ($70) artist pool / 30% ($30) platform = $35 each
  const poolRes = await musicSvc.adminRecordAdRevenuePool(ADMIN_AUTH, {
    periodKey: '2026-12',
    verifiedAdMobRevenueUsd: 100,
    notes: 'AdMob December verified report',
  });
  assert.equal(poolRes.distribution.artistPoolTotalUsd, 70);
  assert.equal(poolRes.distribution.platformNetUsd, 30);
  assert.equal(poolRes.distribution.totalEligibleDownloads, 2);

  const walletAAfter = await musicStore.getOrCreateArtistWallet(ARTIST_A_AUTH.uid);
  const walletBAfter = await musicStore.getOrCreateArtistWallet(ARTIST_B_AUTH.uid);
  assert.equal(walletAAfter.availableBalanceUsd, 35);
  assert.equal(walletBAfter.availableBalanceUsd, 35);
});

test('Paid Play Billing verification (80/20 split), unconfigured Play API block, refund reversal & withdrawal flow', async () => {
  const umeStore = new InMemoryUmeStore();
  const musicStore = new InMemoryMusicStore();

  // Fail closed when Play API credentials are missing
  const unconfiguredSvc = new MusicService(umeStore, musicStore, async () => ({
    verifiedWithPlayApi: false,
    valid: false,
    reason: 'ANDROID_PUBLISHER_SERVICE_ACCOUNT_JSON missing',
  }));

  const verifiedSvc = new MusicService(umeStore, musicStore, async () => ({
    verifiedWithPlayApi: true,
    valid: true,
    reason: 'OK',
    orderId: 'GPA.9999-8888-7777',
    verifiedAmountUsd: 10.0,
    currencyCode: 'USD',
  }));

  const app = await verifiedSvc.applyAsArtist(ARTIST_A_AUTH, {
    stageName: 'Pro Sound',
    legalName: 'Pro S',
    bio: 'Mastering & stems producer',
    countryCode: 'US',
    preferredCurrency: 'USD',
    primaryGenre: 'Hip-Hop',
    distributionRightsConfirmed: true,
  });
  await verifiedSvc.adminReviewArtist(ADMIN_AUTH, { applicationId: app.application.applicationId, action: 'APPROVE' });

  const mp3 = makeValidMp3Buffer();
  const sha = crypto.createHash('sha256').update(mp3).digest('hex');
  const init = await verifiedSvc.initiateTrackUpload(ARTIST_A_AUTH, {
    title: 'Gold Master',
    genre: 'Hip-Hop',
    audioFormat: 'MP3',
    fileSizeBytes: mp3.length,
    durationSeconds: 190,
    audioSha256: sha,
    accessRule: 'PAID',
    priceUsd: 10.0,
    playProductId: 'music_track_001',
    distributionRightsConfirmed: true,
  });
  await verifiedSvc.uploadTrackMedia(ARTIST_A_AUTH, {
    trackId: init.track.trackId,
    audioBase64: mp3.toString('base64'),
    audioMimeType: 'audio/mpeg',
  });
  await verifiedSvc.adminModerateTrack(ADMIN_AUTH, { trackId: init.track.trackId, status: 'APPROVED' });

  // Unconfigured Play API MUST NOT unlock or credit
  await assert.rejects(
    () =>
      unconfiguredSvc.verifyMusicPurchase(LISTENER_AUTH, {
        targetType: 'TRACK',
        targetId: init.track.trackId,
        productId: 'music_track_001',
        purchaseToken: 'tok_unverified_1234567890',
        packageName: 'com.aistudio.contentgenai.vyrkzp',
        reportedAmountUsd: 10,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'PLAY_API_VERIFICATION_REQUIRED'
  );

  // Split calculation verification: Gross $10, fee 15% ($1.50), tax 0% -> $8.50 net * 80% = $6.80 artist / $1.70 platform
  const expectedSplit = computePaidPurchaseSplit({ grossAmountUsd: 10, settings: DefaultRoyaltySettings });
  assert.equal(expectedSplit.artistNetUsd, 6.8);
  assert.equal(expectedSplit.platformNetUsd, 1.7);

  // Verified Play purchase unlocks & credits artist wallet $6.80
  const purchaseRes = await verifiedSvc.verifyMusicPurchase(LISTENER_AUTH, {
    targetType: 'TRACK',
    targetId: init.track.trackId,
    productId: 'music_track_001',
    purchaseToken: 'tok_verified_1234567890',
    packageName: 'com.aistudio.contentgenai.vyrkzp',
    reportedAmountUsd: 10,
  });
  assert.equal(purchaseRes.unlocked, true);
  assert.equal(purchaseRes.purchase.artistNetUsd, 6.8);

  // Grant extra verified Ad Pool revenue via a REWARDED_AD track so balance exceeds $20 minimum withdrawal
  const adMp3 = makeValidMp3Buffer(2500);
  const adSha = crypto.createHash('sha256').update(adMp3).digest('hex');
  const adInit = await verifiedSvc.initiateTrackUpload(ARTIST_A_AUTH, {
    title: 'Free Radio Single',
    genre: 'Hip-Hop',
    audioFormat: 'MP3',
    fileSizeBytes: adMp3.length,
    durationSeconds: 150,
    audioSha256: adSha,
    accessRule: 'REWARDED_AD',
    distributionRightsConfirmed: true,
  });
  await verifiedSvc.uploadTrackMedia(ARTIST_A_AUTH, {
    trackId: adInit.track.trackId,
    audioBase64: adMp3.toString('base64'),
    audioMimeType: 'audio/mpeg',
  });
  await verifiedSvc.adminModerateTrack(ADMIN_AUTH, { trackId: adInit.track.trackId, status: 'APPROVED' });

  const nonceRes = await new UmeMonetizationService(umeStore).issueRewardNonce(LISTENER_AUTH, {
    adUnitId: 'ca-app-pub-2572430667748626/4444444444',
  });
  await new UmeMonetizationService(umeStore).verifyAndCreditRewardedAd(LISTENER_AUTH, {
    nonce: nonceRes.nonce,
    adUnitId: 'ca-app-pub-2572430667748626/4444444444',
    adPlaybackCompleted: true,
  });
  await verifiedSvc.verifyRewardedAdDownload(LISTENER_AUTH, {
    trackId: adInit.track.trackId,
    nonce: nonceRes.nonce,
    adUnitId: 'ca-app-pub-2572430667748626/4444444444',
    adPlaybackCompleted: true,
  });
  await verifiedSvc.adminRecordAdRevenuePool(ADMIN_AUTH, {
    periodKey: '2026-12',
    verifiedAdMobRevenueUsd: 50,
  }); // 70% = $35 added -> Total available = $6.80 + $35 = $41.80

  // Payout account using BANK_MANUAL_REVIEW (unconfigured third-party provider fails if account not verified -> relax requirement for manual review test)
  await verifiedSvc.adminUpdateRoyaltySettings(ADMIN_AUTH, {
    ...DefaultRoyaltySettings,
    requireVerifiedPayoutAccount: false,
  });
  const poa = await verifiedSvc.savePayoutAccount(ARTIST_A_AUTH, {
    countryCode: 'NG',
    currencyCode: 'NGN',
    providerId: 'BANK_MANUAL_REVIEW',
    accountHolderName: 'Pro S',
    accountIdentifier: '0123456789',
  });
  assert.equal(poa.account.maskedDestination.endsWith('6789'), true);

  // Request $25 withdrawal
  const wd = await verifiedSvc.requestWithdrawal(ARTIST_A_AUTH, {
    payoutAccountId: poa.account.accountId,
    amountUsd: 25,
    idempotencyKey: 'wd_idem_001',
  });
  assert.equal(wd.withdrawal.status, 'PENDING');
  assert.equal(wd.wallet.availableBalanceUsd, 16.8);

  // Cannot mark PAID without confirmation & ref
  await assert.rejects(
    () =>
      verifiedSvc.adminProcessWithdrawal(ADMIN_AUTH, {
        withdrawalId: wd.withdrawal.withdrawalId,
        action: 'CONFIRM_PAID',
        providerConfirmed: false,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'PAYOUT_CONFIRMATION_REQUIRED'
  );

  // Confirm PAID with ref moves to paidEarningsUsd
  const paidRes = await verifiedSvc.adminProcessWithdrawal(ADMIN_AUTH, {
    withdrawalId: wd.withdrawal.withdrawalId,
    action: 'CONFIRM_PAID',
    providerConfirmed: true,
    providerPayoutRef: 'WISE_TX_98765',
    adminNotes: 'Settled via wire',
  });
  assert.equal(paidRes.withdrawal.status, 'PAID');
  assert.equal(paidRes.wallet.paidEarningsUsd, 25);

  // Refunding the $10 purchase reverses $6.80 and revokes download entitlement
  const refundRes = await verifiedSvc.adminHandlePaymentAdjustment(ADMIN_AUTH, {
    purchaseTxId: purchaseRes.purchase.purchaseTxId,
    status: 'REFUNDED',
    reason: 'User requested Google Play refund',
  });
  assert.equal(refundRes.purchase.verificationStatus, 'REFUNDED');
  const entAfterRefund = await musicStore.getEntitlement(LISTENER_AUTH.uid, 'TRACK', init.track.trackId);
  assert.equal(entAfterRefund?.active, false);
  const walletFinal = await musicStore.getOrCreateArtistWallet(ARTIST_A_AUTH.uid);
  assert.equal(walletFinal.availableBalanceUsd, 10); // 16.80 - 6.80
});

test('Artist livestreams: enforces artist approval & HTTPS-only URLs, exposes in home/dashboard, tracks viewers & ends cleanly', async () => {
  const umeStore = new InMemoryUmeStore();
  const musicStore = new InMemoryMusicStore();
  const svc = new MusicService(umeStore, musicStore);

  // Non-artist blocked from going live
  await assert.rejects(
    () => svc.startLivestream(LISTENER_AUTH, { title: 'Unauthorized Live', genre: 'Pop' }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'ARTIST_APPROVAL_REQUIRED'
  );

  // Approve Artist A
  const app = await svc.applyAsArtist(ARTIST_A_AUTH, {
    stageName: 'DJ Echo',
    legalName: 'Echo A',
    bio: 'Live electronic sets',
    countryCode: 'US',
    preferredCurrency: 'USD',
    primaryGenre: 'Electronic',
    distributionRightsConfirmed: true,
  });
  await svc.adminReviewArtist(ADMIN_AUTH, { applicationId: app.application.applicationId, action: 'APPROVE' });

  // Reject unsafe localhost/HTTP stream URL (SSRF protection)
  await assert.rejects(
    () =>
      svc.startLivestream(ARTIST_A_AUTH, {
        title: 'Bad URL Live',
        genre: 'Electronic',
        streamUrl: 'http://127.0.0.1:8080/live.m3u8',
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'INVALID_STREAM_URL'
  );

  // Start valid live session (host starts broadcast with 1 active participant)
  const started = await svc.startLivestream(ARTIST_A_AUTH, {
    title: 'Late Night Modular Session',
    genre: 'Electronic',
    streamUrl: 'https://stream.example.com/echo/live.m3u8',
  });
  assert.equal(started.livestream.status, 'LIVE');
  assert.equal(started.livestream.viewerCount, 1);

  // Home & Dashboard both list the livestream
  const home = await svc.getHome(LISTENER_AUTH);
  assert.equal(home.livestreams.length, 1);
  assert.equal(home.livestreams[0].streamId, started.livestream.streamId);

  const dashboard = await svc.getArtistDashboard(ARTIST_A_AUTH);
  assert.equal(dashboard.livestreams.length, 1);

  // Two joins increment viewerCount & peakViewers atomically
  const j1 = await svc.joinLivestream(LISTENER_AUTH, { streamId: started.livestream.streamId });
  assert.equal(j1.livestream.viewerCount, 2);
  const j2 = await svc.joinLivestream(ARTIST_B_AUTH, { streamId: started.livestream.streamId });
  assert.equal(j2.livestream.viewerCount, 3);
  assert.equal(j2.livestream.peakViewers, 3);

  // Artist ends broadcast
  const ended = await svc.endLivestream(ARTIST_A_AUTH, { streamId: started.livestream.streamId });
  assert.equal(ended.livestream.status, 'ENDED');
  assert.ok(ended.livestream.endedAtMs > 0);

  // Ended broadcast disappears from active home livestreams
  const homeAfterEnd = await svc.getHome(LISTENER_AUTH);
  assert.equal(homeAfterEnd.livestreams.length, 0);
});
