package com.sahilkumar.krikbuzz.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.sahilkumar.krikbuzz.ball.dto.BallEvent;
import com.sahilkumar.krikbuzz.cricket.DeliveryOutcome;
import com.sahilkumar.krikbuzz.cricket.WicketType;
import com.sahilkumar.krikbuzz.leaderboard.LeaderboardEntry;
import com.sahilkumar.krikbuzz.leaderboard.LeaderboardService;
import com.sahilkumar.krikbuzz.prediction.service.SettlementService;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;

class PredictionIT extends IntegrationTest {

    private static final DeliveryOutcome DOT = DeliveryOutcome.runs(0);

    @Autowired SettlementService settlements;
    @Autowired LeaderboardService leaderboard;
    @Autowired StringRedisTemplate redis;

    /** Each test starts with one ball of over 1 bowled, so over 2 is open. */
    @BeforeEach
    void freshMatch() {
        finishMatch();
        bowl(DOT);
    }

    private int predict(Fan fan, int innings, int over, String bucket) {
        return call(HttpMethod.POST, "/api/matches/demo/predictions", fan.token(),
                Map.of("innings", innings, "over", over, "bucket", bucket)).getStatusCode().value();
    }

    private void awaitSettled(Fan fan) {
        Awaitility.await().atMost(Duration.ofSeconds(5)).until(() ->
                count("select count(*) from predictions where user_id = ? and status = 'PENDING'", fan.id()) == 0);
    }

    @Test
    void simultaneousSubmissionsStoreExactlyOne() throws Exception {
        Fan fan = fan();
        List<Integer> statuses = race(12, () -> predict(fan, 1, 2, "6-10"));
        assertThat(statuses).containsOnly(201, 409).containsOnlyOnce(201);
        assertThat(count("select count(*) from predictions where user_id = ?", fan.id())).isEqualTo(1);
    }

    @Test
    void aWideLocksTheOver() {
        Fan fan = fan();
        bowl(DOT, DOT, DOT, DOT, DOT);
        assertThat(predict(fan, 1, 2, "0-5")).isEqualTo(201);
        bowl(DeliveryOutcome.wide(0));
        assertThat(predict(fan(), 1, 2, "0-5")).isEqualTo(409);
        assertThat(predict(fan(), 1, 1, "0-5")).isEqualTo(409);
        assertThat(predict(fan(), 1, 3, "0-5")).isEqualTo(201);
        assertThat(predict(fan(), 1, 9, "0-5")).isEqualTo(400);
    }

    /** Predictions race the first ball of the over. None may be accepted after that ball was bowled. */
    @Test
    void noPredictionSlipsInAfterTheFirstBall() throws Exception {
        bowl(DOT, DOT, DOT, DOT, DOT);
        for (int over = 2; over <= 8; over++) {
            int target = over;
            List<Fan> fans = List.of(fan(), fan(), fan(), fan(), fan(), fan());
            List<Callable<Integer>> tasks = new java.util.ArrayList<>(fans.stream()
                    .<Callable<Integer>>map(f -> () -> predict(f, 1, target, "0-5")).toList());
            tasks.add(3, () -> (int) bowl(DOT).seq());
            race(tasks);
            // Both timestamps are taken while holding the match lock, so their order is the commit order.
            assertThat(count("""
                    select count(*) from predictions p join matches m on m.id = p.match_id
                    join innings i on i.cycle_id = p.cycle_id and i.innings_number = p.innings_number
                    join balls b on b.innings_id = i.id and b.over_number = p.over_number and b.delivery_number = 1
                    where p.cycle_id = m.current_cycle and p.over_number = ? and p.created_at > b.created_at""", target)).isZero();
            bowl(DOT, DOT, DOT, DOT, DOT);
        }
    }

