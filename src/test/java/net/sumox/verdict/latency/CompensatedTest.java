package net.sumox.verdict.latency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CompensatedTest {
    private final TransactionTracker transactions = new TransactionTracker();
    private final Compensated<String> value = new Compensated<>(transactions, "old");

    private List<String> possible() {
        List<String> values = new ArrayList<>();
        value.forEachPossible(values::add);
        return values;
    }

    @Test
    void changesOnlyOnceTheClientHasHandledIt() {
        int before = transactions.send(0);
        value.send("new");
        int after = transactions.send(0);

        assertEquals(List.of("old"), possible());
        assertTrue(value.isCertain());
        assertEquals("new", value.latest());

        transactions.receive(before, 1);
        value.settle();
        assertEquals(List.of("old", "new"), possible());
        assertFalse(value.isCertain());
        assertEquals("old", value.get());

        transactions.receive(after, 2);
        value.settle();
        assertEquals(List.of("new"), possible());
        assertEquals(0, value.pendingCount());
    }

    @Test
    void clientChangeDoesNotDropAnOpenServerChange() {
        value.send("server");
        value.setNow("client");
        assertEquals("client", value.get());

        transactions.receive(transactions.send(0), 1);
        value.settle();
        assertEquals("server", value.get());
    }

    @Test
    void settleAllUsesTheNewestValue() {
        value.send("a");
        value.send("b");
        value.settleAll();

        assertEquals("b", value.get());
        assertTrue(value.isCertain());
    }
}
