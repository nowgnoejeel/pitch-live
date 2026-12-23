package com.pitchlive.eventaggregator.stream;

import com.pitchlive.eventaggregator.players.PlayerTally;
import java.util.List;

/** 끝난 경기의 선수 기록을 받는 곳. 같은 경기를 여러 번 받을 수 있다. */
@FunctionalInterface
public interface PlayerStatsSink {

    void save(int matchId, List<PlayerTally> players);
}
