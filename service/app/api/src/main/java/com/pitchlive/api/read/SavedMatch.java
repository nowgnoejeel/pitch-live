package com.pitchlive.api.read;

import com.pitchlive.common.feed.MatchSummary;

/** 경기와 저장된 결과의 요약. 결과가 아직 없으면 summary가 null이다. */
public record SavedMatch(MatchInfo match, MatchSummary summary) {
}
