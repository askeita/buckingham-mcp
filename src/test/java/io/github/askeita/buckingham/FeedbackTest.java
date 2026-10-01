package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FeedbackTest {
    private static ValidationResult check(String equation, String... kv) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return Analyzer.validate(equation, m);
    }

    private static boolean suggests(ValidationResult r, String text) {
        return r.suggestions() != null && r.suggestions().stream().anyMatch(s -> s.contains(text));
    }

    // ---- quantity names

    @Test void quantitiesAreNamedInFeedback() {
        ValidationResult r = check("F = m*v", "F", "N", "m", "kg", "v", "m/s");
        assertTrue(r.feedback().contains("force"));
        assertTrue(r.feedback().contains("momentum"));
        assertTrue(check("E = m*c^2", "E", "J", "m", "kg", "c", "m/s").feedback().contains("energy"));
    }

    @Test void expressionResultNamesTheQuantity() {
        ExpressionResult r = Analyzer.dimensionsOf("F/A", Map.of("F", "N", "A", "m^2"));
        assertEquals("pressure, stress or energy density", r.quantity());
        assertEquals("velocity", Analyzer.dimensionsOf("L/t", Map.of("L", "m", "t", "s")).quantity());
        assertNull(Analyzer.dimensionsOf("L*t^3", Map.of("L", "m", "t", "s")).quantity());
        assertEquals("length", Analyzer.dimensionsOf("a", Map.of("a", "m")).quantity());
        assertEquals("dimensionless", Analyzer.dimensionsOf("a/b", Map.of("a", "m", "b", "m")).quantity());
        assertNull(Analyzer.dimensionsOf("sin(m)", Map.of("m", "kg")).quantity());
    }

    @Test void everyNamedDimensionIsReachable() {
        assertEquals("dimensionless", Quantities.name(Dimension.NONE));
        assertEquals("length", Quantities.name(Dimension.base(1)));
        assertNull(Quantities.name(Dimension.base(1).pow(new Rational(7, 2))));
    }

    @Test void describeCombinesBracketSiAndName() {
        assertEquals("[L][T]^-1 (m/s, velocity)", Analyzer.parseUnit("v", "m/s").dim().describe());
        assertEquals("[1] (1)", Analyzer.parseUnit("x", "1").dim().describe());
        assertEquals("[L][T] (m*s)", Analyzer.parseUnit("x", "m*s").dim().describe());
    }

    // ---- suggestions

    @Test void wrongExponentIsLocated() {
        ValidationResult r = check("d = 1/2*g*t^3", "d", "m", "g", "m/s^2", "t", "s");
        assertFalse(r.isBalanced());
        assertTrue(suggests(r, "change t^3 to t^2"), String.valueOf(r.suggestions()));
        assertTrue(r.feedback().contains("suggestions"));
        assertTrue(suggests(check("P = F*v^2", "P", "W", "F", "N", "v", "m/s"), "change v^2 to v"));
    }

    @Test void missingPowerOfABareVariableIsLocated() {
        assertTrue(suggests(check("E = m*c", "E", "J", "m", "kg", "c", "m/s"), "change c to c^2"));
        assertTrue(suggests(check("F = m*a*t", "F", "N", "m", "kg", "a", "m/s^2", "t", "s"), "drop the factor t"));
        assertTrue(suggests(check("v = x*t", "v", "m/s", "x", "m", "t", "s"), "t to t^(-1)"));
    }

    @Test void exponentsInsideRootsAndQuotients() {
        assertTrue(suggests(check("T = 2*pi*sqrt(L*g)", "T", "s", "L", "m", "g", "m/s^2"), "change g to g^(-1)"));
        assertTrue(suggests(check("v = sqrt(2*g*h*t)", "v", "m/s", "g", "m/s^2", "h", "m", "t", "s"), "drop the factor t"));
        assertTrue(suggests(check("a = v^2/t", "a", "m/s^2", "v", "m/s", "t", "s"), "change v^2 to v"));
    }

    @Test void aMissingVariableIsProposed() {
        ValidationResult r = check("F = m", "F", "N", "m", "kg", "a", "m/s^2");
        assertFalse(r.isBalanced());
        assertTrue(suggests(r, "Multiply the right side by a"), String.valueOf(r.suggestions()));
        assertTrue(suggests(check("a = v", "a", "m/s^2", "v", "m/s", "t", "s"), "Divide the right side by t"));
    }

    @Test void unusedVariablesAreNotProposedWhenAlreadyInTheFormula() {
        ValidationResult r = check("E = m*c", "E", "J", "m", "kg", "c", "m/s");
        assertFalse(suggests(r, "Multiply the right side by c"));
    }

    @Test void aBareVariableSideIsNeverRewritten() {
        ValidationResult r = check("T = 2*pi*sqrt(g/L)", "T", "s", "L", "m", "g", "m/s^2");
        assertFalse(r.isBalanced());
        assertTrue(r.suggestions() == null || r.suggestions().stream().noneMatch(s -> s.contains("left side")), String.valueOf(r.suggestions()));
    }

    @Test void suggestionsAppearOnlyOnMismatch() {
        assertNull(check("E = m*c^2", "E", "J", "m", "kg", "c", "m/s").suggestions());
        assertNull(check("a = b + c", "a", "m", "b", "m", "c", "s").suggestions());
    }

    @Test void everySuggestedExponentFixReallyBalances() {
        record Case(String bad, String fixed, String[] vars) {}
        List<Case> cases = List.of(
                new Case("d = 1/2*g*t^3", "d = 1/2*g*t^2", new String[]{"d", "m", "g", "m/s^2", "t", "s"}),
                new Case("E = m*c", "E = m*c^2", new String[]{"E", "J", "m", "kg", "c", "m/s"}),
                new Case("F = m*a*t", "F = m*a", new String[]{"F", "N", "m", "kg", "a", "m/s^2", "t", "s"}),
                new Case("P = F*v^2", "P = F*v", new String[]{"P", "W", "F", "N", "v", "m/s"}));
        for (Case c : cases) {
            assertFalse(check(c.bad(), c.vars()).isBalanced(), c.bad());
            assertTrue(check(c.fixed(), c.vars()).isBalanced(), c.fixed());
        }
    }

    @Test void sumMismatchExplainsTheRatio() {
        ValidationResult r = check("x = v*t + a*t", "x", "m", "v", "m/s", "a", "m/s^2", "t", "s");
        assertEquals("DIMENSION_MISMATCH", r.status());
        assertTrue(r.feedback().contains("divided by the second has dimensions [T]"), r.feedback());
    }

    @Test void suggestionsSurviveFuzzing() {
        java.util.Random rnd = new java.util.Random(11);
        String[] atoms = {"a", "b", "c", "t", "2", "0", "a^2", "b^3", "t^(1/2)", "sqrt(a*b)", "(a*b)^2", "a/b", "-c", "t^-1", "t^0"};
        Map<String, String> vars = Map.of("a", "m", "b", "kg", "c", "m/s", "t", "s");
        for (int i = 0; i < 3000; i++) {
            StringBuilder lhs = new StringBuilder(atoms[rnd.nextInt(atoms.length)]), rhs = new StringBuilder(atoms[rnd.nextInt(atoms.length)]);
            for (int k = rnd.nextInt(4); k > 0; k--) lhs.append(rnd.nextBoolean() ? "*" : "/").append(atoms[rnd.nextInt(atoms.length)]);
            for (int k = rnd.nextInt(4); k > 0; k--) rhs.append(rnd.nextBoolean() ? "*" : "/").append(atoms[rnd.nextInt(atoms.length)]);
            ValidationResult r = Analyzer.validate(lhs + " = " + rhs, vars);
            assertNotNull(r.status(), lhs + " = " + rhs);
            if (r.suggestions() != null) assertFalse(r.isBalanced(), lhs + " = " + rhs);
        }
    }
}
