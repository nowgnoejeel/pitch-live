import { useEffect, useState } from "react";

/** 갱신 강조 시간(D10) */
export const FLASH_MS = 1400;

/**
 * 값이 바뀐 횟수(seq)와 강조 중인지(active). 첫 렌더는 강조하지 않는다.
 * 값은 Object.is로 비교하므로 문자열·숫자 같은 원시값을 넘긴다.
 * 강조 중에 또 바뀌면 그때부터 다시 FLASH_MS 동안 강조한다.
 */
export function useFlashState(value: unknown): { active: boolean; seq: number } {
  const [prev, setPrev] = useState(value);
  const [seq, setSeq] = useState(0);
  const [active, setActive] = useState(false);

  // 렌더 중 이전 값과 비교해 상태를 맞춘다(React 권장 패턴, 추가 effect 없음)
  if (!Object.is(prev, value)) {
    setPrev(value);
    setSeq(seq + 1);
    setActive(true);
  }

  useEffect(() => {
    if (seq === 0) return;
    const timer = setTimeout(() => setActive(false), FLASH_MS);
    return () => clearTimeout(timer);
  }, [seq]);

  return { active, seq };
}

/** 첫 렌더 false, 값이 바뀌면 1.4초 동안 true */
export function useFlash(value: unknown): boolean {
  return useFlashState(value).active;
}
