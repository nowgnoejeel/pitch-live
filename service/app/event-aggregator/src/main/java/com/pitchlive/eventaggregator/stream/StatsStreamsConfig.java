package com.pitchlive.eventaggregator.stream;

import org.apache.kafka.streams.StreamsBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafkaStreams;
import tools.jackson.databind.json.JsonMapper;

/** Kafka Streams를 켜고 통계 토폴로지를 Spring이 만든 StreamsBuilder에 정의한다. */
@Configuration
@EnableKafkaStreams
public class StatsStreamsConfig {

    /** 토폴로지가 StreamsBuilder에 정의됐음을 나타내는 표식. Streams 시작(컨텍스트 refresh 끝) 전에 정의돼야 한다. */
    public record StatsTopologyDefined() {
    }

    @Bean
    StatsTopologyDefined statsTopology(StreamsBuilder builder, JsonMapper json, StatsSink sink) {
        StatsTopology.build(builder, json, sink);
        return new StatsTopologyDefined();
    }
}
