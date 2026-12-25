package com.pitchlive.eventcollector.hudl;

import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventcollector.schedule.KickoffTimes;
import com.pitchlive.eventcollector.schedule.ScheduledMatch;
import java.net.http.HttpClient;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.graphql.client.HttpSyncGraphQlClient;
import org.springframework.graphql.client.WebSocketGraphQlClient;
import org.springframework.graphql.client.WebSocketGraphQlClientInterceptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.socket.client.ReactorNettyWebSocketClient;
import org.springframework.web.reactive.socket.client.WebSocketClient;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * Spring for GraphQL 기반 Hudl 클라이언트.
 * 일정·라인업은 HTTP({@link HttpSyncGraphQlClient}), 이벤트는 WebSocket(graphql-transport-ws)으로 구독한다.
 * 토큰은 생성 시 한 번 읽고, 파일이 없으면 기동을 실패시킨다. HTTP 조회에는 연결·읽기 타임아웃을 둔다.
 */
@Component
public class GraphqlHudlClient implements HudlClient {

    private static final Logger log = LoggerFactory.getLogger(GraphqlHudlClient.class);

    /** 이벤트를 한 번에 조회할 개수. Hasura의 한도(4,200건)보다 작아야 마지막 쪽을 알 수 있다. */
    private static final int EVENT_PAGE = 4000;

    private final HttpSyncGraphQlClient http;

    private final WebSocketClient webSocketClient;

    private final String graphqlWsUrl;

    private final BearerConnectionInit connectionInit;

    public GraphqlHudlClient(HudlProperties properties) {
        String token = properties.readToken();
        var requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.httpTimeout()).build());
        requestFactory.setReadTimeout(properties.httpTimeout());
        this.http = HttpSyncGraphQlClient.builder(RestClient.builder().requestFactory(requestFactory))
                .url(properties.graphqlUrl())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .build();
        this.webSocketClient = new AckFirstWebSocketClient(new ReactorNettyWebSocketClient());
        this.graphqlWsUrl = properties.graphqlWsUrl();
        this.connectionInit = new BearerConnectionInit(token);
    }

    /** 필수 값이 빠진 행은 경고만 남기고 건너뛴다. 한 행 때문에 전체 일정 갱신이 멈추지 않게 한다(B-12). */
    @Override
    public List<ScheduledMatch> fetchMatches() {
        return http.document(HudlQueries.MATCHES)
                .retrieveSync("live_match")
                .toEntityList(MatchRow.class)
                .stream()
                .flatMap(row -> {
                    Optional<ScheduledMatch> match = row.toScheduledMatch();
                    if (match.isEmpty()) {
                        log.warn("일정 행 건너뜀 (match_id={}): 필수 값 없음", row.matchId());
                    }
                    return match.stream();
                })
                .toList();
    }

    @Override
    public List<HudlPlayer> fetchLineup(int matchId) {
        return http.document(HudlQueries.LINEUP)
                .variable("id", matchId)
                .retrieveSync("live_lineup")
                .toEntityList(LineupRow.class)
                .stream()
                .map(LineupRow::toHudlPlayer)
                .toList();
    }

    @Override
    public List<LiveMatchEvent> fetchEvents(int matchId, int afterPeriod, int afterIndex) {
        List<LiveMatchEvent> events = new ArrayList<>();
        int period = afterPeriod;
        int index = afterIndex;
        while (true) {
            List<LiveMatchEvent> page = http.document(HudlQueries.EVENTS_AFTER)
                    .variable("id", matchId)
                    .variable("period", period)
                    .variable("index", index)
                    .variable("n", EVENT_PAGE)
                    .retrieveSync("live_match_event")
                    .toEntityList(LiveMatchEvent.class);
            events.addAll(page);
            if (page.size() < EVENT_PAGE) {
                return events;
            }
            period = page.getLast().period();
            index = page.getLast().index();
        }
    }

    /** 구독마다 WebSocket 연결을 새로 열고, 구독이 끝나거나 해제되면 연결을 닫는다. */
    @Override
    public Disposable subscribeEvents(int matchId, int window, Consumer<List<LiveMatchEvent>> onWindow,
            Runnable onEnd) {
        WebSocketGraphQlClient ws = WebSocketGraphQlClient.builder(graphqlWsUrl, webSocketClient)
                .interceptor(connectionInit)
                .build();
        return ws.document(HudlQueries.EVENTS)
                .variable("id", matchId)
                .variable("n", window)
                .retrieveSubscription("live_match_event")
                .toEntityList(LiveMatchEvent.class)
                .doFinally(signal -> ws.stop().subscribe())
                .subscribe(onWindow, error -> {
                    log.warn("Hudl 이벤트 구독 오류 (match_id={}): {}", matchId, error.toString());
                    onEnd.run();
                }, onEnd);
    }

    /** connection_init payload에 Bearer 토큰을 담는다 (Hasura는 payload.headers를 요청 헤더로 쓴다). */
    private record BearerConnectionInit(String token) implements WebSocketGraphQlClientInterceptor {

        @Override
        public Mono<Object> connectionInitPayload() {
            return Mono.just(Map.of("headers", Map.of(HttpHeaders.AUTHORIZATION, "Bearer " + token)));
        }
    }

    /** live_lineup 한 행. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record LineupRow(
            int teamId,
            String teamName,
            int playerId,
            String playerName,
            String playerNickname,
            Integer lineupJersey,
            Integer playerNationality,
            LocalDate playerDateOfBirth,
            Double playerHeight) {

        HudlPlayer toHudlPlayer() {
            return new HudlPlayer(
                    new LineupPlayer(teamId, teamName, playerId, playerName, playerNickname, lineupJersey),
                    playerNationality, playerDateOfBirth, playerHeight);
        }
    }

    /** live_match 한 행. 날짜·현지 킥오프를 UTC 시각으로 바꿔 {@link ScheduledMatch}로 만든다. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record MatchRow(
            Integer matchId,
            String matchName,
            Integer matchHomeTeamId,
            String matchHomeTeamName,
            Integer matchAwayTeamId,
            String matchAwayTeamName,
            LocalDate matchDate,
            LocalTime matchLocalKickOff,
            String matchPlayStatus,
            Integer competitionId,
            Integer seasonId,
            String roundTypeName,
            Integer stadiumId,
            String stadiumName,
            Integer matchWeek) {

        /** 본 서비스 match 테이블의 NOT NULL 열에 해당하는 값이 하나라도 없으면 empty. */
        Optional<ScheduledMatch> toScheduledMatch() {
            if (Stream.of(matchId, matchName, matchHomeTeamId, matchHomeTeamName, matchAwayTeamId,
                    matchAwayTeamName, matchDate, matchLocalKickOff, matchPlayStatus).anyMatch(Objects::isNull)) {
                return Optional.empty();
            }
            return Optional.of(new ScheduledMatch(matchId, matchName, matchHomeTeamId, matchHomeTeamName, matchAwayTeamId,
                    matchAwayTeamName, KickoffTimes.toInstant(matchDate, matchLocalKickOff), matchPlayStatus,
                    competitionId, seasonId, roundTypeName, stadiumId, stadiumName, matchWeek));
        }
    }
}
