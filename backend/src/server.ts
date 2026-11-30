import { loadConfig } from './config.js';
import { createApp } from './app.js';
import { logger } from './utils/logger.js';

const config = loadConfig();
const app = createApp({ config });

const server = app.listen(config.port, '0.0.0.0', () => {
  logger.info('AI Pro 001 Gemini webhook backend listening', {
    port: config.port,
    nodeEnv: config.nodeEnv,
    verificationMode: config.webhookVerificationMode,
    geminiConfigured: Boolean(config.geminiApiKey),
    webhookSecretConfigured: Boolean(config.geminiWebhookSecret),
    inMemoryFallback: config.allowInMemoryFallback,
  });
});

function shutdown(signal: string) {
  logger.info(`Received ${signal}, shutting down HTTP server cleanly.`);
  server.close(() => {
    logger.info('HTTP server closed cleanly.');
    process.exit(0);
  });
  setTimeout(() => {
    logger.warn('Forced shutdown after grace period timeout.');
    process.exit(1);
  }, 10_000).unref();
}

process.on('SIGTERM', () => shutdown('SIGTERM'));
process.on('SIGINT', () => shutdown('SIGINT'));
