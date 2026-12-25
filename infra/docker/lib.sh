# reset.sh와 prepare-baseline.sh가 함께 쓰는 함수. 직접 실행하지 않는다.
# 부르는 쪽에서 set -euo pipefail을 켠다.

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE=(docker compose -f "$DIR/docker-compose.yml")
APPS=(console-api event-collector event-feed event-aggregator api)
BASELINE="$DIR/baseline"
CONSOLE_URL="${CONSOLE_URL:-http://localhost:8081}"
KAFKA_BIN=/opt/kafka/bin
# kafka-topics.sh --topic 정규식은 토픽 이름 전체와 맞춰 본다(^·$ 없이 적는다)
KAFKA_TOPIC_REGEX='hudl\..*|pitchlive\..*|event-aggregator-.*'
# grep용. 삭제 대상과 대기 대상이 같도록 위 패턴에서 만든다
TOPIC_REGEX="^(${KAFKA_TOPIC_REGEX})\$"
GROUPS_TO_DELETE=(event-feed event-aggregator api)
START=$SECONDS

step() { echo "[$((SECONDS - START))s] $*"; }
kafka() { "${COMPOSE[@]}" exec -T kafka "$@"; }
psql_hudl() { "${COMPOSE[@]}" exec -T hudl-postgres psql -U hudl -d hudl -v ON_ERROR_STOP=1 "$@"; }
psql_pitch() { "${COMPOSE[@]}" exec -T pitchlive-postgres psql -U pitchlive -d pitchlive -v ON_ERROR_STOP=1 "$@"; }

# 앱을 멈추고 두 DB, Kafka, Redis를 모두 비운다. 볼륨·Hasura 메타데이터·Flyway history는 남긴다.
clear_all() {
  step "앱 컨테이너 정지·삭제"
  "${COMPOSE[@]}" --profile app rm -sf "${APPS[@]}"

  step "Hudl 테이블 비우기"
  psql_hudl -c 'TRUNCATE live_match_event, live_lineup, live_match'

  step "Kafka 토픽 삭제"
  # 정규식 한 번으로 지운다(조회-삭제 사이 경합 없음). 맞는 토픽이 없으면 --if-exists로 그냥 넘어가고, 실패하면 멈춘다
  list_topics() { kafka "$KAFKA_BIN/kafka-topics.sh" --bootstrap-server localhost:9092 --list; }
  kafka "$KAFKA_BIN/kafka-topics.sh" --bootstrap-server localhost:9092 --delete --if-exists --topic "$KAFKA_TOPIC_REGEX"

  step "Kafka 컨슈머 그룹 삭제"
  existing_groups="$(kafka "$KAFKA_BIN/kafka-consumer-groups.sh" --bootstrap-server localhost:9092 --list)"
  for g in $existing_groups; do
    # 지정한 세 그룹과 api가 쓰는 파생 그룹(api-*)
    case "$g" in
      api-*) ;;
      *) printf '%s\n' "${GROUPS_TO_DELETE[@]}" | grep -qx -- "$g" || continue ;;
    esac
    # 강제 종료된 앱의 멤버는 세션이 끝날 때까지(모든 앱 10초) 그룹에 남아 삭제가 실패한다 → 15초까지 다시 시도.
    # 이 도구는 삭제가 실패해도 종료 코드 0을 내므로 출력으로 판정한다
    deadline=$((SECONDS + 15))
    while :; do
      out="$(kafka "$KAFKA_BIN/kafka-consumer-groups.sh" --bootstrap-server localhost:9092 --delete --group "$g" 2>&1 || true)"
      case "$out" in
        *"was successful"*) break ;;
        *GroupIdNotFoundException*) break ;;  # 목록 조회 뒤 브로커가 빈 그룹을 먼저 정리함
        # 멤버가 남음, 또는 코디네이터 일시 오류(브로커 시작·이동 직후)
        *GroupNotEmptyException*|*CoordinatorNotAvailableException*|*NotCoordinatorException*|*CoordinatorLoadInProgressException*) ;;
        *) echo "$out" >&2; echo "그룹 $g 삭제 실패" >&2; exit 1 ;;
      esac
      if [ "$SECONDS" -ge "$deadline" ]; then
        echo "$out" >&2
        echo "그룹 $g 삭제 실패: 앱이 아직 그룹에 남아 있거나 코디네이터가 준비되지 않았습니다" >&2
        echo "  → 강제 종료된 앱은 세션이 끝날 때까지(최대 10초) 기다리고, bootRun으로 띄운 앱은 멈춘 뒤 reset.sh를 다시 실행하세요." >&2
        exit 1
      fi
      echo "  그룹 $g 삭제 대기 (멤버 남음 또는 코디네이터 준비 중), 1초 뒤 다시 시도"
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
  # 있는 테이블만 비운다(새 마이그레이션이 적용되기 전에 실행해도 멈추지 않게).
  # Flyway history와 Flyway가 넣은 대회, 나라, 경기장 정보는 남긴다
  psql_pitch <<'SQL'
