import express, { type Request, type Response, type NextFunction, type Router } from 'express';
import cors from 'cors';
import helmet from 'helmet';
import rateLimit from 'express-rate-limit';
import type { Pool } from 'pg';
import type { AppConfig } from './config.js';
import { checkDatabaseHealth, createPgPool } from './db/pool.js';
import { GeminiWebhookVerifier } from './security/webhookVerifier.js';
import {
  FirestoreTaskStore,
  InMemoryTaskStore,
  type TaskStore,
} from './store/taskStore.js';
import { PostgresTaskStore } from './store/postgresTaskStore.js';
import type { AppDatabaseStore } from './store/appStoreTypes.js';
import { PostgresAppStore } from './store/postgresAppStore.js';
import { InMemoryAppStore } from './store/inMemoryAppStore.js';
import { getFirebaseFirestore } from './firebaseAdmin.js';
import { GeminiService } from './services/geminiService.js';
import { CloudflareService } from './services/cloudflareService.js';
import { createAuthMiddleware, type TokenVerifierFn } from './middleware/auth.js';
import { createWebhookRouter } from './routes/webhook.js';
import { createTasksRouter } from './routes/tasks.js';
import { createCloudflareRouter } from './routes/cloudflare.js';
import { createAiContentRouter } from './routes/aiContent.js';
import { createProjectsAndUsersRouter } from './routes/projectsAndUsers.js';
import { logger } from './utils/logger.js';

export interface AppDependencies {
  config: AppConfig;
  pgPool?: Pool | null;
  connectionMode?: 'unix_socket' | 'tcp' | 'connection_url' | 'none';
  taskStore?: TaskStore;
  appStore?: AppDatabaseStore;
  verifier?: GeminiWebhookVerifier;
  geminiService?: GeminiService;
  cloudflareService?: CloudflareService;
  tokenVerifier?: TokenVerifierFn;
}

/**
 * Ensures Express 4 async route rejections always forward to the global error handler
 * instead of triggering an unhandled rejection.
 */
function guardAsyncRoutes(router: Router): Router {
  const layers = (router as unknown as { stack?: Array<{ route?: { stack: Array<{ handle: Function }> } }> }).stack;
  if (!Array.isArray(layers)) return router;
  for (const layer of layers) {
    const route = layer.route;
    if (!route || !Array.isArray(route.stack)) continue;
    for (const routeLayer of route.stack) {
      const orig = routeLayer.handle;
      if (orig.length <= 3) {
        routeLayer.handle = function (req: Request, res: Response, next: NextFunction) {
          Promise.resolve(orig.call(this, req, res, next)).catch(next);
        };
      }
    }
  }
  return router;
}

export function resolveStores(deps: AppDependencies): {
  pgPool: Pool | null;
  connectionMode: 'unix_socket' | 'tcp' | 'connection_url' | 'none';
  taskStore: TaskStore;
  appStore: AppDatabaseStore | null;
  persistenceMode: 'postgres' | 'firestore' | 'in_memory' | 'custom';
} {
  let pgPool = deps.pgPool ?? null;
  let connectionMode = deps.connectionMode ?? 'none';

  if (pgPool === null && !deps.taskStore && !deps.config.allowInMemoryFallback) {
    const created = createPgPool(deps.config);
    if (created) {
      pgPool = created.pool;
      connectionMode = created.connectionMode;
    }
  }

  if (pgPool) {
    return {
      pgPool,
      connectionMode,
      taskStore: deps.taskStore ?? new PostgresTaskStore(pgPool),
      appStore: deps.appStore ?? new PostgresAppStore(pgPool),
      persistenceMode: 'postgres',
    };
  }

  if (deps.config.allowInMemoryFallback) {
    logger.warn('Backend stores initialized in IN-MEMORY mode (ALLOW_IN_MEMORY_FALLBACK=true).');
    return {
      pgPool: null,
      connectionMode: 'none',
      taskStore: deps.taskStore ?? new InMemoryTaskStore(),
      appStore: deps.appStore ?? new InMemoryAppStore(),
      persistenceMode: 'in_memory',
    };
  }

  if (deps.taskStore || deps.appStore) {
    return {
      pgPool: null,
      connectionMode: 'none',
      taskStore: deps.taskStore ?? new InMemoryTaskStore(),
      appStore: deps.appStore ?? null,
      persistenceMode: 'custom',
    };
  }

  const db = getFirebaseFirestore(deps.config.firebaseProjectId);
  return {
    pgPool: null,
    connectionMode: 'none',
    taskStore: new FirestoreTaskStore(db),
    appStore: null,
    persistenceMode: 'firestore',
  };
}

