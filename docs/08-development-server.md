# Remote development server

The shared backend can run on a small Ubuntu server with Docker Compose. The public reverse proxy is the only exposed application port; PostgreSQL and the Java port remain on private or loopback networks.

This temporary development deployment uses a public development hostname and automatic HTTPS. Do not use it for real personal data. Once a project-owned domain is available, replace the temporary hostname and activate the `prod` Spring profile.

## Current shared environment

The current endpoint is `https://177-3-34-55.sslip.io`. Caddy redirects HTTP to HTTPS and maintains the Let’s Encrypt certificate. The PostgreSQL and Java ports are not published on the public interface. The synthetic dataset contains 20 student profiles created through authenticated API requests. Evidence is stored in `docs/test-results/remote-student-seed.json` and `docs/test-results/remote-https-regression.json`.

## Server deployment

Copy the tracked repository files and a locally verified application JAR to `/opt/campus-education-system`. Generate `.local/compose.env` on the server, set `CAMPUS_PUBLIC_HOST`, and keep it mode `0600`; never add it to Git. Start the stack with:

```bash
docker compose --env-file .local/compose.env \
  -f compose.yml -f deploy/server-compose.yml up -d --build
```

The temporary entry point is `https://CAMPUS_PUBLIC_HOST`. Health is available at `/health`. Synthetic demo credentials remain in `.local/server-demo-accounts.json` on the server and must be shared privately.

## Frontend development

Do not call the IP directly from browser JavaScript: the session cookie is intentionally `SameSite=Lax`. Proxy `/api` through the local Vite development server so the browser sees a same-origin request:

```js
// vite.config.js
import { defineConfig } from 'vite';

export default defineConfig({
  server: {
    proxy: {
      '/api': {
        target: process.env.CAMPUS_API_TARGET,
        changeOrigin: true,
      },
    },
  },
});
```

Start Vite with `CAMPUS_API_TARGET=https://CAMPUS_PUBLIC_HOST npm run dev` and configure the API client with an empty base URL. Never commit demo passwords to the frontend repository.

The current command is:

```bash
CAMPUS_API_TARGET=https://177-3-34-55.sslip.io npm run dev
```

## Production transition

Assign a project-owned domain, change the active profiles to `postgres,prod`, restrict `ALLOWED_ORIGINS` to the deployed frontend, rotate all secrets and demo credentials, and retest backup restoration before using non-synthetic data.
