import { navigationCancelled } from "./navigation";

/** 화면을 옮기지 않고 주소만 바꾼다. Next.js는 이때 진행 중이던 이동을 버린다 */
export function replaceAddress(url: string): void {
  navigationCancelled();
  window.history.replaceState(null, "", url);
}

/**
 * 지금 주소의 쿼리만 바꾼다. 뒤로 가기는 앞 화면으로 가고,
 * 다시 돌아오면 보던 탭과 시즌이 남는다. null이면 그 값을 지운다.
 */
export function setQuery(values: Record<string, string | number | null>): void {
  const next = new URLSearchParams(window.location.search);
  for (const [name, value] of Object.entries(values)) {
    if (value === null) next.delete(name);
    else next.set(name, String(value));
  }
  replaceAddress(next.size > 0 ? `?${next}` : window.location.pathname);
}
