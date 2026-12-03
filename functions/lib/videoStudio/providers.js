"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.VIDEO_PROVIDER_ADAPTERS = exports.DEFAULT_PROVIDER_CONFIGS = exports.CLOUD_TTS_VOICES = void 0;
exports.buildTtsCapability = buildTtsCapability;
exports.callGoogleCloudTts = callGoogleCloudTts;
exports.callGeminiDirector = callGeminiDirector;
exports.isWorkflowSupported = isWorkflowSupported;
const types_1 = require("../monetization/types");
exports.CLOUD_TTS_VOICES = [
    {
        voiceId: 'en-US-Neural2-F',
        displayName: 'Ava Studio (US)',
        languageCode: 'en-US',
        regionLabel: 'American English',
        gender: 'FEMALE',
    },
    {
        voiceId: 'en-US-Neural2-D',
        displayName: 'Marcus Narrative (US)',
        languageCode: 'en-US',
        regionLabel: 'American English',
        gender: 'MALE',
    },
    {
        voiceId: 'en-GB-Neural2-A',
        displayName: 'Clara Editorial (UK)',
        languageCode: 'en-GB',
        regionLabel: 'British English',
        gender: 'FEMALE',
    },
    {
        voiceId: 'en-GB-Neural2-B',
        displayName: 'Oliver Documentary (UK)',
        languageCode: 'en-GB',
        regionLabel: 'British English',
        gender: 'MALE',
    },
    {
        voiceId: 'en-NG-Standard-A',
        displayName: 'Amara Lagos (NG)',
        languageCode: 'en-NG',
        regionLabel: 'Nigerian English',
        gender: 'FEMALE',
    },
    {
        voiceId: 'en-NG-Standard-B',
        displayName: 'Chidi Creator (NG)',
        languageCode: 'en-NG',
        regionLabel: 'Nigerian English',
        gender: 'MALE',
    },
];
exports.DEFAULT_PROVIDER_CONFIGS = {
    google_veo_gemini: {
        providerId: 'google_veo_gemini',
        type: 'VIDEO',
        displayName: 'Google Veo (Gemini API)',
        enabled: true,
        modelId: 'veo-2.0-generate-001',
        endpointOverride: '',
        priority: 1,
        updatedAtMs: 0,
        updatedByUid: 'system',
    },
    vertex_veo: {
        providerId: 'vertex_veo',
        type: 'VIDEO',
        displayName: 'Google Veo (Vertex AI)',
        enabled: false,
        modelId: 'veo-2.0-generate-001',
        endpointOverride: '',
        priority: 2,
        updatedAtMs: 0,
        updatedByUid: 'system',
    },
    runway_ml: {
        providerId: 'runway_ml',
        type: 'VIDEO',
        displayName: 'Runway Gen-4 Turbo',
        enabled: false,
        modelId: 'gen4_turbo',
        endpointOverride: '',
        priority: 3,
        updatedAtMs: 0,
        updatedByUid: 'system',
    },
    google_cloud_tts: {
        providerId: 'google_cloud_tts',
        type: 'TTS',
        displayName: 'Google Cloud Neural TTS',
        enabled: true,
        modelId: 'neural2',
        endpointOverride: '',
        priority: 1,
        updatedAtMs: 0,
        updatedByUid: 'system',
    },
    gemini_director: {
        providerId: 'gemini_director',
        type: 'VIDEO',
        displayName: 'Gemini AI Video Director',
        enabled: true,
        modelId: 'gemini-2.5-flash',
        endpointOverride: '',
        priority: 1,
        updatedAtMs: 0,
        updatedByUid: 'system',
    },
};
function resolveGeminiOrVeoApiKey(secret) {
    const fromSecret = secret?.apiKey?.trim() ?? '';
    if (fromSecret)
        return fromSecret;
    return (process.env.VEO_API_KEY?.trim() ||
        process.env.GEMINI_API_KEY?.trim() ||
        process.env.GOOGLE_GENAI_API_KEY?.trim() ||
        '');
}
function resolveTtsApiKey(secret) {
    const fromSecret = secret?.apiKey?.trim() ?? '';
    if (fromSecret)
        return fromSecret;
    return (process.env.GOOGLE_TTS_API_KEY?.trim() ||
        process.env.GOOGLE_CLOUD_TTS_API_KEY?.trim() ||
        '');
}
function resolveRunwayApiKey(secret) {
    const fromSecret = secret?.apiKey?.trim() ?? '';
    if (fromSecret)
        return fromSecret;
    return process.env.RUNWAY_API_SECRET?.trim() || '';
}
function resolveVertexCredentials(secret) {
    return {
        accessToken: secret?.apiKey?.trim() || process.env.VERTEX_ACCESS_TOKEN?.trim() || '',
        projectId: secret?.projectId?.trim() || process.env.VERTEX_PROJECT_ID?.trim() || '',
        location: secret?.location?.trim() || process.env.VERTEX_LOCATION?.trim() || 'us-central1',
    };
}
class GoogleVeoGeminiAdapter {
    constructor() {
        this.providerId = 'google_veo_gemini';
    }
    buildCapability(config, secret) {
        const cfg = config ?? exports.DEFAULT_PROVIDER_CONFIGS.google_veo_gemini;
        const apiKey = resolveGeminiOrVeoApiKey(secret);
        const missing = [];
        if (!apiKey) {
            missing.push('Server GEMINI_API_KEY / VEO_API_KEY is not configured in environment or Admin Provider Secrets.');
            missing.push('Google AI Gemini API paid tier billing must be enabled on the Cloud project for Veo video generation.');
        }
        return {
            providerId: this.providerId,
            displayName: cfg.displayName,
            modelId: cfg.modelId,
            enabled: cfg.enabled,
            configured: Boolean(apiKey),
            priority: cfg.priority,
            missingRequirements: missing,
            supportedWorkflows: [
                'text_to_video',
                'image_to_video',
                'script_to_video',
                'product_to_video',
                'advertisement_to_video',
                'story_to_video',
            ],
            supportedDurationsSeconds: [5, 8],
            supportedAspectRatios: ['9:16', '16:9', '1:1'],
            supportedResolutions: ['standard', 'hd', 'full_hd'],
            supportedCameraMotions: [
                'Smooth Tracking',
                'Slow Push-In',
                'Drone Aerial Reveal',
                'Orbit Spin',
                'Handheld Dynamic',
                'Locked Studio Shot',
            ],
            supportedStyles: [
                'Cinematic Realism',
                'Commercial Product Studio',
                'Social Creator Viral',
                'Neon Cyberpunk',
                'Documentary Natural',
                '3D Motion Graphics',
            ],
            durationConstraintNote: 'Google Veo Gemini API generates 5s or 8s shots per call. Combine multiple shots into longer multi-scene videos inside Video Editor.',
        };
    }
    async submitJob(input, config, secret, fetchFn) {
        const cfg = config ?? exports.DEFAULT_PROVIDER_CONFIGS.google_veo_gemini;
        const apiKey = resolveGeminiOrVeoApiKey(secret);
        if (!apiKey) {
            throw new types_1.UmeServiceError(503, 'PROVIDER_UNCONFIGURED', 'Google Veo (Gemini API) is not configured on the server. Add GEMINI_API_KEY / VEO_API_KEY and enable Gemini API billing.');
        }
        const baseUrl = (cfg.endpointOverride || 'https://generativelanguage.googleapis.com/v1beta').replace(/\/+$/, '');
        const modelId = input.modelId || cfg.modelId || 'veo-2.0-generate-001';
        const url = `${baseUrl}/models/${encodeURIComponent(modelId)}:predictLongRunning?key=${encodeURIComponent(apiKey)}`;
        const instance = { prompt: input.prompt };
        if (input.referenceImageBase64 && input.referenceImageMimeType) {
            instance.image = {
                bytesBase64Encoded: input.referenceImageBase64,
                mimeType: input.referenceImageMimeType,
            };
        }
        const body = {
            instances: [instance],
            parameters: {
                aspectRatio: input.aspectRatio,
                durationSeconds: input.durationSeconds,
                personGeneration: 'allow_adult',
            },
        };
        const resp = await fetchFn(url, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(body),
        });
        const rawText = await resp.text();
        let parsed = {};
        try {
            parsed = rawText ? JSON.parse(rawText) : {};
        }
        catch {
            parsed = {};
        }
        if (!resp.ok) {
            const errObj = parsed.error;
            const errMsg = errObj?.message || `Google Veo request rejected with HTTP ${resp.status}.`;
            throw new types_1.UmeServiceError(resp.status >= 500 ? 502 : 400, 'PROVIDER_SUBMISSION_FAILED', errMsg);
        }
        const opName = typeof parsed.name === 'string' ? parsed.name : '';
        if (!opName) {
            throw new types_1.UmeServiceError(502, 'PROVIDER_INVALID_RESPONSE', 'Google Veo did not return an operation name.');
        }
        return { providerJobName: opName, modelId };
    }
    async pollJob(providerJobName, config, secret, fetchFn) {
        const cfg = config ?? exports.DEFAULT_PROVIDER_CONFIGS.google_veo_gemini;
        const apiKey = resolveGeminiOrVeoApiKey(secret);
        if (!apiKey) {
            throw new types_1.UmeServiceError(503, 'PROVIDER_UNCONFIGURED', 'Google Veo API key missing during polling.');
        }
        const baseUrl = (cfg.endpointOverride || 'https://generativelanguage.googleapis.com/v1beta').replace(/\/+$/, '');
        const cleanOp = providerJobName.replace(/^\/+/, '');
        const url = `${baseUrl}/${cleanOp}?key=${encodeURIComponent(apiKey)}`;
        const resp = await fetchFn(url, {
            method: 'GET',
            headers: { Accept: 'application/json' },
        });
        const rawText = await resp.text();
        let parsed = {};
        try {
            parsed = rawText ? JSON.parse(rawText) : {};
        }
        catch {
            return {
                status: 'FAILED',
                progressPercent: 0,
                errorCode: 'PROVIDER_PARSE_ERROR',
                errorMessage: 'Malformed JSON from Google Veo operation polling.',
            };
        }
        if (!resp.ok) {
            const errObj = parsed.error;
            return {
                status: 'FAILED',
                progressPercent: 0,
                errorCode: `HTTP_${resp.status}`,
                errorMessage: errObj?.message || `Google Veo operation query failed (HTTP ${resp.status}).`,
            };
        }
        const done = Boolean(parsed.done);
        if (!done) {
            const metadata = parsed.metadata;
            const pct = typeof metadata?.progressPercent === 'number'
                ? Math.max(10, Math.min(95, Math.round(metadata.progressPercent)))
                : 45;
            return { status: 'PROCESSING', progressPercent: pct };
        }
        const opError = parsed.error;
        if (opError) {
            return {
                status: 'FAILED',
                progressPercent: 0,
                errorCode: String(opError.code ?? 'VEO_ERROR'),
                errorMessage: opError.message || 'Google Veo generation failed.',
            };
        }
        const responseObj = parsed.response;
        const uri = responseObj?.generateVideoResponse?.generatedSamples?.[0]?.video?.uri ||
            responseObj?.generatedVideos?.[0]?.video?.uri ||
            '';
        if (!uri) {
            return {
                status: 'FAILED',
                progressPercent: 0,
                errorCode: 'NO_VIDEO_URI',
                errorMessage: 'Google Veo completed without returning a downloadable video URI (may have triggered safety filtering).',
            };
        }
        return {
            status: 'COMPLETED',
            progressPercent: 100,
            assetUri: uri,
        };
    }
    async downloadAssetBytes(assetUri, secret, fetchFn) {
        const apiKey = resolveGeminiOrVeoApiKey(secret);
        if (!apiKey) {
            throw new types_1.UmeServiceError(503, 'PROVIDER_UNCONFIGURED', 'Missing Google Veo API key for asset download.');
        }
        const separator = assetUri.includes('?') ? '&' : '?';
        const authedUrl = assetUri.includes('generativelanguage.googleapis.com')
            ? `${assetUri}${separator}key=${encodeURIComponent(apiKey)}`
            : assetUri;
        const resp = await fetchFn(authedUrl, {
            method: 'GET',
            headers: { 'x-goog-api-key': apiKey },
        });
        if (!resp.ok) {
            throw new types_1.UmeServiceError(502, 'ASSET_DOWNLOAD_FAILED', `Failed to fetch generated video asset (HTTP ${resp.status}).`);
        }
        const arrayBuffer = await resp.arrayBuffer();
        const contentType = resp.headers.get('content-type') || 'video/mp4';
        return { bytes: Buffer.from(arrayBuffer), contentType };
    }
}
class VertexVeoAdapter {
    constructor() {
        this.providerId = 'vertex_veo';
    }
    buildCapability(config, secret) {
        const cfg = config ?? exports.DEFAULT_PROVIDER_CONFIGS.vertex_veo;
        const creds = resolveVertexCredentials(secret);
        const missing = [];
        if (!creds.projectId)
            missing.push('VERTEX_PROJECT_ID is not configured.');
        if (!creds.accessToken)
            missing.push('VERTEX_ACCESS_TOKEN / Service Account token for Vertex AI Veo is not configured.');
        missing.push('Vertex AI API (aiplatform.googleapis.com) with Veo allowlist & Cloud Billing must be active.');
        const configured = Boolean(creds.projectId && creds.accessToken);
        return {
            providerId: this.providerId,
            displayName: cfg.displayName,
            modelId: cfg.modelId,
            enabled: cfg.enabled,
            configured,
            priority: cfg.priority,
            missingRequirements: configured ? [] : missing,
            supportedWorkflows: ['text_to_video', 'image_to_video', 'script_to_video', 'product_to_video', 'advertisement_to_video', 'story_to_video'],
            supportedDurationsSeconds: [5, 8],
            supportedAspectRatios: ['9:16', '16:9'],
            supportedResolutions: ['standard', 'hd', 'full_hd'],
            supportedCameraMotions: ['Smooth Tracking', 'Slow Push-In', 'Drone Aerial Reveal', 'Orbit Spin'],
            supportedStyles: ['Cinematic Realism', 'Commercial Product Studio', 'Documentary Natural'],
            durationConstraintNote: 'Vertex AI Veo produces 5s–8s clips per invocation; assemble longer videos in Video Editor.',
        };
    }
    async submitJob(input, config, secret, fetchFn) {
        const cfg = config ?? exports.DEFAULT_PROVIDER_CONFIGS.vertex_veo;
        const creds = resolveVertexCredentials(secret);
        if (!creds.projectId || !creds.accessToken) {
            throw new types_1.UmeServiceError(503, 'PROVIDER_UNCONFIGURED', 'Vertex AI Veo requires VERTEX_PROJECT_ID and VERTEX_ACCESS_TOKEN configured on the server.');
        }
        const modelId = input.modelId || cfg.modelId || 'veo-2.0-generate-001';
        const url = `https://${creds.location}-aiplatform.googleapis.com/v1/projects/${encodeURIComponent(creds.projectId)}/locations/${encodeURIComponent(creds.location)}/publishers/google/models/${encodeURIComponent(modelId)}:predictLongRunning`;
        const instance = { prompt: input.prompt };
        if (input.referenceImageBase64 && input.referenceImageMimeType) {
            instance.image = {
                bytesBase64Encoded: input.referenceImageBase64,
                mimeType: input.referenceImageMimeType,
            };
        }
        const resp = await fetchFn(url, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
                Authorization: `Bearer ${creds.accessToken}`,
            },
            body: JSON.stringify({
                instances: [instance],
                parameters: {
                    aspectRatio: input.aspectRatio,
                    durationSeconds: input.durationSeconds,
                    sampleCount: 1,
                },
            }),
        });
        const text = await resp.text();
        const json = text ? JSON.parse(text) : {};
        if (!resp.ok || typeof json.name !== 'string') {
            throw new types_1.UmeServiceError(resp.status >= 500 ? 502 : 400, 'PROVIDER_SUBMISSION_FAILED', `Vertex AI Veo rejected request (HTTP ${resp.status}).`);
        }
        return { providerJobName: json.name, modelId };
    }
    async pollJob(providerJobName, _config, secret, fetchFn) {
        const creds = resolveVertexCredentials(secret);
        if (!creds.accessToken) {
            throw new types_1.UmeServiceError(503, 'PROVIDER_UNCONFIGURED', 'Vertex AI token missing.');
        }
        const url = `https://${creds.location}-aiplatform.googleapis.com/v1/${providerJobName.replace(/^\/+/, '')}`;
        const resp = await fetchFn(url, {
            method: 'GET',
            headers: { Authorization: `Bearer ${creds.accessToken}` },
        });
        const text = await resp.text();
        const json = text ? JSON.parse(text) : {};
        if (!resp.ok) {
            return { status: 'FAILED', progressPercent: 0, errorCode: `HTTP_${resp.status}`, errorMessage: 'Vertex AI poll error.' };
        }
        if (!json.done) {
            return { status: 'PROCESSING', progressPercent: 50 };
        }
        const videos = json.response?.videos;
        const uri = videos?.[0]?.gcsUri ?? '';
        if (!uri) {
            return { status: 'FAILED', progressPercent: 0, errorCode: 'NO_VIDEO_URI', errorMessage: 'Vertex Veo finished without video URI.' };
        }
        return { status: 'COMPLETED', progressPercent: 100, assetUri: uri };
    }
    async downloadAssetBytes(assetUri, secret, fetchFn) {
        const creds = resolveVertexCredentials(secret);
        const resp = await fetchFn(assetUri, {
            method: 'GET',
            headers: creds.accessToken ? { Authorization: `Bearer ${creds.accessToken}` } : {},
        });
        if (!resp.ok) {
            throw new types_1.UmeServiceError(502, 'ASSET_DOWNLOAD_FAILED', `Failed fetching Vertex asset (HTTP ${resp.status}).`);
        }
        return { bytes: Buffer.from(await resp.arrayBuffer()), contentType: resp.headers.get('content-type') || 'video/mp4' };
    }
}
class RunwayMlAdapter {
    constructor() {
        this.providerId = 'runway_ml';
    }
    buildCapability(config, secret) {
        const cfg = config ?? exports.DEFAULT_PROVIDER_CONFIGS.runway_ml;
        const key = resolveRunwayApiKey(secret);
        const configured = Boolean(key);
        return {
            providerId: this.providerId,
            displayName: cfg.displayName,
            modelId: cfg.modelId,
            enabled: cfg.enabled,
            configured,
            priority: cfg.priority,
            missingRequirements: configured
                ? []
                : ['Runway API secret (RUNWAY_API_SECRET) is not configured on the server.'],
            supportedWorkflows: ['text_to_video', 'image_to_video'],
            supportedDurationsSeconds: [5, 10],
            supportedAspectRatios: ['9:16', '16:9', '1:1'],
            supportedResolutions: ['standard', 'hd'],
            supportedCameraMotions: ['Smooth Tracking', 'Slow Push-In', 'Handheld Dynamic'],
            supportedStyles: ['Cinematic Realism', 'Commercial Product Studio', 'Neon Cyberpunk'],
            durationConstraintNote: 'Runway Gen-4 Turbo supports 5s and 10s clips per generation.',
        };
    }
    async submitJob(input, config, secret, fetchFn) {
        const cfg = config ?? exports.DEFAULT_PROVIDER_CONFIGS.runway_ml;
        const key = resolveRunwayApiKey(secret);
        if (!key) {
            throw new types_1.UmeServiceError(503, 'PROVIDER_UNCONFIGURED', 'Runway API secret is not configured on server.');
        }
        const ratioMap = {
            '9:16': '720:1280',
            '16:9': '1280:720',
            '1:1': '960:960',
        };
        const isImage = Boolean(input.referenceImageBase64 && input.referenceImageMimeType);
        const endpoint = isImage ? 'https://api.dev.runwayml.com/v1/image_to_video' : 'https://api.dev.runwayml.com/v1/text_to_video';
        const body = {
            model: input.modelId || cfg.modelId || 'gen4_turbo',
            promptText: input.prompt,
            ratio: ratioMap[input.aspectRatio],
            duration: input.durationSeconds,
        };
        if (isImage) {
            body.promptImage = `data:${input.referenceImageMimeType};base64,${input.referenceImageBase64}`;
        }
        const resp = await fetchFn(endpoint, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
                Authorization: `Bearer ${key}`,
                'X-Runway-Version': '2024-11-06',
            },
            body: JSON.stringify(body),
        });
        const text = await resp.text();
        const json = text ? JSON.parse(text) : {};
        if (!resp.ok || typeof json.id !== 'string') {
            throw new types_1.UmeServiceError(resp.status >= 500 ? 502 : 400, 'PROVIDER_SUBMISSION_FAILED', `Runway API error (HTTP ${resp.status}).`);
        }
        return { providerJobName: json.id, modelId: String(body.model) };
    }
    async pollJob(providerJobName, _config, secret, fetchFn) {
        const key = resolveRunwayApiKey(secret);
        if (!key) {
            throw new types_1.UmeServiceError(503, 'PROVIDER_UNCONFIGURED', 'Runway API secret missing.');
        }
        const resp = await fetchFn(`https://api.dev.runwayml.com/v1/tasks/${encodeURIComponent(providerJobName)}`, {
            method: 'GET',
            headers: {
                Authorization: `Bearer ${key}`,
                'X-Runway-Version': '2024-11-06',
            },
        });
        const text = await resp.text();
        const json = text ? JSON.parse(text) : {};
        if (!resp.ok) {
            return { status: 'FAILED', progressPercent: 0, errorCode: `HTTP_${resp.status}`, errorMessage: 'Runway poll failed.' };
        }
        const status = String(json.status ?? '').toUpperCase();
        if (status === 'SUCCEEDED') {
            const output = Array.isArray(json.output) ? String(json.output[0] ?? '') : '';
            return output
                ? { status: 'COMPLETED', progressPercent: 100, assetUri: output }
                : { status: 'FAILED', progressPercent: 0, errorCode: 'NO_VIDEO_URI', errorMessage: 'Runway finished without output URL.' };
        }
        if (status === 'FAILED' || status === 'CANCELLED') {
            return { status: 'FAILED', progressPercent: 0, errorCode: 'RUNWAY_FAILED', errorMessage: String(json.failure ?? 'Runway generation failed.') };
        }
        const pct = typeof json.progress === 'number' ? Math.round(json.progress * 100) : 40;
        return { status: 'PROCESSING', progressPercent: Math.max(10, Math.min(95, pct)) };
    }
    async downloadAssetBytes(assetUri, _secret, fetchFn) {
        const resp = await fetchFn(assetUri, { method: 'GET' });
        if (!resp.ok) {
            throw new types_1.UmeServiceError(502, 'ASSET_DOWNLOAD_FAILED', `Failed fetching Runway asset (HTTP ${resp.status}).`);
        }
        return { bytes: Buffer.from(await resp.arrayBuffer()), contentType: resp.headers.get('content-type') || 'video/mp4' };
    }
}
exports.VIDEO_PROVIDER_ADAPTERS = {
    google_veo_gemini: new GoogleVeoGeminiAdapter(),
    vertex_veo: new VertexVeoAdapter(),
    runway_ml: new RunwayMlAdapter(),
};
function buildTtsCapability(config, secret) {
    const cfg = config ?? exports.DEFAULT_PROVIDER_CONFIGS.google_cloud_tts;
    const apiKey = resolveTtsApiKey(secret);
    const configured = Boolean(apiKey);
    return {
        providerId: 'google_cloud_tts',
        displayName: cfg.displayName,
        enabled: cfg.enabled,
        configured,
        missingRequirements: configured
            ? []
            : [
                'Server GOOGLE_TTS_API_KEY is not configured in environment or Admin Provider Secrets.',
                'Enable Google Cloud Text-to-Speech API (texttospeech.googleapis.com). On-Device Android TTS remains available locally on device.',
            ],
        voices: exports.CLOUD_TTS_VOICES,
        supportedControls: {
            speed: true,
            pitch: true,
            style: false,
            pauses: false,
        },
    };
}
async function callGoogleCloudTts(params) {
    const cfg = params.config ?? exports.DEFAULT_PROVIDER_CONFIGS.google_cloud_tts;
    if (!cfg.enabled) {
        throw new types_1.UmeServiceError(403, 'TTS_PROVIDER_DISABLED', 'Cloud Voiceover provider is currently disabled by administrator.');
    }
    const apiKey = resolveTtsApiKey(params.secret);
    if (!apiKey) {
        throw new types_1.UmeServiceError(503, 'TTS_UNCONFIGURED', 'Google Cloud Text-to-Speech API key (GOOGLE_TTS_API_KEY) is not configured on the server. Use On-Device Android TTS instead.');
    }
    const voicePreset = exports.CLOUD_TTS_VOICES.find((v) => v.voiceId === params.voiceId) ?? exports.CLOUD_TTS_VOICES[0];
    const url = `https://texttospeech.googleapis.com/v1/text:synthesize?key=${encodeURIComponent(apiKey)}`;
    const resp = await params.fetchFn(url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
            input: { text: params.text },
            voice: {
                languageCode: voicePreset.languageCode,
                name: voicePreset.voiceId,
            },
            audioConfig: {
                audioEncoding: 'MP3',
                speakingRate: Math.max(0.5, Math.min(2.0, params.speakingRate)),
                pitch: Math.max(-10, Math.min(10, params.pitchSemitones)),
            },
        }),
    });
    const rawText = await resp.text();
    let json = {};
    try {
        json = rawText ? JSON.parse(rawText) : {};
    }
    catch {
        json = {};
    }
    if (!resp.ok || typeof json.audioContent !== 'string' || !json.audioContent) {
        const errObj = json.error;
        throw new types_1.UmeServiceError(resp.status >= 500 ? 502 : 400, 'TTS_SYNTHESIS_FAILED', errObj?.message || `Google Cloud TTS failed with HTTP ${resp.status}.`);
    }
    return {
        audioBase64: json.audioContent,
        mimeType: 'audio/mpeg',
        voiceId: voicePreset.voiceId,
        languageCode: voicePreset.languageCode,
    };
}
async function callGeminiDirector(params) {
    const cfg = params.directorConfig ?? exports.DEFAULT_PROVIDER_CONFIGS.gemini_director;
    const apiKey = params.directorSecret?.apiKey?.trim() ||
        resolveGeminiOrVeoApiKey(params.veoSecret);
    if (!apiKey) {
        throw new types_1.UmeServiceError(503, 'DIRECTOR_UNCONFIGURED', 'Gemini AI Director API key (GEMINI_API_KEY) is not configured on the server.');
    }
    const modelId = cfg.modelId || 'gemini-2.5-flash';
    const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(modelId)}:generateContent`;
    const systemPrompt = `You are a senior AI Video Director for short-form & commercial video production.
