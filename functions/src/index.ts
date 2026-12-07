import { enableFirebaseTelemetry } from '@genkit-ai/firebase';
import { genkit, z } from 'genkit';
import { googleAI } from '@genkit-ai/googleai';
import { onCallGenkit } from 'firebase-functions/https';
import * as admin from 'firebase-admin';
import { geminiApiKeySecret } from './security/guard';

// Initialize Firebase OpenTelemetry tracing and metrics for Cloud Monitoring
enableFirebaseTelemetry();

if (!admin.apps.length) {
  admin.initializeApp();
}

// Initialize Genkit instance with Gemini models
export const ai = genkit({
  plugins: [googleAI()],
  model: googleAI.model('gemini-2.5-flash'),
});

/**
 * Genkit Flow: Generate Multiplatform Viral Social Content
 */
export const generateViralContent = onCallGenkit(
  {
    authPolicy: (auth) => !!auth,
    secrets: [geminiApiKeySecret],
  },
  ai.defineFlow(
    {
      name: 'generateViralContent',
      inputSchema: z.object({
        topic: z.string(),
        platform: z.string().default('TikTok'),
        tone: z.string().default('Viral'),
      }),
      outputSchema: z.object({
        hooks: z.array(z.string()),
        caption: z.string(),
        hashtags: z.array(z.string()),
        cta: z.string(),
      }),
    },
    async (input) => {
      const response = await ai.generate({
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
          schema: z.object({
            hooks: z.array(z.string()),
            caption: z.string(),
            hashtags: z.array(z.string()),
            cta: z.string(),
          }),
        },
      });

      if (!response.output) {
        throw new Error('Gemini did not return structured viral content output.');
      }
      return response.output;
    }
  )
);

/**
 * Genkit Flow: Generate Scene-by-Scene Video Script
 */
export const generateVideoScript = onCallGenkit(
  {
    authPolicy: (auth) => !!auth,
    secrets: [geminiApiKeySecret],
  },
  ai.defineFlow(
    {
      name: 'generateVideoScript',
      inputSchema: z.object({
        topic: z.string(),
        durationSeconds: z.number().default(30),
      }),
      outputSchema: z.object({
        title: z.string(),
        scenes: z.array(
          z.object({
            sceneNumber: z.number(),
            durationSeconds: z.number(),
            visualDescription: z.string(),
            voiceoverText: z.string(),
            onScreenText: z.string(),
          })
        ),
      }),
    },
    async (input) => {
      const response = await ai.generate({
        prompt: `Write a viral ${input.durationSeconds}-second short-form video script about "${input.topic}".
Include shot directions, punchy voiceover lines, and on-screen text directives.`,
        output: {
          schema: z.object({
            title: z.string(),
            scenes: z.array(
              z.object({
                sceneNumber: z.number(),
                durationSeconds: z.number(),
                visualDescription: z.string(),
                voiceoverText: z.string(),
                onScreenText: z.string(),
              })
            ),
          }),
        },
      });

      if (!response.output) {
        throw new Error('Gemini did not return structured video script output.');
      }
      return response.output;
    }
  )
);

// Social Copy, Scripts, Video Prompts & AI Copilot Cloud Functions
export {
  cgGenerateContentPackage,
  cgGenerateVideoScript,
  cgGenerateVideoPromptPlan,
  cgAiAssistantChat,
} from './content/contentGenerator';

// Universal Monetization Engine (UME 1.0) Cloud Functions
export {
  umeGetUserState,
  getWalletBalance,
  umeGetWalletBalance,
  getTransactionHistory,
  umeGetTransactionHistory,
  issueRewardNonce,
  umeIssueRewardNonce,
  verifyRewardedAd,
  umeVerifyRewardedAd,
  creditReward,
  umeCreditReward,
  purchaseCredits,
  umePurchaseCredits,
  verifyGooglePlayPurchase,
  umeVerifyPlayPurchase,
  umeSyncSubscriptionStatus,
  umeRecordAdEvent,
  umeCheckAndConsumeAiUsage,
  umeCreateAffiliateCampaign,
  umeTrackAffiliateClick,
  umeListAffiliateCampaigns,
  umeAdminRecordAffiliateCommission,
  umeGetRevenueDashboard,
  umeGetAdminOverview,
  umeUpdateMonetizationConfig,
  umeAdminAdjustUser,
  umeAdMobSsvCallback,
  umePlayRtdnWebhook,
} from './monetization/endpoints';

// AI Video Studio Cloud Functions
export {
  vsGetCapabilities,
  vsGenerateStoryboard,
  vsUpdateStoryboard,
  vsApproveStoryboard,
  vsListStoryboards,
  vsCreateVideoJob,
  vsPollVideoJob,
  vsCancelVideoJob,
  vsListVideoJobs,
  vsSynthesizeVoiceover,
  vsListLibrary,
  vsSaveProject,
  vsDeleteProject,
  vsCreateFolder,
  vsDeleteFolder,
  vsRecordExport,
  vsReportContent,
  vsAdminGetDashboard,
  vsAdminSaveProviderConfig,
  vsAdminResolveJob,
  vsAdminResolveReport,
  vsDownloadVideoAsset,
} from './videoStudio/endpoints';

// Artist Music Upload, Streaming & Dual Monetization Cloud Functions
export {
  msGetHome,
  msGetArtistPage,
  msToggleFollow,
  msToggleLike,
  msManagePlaylist,
  msApplyArtist,
  msGetArtistDashboard,
  msUpdateArtistProfile,
  msSaveAlbum,
  msInitiateTrackUpload,
  msUploadTrackMedia,
  msRetryTrackUpload,
  msUpdateTrack,
  msDeleteTrack,
  msRecordStreamEvent,
  msVerifyRewardedDownload,
  msVerifyMusicPurchase,
  msRequestDownload,
  msSavePayoutAccount,
  msRequestWithdrawal,
  msReportContent,
  msAdminGetOverview,
  msAdminReviewArtist,
  msAdminModerateTrack,
  msAdminSaveGenre,
  msAdminUpdateRoyaltySettings,
  msAdminRecordAdRevenuePool,
  msAdminPaymentAdjustment,
  msAdminProcessWithdrawal,
  msAdminResolveReport,
  msStreamAudio,
  msDownloadAudio,
  msGetArtwork,
  msStartLivestream,
  msEndLivestream,
  msListLivestreams,
  msJoinLivestream,
} from './music/endpoints';
