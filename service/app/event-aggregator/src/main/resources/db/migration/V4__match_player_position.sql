-- 경기마다 선수가 뛴 포지션 묶음(GK, CB, LB, ...). 1분 이상 맡은 자리만 있고, 모두 짧으면 가장 오래 맡은 하나만 있다
CREATE TABLE match_player_position (
    match_id  integer NOT NULL,
    player_id integer NOT NULL,
    position  text    NOT NULL,
    PRIMARY KEY (match_id, player_id, position)
);

CREATE INDEX match_player_position_player ON match_player_position (player_id);
