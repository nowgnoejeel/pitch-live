import { useEffect, useRef } from "react";
import {
  CONNECT_TIMEOUT_MS,
  initialConnect,
  nextConnect,
  reopenDelay,
  type ConnectEvent,
} from "@/lib/connectState";

type Handlers = Record<string, (data: unknown) => void>;

/**
 * SSE 연결(D1·D7). 마운트 때 EventSource를 열고 이벤트 이름별로 JSON을 넘긴다.
 * 스냅샷·목록 조회는 연결이 열린 뒤에 해야 그 사이 발행된 갱신을 놓치지 않으므로
 * 처음 open되면 onConnect(true)를 부른다. 처음 열리기 전에 오류가 나면(예: 없는
 * 경기라 404) 조회 결과로 화면을 정하도록 그때도 한 번 onConnect(true)를 부른다.
 * 재연결은 EventSource 기본 동작에 맡기되, 200이 아닌 응답(api가 내려간 동안 프록시의
 * 502 등)으로 브라우저가 포기하면 잠시 뒤 새로 연다. 오류 뒤 다시 open되면 onConnect(false)를
 * 부른다(끊긴 사이 놓친 갱신은 호출 쪽이 스냅샷·목록을 다시 받아 채운다).
 * open도 error도 없이 CONNECT_TIMEOUT_MS가 지나면 열리기 전 오류와 같게 처리한다
 * (판단 규칙은 `lib/connectState`). 해석할 수 없는 데이터는 경고만 남기고 건너뛴다.
 * handlers·onConnect는 ref로 최신 값을 쓰므로 바뀌어도 다시 연결하지 않는다.
 * 이벤트 이름은 연결할 때의 handlers 키로 정해진다. url이 null이면 연결하지 않는다.
 */
export function useEventStream(
  url: string | null,
  handlers: Handlers,
  onConnect: (first: boolean) => void,
): void {
  const handlersRef = useRef(handlers);
  const onConnectRef = useRef(onConnect);

  useEffect(() => {
    handlersRef.current = handlers;
    onConnectRef.current = onConnect;
  });

  useEffect(() => {
    if (url === null) return;
    let es: EventSource;
    let reopenTimer: ReturnType<typeof setTimeout> | undefined;
    let state = initialConnect();
    const handle = (ev: ConnectEvent) => {
      const r = nextConnect(state, ev);
      state = r.state;
      if (r.action === "first") onConnectRef.current(true);
      else if (r.action === "reconnect") onConnectRef.current(false);
    };
    const names = Object.keys(handlersRef.current);
    const connect = () => {
      es = new EventSource(url);
      for (const name of names) {
        es.addEventListener(name, (ev) => {
          let data: unknown;
          try {
            data = JSON.parse((ev as MessageEvent<string>).data);
          } catch {
            console.warn("SSE 데이터를 해석하지 못했습니다", name);
            return;
          }
          handlersRef.current[name]?.(data);
        });
      }
      es.addEventListener("error", () => {
        const delay = reopenDelay(es.readyState);
        if (delay !== null) reopenTimer = setTimeout(connect, delay);
        handle("error");
      });
      es.addEventListener("open", () => handle("open"));
    };
    connect();
    const timer = setTimeout(() => handle("timeout"), CONNECT_TIMEOUT_MS);
    // StrictMode의 두 번 마운트에서도 닫힌 연결의 이벤트는 오지 않아 조회가 겹치지 않는다
    return () => {
      clearTimeout(timer);
      clearTimeout(reopenTimer);
      es.close();
    };
  }, [url]);
}