DO $$
DECLARE names text;
BEGIN
  SELECT string_agg(format('%I.%I', schemaname, tablename), ', ') INTO names FROM pg_tables
  WHERE schemaname = 'public' AND tablename NOT LIKE 'flyway\_history\_%' AND tablename NOT IN ('competition_season', 'country', 'stadium');
  IF names IS NOT NULL THEN
    EXECUTE 'TRUNCATE ' || names;
  END IF;
END $$;
SQL
}

start_apps() {
  step "앱 컨테이너 다시 생성"
  "${COMPOSE[@]}" --profile app up -d "${APPS[@]}"
}

# 두 DB의 스키마 버전. 덤프는 만들 때와 버전이 같을 때만 복원한다
schema_versions() {
  local tables table version
  tables="$(psql_pitch -Atc "SELECT tablename FROM pg_tables WHERE schemaname = 'public' AND tablename LIKE 'flyway\_history\_%' ORDER BY 1")" || return 1
  for table in $tables; do
    version="$(psql_pitch -Atc "SELECT max(version::int) FROM $table WHERE success")" || return 1
    echo "$table $version"
  done
  echo "hudl $(ls "$DIR/../hudl/hasura/migrations/default" | sort -n | tail -1)"
}

# 두 DB에서 이 시즌의 끝난 경기가 아닌 경기 수: other_matches <대회> <시즌>
other_matches() {
  local pitch hudl
  pitch="$(psql_pitch -Atc "SELECT count(*) FROM match WHERE (competition_id, season_id, play_status) IS DISTINCT FROM ($1, $2, 'Played')")" || return 1
  hudl="$(psql_hudl -Atc "SELECT count(*) FROM live_match WHERE (competition_id, season_id, match_play_status) IS DISTINCT FROM ($1, $2, 'Played')")" || return 1
  echo $((pitch + hudl))
}

# 시즌을 등록한다: register_season <대회> <시즌> <finished|scheduled>. HTTP 코드를 REGISTER_CODE에, 본문을 REGISTER_BODY에 남긴다
register_season() {
  local deadline=$((SECONDS + 90)) out
  until curl -fs "$CONSOLE_URL/actuator/health" > /dev/null; do
    if [ "$SECONDS" -ge "$deadline" ]; then
      echo "console-api가 90초 안에 시작하지 않았습니다 ($CONSOLE_URL)" >&2
      echo "  → 변환 파일(infra/hudl/event/matches-*.json)이 없으면 infra/hudl/event-converter에서 python3 convert.py를 실행하세요." >&2
      echo "  → 로그: docker compose -f infra/docker/docker-compose.yml logs console-api" >&2
      return 1
    fi
    sleep 1
  done
  out="$(curl -s -w '\n%{http_code}' -X POST "$CONSOLE_URL/console/seasons" -H 'Content-Type: application/json' \
    -d "{\"competitionId\":$1,\"seasonId\":$2,\"mode\":\"$3\"}" || true)"
  REGISTER_CODE="${out##*$'\n'}"
  REGISTER_BODY="${out%$'\n'*}"
}
