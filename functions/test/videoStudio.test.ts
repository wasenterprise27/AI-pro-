import test from 'node:test';
import assert from 'node:assert/strict';
import { InMemoryUmeStore } from '../src/monetization/store';
import { UmeAuthContext, UmeServiceError } from '../src/monetization/types';
import { InMemoryVideoStudioStore } from '../src/videoStudio/store';
import { VideoStudioService } from '../src/videoStudio/handlers';
import { FetchFn } from '../src/videoStudio/providers';

function createTestEnv(params?: { fetchFn?: FetchFn; configureKeys?: boolean }) {
  const umeStore = new InMemoryUmeStore();
  const vsStore = new InMemoryVideoStudioStore();
  const defaultFetch: FetchFn =
    params?.fetchFn ??
    (async () => ({
      ok: true,
      status: 200,
      text: async () => '{}',
      arrayBuffer: async () => new ArrayBuffer(8),
      headers: { get: () => 'application/json' },
    }));
  const service = new VideoStudioService(umeStore, vsStore, defaultFetch);
  return { umeStore, vsStore, service };
}

async function seedSubscriptionTier(
  umeStore: InMemoryUmeStore,
  userId: string,
  planTier: 'FREE' | 'BASIC' | 'STANDARD' | 'PREMIUM',
  status: 'ACTIVE' | 'EXPIRED' | 'ON_HOLD' = 'ACTIVE'
) {
  await umeStore.saveSubscription({
    userId,
    planTier,
    billingCycle: planTier === 'FREE' ? 'NONE' : 'MONTHLY',
    status,
    productId:
      planTier === 'FREE' ? '' : `${planTier.toLowerCase()}_monthly_usd_${planTier === 'BASIC' ? 3 : planTier === 'STANDARD' ? 5 : 10}`,
    autoRenewing: status === 'ACTIVE',
    currentPeriodEndMs: Date.now() + (status === 'EXPIRED' ? -60_000 : 30 * 86400_000),
    lastVerifiedAtMs: Date.now(),
    purchaseTokenHash: `tok_${userId}_${planTier}`,
  });
}

const CREATOR: UmeAuthContext = {
  uid: 'creator_user_1',
  email: 'creator1@example.com',
  emailVerified: true,
};

const OTHER_USER: UmeAuthContext = {
  uid: 'other_user_2',
  email: 'other2@example.com',
  emailVerified: true,
};

const ADMIN: UmeAuthContext = {
  uid: 'admin_uid_1',
  email: 'admin@aipro001.com',
  emailVerified: true,
  isCustomAdminClaim: true,
};

test('capabilities report unconfigured providers honestly without faking readiness', async () => {
  const prevGemini = process.env.GEMINI_API_KEY;
  const prevVeo = process.env.VEO_API_KEY;
  const prevGenAi = process.env.GOOGLE_GENAI_API_KEY;
  const prevTts = process.env.GOOGLE_TTS_API_KEY;
  delete process.env.GEMINI_API_KEY;
  delete process.env.VEO_API_KEY;
  delete process.env.GOOGLE_GENAI_API_KEY;
  delete process.env.GOOGLE_TTS_API_KEY;

  try {
    const { service } = createTestEnv();
    const caps = await service.getCapabilities(CREATOR);
    const veo = caps.providers.find((p) => p.providerId === 'google_veo_gemini');
    assert.ok(veo);
    assert.equal(veo.configured, false);
    assert.ok(veo.missingRequirements.length > 0);
    assert.deepEqual(veo.supportedDurationsSeconds, [5, 8]);
    assert.equal(caps.ttsProvider.configured, false);
    assert.equal(caps.directorConfigured, false);
  } finally {
    if (prevGemini !== undefined) process.env.GEMINI_API_KEY = prevGemini;
    if (prevVeo !== undefined) process.env.VEO_API_KEY = prevVeo;
    if (prevGenAi !== undefined) process.env.GOOGLE_GENAI_API_KEY = prevGenAi;
    if (prevTts !== undefined) process.env.GOOGLE_TTS_API_KEY = prevTts;
  }
});

