#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
source scripts/java-env.sh
[[ -f .local/demo.env ]] || python3 scripts/init-env.py
set -a
source .local/demo.env
set +a
[[ -f backend/target/campus-backend-1.0.0.jar ]] || mvn -B -f backend/pom.xml -DskipTests package
exec java -jar backend/target/campus-backend-1.0.0.jar --spring.profiles.active=demo
