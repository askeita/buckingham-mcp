package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ScaleTest {
    private static List<String> scaleWarnings(ValidationResult r) {
        return r.warnings() == null ? List.of() : r.warnings().stream().filter(w -> w.startsWith("Unit scale:")).toList();
    }

    private static ValidationResult check(String equation, String... vars) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < vars.length; i += 2) m.put(vars[i], vars[i + 1]);
        return Analyzer.validate(equation, m);
    }

    // ---- sizes of units

    private static double scale(String unit) {
        return Analyzer.parseUnit("x", unit).scale();
    }

    @Test void sizesOfCommonUnits() {
        assertEquals(1.0, scale("kg"), 0);
        assertEquals(1e-3, scale("g"), 1e-18);
        assertEquals(1.602176634e-19, scale("eV"), 1e-30);
        assertEquals(1e-3, scale("L"), 1e-18);
        assertEquals(1e5, scale("bar"), 1e-6);
        assertEquals(3600, scale("h"), 1e-9);
        assertEquals(133.322387415, scale("mmHg"), 1e-9);
        assertEquals(1e-3 * 1.602176634e-19, scale("meV"), 1e-30);
        assertEquals(1000.0 / 3600, scale("km/h"), 1e-12);
        assertEquals(0.3048, scale("ft"), 1e-12);
        assertEquals(Math.PI / 180, scale("deg"), 1e-15);
        assertEquals(1.0, scale("rad"), 0);
        assertEquals(1.0, scale("N*m"), 0);
        assertEquals(1e6, scale("MPa"), 1e-6);
    }

    @Test void onlyCoherentUnitsHaveSizeOne() {
        Set<String> coherent = Set.of("1", "A", "Bq", "C", "F", "Gy", "H", "Hz", "J", "K", "N", "Np", "Ohm", "Pa", "S", "Sv", "T", "V", "W", "Wb", "amp", "ampere", "baud", "becquerel",
                "bit", "bps", "candela", "cd", "coulomb", "degC", "farad", "gray", "henry", "hertz", "joule", "kat", "katal", "kelvin", "lm", "lumen", "lux", "lx", "m", "meter", "metre",
                "mho", "mol", "mole", "neper", "newton", "ohm", "pascal", "rad", "radian", "s", "sec", "second", "siemens", "sievert", "sr", "steradian", "tesla", "volt", "watt", "weber",
                "°C", "Ω");
        Set<String> unitSizeOne = new java.util.TreeSet<>();
        for (String name : Units.names()) {
            Unit u = Units.resolve(name);
            assertNotNull(u, name);
            assertTrue(Double.isNaN(u.scale()) || u.scale() > 0 && !Double.isInfinite(u.scale()), name);
            if (u.scale() == 1.0) unitSizeOne.add(name);
        }
        assertEquals(new java.util.TreeSet<>(coherent), unitSizeOne);
    }

    @Test void prefixesScaleCompoundUnits() {
        assertEquals(1e-6, scale("mm^2"), 1e-18);
        assertEquals(1e-9, scale("mm^3"), 1e-21);
        assertEquals(1e-3, scale("mg/mL*L/kg"), 1e-15);
    }

    @Test void ambiguousUnitsHaveUnknownSize() {
        assertTrue(Double.isNaN(scale("ton")));
        assertTrue(Double.isNaN(scale("dB")));
        assertTrue(Double.isNaN(scale("therm")));
    }

    // ---- scale warnings in equations

    @Test void coherentUnitsGiveNoWarning() {
        ValidationResult r = check("E = m*c^2", "E", "J", "m", "kg", "c", "m/s");
        assertTrue(r.isBalanced());
        assertTrue(scaleWarnings(r).isEmpty());
        assertNull(r.warnings());
    }

    @Test void addingKilometresAndMetresIsReported() {
        ValidationResult r = check("x = y + z", "x", "m", "y", "km", "z", "m");
        assertTrue(r.isBalanced());
        assertEquals(1, scaleWarnings(r).stream().filter(w -> w.contains("terms of a sum")).count());
        assertTrue(r.feedback().contains("unit-scale warnings"));
    }

    @Test void aMissingConversionFactorIsReported() {
        ValidationResult r = check("KE = 1/2*m*v^2", "KE", "kJ", "m", "kg", "v", "m/s");
        assertTrue(r.isBalanced());
        assertTrue(scaleWarnings(r).get(0).contains("1000 times larger"));
        assertTrue(scaleWarnings(check("v = d/t", "v", "m/s", "d", "km", "t", "h")).get(0).contains("3.6 times larger"));
        assertTrue(scaleWarnings(check("E = h*nu", "E", "eV", "h", "J*s", "nu", "Hz")).get(0).contains("times smaller"));
        assertFalse(scaleWarnings(check("p = rho*g*h", "p", "mmHg", "rho", "kg/m^3", "g", "m/s^2", "h", "m")).isEmpty());
    }

    @Test void anExplicitConversionFactorIsAccepted() {
        assertTrue(scaleWarnings(check("d_km = d_m/1000", "d_km", "km", "d_m", "m")).isEmpty());
        assertTrue(scaleWarnings(check("d_km = d_m*0.001", "d_km", "km", "d_m", "m")).isEmpty());
        assertTrue(scaleWarnings(check("t_h = t_s/3600", "t_h", "h", "t_s", "s")).isEmpty());
        assertTrue(scaleWarnings(check("E_eV = E_J/1.602176634e-19", "E_eV", "eV", "E_J", "J")).isEmpty());
        assertTrue(scaleWarnings(check("v_kmh = 3.6*v", "v_kmh", "km/h", "v", "m/s")).isEmpty());
    }

    @Test void aWrongConversionFactorIsStillReported() {
        assertFalse(scaleWarnings(check("d_km = d_m/100", "d_km", "km", "d_m", "m")).isEmpty());
    }

    @Test void sameUnitsOnBothSidesAreFine() {
        assertTrue(scaleWarnings(check("v = d/t", "v", "km/h", "d", "km", "t", "h")).isEmpty());
        assertEquals(1, scaleWarnings(check("F = m*a", "F", "kN", "m", "kg", "a", "m/s^2")).size());
        assertTrue(scaleWarnings(check("P = V*I", "P", "kW", "V", "kV", "I", "A")).isEmpty());
        assertTrue(scaleWarnings(check("x_mm = v_mm*t", "x_mm", "mm", "v_mm", "mm/s", "t", "s")).isEmpty());
    }

    @Test void degreesInsideTrigFunctionsAreReported() {
        ValidationResult r = check("y = sin(theta)", "y", "1", "theta", "deg");
        assertTrue(scaleWarnings(r).get(0).contains("sin()"));
        assertTrue(scaleWarnings(check("y = sin(theta)", "y", "1", "theta", "rad")).isEmpty());
        assertFalse(scaleWarnings(check("y = exp(-x)", "y", "1", "x", "percent")).isEmpty());
        assertFalse(scaleWarnings(check("y = exp(-t/tau)", "y", "1", "t", "ms", "tau", "s")).isEmpty());
        assertTrue(scaleWarnings(check("y = exp(-t/tau)", "y", "1", "t", "s", "tau", "s")).isEmpty());
    }

    @Test void angularUnitsAreConsistent() {
        assertTrue(scaleWarnings(check("omega = 2*pi*f", "omega", "rad/s", "f", "Hz")).isEmpty());
        assertFalse(scaleWarnings(check("omega = 2*pi*f", "omega", "rpm", "f", "Hz")).isEmpty());
        assertEquals(1, scaleWarnings(check("omega = 2*pi*f", "omega", "rad/s", "f", "rpm")).size());
    }

    @Test void scalesThroughPowersRootsAndCalculus() {
        assertTrue(scaleWarnings(check("A = L^2", "A", "km^2", "L", "km")).isEmpty());
        assertFalse(scaleWarnings(check("A = L^2", "A", "m^2", "L", "km")).isEmpty());
        assertTrue(scaleWarnings(check("T = 2*pi*sqrt(L/g)", "T", "s", "L", "m", "g", "m/s^2")).isEmpty());
        assertTrue(scaleWarnings(check("v = dx/dt", "v", "km/h", "x", "km", "t", "h")).isEmpty());
        assertFalse(scaleWarnings(check("v = dx/dt", "v", "m/s", "x", "km", "t", "h")).isEmpty());
        assertTrue(scaleWarnings(check("W = integral(F, x)", "W", "kJ", "F", "kN", "x", "m")).isEmpty());
        assertFalse(scaleWarnings(check("W = integral(F, x, 0, L)", "W", "J", "F", "N", "x", "m", "L", "km")).isEmpty());
    }

    @Test void differentScalesInMinMaxAreReportedOnce() {
        assertEquals(1, scaleWarnings(check("y = max(a, b)", "y", "m", "a", "km", "b", "m")).stream().filter(w -> w.contains("max")).count());
    }

    @Test void zeroAndUnknownSizesStaySilent() {
        assertTrue(scaleWarnings(check("F - m*a = 0", "F", "N", "m", "kg", "a", "m/s^2")).isEmpty());
        assertFalse(scaleWarnings(check("F - m*a = 0", "F", "kN", "m", "kg", "a", "m/s^2")).isEmpty());
        assertTrue(scaleWarnings(check("m_t = m_kg", "m_t", "ton", "m_kg", "kg")).isEmpty());
        assertTrue(scaleWarnings(check("y = x1 + x2*3", "y", "m", "x1", "m", "x2", "m")).isEmpty());
    }

    @Test void temperatureOffsetsAreDifferences() {
        ValidationResult r = check("T_c = T_k - T_0", "T_c", "degC", "T_k", "K", "T_0", "K");
        assertTrue(r.isBalanced());
        assertTrue(scaleWarnings(r).isEmpty());
        assertFalse(scaleWarnings(check("dT = T2 - T1", "dT", "degF", "T2", "K", "T1", "K")).isEmpty());
    }

    @Test void expressionToolAlsoWarns() {
        ExpressionResult r = Analyzer.dimensionsOf("a + b", Map.of("a", "m", "b", "km"));
        assertEquals("ok", r.status());
        assertTrue(r.warnings().stream().anyMatch(w -> w.startsWith("Unit scale:")));
    }

    // ---- conversion

    @Test void convertsWithFactors() {
        ConversionResult r = UnitConverter.convert(1, "h", "s");
        assertEquals("ok", r.status());
        assertEquals(3600, r.result());
        assertEquals(3600, r.factor());
        assertNull(r.offset());
        assertEquals("s", r.siUnits());
        assertEquals("[T]", r.dimensions());
        assertEquals(1000.0 / 3600, UnitConverter.convert(1, "km/h", "m/s").result(), 1e-9);
        assertEquals(101325.014435, UnitConverter.convert(760, "mmHg", "Pa").result(), 1e-6);
        assertEquals(1.602176634e-19, UnitConverter.convert(1, "eV", "J").result(), 1e-30);
        assertEquals(36, UnitConverter.convert(10, "kW*h", "MJ").result(), 1e-9);
        assertEquals(1000, UnitConverter.convert(1, "L", "mL").result(), 1e-9);
        assertEquals(1, UnitConverter.convert(1, "kg", "kg").result());
        assertEquals(0.001, UnitConverter.convert(1, "g", "kg").result(), 1e-15);
    }

    @Test void convertsTemperatureScales() {
        assertEquals(373.15, UnitConverter.convert(100, "degC", "K").result(), 1e-9);
        assertEquals(0, UnitConverter.convert(32, "degF", "degC").result());
        assertEquals(-40, UnitConverter.convert(-40, "degC", "degF").result(), 1e-9);
        assertEquals(-273.15, UnitConverter.convert(0, "K", "°C").result(), 1e-9);
        assertEquals(293150, UnitConverter.convert(20, "degC", "mK").result(), 1e-6);
        ConversionResult r = UnitConverter.convert(100, "degC", "K");
        assertEquals(1.0, r.factor());
        assertEquals(273.15, r.offset(), 1e-12);
        assertTrue(r.warnings().get(0).contains("temperature difference"));
        assertNull(UnitConverter.convert(10, "K", "mK").warnings());
    }

    @Test void conversionProblems() {
        assertEquals("DIMENSION_MISMATCH", UnitConverter.convert(1, "m", "s").status());
        assertEquals("INVALID_OPERATION", UnitConverter.convert(1, "ton", "kg").status());
        assertTrue(UnitConverter.convert(1, "ton", "kg").feedback().contains("'t'"));
        assertEquals("INVALID_OPERATION", UnitConverter.convert(1, "dB", "1").status());
        assertEquals("UNKNOWN_UNIT", UnitConverter.convert(1, "zorkmids", "m").status());
        assertEquals("UNKNOWN_UNIT", UnitConverter.convert(1, "m", "").status());
        assertEquals("SYNTAX", UnitConverter.convert(Double.NaN, "m", "km").status());
        assertEquals("SYNTAX", UnitConverter.convert(Double.POSITIVE_INFINITY, "m", "km").status());
        assertNotNull(UnitConverter.convert(1, "m^99999999999", "m").status());
    }

    @Test void randomUnitStringsNeverCrash() {
        java.util.Random rnd = new java.util.Random(7);
        String alphabet = "kgmsKA*/^()-+ .0123456789°%\\{}$_abcdegLhtpu";
        for (int n = 0; n < 3000; n++) {
            StringBuilder a = new StringBuilder(), b = new StringBuilder();
            for (int k = rnd.nextInt(12); k > 0; k--) a.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
            for (int k = rnd.nextInt(12); k > 0; k--) b.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
            assertNotNull(UnitConverter.convert(rnd.nextDouble() * 100, a.toString(), b.toString()).status(), a + " -> " + b);
            assertNotNull(Analyzer.validate("x = y", Map.of("x", a.toString(), "y", b.toString())).status(), a + " / " + b);
        }
    }

    @Test void aDanglingBackslashInAUnitIsASyntaxProblem() {
        assertEquals("UNKNOWN_UNIT", Analyzer.validate("x = y", Map.of("x", "m\\", "y", "m")).status());
        assertEquals("UNKNOWN_UNIT", UnitConverter.convert(1, "m\\", "m").status());
    }
}