Return strict valid JSON ONLY with no markdown fences matching this schema:
{
  "title": string,
  "storyline": string,
  "screenplay": string,
  "characterBible": string,
  "visualConsistencyGuide": string,
  "recommendedStyle": string,
  "recommendedTransitions": string[],
  "suggestedMusicAndSfx": string,
  "scenes": [
    {
      "sceneNumber": number,
      "durationSeconds": number (5 or 8),
      "cameraAngle": string,
      "cameraMovement": string,
      "lighting": string,
      "environment": string,
      "visualPrompt": string,
      "narration": string,
      "dialogue": string,
      "subtitles": string,
      "sfxCue": string,
      "musicCue": string,
      "transition": string
    }
  ]
}
Create exactly ${params.sceneCount} visually consistent scenes for workflow "${params.workflow}" targeting audience "${params.targetAudience}" in aspect ratio "${params.aspectRatio}" with tone "${params.tone}".`;
    const userPrompt = `Concept / Script:\n${params.ideaOrScript}\n\nProduct / Brand Details:\n${params.productDetails || 'None provided'}`;
    const resp = await fetchFnWithTimeout(params.fetchFn, url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'x-goog-api-key': apiKey },
        body: JSON.stringify({
            contents: [
                {
                    role: 'user',
                    parts: [{ text: `${systemPrompt}\n\n${userPrompt}` }],
                },
            ],
            generationConfig: {
                temperature: 0.7,
                responseMimeType: 'application/json',
            },
        }),
    });
    const rawText = await resp.text();
    let envelope = {};
    try {
        envelope = rawText ? JSON.parse(rawText) : {};
    }
    catch {
        throw new types_1.UmeServiceError(502, 'DIRECTOR_PARSE_ERROR', 'Gemini Director returned invalid response JSON.');
    }
    if (!resp.ok) {
        const errObj = envelope.error;
        throw new types_1.UmeServiceError(resp.status >= 500 ? 502 : 400, 'DIRECTOR_API_FAILED', errObj?.message || `Gemini Director API failed (HTTP ${resp.status}).`);
    }
    const candidates = envelope.candidates;
    const textPayload = candidates?.[0]?.content?.parts?.[0]?.text ?? '';
    if (!textPayload.trim()) {
        throw new types_1.UmeServiceError(502, 'DIRECTOR_EMPTY_OUTPUT', 'Gemini Director returned empty content.');
    }
    const cleaned = textPayload
        .trim()
        .replace(/^```json\s*/i, '')
        .replace(/^```\s*/i, '')
        .replace(/\s*```$/i, '')
        .trim();
    let directorJson;
    try {
        directorJson = JSON.parse(cleaned);
    }
    catch {
        throw new types_1.UmeServiceError(502, 'DIRECTOR_JSON_INVALID', 'Gemini Director output could not be parsed as JSON.');
    }
    const rawScenes = Array.isArray(directorJson.scenes) ? directorJson.scenes : [];
    if (rawScenes.length === 0) {
        throw new types_1.UmeServiceError(502, 'DIRECTOR_NO_SCENES', 'Gemini Director returned zero storyboard scenes.');
    }
    const scenes = rawScenes.map((item, index) => {
        const s = (item ?? {});
        return {
            sceneNumber: Number(s.sceneNumber) || index + 1,
            durationSeconds: Number(s.durationSeconds) === 8 ? 8 : 5,
            cameraAngle: String(s.cameraAngle || 'Eye-level Medium Shot'),
            cameraMovement: String(s.cameraMovement || 'Smooth Tracking'),
            lighting: String(s.lighting || 'Golden Key Light & Soft Fill'),
            environment: String(s.environment || 'Modern Minimal Studio'),
            visualPrompt: String(s.visualPrompt || params.ideaOrScript),
            narration: String(s.narration || ''),
            dialogue: String(s.dialogue || ''),
            subtitles: String(s.subtitles || ''),
            sfxCue: String(s.sfxCue || 'Subtle whoosh'),
            musicCue: String(s.musicCue || 'Upbeat modern electronic bed'),
            transition: String(s.transition || 'Hard Cut'),
        };
    });
    const transitionsRaw = Array.isArray(directorJson.recommendedTransitions)
        ? directorJson.recommendedTransitions.map((x) => String(x)).filter(Boolean)
        : ['Hard Cut'];
    return {
        title: String(directorJson.title || 'AI Director Production Plan').slice(0, 160),
        storyline: String(directorJson.storyline || ''),
        screenplay: String(directorJson.screenplay || ''),
        characterBible: String(directorJson.characterBible || ''),
        visualConsistencyGuide: String(directorJson.visualConsistencyGuide || ''),
        recommendedStyle: String(directorJson.recommendedStyle || 'Cinematic Realism'),
        recommendedTransitions: transitionsRaw,
        suggestedMusicAndSfx: String(directorJson.suggestedMusicAndSfx || ''),
        scenes,
    };
}
async function fetchFnWithTimeout(fetchFn, url, init) {
    return fetchFn(url, init);
}
function isWorkflowSupported(capability, workflow) {
    return capability.supportedWorkflows.includes(workflow);
}
//# sourceMappingURL=providers.js.map