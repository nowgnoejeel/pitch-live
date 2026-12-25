"use client";

import { useEffect, useState } from "react";
import { LatestLoader } from "@/lib/latestLoader";

/** 조회에 실패했을 때 다시 시도하는 간격 */
const RETRY_MS = 5_000;

/**
 * 실시간으로 바뀌지 않는 것을 key마다 한 번 읽는다. 실패하면 다시 시도한다.
 * key가 바뀌면 앞 조회는 취소하고, 새 응답이 올 때까지 앞의 data를 남긴다(loadedKey로 구분한다).
 * key가 null이면 읽지 않는다. load는 렌더마다 바뀌지 않는 함수여야 한다.
 */
export function useLoad<T>(
  key: string | null,
  load: (key: string, signal: AbortSignal) => Promise<T>,
): { data: T | undefined; loadedKey: string | null; failed: boolean } {
  const [loaded, setLoaded] = useState<{ key: string; data: T } | null>(null);
  const [failedKey, setFailedKey] = useState<string | null>(null);
  useEffect(() => {
    if (key === null) return;
    let timer: ReturnType<typeof setTimeout>;
    const request = () => loader.request(key, (signal) => load(key, signal));
    const loader = new LatestLoader<T>({
      loaded: (_, data) => {
        setLoaded({ key, data });
        setFailedKey(null);
      },
      failed: () => {
        setFailedKey(key);
        timer = setTimeout(request, RETRY_MS);
      },
      settled: () => {},
    });
    request();
    return () => {
      clearTimeout(timer);
      loader.cancel();
    };
  }, [key, load]);
  return {
    data: loaded?.data,
    loadedKey: loaded?.key ?? null,
    failed: key !== null && failedKey === key,
  };
}
