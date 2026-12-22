package com.pitchlive.eventcollector.hudl;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import org.reactivestreams.Publisher;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.socket.CloseStatus;
import org.springframework.web.reactive.socket.HandshakeInfo;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import org.springframework.web.reactive.socket.client.WebSocketClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

/**
 * Hasura 호환용 WebSocket 클라이언트 래퍼.
 * Hasura v2는 connection_init 직후 connection_ack보다 먼저 {@code ping}(keepalive)을 보내는데,
 * Spring for GraphQL 2.1은 ack 전 메시지를 프로토콜 위반으로 보고 구독을 끊는다.
 * 그래서 ack를 받기 전에 온 {@code ping}만 버리고, 나머지는 그대로 넘긴다.
 * 버린 ack 전 ping에는 pong하지 않는다: Hasura는 ack 전 pong을 요구하지 않는다.
 * (ack 이후 ping에는 Spring이 pong으로 응답한다.)
 */
final class AckFirstWebSocketClient implements WebSocketClient {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final WebSocketClient delegate;

    AckFirstWebSocketClient(WebSocketClient delegate) {
        this.delegate = delegate;
    }

    @Override
    public Mono<Void> execute(URI url, WebSocketHandler handler) {
        return execute(url, new HttpHeaders(), handler);
    }

    @Override
    public Mono<Void> execute(URI url, HttpHeaders headers, WebSocketHandler handler) {
        return delegate.execute(url, headers, new WebSocketHandler() {
            @Override
            public List<String> getSubProtocols() {
                return handler.getSubProtocols();
            }

            @Override
            public Mono<Void> handle(WebSocketSession session) {
                return handler.handle(new AckFirstSession(session));
            }
        });
    }

    /** 메시지의 graphql-transport-ws type. 텍스트가 아니거나 해석할 수 없으면 null. */
    private static String typeOf(WebSocketMessage message) {
        if (message.getType() != WebSocketMessage.Type.TEXT) {
            return null;
        }
        try {
            return JSON.readTree(message.getPayloadAsText()).path("type").asString(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** ack 전에 온 ping을 걸러 내는 세션. 받기 외의 동작은 원래 세션에 맡긴다. */
    private static final class AckFirstSession implements WebSocketSession {

        private final WebSocketSession delegate;

        private final AtomicBoolean acked = new AtomicBoolean();

        AckFirstSession(WebSocketSession delegate) {
            this.delegate = delegate;
        }

        @Override
        public Flux<WebSocketMessage> receive() {
            // 버린 메시지는 해제하지 않는다: Reactor Netty 세션은 받은 프레임을 직접 해제한다
            return delegate.receive().filter(message -> {
                if (acked.get()) {
                    return true;
                }
                String type = typeOf(message);
                if ("connection_ack".equals(type)) {
                    acked.set(true);
                }
                return !"ping".equals(type);
            });
        }

        @Override
        public String getId() {
            return delegate.getId();
        }

        @Override
        public HandshakeInfo getHandshakeInfo() {
            return delegate.getHandshakeInfo();
        }

        @Override
        public DataBufferFactory bufferFactory() {
            return delegate.bufferFactory();
        }

        @Override
        public Map<String, Object> getAttributes() {
            return delegate.getAttributes();
        }

        @Override
        public Mono<Void> send(Publisher<WebSocketMessage> messages) {
            return delegate.send(messages);
        }

        @Override
        public boolean isOpen() {
            return delegate.isOpen();
        }

        @Override
        public Mono<Void> close(CloseStatus status) {
            return delegate.close(status);
        }

        @Override
        public Mono<CloseStatus> closeStatus() {
            return delegate.closeStatus();
        }

        @Override
        public WebSocketMessage textMessage(String payload) {
            return delegate.textMessage(payload);
        }

        @Override
        public WebSocketMessage binaryMessage(Function<DataBufferFactory, DataBuffer> payloadFactory) {
            return delegate.binaryMessage(payloadFactory);
        }

        @Override
        public WebSocketMessage pingMessage(Function<DataBufferFactory, DataBuffer> payloadFactory) {
            return delegate.pingMessage(payloadFactory);
        }

        @Override
        public WebSocketMessage pongMessage(Function<DataBufferFactory, DataBuffer> payloadFactory) {
            return delegate.pongMessage(payloadFactory);
        }
    }
}
