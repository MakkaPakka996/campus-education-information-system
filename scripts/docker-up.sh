#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
[[ -f .local/compose.env ]] || python3 scripts/init-env.py --output .local/compose.env
[[ -f backend/target/campus-backend-1.0.0.jar ]] || bash scripts/build.sh
# Stream a minimal context; this also works when the project directory contains Chinese characters.
tar -cf - Dockerfile backend/target/campus-backend-1.0.0.jar | docker build -t campus-backend:local -
docker compose --env-file .local/compose.env up -d --no-build

python3 - <<'PYWAIT'
import time, urllib.request
for _ in range(60):
    try:
        with urllib.request.urlopen('http://127.0.0.1:8085/health',timeout=2) as response:
            if response.status == 200:
                print('Backend ready: http://localhost:8085/docs')
                break
    except OSError:
        pass
    time.sleep(1)
else:
    raise SystemExit('API not ready; inspect docker compose logs api')
PYWAIT
