import dotenv from 'dotenv';
import { z } from 'zod';

dotenv.config();

const EnvSchema = z.object({
  PORT: z.coerce.number().int().min(1).max(65535).default(8080),
  NODE_ENV: z.enum(['development', 'test', 'production']).default('development'),
  PUBLIC_BASE_URL: z.string().trim().optional().default(''),
  GEMINI_API_KEY: z.string().trim().optional().default(''),
  GEMINI_WEBHOOK_SECRET: z.string().trim().optional().default(''),
  GEMINI_WEBHOOK_VERIFICATION_MODE: z.enum(['auto', 'static', 'dynamic']).default('auto'),
  GEMINI_WEBHOOK_AUDIENCE: z.string().trim().optional().default(''),
  GEMINI_JWKS_URL: z
    .string()
    .url()
    .default('https://generativelanguage.googleapis.com/.well-known/jwks.json'),
  WEBHOOK_TIMESTAMP_TOLERANCE_SECONDS: z.coerce.number().int().min(30).max(3600).default(300),
  FIREBASE_PROJECT_ID: z.string().trim().default('project-72348341-7835-4323-a34'),
  REQUIRE_APP_CHECK: z
    .enum(['true', 'false'])
    .optional()
    .default('false')
    .transform((v) => v === 'true'),
  ALLOWED_ORIGINS: z.string().trim().optional().default(''),
  ALLOW_IN_MEMORY_FALLBACK: z
    .enum(['true', 'false'])
    .optional()
    .default('false')
    .transform((v) => v === 'true'),
  CLOUDFLARE_ACCOUNT_ID: z.string().trim().optional().default(''),
  CLOUDFLARE_ZONE_ID: z.string().trim().optional().default(''),
  CLOUDFLARE_API_TOKEN: z.string().trim().optional().default(''),
  CLOUDFLARE_WORKER_URL: z.string().trim().optional().default(''),
  CLOUDFLARE_TURNSTILE_SECRET: z.string().trim().optional().default(''),
  CLOUDFLARE_EDGE_SECRET: z.string().trim().optional().default(''),
});

export interface AppConfig {
  port: number;
  nodeEnv: 'development' | 'test' | 'production';
  publicBaseUrl: string;
  geminiApiKey: string;
  geminiWebhookSecret: string;
  webhookVerificationMode: 'auto' | 'static' | 'dynamic';
  webhookAudience: string;
  geminiJwksUrl: string;
  webhookTimestampToleranceSeconds: number;
  firebaseProjectId: string;
  requireAppCheck: boolean;
  allowedOrigins: string[];
  allowInMemoryFallback: boolean;
  cloudflareAccountId: string;
  cloudflareZoneId: string;
  cloudflareApiToken: string;
  cloudflareWorkerUrl: string;
  cloudflareTurnstileSecret: string;
  cloudflareEdgeSecret: string;
}

export function loadConfig(env: NodeJS.ProcessEnv = process.env): AppConfig {
  const parsed = EnvSchema.parse(env);
  const allowedOrigins = parsed.ALLOWED_ORIGINS
    ? parsed.ALLOWED_ORIGINS.split(',')
        .map((origin) => origin.trim())
        .filter(Boolean)
    : [];

  return {
    port: parsed.PORT,
    nodeEnv: parsed.NODE_ENV,
    publicBaseUrl: parsed.PUBLIC_BASE_URL.replace(/\/+$/, ''),
    geminiApiKey: parsed.GEMINI_API_KEY,
    geminiWebhookSecret: parsed.GEMINI_WEBHOOK_SECRET,
    webhookVerificationMode: parsed.GEMINI_WEBHOOK_VERIFICATION_MODE,
    webhookAudience: parsed.GEMINI_WEBHOOK_AUDIENCE,
    geminiJwksUrl: parsed.GEMINI_JWKS_URL,
    webhookTimestampToleranceSeconds: parsed.WEBHOOK_TIMESTAMP_TOLERANCE_SECONDS,
    firebaseProjectId: parsed.FIREBASE_PROJECT_ID,
    requireAppCheck: parsed.REQUIRE_APP_CHECK,
    allowedOrigins,
    allowInMemoryFallback: parsed.ALLOW_IN_MEMORY_FALLBACK,
    cloudflareAccountId: parsed.CLOUDFLARE_ACCOUNT_ID,
    cloudflareZoneId: parsed.CLOUDFLARE_ZONE_ID,
    cloudflareApiToken: parsed.CLOUDFLARE_API_TOKEN,
    cloudflareWorkerUrl: parsed.CLOUDFLARE_WORKER_URL.replace(/\/+$/, ''),
    cloudflareTurnstileSecret: parsed.CLOUDFLARE_TURNSTILE_SECRET,
    cloudflareEdgeSecret: parsed.CLOUDFLARE_EDGE_SECRET,
  };
}
