-- 수집기가 Hudl 일정에서 반영하는 경기 목록. 점수는 두지 않는다(점수 출처는 라이브 피드).
CREATE TABLE match (
    match_id        integer     PRIMARY KEY,
    competition_id  integer,
    season_id       integer,
    match_name      text        NOT NULL,
    home_team_id    integer     NOT NULL,
    home_team_name  text        NOT NULL,
    away_team_id    integer     NOT NULL,
    away_team_name  text        NOT NULL,
    kickoff_at      timestamptz NOT NULL,
    round_type_name text,
    stadium_name    text,
    play_status     text        NOT NULL,
    updated_at      timestamptz NOT NULL
);
