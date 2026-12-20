package com.pitchlive.api.match;

import com.pitchlive.api.read.MatchRepository;
import com.pitchlive.api.sse.SseHub;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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

    @GetMapping("/matches")
    public MatchList list() {
        return query.list();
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
        if (matches.findById(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return hub.subscribeMatch(id);
    }
}
