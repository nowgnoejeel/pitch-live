-- 선수의 패스, 공격, 수비, 골키퍼 기록. 전에 저장한 경기에는 값이 없어 0으로 채운다(덤프를 다시 만들어 바로잡는다).
ALTER TABLE match_player_stats
    ADD passes             integer NOT NULL DEFAULT 0,
    ADD passes_completed   integer NOT NULL DEFAULT 0,
    ADD dribbles           integer NOT NULL DEFAULT 0,
    ADD dribbles_completed integer NOT NULL DEFAULT 0,
    ADD fouls_won          integer NOT NULL DEFAULT 0,
    ADD dispossessed       integer NOT NULL DEFAULT 0,
    ADD tackles_won        integer NOT NULL DEFAULT 0,
    ADD interceptions      integer NOT NULL DEFAULT 0,
    ADD clearances         integer NOT NULL DEFAULT 0,
    ADD blocks             integer NOT NULL DEFAULT 0,
    ADD recoveries         integer NOT NULL DEFAULT 0,
    ADD left_foot_kicks    integer NOT NULL DEFAULT 0,
    ADD right_foot_kicks   integer NOT NULL DEFAULT 0,
    ADD saves              integer NOT NULL DEFAULT 0,
    ADD goals_conceded     integer NOT NULL DEFAULT 0,
    ADD clean_sheet        boolean NOT NULL DEFAULT false;

-- 새 기록은 빠뜨리면 실패해야 하므로 기본값을 남기지 않는다
ALTER TABLE match_player_stats
    ALTER passes             DROP DEFAULT,
    ALTER passes_completed   DROP DEFAULT,
    ALTER dribbles           DROP DEFAULT,
    ALTER dribbles_completed DROP DEFAULT,
    ALTER fouls_won          DROP DEFAULT,
    ALTER dispossessed       DROP DEFAULT,
    ALTER tackles_won        DROP DEFAULT,
    ALTER interceptions      DROP DEFAULT,
    ALTER clearances         DROP DEFAULT,
    ALTER blocks             DROP DEFAULT,
    ALTER recoveries         DROP DEFAULT,
    ALTER left_foot_kicks    DROP DEFAULT,
    ALTER right_foot_kicks   DROP DEFAULT,
    ALTER saves              DROP DEFAULT,
    ALTER goals_conceded     DROP DEFAULT,
    ALTER clean_sheet        DROP DEFAULT;
