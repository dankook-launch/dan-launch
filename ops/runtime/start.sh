#!/usr/bin/env bash
set -euo pipefail
umask 077
# Cron deliberately uses the container's Asia/Seoul clock, not the host clock.
ln -snf /usr/share/zoneinfo/Asia/Seoul /etc/localtime
printf 'Asia/Seoul\n' > /etc/timezone
mkdir -p /metrics /backup
printf '%s\n' "${DB_NAME:-launch}" > /run/launch-database
cat > /etc/cron.d/dan-launch <<'CRON'
SHELL=/bin/bash
PATH=/usr/local/bin:/usr/bin:/bin
0 0 * * * root flock -n /run/launch-backup.lock python3 /workspace/ops/runtime/job.py backup >> /metrics/cron.log 2>&1
* * * * * root flock -n /run/launch-monitor.lock python3 /workspace/ops/runtime/job.py monitor >> /metrics/cron.log 2>&1
CRON
chmod 0644 /etc/cron.d/dan-launch
exec cron -f
