#!/usr/bin/env bash
# 데모 경기 등록 (계획 7 D15). 킥오프는 모두 지금+2분이다.
# 사용법: demo.sh [배속=20] [matchId... | pl]
#   pl: 프리미어리그 2015/16 1라운드 10경기를 같은 시각에 시작한다
set -euo pipefail

usage() { echo "사용법: demo.sh [배속=20] [matchId... | pl]" >&2; exit 2; }
# 1~999,999,999: 서버의 int 범위 안 (더 큰 수는 요청 전에 거절)
is_positive_int() { [[ "$1" =~ ^[1-9][0-9]{0,8}$ ]]; }

SPEED="${1:-20}"
shift || true
MATCHES=("$@")
# 개막전, 3:3, 결승(승부차기)
[ "${#MATCHES[@]}" -eq 0 ] && MATCHES=(3857286 3857259 3869685)
if [ "${MATCHES[*]}" = "pl" ]; then
  MATCHES=(3754112 3754097 3754145 3754237 3754300 3754138 3753985 3754141 3754128 3754078)
fi
CONSOLE_URL="${CONSOLE_URL:-http://localhost:8081}"

# 요청 전에 인자를 모두 검사한다
is_positive_int "$SPEED" || usage
for id in "${MATCHES[@]}"; do
  is_positive_int "$id" || usage
done

resp="$(mktemp)"
trap 'rm -f "$resp"' EXIT

# 경기마다 등록하는 데 걸린 시간만큼 킥오프가 어긋나지 않게 한 번만 정한다 (GNU date, 없으면 BSD date)
KICKOFF="$(date -u -d '+2 minutes' +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || date -u -v+2M +%Y-%m-%dT%H:%M:%SZ)"

status=0
for id in "${MATCHES[@]}"; do
  code="$(curl -s -o "$resp" -w '%{http_code}' -X POST "$CONSOLE_URL/console/replays" \
    -H 'Content-Type: application/json' -d "{\"matchId\":$id,\"speed\":$SPEED,\"kickoffAt\":\"$KICKOFF\"}" || true)"
  body="$(cat "$resp" 2>/dev/null || true)"
  if [[ "$code" == 2* ]]; then
    echo "등록 $id (${SPEED}배속): $body"
    continue
  fi
  status=1
  case "$code" in
    000)
      echo "실패 $id: console-api에 연결할 수 없습니다($CONSOLE_URL). 앱이 떠 있는지 확인하세요" >&2
      ;;
    409)
      echo "실패 $id (HTTP 409): $body" >&2
      echo "  → 이미 재생된 경기이면 infra/docker/reset.sh를 실행한 뒤 다시 시도하세요." >&2
      ;;
    *)
      echo "실패 $id (HTTP $code): $body" >&2
      ;;
  esac
done
[ "$status" -eq 0 ] && echo "웹 화면: https://localhost:8443 (인증서 경고 없이 보려면 http://localhost:3000)"
exit "$status"
