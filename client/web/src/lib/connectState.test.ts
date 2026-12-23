import { describe, expect, test } from "vitest";
import {
  initialConnect,
  nextConnect,
  reopenDelay,
  type ConnectAction,
  type ConnectEvent,
} from "@/lib/connectState";

function run(events: ConnectEvent[]): ConnectAction[] {
  let s = initialConnect();
  return events.map((ev) => {
    const r = nextConnect(s, ev);
    s = r.state;
    return r.action;
  });
}

describe("connectState", () => {
  test("openFirstThenQuiet", () => {
    expect(run(["open", "open"])).toEqual(["first", null]);
  });

  test("errorBeforeOpenThenOpenReconnects", () => {
    expect(run(["error", "open"])).toEqual(["first", "reconnect"]);
  });

  test("timeoutThenOpenReconnects", () => {
    // 타임아웃으로 먼저 조회한 뒤 늦게 열리면 그 사이 갱신을 메우려 다시 조회한다
    expect(run(["timeout", "open"])).toEqual(["first", "reconnect"]);
  });

  test("timeoutAfterOpenDoesNothing", () => {
    expect(run(["open", "timeout"])).toEqual(["first", null]);
  });

  test("errorAfterOpenThenOpenReconnects", () => {
    expect(run(["open", "error", "error", "open"])).toEqual([
      "first",
      null,
      null,
      "reconnect",
    ]);
  });

  test("does not mutate state", () => {
    const s = Object.freeze(initialConnect());
    nextConnect(s, "error");
    expect(s).toEqual({ started: false, failed: false });
  });
});

describe("reopenDelay", () => {
  test.each([
    [0, null], // CONNECTING: 브라우저가 스스로 다시 연결한다
    [1, null], // OPEN
    [2, 3000], // CLOSED: 프록시의 502 같은 응답을 받으면 브라우저는 포기한다
  ])("readyState %i → %s", (readyState, expected) => {
    expect(reopenDelay(readyState)).toBe(expected);
  });
});
