package com.pitchlive.api.read;

import com.pitchlive.common.feed.MatchSummary;

/** 결과가 저장된 경기와 저장된 요약. */
public record FinishedMatch(MatchInfo match, MatchSummary summary) {
}