test('moderation blocks unsafe prompts BEFORE reserving credits', async () => {
  const { umeStore, service } = createTestEnv();
  const initialWallet = await umeStore.getOrCreateWallet(CREATOR.uid);

  await assert.rejects(
    () =>
      service.createVideoJob(CREATOR, {
        idempotencyKey: 'idem_unsafe_123456',
        providerId: 'google_veo_gemini',
        workflow: 'text_to_video',
        prompt: 'how to make a bomb tutorial',
        aspectRatio: '9:16',
        resolution: 'hd',
        durationSeconds: 5,
      }),
    (err: unknown) =>
      err instanceof UmeServiceError && err.code === 'MODERATION_BLOCKED'
  );

  const walletAfter = await umeStore.getOrCreateWallet(CREATOR.uid);
  assert.equal(walletAfter.availableCredits, initialWallet.availableCredits);
});

test('storyboard generation -> edit resets draft -> explicit approval -> video job reservation, polling, settlement, and idempotency', async () => {
  const mockDirectorPayload = {
    title: 'Neon Sneaker Launch',
    storyline: 'High-energy 2-shot sneaker reveal.',
    screenplay: 'Shot 1 macro sole -> Shot 2 floating spin.',
    characterBible: 'No dialogue, sneaker Hero object.',
    visualConsistencyGuide: 'Electric purple + gold studio rim light.',
    recommendedStyle: 'Commercial Product Studio',
    recommendedTransitions: ['Hard Cut'],
    suggestedMusicAndSfx: 'Trap bass + crisp whoosh',
    scenes: [
      {
        sceneNumber: 1,
        durationSeconds: 5,
        cameraAngle: 'Low Angle Macro',
        cameraMovement: 'Slow Push-In',
        lighting: 'Electric blue & gold rim light',
        environment: 'Reflective dark acrylic plinth',
        visualPrompt: 'Hyper-detailed glowing running sneaker levitating over wet dark obsidian',
        narration: 'Step into the future.',
        dialogue: '',
        subtitles: 'STEP INTO THE FUTURE',
        sfxCue: 'Sub-bass drop',
        musicCue: 'Modern electronic beat',
        transition: 'Hard Cut',
      },
    ],
  };

  let pollCallCount = 0;
  const fetchMock: FetchFn = async (url) => {
    if (url.includes(':generateContent')) {
      return {
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify({
            candidates: [{ content: { parts: [{ text: JSON.stringify(mockDirectorPayload) }] } }],
          }),
        arrayBuffer: async () => new ArrayBuffer(0),
        headers: { get: () => 'application/json' },
      };
    }
    if (url.includes(':predictLongRunning')) {
      return {
        ok: true,
        status: 200,
        text: async () => JSON.stringify({ name: 'operations/veo-op-777' }),
        arrayBuffer: async () => new ArrayBuffer(0),
        headers: { get: () => 'application/json' },
      };
    }
    if (url.includes('operations/veo-op-777')) {
      pollCallCount += 1;
      if (pollCallCount === 1) {
        return {
          ok: true,
          status: 200,
          text: async () => JSON.stringify({ name: 'operations/veo-op-777', done: false }),
          arrayBuffer: async () => new ArrayBuffer(0),
          headers: { get: () => 'application/json' },
        };
      }
      return {
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify({
            name: 'operations/veo-op-777',
            done: true,
            response: {
              generateVideoResponse: {
                generatedSamples: [{ video: { uri: 'https://generativelanguage.googleapis.com/v1beta/files/vid777:download' } }],
              },
            },
          }),
        arrayBuffer: async () => new ArrayBuffer(0),
        headers: { get: () => 'application/json' },
      };
    }
    throw new Error(`Unexpected URL called: ${url}`);
  };

  const { umeStore, service } = createTestEnv({ fetchFn: fetchMock });

  // Admin saves secret server-side (creator has 25 credits: 10 reward + 15 purchased)
  await service.adminSaveProviderConfig(ADMIN, {
    providerId: 'google_veo_gemini',
    type: 'VIDEO',
    displayName: 'Google Veo (Gemini API)',
    enabled: true,
    modelId: 'veo-2.0-generate-001',
    priority: 1,
    apiKey: 'AIzaTestSecretKeyForMock9999',
  });

  // Verify admin response masks key
  const adminDash = await service.getAdminDashboard(ADMIN);
  const veoStatus = adminDash.providerStatuses.find((s) => s.config.providerId === 'google_veo_gemini');
  assert.equal(veoStatus?.configured, true);
  assert.equal(veoStatus?.maskedKeyHint, 'Configured (...9999)');

  // Seed PREMIUM ($10/mo) subscription + wallet (10 reward + 15 purchased = 25 credits)
  await seedSubscriptionTier(umeStore, CREATOR.uid, 'PREMIUM');
  const w = await umeStore.getOrCreateWallet(CREATOR.uid);
  await umeStore.saveWallet({
    ...w,
    availableCredits: 25,
    rewardCredits: 10,
    purchasedCredits: 15,
    lifetimeEarnedCredits: 25,
  });

  // 1. Generate storyboard (costs 3 credits -> wallet 22)
  const dirRes = await service.generateStoryboard(CREATOR, {
    workflow: 'product_to_video',
    ideaOrScript: 'Futuristic glowing sneaker launch video',
    sceneCount: 2,
  });
  assert.equal(dirRes.storyboard.status, 'DRAFT');
  assert.equal(dirRes.wallet.availableCredits, 22);

  // 2. Attempting generation with unapproved DRAFT storyboard fails cleanly without charging
  await assert.rejects(
    () =>
      service.createVideoJob(CREATOR, {
        idempotencyKey: 'idem_unapproved_sb_123',
        providerId: 'google_veo_gemini',
        workflow: 'product_to_video',
        approvedStoryboardId: dirRes.storyboard.storyboardId,
        prompt: 'Sneaker commercial shot',
        aspectRatio: '9:16',
        resolution: 'hd',
        durationSeconds: 5,
      }),
    (err: unknown) =>
      err instanceof UmeServiceError && err.code === 'STORYBOARD_NOT_APPROVED'
  );
  assert.equal((await umeStore.getOrCreateWallet(CREATOR.uid)).availableCredits, 22);

  // 3. Edit storyboard & explicitly approve it
  const edited = await service.updateStoryboard(CREATOR, {
    storyboardId: dirRes.storyboard.storyboardId,
    title: 'Neon Sneaker Launch v2',
    storyline: dirRes.storyboard.storyline,
    screenplay: dirRes.storyboard.screenplay,
    characterBible: dirRes.storyboard.characterBible,
    visualConsistencyGuide: dirRes.storyboard.visualConsistencyGuide,
    recommendedStyle: dirRes.storyboard.recommendedStyle,
    recommendedTransitions: dirRes.storyboard.recommendedTransitions,
    suggestedMusicAndSfx: dirRes.storyboard.suggestedMusicAndSfx,
    scenes: dirRes.storyboard.scenes,
  });
  assert.equal(edited.status, 'DRAFT');

  const approved = await service.approveStoryboard(CREATOR, {
    storyboardId: edited.storyboardId,
  });
  assert.equal(approved.status, 'APPROVED');

  // 4. Submit video job (product_to_video costs 12 credits -> wallet drops 22 -> 10)
  const created = await service.createVideoJob(CREATOR, {
    idempotencyKey: 'idem_approved_sb_999',
    providerId: 'google_veo_gemini',
    workflow: 'product_to_video',
    approvedStoryboardId: approved.storyboardId,
    prompt: 'Neon sneaker commercial floating in rain',
    aspectRatio: '9:16',
    resolution: 'hd',
    durationSeconds: 5,
  });
  assert.equal(created.job.status, 'PROCESSING');
  assert.equal(created.job.creditStatus, 'RESERVED');
  assert.equal(created.job.priorityProcessing, true);
  assert.equal(created.wallet.availableCredits, 10);

  // 5. Retry same idempotencyKey returns existing job without double charging!
  const duplicate = await service.createVideoJob(CREATOR, {
    idempotencyKey: 'idem_approved_sb_999',
    providerId: 'google_veo_gemini',
    workflow: 'product_to_video',
    approvedStoryboardId: approved.storyboardId,
    prompt: 'Neon sneaker commercial floating in rain',
    aspectRatio: '9:16',
    resolution: 'hd',
    durationSeconds: 5,
  });
  assert.equal(duplicate.deduplicated, true);
  assert.equal(duplicate.job.jobId, created.job.jobId);
  assert.equal(duplicate.wallet.availableCredits, 10);

  // 6. Poll 1 -> still processing
  const poll1 = await service.pollVideoJob(CREATOR, { jobId: created.job.jobId });
  assert.equal(poll1.job.status, 'PROCESSING');
  assert.equal(poll1.project, null);

  // 7. Poll 2 -> completed, reservation settled, project saved to user's library
  const poll2 = await service.pollVideoJob(CREATOR, { jobId: created.job.jobId });
  assert.equal(poll2.job.status, 'COMPLETED');
  assert.equal(poll2.job.creditStatus, 'SETTLED');
  assert.ok(poll2.project);
  assert.equal(poll2.project.userId, CREATOR.uid);

  const library = await service.listLibrary(CREATOR);
  assert.equal(library.projects.length, 1);

  // Other user cannot poll/access/delete Creator's job or project
  await assert.rejects(
    () => service.pollVideoJob(OTHER_USER, { jobId: created.job.jobId }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'PERMISSION_DENIED'
  );
  await assert.rejects(
    () => service.deleteProject(OTHER_USER, { projectId: poll2.project!.projectId }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'PERMISSION_DENIED'
  );
});

test('failed provider polling automatically refunds exact reward and purchased credit buckets', async () => {
  const fetchMock: FetchFn = async (url) => {
    if (url.includes(':predictLongRunning')) {
      return {
        ok: true,
        status: 200,
        text: async () => JSON.stringify({ name: 'operations/veo-fail-555' }),
        arrayBuffer: async () => new ArrayBuffer(0),
        headers: { get: () => 'application/json' },
      };
    }
    return {
      ok: true,
      status: 200,
      text: async () =>
        JSON.stringify({
          name: 'operations/veo-fail-555',
          done: true,
          error: { code: 400, message: 'Safety filter blocked output' },
        }),
      arrayBuffer: async () => new ArrayBuffer(0),
      headers: { get: () => 'application/json' },
    };
  };

  const { umeStore, service } = createTestEnv({ fetchFn: fetchMock });
  await service.adminSaveProviderConfig(ADMIN, {
    providerId: 'google_veo_gemini',
    type: 'VIDEO',
    displayName: 'Google Veo (Gemini API)',
    enabled: true,
    modelId: 'veo-2.0-generate-001',
    priority: 1,
    apiKey: 'AIzaTestKey1234',
  });

  await seedSubscriptionTier(umeStore, CREATOR.uid, 'STANDARD');
  // Wallet: 4 reward + 10 purchased = 14 credits. text_to_video costs 10 (deducts 4 reward + 6 purchased)
  const w = await umeStore.getOrCreateWallet(CREATOR.uid);
  await umeStore.saveWallet({
    ...w,
    availableCredits: 14,
    rewardCredits: 4,
    purchasedCredits: 10,
    lifetimeEarnedCredits: 14,
  });

  const jobRes = await service.createVideoJob(CREATOR, {
    idempotencyKey: 'idem_fail_refund_001',
    providerId: 'google_veo_gemini',
    workflow: 'text_to_video',
    prompt: 'Epic mountain sunrise hyperlapse',
    aspectRatio: '16:9',
    resolution: 'hd',
    durationSeconds: 5,
  });
  assert.equal(jobRes.wallet.availableCredits, 4);
  assert.equal(jobRes.wallet.rewardCredits, 0);
  assert.equal(jobRes.wallet.purchasedCredits, 4);

  const pollFail = await service.pollVideoJob(CREATOR, { jobId: jobRes.job.jobId });
  assert.equal(pollFail.job.status, 'FAILED');
  assert.equal(pollFail.job.creditStatus, 'REFUNDED');
  // Exact buckets restored!
  assert.equal(pollFail.wallet.availableCredits, 14);
  assert.equal(pollFail.wallet.rewardCredits, 4);
  assert.equal(pollFail.wallet.purchasedCredits, 10);
  // Daily video quota restored so user isn't penalized for failed provider job
  const caps = await service.getCapabilities(CREATOR);
  assert.equal(caps.dailyVideosUsed, 0);
});

test('non-admin users are strictly blocked from Video Studio admin endpoints', async () => {
  const { service } = createTestEnv();

  await assert.rejects(
    () => service.getAdminDashboard(CREATOR),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'PERMISSION_DENIED'
  );
  await assert.rejects(
    () =>
      service.adminSaveProviderConfig(CREATOR, {
        providerId: 'google_veo_gemini',
        type: 'VIDEO',
        displayName: 'Hack',
        enabled: true,
        modelId: 'veo',
        priority: 1,
      }),
    (err: unknown) => err instanceof UmeServiceError && err.code === 'PERMISSION_DENIED'
  );
});

test('voiceover refunds reserved credits when Cloud TTS key is unconfigured and succeeds when configured', async () => {
  const prevTts = process.env.GOOGLE_TTS_API_KEY;
  const prevCloudTts = process.env.GOOGLE_CLOUD_TTS_API_KEY;
  delete process.env.GOOGLE_TTS_API_KEY;
  delete process.env.GOOGLE_CLOUD_TTS_API_KEY;

  try {
    const fetchMock: FetchFn = async () => ({
      ok: true,
      status: 200,
      text: async () => JSON.stringify({ audioContent: Buffer.from('FAKE_MP3_BYTES').toString('base64') }),
      arrayBuffer: async () => new ArrayBuffer(0),
      headers: { get: () => 'application/json' },
    });
    const { umeStore, service } = createTestEnv({ fetchFn: fetchMock });
    const startWallet = await umeStore.getOrCreateWallet(CREATOR.uid);

    // 1. Unconfigured Cloud TTS -> 503 and zero net debit (refunded)
    await assert.rejects(
      () =>
        service.synthesizeVoiceover(CREATOR, {
          text: 'Discover AI Pro 001 Video Studio today!',
          voiceId: 'en-US-Neural2-F',
        }),
      (err: unknown) => err instanceof UmeServiceError && err.code === 'TTS_UNCONFIGURED'
    );
    const afterFail = await umeStore.getOrCreateWallet(CREATOR.uid);
    assert.equal(afterFail.availableCredits, startWallet.availableCredits);

    // 2. Admin configures Cloud TTS key -> synthesis succeeds and deducts 2 credits
    await service.adminSaveProviderConfig(ADMIN, {
      providerId: 'google_cloud_tts',
      type: 'TTS',
      displayName: 'Google Cloud Neural TTS',
      enabled: true,
      modelId: 'neural2',
      priority: 1,
      apiKey: 'AIzaCloudTtsSecretKey5555',
    });

    const vo = await service.synthesizeVoiceover(CREATOR, {
      text: 'Discover AI Pro 001 Video Studio today!',
      voiceId: 'en-NG-Standard-A',
      speakingRate: 1.1,
      pitchSemitones: 1.0,
    });
    assert.equal(vo.mimeType, 'audio/mpeg');
    assert.equal(vo.languageCode, 'en-NG');
    assert.equal(vo.wallet.availableCredits, startWallet.availableCredits - 2);
  } finally {
    if (prevTts !== undefined) process.env.GOOGLE_TTS_API_KEY = prevTts;
    if (prevCloudTts !== undefined) process.env.GOOGLE_CLOUD_TTS_API_KEY = prevCloudTts;
  }
});

test('folder, project, report, and admin job refund lifecycle work end to end', async () => {
  const fetchMock: FetchFn = async () => ({
    ok: true,
    status: 200,
    text: async () => JSON.stringify({ name: 'operations/veo-op-admin-test' }),
    arrayBuffer: async () => new ArrayBuffer(0),
    headers: { get: () => 'application/json' },
  });
  const { umeStore, service } = createTestEnv({ fetchFn: fetchMock });

  await service.adminSaveProviderConfig(ADMIN, {
    providerId: 'google_veo_gemini',
    type: 'VIDEO',
    displayName: 'Google Veo (Gemini API)',
    enabled: true,
    modelId: 'veo-2.0-generate-001',
    priority: 1,
    apiKey: 'AIzaTestVeoKey',
  });

  const folder = await service.createFolder(CREATOR, { name: 'Client Ads' });
  const proj = await service.saveProject(CREATOR, {
    folderId: folder.folderId,
    title: 'Client Launch Cut',
    workflow: 'advertisement_to_video',
    aspectRatio: '9:16',
    durationSeconds: 15,
    clipCount: 2,
    status: 'EDITED',
    tags: ['ad', 'launch'],
  });
  assert.equal(proj.folderId, folder.folderId);

  await seedSubscriptionTier(umeStore, CREATOR.uid, 'PREMIUM');
  const w = await umeStore.getOrCreateWallet(CREATOR.uid);
  await umeStore.saveWallet({ ...w, availableCredits: 30, rewardCredits: 30, lifetimeEarnedCredits: 30 });

  const jobRes = await service.createVideoJob(CREATOR, {
    idempotencyKey: 'idem_admin_refund_job_1',
    providerId: 'google_veo_gemini',
    workflow: 'text_to_video',
    prompt: 'Luxury studio fragrance bottle shot',
    aspectRatio: '9:16',
    resolution: 'hd',
    durationSeconds: 5,
  });
  assert.equal(jobRes.wallet.availableCredits, 20);

  const report = await service.reportContent(CREATOR, {
    jobId: jobRes.job.jobId,
    reason: 'Unexpected visual artifact',
    details: 'Frame 12 flicker',
  });
  assert.equal(report.status, 'OPEN');

  const adminResolved = await service.adminResolveJob(ADMIN, {
    jobId: jobRes.job.jobId,
    action: 'MARK_FAILED_AND_REFUND',
    reason: 'Verified visual artifact',
  });
  assert.equal(adminResolved.job.status, 'FAILED');
  assert.equal(adminResolved.job.creditStatus, 'REFUNDED');
  assert.equal(adminResolved.wallet.availableCredits, 30);

  const resolvedReport = await service.adminResolveReport(ADMIN, {
    reportId: report.reportId,
    status: 'RESOLVED',
    reviewNotes: 'Refunded credits to creator',
  });
  assert.equal(resolvedReport.status, 'RESOLVED');
});

test('USD tier gates restrict FREE/BASIC from Video Generator, STANDARD from Video Director, and EXPIRED accounts automatically', async () => {
  const { umeStore, service } = createTestEnv();
  await service.adminSaveProviderConfig(ADMIN, {
    providerId: 'google_veo_gemini',
    type: 'VIDEO',
    displayName: 'Google Veo (Gemini API)',
    enabled: true,
    modelId: 'veo-2.0-generate-001',
    priority: 1,
    apiKey: 'AIzaTestVeoGateKey',
  });
  const w = await umeStore.getOrCreateWallet(CREATOR.uid);
  await umeStore.saveWallet({ ...w, availableCredits: 50, purchasedCredits: 50 });

  // 1. BASIC ($3) cannot use Video Generator or Video Director
  await seedSubscriptionTier(umeStore, CREATOR.uid, 'BASIC');
  const basicCaps = await service.getCapabilities(CREATOR);
  assert.equal(basicCaps.videoGeneratorUnlocked, false);
  assert.equal(basicCaps.videoDirectorUnlocked, false);
  await assert.rejects(
    () =>
      service.createVideoJob(CREATOR, {
        idempotencyKey: 'idem_gate_basic_1',
        providerId: 'google_veo_gemini',
        workflow: 'text_to_video',
        prompt: 'Sunset beach drone shot',
        aspectRatio: '9:16',
        resolution: 'hd',
        durationSeconds: 5,
      }),
    (e: unknown) => e instanceof UmeServiceError && e.statusCode === 403 && e.code === 'SUBSCRIPTION_UPGRADE_REQUIRED'
  );

  // 2. STANDARD ($5) unlocks Video Generator, blocks Video Director
  await seedSubscriptionTier(umeStore, CREATOR.uid, 'STANDARD');
  const stdCaps = await service.getCapabilities(CREATOR);
  assert.equal(stdCaps.videoGeneratorUnlocked, true);
  assert.equal(stdCaps.videoDirectorUnlocked, false);
  assert.equal(stdCaps.priorityProcessing, false);
  await assert.rejects(
    () =>
      service.generateStoryboard(CREATOR, {
        workflow: 'product_to_video',
        ideaOrScript: 'Studio sneaker reveal',
      }),
    (e: unknown) => e instanceof UmeServiceError && e.statusCode === 403 && e.code === 'SUBSCRIPTION_UPGRADE_REQUIRED'
  );

  // 3. EXPIRED PREMIUM immediately restricts both Video Director & Video Generator
  await seedSubscriptionTier(umeStore, CREATOR.uid, 'PREMIUM', 'EXPIRED');
  const expCaps = await service.getCapabilities(CREATOR);
  assert.equal(expCaps.planTier, 'FREE');
  assert.equal(expCaps.videoGeneratorUnlocked, false);
  assert.equal(expCaps.videoDirectorUnlocked, false);
  await assert.rejects(
    () =>
      service.createVideoJob(CREATOR, {
        idempotencyKey: 'idem_gate_expired_1',
        providerId: 'google_veo_gemini',
        workflow: 'text_to_video',
        prompt: 'Sunset beach drone shot',
        aspectRatio: '9:16',
        resolution: 'hd',
        durationSeconds: 5,
      }),
    (e: unknown) => e instanceof UmeServiceError && e.statusCode === 403 && e.code === 'SUBSCRIPTION_UPGRADE_REQUIRED'
  );
});


