import type { NextConfig } from 'next';
import path from 'node:path';

const apiUrl = process.env.POCKETWISE_API_URL ?? 'http://localhost:8080';

const securityHeaders = [
  { key: 'X-Frame-Options', value: 'DENY' },
  { key: 'X-Content-Type-Options', value: 'nosniff' },
  // Verification/reset links carry tokens in the query string: never leak them via Referer.
  { key: 'Referrer-Policy', value: 'no-referrer' },
  { key: 'Permissions-Policy', value: 'camera=(), microphone=(), geolocation=(), payment=()' },
];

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
    return [{ source: '/:path*', headers: securityHeaders }];
  },
};

export default nextConfig;
