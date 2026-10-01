package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BatchTest {
    private static final Map<String, String> SHARED = Map.of("d", "m", "g", "m/s^2", "t", "s", "v", "m/s");

    @Test void checksEveryStepOfADerivation() {
        Batch.Result r = Batch.validate(List.of(
                Map.of("equation", "v = g*t"),
                Map.of("equation", "d = v*t/2"),
                Map.of("equation", "d = g*t^3/2")), SHARED);
        assertEquals("ok", r.status());
        assertEquals(3, r.count());
        assertEquals(2, r.balancedCount());
        assertFalse(r.allBalanced());
        assertEquals(2, r.firstFailure());
        assertTrue(r.results().get(0).result().isBalanced());
        assertFalse(r.results().get(2).result().isBalanced());
        assertEquals("d = g*t^3/2", r.results().get(2).equation());
        assertTrue(r.feedback().contains("equation 2"));
    }

    @Test void allBalanced() {
        Batch.Result r = Batch.validate(List.of(Map.of("equation", "d = g*t^2/2")), SHARED);
        assertTrue(r.allBalanced());
        assertNull(r.firstFailure());
        assertTrue(r.feedback().startsWith("All 1"));
    }

    @Test void itemVariablesOverrideSharedOnes() {
        Batch.Result r = Batch.validate(List.of(Map.of("equation", "x = g*t^2", "variables", Map.of("x", "m"))), SHARED);
        assertTrue(r.results().get(0).result().isBalanced());
        Batch.Result clash = Batch.validate(List.of(Map.of("equation", "v = g*t", "variables", Map.of("v", "kg"))), SHARED);
        assertFalse(clash.results().get(0).result().isBalanced());
    }

    @Test void oneBrokenItemDoesNotStopTheOthers() {
        List<Object> items = new ArrayList<>();
        items.add(Map.of("equation", "v = g*t"));
        items.add(5);
        items.add(Map.of("equation", 7));
        items.add(Map.of("equation", "v = g*t", "variables", "m"));
        items.add(Map.of("equation", "v = g*t", "variables", Map.of("v", 1)));
        items.add(Map.of("equation", "v = zz*t"));
        items.add(Map.of("equation", "(((("));
        items.add(Map.of("equation", "v = g*t"));
        Batch.Result r = Batch.validate(items, SHARED);
        assertEquals(8, r.count());
        assertEquals(2, r.balancedCount());
        assertEquals(1, r.firstFailure());
        assertEquals("SYNTAX", r.results().get(1).result().status());
        assertEquals("UNKNOWN_VARIABLE", r.results().get(5).result().status());
        assertNull(r.results().get(1).equation());
    }

    @Test void deeplyNestedEquationIsContained() {
        String deep = "(".repeat(1000) + "d" + ")".repeat(1000);
        Batch.Result r = Batch.validate(List.of(Map.of("equation", "d = " + deep)), SHARED);
        assertEquals("SYNTAX", r.results().get(0).result().status());
    }

    @Test void rejectsMalformedLists() {
        assertThrows(IllegalArgumentException.class, () -> Batch.validate(null, SHARED));
        assertThrows(IllegalArgumentException.class, () -> Batch.validate(List.of(), SHARED));
        List<Object> tooMany = new ArrayList<>();
        for (int i = 0; i <= Batch.MAX_EQUATIONS; i++) tooMany.add(Map.of("equation", "d = d"));
        assertThrows(IllegalArgumentException.class, () -> Batch.validate(tooMany, SHARED));
        List<Object> max = new ArrayList<>();
        for (int i = 0; i < Batch.MAX_EQUATIONS; i++) max.add(Map.of("equation", "d = d"));
        assertEquals(Batch.MAX_EQUATIONS, Batch.validate(max, SHARED).count());
    }
}
