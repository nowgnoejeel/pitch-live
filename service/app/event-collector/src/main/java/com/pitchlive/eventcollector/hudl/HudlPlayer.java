package com.pitchlive.eventcollector.hudl;

import com.pitchlive.common.hudl.LineupPlayer;
import java.time.LocalDate;

/** 라인업의 선수 한 명과 선수 정보. 선수 정보는 선수 테이블에만 저장하고 경기 라인업으로 보내지 않는다. 모르는 값은 null. */
public record HudlPlayer(LineupPlayer lineup, Integer nationalityId, LocalDate dateOfBirth, Double heightCm) {
}
