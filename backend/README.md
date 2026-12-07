# AI Pro oo1 — Cloud Run & Cloud SQL PostgreSQL Backend

Production Node.js / TypeScript backend for **AI Pro oo1** (`com.aistudio.contentgenai.vyrkzp`), hosted on **Google Cloud Run** (`europe-west2`) and connected to **Google Cloud SQL for PostgreSQL 16** in project **`praxis-zoo-501206-t0`** (`748036998873`).

## Infrastructure Details

- **GCP Project ID**: `praxis-zoo-501206-t0` (`748036998873`)
- **Region**: `europe-west2`
- **Cloud SQL Instance**: `ai-pro-oo1-db` (`praxis-zoo-501206-t0:europe-west2:ai-pro-oo1-db`)
- **Database / User**: `ai_pro_oo1` / `ai_pro_oo1_user`
- **BigQuery Dataset ID**: `ai_pro_oo1` (`praxis-zoo-501206-t0.ai_pro_oo1`, location `europe-west2`)
- **Firebase Auth Verification Project**: `project-72348341-7835-4323-a34` (matches `app/google-services.json`)

## Database Schema (12 Core Tables + Async Webhooks)

Managed via SQL migrations in `migrations/001_initial_schema.sql` and applied automatically on Cloud Run startup (or manually via `npm run db:migrate`):

1. `users` — User accounts, profiles, plan tier, and credit balances
2. `user_auth_records` — Firebase/Google authentication records
3. `ai_generated_content` — Saved captions, hooks, hashtags, blogs, ads, and favorites
4. `content_generation_history` — Prompt audit trail, model telemetry, credits charged
5. `ai_video_projects` — AI Video Generator projects, scenes, engines, and metadata
6. `ai_video_director_projects` — AI Video Director storyboards and approval status
7. `video_scripts_and_prompts` — 15s/30s/60s/Shorts/Long-form scripts, video & image prompts
8. `affiliate_marketing_content` — Product descriptions, sales copy, platform scripts, SEO keywords, and click tracking
9. `subscription_plans` & `user_subscriptions` — Plan catalog and active creator subscriptions
10. `payment_transactions` — Idempotent Google Play Billing purchase records (`purchase_token_hash`)
11. `user_daily_usage` & `user_activity_logs` — Daily AI/video limits and credit activity
12. `application_settings` & `user_settings` — Global app flags/defaults and creator preferences

## Key Endpoints

- `GET /health` — Service & live PostgreSQL connectivity check (`SELECT 1`)
- `POST /api/users/sync`, `GET /api/users/me`, `PUT /api/users/me`
- `POST /api/ai/content-package`, `POST /api/ai/video-script`, `POST /api/ai/video-generator`, `POST /api/ai/video-director`, `POST /api/ai/affiliate`, `POST /api/ai/assistant`
- `GET /api/projects`, `GET /api/projects/videos`, `GET /api/projects/director`, `GET /api/projects/scripts`, `GET /api/projects/affiliate`, `GET /api/history`
- `GET /api/subscriptions/plans`, `GET /api/subscriptions/me`, `POST /api/subscriptions/verify-purchase`
- `GET /api/usage/summary`, `POST /api/usage/consume`
- `GET /api/settings/app`, `PUT /api/settings/app`, `GET /api/settings/me`, `PUT /api/settings/me`
- `GET /api/dataset/info` — Integrated Dataset ID (`ai_pro_oo1`) and Cloud SQL mapping
- `POST /api/gemini-webhook`, `POST /api/gemini/tasks/*`, `GET /api/gemini/tasks`

## Provision & Deploy in Google Cloud Shell

```bash
# 1. Create Cloud SQL PostgreSQL 16 instance, DB, and user
gcloud config set project praxis-zoo-501206-t0
gcloud services enable sqladmin.googleapis.com run.googleapis.com secretmanager.googleapis.com cloudbuild.googleapis.com artifactregistry.googleapis.com compute.googleapis.com

gcloud sql instances create ai-pro-oo1-db \
  --database-version=POSTGRES_16 \
  --tier=db-f1-micro \
  --region=europe-west2 \
  --storage-type=SSD \
  --storage-size=10GB

gcloud sql databases create ai_pro_oo1 --instance=ai-pro-oo1-db
gcloud sql users create ai_pro_oo1_user --instance=ai-pro-oo1-db --password="YOUR_STRONG_PASSWORD"

# 2. Store secrets in Secret Manager
printf '%s' 'YOUR_STRONG_PASSWORD' | gcloud secrets create DB_PASSWORD --replication-policy="automatic" --data-file=-
printf '%s' 'YOUR_GEMINI_API_KEY' | gcloud secrets create GEMINI_API_KEY --replication-policy="automatic" --data-file=-
printf '%s' 'whsec_REPLACE_AFTER_WEBHOOK_REGISTRATION' | gcloud secrets create GEMINI_WEBHOOK_SECRET --replication-policy="automatic" --data-file=-

# 3. Deploy backend to Cloud Run (europe-west2) with Cloud SQL connected
cd backend
chmod +x deploy-cloud-run.sh
./deploy-cloud-run.sh
```
