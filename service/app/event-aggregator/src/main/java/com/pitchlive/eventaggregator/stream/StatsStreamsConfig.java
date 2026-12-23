package com.pitchlive.eventaggregator.stream;

import com.pitchlive.eventaggregator.store.PlayerStatsRepository;
import org.apache.kafka.streams.StreamsBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafkaStreams;
import org.springframework.kafka.config.StreamsBuilderFactoryBeanConfigurer;
import tools.jackson.databind.json.JsonMapper;

/** Kafka Streams를 켜고 통계 토폴로지를 Spring이 만든 StreamsBuilder에 정의한다. */
@Configuration
@EnableKafkaStreams
public class StatsStreamsConfig {

    /** 토폴로지가 StreamsBuilder에 정의됐음을 나타내는 표식. Streams 시작(컨텍스트 refresh 끝) 전에 정의돼야 한다. */
    public record StatsTopologyDefined() {
    }

    @Bean
    StatsTopologyDefined statsTopology(StreamsBuilder builder, JsonMapper json, StatsSink sink,
            PlayerStatsRepository players, StoreRetry retry) {
        StatsTopology.build(builder, json, sink, (matchId, tallies) -> retry.run(
                "PostgreSQL 선수 기록 (match_id=" + matchId + ")", () -> players.save(matchId, tallies)));
        return new StatsTopologyDefined();
    }

    /** 정상 종료 때 컨슈머 그룹을 떠나, 재시작 직후 세션 만료를 기다리지 않고 바로 파티션을 배정받게 한다. */
    @Bean
    StreamsBuilderFactoryBeanConfigurer leaveGroupOnCloseConfigurer() {
        return fb -> fb.setLeaveGroupOnClose(true);
    }
}
