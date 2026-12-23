#!/usr/bin/env bash
# 시연 시작 상태로 되돌린다 (설계 10.1, B-66). 두 번 연속 실행해도 안전하다.
# 모두 비우기 → 라리가 덤프 복원 → 앱 시작 → 프리미어리그를 예정으로 등록.
# 볼륨·Hasura 메타데이터·Flyway history·infra/hudl/event는 건드리지 않는다.
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"

REBUILD="infra/docker/prepare-baseline.sh로 만들 수 있습니다(약 9분, 지금 데이터는 지워집니다)"

# 라리가 덤프를 쓸 수 없는 이유. 쓸 수 있으면 빈 문자열
baseline_problem() {
  local file versions
  for file in pitchlive.dump hudl.dump versions.txt; do
    if [ ! -f "$BASELINE/$file" ]; then
      echo "라리가 덤프가 없습니다 ($BASELINE/$file). $REBUILD"
      return
    fi
  done
  versions="$(schema_versions)" || return 1
  if [[ "$versions" != *flyway_history_* ]]; then
    echo "본 서비스 테이블이 아직 없습니다. 앱이 뜬 뒤 reset.sh를 다시 실행하면 라리가 기록이 복원됩니다"
    return
  fi
  if [ "$versions" != "$(cat "$BASELINE/versions.txt")" ]; then
    echo "라리가 덤프를 만든 뒤 DB 스키마가 바뀌었습니다. $REBUILD"
  fi
}

clear_all

problem="$(baseline_problem)"
if [ -z "$problem" ]; then
  # 수집기가 끝난 경기를 다시 채우지 않도록 앱보다 먼저 복원한다
  step "라리가 기록 복원"
  "${COMPOSE[@]}" exec -T pitchlive-postgres pg_restore -U pitchlive -d pitchlive \
    --data-only --single-transaction --exit-on-error < "$BASELINE/pitchlive.dump"
  "${COMPOSE[@]}" exec -T hudl-postgres pg_restore -U hudl -d hudl \
    --data-only --single-transaction --exit-on-error < "$BASELINE/hudl.dump"
fi

start_apps

step "프리미어리그를 예정으로 등록"
register_season 2 27 scheduled
case "$REGISTER_CODE" in
  2*) ;;
  404) echo "  프리미어리그 변환 파일이 없어 건너뜁니다. infra/hudl/event-converter에서 python3 convert.py를 실행하세요." >&2 ;;
  *) echo "프리미어리그 등록 실패 (HTTP $REGISTER_CODE): $REGISTER_BODY" >&2; exit 1 ;;
esac

echo "완료: $((SECONDS - START))초 걸림"
if [ -n "$problem" ]; then
  echo "주의: 라리가 기록 없이 시작했습니다. $problem" >&2
fi
echo "bootRun으로 띄운 앱은 직접 재시작하세요."
