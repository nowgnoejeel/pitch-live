package com.pitchlive.api.competition;

import com.pitchlive.api.match.MatchRow;
import java.util.List;

/** 시즌 일정과 결과. 킥오프 순. */
public record SeasonMatches(List<MatchRow> matches) {
}
