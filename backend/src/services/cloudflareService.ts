import type { AppConfig } from '../config.js';

export interface CloudflarePurgeResult {
  success: boolean;
  purged: boolean;
  message: string;
  rayId?: string;
}

export interface TurnstileVerificationResult {
  success: boolean;
  hostname?: string;
  challengeTs?: string;
  errorCodes: string[];
}

export class CloudflareService {
  constructor(private readonly config: AppConfig) {}

  isZonePurgeConfigured(): boolean {
    return Boolean(this.config.cloudflareZoneId && this.config.cloudflareApiToken);
  }

  isTurnstileConfigured(): boolean {
    return Boolean(this.config.cloudflareTurnstileSecret);
  }

  async purgeZoneCache(files?: string[]): Promise<CloudflarePurgeResult> {
    if (!this.isZonePurgeConfigured()) {
      return {
        success: false,
        purged: false,
        message: 'CLOUDFLARE_ZONE_ID and CLOUDFLARE_API_TOKEN must be configured on the backend.',
      };
    }

    const endpoint = `https://api.cloudflare.com/client/v4/zones/${encodeURIComponent(
      this.config.cloudflareZoneId
    )}/purge_cache`;

    const payload =
      files && files.length > 0 ? { files: files.slice(0, 30) } : { purge_everything: true };

    const response = await fetch(endpoint, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${this.config.cloudflareApiToken}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(payload),
    });

    const rayId = response.headers.get('cf-ray') ?? undefined;
    const data = (await response.json().catch(() => null)) as {
      success?: boolean;
      errors?: Array<{ message?: string }>;
    } | null;

    if (!response.ok || !data?.success) {
      const errorDetail = data?.errors?.map((e) => e.message).filter(Boolean).join('; ');
      return {
        success: false,
        purged: false,
        rayId,
        message: errorDetail || `Cloudflare API returned HTTP ${response.status}`,
      };
    }

    return {
      success: true,
      purged: true,
      rayId,
      message:
        files && files.length > 0
          ? `Purged ${files.length} edge URL(s) from Cloudflare CDN.`
          : 'Purged full Cloudflare zone cache successfully.',
    };
  }

  async verifyTurnstileToken(
    token: string,
    remoteIp?: string
  ): Promise<TurnstileVerificationResult> {
    if (!this.isTurnstileConfigured()) {
      return {
        success: false,
        errorCodes: ['turnstile-not-configured'],
      };
    }

    const formData = new URLSearchParams();
    formData.set('secret', this.config.cloudflareTurnstileSecret);
    formData.set('response', token);
    if (remoteIp) {
      formData.set('remoteip', remoteIp);
    }

    const response = await fetch('https://challenges.cloudflare.com/turnstile/v0/siteverify', {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: formData.toString(),
    });

    const data = (await response.json().catch(() => null)) as {
      success?: boolean;
      hostname?: string;
      challenge_ts?: string;
      'error-codes'?: string[];
    } | null;

    return {
      success: Boolean(response.ok && data?.success),
      hostname: data?.hostname,
      challengeTs: data?.challenge_ts,
      errorCodes: data?.['error-codes'] ?? (response.ok ? [] : [`http-${response.status}`]),
    };
  }
}
