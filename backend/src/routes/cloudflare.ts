import { Router, type Request, type Response } from 'express';
import { z } from 'zod';
import type { AppConfig } from '../config.js';
import { CloudflareService } from '../services/cloudflareService.js';
import { logger } from '../utils/logger.js';

const PurgeSchema = z.object({
  files: z.array(z.string().url()).max(30).optional(),
});

const TurnstileSchema = z.object({
  token: z.string().min(1).max(4096),
});

export function createCloudflareRouter(config: AppConfig, cloudflareService: CloudflareService) {
  const router = Router();

  router.get('/api/cloudflare/status', (req: Request, res: Response) => {
    const cfRay = req.header('cf-ray') ?? null;
    const cfColo = req.header('x-cloudflare-colo') ?? null;
    const cfCountry = req.header('cf-ipcountry') ?? null;
    const cfConnectingIp = req.header('cf-connecting-ip');

    res.status(200).json({
      provider: 'Cloudflare',
      edgeDetected: Boolean(cfRay || cfConnectingIp),
      cfRay,
      cfColo,
      cfCountry,
      workerUrl: config.cloudflareWorkerUrl || null,
      zonePurgeConfigured: cloudflareService.isZonePurgeConfigured(),
      turnstileConfigured: cloudflareService.isTurnstileConfigured(),
      timestamp: new Date().toISOString(),
    });
  });

  router.post('/api/cloudflare/purge-cache', async (req: Request, res: Response) => {
    const parsed = PurgeSchema.safeParse(req.body ?? {});
    if (!parsed.success) {
      res.status(400).json({
        error: 'INVALID_REQUEST',
        message: 'Invalid cache purge payload.',
        details: parsed.error.flatten(),
      });
      return;
    }

    try {
      const result = await cloudflareService.purgeZoneCache(parsed.data.files);
      res.status(result.success ? 200 : 400).json(result);
    } catch (error) {
      logger.error('Cloudflare cache purge failed', {
        message: error instanceof Error ? error.message : String(error),
      });
      res.status(502).json({
        error: 'CLOUDFLARE_UPSTREAM_ERROR',
        message: 'Failed to reach Cloudflare cache purge API.',
      });
    }
  });

  router.post('/api/cloudflare/verify-turnstile', async (req: Request, res: Response) => {
    const parsed = TurnstileSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({
        error: 'INVALID_REQUEST',
        message: 'Missing Turnstile token.',
      });
      return;
    }

    try {
      const clientIp = req.header('cf-connecting-ip') ?? req.ip;
      const verification = await cloudflareService.verifyTurnstileToken(parsed.data.token, clientIp);
      res.status(verification.success ? 200 : 403).json(verification);
    } catch (error) {
      logger.error('Cloudflare Turnstile verification failed', {
        message: error instanceof Error ? error.message : String(error),
      });
      res.status(502).json({
        error: 'CLOUDFLARE_UPSTREAM_ERROR',
        message: 'Failed to verify Turnstile challenge.',
      });
    }
  });

  return router;
}
