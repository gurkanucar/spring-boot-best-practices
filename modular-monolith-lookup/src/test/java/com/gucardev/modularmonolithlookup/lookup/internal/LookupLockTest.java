package com.gucardev.modularmonolithlookup.lookup.internal;

import static com.gucardev.modularmonolithlookup.lookup.internal.LookupServiceTest.attribute;
import static com.gucardev.modularmonolithlookup.lookup.internal.LookupServiceTest.code;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gucardev.modularmonolithlookup.shared.ApiException;
import com.gucardev.modularmonolithlookup.shared.CommonErrorCode;
import com.gucardev.modularmonolithlookup.shared.ErrorCode;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shared and exclusive row locks on the lookup row. PostgreSQL, because H2 has no shared row lock: its
 * Hibernate dialect turns PESSIMISTIC_READ into FOR UPDATE, so on H2 item writes would wait for each other.
 * Skipped when Docker is not available.
 */
@SpringBootTest(properties = "lookup.seed-demo-data=false")
@Testcontainers(disabledWithoutDocker = true)
class LookupLockTest {

    /** How long the first transaction stays open after its work, with the second one started. */
    private static final long HOLD_MILLIS = 800;

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    LookupService lookups;

    @Autowired
    LookupItemService items;

    @Autowired
    PlatformTransactionManager transactions;

    @Autowired
    JsonMapper json;

    String code;

    @BeforeEach
    void lookup() {
        code = code("c");
        lookups.create(new NewLookup(code, "Cities", null, List.of(attribute("plate", AttributeType.NUMBER, false))));
    }

    /** When the second action finished, relative to the first transaction's commit. */
    record Outcome(CompletableFuture<Void> second, long secondDoneAt, long firstCommittedAt) {

        boolean secondFinishedBeforeFirstCommitted() {
            return secondDoneAt < firstCommittedAt;
        }
    }

    /**
     * Runs {@code first} in a transaction that stays open for {@link #HOLD_MILLIS} after {@code second} started
     * in another thread; then commits, and waits for {@code second}.
     */
    private Outcome whileOpen(Runnable first, Runnable second) throws Exception {
        CountDownLatch firstDone = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        long[] times = new long[2];
        CompletableFuture<Void> a = CompletableFuture.runAsync(() -> {
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                first.run();
                firstDone.countDown();
                await(secondStarted);
                sleep(HOLD_MILLIS);
            });
            times[1] = System.nanoTime();
        });
        assertThat(firstDone.await(10, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Void> b = CompletableFuture.runAsync(() -> {
            secondStarted.countDown();
            try {
                second.run();
            } finally {
                times[0] = System.nanoTime();
            }
        });
        a.get(20, TimeUnit.SECONDS);
        try {
            b.get(20, TimeUnit.SECONDS);
        } catch (ExecutionException ignored) {
            // the caller inspects the outcome
        }
        return new Outcome(b, times[0], times[1]);
    }

    private NewItem item(String value) {
        return new NewItem(value, value, null, null, json.readTree("{\"plate\": 1}"));
    }

    private static void failsWith(Outcome outcome, ErrorCode code) {
        assertThatThrownBy(outcome.second()::join).cause().isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test
    void twoItemWritesRunSideBySide() throws Exception {
        Outcome outcome = whileOpen(() -> items.create(code, item("a")), () -> items.create(code, item("b")));

        assertThat(outcome.second()).isCompleted();
        assertThat(outcome.secondFinishedBeforeFirstCommitted()).isTrue();
    }

    @Test
    void aSchemaChangeWaitsForAnOpenItemWriteAndThenSeesTheItem() throws Exception {
        Outcome outcome = whileOpen(() -> items.create(code, item("a")),
                () -> lookups.update(code, new LookupUpdate("Cities", List.of(
                        attribute("plate", AttributeType.NUMBER, false),
                        attribute("region", AttributeType.TEXT, true)))));

        assertThat(outcome.secondFinishedBeforeFirstCommitted()).isFalse();
        failsWith(outcome, LookupErrorCode.SCHEMA_DOES_NOT_FIT);
    }

    @Test
    void anItemWriteWaitsForASchemaChangeAndThenUsesTheNewSchema() throws Exception {
        Outcome outcome = whileOpen(
                () -> lookups.update(code, new LookupUpdate("Cities", List.of(
                        attribute("plate", AttributeType.NUMBER, false),
                        attribute("region", AttributeType.TEXT, true)))),
                () -> items.create(code, item("a")));

        assertThat(outcome.secondFinishedBeforeFirstCommitted()).isFalse();
        failsWith(outcome, CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void deleteWaitsForANewChildLookupAndThenRefuses() throws Exception {
        Outcome outcome = whileOpen(() -> lookups.create(new NewLookup(code("k"), "Child", code, List.of())),
                () -> lookups.delete(code));

        assertThat(outcome.secondFinishedBeforeFirstCommitted()).isFalse();
        failsWith(outcome, LookupErrorCode.LOOKUP_IN_USE);
    }

    @Test
    void deleteWaitsForANewItemAndThenRefuses() throws Exception {
        Outcome outcome = whileOpen(() -> items.create(code, item("a")), () -> lookups.delete(code));

        assertThat(outcome.secondFinishedBeforeFirstCommitted()).isFalse();
        failsWith(outcome, LookupErrorCode.LOOKUP_NOT_EMPTY);
    }

    /** Both pass the "exists?" check; the unique constraint decides, and the loser gets 409, not 500. */
    @Test
    void aConcurrentDuplicateValueIs409() throws Exception {
        Outcome outcome = whileOpen(() -> items.create(code, item("a")), () -> items.create(code, item("a")));

        failsWith(outcome, LookupErrorCode.ITEM_VALUE_TAKEN);
    }

    /** (De)activation is an item write too: it waits for a schema change instead of failing it. */
    @Test
    void deactivationWaitsForASchemaChangeThatRewritesTheItem() throws Exception {
        items.create(code, item("a"));
        Outcome outcome = whileOpen(
                () -> lookups.update(code, new LookupUpdate("Cities", List.of(attribute("plate", AttributeType.TEXT, false)))),
                () -> items.deactivate(code, "a"));

        assertThat(outcome.second()).isCompleted();
        assertThat(outcome.secondFinishedBeforeFirstCommitted()).isFalse();
        assertThat(items.get(code, "a").active()).isFalse();
        assertThat(items.get(code, "a").attributes()).containsEntry("plate", "1");
    }

    /** Not a lock test: the search queries ({@code escape}, typed null parameters) on the real database too. */
    @Test
    void searchQueriesRunOnPostgreSQL() {
        items.create(code, new NewItem("a", "100% Cotton", null, null, json.readTree("{\"plate\": 1}")));
        items.create(code, new NewItem("b", "1000 Cotton", null, null, json.readTree("{\"plate\": 2}")));

        assertThat(items.list(code, null, null, null, 1, 20).getContent()).hasSize(2);
        assertThat(items.list(code, null, true, "0%", 1, 20).getContent()).extracting(ItemView::value)
                .containsExactly("a");
        assertThat(items.list(code, null, null, "b", 1, 20).getContent()).extracting(ItemView::value)
                .containsExactly("b");
        assertThat(lookups.list(null, 1, 20).getContent()).isNotEmpty();
        assertThat(lookups.list(code.toUpperCase(), 1, 20).getContent()).extracting(LookupView::code)
                .containsExactly(code);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