export function createApp(deps: AppDependencies) {
  const { config } = deps;
  const app = express();

  app.set('trust proxy', 1);
  app.disable('x-powered-by');

  app.use(
    helmet({
      contentSecurityPolicy: false,
    })
  );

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
        methods: ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'OPTIONS'],
        allowedHeaders: [
          'Content-Type',
          'Authorization',
          'X-Firebase-AppCheck',
          'CF-Turnstile-Response',
        ],
      })
    );
  }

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
    max: 90,
    keyGenerator: keyByClientIp,
    standardHeaders: true,
    legacyHeaders: false,
  });

  const stores = resolveStores(deps);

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

  app.get('/health', async (req: Request, res: Response) => {
    const cfRay = req.header('cf-ray') ?? null;
    const dbHealth = await checkDatabaseHealth(stores.pgPool, stores.connectionMode);
    const healthy = !dbHealth.configured || dbHealth.connected;

    res.status(healthy ? 200 : 503).json({
      status: healthy ? 'ok' : 'degraded',
      service: 'ai-pro-001-cloud-run-backend',
      gcpProjectId: config.gcpProjectId,
      gcpRegion: config.gcpRegion,
      persistenceMode: stores.persistenceMode,
      database: {
        configured: dbHealth.configured,
        connected: dbHealth.connected,
        connectionMode: dbHealth.connectionMode,
        latencyMs: dbHealth.latencyMs,
      },
      dataset: {
        datasetId: config.bigqueryDatasetId,
        fullDatasetReference: `${config.gcpProjectId}.${config.bigqueryDatasetId}`,
        location: config.gcpRegion,
        cloudSqlConnectionName:
          config.instanceConnectionName || `${config.gcpProjectId}:${config.gcpRegion}:ai-pro-oo1-db`,
        bigqueryConnectionId: config.bigqueryConnectionId,
      },
      webhookVerificationMode: config.webhookVerificationMode,
      geminiConfigured: Boolean(config.geminiApiKey),
      webhookSecretConfigured: Boolean(config.geminiWebhookSecret),
      cloudflareConfigured: Boolean(
        config.cloudflareWorkerUrl || cloudflareService.isZonePurgeConfigured()
      ),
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
      taskStore: stores.taskStore,
      geminiService,
    })
  );

  app.use(express.json({ limit: '1mb' }));

  const authMiddleware = createAuthMiddleware(config, deps.tokenVerifier);
  app.use('/api/gemini/tasks', clientApiLimiter, authMiddleware);
  app.use('/api/gemini/content-package', clientApiLimiter, authMiddleware);
  app.use('/api/ai', clientApiLimiter, authMiddleware);
  app.use('/api/users', clientApiLimiter, authMiddleware);
  app.use('/api/projects', clientApiLimiter, authMiddleware);
  app.use('/api/history', clientApiLimiter, authMiddleware);
  app.use('/api/subscriptions/me', clientApiLimiter, authMiddleware);
  app.use('/api/subscriptions/verify-purchase', clientApiLimiter, authMiddleware);
  app.use('/api/usage', clientApiLimiter, authMiddleware);
  app.use('/api/settings/me', clientApiLimiter, authMiddleware);
  app.put('/api/settings/app', clientApiLimiter, authMiddleware);
  app.use('/api/dataset', clientApiLimiter, authMiddleware);
  app.use('/api/cloudflare', clientApiLimiter, authMiddleware);

  app.use(
    guardAsyncRoutes(
      createTasksRouter({
        taskStore: stores.taskStore,
        geminiService,
      })
    )
  );

  if (stores.appStore) {
    app.use(
      guardAsyncRoutes(
        createAiContentRouter({
          appStore: stores.appStore,
          geminiService,
        })
      )
    );
    app.use(guardAsyncRoutes(createProjectsAndUsersRouter(stores.appStore, config)));
  }

  app.use(guardAsyncRoutes(createCloudflareRouter(config, cloudflareService)));

  app.use((_req: Request, res: Response) => {
    res.status(404).json({ error: 'NOT_FOUND', message: 'Endpoint not found.' });
  });

  app.use((err: Error, _req: Request, res: Response, _next: NextFunction) => {
    logger.error('Unhandled request error', { message: err.message });
    res.status(500).json({ error: 'INTERNAL_ERROR', message: 'Internal server error.' });
  });

  return app;
}
