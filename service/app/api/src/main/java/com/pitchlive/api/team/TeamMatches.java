package com.pitchlive.api.team;

import com.pitchlive.api.match.MatchRow;
import com.pitchlive.common.feed.MatchStatus;
import java.util.ArrayList;
import java.util.List;

/** 팀 화면에 보일 경기: 최근 5경기, 진행 중인 경기 전부, 다음 6경기. 웹의 lib/team.ts도 같은 기준으로 나눈다. */
final class TeamMatches {

    private static final int RECENT = 5;
    private static final int UPCOMING = 6;

    private TeamMatches() {
    }

    /** season과 결과 모두 킥오프 순이다. */
    static List<MatchRow> pick(List<MatchRow> season) {
        List<MatchRow> finished = season.stream().filter(r -> status(r) == MatchStatus.FINISHED).toList();
        List<MatchRow> next = season.stream().filter(TeamMatches::upcoming).limit(UPCOMING).toList();
        List<MatchRow> picked = new ArrayList<>(season);
        picked.removeAll(finished.subList(0, Math.max(0, finished.size() - RECENT)));
        picked.removeIf(r -> status(r) == MatchStatus.PRE_MATCH && !next.contains(r));
        return picked;
    }

    /** 끝났지만 아직 기록을 채우는 중인 경기(Played인데 요약이 없음)는 다음 경기가 아니다. */
    private static boolean upcoming(MatchRow row) {
        return status(row) == MatchStatus.PRE_MATCH
                && !(row.summary() == null && row.match().playStatus().equals("Played"));
    }

    private static MatchStatus status(MatchRow row) {
        return row.summary() == null ? MatchStatus.PRE_MATCH : row.summary().status();
    }
}
