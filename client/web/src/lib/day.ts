// 홈의 날짜 계산과 주소. 날짜는 모두 한국 날짜 "YYYY-MM-DD"다. React와 무관한 순수 함수.
import type { MatchDay } from "./types";

const DAY_MS = 86_400_000;
/** 날짜 바가 고른 날짜의 앞뒤로 보여주는 일수(api의 match_dates와 같은 범위) */
const AROUND = 2;
const WEEKDAYS = ["일", "월", "화", "수", "목", "금", "토"];

const KST_DAY = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Asia/Seoul",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
});

/** 주소의 날짜. 실제로 있는 1900년 뒤의 날짜가 아니면 null */
export function parseDay(value: string | null): string | null {
  if (value === null || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return null;
  const at = Date.parse(value);
  // 2월 31일 같은 날짜를 3월로 넘겨 해석하는 브라우저가 있어 되돌려 비교한다
  if (Number.isNaN(at) || isoDay(at) !== value) return null;
  return value >= "1900" ? value : null;
}

/** 시각이 속한 한국 날짜 */
export function kstDay(iso: string): string {
  const parts = KST_DAY.formatToParts(new Date(iso));
  const get = (t: string) => parts.find((p) => p.type === t)?.value ?? "";
  return `${get("year")}-${get("month")}-${get("day")}`;
}

/** 그 날짜의 홈 */
export function dayHref(day: string): string {
  return `/?date=${day}`;
}

/** `2026년 12월` */
export function monthLabel(day: string): string {
  return `${Number(day.slice(0, 4))}년 ${Number(day.slice(5, 7))}월`;
}

export interface DayCell {
  day: string;
  /** 요일. 오늘이면 "오늘" */
  label: string;
  /** `12.26` */
  text: string;
  today: boolean;
  /** 경기가 없는 날 */
  empty: boolean;
}

/** 날짜 바의 칸. info가 다른 날짜의 응답이면 경기가 없는 날을 아직 모르므로 empty로 하지 않는다 */
export function dayCells(selected: string, info: MatchDay | null): DayCell[] {
  const center = Date.parse(selected);
  const known = info?.date === selected ? info.match_dates : null;
  return Array.from({ length: AROUND * 2 + 1 }, (_, i) => {
    const at = new Date(center + (i - AROUND) * DAY_MS);
    const day = isoDay(at.getTime());
    const today = day === info?.today;
    return {
      day,
      label: today ? "오늘" : WEEKDAYS[at.getUTCDay()],
      text: `${at.getUTCMonth() + 1}.${at.getUTCDate()}`,
      today,
      empty: known !== null && !known.includes(day),
    };
  });
}

function isoDay(at: number): string {
  return new Date(at).toISOString().slice(0, 10);
}
