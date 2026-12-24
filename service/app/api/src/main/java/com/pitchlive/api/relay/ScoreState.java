package com.pitchlive.api.relay;

import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.TeamScore;
import java.util.List;

/** 순위표에 영향을 주는 값. 분·초만 바뀐 갱신으로는 다시 계산하지 않는다. */
record ScoreState(MatchStatus status, List<TeamScore> teams) {
}
