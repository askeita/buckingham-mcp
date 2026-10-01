package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;

class AnalyzerTest {
    private static ValidationResult v(String eq, String... kv) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return Analyzer.validate(eq, m);
    }

    @Test void massEnergy() {
        ValidationResult r = v("E = m * c^2", "E", "J", "m", "kg", "c", "m/s");
        assertTrue(r.isBalanced());
        assertEquals("kg*m^2/s^2", r.leftSideReduced());
        assertEquals("kg*m^2/s^2", r.rightSideReduced());
    }

    @Test void fallingObjectCorrectAndHallucinated() {
        assertTrue(v("d = 1/2 * g * t^2", "d", "m", "g", "m/s^2", "t", "s").isBalanced());
        ValidationResult bad = v("d = 1/2*g*t^3", "d", "m", "g", "m/s^2", "t", "s");
        assertFalse(bad.isBalanced());
        assertEquals("m", bad.leftSideReduced());
        assertEquals("m*s", bad.rightSideReduced());
        assertEquals("[L]", bad.leftSideDimensions());
        assertEquals("[L][T]", bad.rightSideDimensions());
        assertTrue(bad.feedback().contains("[T]"));
    }

    @Test void addingUnlikeUnitsFails() {
        ValidationResult r = v("x = a + b", "x", "m", "a", "m", "b", "s");
        assertFalse(r.isBalanced());
        assertEquals("DIMENSION_MISMATCH", r.status());
    }

    @Test void trigNeedsDimensionless() {
        ValidationResult r = v("y = sin(m)", "y", "1", "m", "kg");
        assertEquals("INVALID_OPERATION", r.status());
        assertTrue(r.feedback().contains("Arguments to trigonometric functions must be dimensionless or angles"));
        assertTrue(v("y = sin(w*t)", "y", "1", "w", "rad/s", "t", "s").isBalanced());
        assertTrue(v("y = sin(theta)", "y", "1", "theta", "rad").isBalanced());
    }

    @Test void anglesAndSteradiansCollapse() {
        assertTrue(v("L = r * theta * F", "L", "J", "r", "m", "theta", "rad", "F", "N").isBalanced());
        assertTrue(v("I = P / Omega", "I", "W/sr", "P", "W", "Omega", "sr").isBalanced());
    }

    @Test void sqrtAndFractionalExponents() {
        assertTrue(v("T = 2*pi*sqrt(L/g)", "T", "s", "L", "m", "g", "m/s^2").isBalanced());
        assertTrue(v("v = x^(1/2)", "v", "m^(1/2)", "x", "m").isBalanced());
        assertEquals("INVALID_OPERATION", v("y = x^n", "y", "m", "x", "m", "n", "1").status());
        assertTrue(v("y = 2^n", "y", "1", "n", "1").isBalanced());
    }

    @Test void prefixesAndDerivedUnits() {
        assertTrue(v("P = F / A", "P", "kPa", "F", "kN", "A", "m^2").isBalanced());
        assertTrue(v("F = m*a", "F", "N", "m", "g", "a", "mm/s^2").isBalanced());
        assertTrue(v("t = x", "t", "min", "x", "s").isBalanced());
        assertTrue(v("R = V / I", "R", "ohm", "V", "V", "I", "mA").isBalanced());
    }

    @Test void errors() {
        assertEquals("UNKNOWN_VARIABLE", v("a = b").status());
        assertEquals("UNKNOWN_UNIT", v("a = b", "a", "zorkmids", "b", "m").status());
        assertEquals("SYNTAX", v("a = = b").status());
        assertEquals("SYNTAX", v("a + b").status());
        assertEquals("SYNTAX", v("a = (b", "a", "m", "b", "m").status());
        assertEquals("SYNTAX", v("a = foo(b)", "a", "m", "b", "m").status());
    }

    @Test void warnsAboutUnusedVariables() {
        ValidationResult r = v("a = b", "a", "m", "b", "m", "z", "s");
        assertTrue(r.isBalanced());
        assertEquals(1, r.warnings().size());
    }

    @Test void dimensionlessFormatting() {
        ValidationResult r = v("a = b", "a", "1", "b", "m/m");
        assertEquals("1", r.leftSideReduced());
        assertEquals("kg/(m*s^2)", Units.resolve("Pa").dim().toSiString());
    }

    @Test void unaryMinusAndPrecedence() {
        assertTrue(v("y = -x^2 + 2*x*z", "y", "m^2", "x", "m", "z", "m").isBalanced());
    }

    @Test void broaderUnitCoverage() {
        for (String u : new String[]{"eV", "GeV", "kWh", "erg"}) assertEquals("kg*m^2/s^2", Units.resolve(u).dim().toSiString(), u);
        for (String u : new String[]{"L", "mL", "cc", "gal"}) assertEquals("m^3", Units.resolve(u).dim().toSiString(), u);
        for (String u : new String[]{"bar", "mbar", "mmHg", "atm", "psi", "kPa"}) assertEquals("kg/(m*s^2)", Units.resolve(u).dim().toSiString(), u);
        for (String u : new String[]{"h", "min", "yr", "hours", "ms"}) assertEquals("s", Units.resolve(u).dim().toSiString(), u);
        assertEquals("m", Units.resolve("kilometers").dim().toSiString());
        assertEquals("K", Units.resolve("°C").dim().toSiString());
        assertNull(Units.resolve("mft"));
        assertNull(Units.resolve("kpsi"));
    }

    @Test void moreUnits() {
        assertEquals("kg*m^2/s^2", Units.resolve("Ry").dim().toSiString());
        assertEquals("m", Units.resolve("a0").dim().toSiString());
        assertEquals("1", Units.resolve("kbit").dim().toSiString());
        assertEquals("1/s", Units.resolve("Mbps").dim().toSiString());
        assertEquals("1", Units.resolve("MB").dim().toSiString());
    }

    @Test void undeclaredConstantsAreFilledInWithWarning() {
        ValidationResult r = Analyzer.validate("E = m * c_0^2", Map.of("E", "J", "m", "kg"));
        assertTrue(r.isBalanced());
        assertNotNull(r.warnings());
        assertFalse(Analyzer.validate("E = m * c^2", Map.of("E", "J", "m", "kg")).isBalanced());
    }

    @Test void declaredVariableOverridesConstant() {
        assertFalse(Analyzer.validate("E = m * c_0", Map.of("E", "J", "m", "kg", "c_0", "m/s")).isBalanced());
    }

    @Test void zeroIsCompatibleWithAnyDimension() {
        assertTrue(v("F - m*a = 0", "F", "N", "m", "kg", "a", "m/s^2").isBalanced());
        assertTrue(v("0 = F - m*a", "F", "N", "m", "kg", "a", "m/s^2").isBalanced());
        assertTrue(v("x = max(a, 0)", "x", "m", "a", "m").isBalanced());
        assertTrue(v("x = a + 0", "x", "m", "a", "m").isBalanced());
        assertFalse(v("F - m*a = 0", "F", "N", "m", "kg", "a", "m/s").isBalanced());
        assertEquals("DIMENSION_MISMATCH", v("x = a + 1", "x", "m", "a", "m").status());
        assertFalse(v("x = 1", "x", "m").isBalanced());
    }

    @Test void unitSymbolsInsideEquationGetAHint() {
        ValidationResult r = v("E = 5 J", "E", "J");
        assertEquals("UNKNOWN_VARIABLE", r.status());
        assertTrue(r.feedback().contains("look(s) like unit symbols"));
    }
}
