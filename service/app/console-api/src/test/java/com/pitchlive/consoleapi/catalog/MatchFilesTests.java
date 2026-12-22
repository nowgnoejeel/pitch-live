package com.pitchlive.consoleapi.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.consoleapi.support.EventDirFixture;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

class MatchFilesTests {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void loadsEventsInOrderWithParsedFields(@TempDir Path dir) {
        EventDirFixture.write(dir, List.of(EventDirFixture.MATCH_1));
        MatchFiles files = new MatchFiles(new HudlProperties(dir.toString()), json);

        List<ReplayEvent> events = files.loadEvents(1);

        assertThat(events).hasSize(7);
        assertThat(events).extracting(ReplayEvent::period, ReplayEvent::index)
                .startsWith(org.assertj.core.groups.Tuple.tuple(1, 1), org.assertj.core.groups.Tuple.tuple(1, 2));
        ReplayEvent goal = events.get(2);
        assertThat(goal.name()).isEqualTo("shot");
        assertThat(goal.timestamp()).isEqualTo(Duration.ofSeconds(2));
        assertThat(goal.teamId()).isEqualTo(100);
        assertThat(goal.goalFor()).isEqualTo(100);
        assertThat(goal.outcome()).isEqualTo("goal");
        assertThat(goal.id()).isEqualTo(EventDirFixture.MATCH_1.events().get(2).get("id"));
        assertThat(goal.json()).contains("\"goal_for\":100").contains("\"match_id\":1");
        assertThat(events.get(1).goalFor()).isNull();
    }

    @Test
    void parsesFractionalTimestamp() {
        assertThat(MatchFiles.parseTimestamp("00:45:00.500")).isEqualTo(Duration.ofMinutes(45).plusMillis(500));
    }

    @Test
    void loadsLineupsJson(@TempDir Path dir) {
        EventDirFixture.write(dir, List.of(EventDirFixture.MATCH_1));
        MatchFiles files = new MatchFiles(new HudlProperties(dir.toString()), json);

        String lineups = files.loadLineupsJson(1);

        assertThat(lineups).startsWith("[").contains("\"player_id\":101").contains("\"player_id\":201");
    }
}
