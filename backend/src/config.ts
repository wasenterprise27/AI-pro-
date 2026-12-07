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
  GCP_PROJECT_ID: z.string().trim().default('praxis-zoo-501206-t0'),
  GCP_REGION: z.string().trim().default('europe-west2'),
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
  // PostgreSQL / Cloud SQL configuration (credentials kept exclusively server-side / Secret Manager)
  DATABASE_URL: z.string().trim().optional().default(''),
  INSTANCE_CONNECTION_NAME: z.string().trim().optional().default(''),
  DB_HOST: z.string().trim().optional().default(''),
  DB_PORT: z.coerce.number().int().min(1).max(65535).default(5432),
  DB_NAME: z.string().trim().optional().default('ai_pro_oo1'),
  DB_USER: z.string().trim().optional().default('ai_pro_oo1_user'),
  DB_PASSWORD: z.string().optional().default(''),
  DB_SSL: z
    .enum(['true', 'false'])
    .optional()
    .default('false')
    .transform((v) => v === 'true'),
  BIGQUERY_DATASET_ID: z
    .string()
    .trim()
    .regex(/^[a-zA-Z0-9_]+$/, 'BIGQUERY_DATASET_ID must contain only letters, numbers, and underscores')
    .default('ai_pro_oo1'),
  BIGQUERY_CONNECTION_ID: z.string().trim().optional().default('ai-pro-oo1-cloudsql'),
  ADMIN_EMAILS: z
    .string()
    .trim()
    .optional()
    .default('stephenampangwapyalenge@gmail.com'),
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
  gcpProjectId: string;
  gcpRegion: string;
  requireAppCheck: boolean;
  allowedOrigins: string[];
  allowInMemoryFallback: boolean;
  databaseUrl: string;
  instanceConnectionName: string;
  dbHost: string;
  dbPort: number;
  dbName: string;
  dbUser: string;
  dbPassword: string;
  dbSsl: boolean;
  bigqueryDatasetId: string;
  bigqueryConnectionId: string;
  adminEmails: string[];
  cloudflareAccountId: string;
  cloudflareZoneId: string;
  cloudflareApiToken: string;
  cloudflareWorkerUrl: string;
  cloudflareTurnstileSecret: string;
  cloudflareEdgeSecret: string;
}

export function isPostgresConfigured(config: AppConfig): boolean {
  if (config.databaseUrl.length > 0) return true;
  const hasSocketOrHost =
    config.instanceConnectionName.length > 0 || config.dbHost.length > 0;
  return hasSocketOrHost && config.dbName.length > 0 && config.dbUser.length > 0;
}

export function loadConfig(env: NodeJS.ProcessEnv = process.env): AppConfig {
  const parsed = EnvSchema.parse(env);
  const allowedOrigins = parsed.ALLOWED_ORIGINS
    ? parsed.ALLOWED_ORIGINS.split(',')
        .map((origin) => origin.trim())
        .filter(Boolean)
    : [];
  const adminEmails = parsed.ADMIN_EMAILS
    ? parsed.ADMIN_EMAILS.split(',')
        .map((email) => email.trim().toLowerCase())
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
    gcpProjectId: parsed.GCP_PROJECT_ID,
    gcpRegion: parsed.GCP_REGION,
    requireAppCheck: parsed.REQUIRE_APP_CHECK,
    allowedOrigins,
    allowInMemoryFallback: parsed.ALLOW_IN_MEMORY_FALLBACK,
    databaseUrl: parsed.DATABASE_URL,
    instanceConnectionName: parsed.INSTANCE_CONNECTION_NAME,
    dbHost: parsed.DB_HOST,
    dbPort: parsed.DB_PORT,
    dbName: parsed.DB_NAME,
    dbUser: parsed.DB_USER,
    dbPassword: parsed.DB_PASSWORD,
    dbSsl: parsed.DB_SSL,
    bigqueryDatasetId: parsed.BIGQUERY_DATASET_ID,
    bigqueryConnectionId: parsed.BIGQUERY_CONNECTION_ID,
    adminEmails,
    cloudflareAccountId: parsed.CLOUDFLARE_ACCOUNT_ID,
    cloudflareZoneId: parsed.CLOUDFLARE_ZONE_ID,
    cloudflareApiToken: parsed.CLOUDFLARE_API_TOKEN,
    cloudflareWorkerUrl: parsed.CLOUDFLARE_WORKER_URL.replace(/\/+$/, ''),
    cloudflareTurnstileSecret: parsed.CLOUDFLARE_TURNSTILE_SECRET,
    cloudflareEdgeSecret: parsed.CLOUDFLARE_EDGE_SECRET,
  };
}
