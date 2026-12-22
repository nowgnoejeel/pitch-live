package com.pitchlive.eventcollector.hudl;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Hudl 접속·수집 설정 (hudl.*).
 *
 * @param graphqlUrl    HTTP GraphQL 주소 (일정·라인업 조회)
 * @param graphqlWsUrl  WebSocket GraphQL 주소 (이벤트 구독)
 * @param tokenFile     Bearer 토큰 파일 경로. 상대 경로는 작업 폴더 기준이라 문자열로 받아 {@link Path#of}로 푼다
 * @param pollInterval  일정 조회 주기
 * @param subscribeLead 킥오프 몇 분 전부터 구독할지
 * @param eventWindow   구독 창 크기 (최신 N개)
 * @param closeGrace    일정에서 Played를 본 뒤 구독을 닫기까지 유예
 * @param httpTimeout   HTTP 조회(일정·라인업)의 연결·읽기 타임아웃
 */
@ConfigurationProperties("hudl")
public record HudlProperties(
        String graphqlUrl,
        String graphqlWsUrl,
        String tokenFile,
        Duration pollInterval,
        Duration subscribeLead,
        int eventWindow,
        Duration closeGrace,
        Duration httpTimeout) {

    /**
     * 토큰 파일을 읽어 앞뒤 공백을 뗀 토큰을 돌려준다.
     *
     * @throws IllegalStateException 파일이 없거나 읽을 수 없거나 비었을 때 (절대 경로를 메시지에 담는다)
     */
    public String readToken() {
        Path path = Path.of(tokenFile).toAbsolutePath().normalize();
        String token;
        try {
            token = Files.readString(path).strip();
        } catch (IOException e) {
            throw missingToken(path, e);
        }
        if (token.isEmpty()) {
            throw missingToken(path, null);
        }
        return token;
    }

    private static IllegalStateException missingToken(Path path, Throwable cause) {
        return new IllegalStateException(
                "Hudl 토큰 파일 없음: " + path + " — infra/hudl/hasura/make-token.py 참고", cause);
    }
}
