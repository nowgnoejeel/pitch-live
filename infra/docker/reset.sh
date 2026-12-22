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
# 있는 토픽만 지운다. 목록 조회나 삭제가 실패하면 멈춘다 (|| true는 grep의 "맞는 줄 없음"에만)
list_topics() { kafka "$KAFKA_BIN/kafka-topics.sh" --bootstrap-server localhost:9092 --list; }
all_topics="$(list_topics)"
topics="$(grep -E "$TOPIC_REGEX" <<<"$all_topics" || true)"
for t in $topics; do
  kafka "$KAFKA_BIN/kafka-topics.sh" --bootstrap-server localhost:9092 --delete --topic "$t"
done

step "Kafka 컨슈머 그룹 삭제"
existing_groups="$(kafka "$KAFKA_BIN/kafka-consumer-groups.sh" --bootstrap-server localhost:9092 --list)"
for g in $existing_groups; do
  # 지정한 세 그룹과 api가 쓰는 파생 그룹(api-*)
  case "$g" in
    api-*) ;;
    *) printf '%s\n' "${GROUPS_TO_DELETE[@]}" | grep -qx -- "$g" || continue ;;
  esac
  # 강제 종료된 앱의 멤버는 세션이 끝날 때까지(집계 10초) 그룹에 남아 삭제가 실패한다 → 15초까지 다시 시도.
  # 이 도구는 삭제가 실패해도 종료 코드 0을 내므로 출력으로 판정한다
  deadline=$((SECONDS + 15))
  while :; do
    out="$(kafka "$KAFKA_BIN/kafka-consumer-groups.sh" --bootstrap-server localhost:9092 --delete --group "$g" 2>&1 || true)"
    case "$out" in
      *"was successful"*) break ;;
      *GroupIdNotFoundException*) break ;;  # 목록 조회 뒤 브로커가 빈 그룹을 먼저 정리함
      *GroupNotEmptyException*) ;;
      *) echo "$out" >&2; echo "그룹 $g 삭제 실패" >&2; exit 1 ;;
    esac
    if [ "$SECONDS" -ge "$deadline" ]; then
      echo "$out" >&2
      echo "그룹 $g 삭제 실패: 앱이 아직 그룹에 남아 있습니다" >&2
      echo "  → 강제 종료된 앱은 세션이 끝날 때까지(최대 45초) 기다리고, bootRun으로 띄운 앱은 멈춘 뒤 reset.sh를 다시 실행하세요." >&2
      exit 1
    fi
    echo "  그룹 $g 삭제 대기 (멤버 남음), 1초 뒤 다시 시도"
    sleep 1
  done
done

step "토픽 삭제 완료 대기 (최대 30초)"
left=""
deadline=$((SECONDS + 30))
while :; do
  all_topics="$(list_topics)"
  left="$(grep -Ec "$TOPIC_REGEX" <<<"$all_topics" || true)"
  [ "$left" = "0" ] && break
  if [ "$SECONDS" -ge "$deadline" ]; then
    echo "토픽 삭제가 30초 안에 끝나지 않았습니다 (남은 토픽 $left개)." >&2
    exit 1
  fi
  sleep 1
done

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
