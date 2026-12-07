-- AI Pro oo1 — Initial Production PostgreSQL Schema (Cloud SQL PostgreSQL 16)
-- Covers all 12 core platform tables + Cloud Run webhook persistence

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. User accounts and profiles
CREATE TABLE IF NOT EXISTS users (
  uid TEXT PRIMARY KEY,
  email TEXT,
  display_name TEXT NOT NULL DEFAULT 'Creator',
  photo_url TEXT,
  auth_provider TEXT NOT NULL DEFAULT 'firebase',
  creator_niche TEXT NOT NULL DEFAULT 'Viral Content Creator',
  role TEXT NOT NULL DEFAULT 'USER',
  plan_tier TEXT NOT NULL DEFAULT 'FREE',
  ai_credits INTEGER NOT NULL DEFAULT 100,
  available_credits INTEGER NOT NULL DEFAULT 100,
  reward_credits INTEGER NOT NULL DEFAULT 0,
  purchased_credits INTEGER NOT NULL DEFAULT 0,
  total_generations INTEGER NOT NULL DEFAULT 0,
  is_email_verified BOOLEAN NOT NULL DEFAULT FALSE,
  is_guest BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_users_email ON users (email);

-- 2. User authentication records
CREATE TABLE IF NOT EXISTS user_auth_records (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  provider_id TEXT NOT NULL,
  provider_uid TEXT,
  firebase_project_id TEXT NOT NULL DEFAULT 'project-72348341-7835-4323-a34',
  app_package TEXT NOT NULL DEFAULT 'com.aistudio.contentgenai.vyrkzp',
  app_version TEXT,
  client_ip_hash TEXT,
  last_sign_in_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_user_auth_records_uid_time
  ON user_auth_records (user_uid, last_sign_in_at DESC);

-- 3. AI-generated content (social copy, captions, hooks, hashtags, saved items)
CREATE TABLE IF NOT EXISTS ai_generated_content (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  title TEXT NOT NULL,
  content_type TEXT NOT NULL,
  platform TEXT NOT NULL,
  topic_or_url TEXT NOT NULL DEFAULT '',
  tone TEXT NOT NULL DEFAULT 'Viral',
  hooks JSONB NOT NULL DEFAULT '[]'::jsonb,
  captions_and_body TEXT NOT NULL DEFAULT '',
  cta TEXT NOT NULL DEFAULT '',
  hashtags JSONB NOT NULL DEFAULT '[]'::jsonb,
  seo_keywords JSONB NOT NULL DEFAULT '[]'::jsonb,
  benefits JSONB NOT NULL DEFAULT '[]'::jsonb,
  introduction TEXT NOT NULL DEFAULT '',
  conclusion TEXT NOT NULL DEFAULT '',
  viral_score INTEGER NOT NULL DEFAULT 88,
  is_favorite BOOLEAN NOT NULL DEFAULT FALSE,
  raw_payload JSONB NOT NULL DEFAULT '{}'::jsonb,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ai_generated_content_uid_created
  ON ai_generated_content (user_uid, created_at DESC);

-- 4. Content generation history (audit & prompt telemetry)
CREATE TABLE IF NOT EXISTS content_generation_history (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  content_id UUID REFERENCES ai_generated_content(id) ON DELETE SET NULL,
  feature_type TEXT NOT NULL,
  model_name TEXT NOT NULL DEFAULT 'gemini-2.5-flash',
  prompt_text TEXT NOT NULL,
  platform TEXT,
  tone TEXT,
  credits_charged INTEGER NOT NULL DEFAULT 1,
  status TEXT NOT NULL DEFAULT 'SUCCEEDED',
  error_message TEXT,
  latency_ms INTEGER,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_generation_history_uid_created
  ON content_generation_history (user_uid, created_at DESC);

-- 5. AI video generation projects
CREATE TABLE IF NOT EXISTS ai_video_projects (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  title TEXT NOT NULL,
  prompt TEXT NOT NULL,
  engine TEXT NOT NULL DEFAULT 'Veo 2 (Google DeepMind)',
  style TEXT NOT NULL DEFAULT 'Cinematic 4K Ultra-Realism',
  aspect_ratio TEXT NOT NULL DEFAULT '9:16',
  resolution TEXT NOT NULL DEFAULT '1080p Full HD',
  duration_seconds INTEGER NOT NULL DEFAULT 30,
  camera_motion TEXT,
  music_track TEXT,
  voiceover_voice TEXT,
  scenes JSONB NOT NULL DEFAULT '[]'::jsonb,
  tags JSONB NOT NULL DEFAULT '[]'::jsonb,
  viral_score INTEGER NOT NULL DEFAULT 90,
  status TEXT NOT NULL DEFAULT 'COMPLETED',
  output_video_url TEXT,
  external_task_id TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ai_video_projects_uid_created
  ON ai_video_projects (user_uid, created_at DESC);

-- 6. AI video director projects
CREATE TABLE IF NOT EXISTS ai_video_director_projects (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  title TEXT NOT NULL,
  workflow_type TEXT NOT NULL DEFAULT 'TEXT_TO_VIDEO',
  idea_or_script TEXT NOT NULL,
  product_details TEXT NOT NULL DEFAULT '',
  target_audience TEXT NOT NULL DEFAULT '',
  tone TEXT NOT NULL DEFAULT 'Viral',
  aspect_ratio TEXT NOT NULL DEFAULT '9:16',
  scene_count INTEGER NOT NULL DEFAULT 5,
  storyboard_scenes JSONB NOT NULL DEFAULT '[]'::jsonb,
  production_notes TEXT NOT NULL DEFAULT '',
  approved BOOLEAN NOT NULL DEFAULT FALSE,
  status TEXT NOT NULL DEFAULT 'DRAFT',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ai_video_director_uid_created
  ON ai_video_director_projects (user_uid, created_at DESC);

-- 7. Video scripts and production prompts (image prompts, cinematic video prompts, scripts)
CREATE TABLE IF NOT EXISTS video_scripts_and_prompts (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  video_project_id UUID REFERENCES ai_video_projects(id) ON DELETE SET NULL,
  director_project_id UUID REFERENCES ai_video_director_projects(id) ON DELETE SET NULL,
  kind TEXT NOT NULL, -- VIDEO_SCRIPT | VIDEO_PROMPT | IMAGE_PROMPT
  title TEXT NOT NULL,
  platform TEXT NOT NULL DEFAULT 'TikTok',
  duration_seconds INTEGER,
  prompt_text TEXT NOT NULL,
  script_body TEXT NOT NULL DEFAULT '',
  scenes JSONB NOT NULL DEFAULT '[]'::jsonb,
  camera_directions JSONB NOT NULL DEFAULT '[]'::jsonb,
  voiceover_text TEXT NOT NULL DEFAULT '',
  audio_cues TEXT NOT NULL DEFAULT '',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_video_scripts_prompts_uid_created
  ON video_scripts_and_prompts (user_uid, created_at DESC);

-- 8. Affiliate marketing content
CREATE TABLE IF NOT EXISTS affiliate_marketing_content (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  title TEXT NOT NULL,
  product_url TEXT NOT NULL,
  affiliate_tag TEXT NOT NULL DEFAULT '',
  tracked_url TEXT NOT NULL DEFAULT '',
  product_description TEXT NOT NULL DEFAULT '',
  sales_copy TEXT NOT NULL DEFAULT '',
  tiktok_script TEXT NOT NULL DEFAULT '',
  facebook_post TEXT NOT NULL DEFAULT '',
  instagram_caption TEXT NOT NULL DEFAULT '',
  youtube_description TEXT NOT NULL DEFAULT '',
  seo_keywords JSONB NOT NULL DEFAULT '[]'::jsonb,
  clicks INTEGER NOT NULL DEFAULT 0,
  verified_conversions INTEGER NOT NULL DEFAULT 0,
  verified_commission_usd NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_affiliate_content_uid_created
  ON affiliate_marketing_content (user_uid, created_at DESC);

-- 9. Subscription plans & user subscriptions
CREATE TABLE IF NOT EXISTS subscription_plans (
  plan_code TEXT PRIMARY KEY,
  display_name TEXT NOT NULL,
  product_id TEXT,
  billing_cycle TEXT NOT NULL DEFAULT 'MONTHLY',
  price_usd NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
  daily_ai_limit INTEGER NOT NULL DEFAULT 10,
  daily_video_limit INTEGER NOT NULL DEFAULT 2,
  monthly_credits INTEGER NOT NULL DEFAULT 100,
  ads_reduced BOOLEAN NOT NULL DEFAULT FALSE,
  ads_removed BOOLEAN NOT NULL DEFAULT FALSE,
  priority_processing BOOLEAN NOT NULL DEFAULT FALSE,
  features JSONB NOT NULL DEFAULT '[]'::jsonb,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO subscription_plans (
  plan_code, display_name, product_id, billing_cycle, price_usd,
  daily_ai_limit, daily_video_limit, monthly_credits,
  ads_reduced, ads_removed, priority_processing, features
) VALUES
  ('FREE', 'Free Starter', NULL, 'NONE', 0.00, 10, 2, 100, FALSE, FALSE, FALSE,
   '["10 AI generations/day", "2 video director drafts/day", "Standard templates"]'::jsonb),
  ('BASIC', 'Basic Creator', 'basic_monthly_usd_3', 'MONTHLY', 3.00, 50, 10, 500, TRUE, FALSE, FALSE,
   '["50 AI generations/day", "10 video projects/day", "Reduced ads"]'::jsonb),
  ('STANDARD', 'Standard Creator', 'standard_monthly_usd_5', 'MONTHLY', 5.00, 250, 20, 1500, TRUE, FALSE, TRUE,
   '["250 AI generations/day", "20 video projects/day", "Priority Gemini processing"]'::jsonb),
  ('PRO', 'Pro Studio', 'pro_monthly_sub', 'MONTHLY', 9.99, 250, 30, 3000, TRUE, FALSE, TRUE,
   '["250 AI generations/day", "AI Video Director & Veo prompts", "Analytics & exports"]'::jsonb),
  ('PREMIUM', 'Premium Studio', 'premium_monthly_usd_10', 'MONTHLY', 10.00, 2000, 100, 8000, TRUE, TRUE, TRUE,
   '["2000 AI generations/day", "Ad-free workspace", "Priority processing"]'::jsonb),
  ('BUSINESS', 'Business Agency', 'business_monthly_sub', 'MONTHLY', 29.99, 5000, 200, 20000, TRUE, TRUE, TRUE,
   '["Unlimited team scale", "Zero ads", "Dedicated Cloud Run priority"]'::jsonb)
ON CONFLICT (plan_code) DO NOTHING;

CREATE TABLE IF NOT EXISTS user_subscriptions (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_uid TEXT NOT NULL UNIQUE REFERENCES users(uid) ON DELETE CASCADE,
  plan_code TEXT NOT NULL REFERENCES subscription_plans(plan_code) DEFAULT 'FREE',
  product_id TEXT,
  billing_cycle TEXT NOT NULL DEFAULT 'NONE',
  status TEXT NOT NULL DEFAULT 'ACTIVE',
  auto_renewing BOOLEAN NOT NULL DEFAULT FALSE,
  purchase_token_hash TEXT,
  current_period_start TIMESTAMPTZ,
  current_period_end TIMESTAMPTZ,
  last_verified_at TIMESTAMPTZ,
  trial_active BOOLEAN NOT NULL DEFAULT FALSE,
  payment_issue BOOLEAN NOT NULL DEFAULT FALSE,
  priority_processing BOOLEAN NOT NULL DEFAULT FALSE,
  last_status_reason TEXT NOT NULL DEFAULT '',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 10. Payment transaction records
CREATE TABLE IF NOT EXISTS payment_transactions (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  order_id TEXT,
  purchase_token_hash TEXT UNIQUE,
  product_id TEXT NOT NULL,
  product_type TEXT NOT NULL DEFAULT 'SUBS',
  billing_cycle TEXT NOT NULL DEFAULT 'MONTHLY',
  amount_usd NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
  currency_code TEXT NOT NULL DEFAULT 'USD',
  credits_granted INTEGER NOT NULL DEFAULT 0,
  plan_granted TEXT NOT NULL DEFAULT 'FREE',
  verification_status TEXT NOT NULL DEFAULT 'VERIFIED',
  provider_payload JSONB NOT NULL DEFAULT '{}'::jsonb,
  verified_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_payment_tx_uid_created
  ON payment_transactions (user_uid, created_at DESC);

-- 11. User activity and usage limits
CREATE TABLE IF NOT EXISTS user_daily_usage (
  user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  usage_date DATE NOT NULL DEFAULT CURRENT_DATE,
  ai_requests_used INTEGER NOT NULL DEFAULT 0,
  video_requests_used INTEGER NOT NULL DEFAULT 0,
  credits_spent INTEGER NOT NULL DEFAULT 0,
  rewarded_ads_watched INTEGER NOT NULL DEFAULT 0,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (user_uid, usage_date)
);

CREATE TABLE IF NOT EXISTS user_activity_logs (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
  activity_type TEXT NOT NULL,
  feature_name TEXT NOT NULL,
  credit_delta INTEGER NOT NULL DEFAULT 0,
  metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_user_activity_uid_created
  ON user_activity_logs (user_uid, created_at DESC);

-- 12. Application settings & per-user preferences
CREATE TABLE IF NOT EXISTS application_settings (
  setting_key TEXT PRIMARY KEY,
  setting_value JSONB NOT NULL,
  description TEXT NOT NULL DEFAULT '',
  updated_by_uid TEXT,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO application_settings (setting_key, setting_value, description)
VALUES
  (
    'monetization_defaults',
    '{"rewardedAdCreditAmount": 5, "dailyRewardedAdCap": 10, "freeDailyAiLimit": 10, "proDailyAiLimit": 250, "businessDailyAiLimit": 5000}'::jsonb,
    'Default daily quota and rewarded credit thresholds for AI Pro oo1'
  ),
  (
    'feature_flags',
    '{"aiContentGenerator": true, "aiVideoGenerator": true, "aiVideoDirector": true, "affiliateAssistant": true, "webhookAsyncJobs": true}'::jsonb,
    'Backend feature toggles for AI Pro oo1 modules'
  )
ON CONFLICT (setting_key) DO NOTHING;

CREATE TABLE IF NOT EXISTS user_settings (
  user_uid TEXT PRIMARY KEY REFERENCES users(uid) ON DELETE CASCADE,
  default_platform TEXT NOT NULL DEFAULT 'TikTok',
  default_tone TEXT NOT NULL DEFAULT 'Viral',
  brand_kit JSONB NOT NULL DEFAULT '{}'::jsonb,
  preferences JSONB NOT NULL DEFAULT '{}'::jsonb,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Async Gemini tasks & webhook idempotency (PostgreSQL parity)
CREATE TABLE IF NOT EXISTS gemini_async_tasks (
  task_id TEXT PRIMARY KEY,
  user_uid TEXT NOT NULL,
  task_type TEXT NOT NULL,
  model TEXT NOT NULL,
  prompt_summary TEXT NOT NULL,
  status TEXT NOT NULL,
  external_resource_name TEXT,
  output_uri TEXT,
  result_summary TEXT,
  result_payload JSONB,
  error_message TEXT,
  last_webhook_id TEXT,
  last_event_type TEXT,
  created_at_ms BIGINT NOT NULL,
  updated_at_ms BIGINT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_gemini_tasks_uid_updated
  ON gemini_async_tasks (user_uid, updated_at_ms DESC);

CREATE INDEX IF NOT EXISTS idx_gemini_tasks_external_name
  ON gemini_async_tasks (external_resource_name);

CREATE TABLE IF NOT EXISTS processed_webhooks (
  webhook_id TEXT PRIMARY KEY,
  event_type TEXT NOT NULL,
  verification_method TEXT NOT NULL,
  task_id TEXT,
  external_resource_name TEXT,
  received_at_ms BIGINT NOT NULL,
  expires_at_ms BIGINT NOT NULL
);
