"use client";

import { MatchListView } from "@/components/MatchListView";
import styles from "@/components/MatchListView.module.css";
import { useLiveMatches } from "@/hooks/useLiveMatches";
import { fetchMatchList } from "@/lib/api";
import { applyPendingSummary, applySummary } from "@/lib/listState";

export default function MatchListPage() {
  const { data: list, failed } = useLiveMatches({
    load: fetchMatchList,
    apply: applySummary,
    applyPending: applyPendingSummary,
    reloadUnknown: true,
  });

  if (!list) {
    return (
      <p className={styles.notice}>
        {failed
          ? "경기 목록을 불러오지 못했습니다. 잠시 후 다시 시도합니다."
          : "불러오는 중…"}
      </p>
    );
  }
  return <MatchListView list={list} />;
}
