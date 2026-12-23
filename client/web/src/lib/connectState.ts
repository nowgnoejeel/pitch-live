// SSE 연결 상태 판단(useEventStream). React와 무관한 순수 함수.

export type ConnectEvent = "open" | "error" | "timeout";
/** first = 처음 조회, reconnect = 끊긴 사이를 메우려 다시 조회, null = 할 일 없음 */
export type ConnectAction = "first" | "reconnect" | null;

export interface ConnectState {
  /** 처음 조회를 이미 했는가 */
  started: boolean;
  /** 마지막 open 뒤 오류(또는 열리기 전 타임아웃)가 있었는가 */
  failed: boolean;
}

/** open도 error도 오지 않을 때 먼저 조회하기까지 기다리는 시간 */
export const CONNECT_TIMEOUT_MS = 5000;

/** 브라우저가 재연결을 포기한 뒤 직접 다시 열기까지 기다리는 시간 */
const REOPEN_DELAY_MS = 3000;

/**
 * 오류 뒤 직접 다시 열어야 하면 기다릴 시간, 아니면 null.
 * 네트워크 오류는 EventSource가 스스로 재시도하지만(CONNECTING), 프록시가 502처럼
 * 200이 아닌 응답을 주면 CLOSED가 되어 다시 시도하지 않는다.
 */
export function reopenDelay(readyState: number): number | null {
  return readyState === 2 /* EventSource.CLOSED */ ? REOPEN_DELAY_MS : null;
}

export function initialConnect(): ConnectState {
  return { started: false, failed: false };
}

/**
 * 연결 이벤트 하나를 반영한다.
 * - error: 실패로 표시. 처음 조회 전이면 지금 조회(first)
 * - timeout: 처음 조회 전이면 "열리기 전 오류"와 같게 처리(first, 실패로 표시)
 * - open: 처음이면 first, 실패 뒤 다시 열리면 reconnect
 */
export function nextConnect(
  s: ConnectState,
  ev: ConnectEvent,
): { state: ConnectState; action: ConnectAction } {
  switch (ev) {
    case "error":
      return {
        state: { started: true, failed: true },
        action: s.started ? null : "first",
      };
    case "timeout":
      if (s.started) return { state: s, action: null };
      return { state: { started: true, failed: true }, action: "first" };
    case "open":
      if (!s.started) {
        return { state: { started: true, failed: false }, action: "first" };
      }
      if (s.failed) {
        return { state: { started: true, failed: false }, action: "reconnect" };
      }
      return { state: s, action: null };
  }
}
