// 탭 키보드 이동(WAI-ARIA 탭 패턴). React와 무관한 순수 함수.

/** 키에 따라 옮겨 갈 탭 위치. ←/→는 순환, Home·End는 처음·끝, 그 밖의 키는 null */
export function tabKeyTarget(
  current: number,
  key: string,
  count: number,
): number | null {
  switch (key) {
    case "ArrowRight":
      return (current + 1) % count;
    case "ArrowLeft":
      return (current - 1 + count) % count;
    case "Home":
      return 0;
    case "End":
      return count - 1;
    default:
      return null;
  }
}
