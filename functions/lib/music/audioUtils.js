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
exports.validateAudioBuffer = validateAudioBuffer;
exports.validateArtworkBuffer = validateArtworkBuffer;
exports.maskDestination = maskDestination;
exports.sanitizeAudioFormatFromMime = sanitizeAudioFormatFromMime;
const crypto = __importStar(require("crypto"));
/**
 * Validates audio file binary magic bytes for MP3, WAV, FLAC, and AAC/M4A.
 * Prevents clients from uploading non-audio binaries disguised with audio MIME types.
 */
function validateAudioBuffer(bytes, declaredFormat, declaredMime) {
    const sizeBytes = bytes.length;
    if (sizeBytes < 64) {
        return {
            valid: false,
            contentType: declaredMime,
            sizeBytes,
            sha256: '',
            estimatedDurationSeconds: 0,
            error: 'Uploaded audio file is too small or corrupted.',
        };
    }
    if (sizeBytes > 25 * 1024 * 1024) {
        return {
            valid: false,
            contentType: declaredMime,
            sizeBytes,
            sha256: '',
            estimatedDurationSeconds: 0,
            error: 'Audio upload exceeds the 25 MB function payload limit.',
        };
    }
    const sha256 = crypto.createHash('sha256').update(bytes).digest('hex');
    const isId3Mp3 = bytes.subarray(0, 3).toString('ascii') === 'ID3';
    const isMpegFrame = bytes[0] === 0xff && (bytes[1] & 0xe0) === 0xe0 && (bytes[1] & 0x06) !== 0x00;
    const isWav = bytes.subarray(0, 4).toString('ascii') === 'RIFF' &&
        bytes.subarray(8, 12).toString('ascii') === 'WAVE';
    const isFlac = bytes.subarray(0, 4).toString('ascii') === 'fLaC';
    const isFtypM4a = bytes.subarray(4, 8).toString('ascii') === 'ftyp';
    const isAdtsAac = bytes[0] === 0xff && (bytes[1] & 0xf6) === 0xf0;
    let detected;
    let canonicalMime = 'audio/mpeg';
    let estimatedDurationSeconds = 0;
    if (isWav) {
        detected = 'WAV';
        canonicalMime = 'audio/wav';
        // Try reading RIFF byte rate at offset 28 (4 bytes LE) for accurate WAV duration
        if (bytes.length >= 44) {
            const byteRate = bytes.readUInt32LE(28);
            if (byteRate > 0) {
                estimatedDurationSeconds = Math.max(1, Math.round((sizeBytes - 44) / byteRate));
            }
        }
    }
    else if (isFlac) {
        detected = 'FLAC';
        canonicalMime = 'audio/flac';
    }
    else if (isId3Mp3 || isMpegFrame) {
        detected = 'MP3';
        canonicalMime = 'audio/mpeg';
    }
    else if (isAdtsAac || isFtypM4a) {
        detected = 'AAC';
        canonicalMime = isFtypM4a ? 'audio/mp4' : 'audio/aac';
    }
    if (!detected) {
        return {
            valid: false,
            contentType: declaredMime,
            sizeBytes,
            sha256,
            estimatedDurationSeconds: 0,
            error: `Unrecognized audio file signature for declared format ${declaredFormat}. Supported: MP3, WAV, FLAC, AAC.`,
        };
    }
    return {
        valid: true,
        detectedFormat: detected,
        contentType: canonicalMime,
        sizeBytes,
        sha256,
        estimatedDurationSeconds,
    };
}
function validateArtworkBuffer(bytes, declaredMime) {
    if (bytes.length === 0) {
        return { valid: true, contentType: '', sizeBytes: 0 };
    }
    if (bytes.length > 5 * 1024 * 1024) {
        return {
            valid: false,
            contentType: declaredMime,
            sizeBytes: bytes.length,
            error: 'Cover artwork exceeds 5 MB limit.',
        };
    }
    const isJpeg = bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff;
    const isPng = bytes.length >= 8 &&
        bytes[0] === 0x89 &&
        bytes[1] === 0x50 &&
        bytes[2] === 0x4e &&
        bytes[3] === 0x47;
    const isWebp = bytes.length >= 12 &&
        bytes.subarray(0, 4).toString('ascii') === 'RIFF' &&
        bytes.subarray(8, 12).toString('ascii') === 'WEBP';
    if (isJpeg)
        return { valid: true, contentType: 'image/jpeg', sizeBytes: bytes.length };
    if (isPng)
        return { valid: true, contentType: 'image/png', sizeBytes: bytes.length };
    if (isWebp)
        return { valid: true, contentType: 'image/webp', sizeBytes: bytes.length };
    return {
        valid: false,
        contentType: declaredMime,
        sizeBytes: bytes.length,
        error: 'Artwork must be valid JPEG, PNG, or WebP.',
    };
}
function maskDestination(raw) {
    const cleaned = raw.trim();
    if (cleaned.length <= 4)
        return '****';
    return `${'*'.repeat(Math.min(8, cleaned.length - 4))}${cleaned.slice(-4)}`;
}
function sanitizeAudioFormatFromMime(mime) {
    const lower = mime.toLowerCase();
    if (lower.includes('wav'))
        return 'WAV';
    if (lower.includes('flac'))
        return 'FLAC';
    if (lower.includes('aac') || lower.includes('mp4') || lower.includes('m4a'))
        return 'AAC';
    return 'MP3';
}
//# sourceMappingURL=audioUtils.js.map