    @Test
    void settlementScoresEveryBucketOnceAndUpdatesTheLeaderboard() {
        Fan exact = fan();
        Fan near = fan();
        Fan wrong = fan();
        predict(exact, 1, 2, "11+");
        predict(near, 1, 2, "6-10");
        predict(wrong, 1, 2, "0-5");
        // Over 2 goes for 12 including a wide, which counts towards the over.
        bowl(DOT, DOT, DOT, DOT, DOT, DeliveryOutcome.wide(0), DeliveryOutcome.runs(6), DeliveryOutcome.runs(4),
                DeliveryOutcome.runs(1), DOT, DOT, DOT);
        awaitSettled(wrong);
        assertThat(leaderboard.standing(MATCH, exact.id()).orElseThrow().points()).isEqualTo(10);
        assertThat(leaderboard.standing(MATCH, near.id()).orElseThrow().points()).isEqualTo(3);
        assertThat(leaderboard.standing(MATCH, wrong.id()).orElseThrow().points()).isZero();
        assertThat(count("select actual_runs from predictions where user_id = ?", exact.id())).isEqualTo(12);

        // Force the same over through settlement again, as a crashed or duplicated worker would.
        jdbc.sql("update over_results set status = 'PENDING' where over_number = 2").update();
        while (settlements.settleNext().isPresent()) {
            // drain
        }
        assertThat(leaderboard.standing(MATCH, exact.id()).orElseThrow().points()).isEqualTo(10);
        assertThat(leaderboard.standing(MATCH, exact.id()).orElseThrow().totalPredictions()).isEqualTo(1);
    }

    @Test
    void redisAndPostgresRankIdenticallyAndTheCacheRebuilds() {
        for (int i = 0; i < 4; i++) {
            predict(fan(), 1, 2, i % 2 == 0 ? "0-5" : "6-10"); // creates ties
        }
        Fan last = fan();
        predict(last, 1, 2, "0-5");
        bowl(DOT, DOT, DOT, DOT, DOT, DOT, DOT, DOT, DOT, DOT, DOT);
        awaitSettled(last);
        leaderboard.refreshCache(MATCH);
        // Read more pages than the pool size to catch leaked JDBC result streams.
        List<LeaderboardEntry> expected = leaderboard.topFromDatabase(MATCH, 50);
        for (int i = 0; i < 20; i++) {
            assertThat(leaderboard.top(MATCH)).isEqualTo(expected);
        }
        redis.delete("leaderboard:demo");
        assertThat(leaderboard.top(MATCH)).isEqualTo(leaderboard.topFromDatabase(MATCH, 50));
        assertThat(redis.hasKey("leaderboard:demo")).isTrue();
        long rank = leaderboard.standing(MATCH, last.id()).orElseThrow().rank();
        assertThat(leaderboard.topFromDatabase(MATCH, 1000)).anyMatch(e -> e.userId().equals(last.id().toString()) && e.rank() == rank);
    }

    @Test
    void anInningsEndingMidOverVoidsThatOverAndTheNext() {
        bowl(DOT, DOT, DOT, DOT, DOT);
        Fan during = fan();
        predict(during, 1, 2, "0-5");
        bowl(DOT);
        Fan after = fan();
        predict(after, 1, 3, "0-5");
        // One wicket from the end of the innings, one ball into over 2.
        jdbc.sql("update innings set wickets = 9 where id = (select max(id) from innings)").update();
        BallEvent end = bowl(DeliveryOutcome.wicket(WicketType.BOWLED));
        assertThat(end.inningsCompleted()).isTrue();
        awaitSettled(during);
        awaitSettled(after);
        for (Fan fan : List.of(during, after)) {
            assertThat(count("select count(*) from predictions where user_id = ? and status = 'VOID'", fan.id())).isEqualTo(1);
            assertThat(leaderboard.standing(MATCH, fan.id())).isEmpty();
        }
        assertThat(end.prediction().innings()).isEqualTo(2);
        assertThat(predict(after, 2, 1, "0-5")).isEqualTo(201);
    }
}
