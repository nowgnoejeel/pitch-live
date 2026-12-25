package com.pitchlive.api.player;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class PlayerController {

    private static final int MAX_LEADERS = 20;

    private final PlayerService players;

    public PlayerController(PlayerService players) {
        this.players = players;
    }

    @GetMapping("/players/{id:\\d+}")
    public ResponseEntity<PlayerPage> player(@PathVariable int id) {
        return ResponseEntity.of(players.page(id));
    }

    @GetMapping("/players/leaders")
    public Leaders leaders(@RequestParam(defaultValue = "5") int limit) {
        if (limit < 1 || limit > MAX_LEADERS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return players.leaders(limit);
    }

    @GetMapping("/players/search")
    public List<PlayerHit> search(@RequestParam String q) {
        return players.search(q).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
    }
}
