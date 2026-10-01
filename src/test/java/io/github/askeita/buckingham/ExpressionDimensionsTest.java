package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ExpressionDimensionsTest {
    @Test void kineticEnergy() {
        ExpressionResult r = Analyzer.dimensionsOf("m*v^2/2", Map.of("m", "kg", "v", "m/s"));
        assertEquals("ok", r.status());
        assertEquals("[M][L]^2[T]^-2", r.dimensions());
        assertEquals("kg*m^2/s^2", r.siUnits());
        assertFalse(r.isDimensionless());
        assertNull(r.warnings());
    }

    @Test void dimensionlessResult() {
        ExpressionResult r = Analyzer.dimensionsOf("rho*v*L/mu", Map.of("rho", "kg/m^3", "v", "m/s", "L", "m", "mu", "Pa*s"));
        assertTrue(r.isDimensionless());
        assertEquals("1", r.siUnits());
        assertEquals("[1]", r.dimensions());
    }

    @Test void rootsAndCalculus() {
        assertEquals("s", Analyzer.dimensionsOf("sqrt(L/g)", Map.of("L", "m", "g", "m/s^2")).siUnits());
        assertEquals("m/s^2", Analyzer.dimensionsOf("\\frac{d^2x}{dt^2}", Map.of("x", "m", "t", "s")).siUnits());
        assertEquals("kg*m^2/s^2", Analyzer.dimensionsOf("integral(F, x)", Map.of("F", "N", "x", "m")).siUnits());
    }

    @Test void constantsAreFilledInWithAWarning() {
        ExpressionResult r = Analyzer.dimensionsOf("h_planck*f", Map.of("f", "Hz"));
        assertEquals("kg*m^2/s^2", r.siUnits());
        assertTrue(r.warnings().stream().anyMatch(w -> w.contains("h_planck")));
    }

    @Test void problemsAreReportedWithTheirCategory() {
        assertEquals("SYNTAX", Analyzer.dimensionsOf("", Map.of()).status());
        assertEquals("SYNTAX", Analyzer.dimensionsOf("a = b", Map.of("a", "m", "b", "m")).status());
        assertEquals("SYNTAX", Analyzer.dimensionsOf("a +", Map.of("a", "m")).status());
        assertEquals("UNKNOWN_VARIABLE", Analyzer.dimensionsOf("a*b", Map.of("a", "m")).status());
        assertEquals("UNKNOWN_UNIT", Analyzer.dimensionsOf("a", Map.of("a", "zorkmids")).status());
        assertEquals("INVALID_OPERATION", Analyzer.dimensionsOf("sin(m)", Map.of("m", "kg")).status());
        assertEquals("DIMENSION_MISMATCH", Analyzer.dimensionsOf("a + t", Map.of("a", "m", "t", "s")).status());
    }

    @Test void unusedVariablesAreMentionedAsPartOfTheExpression() {
        ExpressionResult r = Analyzer.dimensionsOf("a", Map.of("a", "m", "b", "s"));
        assertTrue(r.warnings().contains("Variable 'b' is declared but not used in the expression."));
    }

    @Test void hugeExponentsDoNotCrash() {
        ExpressionResult r = Analyzer.dimensionsOf("((((x^99)^99)^99)^99)^99", Map.of("x", "m"));
        assertNotNull(r.status());
    }
}
