# AI Pro 001 — Gemini API Webhook & Cloud Run Backend

Production-ready Node.js / TypeScript backend for **AI Pro 001** (`com.aistudio.contentgenai.vyrkzp`), designed for **Google Cloud Run** and **Google Cloud Secret Manager**.

## Endpoints

- `GET /health` — Cloud Run readiness/liveness probe.
- `POST /api/gemini-webhook` — Official Gemini API webhook receiver supporting:
  - **Static Webhooks**: Standard Webhooks HMAC-SHA256 verification (`whsec_...` secret, `webhook-id`, `webhook-timestamp`, `webhook-signature`).
  - **Dynamic Webhooks**: RS256 JWT verification via Google's official JWKS endpoint (`https://generativelanguage.googleapis.com/.well-known/jwks.json`).
  - Replay-window protection (`±300s` default) and Firestore transaction idempotency (`processed_webhooks/{webhookId}`).
  - Safe handling of succeeded (`batch.succeeded`, `interaction.completed`, `video.generated`), failed/expired (`batch.failed`, `batch.expired`, `interaction.failed`), and pending/action-required (`interaction.requires_action`, `IN_PROGRESS`, `PENDING`) events.
- `POST /api/gemini/tasks/batch` — Authenticated async Gemini Batch API job submission with `webhookConfig`.
- `POST /api/gemini/tasks/video` — Authenticated async Veo video generation LRO submission with `webhookConfig`.
- `POST /api/gemini/tasks/interaction` — Authenticated async Interactions API submission with `webhook_config`.
- `GET /api/gemini/tasks` & `GET /api/gemini/tasks/:taskId` — Authenticated task listing and status retrieval scoped to the signed-in Firebase user.

## Asynchronous Gemini Operations Supporting Webhooks

1. **Batch API** (`batchGenerateContent` — `batch.succeeded`, `batch.failed`, `batch.expired`)
2. **Interactions API** (`interactions` — `interaction.completed`, `interaction.failed`, `interaction.requires_action`)
3. **Veo Video Generation LROs** (`predictLongRunning` — `video.generated`)

*(Standard synchronous `generateContent` responses return immediately over HTTP and do not emit webhook notifications.)*

## Deploying to Google Cloud Run

```bash
cd backend

# 1. Authenticate & set GCP project
gcloud auth login
gcloud config set project project-72348341-7835-4323-a34

# 2. Store server-side secrets in Google Cloud Secret Manager
printf '%s' 'YOUR_GEMINI_API_KEY' | gcloud secrets create GEMINI_API_KEY --data-file=-
# (Create GEMINI_WEBHOOK_SECRET after registering the static webhook below, or store your whsec_... secret)
printf '%s' 'whsec_REPLACE_AFTER_REGISTRATION' | gcloud secrets create GEMINI_WEBHOOK_SECRET --data-file=-

# 3. Deploy to Cloud Run
chmod +x deploy-cloud-run.sh
./deploy-cloud-run.sh
```

## Registering & Testing the Webhook

1. Register the deployed Cloud Run `/api/gemini-webhook` URL with Gemini `WebhookService`:
   ```bash
   GEMINI_API_KEY="YOUR_KEY" \
   PUBLIC_BASE_URL="https://<your-cloud-run-url>" \
   npm run webhook:register
   ```
2. Save the returned `signingSecret` (`whsec_...`) to Secret Manager:
   ```bash
   printf '%s' 'whsec_YOUR_SECRET' | gcloud secrets versions add GEMINI_WEBHOOK_SECRET --data-file=-
   ```
3. Run the automated verification suite locally:
   ```bash
   npm install
   npm test
   ```
4. Configure Android app build secret (non-secret URL only) in root `.env` or AI Studio Secrets panel:
   ```env
   BACKEND_BASE_URL=https://<your-cloud-run-url>
   ```
