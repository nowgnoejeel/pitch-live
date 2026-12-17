package com.pitchlive.eventcollector.hudl;

import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventcollector.collect.ScheduledMatch;
import com.pitchlive.eventcollector.schedule.KickoffTimes;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.graphql.client.HttpSyncGraphQlClient;
import org.springframework.graphql.client.WebSocketGraphQlClient;
import org.springframework.graphql.client.WebSocketGraphQlClientInterceptor;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.client.ReactorNettyWebSocketClient;
import org.springframework.web.reactive.socket.client.WebSocketClient;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * Spring for GraphQL 기반 Hudl 클라이언트.
 * 일정·라인업은 HTTP({@link HttpSyncGraphQlClient}), 이벤트는 WebSocket(graphql-transport-ws)으로 구독한다.
 * 토큰은 생성 시 한 번 읽고, 파일이 없으면 기동을 실패시킨다.
 */
@Component
public class GraphqlHudlClient implements HudlClient {

    private static final Logger log = LoggerFactory.getLogger(GraphqlHudlClient.class);

    private final HttpSyncGraphQlClient http;

    private final WebSocketClient webSocketClient;

    private final String graphqlWsUrl;

    private final BearerConnectionInit connectionInit;

    public GraphqlHudlClient(HudlProperties properties) {
        String token = properties.readToken();
        this.http = HttpSyncGraphQlClient.builder()
                .url(properties.graphqlUrl())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .build();
        this.webSocketClient = new AckFirstWebSocketClient(new ReactorNettyWebSocketClient());
        this.graphqlWsUrl = properties.graphqlWsUrl();
        this.connectionInit = new BearerConnectionInit(token);
    }

    @Override
    public List<ScheduledMatch> fetchMatches() {
        return http.document(HudlQueries.MATCHES)
                .retrieveSync("live_match")
                .toEntityList(MatchRow.class)
                .stream()
                .map(MatchRow::toScheduledMatch)
                .toList();
    }

    @Override
    public List<LineupPlayer> fetchLineup(int matchId) {
        return http.document(HudlQueries.LINEUP)
                .variable("id", matchId)
                .retrieveSync("live_lineup")
                .toEntityList(LineupPlayer.class);
    }

    /** 구독마다 WebSocket 연결을 새로 열고, 구독이 끝나거나 해제되면 연결을 닫는다. */
    @Override
    public Disposable subscribeEvents(int matchId, int window, Consumer<List<LiveMatchEvent>> onWindow) {
        WebSocketGraphQlClient ws = WebSocketGraphQlClient.builder(graphqlWsUrl, webSocketClient)
                .interceptor(connectionInit)
                .build();
        return ws.document(HudlQueries.EVENTS)
                .variable("id", matchId)
                .variable("n", window)
                .retrieveSubscription("live_match_event")
                .toEntityList(LiveMatchEvent.class)
                .doFinally(signal -> ws.stop().subscribe())
                .subscribe(onWindow, error -> log.error("Hudl 이벤트 구독 종료 (match_id={}): {}",
                        matchId, error.toString()));
    }

    /** connection_init payload에 Bearer 토큰을 담는다 (Hasura는 payload.headers를 요청 헤더로 쓴다). */
    private record BearerConnectionInit(String token) implements WebSocketGraphQlClientInterceptor {

        @Override
        public Mono<Object> connectionInitPayload() {
            return Mono.just(Map.of("headers", Map.of(HttpHeaders.AUTHORIZATION, "Bearer " + token)));
        }
    }

    /** live_match 한 행. 날짜·현지 킥오프를 UTC 시각으로 바꿔 {@link ScheduledMatch}로 만든다. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record MatchRow(
            int matchId,
            String matchName,
            int matchHomeTeamId,
            String matchHomeTeamName,
            int matchAwayTeamId,
            String matchAwayTeamName,
            LocalDate matchDate,
            LocalTime matchLocalKickOff,
            String matchPlayStatus,
            Integer competitionId,
            Integer seasonId,
            String roundTypeName,
            String stadiumName) {

        ScheduledMatch toScheduledMatch() {
            return new ScheduledMatch(matchId, matchName, matchHomeTeamId, matchHomeTeamName, matchAwayTeamId,
                    matchAwayTeamName, KickoffTimes.toInstant(matchDate, matchLocalKickOff), matchPlayStatus,
                    competitionId, seasonId, roundTypeName, stadiumName);
        }
    }
}
