// 누른 링크로 이동하는 중인지. 이동 중에 주소를 적으면 Next.js가 그 이동을 버린다.

/** 마지막으로 시작한 이동의 출발 주소. 이동으로 볼 것이 없으면 null */
let leaving: string | null = null;

/** 이동을 시작했다. from은 지금 주소 전체, to는 상대 주소일 수 있다 */
export function navigationStarted(from: string, to: string): void {
  // 같은 주소로 가면 주소가 바뀌지 않아 끝난 것을 알 수 없다
  leaving = new URL(to, from).href === from ? null : from;
}

/** 진행 중이던 이동이 취소됐다 */
export function navigationCancelled(): void {
  leaving = null;
}

/** 이동을 시작했고 주소(now)가 아직 출발할 때 그대로인가. 이동이 끝나면 주소가 바뀐다 */
export function isNavigating(now: string): boolean {
  return leaving === now;
}
