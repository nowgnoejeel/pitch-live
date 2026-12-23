-- 경기 종료 시 저장하는 선수의 경기 기록. 출전했거나 카드를 받은 선수만 있다
CREATE TABLE match_player_stats (
    match_id        integer          NOT NULL,
    player_id       integer          NOT NULL,
    team_id         integer          NOT NULL,
    starter         boolean          NOT NULL,
    appeared        boolean          NOT NULL,
    minutes         integer          NOT NULL,
    goals           integer          NOT NULL,
    penalty_goals   integer          NOT NULL,
    assists         integer          NOT NULL,
    shots           integer          NOT NULL,
    shots_on_target integer          NOT NULL,
    xg              double precision NOT NULL,
    yellow_cards    integer          NOT NULL,
    red_cards       integer          NOT NULL,
    PRIMARY KEY (match_id, player_id)
);

CREATE INDEX match_player_stats_player ON match_player_stats (player_id);
