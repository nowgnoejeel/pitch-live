package com.pitchlive.consoleapi.replay;

import com.fasterxml.jackson.annotation.JsonProperty;

/** 시즌을 등록하는 방식. */
public enum SeasonMode {
    /** 모든 경기를 원래 시각에 끝난 경기로. 라인업과 이벤트까지 넣는다. */
    @JsonProperty("finished") FINISHED,
    /** 모든 경기를 앞으로 열릴 예정으로. 라인업과 이벤트는 재생을 등록할 때 넣는다. */
    @JsonProperty("scheduled") SCHEDULED
}
