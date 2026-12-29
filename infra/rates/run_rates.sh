#!/usr/bin/env bash
set -euo pipefail

export PATH=/usr/local/bin:/usr/bin:/bin

REPO_DIR="/home/ubuntu/fx-markets-v3"
ENV_FILE="$REPO_DIR/.env"
LOG_FILE="$REPO_DIR/infra/rates/rates.log"
STATE_DIR="/home/ubuntu/.local/state/fx-rates"
LOCK_FILE="$STATE_DIR/puller.lock"

mkdir -p "$STATE_DIR"

# Non-blocking lock: skip immediately if a previous run is still active
exec 9>"$LOCK_FILE"
if ! flock -n 9; then
  echo "[$(date -u '+%Y-%m-%dT%H:%M:%SZ')] SKIP: previous rates run still in progress" >> "$LOG_FILE"
  exit 0
fi

if [[ ! -f "$ENV_FILE" ]]; then
  echo "[$(date -u '+%Y-%m-%dT%H:%M:%SZ')] ERROR: missing $ENV_FILE" >> "$LOG_FILE"
  exit 1
fi

FX_BUCKET="$(grep -m1 '^FX_BUCKET=' "$ENV_FILE" | cut -d= -f2- | tr -d '[:space:]' || true)"
if [[ -z "$FX_BUCKET" ]]; then
  echo "[$(date -u '+%Y-%m-%dT%H:%M:%SZ')] ERROR: FX_BUCKET not set in $ENV_FILE" >> "$LOG_FILE"
  exit 1
fi

echo "[$(date -u '+%Y-%m-%dT%H:%M:%SZ')] START fx-rates-puller" >> "$LOG_FILE"
if /usr/bin/docker run --rm \
  -e "FX_BUCKET=$FX_BUCKET" \
  -e "AWS_REGION=ap-south-1" \
  fx-rates-puller:latest >> "$LOG_FILE" 2>&1; then
  echo "[$(date -u '+%Y-%m-%dT%H:%M:%SZ')] END fx-rates-puller (exit 0)" >> "$LOG_FILE"
else
  rc=$?
  echo "[$(date -u '+%Y-%m-%dT%H:%M:%SZ')] ERROR fx-rates-puller failed (exit $rc)" >> "$LOG_FILE"
  exit "$rc"
fi
