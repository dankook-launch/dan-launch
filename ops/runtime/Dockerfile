FROM postgres:16-bookworm
RUN apt-get update && apt-get install -y --no-install-recommends cron python3 tzdata && rm -rf /var/lib/apt/lists/*
ENV TZ=Asia/Seoul
ENTRYPOINT ["bash", "/workspace/ops/runtime/start.sh"]
