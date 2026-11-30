# Cloudflare Edge Integration for AI pro 001

This folder contains the Cloudflare Worker edge gateway that sits in front of the Cloud Run backend.

## Deploy Cloudflare Worker
1. Set `CLOUD_RUN_ORIGIN` in `wrangler.toml` (or via `npx wrangler secret put CLOUD_RUN_ORIGIN`).
2. Optional shared origin protection:
   ```bash
   npx wrangler secret put CLOUDFLARE_EDGE_SECRET
   ```
3. Deploy:
   ```bash
   npx wrangler deploy
   ```
4. Set the resulting `https://ai-pro-001-edge.<subdomain>.workers.dev` URL as `CLOUDFLARE_WORKER_URL` in `.env` (or in the app's **Settings → Cloudflare Edge & CDN Security** card).

## Backend Secrets (Google Cloud Secret Manager / `backend/.env`)
- `CLOUDFLARE_ZONE_ID`: Zone ID from your Cloudflare dashboard (for CDN cache purging)
- `CLOUDFLARE_API_TOKEN`: Scoped Cloudflare API Token with `Cache Purge` permission (**never** store in Android APK)
- `CLOUDFLARE_TURNSTILE_SECRET`: Optional Turnstile verification secret (**never** store in Android APK)
- `CLOUDFLARE_EDGE_SECRET`: Optional shared header secret matching the Worker secret
