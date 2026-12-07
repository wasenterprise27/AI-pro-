import { z } from 'zod';

export type VideoWorkflow =
  | 'text_to_video'
  | 'image_to_video'
  | 'script_to_video'
  | 'product_to_video'
  | 'advertisement_to_video'
  | 'story_to_video';

export type VideoAspectRatio = '9:16' | '16:9' | '1:1';
export type VideoResolution = 'standard' | 'hd' | 'full_hd';
export type VideoJobStatus =
  | 'QUEUED'
  | 'PROCESSING'
  | 'COMPLETED'
  | 'FAILED'
  | 'CANCELLED'
  | 'MODERATION_BLOCKED';

export interface VideoProviderCapability {
  providerId: string;
  displayName: string;
  modelId: string;
  enabled: boolean;
  configured: boolean;
  priority: number;
  missingRequirements: string[];
  supportedWorkflows: VideoWorkflow[];
  supportedDurationsSeconds: number[];
  supportedAspectRatios: VideoAspectRatio[];
  supportedResolutions: VideoResolution[];
  supportedCameraMotions: string[];
  supportedStyles: string[];
  durationConstraintNote: string;
}

export interface VoicePresetInfo {
  voiceId: string;
  displayName: string;
  languageCode: string;
  regionLabel: string;
  gender: 'FEMALE' | 'MALE' | 'NEUTRAL';
}

export interface TtsProviderCapability {
  providerId: string;
  displayName: string;
  enabled: boolean;
  configured: boolean;
  missingRequirements: string[];
  voices: VoicePresetInfo[];
  supportedControls: {
    speed: boolean;
    pitch: boolean;
    style: boolean;
    pauses: boolean;
  };
}

export interface StoryboardScene {
  sceneNumber: number;
  durationSeconds: number;
  cameraAngle: string;
  cameraMovement: string;
  lighting: string;
  environment: string;
  visualPrompt: string;
  narration: string;
  dialogue: string;
  subtitles: string;
  sfxCue: string;
  musicCue: string;
  transition: string;
}

