#!/bin/bash
# 토픽 생성. 이미 있으면 건너뛰므로 여러 번 실행해도 안전하다 (초기화 스크립트가 재사용).
# kafka 컨테이너 안에서만 실행한다: docker compose -f infra/docker/docker-compose.yml run --rm kafka-init (B-2)
# 사용법: create-topics.sh <bootstrap-server>
set -euo pipefail

BOOTSTRAP="${1:?bootstrap server required (예: kafka:9092)}"
PARTITIONS=6
TOPICS=(
  hudl.match-events.raw
  hudl.lineups.raw
  pitchlive.match-updates
  pitchlive.match-stats
)

for topic in "${TOPICS[@]}"; do
  /opt/kafka/bin/kafka-topics.sh --bootstrap-server "$BOOTSTRAP" --create --if-not-exists \
    --topic "$topic" --partitions "$PARTITIONS" --replication-factor 1
done

/opt/kafka/bin/kafka-topics.sh --bootstrap-server "$BOOTSTRAP" --list
