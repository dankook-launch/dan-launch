#!/usr/bin/env sh
set -eu
cd "$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
(cd frontend && npm ci && npm run build)
(cd backend && sh gradlew bootJar)
