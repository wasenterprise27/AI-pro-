import { loadConfig } from './config.js';
import { createApp } from './app.js';
import { createPgPool } from './db/pool.js';
import { runMigrations } from './db/migrate.js';
import { logger } from './utils/logger.js';

async function bootstrap() {
  const config = loadConfig();
  const pgCreated = createPgPool(config);

  if (pgCreated) {
    try {
      const applied = await runMigrations(pgCreated.pool);
      logger.info('PostgreSQL schema verified on startup', {
        connectionMode: pgCreated.connectionMode,
        newlyAppliedCount: applied.length,
      });
    } catch (error) {
      logger.error('Failed running startup PostgreSQL migrations', {
        error: error instanceof Error ? error.message : String(error),
      });
      throw error;
    }
  } else if (!config.allowInMemoryFallback) {
    logger.warn(
      'PostgreSQL not configured (INSTANCE_CONNECTION_NAME / DATABASE_URL unset); running legacy task store only.'
    );
  }

  const app = createApp({
    config,
    pgPool: pgCreated?.pool ?? null,
    connectionMode: pgCreated?.connectionMode ?? 'none',
  });

  const server = app.listen(config.port, '0.0.0.0', () => {
    logger.info('AI Pro 001 Cloud Run backend listening', {
      port: config.port,
      nodeEnv: config.nodeEnv,
      gcpProjectId: config.gcpProjectId,
      gcpRegion: config.gcpRegion,
      postgresConfigured: Boolean(pgCreated),
      postgresMode: pgCreated?.connectionMode ?? 'none',
      geminiConfigured: Boolean(config.geminiApiKey),
      webhookSecretConfigured: Boolean(config.geminiWebhookSecret),
      inMemoryFallback: config.allowInMemoryFallback,
    });
  });

  function shutdown(signal: string) {
    logger.info(`Received ${signal}, shutting down HTTP server and DB pool cleanly.`);
    server.close(async () => {
      if (pgCreated) {
        await pgCreated.pool.end().catch(() => undefined);
      }
      logger.info('HTTP server and PostgreSQL pool closed cleanly.');
      process.exit(0);
    });
    setTimeout(() => {
      logger.warn('Forced shutdown after grace period timeout.');
      process.exit(1);
    }, 10_000).unref();
  }

  process.on('SIGTERM', () => shutdown('SIGTERM'));
  process.on('SIGINT', () => shutdown('SIGINT'));
}

bootstrap().catch((err) => {
  logger.error('Fatal server startup error', {
    error: err instanceof Error ? err.message : String(err),
  });
  process.exit(1);
});
