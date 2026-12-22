package com.pitchlive.api.support;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** 테스트용 SSE 클라이언트. 줄 단위로 읽어 event/id/data를 SseEvent로 묶고, 주석 줄(:) 수를 센다. */
public class SseTestClient implements AutoCloseable {

    public record SseEvent(String name, String id, String data) {
    }

    private final BlockingQueue<SseEvent> events = new LinkedBlockingQueue<>();
    private final AtomicInteger comments = new AtomicInteger();
    private final AtomicInteger strayBlankLines = new AtomicInteger();
    private final HttpClient http = HttpClient.newHttpClient();
    private final int status;
    private volatile HttpResponse<java.io.InputStream> response;
    private final Thread reader;
    private final CountDownLatch closed = new CountDownLatch(1);

    public SseTestClient(String url) {
        try {
            var request = HttpRequest.newBuilder(URI.create(url)).header("Accept", "text/event-stream").GET().build();
            response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        status = response.statusCode();
        reader = Thread.ofVirtual().start(this::read);
    }

    public int status() {
        return status;
    }

    private void read() {
        try (var in = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            String name = null;
            String id = null;
            StringBuilder data = null;
            boolean pending = false; // 빈 줄로 끝나지 않은 줄(주석 포함)이 있는가
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isEmpty()) {
                    if (!pending) {
                        strayBlankLines.incrementAndGet();
                    }
                    if (data != null || name != null) {
                        events.add(new SseEvent(name, id, data == null ? "" : data.toString()));
                    }
                    name = null;
                    id = null;
                    data = null;
                    pending = false;
                    continue;
                }
                pending = true;
                if (line.startsWith(":")) {
                    comments.incrementAndGet();
                } else if (line.startsWith("event:")) {
                    name = line.substring(6).trim();
                } else if (line.startsWith("id:")) {
                    id = line.substring(3).trim();
                } else if (line.startsWith("data:")) {
                    var part = line.substring(5).stripLeading();
                    if (data == null) {
                        data = new StringBuilder(part);
                    } else {
                        data.append('\n').append(part);
                    }
                }
            }
        } catch (Exception ignored) {
            // 연결 종료
        } finally {
            closed.countDown();
        }
    }

    /** 이벤트 종결 빈 줄 외에 남는 빈 줄 수. 0이어야 정상이다. */
    public int strayBlankLines() {
        return strayBlankLines.get();
    }

    /** 다음 이벤트를 기다린다. 시간 안에 없으면 null. */
    public SseEvent next(Duration timeout) {
        try {
            return events.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /** 서버가 스트림을 끝낼 때까지 기다린다. 시간 안에 끝나면 true. */
    public boolean awaitClosed(Duration timeout) {
        try {
            return closed.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public int commentCount() {
        return comments.get();
    }

    @Override
    public void close() {
        try {
            response.body().close();
        } catch (Exception ignored) {
            // 이미 닫힘
        }
        reader.interrupt();
        http.close();
    }
}
