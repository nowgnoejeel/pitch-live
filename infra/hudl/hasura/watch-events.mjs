// Hudl Hasura 구독 확인 스크립트 (Node 22+ 내장 WebSocket 사용, 의존성 없음).
// 수집기와 같은 방식으로 최신 100개 창을 구독하고, 처음 보는 이벤트 id를 센다.
//
// 사용: node infra/hudl/hasura/watch-events.mjs <matchId> [seconds=120]
// 출력: 새 이벤트가 올 때마다 "+N (period:index name)", 끝에 "total=<고유 id 수>"
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const [matchId, seconds = "120"] = process.argv.slice(2);
if (!matchId) {
  console.error("사용: node watch-events.mjs <matchId> [seconds]");
  process.exit(2);
}
const token = readFileSync(join(dirname(fileURLToPath(import.meta.url)), "token.txt"), "utf8").trim();
const url = process.env.HUDL_GRAPHQL_WS ?? "ws://localhost:8090/v1/graphql";

const query = `subscription ($id: Int!) {
  live_match_event(where: {match_id: {_eq: $id}}, order_by: {period: desc, index: desc}, limit: 100) {
    id period index name minute second created_at
  }
}`;

const seen = new Set();
const ws = new WebSocket(url, "graphql-transport-ws");

ws.addEventListener("open", () => {
  ws.send(JSON.stringify({ type: "connection_init", payload: { headers: { Authorization: `Bearer ${token}` } } }));
});

ws.addEventListener("message", ({ data }) => {
  const msg = JSON.parse(data);
  if (msg.type === "connection_ack") {
    ws.send(JSON.stringify({ id: "1", type: "subscribe", payload: { query, variables: { id: Number(matchId) } } }));
  } else if (msg.type === "next") {
    // 실행 중 오류는 next의 errors로 온다: total=0으로 끝내지 않고 알린다
    if (msg.payload.errors?.length) {
      console.error("오류:", JSON.stringify(msg.payload.errors));
      process.exit(1);
    }
    const rows = msg.payload.data?.live_match_event ?? [];
    const fresh = rows.filter((r) => !seen.has(r.id));
    fresh.forEach((r) => seen.add(r.id));
    if (fresh.length > 0) {
      const top = rows[0];
      console.log(`+${fresh.length} (${top.period}:${top.index} ${top.name} ${top.minute}')`);
    }
  } else if (msg.type === "error" || msg.type === "connection_error") {
    console.error("오류:", JSON.stringify(msg.payload));
    process.exit(1);
  }
});

setTimeout(() => {
  console.log(`total=${seen.size}`);
  ws.close();
  process.exit(0);
}, Number(seconds) * 1000);
