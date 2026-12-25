/** 로고 자리. 모든 팀이 같은 그림이다 */
export function Shield({ size }: { size: number }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="var(--surface-2)"
      stroke="var(--muted)"
      strokeWidth="1.2"
      strokeLinejoin="round"
      aria-hidden
    >
      <path d="M12 2.5 20 5v6.5c0 4.8-3.3 8.3-8 10-4.7-1.7-8-5.2-8-10V5z" />
      <path d="M12 2.5v19" />
    </svg>
  );
}
