#!/usr/bin/env bash
# 데모 경기 등록 (계획 7 D15). 킥오프 시각은 생략해 지금+2분으로 등록된다.
# 사용법: demo.sh [배속=20] [matchId...]
set -euo pipefail

SPEED="${1:-20}"
shift || true
MATCHES=("$@")
# 개막전, 3:3, 결승(승부차기)
[ "${#MATCHES[@]}" -eq 0 ] && MATCHES=(3857286 3857259 3869685)
CONSOLE_URL="${CONSOLE_URL:-http://localhost:8081}"

status=0
for id in "${MATCHES[@]}"; do
  code="$(curl -s -o /tmp/demo-resp.$$ -w '%{http_code}' -X POST "$CONSOLE_URL/console/replays" \
    -H 'Content-Type: application/json' -d "{\"matchId\":$id,\"speed\":$SPEED}" || true)"
  body="$(cat /tmp/demo-resp.$$ 2>/dev/null || true)"
  if [[ "$code" == 2* ]]; then
    echo "등록 $id (${SPEED}배속): $body"
  else
    echo "실패 $id (HTTP $code): $body" >&2
    echo "  → 이미 재생된 경기이면 infra/docker/reset.sh를 실행한 뒤 다시 시도하세요." >&2
    status=1
  fi
done
rm -f /tmp/demo-resp.$$
[ "$status" -eq 0 ] && echo "웹 화면: http://localhost:3000"
exit "$status"
