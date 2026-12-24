package com.pitchlive.api.player;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PlayerController {

    private final PlayerService players;

    public PlayerController(PlayerService players) {
        this.players = players;
    }

    @GetMapping("/players/{id:\\d+}")
    public ResponseEntity<PlayerPage> player(@PathVariable int id) {
        return ResponseEntity.of(players.page(id));
    }
}
