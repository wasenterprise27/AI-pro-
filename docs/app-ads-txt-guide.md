# Google AdMob Authorized Digital Sellers (`app-ads.txt`) Guide

## 1. Application & Publisher Identifiers
* **Application**: AI Pro 001
* **Package**: `com.aistudio.contentgenai.vyrkzp`
* **Publisher Account**: `pub-9757418710068205`
* **Developer Website**: `https://wasenterprise27.github.io/`
* **Target Verification URL**: `https://wasenterprise27.github.io/app-ads.txt`

## 2. Authorized Record
```text
google.com, pub-9757418710068205, DIRECT, f08c47fec0942fa0
```

### Breakdown of Fields:
| Field | Value | Description |
|---|---|---|
| **Domain of the Ad System** | `google.com` | Canonical domain for Google AdMob and Google Ad Manager systems. |
| **Publisher Account ID** | `pub-9757418710068205` | Your Google AdMob publisher account identifier. |
| **Relationship** | `DIRECT` | Indicates that you, as the app developer/publisher, directly control the ad inventory and account. |
| **Certification Authority ID** | `f08c47fec0942fa0` | Google's Trustworthy Accountability Group (TAG) ID. |

---

## 3. GitHub Pages Deployment Instructions

1. **Confirm Repository & Pages Source**:
   * Push your repository changes (including `docs/app-ads.txt`, `docs/.nojekyll`, and `.github/workflows/jekyll-gh-pages.yml`) to the `main` branch of `wasenterprise27/wasenterprise27.github.io` (or publish `app-ads.txt` directly to the root of your `wasenterprise27.github.io` repository).
   * In GitHub **Settings → Pages**:
     * **Recommended (GitHub Actions)**: Set **Source** to **GitHub Actions** (uses `.github/workflows/jekyll-gh-pages.yml` to publish `./docs` as a static site).
     * **Alternative (Branch Deploy)**: Set **Source** to **Deploy from a branch**, **Branch** to `main`, and **Folder** to `/docs` (or `/ (root)` if deploying the root `app-ads.txt` directly).
   * Ensure **Enforce HTTPS** is enabled.

2. **Verify Google Play Store Developer Website**:
   * Open **Google Play Console** → **Grow users** → **Store presence** → **Store settings** → **Store listing contact details**.
   * Confirm **Website** is set to `https://wasenterprise27.github.io/`.

3. **Verify Browser & HTTP Response**:
   * Open `https://wasenterprise27.github.io/app-ads.txt` in an incognito browser window (no login required).
   * Confirm it renders as plain text showing exactly:
     `google.com, pub-9757418710068205, DIRECT, f08c47fec0942fa0`

---

## 4. Check Status in Google AdMob Console

1. Sign in to [https://admob.google.com](https://admob.google.com).
2. Navigate to **Apps** → **View all apps** → **app-ads.txt** tab.
3. Click **Check for updates** after `https://wasenterprise27.github.io/app-ads.txt` is live and reachable with HTTP `200 OK`.
4. Wait for Google AdMob's crawler to finish crawling and mark the app as verified (usually within 24 hours once the Play Store developer website and `app-ads.txt` URL are live).
