# Remote development server

The shared backend can run on a small Ubuntu server with Docker Compose. The public reverse proxy is the only exposed application port; PostgreSQL and the Java port remain on private or loopback networks.

This temporary development deployment uses HTTP because no project domain has been assigned. Do not use it for real personal data. Once a domain is available, replace the development proxy with HTTPS and activate the `prod` Spring profile.

## Server deployment

Copy the tracked repository files and a locally verified application JAR to `/opt/campus-education-system`. Generate `.local/compose.env` on the server and keep it mode `0600`; never add it to Git. Start the stack with:

```bash
docker compose --env-file .local/compose.env \
  -f compose.yml -f deploy/server-compose.yml up -d --build
```

The temporary entry point is `http://SERVER_IP`. Health is available at `/health`. Synthetic demo credentials remain in `.local/server-demo-accounts.json` on the server and must be shared privately.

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

Start Vite with `CAMPUS_API_TARGET=http://SERVER_IP npm run dev` and configure the API client with an empty base URL. Never commit demo passwords to the frontend repository.

## Production transition

Assign a domain, enable HTTPS, change the active profiles to `postgres,prod`, restrict `ALLOWED_ORIGINS` to the deployed frontend, disable the temporary HTTP entry point, rotate all secrets and demo credentials, and retest backup restoration before using non-synthetic data.
