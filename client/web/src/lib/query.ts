/**
 * 지금 주소의 쿼리만 바꾼다. 뒤로 가기는 앞 화면으로 가고,
 * 다시 돌아오면 보던 탭과 시즌이 남는다.
 */
export function setQuery(values: Record<string, string | number>): void {
  const next = new URLSearchParams(window.location.search);
  for (const [name, value] of Object.entries(values)) {
    next.set(name, String(value));
  }
  window.history.replaceState(null, "", `?${next}`);
}
