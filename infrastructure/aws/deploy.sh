#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
test -f .env || { echo "Configure private .env first"; exit 1; }
docker compose config --quiet
docker compose up -d --build --wait
python3 scripts/smoke.py
echo "Local host checks complete. Configure TLS and firewall before public use."
