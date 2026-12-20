#!/usr/bin/env bash
# 데모 초기화 (설계 10.1, 계획 7 D13). 두 번 연속 실행해도 안전하다.
# 앱 정지 → Hudl 테이블 → Kafka 토픽·그룹 → Redis → 본 서비스 테이블 → 앱 재생성.
# 볼륨·Hasura 메타데이터·Flyway history·infra/hudl/event는 건드리지 않는다.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE=(docker compose -f "$DIR/docker-compose.yml")
APPS=(console-api event-collector event-feed event-aggregator api)
KAFKA_BIN=/opt/kafka/bin
TOPIC_REGEX='^(hudl\..*|pitchlive\..*|event-aggregator-.*)$'
GROUPS_TO_DELETE=(event-feed event-aggregator api)
START=$SECONDS

step() { echo "[$((SECONDS - START))s] $*"; }
kafka() { "${COMPOSE[@]}" exec -T kafka "$@"; }
psql_hudl() { "${COMPOSE[@]}" exec -T hudl-postgres psql -U hudl -d hudl -v ON_ERROR_STOP=1 "$@"; }
psql_pitch() { "${COMPOSE[@]}" exec -T pitchlive-postgres psql -U pitchlive -d pitchlive -v ON_ERROR_STOP=1 "$@"; }

step "앱 컨테이너 정지·삭제"
"${COMPOSE[@]}" --profile app rm -sf "${APPS[@]}"

step "Hudl 테이블 비우기"
psql_hudl -c 'TRUNCATE live_match_event, live_lineup, live_match'

step "Kafka 토픽 삭제"
# 없으면 건너뛴다 (오류는 무시)
kafka "$KAFKA_BIN/kafka-topics.sh" --bootstrap-server localhost:9092 --delete --topic "$TOPIC_REGEX" 2>&1 || true

step "Kafka 컨슈머 그룹 삭제"
existing_groups="$(kafka "$KAFKA_BIN/kafka-consumer-groups.sh" --bootstrap-server localhost:9092 --list || true)"
for g in $existing_groups; do
  # 지정한 세 그룹과 api가 쓰는 파생 그룹(api-*)
  case "$g" in
    api-*) ;;
    *) printf '%s\n' "${GROUPS_TO_DELETE[@]}" | grep -qx -- "$g" || continue ;;
  esac
  kafka "$KAFKA_BIN/kafka-consumer-groups.sh" --bootstrap-server localhost:9092 --delete --group "$g" 2>&1 || true
done

step "토픽 삭제 완료 대기 (최대 30초)"
for _ in $(seq 1 30); do
  left="$(kafka "$KAFKA_BIN/kafka-topics.sh" --bootstrap-server localhost:9092 --list | grep -Ec '^(hudl\.|pitchlive\.|event-aggregator-)' || true)"
  [ "$left" = "0" ] && break
  sleep 1
done
if [ "$left" != "0" ]; then
  echo "토픽 삭제가 30초 안에 끝나지 않았습니다." >&2
  exit 1
fi

step "토픽 다시 생성"
"${COMPOSE[@]}" run --rm kafka-init

step "Redis 비우기"
"${COMPOSE[@]}" exec -T redis redis-cli FLUSHALL

step "본 서비스 테이블 비우기"
psql_pitch -c 'TRUNCATE match, match_result_team, match_result, match_stats'

step "앱 컨테이너 다시 생성"
"${COMPOSE[@]}" --profile app up -d "${APPS[@]}"

echo "완료: $((SECONDS - START))초 걸림"
echo "bootRun으로 띄운 앱은 직접 재시작하세요."
