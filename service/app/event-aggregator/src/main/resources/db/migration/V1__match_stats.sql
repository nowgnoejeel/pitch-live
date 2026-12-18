-- 경기 종료 시 저장하는 최종 통계. stats는 종료 시점의 MatchStats JSON
CREATE TABLE match_stats (
    match_id    integer     PRIMARY KEY,
    finished_at timestamptz NOT NULL,
    stats       jsonb       NOT NULL
);
