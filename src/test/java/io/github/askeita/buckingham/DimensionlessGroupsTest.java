package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DimensionlessGroupsTest {
    private static Map<String, String> vars(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    private static List<String> expressions(DimensionlessGroups.Result r) {
        return r.groups().stream().map(DimensionlessGroups.Group::expression).toList();
    }

    /** Every reported group must really be dimensionless: check it against the equation analyser. */
    private static void assertDimensionless(Map<String, String> variables, DimensionlessGroups.Result r) {
        for (DimensionlessGroups.Group g : r.groups()) {
            ValidationResult v = Analyzer.validate(g.expression() + " = 1", variables);
            assertTrue(v.isBalanced(), g.expression() + " -> " + v.feedback());
        }
    }

    @Test void reynoldsAndEulerNumbers() {
        Map<String, String> v = vars("rho", "kg/m^3", "v", "m/s", "L", "m", "mu", "Pa*s", "F", "N");
        DimensionlessGroups.Result r = DimensionlessGroups.find(v, null, "F");
        assertEquals("ok", r.status());
        assertEquals(5, r.numberOfVariables());
        assertEquals(3, r.rank());
        assertEquals(2, r.numberOfGroups());
        assertEquals(List.of("rho", "v", "L"), r.repeatingVariables());
        assertEquals(List.of("mu/(rho*v*L)", "F/(rho*v^2*L^2)"), expressions(r));
        assertDimensionless(v, r);
    }

    @Test void pendulumPeriod() {
        Map<String, String> v = vars("T", "s", "L", "m", "g", "m/s^2");
        DimensionlessGroups.Result r = DimensionlessGroups.find(v, null, null);
        assertEquals(1, r.numberOfGroups());
        assertEquals("T^2*g/L", r.groups().get(0).expression());
        assertEquals(Map.of("T", "2", "g", "1", "L", "-1"), r.groups().get(0).exponents());
        assertDimensionless(v, r);
    }

    @Test void explicitRepeatingVariablesCanGiveFractionalExponents() {
        Map<String, String> v = vars("T", "s", "L", "m", "g", "m/s^2");
        DimensionlessGroups.Result r = DimensionlessGroups.find(v, List.of("L", "g"), null);
        assertEquals("T*g^(1/2)/L^(1/2)", r.groups().get(0).expression());
        assertEquals("1/2", r.groups().get(0).exponents().get("g"));
        assertDimensionless(v, r);
    }

    @Test void dimensionlessVariablesAreTheirOwnGroups() {
        DimensionlessGroups.Result r = DimensionlessGroups.find(vars("x", "m", "theta", "rad", "n", "1"), null, null);
        assertEquals(List.of("theta", "n"), expressions(r));
        assertNotNull(r.warnings());
    }

    @Test void independentVariablesHaveNoGroup() {
        DimensionlessGroups.Result r = DimensionlessGroups.find(vars("m", "kg", "L", "m", "t", "s"), null, null);
        assertEquals("ok", r.status());
        assertEquals(0, r.numberOfGroups());
        assertTrue(r.feedback().contains("No dimensionless group"));
    }

    @Test void allSevenBaseDimensions() {
        Map<String, String> v = vars("m", "kg", "L", "m", "t", "s", "I", "A", "T", "K", "n", "mol", "Iv", "cd", "E", "J", "q", "C");
        DimensionlessGroups.Result r = DimensionlessGroups.find(v, null, null);
        assertEquals("ok", r.status());
        assertEquals(r.numberOfVariables() - r.rank(), r.numberOfGroups());
        assertDimensionless(v, r);
    }

    @Test void greekNamesAreCanonicalised() {
        DimensionlessGroups.Result r = DimensionlessGroups.find(vars("ρ", "kg/m^3", "v", "m/s", "L", "m", "\\mu", "Pa*s"), null, null);
        assertEquals("mu/(rho*v*L)", r.groups().get(0).expression());
    }

    @Test void invalidRequests() {
        Map<String, String> v = vars("T", "s", "L", "m", "g", "m/s^2");
        assertEquals("SYNTAX", DimensionlessGroups.find(Map.of(), null, null).status());
        assertEquals("UNKNOWN_UNIT", DimensionlessGroups.find(vars("x", "zorkmids"), null, null).status());
        assertEquals("UNKNOWN_VARIABLE", DimensionlessGroups.find(v, List.of("L", "zz"), null).status());
        assertEquals("UNKNOWN_VARIABLE", DimensionlessGroups.find(v, null, "zz").status());
        assertEquals("SYNTAX", DimensionlessGroups.find(v, List.of("L", "L"), null).status());
        assertEquals("INVALID_OPERATION", DimensionlessGroups.find(v, List.of("L"), null).status());
        assertEquals("INVALID_OPERATION", DimensionlessGroups.find(vars("a", "m", "b", "m", "t", "s"), List.of("a", "b"), null).status());
        assertEquals("INVALID_OPERATION", DimensionlessGroups.find(v, List.of("L", "g"), "g").status());
        // the dependent variable is the only one with the dimension of time
        assertEquals("INVALID_OPERATION", DimensionlessGroups.find(vars("T", "s", "L", "m"), null, "T").status());
    }

    @Test void tooManyVariables() {
        Map<String, String> v = new LinkedHashMap<>();
        for (int i = 0; i <= DimensionlessGroups.MAX_VARIABLES; i++) v.put("x" + i, "m");
        assertEquals("SYNTAX", DimensionlessGroups.find(v, null, null).status());
    }

    @Test void largeProblemsStayFast() {
        Map<String, String> v = new LinkedHashMap<>();
        String[] units = {"kg", "m", "s", "A", "K", "mol", "cd", "N", "J", "Pa", "W", "m/s", "kg/m^3", "Pa*s", "m^2/s", "N/m", "J/(kg*K)", "W/(m*K)"};
        for (int i = 0; i < 40; i++) v.put("x" + i, units[i % units.length]);
        long start = System.nanoTime();
        DimensionlessGroups.Result r = DimensionlessGroups.find(v, null, null);
        assertEquals("ok", r.status());
        assertTrue((System.nanoTime() - start) / 1_000_000 < 5000);
        assertDimensionless(v, r);
    }
}
