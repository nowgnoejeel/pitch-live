-- 경기 종료 시 저장하는 최종 결과. snapshot은 종료 시점의 전체 스냅샷
CREATE TABLE match_result (
    match_id    integer     PRIMARY KEY,
    finished_at timestamptz NOT NULL,
    snapshot    jsonb       NOT NULL
);

-- 팀별 최종 점수 (계획 6이 match.home_team_id와 조인)
CREATE TABLE match_result_team (
    match_id      integer NOT NULL REFERENCES match_result (match_id),
    team_id       integer NOT NULL,
    score         integer NOT NULL,
    penalty_score integer NOT NULL,
    PRIMARY KEY (match_id, team_id)
);
