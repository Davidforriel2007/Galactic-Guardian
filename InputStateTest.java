import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link InputState}: opposing-key cancellation, independent
 * press/release, N rising-edge skip queuing, repeated-held suppression,
 * consumeSkip clearing, and clear() resetting all state. No Swing involved.
 */
class InputStateTest {

    private InputState input;

    @BeforeEach
    void setUp() {
        input = new InputState();
    }

    @Test
    void singleDirectionsReportExpectedAxis() {
        input.setRight(true);
        assertEquals(1, input.horizontal());

        input.setRight(false);
        input.setLeft(true);
        assertEquals(-1, input.horizontal());

        input.setLeft(false);
        input.setUp(true);
        assertEquals(-1, input.vertical());

        input.setUp(false);
        input.setDown(true);
        assertEquals(1, input.vertical());
    }

    @Test
    void opposingKeysCancel() {
        input.setLeft(true);
        input.setRight(true);
        assertEquals(0, input.horizontal(), "left+right must cancel");

        input.setUp(true);
        input.setDown(true);
        assertEquals(0, input.vertical(), "up+down must cancel");
    }

    @Test
    void releaseStopsMovementIndependently() {
        input.setLeft(true);
        input.setRight(true);
        assertEquals(0, input.horizontal());

        // Releasing one side of an opposing pair should expose the other.
        input.setRight(false);
        assertEquals(-1, input.horizontal(), "release is independent of press");

        input.setLeft(false);
        assertEquals(0, input.horizontal());
    }

    @Test
    void nRisingEdgeQueuesExactlyOneSkipWhileHeld() {
        input.setSkipHeld(true);   // press -> queue one
        input.setSkipHeld(true);   // held repeat -> no extra
        input.setSkipHeld(true);   // held repeat -> no extra

        assertTrue(input.consumeSkip(), "first press must queue a skip");
        assertFalse(input.consumeSkip(), "repeated held presses must not queue another");
    }

    @Test
    void repressAfterReleaseQueuesAgain() {
        input.setSkipHeld(true);
        assertTrue(input.consumeSkip());

        input.setSkipHeld(false); // release clears held but not pending
        input.setSkipHeld(true);  // re-press queues a fresh skip
        assertTrue(input.consumeSkip(), "re-press after release must queue again");
        assertFalse(input.consumeSkip());
    }

    @Test
    void releaseDoesNotClearPendingSkip() {
        input.setSkipHeld(true);   // queue
        input.setSkipHeld(false);  // release keeps pending
        assertTrue(input.consumeSkip(), "pending must survive release");
    }

    @Test
    void clearResetsAllState() {
        input.setLeft(true);
        input.setDown(true);
        input.setSkipHeld(true);

        input.clear();

        assertEquals(0, input.horizontal());
        assertEquals(0, input.vertical());
        assertFalse(input.consumeSkip(), "clear must drop any pending skip");

        // After clear, holding N again is treated as a fresh rising edge.
        input.setSkipHeld(true);
        assertTrue(input.consumeSkip());
    }
}
