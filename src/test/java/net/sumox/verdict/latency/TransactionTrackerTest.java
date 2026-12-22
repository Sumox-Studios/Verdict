package net.sumox.verdict.latency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TransactionTrackerTest {
    private final TransactionTracker transactions = new TransactionTracker();

    @Test
    void measuresTheRoundTrip() {
        int id = transactions.send(100);

        assertTrue(transactions.receive(id, 350));
        assertEquals(250, transactions.roundTripNanos());
        assertEquals(0, transactions.outstanding());
    }

    @Test
    void ignoresPingsOfOtherPlugins() {
        transactions.send(0);

        assertFalse(transactions.receive(1, 10));
        assertFalse(transactions.receive(-1, 10));
        assertEquals(1, transactions.outstanding());
        assertEquals(0, transactions.unexpected());
    }

    @Test
    void ignoresRepeatedAndMadeUpAnswers() {
        int id = transactions.send(0);
        transactions.receive(id, 10);

        assertFalse(transactions.receive(id, 20));
        assertFalse(transactions.receive(id + 1, 20));
        assertEquals(0, transactions.outstanding());
        assertEquals(2, transactions.unexpected());
    }

    @Test
    void skippedAnswerCountsAsHandled() {
        transactions.send(0);
        int second = transactions.send(5);

        assertTrue(transactions.receive(second, 10));
        assertEquals(0, transactions.outstanding());
        assertEquals(1, transactions.unexpected());
    }

    @Test
    void knowsWhatTheClientHasHandled() {
        int before = transactions.send(0);
        long sentAfter = transactions.lastSent();
        int after = transactions.send(1);

        assertFalse(transactions.mayHaveArrived(sentAfter));
        transactions.receive(before, 2);
        assertTrue(transactions.mayHaveArrived(sentAfter));
        assertFalse(transactions.hasArrived(sentAfter));
        transactions.receive(after, 3);
        assertTrue(transactions.hasArrived(sentAfter));
    }

    @Test
    void worksAfterTheIdStartsOver() {
        for (int i = 0; i < 200_000; i++) {
            assertTrue(transactions.receive(transactions.send(i), i + 7));
        }

        assertEquals(7, transactions.roundTripNanos());
        assertEquals(0, transactions.unexpected());
    }

    @Test
    void timesOutWithoutAnswers() {
        assertFalse(transactions.isTimedOut(Long.MAX_VALUE));
        transactions.send(0);

        assertFalse(transactions.isTimedOut(TransactionTracker.TIMEOUT_NANOS));
        assertTrue(transactions.isTimedOut(TransactionTracker.TIMEOUT_NANOS + 1));
    }

    @Test
    void timesOutWhenTooManyAreOpen() {
        while (!transactions.isFull()) {
            assertFalse(transactions.isTimedOut(0));
            transactions.send(0);
        }

        assertTrue(transactions.isTimedOut(0));
    }
}
