#!/usr/bin/env python3
"""Generate local secrets once; never overwrite keys for an existing database."""
import argparse, base64, os, secrets
from pathlib import Path
parser = argparse.ArgumentParser()
parser.add_argument('--output', default='.local/demo.env')
a = parser.parse_args()
path = Path(a.output)
path.parent.mkdir(parents=True, exist_ok=True)
os.chmod(path.parent, 0o700)
values = {
 'APP_ENCRYPTION_KEY': base64.b64encode(secrets.token_bytes(32)).decode(),
 'APP_LOOKUP_KEY': base64.b64encode(secrets.token_bytes(32)).decode(),
 'DEMO_DB_PASSWORD': secrets.token_urlsafe(32),
 'BOOTSTRAP_LOGIN': 'admin', 'BOOTSTRAP_PASSWORD': secrets.token_urlsafe(24),
 'POSTGRES_PASSWORD': secrets.token_urlsafe(32),
 'OWNER_PASSWORD': secrets.token_urlsafe(32), 'APP_DB_PASSWORD': secrets.token_urlsafe(32),
 'ALLOWED_ORIGINS': 'http://localhost:5173,http://127.0.0.1:5173',
}
fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
with os.fdopen(fd, 'w') as f:
 for key, value in values.items(): f.write(f'{key}={value}\n')
print(f'Created {path}; keep it with the database, never send it in the handoff.')
