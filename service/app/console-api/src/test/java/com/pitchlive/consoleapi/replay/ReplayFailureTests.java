package com.pitchlive.consoleapi.replay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

import com.pitchlive.consoleapi.catalog.MatchFiles;
import com.pitchlive.consoleapi.support.ConsoleApiIntegrationTest;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** 묶음 삽입이 실패한 재생은 FAILED와 이유를 보이고, 다른 재생은 끝까지 간다 (B-4). */
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReplayFailureTests extends ConsoleApiIntegrationTest {

    @MockitoSpyBean
    HudlTables tables;

    @Autowired
    ReplayService replays;

    @Autowired
    MatchFiles files;

    @Autowired
    MockMvcTester mvc;

    private ReplayView view(int matchId) {
        return replays.list().stream().filter(r -> r.matchId() == matchId).findFirst().orElseThrow();
    }

    private int batchCount(int matchId) {
        return ReplaySchedule.plan(files.loadEvents(matchId), Instant.EPOCH, 60).size();
    }

    @Test
    void failedReplayStopsAloneAndReportsReason() {
        doThrow(new IllegalStateException("boom")).when(tables).emit(eq(3), anyList(), any());
        Instant kickoff = Instant.now().plusSeconds(1);
        replays.register(2, kickoff, 60);
        replays.register(3, kickoff, 60);

        await().atMost(Duration.ofSeconds(30)).until(() ->
                view(2).status() == ReplayStatus.FINISHED && view(3).status() == ReplayStatus.FAILED);
        assertThat(view(3).error()).isEqualTo("묶음 1/" + batchCount(3) + " 삽입 실패: boom");
        assertThat(view(3).insertedEvents()).isZero();
        assertThat(view(2).error()).isNull();
        assertThat(mvc.post().uri("/console/replays").contentType(MediaType.APPLICATION_JSON)
                .content("{\"matchId\": 3}")).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void overlappingRegistrationIsConflictWithReason() {
        // 재생 등록이 시즌 등록의 확인과 삽입 사이에 끼어든 상황
        replays.register(5, Instant.now().plusSeconds(3600), 1);
        doReturn(false).when(tables).seasonHasMatches(11, 27);

        assertThat(mvc.post().uri("/console/seasons").contentType(MediaType.APPLICATION_JSON)
                .content("{\"competitionId\": 11, \"seasonId\": 27, \"mode\": \"finished\"}"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().hasPathSatisfying("$.detail", v -> assertThat(v).asString().contains("reset.sh"));
    }

    private String failWith(RuntimeException e) {
        doThrow(e).when(tables).emit(eq(3), anyList(), any());
        replays.register(3, Instant.now().plusSeconds(1), 60);
        await().atMost(Duration.ofSeconds(30)).until(() -> view(3).status() == ReplayStatus.FAILED);
        return view(3).error();
    }

    @Test
    void reasonIsMostSpecificCauseFirstLine() {
        String error = failWith(new IllegalStateException("겉", new RuntimeException("속 첫 줄\n둘째 줄")));
        assertThat(error).isEqualTo("묶음 1/" + batchCount(3) + " 삽입 실패: 속 첫 줄");
    }

    @Test
    void reasonSkipsLeadingBlankLines() {
        String error = failWith(new IllegalStateException("\n  \n 실제 이유 \n다음 줄"));
        assertThat(error).isEqualTo("묶음 1/" + batchCount(3) + " 삽입 실패: 실제 이유");
    }

    @Test
    void reasonFallsBackToClassName() {
        String error = failWith(new NullPointerException());
        assertThat(error).isEqualTo("묶음 1/" + batchCount(3) + " 삽입 실패: NullPointerException");
    }
}
