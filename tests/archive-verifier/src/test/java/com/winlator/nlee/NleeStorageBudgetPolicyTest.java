package com.winlator.nlee;

import org.junit.Test;
import java.io.IOException;
import static org.junit.Assert.*;

public class NleeStorageBudgetPolicyTest {
    @Test public void acceptsExactAvailableSpaceIncludingReserve() throws Exception {
        NleeStorageBudgetPolicy.requireAvailable(1024, 768, 256);
    }

    @Test public void rejectsWhenReserveWouldBeConsumed() throws Exception {
        try {
            NleeStorageBudgetPolicy.requireAvailable(1024, 769, 256);
            fail("expected insufficient storage");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("Insufficient"));
        }
    }

    @Test public void rejectsNegativeStorageValues() throws Exception {
        try {
            NleeStorageBudgetPolicy.requireAvailable(-1, 0, 0);
            fail("expected invalid storage");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("Insufficient"));
        }
    }

    @Test public void acceptsExpansionAtExactLimit() throws Exception {
        assertEquals(1024, NleeStorageBudgetPolicy.addExpandedBytes(768, 256, 1024));
    }

    @Test public void rejectsExpansionBeyondLimitWithoutOverflow() throws Exception {
        try {
            NleeStorageBudgetPolicy.addExpandedBytes(Long.MAX_VALUE - 4, 8, Long.MAX_VALUE);
            fail("expected expansion limit");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("expansion limit"));
        }
    }

    @Test public void rejectsNegativeExpansionValues() throws Exception {
        try {
            NleeStorageBudgetPolicy.addExpandedBytes(0, -1, 100);
            fail("expected invalid expansion");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("expansion limit"));
        }
    }
}
