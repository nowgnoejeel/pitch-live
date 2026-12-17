package com.pitchlive.common.kafka;

/** Kafka 메시지 헤더 이름. */
public final class PitchliveHeaders {

    /** 수집기가 이벤트를 받은 시각. 값은 epoch ms 십진 문자열(UTF-8). 지연 측정용. */
    public static final String COLLECTED_AT = "collected-at";

    private PitchliveHeaders() {
    }
}
