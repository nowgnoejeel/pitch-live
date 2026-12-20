import { useEffect, useRef } from "react";

type Handlers = Record<string, (data: unknown) => void>;

/**
 * SSE 연결(D1·D7). 마운트 때 EventSource를 열고 이벤트 이름별로 JSON을 넘긴다.
 * 스냅샷·목록 조회는 연결이 열린 뒤에 해야 그 사이 발행된 갱신을 놓치지 않으므로
 * 처음 open되면 onConnect(true)를 부른다. 처음 열리기 전에 오류가 나면(예: 없는
 * 경기라 404) 조회 결과로 화면을 정하도록 그때도 한 번 onConnect(true)를 부른다.
 * 재연결은 EventSource 기본 동작에 맡기고, 오류 뒤 다시 open되면 onConnect(false)를
 * 부른다(끊긴 사이 놓친 갱신은 호출 쪽이 스냅샷·목록을 다시 받아 채운다).
 * handlers·onConnect는 ref로 최신 값을 쓰므로 바뀌어도 다시 연결하지 않는다.
 * 이벤트 이름은 연결할 때의 handlers 키로 정해진다.
 */
export function useEventStream(
  url: string,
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
    const es = new EventSource(url);
    let started = false;
    let failed = false;
    for (const name of Object.keys(handlersRef.current)) {
      es.addEventListener(name, (ev) => {
        const data: unknown = JSON.parse((ev as MessageEvent<string>).data);
        handlersRef.current[name]?.(data);
      });
    }
    es.addEventListener("error", () => {
      failed = true;
      if (!started) {
        started = true;
        onConnectRef.current(true);
      }
    });
    es.addEventListener("open", () => {
      if (!started) {
        started = true;
        failed = false;
        onConnectRef.current(true);
      } else if (failed) {
        failed = false;
        onConnectRef.current(false);
      }
    });
    // StrictMode의 두 번 마운트에서도 닫힌 연결의 이벤트는 오지 않아 조회가 겹치지 않는다
    return () => es.close();
  }, [url]);
}
