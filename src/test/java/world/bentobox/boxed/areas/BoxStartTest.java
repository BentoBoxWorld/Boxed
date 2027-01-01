package world.bentobox.boxed.areas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Tests where a box starts in its land.
 */
class BoxStartTest {

    @Test
    void testTextRoundTrip() {
        BoxStart start = new BoxStart(-12, 71, 40);
        assertEquals("-12,71,40", start.text());
        assertEquals(start, BoxStart.parse(" -12, 71 ,40"));
        assertTrue(start.isOffset());
        assertEquals(40, start.offset());
    }

    @Test
    void testTheMiddleIsNotAnOffset() {
        assertFalse(new BoxStart(0, 64, 0).isOffset());
        assertEquals(0, new BoxStart(0, 64, 0).offset());
    }

    @Test
    void testBadText() {
        assertNull(BoxStart.parse(null));
        assertNull(BoxStart.parse("1,2"));
        assertNull(BoxStart.parse("a,b,c"));
    }
}
