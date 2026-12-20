package com.pitchlive.api.match;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MatchController {

    private final MatchQueryService query;

    public MatchController(MatchQueryService query) {
        this.query = query;
    }

    @GetMapping("/matches")
    public MatchList list() {
        return query.list();
    }

    @GetMapping("/matches/{id}")
    public ResponseEntity<MatchDetail> detail(@PathVariable int id) {
        return query.detail(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }
}
