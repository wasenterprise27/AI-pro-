/**
 * Cloudflare Worker Edge Gateway for AI Pro oo1 (com.aistudio.contentgenai.vyrkzp)
 *
 * Routes Android client API requests and Gemini Webhook callbacks through Cloudflare's
 * global edge network with WAF protection, edge rate-limiting headers, and Cloud Run origin proxying.
 */

export interface Env {
  CLOUD_RUN_ORIGIN: string;
  CLOUDFLARE_EDGE_SECRET?: string;
}

const SECURITY_HEADERS: Record<string, string> = {
  'X-Content-Type-Options': 'nosniff',
  'X-Frame-Options': 'DENY',
  'Referrer-Policy': 'strict-origin-when-cross-origin',
  'X-Edge-Provider': 'Cloudflare-Workers',
};

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    const cfInfo = (request as Request & { cf?: { colo?: string; country?: string } }).cf;
    const cfRay = request.headers.get('cf-ray') ?? 'local';

    // Lightweight edge status endpoint (no origin round-trip)
    if (url.pathname === '/cdn-edge/info') {
      return new Response(
        JSON.stringify({
          status: 'ok',
          provider: 'cloudflare',
          colo: cfInfo?.colo ?? 'EDGE',
          country: cfInfo?.country ?? 'UNKNOWN',
          ray: cfRay,
          originConfigured: Boolean(env.CLOUD_RUN_ORIGIN),
          timestamp: new Date().toISOString(),
        }),
        {
          status: 200,
          headers: {
            'Content-Type': 'application/json; charset=utf-8',
            'Cache-Control': 'no-store',
            ...SECURITY_HEADERS,
          },
        }
      );
    }

    if (!env.CLOUD_RUN_ORIGIN) {
      return new Response(
        JSON.stringify({
          error: 'ORIGIN_NOT_CONFIGURED',
          message: 'Set CLOUD_RUN_ORIGIN in Cloudflare Worker environment/secrets.',
        }),
        {
          status: 503,
          headers: { 'Content-Type': 'application/json; charset=utf-8', ...SECURITY_HEADERS },
        }
      );
    }

    const originBase = env.CLOUD_RUN_ORIGIN.replace(/\/+$/, '');
    const targetUrl = `${originBase}${url.pathname}${url.search}`;

    const upstreamHeaders = new Headers(request.headers);
    upstreamHeaders.set('X-Forwarded-Host', url.host);
    upstreamHeaders.set('X-Cloudflare-Colo', cfInfo?.colo ?? 'UNKNOWN');
    if (env.CLOUDFLARE_EDGE_SECRET) {
      upstreamHeaders.set('X-Cloudflare-Edge-Secret', env.CLOUDFLARE_EDGE_SECRET);
    }

    const upstreamRequest = new Request(targetUrl, {
      method: request.method,
      headers: upstreamHeaders,
      body: request.method === 'GET' || request.method === 'HEAD' ? undefined : request.body,
      redirect: 'manual',
    });

    const originResponse = await fetch(upstreamRequest);
    const responseHeaders = new Headers(originResponse.headers);
    for (const [k, v] of Object.entries(SECURITY_HEADERS)) {
      responseHeaders.set(k, v);
    }
    responseHeaders.set('X-Cloudflare-Ray', cfRay);
    if (cfInfo?.colo) {
      responseHeaders.set('X-Cloudflare-Colo', cfInfo.colo);
    }

    return new Response(originResponse.body, {
      status: originResponse.status,
      statusText: originResponse.statusText,
      headers: responseHeaders,
    });
  },
};