export interface VideoStoryboard {
  storyboardId: string;
  userId: string;
  workflow: VideoWorkflow;
  title: string;
  sourcePrompt: string;
  storyline: string;
  screenplay: string;
  characterBible: string;
  visualConsistencyGuide: string;
  recommendedStyle: string;
  recommendedTransitions: string[];
  suggestedMusicAndSfx: string;
  scenes: StoryboardScene[];
  status: 'DRAFT' | 'APPROVED';
  approvedAtMs: number;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface VideoJob {
  jobId: string;
  userId: string;
  idempotencyKey: string;
  workflow: VideoWorkflow;
  providerId: string;
  providerModel: string;
  providerJobName: string;
  approvedStoryboardId: string;
  prompt: string;
  compiledPrompt: string;
  style: string;
  cameraMotion: string;
  aspectRatio: VideoAspectRatio;
  resolution: VideoResolution;
  durationSeconds: number;
  inputImageMimeType: string;
  status: VideoJobStatus;
  progressPercent: number;
  retryCount: number;
  maxRetries: number;
  creditCost: number;
  reservationId: string;
  creditStatus: 'RESERVED' | 'SETTLED' | 'REFUNDED';
  priorityProcessing?: boolean;
  providerAssetUri: string;
  outputVideoUrl: string;
  thumbnailUrl: string;
  projectId: string;
  errorCode: string;
  errorMessage: string;
  createdAtMs: number;
  updatedAtMs: number;
  completedAtMs: number;
}

export interface VideoProject {
  projectId: string;
  userId: string;
  folderId: string;
  title: string;
  workflow: VideoWorkflow;
  providerId: string;
  jobId: string;
  storyboardId: string;
  videoUrl: string;
  voiceoverUrl: string;
  thumbnailUrl: string;
  aspectRatio: VideoAspectRatio;
  durationSeconds: number;
  clipCount: number;
  exportedCount: number;
  status: 'GENERATED' | 'EDITED' | 'EXPORTED';
  tags: string[];
  createdAtMs: number;
  updatedAtMs: number;
}

export interface VideoFolder {
  folderId: string;
  userId: string;
  name: string;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface ReportedContentRecord {
  reportId: string;
  userId: string;
  jobId: string;
  projectId: string;
  reason: string;
  details: string;
  status: 'OPEN' | 'RESOLVED' | 'DISMISSED';
  reviewedByUid: string;
  reviewNotes: string;
  createdAtMs: number;
  resolvedAtMs: number;
}

export interface ProviderConfigRecord {
  providerId: string;
  type: 'VIDEO' | 'TTS';
  displayName: string;
  enabled: boolean;
  modelId: string;
  endpointOverride: string;
  priority: number;
  updatedAtMs: number;
  updatedByUid: string;
}

export interface ProviderSecretRecord {
  providerId: string;
  apiKey: string;
  projectId: string;
  location: string;
  updatedAtMs: number;
  updatedByUid: string;
}

export interface ProviderUsageStat {
  statId: string;
  providerId: string;
  dateKey: string;
  jobsCreated: number;
  jobsSucceeded: number;
  jobsFailed: number;
  creditsSettled: number;
  creditsRefunded: number;
  updatedAtMs: number;
}

// --- Zod Input Schemas ---

export const WorkflowSchema = z.enum([
  'text_to_video',
  'image_to_video',
  'script_to_video',
  'product_to_video',
  'advertisement_to_video',
  'story_to_video',
]);

export const AspectRatioSchema = z.enum(['9:16', '16:9', '1:1']);
export const ResolutionSchema = z.enum(['standard', 'hd', 'full_hd']);

export const StoryboardSceneSchema = z.object({
  sceneNumber: z.number().int().min(1).max(30),
  durationSeconds: z.number().int().min(2).max(15),
  cameraAngle: z.string().min(2).max(120),
  cameraMovement: z.string().min(2).max(120),
  lighting: z.string().min(2).max(160),
  environment: z.string().min(2).max(200),
  visualPrompt: z.string().min(4).max(1200),
  narration: z.string().max(600),
  dialogue: z.string().max(600),
  subtitles: z.string().max(300),
  sfxCue: z.string().max(200),
  musicCue: z.string().max(200),
  transition: z.string().max(80),
});

export const GenerateStoryboardSchema = z.object({
  workflow: WorkflowSchema.default('text_to_video'),
  ideaOrScript: z.string().min(4).max(3000),
  productDetails: z.string().max(1500).optional().default(''),
  targetAudience: z.string().max(240).optional().default('Social media creators'),
  tone: z.string().max(80).optional().default('Cinematic & Engaging'),
  sceneCount: z.number().int().min(2).max(8).optional().default(4),
  aspectRatio: AspectRatioSchema.optional().default('9:16'),
  idempotencyKey: z.string().min(8).max(120).optional(),
});

export const UpdateStoryboardSchema = z.object({
  storyboardId: z.string().min(4).max(128),
  title: z.string().min(2).max(160),
  storyline: z.string().min(2).max(2000),
  screenplay: z.string().min(2).max(4000),
  characterBible: z.string().max(2000),
  visualConsistencyGuide: z.string().max(2000),
  recommendedStyle: z.string().max(160),
  recommendedTransitions: z.array(z.string().max(80)).max(8),
  suggestedMusicAndSfx: z.string().max(400),
  scenes: z.array(StoryboardSceneSchema).min(1).max(12),
});

export const ApproveStoryboardSchema = z.object({
  storyboardId: z.string().min(4).max(128),
});

export const CreateVideoJobSchema = z.object({
  idempotencyKey: z.string().min(8).max(120),
  providerId: z.string().min(2).max(64),
  workflow: WorkflowSchema,
  prompt: z.string().min(4).max(3000),
  approvedStoryboardId: z.string().max(128).optional().default(''),
  style: z.string().max(120).optional().default('Cinematic Realism'),
  cameraMotion: z.string().max(120).optional().default('Smooth Tracking'),
  aspectRatio: AspectRatioSchema.default('9:16'),
  resolution: ResolutionSchema.default('hd'),
  durationSeconds: z.number().int().min(2).max(60),
  productDetails: z.string().max(1500).optional().default(''),
  referenceImageBase64: z.string().max(6_000_000).optional().default(''),
  referenceImageMimeType: z.string().max(64).optional().default(''),
});

export const JobIdSchema = z.object({
  jobId: z.string().min(4).max(128),
});

export const SynthesizeVoiceoverSchema = z.object({
  text: z.string().min(2).max(2500),
  voiceId: z.string().min(3).max(64).default('en-US-Neural2-F'),
  speakingRate: z.number().min(0.5).max(2.0).optional().default(1.0),
  pitchSemitones: z.number().min(-10).max(10).optional().default(0.0),
  idempotencyKey: z.string().min(8).max(120).optional(),
});

export const SaveProjectSchema = z.object({
  projectId: z.string().max(128).optional(),
  folderId: z.string().max(128).optional().default(''),
  title: z.string().min(2).max(160),
  workflow: WorkflowSchema.optional().default('text_to_video'),
  providerId: z.string().max(64).optional().default(''),
  jobId: z.string().max(128).optional().default(''),
  storyboardId: z.string().max(128).optional().default(''),
  videoUrl: z.string().max(1000).optional().default(''),
  voiceoverUrl: z.string().max(1000).optional().default(''),
  thumbnailUrl: z.string().max(1000).optional().default(''),
  aspectRatio: AspectRatioSchema.optional().default('9:16'),
  durationSeconds: z.number().int().min(0).max(600).optional().default(0),
  clipCount: z.number().int().min(0).max(100).optional().default(1),
  status: z.enum(['GENERATED', 'EDITED', 'EXPORTED']).optional().default('EDITED'),
  tags: z.array(z.string().max(40)).max(12).optional().default([]),
});

export const DeleteProjectSchema = z.object({
  projectId: z.string().min(4).max(128),
});

export const CreateFolderSchema = z.object({
  name: z.string().min(1).max(80),
});

export const DeleteFolderSchema = z.object({
  folderId: z.string().min(4).max(128),
});

export const RecordExportSchema = z.object({
  projectId: z.string().min(4).max(128),
  idempotencyKey: z.string().min(8).max(120).optional(),
});

export const ReportContentSchema = z.object({
  jobId: z.string().max(128).optional().default(''),
  projectId: z.string().max(128).optional().default(''),
  reason: z.string().min(3).max(120),
  details: z.string().max(1000).optional().default(''),
});

export const AdminSaveProviderConfigSchema = z.object({
  providerId: z.enum(['google_veo_gemini', 'vertex_veo', 'runway_ml', 'google_cloud_tts', 'gemini_director']),
  type: z.enum(['VIDEO', 'TTS']),
  displayName: z.string().min(2).max(80),
  enabled: z.boolean(),
  modelId: z.string().min(2).max(120),
  endpointOverride: z.string().max(300).optional().default(''),
  priority: z.number().int().min(1).max(100).optional().default(1),
  apiKey: z.string().max(512).optional(),
  projectId: z.string().max(128).optional(),
  location: z.string().max(64).optional(),
});

export const AdminResolveJobSchema = z.object({
  jobId: z.string().min(4).max(128),
  action: z.enum(['RETRY', 'MARK_FAILED_AND_REFUND']),
  reason: z.string().max(300).optional().default('Admin intervention'),
});

export const AdminResolveReportSchema = z.object({
  reportId: z.string().min(4).max(128),
  status: z.enum(['RESOLVED', 'DISMISSED']),
  reviewNotes: z.string().max(400).optional().default('Reviewed by administrator'),
});
