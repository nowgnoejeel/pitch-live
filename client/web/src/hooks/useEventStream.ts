import { useEffect, useRef } from "react";

type Handlers = Record<string, (data: unknown) => void>;

/**
 * SSE 연결(D1·D7). 마운트 때 EventSource를 열고 이벤트 이름별로 JSON을 넘긴다.
 * 재연결은 EventSource 기본 동작에 맡기고, 오류 뒤 다시 open되면 onReopen을 부른다
 * (끊긴 사이 놓친 갱신은 호출 쪽이 스냅샷·목록을 다시 받아 채운다).
 * handlers·onReopen은 ref로 최신 값을 쓰므로 바뀌어도 다시 연결하지 않는다.
 * 이벤트 이름은 연결할 때의 handlers 키로 정해진다.
 */
export function useEventStream(
  url: string,
  handlers: Handlers,
  onReopen: () => void,
): void {
  const handlersRef = useRef(handlers);
  const onReopenRef = useRef(onReopen);

  useEffect(() => {
    handlersRef.current = handlers;
    onReopenRef.current = onReopen;
  });

  useEffect(() => {
    const es = new EventSource(url);
    let failed = false;
    for (const name of Object.keys(handlersRef.current)) {
      es.addEventListener(name, (ev) => {
        const data: unknown = JSON.parse((ev as MessageEvent<string>).data);
        handlersRef.current[name]?.(data);
      });
    }
    es.addEventListener("error", () => {
      failed = true;
    });
    es.addEventListener("open", () => {
      if (failed) {
        failed = false;
        onReopenRef.current();
      }
    });
    return () => es.close();
  }, [url]);
}
