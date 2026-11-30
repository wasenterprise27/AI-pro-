#!/usr/bin/env bash
set -euo pipefail

PROJECT_ID="${GCP_PROJECT_ID:-project-72348341-7835-4323-a34}"
REGION="${GCP_REGION:-us-central1}"
SERVICE_NAME="${CLOUD_RUN_SERVICE:-ai-pro-001-gemini-webhook}"

echo "==> Configuring Google Cloud project: ${PROJECT_ID} (${REGION})"
gcloud config set project "${PROJECT_ID}"

echo "==> Enabling required Google Cloud APIs (Cloud Run, Cloud Build, Secret Manager, Firestore)"
gcloud services enable \
  run.googleapis.com \
  cloudbuild.googleapis.com \
  artifactregistry.googleapis.com \
  secretmanager.googleapis.com \
  firestore.googleapis.com

echo "==> Verifying Secret Manager entries exist..."
for SECRET_NAME in GEMINI_API_KEY GEMINI_WEBHOOK_SECRET; do
  if ! gcloud secrets describe "${SECRET_NAME}" >/dev/null 2>&1; then
    echo "Creating placeholder secret '${SECRET_NAME}' (add your real secret version next)..."
    gcloud secrets create "${SECRET_NAME}" --replication-policy="automatic"
  fi
done

echo "==> Deploying ${SERVICE_NAME} to Google Cloud Run..."
gcloud run deploy "${SERVICE_NAME}" \
  --source . \
  --region "${REGION}" \
  --platform managed \
  --allow-unauthenticated \
  --port 8080 \
  --min-instances 0 \
  --max-instances 10 \
  --set-env-vars "NODE_ENV=production,FIREBASE_PROJECT_ID=${PROJECT_ID},GEMINI_WEBHOOK_VERIFICATION_MODE=auto" \
  --set-secrets "GEMINI_API_KEY=GEMINI_API_KEY:latest,GEMINI_WEBHOOK_SECRET=GEMINI_WEBHOOK_SECRET:latest"

SERVICE_URL="$(gcloud run services describe "${SERVICE_NAME}" --region "${REGION}" --format='value(status.url)')"

echo "==> Updating PUBLIC_BASE_URL on Cloud Run to ${SERVICE_URL}"
gcloud run services update "${SERVICE_NAME}" \
  --region "${REGION}" \
  --update-env-vars "PUBLIC_BASE_URL=${SERVICE_URL}"

echo ""
echo "=========================================================="
echo "Backend URL:          ${SERVICE_URL}"
echo "Gemini Webhook URL:   ${SERVICE_URL}/api/gemini-webhook"
echo "Healthcheck URL:      ${SERVICE_URL}/health"
echo "=========================================================="
echo ""
echo "Next steps:"
echo "1) Register your webhook URL with Gemini WebhookService (or pass dynamic webhookConfig):"
echo "   GEMINI_API_KEY=<your-key> PUBLIC_BASE_URL=${SERVICE_URL} npm run webhook:register"
echo "2) Store the returned signingSecret (whsec_...) in Secret Manager:"
echo "   printf '%s' 'whsec_...' | gcloud secrets versions add GEMINI_WEBHOOK_SECRET --data-file=-"
echo "3) Set BACKEND_BASE_URL=${SERVICE_URL} in your Android .env or AI Studio Secrets panel."
