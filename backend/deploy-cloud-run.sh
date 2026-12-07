#!/usr/bin/env bash
set -euo pipefail

PROJECT_ID="${GCP_PROJECT_ID:-praxis-zoo-501206-t0}"
PROJECT_NUMBER="${GCP_PROJECT_NUMBER:-748036998873}"
REGION="${GCP_REGION:-europe-west2}"
FIREBASE_PROJECT_ID="${FIREBASE_PROJECT_ID:-project-72348341-7835-4323-a34}"
DB_INSTANCE="${DB_INSTANCE:-ai-pro-oo1-db}"
DB_NAME="${DB_NAME:-ai_pro_oo1}"
DB_USER="${DB_USER:-ai_pro_oo1_user}"
BIGQUERY_DATASET_ID="${BIGQUERY_DATASET_ID:-ai_pro_oo1}"
BIGQUERY_CONNECTION_ID="${BIGQUERY_CONNECTION_ID:-ai-pro-oo1-cloudsql}"
INSTANCE_CONNECTION_NAME="${PROJECT_ID}:${REGION}:${DB_INSTANCE}"
SERVICE_NAME="${CLOUD_RUN_SERVICE:-ai-pro-oo1-backend}"
RUN_SA="${CLOUD_RUN_SERVICE_ACCOUNT:-${PROJECT_NUMBER}-compute@developer.gserviceaccount.com}"

echo "==> Configuring Google Cloud project: ${PROJECT_ID} (${REGION})"
gcloud config set project "${PROJECT_ID}"

echo "==> Enabling required Google Cloud APIs (Cloud SQL, Cloud Run, Cloud Build, Secret Manager, Artifact Registry)"
gcloud services enable \
  sqladmin.googleapis.com \
  run.googleapis.com \
  cloudbuild.googleapis.com \
  artifactregistry.googleapis.com \
  secretmanager.googleapis.com \
  compute.googleapis.com

echo "==> Verifying Secret Manager entries exist (DB_PASSWORD, GEMINI_API_KEY, GEMINI_WEBHOOK_SECRET)..."
for SECRET_NAME in DB_PASSWORD GEMINI_API_KEY GEMINI_WEBHOOK_SECRET; do
  if ! gcloud secrets describe "${SECRET_NAME}" >/dev/null 2>&1; then
    echo "Creating empty secret container '${SECRET_NAME}' (populate its version before production use)..."
    gcloud secrets create "${SECRET_NAME}" --replication-policy="automatic"
  fi
  gcloud secrets add-iam-policy-binding "${SECRET_NAME}" \
    --member="serviceAccount:${RUN_SA}" \
    --role="roles/secretmanager.secretAccessor" >/dev/null
done

echo "==> Granting Cloud SQL Client role to Cloud Run service account ${RUN_SA}"
gcloud projects add-iam-policy-binding "${PROJECT_ID}" \
  --member="serviceAccount:${RUN_SA}" \
  --role="roles/cloudsql.client" >/dev/null

echo "==> Deploying ${SERVICE_NAME} to Google Cloud Run (${REGION}) with Cloud SQL attached..."
gcloud run deploy "${SERVICE_NAME}" \
  --source . \
  --region "${REGION}" \
  --platform managed \
  --service-account "${RUN_SA}" \
  --allow-unauthenticated \
  --port 8080 \
  --min-instances 0 \
  --max-instances 10 \
  --add-cloudsql-instances "${INSTANCE_CONNECTION_NAME}" \
  --set-env-vars "NODE_ENV=production,GCP_PROJECT_ID=${PROJECT_ID},GCP_REGION=${REGION},FIREBASE_PROJECT_ID=${FIREBASE_PROJECT_ID},INSTANCE_CONNECTION_NAME=${INSTANCE_CONNECTION_NAME},DB_NAME=${DB_NAME},DB_USER=${DB_USER},BIGQUERY_DATASET_ID=${BIGQUERY_DATASET_ID},BIGQUERY_CONNECTION_ID=${BIGQUERY_CONNECTION_ID},GEMINI_WEBHOOK_VERIFICATION_MODE=auto,ALLOW_IN_MEMORY_FALLBACK=false" \
  --set-secrets "DB_PASSWORD=DB_PASSWORD:latest,GEMINI_API_KEY=GEMINI_API_KEY:latest,GEMINI_WEBHOOK_SECRET=GEMINI_WEBHOOK_SECRET:latest"

SERVICE_URL="$(gcloud run services describe "${SERVICE_NAME}" --region "${REGION}" --format='value(status.url)')"

echo "==> Updating PUBLIC_BASE_URL on Cloud Run to ${SERVICE_URL}"
gcloud run services update "${SERVICE_NAME}" \
  --region "${REGION}" \
  --update-env-vars "PUBLIC_BASE_URL=${SERVICE_URL}"

echo ""
echo "=========================================================="
echo "Cloud Run URL:        ${SERVICE_URL}"
echo "Cloud SQL Instance:   ${INSTANCE_CONNECTION_NAME}"
echo "Database / User:      ${DB_NAME} / ${DB_USER}"
echo "Healthcheck URL:      ${SERVICE_URL}/health"
echo "Gemini Webhook URL:   ${SERVICE_URL}/api/gemini-webhook"
echo "=========================================================="
echo ""
echo "Next steps:"
echo "1) Verify healthcheck & PostgreSQL connectivity:"
echo "   curl -fsSL ${SERVICE_URL}/health"
echo "2) Set BACKEND_BASE_URL=${SERVICE_URL} in your Android .env or AI Studio Secrets panel."
