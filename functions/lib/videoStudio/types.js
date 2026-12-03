"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.AdminResolveReportSchema = exports.AdminResolveJobSchema = exports.AdminSaveProviderConfigSchema = exports.ReportContentSchema = exports.RecordExportSchema = exports.DeleteFolderSchema = exports.CreateFolderSchema = exports.DeleteProjectSchema = exports.SaveProjectSchema = exports.SynthesizeVoiceoverSchema = exports.JobIdSchema = exports.CreateVideoJobSchema = exports.ApproveStoryboardSchema = exports.UpdateStoryboardSchema = exports.GenerateStoryboardSchema = exports.StoryboardSceneSchema = exports.ResolutionSchema = exports.AspectRatioSchema = exports.WorkflowSchema = void 0;
const zod_1 = require("zod");
// --- Zod Input Schemas ---
exports.WorkflowSchema = zod_1.z.enum([
    'text_to_video',
    'image_to_video',
    'script_to_video',
    'product_to_video',
    'advertisement_to_video',
    'story_to_video',
]);
exports.AspectRatioSchema = zod_1.z.enum(['9:16', '16:9', '1:1']);
exports.ResolutionSchema = zod_1.z.enum(['standard', 'hd', 'full_hd']);
exports.StoryboardSceneSchema = zod_1.z.object({
    sceneNumber: zod_1.z.number().int().min(1).max(30),
    durationSeconds: zod_1.z.number().int().min(2).max(15),
    cameraAngle: zod_1.z.string().min(2).max(120),
    cameraMovement: zod_1.z.string().min(2).max(120),
    lighting: zod_1.z.string().min(2).max(160),
    environment: zod_1.z.string().min(2).max(200),
    visualPrompt: zod_1.z.string().min(4).max(1200),
    narration: zod_1.z.string().max(600),
    dialogue: zod_1.z.string().max(600),
    subtitles: zod_1.z.string().max(300),
    sfxCue: zod_1.z.string().max(200),
    musicCue: zod_1.z.string().max(200),
    transition: zod_1.z.string().max(80),
});
exports.GenerateStoryboardSchema = zod_1.z.object({
    workflow: exports.WorkflowSchema.default('text_to_video'),
    ideaOrScript: zod_1.z.string().min(4).max(3000),
    productDetails: zod_1.z.string().max(1500).optional().default(''),
    targetAudience: zod_1.z.string().max(240).optional().default('Social media creators'),
    tone: zod_1.z.string().max(80).optional().default('Cinematic & Engaging'),
    sceneCount: zod_1.z.number().int().min(2).max(8).optional().default(4),
    aspectRatio: exports.AspectRatioSchema.optional().default('9:16'),
    idempotencyKey: zod_1.z.string().min(8).max(120).optional(),
});
exports.UpdateStoryboardSchema = zod_1.z.object({
    storyboardId: zod_1.z.string().min(4).max(128),
    title: zod_1.z.string().min(2).max(160),
    storyline: zod_1.z.string().min(2).max(2000),
    screenplay: zod_1.z.string().min(2).max(4000),
    characterBible: zod_1.z.string().max(2000),
    visualConsistencyGuide: zod_1.z.string().max(2000),
    recommendedStyle: zod_1.z.string().max(160),
    recommendedTransitions: zod_1.z.array(zod_1.z.string().max(80)).max(8),
    suggestedMusicAndSfx: zod_1.z.string().max(400),
    scenes: zod_1.z.array(exports.StoryboardSceneSchema).min(1).max(12),
});
exports.ApproveStoryboardSchema = zod_1.z.object({
    storyboardId: zod_1.z.string().min(4).max(128),
});
exports.CreateVideoJobSchema = zod_1.z.object({
    idempotencyKey: zod_1.z.string().min(8).max(120),
    providerId: zod_1.z.string().min(2).max(64),
    workflow: exports.WorkflowSchema,
    prompt: zod_1.z.string().min(4).max(3000),
    approvedStoryboardId: zod_1.z.string().max(128).optional().default(''),
    style: zod_1.z.string().max(120).optional().default('Cinematic Realism'),
    cameraMotion: zod_1.z.string().max(120).optional().default('Smooth Tracking'),
    aspectRatio: exports.AspectRatioSchema.default('9:16'),
    resolution: exports.ResolutionSchema.default('hd'),
    durationSeconds: zod_1.z.number().int().min(2).max(60),
    productDetails: zod_1.z.string().max(1500).optional().default(''),
    referenceImageBase64: zod_1.z.string().max(6_000_000).optional().default(''),
    referenceImageMimeType: zod_1.z.string().max(64).optional().default(''),
});
exports.JobIdSchema = zod_1.z.object({
    jobId: zod_1.z.string().min(4).max(128),
});
exports.SynthesizeVoiceoverSchema = zod_1.z.object({
    text: zod_1.z.string().min(2).max(2500),
    voiceId: zod_1.z.string().min(3).max(64).default('en-US-Neural2-F'),
    speakingRate: zod_1.z.number().min(0.5).max(2.0).optional().default(1.0),
    pitchSemitones: zod_1.z.number().min(-10).max(10).optional().default(0.0),
    idempotencyKey: zod_1.z.string().min(8).max(120).optional(),
});
exports.SaveProjectSchema = zod_1.z.object({
    projectId: zod_1.z.string().max(128).optional(),
    folderId: zod_1.z.string().max(128).optional().default(''),
    title: zod_1.z.string().min(2).max(160),
    workflow: exports.WorkflowSchema.optional().default('text_to_video'),
    providerId: zod_1.z.string().max(64).optional().default(''),
    jobId: zod_1.z.string().max(128).optional().default(''),
    storyboardId: zod_1.z.string().max(128).optional().default(''),
    videoUrl: zod_1.z.string().max(1000).optional().default(''),
    voiceoverUrl: zod_1.z.string().max(1000).optional().default(''),
    thumbnailUrl: zod_1.z.string().max(1000).optional().default(''),
    aspectRatio: exports.AspectRatioSchema.optional().default('9:16'),
    durationSeconds: zod_1.z.number().int().min(0).max(600).optional().default(0),
    clipCount: zod_1.z.number().int().min(0).max(100).optional().default(1),
    status: zod_1.z.enum(['GENERATED', 'EDITED', 'EXPORTED']).optional().default('EDITED'),
    tags: zod_1.z.array(zod_1.z.string().max(40)).max(12).optional().default([]),
});
exports.DeleteProjectSchema = zod_1.z.object({
    projectId: zod_1.z.string().min(4).max(128),
});
exports.CreateFolderSchema = zod_1.z.object({
    name: zod_1.z.string().min(1).max(80),
});
exports.DeleteFolderSchema = zod_1.z.object({
    folderId: zod_1.z.string().min(4).max(128),
});
exports.RecordExportSchema = zod_1.z.object({
    projectId: zod_1.z.string().min(4).max(128),
    idempotencyKey: zod_1.z.string().min(8).max(120).optional(),
});
exports.ReportContentSchema = zod_1.z.object({
    jobId: zod_1.z.string().max(128).optional().default(''),
    projectId: zod_1.z.string().max(128).optional().default(''),
    reason: zod_1.z.string().min(3).max(120),
    details: zod_1.z.string().max(1000).optional().default(''),
});
exports.AdminSaveProviderConfigSchema = zod_1.z.object({
    providerId: zod_1.z.enum(['google_veo_gemini', 'vertex_veo', 'runway_ml', 'google_cloud_tts', 'gemini_director']),
    type: zod_1.z.enum(['VIDEO', 'TTS']),
    displayName: zod_1.z.string().min(2).max(80),
    enabled: zod_1.z.boolean(),
    modelId: zod_1.z.string().min(2).max(120),
    endpointOverride: zod_1.z.string().max(300).optional().default(''),
    priority: zod_1.z.number().int().min(1).max(100).optional().default(1),
    apiKey: zod_1.z.string().max(512).optional(),
    projectId: zod_1.z.string().max(128).optional(),
    location: zod_1.z.string().max(64).optional(),
});
exports.AdminResolveJobSchema = zod_1.z.object({
    jobId: zod_1.z.string().min(4).max(128),
    action: zod_1.z.enum(['RETRY', 'MARK_FAILED_AND_REFUND']),
    reason: zod_1.z.string().max(300).optional().default('Admin intervention'),
});
exports.AdminResolveReportSchema = zod_1.z.object({
    reportId: zod_1.z.string().min(4).max(128),
    status: zod_1.z.enum(['RESOLVED', 'DISMISSED']),
    reviewNotes: zod_1.z.string().max(400).optional().default('Reviewed by administrator'),
});
//# sourceMappingURL=types.js.map