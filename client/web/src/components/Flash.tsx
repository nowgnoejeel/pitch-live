"use client";

import type { ReactNode } from "react";
import { useFlashState } from "@/hooks/useFlash";
import styles from "./Flash.module.css";

/** value가 바뀌면 1.4초 동안 초록 배경(D10). 첫 렌더는 강조하지 않는다. */
export function Flash({
  value,
  children,
  className,
}: {
  value: string | number;
  children?: ReactNode;
  className?: string;
}) {
  const { active, seq } = useFlashState(value);
  const flash = active ? (seq % 2 === 1 ? styles.flashA : styles.flashB) : "";
  return (
    <span className={[styles.base, flash, className].filter(Boolean).join(" ")}>
      {children ?? value}
    </span>
  );
}
