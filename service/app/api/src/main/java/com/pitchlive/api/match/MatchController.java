package com.pitchlive.api.match;

import com.pitchlive.api.read.MatchRepository;
import com.pitchlive.api.sse.SseHub;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.http.HttpStatus;

@RestController
public class MatchController {

    private final MatchQueryService query;

    private final MatchRepository matches;
    private final SseHub hub;

    public MatchController(MatchQueryService query, MatchRepository matches, SseHub hub) {
        this.query = query;
        this.matches = matches;
        this.hub = hub;
    }

    /** 한국 날짜 하나의 경기. date를 생략하면 처음 열 날짜를 고른다. */
    @GetMapping("/matches")
    public MatchDay day(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        // 범위를 벗어난 연도는 날짜 계산이나 DB에서 오류가 난다
        if (date != null && (date.getYear() < 1 || date.getYear() > 9999)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return query.day(date);
    }

    @GetMapping("/matches/{id:\\d+}")
    public ResponseEntity<MatchDetail> detail(@PathVariable int id) {
        return query.detail(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping(value = "/matches/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter listStream() {
        return hub.subscribeList();
    }

    @GetMapping(value = "/matches/{id:\\d+}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter matchStream(@PathVariable int id) {
        requireMatch(id);
        return hub.subscribeMatch(id);
    }

    /**
     * HEAD는 구독하지 않고 응답만 한다. 따로 두지 않으면 Spring이 GET 쪽으로 보내는데,
     * 본문을 보내지 않아 송신이 실패하지 않으므로 떠난 클라이언트의 연결과 스레드가 영원히 남는다.
     */
    @RequestMapping(value = "/matches/stream", method = RequestMethod.HEAD)
    public ResponseEntity<Void> listStreamHead() {
        return streamHeaders();
    }

    @RequestMapping(value = "/matches/{id:\\d+}/stream", method = RequestMethod.HEAD)
    public ResponseEntity<Void> matchStreamHead(@PathVariable int id) {
        requireMatch(id);
        return streamHeaders();
    }

    private static ResponseEntity<Void> streamHeaders() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_EVENT_STREAM).build();
    }

    private void requireMatch(int id) {
        if (matches.findById(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
