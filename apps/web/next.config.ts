import type { NextConfig } from 'next';
import path from 'node:path';

const apiUrl = process.env.POCKETWISE_API_URL ?? 'http://localhost:8080';

const isDev = process.env.NODE_ENV !== 'production';

/**
 * Content Security Policy. Third parties are limited to what the app actually loads: Google and Apple sign-in, and
 * Plaid Link. 'unsafe-inline' for scripts is needed by Next.js's inline bootstrap without per-request nonces; moving
 * to nonces is tracked in docs/security/SECURITY_REVIEW.md. Development also needs 'unsafe-eval' (React refresh).
 */
const csp = [
  "default-src 'self'",
  `script-src 'self' 'unsafe-inline'${isDev ? " 'unsafe-eval'" : ''} https://accounts.google.com/gsi/client https://appleid.cdn-apple.com https://cdn.plaid.com`,
  "style-src 'self' 'unsafe-inline' https://accounts.google.com/gsi/style",
  "img-src 'self' data: blob:",
  "font-src 'self'",
  `connect-src 'self' https://accounts.google.com/gsi/ https://*.plaid.com${isDev ? ' ws:' : ''}`,
  'frame-src https://accounts.google.com/gsi/ https://appleid.apple.com https://cdn.plaid.com',
  "worker-src 'self'",
  "object-src 'none'",
  "base-uri 'self'",
  "form-action 'self' https://appleid.apple.com",
  "frame-ancestors 'none'",
  ...(isDev ? [] : ['upgrade-insecure-requests']),
].join('; ');

const securityHeaders = [
  { key: 'Content-Security-Policy', value: csp },
  ...(isDev ? [] : [{ key: 'Strict-Transport-Security', value: 'max-age=31536000; includeSubDomains' }]),
  { key: 'X-Frame-Options', value: 'DENY' },
  { key: 'X-Content-Type-Options', value: 'nosniff' },
  // Other sites learn only our origin, never the path or query. Google sign-in checks that origin, so it can't be
  // 'no-referrer'; over plain-http localhost Google needs the looser value (development only).
  { key: 'Referrer-Policy', value: isDev ? 'no-referrer-when-downgrade' : 'strict-origin-when-cross-origin' },
  { key: 'Permissions-Policy', value: 'camera=(), microphone=(), geolocation=(), payment=()' },
];

/** Verification and reset links carry a token in the query string: never send it anywhere via Referer. */
const tokenPages = ['/verify-email', '/reset-password'];

const nextConfig: NextConfig = {
  output: 'standalone',
  // Monorepo: trace dependencies from the workspace root so shared packages land in the standalone bundle.
  outputFileTracingRoot: path.join(import.meta.dirname, '../../'),
  transpilePackages: [
    '@pocketwise/api-client',
    '@pocketwise/design-tokens',
    '@pocketwise/types',
    '@pocketwise/validation',
  ],
  poweredByHeader: false,
  // Same-origin proxy: the browser only ever talks to the web origin, so the refresh cookie
  // is first-party and no permissive CORS is needed.
  async rewrites() {
    return [{ source: '/api/v1/:path*', destination: `${apiUrl}/api/v1/:path*` }];
  },
  async headers() {
    return [
      { source: '/:path*', headers: securityHeaders },
      // Later entries win, so these override the default above.
      ...tokenPages.map((source) => ({ source, headers: [{ key: 'Referrer-Policy', value: 'no-referrer' }] })),
    ];
  },
};

export default nextConfig;
