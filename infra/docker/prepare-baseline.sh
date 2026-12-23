#!/usr/bin/env bash
# 라리가 2015/16 380경기를 채워 정답과 대조한 뒤 덤프로 저장한다 (B-66). reset.sh가 이 덤프를 복원한다.
# 지금 데이터는 모두 지워진다. 앱이나 DB 스키마가 바뀌었을 때 다시 실행한다. 전제: python3 convert.py로 변환한 파일.
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"

MATCHES=380
SETTLED=30      # 모두 채운 뒤 이 시간(초) 동안 DB에 쓰기가 없어야 끝난 것으로 본다
STALLED=300     # 이 시간(초) 동안 쓰기가 없는데 다 채우지 못했으면 실패로 본다

# xmin은 행을 마지막으로 쓴 트랜잭션이라, 개수가 같아도 다시 쓴 것을 알 수 있다
progress() {
  psql_pitch -At -F' ' <<'SQL'
SELECT (SELECT count(events_collected_at) FROM match),
       (SELECT count(*) FROM match_result),
       (SELECT count(*) FROM match_stats),
       (SELECT count(DISTINCT match_id) FROM match_player_stats),
       (SELECT max(x) FROM (SELECT max(xmin::text::bigint) x FROM match
          UNION ALL SELECT max(xmin::text::bigint) FROM match_result
          UNION ALL SELECT max(xmin::text::bigint) FROM match_stats
          UNION ALL SELECT max(xmin::text::bigint) FROM match_player_stats) t)
SQL
}

export_table() {
  psql_pitch -Atc "SELECT json_agg(t) FROM $1 t" > "$WORK/actual/$1.json"
}

WORK="$DIR/baseline.tmp"
rm -rf "$WORK"
mkdir -p "$WORK/actual" "$WORK/dump"
trap 'rm -rf "$WORK"' EXIT

# 오래 채운 뒤 정답 파일이 없어 실패하지 않게, 지우기 전에 먼저 만든다
step "정답 계산"
python3 "$DIR/../hudl/event-converter/stats_oracle.py" --season 11/27

clear_all
start_apps

step "라리가 $MATCHES경기를 끝난 경기로 등록 (약 1분)"
register_season 11 27 finished
if [[ "$REGISTER_CODE" != 2* ]]; then
  echo "라리가 등록 실패 (HTTP $REGISTER_CODE): $REGISTER_BODY" >&2
  exit 1
fi

step "기록이 모두 저장될 때까지 대기"
last=""
changed=$SECONDS
while :; do
  now="$(progress)"
  if [ "$now" != "$last" ]; then
    last="$now"
    changed=$SECONDS
  fi
  read -r collected results stats players _ <<<"$now"
  step "수집 $collected, 결과 $results, 팀 통계 $stats, 선수 기록 $players / $MATCHES"
  if [ "$collected $results $stats $players" = "$MATCHES $MATCHES $MATCHES $MATCHES" ]; then
    [ $((SECONDS - changed)) -ge "$SETTLED" ] && break
  elif [ $((SECONDS - changed)) -ge "$STALLED" ]; then
    echo "${STALLED}초 동안 진행이 없습니다. 앱 로그를 확인하세요 (docker compose logs)." >&2
    exit 1
  fi
  sleep 10
done

step "정답과 대조"
for table in match_result_team match_stats match_player_stats; do
  export_table "$table"
done
python3 "$DIR/../hudl/event-converter/verify_season.py" --season 11/27 --actual "$WORK/actual"

step "덤프 저장"
"${COMPOSE[@]}" exec -T pitchlive-postgres pg_dump -U pitchlive -d pitchlive -Fc --data-only \
  --exclude-table='flyway_history_*' --exclude-table=competition_season > "$WORK/dump/pitchlive.dump"
"${COMPOSE[@]}" exec -T hudl-postgres pg_dump -U hudl -d hudl -Fc --data-only --table=public.live_match > "$WORK/dump/hudl.dump"
schema_versions > "$WORK/dump/versions.txt"
rm -rf "$BASELINE"
mv "$WORK/dump" "$BASELINE"

echo "완료: $((SECONDS - START))초 걸림 ($BASELINE)"
echo "infra/docker/reset.sh를 실행하면 시연 시작 상태가 됩니다."
