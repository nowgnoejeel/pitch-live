-- 대회·팀·선수. 수집기가 소유하고 다른 앱은 읽기만 한다. 다른 앱의 테이블에는 외래 키를 걸지 않는다.

-- 다루는 대회·시즌. Hudl에는 id만 있어 이름을 여기서 등록한다. tiebreak은 승점이 같을 때 먼저 비교할 기준(리그만).
CREATE TABLE competition_season (
    competition_id   integer,
    season_id        integer,
    competition_name text    NOT NULL,
    season_name      text    NOT NULL,
    format           text    NOT NULL CHECK (format IN ('LEAGUE', 'CUP')),
    tiebreak         text    CHECK (tiebreak IN ('GOAL_DIFFERENCE', 'HEAD_TO_HEAD')),
    PRIMARY KEY (competition_id, season_id)
);

INSERT INTO competition_season VALUES
    (43, 106, 'FIFA World Cup', '2022', 'CUP', NULL),
    (2, 27, 'Premier League', '2015/2016', 'LEAGUE', 'GOAL_DIFFERENCE'),
    (11, 27, 'La Liga', '2015/2016', 'LEAGUE', 'HEAD_TO_HEAD');

CREATE TABLE team (
    team_id integer PRIMARY KEY,
    name    text    NOT NULL
);

-- 이름은 가장 최근 경기의 표기. 어느 경기에서 읽었는지(킥오프, match_id)를 함께 둔다.
CREATE TABLE player (
    player_id       integer     PRIMARY KEY,
    name            text        NOT NULL,
    nickname        text,
    name_kickoff_at timestamptz NOT NULL,
    name_match_id   integer     NOT NULL
);

-- 경기 명단. 선수의 소속은 시즌 중에도 바뀌므로 여기에만 둔다.
CREATE TABLE match_player (
    match_id  integer,
    player_id integer,
    team_id   integer NOT NULL,
    jersey    integer,
    PRIMARY KEY (match_id, player_id)
);
CREATE INDEX match_player_player ON match_player (player_id);

-- collection_started_at: 이벤트 구독을 시작한 시각, events_collected_at: 이벤트를 모두 보낸 시각
ALTER TABLE match
    ADD match_week            integer,
    ADD collection_started_at timestamptz,
    ADD events_collected_at   timestamptz;
CREATE INDEX match_season ON match (competition_id, season_id, match_week);
