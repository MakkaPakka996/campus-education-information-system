# Remote development server

The shared backend can run on a small Ubuntu server with Docker Compose. The public reverse proxy is the only exposed application port; PostgreSQL and the Java port remain on private or loopback networks.

This temporary development deployment uses a public development hostname and automatic HTTPS. Do not use it for real personal data. Once a project-owned domain is available, replace the temporary hostname and activate the `prod` Spring profile.

## Current shared environment

The current endpoint is `https://177-3-34-55.sslip.io`. Caddy redirects HTTP to HTTPS and maintains the Let’s Encrypt certificate. The PostgreSQL and Java ports are not published on the public interface. The synthetic dataset contains 20 student profiles created through authenticated API requests. Evidence is stored in `docs/test-results/remote-student-seed.json` and `docs/test-results/remote-https-regression.json`.

The dynamic masking release (application code commit `e221c8a`) was deployed and verified on 2026-12-25 UTC. All 32 masking HTTP checks passed against the public HTTPS endpoint. Fourteen business/schema tables matched their pre-upgrade row counts and content digests; 20 student profiles and 23 accounts were retained, with the original keys, passwords and database volume. HTTPS health, Swagger, HTTP redirects and Secure/HttpOnly/SameSite=Lax cookies passed. Current evidence is in `docs/test-results/remote-data-masking-http.json` and `docs/test-results/remote-data-masking-deployment.json`; the earlier reports remain historical evidence. The exported `docs/openapi.json` now describes this remote release, including 44 paths and nine masking-query endpoints.

## Server deployment

Copy the tracked repository files and a locally verified application JAR to `/opt/campus-education-system`. Generate `.local/compose.env` on the server, set `CAMPUS_PUBLIC_HOST`, and keep it mode `0600`; never add it to Git. Start the stack with:

```bash
docker compose --env-file .local/compose.env \
  -f compose.yml -f deploy/server-compose.yml up -d --build
```

The temporary entry point is `https://CAMPUS_PUBLIC_HOST`. Health is available at `/health`. Synthetic demo credentials remain in `.local/server-demo-accounts.json` on the server and must be shared privately.

## Updating an existing instance

Keep the existing `.local/compose.env`, credentials file and database volume. Do not generate replacement encryption keys or rerun seed scripts as part of an upgrade. Before replacing the runtime, retain a private PostgreSQL dump, the previous source/JAR and a tag for the running Docker image. Backups and configuration copies must remain outside the public repository, in a directory restricted to the server administrator.

Transfer the reviewed repository revision and verified JAR, rebuild `campus-backend:local`, and use the same Compose command above. After startup, verify HTTPS health, Swagger, cookie attributes and the role-dependent masking rules:

```bash
python3 scripts/verify-data-masking.py \
  --url https://177-3-34-55.sslip.io \
  --credentials .local/server-demo-accounts.json \
  --report docs/test-results/remote-data-masking-http.json
```

Run this command from the project directory on the server. It reads business records, creates/logs out real sessions and records normal access audits. Compare the stored business rows before and after the upgrade; exclude audit, session and rate-limit tables from an unchanged-data assertion. If the replacement fails, restore the previous source/JAR and image tag using the preserved configuration and volume.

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
