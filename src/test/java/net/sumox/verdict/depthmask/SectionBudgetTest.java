package net.sumox.verdict.depthmask;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SectionBudgetTest {
    @Test
    void allPlayersShareTheLimitOfATick() {
        SectionBudget budget = new SectionBudget();

        assertEquals(8, budget.take(8, 10, 0));
        assertEquals(2, budget.take(8, 10, 1));
        assertEquals(0, budget.take(8, 10, 2));
        assertEquals(8, budget.take(8, 10, 50_000_000));
        budget.force(20);
        assertEquals(0, budget.take(1, 10, 50_000_001));
    }
}
