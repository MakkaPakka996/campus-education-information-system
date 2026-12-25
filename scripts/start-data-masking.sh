#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
source scripts/java-env.sh
[[ -f .local/data-masking.env ]] || python3 scripts/init-env.py --output .local/data-masking.env
bash scripts/build.sh
# A streamed minimal context works from Unicode paths and excludes local secrets.
tar -cf - Dockerfile backend/target/campus-backend-1.0.0.jar | docker build -t campus-backend:local -
docker compose -p campus-ddm --env-file .local/data-masking.env \
  -f compose.yml -f deploy/data-masking-local.compose.yml up -d --no-build
python3 - <<'PY'
import time, urllib.request
for _ in range(60):
    try:
        with urllib.request.urlopen('http://127.0.0.1:8086/health', timeout=2) as response:
            if response.status == 200:
                break
    except OSError:
        pass
    time.sleep(1)
else:
    raise SystemExit('API not ready; inspect campus-ddm Compose service logs.')
PY
if [[ ! -f .local/data-masking-accounts.json ]]; then
  python3 scripts/seed-demo.py --url http://127.0.0.1:8086 \
    --env-file .local/data-masking.env --credentials .local/data-masking-accounts.json \
    --report docs/test-results/data-masking-http-seed.json
fi
printf '%s\n' 'Backend ready: http://127.0.0.1:8086/docs' \
  'Local accounts: .local/data-masking-accounts.json' \
  'Verify: python3 scripts/verify-data-masking.py'
