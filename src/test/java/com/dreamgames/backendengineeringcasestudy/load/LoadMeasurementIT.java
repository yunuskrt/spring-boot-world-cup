package com.dreamgames.backendengineeringcasestudy.load;

import static org.assertj.core.api.Assertions.assertThat;

import com.dreamgames.backendengineeringcasestudy.DatabaseCleaner;
import com.dreamgames.backendengineeringcasestudy.TestcontainersConfiguration;
import com.dreamgames.backendengineeringcasestudy.support.BatchInsert;
import com.dreamgames.backendengineeringcasestudy.support.SettableClock;
import com.dreamgames.backendengineeringcasestudy.support.SettableClockConfiguration;
import com.dreamgames.backendengineeringcasestudy.user.Country;
import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

// opt-in: ./mvnw verify -Pload; one table per scenario and client count
@Tag("load")
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, SettableClockConfiguration.class, DatabaseCleaner.class})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LoadMeasurementIT {

    private static final Logger LOGGER = LoggerFactory.getLogger(LoadMeasurementIT.class);

    // -Dload.clients=1,50 reruns with other client counts
    private static final int[] CLIENTS = Arrays.stream(
                    System.getProperty("load.clients", "50,200").split(","))
            .mapToInt(count -> Integer.parseInt(count.trim()))
            .toArray();
    private static final Duration WARM_UP = Duration.ofSeconds(2);
    private static final Duration MEASURED = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
    private static final long READ_TARGET_MILLIS = 100;
    private static final long WRITE_TARGET_MILLIS = 250;

    private static final Instant DURING_PLAY = Instant.parse("2026-12-12T10:20:00Z");
    private static final Instant NEXT_DAY = Instant.parse("2026-12-13T00:00:05Z");
    private static final long TODAY = 1;
    private static final int GROUP_SIZE = 5;
    private static final int SHARDS = 16;
    private static final int PLAYING_GROUPS = 400;
    private static final int SETTLED_GROUPS = 6_000;
    private static final int ENTRANTS = 60_000;
    private static final int BACKLOG_GROUPS = 2_000;

    @LocalServerPort
    private int port;

    @Autowired
    private SettableClock clock;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private HikariDataSource dataSource;

    @Autowired
    private Environment environment;

    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(REQUEST_TIMEOUT)
            .build();
    private final List<String> errors = new ArrayList<>();
    private final List<String> misses = new ArrayList<>();

    private record Call(String op, String method, String path, int expected) {}

    private interface Workload {
        // the calls one client makes next, in order; empty when nothing is left
        List<Call> next(ThreadLocalRandom random);
    }

    private static final class Latencies {
        private final List<Long> nanos = new ArrayList<>();
        private int errors;
    }

    @BeforeAll
    void describeTheSetup() {
        LOGGER.info(
                "Load setup: {} cores, {} MB heap, Hikari pool {}, Tomcat threads {}",
                Runtime.getRuntime().availableProcessors(),
                Runtime.getRuntime().maxMemory() / (1024 * 1024),
                dataSource.getMaximumPoolSize(),
                environment.getProperty("server.tomcat.threads.max", "200 (default)"));
    }

    @AfterAll
    void summarize() {
        LOGGER.info("Missed targets: {}", misses.isEmpty() ? "none" : misses);
    }

    @Test
    @Order(1)
    void levelUpsInStartedGroups() throws Exception {
        for (int clients : CLIENTS) {
            seedPlayingDay();
            int users = PLAYING_GROUPS * GROUP_SIZE;
            measure("1. Level-ups in started groups", clients, random -> List.of(levelUp(1 + random.nextInt(users))));
        }
    }

    @Test
    @Order(2)
    void entriesSpreadOverFiveCountries() throws Exception {
        for (int clients : CLIENTS) {
            seedEntrants(id -> Country.values()[id % Country.values().length], false);
            measure("2. Entries over five countries", clients, entrants(ENTRANTS));
        }
    }

    @Test
    @Order(3)
    void entriesWithOneCountryFarAhead() throws Exception {
        for (int clients : CLIENTS) {
            seedEntrants(id -> Country.TURKEY, true);
            measure("3. Entries, Turkey far ahead", clients, entrants(ENTRANTS));
        }
    }

    @Test
    @Order(4)
    void readsMixedWithLevelUps() throws Exception {
        for (int clients : CLIENTS) {
            seedPlayingDay();
            int users = PLAYING_GROUPS * GROUP_SIZE;
            measure("4. Reads mixed with level-ups", clients, random -> {
                int userId = 1 + random.nextInt(users);
                return List.of(
                        switch (random.nextInt(4)) {
                            case 0 -> levelUp(userId);
                            case 1 ->
                                new Call(
                                        "group leaderboard",
                                        "GET",
                                        "/api/v1/groups/" + (1 + random.nextInt(PLAYING_GROUPS)) + "/leaderboard",
                                        200);
                            case 2 ->
                                new Call(
                                        "country leaderboard",
                                        "GET",
                                        "/api/v1/tournaments/" + TODAY + "/country-leaderboard",
                                        200);
                            default ->
                                new Call(
                                        "rank",
                                        "GET",
                                        "/api/v1/users/" + userId + "/tournaments/" + TODAY + "/rank",
                                        200);
                        });
            });
        }
    }

    @Test
    @Order(5)
    void claimsAndNextDayEntries() throws Exception {
        for (int clients : CLIENTS) {
            seedSettledDay();
            AtomicInteger nextUser = new AtomicInteger();
            int users = SETTLED_GROUPS * GROUP_SIZE;
            measure("5. Claims, then next-day entries", clients, random -> {
                int userId = nextUser.incrementAndGet();
                return userId > users
                        ? List.of()
                        : List.of(
                                new Call("claim", "POST", "/api/v1/users/" + userId + "/reward-claims", 200),
                                entry(userId));
            });
        }
    }

    private void measure(String scenario, int clients, Workload workload) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(clients);
        long start = System.nanoTime();
        long measuredFrom = start + WARM_UP.toNanos();
        long end = measuredFrom + MEASURED.toNanos();
        try {
            List<Future<Map<String, Latencies>>> futures = new ArrayList<>();
            for (int i = 0; i < clients; i++) {
                futures.add(executor.submit(client(workload, measuredFrom, end)));
            }
            Map<String, Latencies> merged = new TreeMap<>();
            for (Future<Map<String, Latencies>> future : futures) {
                future.get(WARM_UP.plus(MEASURED).plus(REQUEST_TIMEOUT).toSeconds(), TimeUnit.SECONDS)
                        .forEach((op, latencies) -> {
                            Latencies all = merged.computeIfAbsent(op, key -> new Latencies());
                            all.nanos.addAll(latencies.nanos);
                            all.errors += latencies.errors;
                        });
            }
            double measuredNanos = Math.min(System.nanoTime(), end) - measuredFrom;
            report(scenario, clients, merged, measuredNanos / TimeUnit.SECONDS.toNanos(1));
        } finally {
            executor.shutdownNow();
        }
        assertThat(errors).as("requests that failed").isEmpty();
    }

    private Callable<Map<String, Latencies>> client(Workload workload, long measuredFrom, long end) {
        return () -> {
            Map<String, Latencies> byOp = new HashMap<>();
            ThreadLocalRandom random = ThreadLocalRandom.current();
            while (System.nanoTime() < end) {
                List<Call> calls = workload.next(random);
                if (calls.isEmpty()) {
                    break;
                }
                for (Call call : calls) {
                    long sent = System.nanoTime();
                    boolean ok = send(call);
                    if (sent >= measuredFrom && sent < end) {
                        Latencies latencies = byOp.computeIfAbsent(call.op(), key -> new Latencies());
                        latencies.nanos.add(System.nanoTime() - sent);
                        latencies.errors += ok ? 0 : 1;
                    }
                }
            }
            return byOp;
        };
    }

    private boolean send(Call call) throws InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + call.path()))
                .timeout(REQUEST_TIMEOUT)
                .method(call.method(), HttpRequest.BodyPublishers.noBody())
                .build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != call.expected()) {
                LOGGER.warn(
                        "{} {} answered {}: {}", call.method(), call.path(), response.statusCode(), response.body());
                return false;
            }
            return true;
        } catch (IOException ex) {
            LOGGER.warn("{} {} failed: {}", call.method(), call.path(), ex.toString());
            return false;
        }
    }

    private void report(String scenario, int clients, Map<String, Latencies> byOp, double seconds) {
        StringBuilder table = new StringBuilder();
        table.append(String.format("%n%s, %d clients, %.1f s measured%n", scenario, clients, seconds));
        table.append("| Operation | Requests | Errors | Per second | p50 ms | p95 ms | p99 ms | Target |\n");
        table.append("| --- | --- | --- | --- | --- | --- | --- | --- |\n");
        byOp.forEach((op, latencies) -> {
            List<Long> sorted = new ArrayList<>(latencies.nanos);
            sorted.sort(null);
            boolean read = op.endsWith("leaderboard") || op.equals("rank");
            long target = read ? READ_TARGET_MILLIS : WRITE_TARGET_MILLIS;
            double p95 = millis(sorted, 95);
            String verdict = latencies.errors > 0 ? "errors" : p95 < target ? "met" : "missed";
            String where = scenario + " / " + op + " at " + clients + " clients";
            if (latencies.errors > 0) {
                errors.add(where);
            } else if (!verdict.equals("met")) {
                misses.add(where);
            }
            table.append(String.format(
                    "| %s | %d | %d | %.0f | %.1f | %.1f | %.1f | %s (p95 < %d ms) |%n",
                    op,
                    sorted.size(),
                    latencies.errors,
                    sorted.size() / seconds,
                    millis(sorted, 50),
                    p95,
                    millis(sorted, 99),
                    verdict,
                    target));
        });
        LOGGER.info("{}", table);
    }

    // nearest-rank percentile
    private static double millis(List<Long> sorted, int percentile) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int rank = (int) Math.ceil(percentile / 100.0 * sorted.size());
        return sorted.get(Math.max(0, rank - 1)) / 1_000_000.0;
    }

    private static Call levelUp(int userId) {
        return new Call("level-up", "POST", "/api/v1/users/" + userId + "/level-ups", 200);
    }

    private static Call entry(int userId) {
        return new Call("entry", "POST", "/api/v1/users/" + userId + "/tournament-entries", 201);
    }

    private static Workload entrants(int count) {
        AtomicInteger nextUser = new AtomicInteger();
        return random -> {
            int userId = nextUser.incrementAndGet();
            return userId > count ? List.of() : List.of(entry(userId));
        };
    }

    // today, 10:20: every group started, every member at score 0
    private void seedPlayingDay() {
        clock.set(DURING_PLAY);
        databaseCleaner.clean();
        insertTournament(TODAY, "2026-12-12");
        insertStartedGroups(TODAY, PLAYING_GROUPS, userId -> 0);
    }

    // the next day, 00:00:05: yesterday's results are final and unclaimed
    private void seedSettledDay() {
        clock.set(NEXT_DAY);
        databaseCleaner.clean();
        insertTournament(TODAY, "2026-12-12");
        insertStartedGroups(TODAY, SETTLED_GROUPS, userId -> userId % 7);
    }

    // with a backlog: a day's leftover of open groups holding only a Turk
    private void seedEntrants(IntFunction<Country> countryOf, boolean withTurkishBacklog) {
        clock.set(DURING_PLAY);
        databaseCleaner.clean();
        insertTournament(TODAY, "2026-12-12");
        insertUsers(1, ENTRANTS, countryOf);
        if (!withTurkishBacklog) {
            return;
        }
        int firstUser = ENTRANTS + 1;
        insertUsers(firstUser, BACKLOG_GROUPS, id -> Country.TURKEY);
        BatchInsert.insert(
                jdbcTemplate,
                "tournament_groups (id, tournament_id, member_count, started_at)",
                BACKLOG_GROUPS,
                i -> "(" + (i + 1) + ", " + TODAY + ", 1, NULL)");
        BatchInsert.insert(
                jdbcTemplate,
                "participations (tournament_id, group_id, user_id, country, score)",
                BACKLOG_GROUPS,
                i -> "(" + TODAY + ", " + (i + 1) + ", " + (firstUser + i) + ", 'TURKEY', 0)");
    }

    private void insertTournament(long id, String date) {
        jdbcTemplate.update(
                "INSERT INTO tournaments (id, tournament_date, starts_at, ends_at) VALUES (?, ?, ?, ?)",
                id,
                date,
                date + " 00:00:00",
                date + " 20:00:00");
    }

    private void insertUsers(int firstId, int count, IntFunction<Country> countryOf) {
        BatchInsert.insert(jdbcTemplate, "users (id, username, level, coins, country)", count, i -> {
            int id = firstId + i;
            return "(" + id + ", 'load_" + id + "', 20, 5000, '" + countryOf.apply(id) + "')";
        });
    }

    private void insertStartedGroups(long tournamentId, int groups, IntUnaryOperator scoreOf) {
        int users = groups * GROUP_SIZE;
        insertUsers(1, users, id -> Country.values()[(id - 1) % GROUP_SIZE]);
        BatchInsert.insert(
                jdbcTemplate,
                "tournament_groups (id, tournament_id, member_count, started_at)",
                groups,
                i -> "(" + (i + 1) + ", " + tournamentId + ", 5, '2026-12-12 09:00:00')");
        BatchInsert.insert(
                jdbcTemplate,
                "participations (tournament_id, group_id, user_id, country, score, last_scored_at)",
                users,
                i -> {
                    int userId = i + 1;
                    int score = scoreOf.applyAsInt(userId);
                    return "(" + tournamentId + ", " + (i / GROUP_SIZE + 1) + ", " + userId + ", '"
                            + Country.values()[i % GROUP_SIZE] + "', " + score + ", "
                            + (score > 0 ? "'2026-12-12 10:00:00'" : "NULL") + ")";
                });
        BatchInsert.insert(
                jdbcTemplate,
                "country_scores (tournament_id, country, shard, score)",
                Country.values().length * SHARDS,
                i -> "(" + tournamentId + ", '" + Country.values()[i / SHARDS] + "', " + i % SHARDS + ", 0)");
    }
}
