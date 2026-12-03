import express, { type Request, type Response, type NextFunction } from 'express';
import cors from 'cors';
import helmet from 'helmet';
import rateLimit from 'express-rate-limit';
import type { AppConfig } from './config.js';
import { GeminiWebhookVerifier } from './security/webhookVerifier.js';
import {
  FirestoreTaskStore,
  InMemoryTaskStore,
  type TaskStore,
} from './store/taskStore.js';
import { getFirebaseFirestore } from './firebaseAdmin.js';
import { GeminiService } from './services/geminiService.js';
import { CloudflareService } from './services/cloudflareService.js';
import { createAuthMiddleware, type TokenVerifierFn } from './middleware/auth.js';
import { createWebhookRouter } from './routes/webhook.js';
import { createTasksRouter } from './routes/tasks.js';
import { createCloudflareRouter } from './routes/cloudflare.js';
import { logger } from './utils/logger.js';

export interface AppDependencies {
  config: AppConfig;
  taskStore?: TaskStore;
  verifier?: GeminiWebhookVerifier;
  geminiService?: GeminiService;
  cloudflareService?: CloudflareService;
  tokenVerifier?: TokenVerifierFn;
}

export function createTaskStoreFromConfig(config: AppConfig): {
  store: TaskStore;
  persistenceMode: 'firestore' | 'in_memory';
} {
  if (config.allowInMemoryFallback) {
    logger.warn('TaskStore initialized in IN-MEMORY mode (ALLOW_IN_MEMORY_FALLBACK=true).');
    return { store: new InMemoryTaskStore(), persistenceMode: 'in_memory' };
  }
  const db = getFirebaseFirestore(config.firebaseProjectId);
  return { store: new FirestoreTaskStore(db), persistenceMode: 'firestore' };
}

export function createApp(deps: AppDependencies) {
  const { config } = deps;
  const app = express();

  // Trust Cloud Run & Cloudflare reverse proxy X-Forwarded-* / CF-Connecting-IP headers
  app.set('trust proxy', 1);
  app.disable('x-powered-by');

  app.use(
    helmet({
      contentSecurityPolicy: false,
    })
  );

  // Strict CORS: never allow wildcard with credentials
  if (config.allowedOrigins.length > 0) {
    app.use(
      cors({
        origin: (origin, callback) => {
          if (!origin || config.allowedOrigins.includes(origin)) {
            callback(null, true);
          } else {
            callback(new Error('Origin not allowed by CORS policy'));
          }
        },
        methods: ['GET', 'POST', 'OPTIONS'],
        allowedHeaders: ['Content-Type', 'Authorization', 'X-Firebase-AppCheck', 'CF-Turnstile-Response'],
      })
    );
  }

  // Optional Cloudflare Edge shared secret check for non-health routes when configured
  if (config.cloudflareEdgeSecret) {
    app.use((req: Request, res: Response, next: NextFunction) => {
      if (req.path === '/health') {
        next();
        return;
      }
      const edgeSecret = req.header('x-cloudflare-edge-secret');
      if (edgeSecret !== config.cloudflareEdgeSecret) {
        res.status(403).json({
          error: 'CLOUDFLARE_EDGE_REQUIRED',
          message: 'Direct origin bypass is disabled. Route requests via Cloudflare Edge.',
        });
        return;
      }
      next();
    });
  }

  const keyByClientIp = (req: Request) =>
    req.header('cf-connecting-ip') || req.ip || 'unknown';

  const webhookLimiter = rateLimit({
    windowMs: 60 * 1000,
    max: 300,
    keyGenerator: keyByClientIp,
    standardHeaders: true,
    legacyHeaders: false,
  });

  const clientApiLimiter = rateLimit({
    windowMs: 60 * 1000,
    max: 60,
    keyGenerator: keyByClientIp,
    standardHeaders: true,
    legacyHeaders: false,
  });

  const storeResolution = deps.taskStore
    ? { store: deps.taskStore, persistenceMode: 'custom' as const }
    : createTaskStoreFromConfig(config);

  const verifier =
    deps.verifier ??
    new GeminiWebhookVerifier({
      mode: config.webhookVerificationMode,
      webhookSecret: config.geminiWebhookSecret,
      jwksUrl: config.geminiJwksUrl,
      expectedAudience: config.webhookAudience || undefined,
      toleranceSeconds: config.webhookTimestampToleranceSeconds,
    });

  const geminiService = deps.geminiService ?? new GeminiService(config);
  const cloudflareService = deps.cloudflareService ?? new CloudflareService(config);

  app.get('/health', (req: Request, res: Response) => {
    const cfRay = req.header('cf-ray') ?? null;
    res.status(200).json({
      status: 'ok',
      service: 'ai-pro-001-gemini-webhook-backend',
      persistenceMode: storeResolution.persistenceMode,
      webhookVerificationMode: config.webhookVerificationMode,
      geminiConfigured: Boolean(config.geminiApiKey),
      webhookSecretConfigured: Boolean(config.geminiWebhookSecret),
      cloudflareConfigured: Boolean(config.cloudflareWorkerUrl || cloudflareService.isZonePurgeConfigured()),
      cloudflareEdgeActive: Boolean(cfRay || req.header('cf-connecting-ip')),
      cfRay,
      timestamp: new Date().toISOString(),
    });
  });

  // Raw body capture MUST precede express.json() for exact HMAC/digest signature verification
  app.use(
    '/api/gemini-webhook',
    webhookLimiter,
    express.raw({ type: 'application/json', limit: '2mb' }),
    createWebhookRouter({
      verifier,
      taskStore: storeResolution.store,
      geminiService,
    })
  );

  app.use(express.json({ limit: '1mb' }));

  const authMiddleware = createAuthMiddleware(config, deps.tokenVerifier);
  app.use('/api/gemini/tasks', clientApiLimiter, authMiddleware);
  app.use('/api/gemini/content-package', clientApiLimiter, authMiddleware);
  app.use('/api/cloudflare', clientApiLimiter, authMiddleware);

  app.use(
    createTasksRouter({
      taskStore: storeResolution.store,
      geminiService,
    })
  );
  app.use(createCloudflareRouter(config, cloudflareService));

  app.use((_req: Request, res: Response) => {
    res.status(404).json({ error: 'NOT_FOUND', message: 'Endpoint not found.' });
  });

  app.use((err: Error, _req: Request, res: Response, _next: NextFunction) => {
    logger.error('Unhandled request error', { message: err.message });
    res.status(500).json({ error: 'INTERNAL_ERROR', message: 'Internal server error.' });
  });

  return app;
}
