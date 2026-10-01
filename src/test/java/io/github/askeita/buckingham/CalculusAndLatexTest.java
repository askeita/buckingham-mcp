package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class CalculusAndLatexTest {
    private static ValidationResult v(String eq, String... kv) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return Analyzer.validate(eq, m);
    }

    private static void balanced(String eq, String... kv) {
        ValidationResult r = v(eq, kv);
        assertTrue(r.isBalanced(), eq + " -> " + r.feedback());
    }

    private static void unbalanced(String eq, String status, String... kv) {
        ValidationResult r = v(eq, kv);
        assertFalse(r.isBalanced(), eq);
        assertEquals(status, r.status(), eq + " -> " + r.feedback());
    }

    @Test void derivativeFunction() {
        balanced("v = diff(x, t)", "v", "m/s", "x", "m", "t", "s");
        balanced("a = diff(x, t, 2)", "a", "m/s^2", "x", "m", "t", "s");
        balanced("F = -diff(U, x)", "F", "N", "U", "J", "x", "m");
        balanced("v = dot(x)", "v", "m/s", "x", "m");
        balanced("a = ddot(x)", "a", "m/s^2", "x", "m");
        assertFalse(v("v = diff(x, t, 2)", "v", "m/s", "x", "m", "t", "s").isBalanced());
        assertEquals("SYNTAX", v("v = diff(x)", "v", "m/s", "x", "m").status());
    }

    @Test void leibnizNotation() {
        balanced("a = dv/dt", "a", "m/s^2", "v", "m/s", "t", "s");
        balanced("a = d^2x/dt^2", "a", "m/s^2", "x", "m", "t", "s");
        balanced("a = d2x/dt2", "a", "m/s^2", "x", "m", "t", "s");
        balanced("a = d²x/dt²", "a", "m/s^2", "x", "m", "t", "s");
        balanced("F = m*dv/dt", "F", "N", "m", "kg", "v", "m/s", "t", "s");
        balanced("F = -∂U/∂x", "F", "N", "U", "J", "x", "m");
        balanced("q = d(m*v)/dt", "q", "N", "m", "kg", "v", "m/s", "t", "s");
        assertFalse(v("a = dv/dt^2", "a", "m/s^2", "v", "m/s", "t", "s").isBalanced());
        assertEquals("SYNTAX", v("a = d^2x/dt", "a", "m/s^2", "x", "m", "t", "s").status());
    }

    @Test void declaredDifferentialNamesWin() {
        balanced("a = dv/dt", "a", "1/s", "dv", "m", "dt", "m*s");
        ValidationResult r = v("a = dv/dt", "a", "1/s", "dv", "m", "dt", "m*s");
        assertNull(r.warnings() == null ? null : r.warnings().stream().filter(w -> w.contains("interpreted as: a = diff")).findFirst().orElse(null));
    }

    @Test void undeclaredDifferentialTakesTheDimensionOfItsBase() {
        ValidationResult r = v("Q = m*c*dT", "Q", "J", "m", "kg", "c", "J/(kg*K)", "T", "K");
        assertTrue(r.isBalanced(), r.feedback());
        assertTrue(r.warnings().stream().anyMatch(w -> w.contains("differential") && w.contains("'T'")));
        assertTrue(r.warnings().stream().noneMatch(w -> w.contains("declared but not used")));
        balanced("Q = m c \\Delta T", "Q", "J", "m", "kg", "c", "J/(kg*K)", "T", "K");
        balanced("Q = m*c*ΔT", "Q", "J", "m", "kg", "c", "J/(kg*K)", "T", "K");
        balanced("v = Delta_x/Delta_t", "v", "m/s", "x", "m", "t", "s");
    }

    @Test void integrals() {
        balanced("E = integral(F, x, 0, L)", "E", "J", "F", "N", "x", "m", "L", "m");
        balanced("v = integral(a, t)", "v", "m/s", "a", "m/s^2", "t", "s");
        balanced("E = integral(F, x, 0, inf)", "E", "J", "F", "N", "x", "m");
        unbalanced("E = integral(F, x, 0, t)", "DIMENSION_MISMATCH", "E", "J", "F", "N", "x", "m", "t", "s");
        assertFalse(v("E = integral(F, x)", "E", "J", "F", "N", "x", "s").isBalanced());
    }

    @Test void sums() {
        balanced("p = sum(m_i*v_i, i, 1, N)", "p", "kg*m/s", "m_i", "kg", "v_i", "m/s", "N", "1");
        unbalanced("x = sum(a, i, 1, n)", "INVALID_OPERATION", "x", "m", "a", "m", "n", "s");
        unbalanced("x = sum(a, i, 1, 3) + b", "DIMENSION_MISMATCH", "x", "m", "a", "m", "b", "s");
    }

    @Test void unknownFunctionMessages() {
        ValidationResult declared = v("W = F(x)", "W", "J", "F", "N", "x", "m");
        assertEquals("SYNTAX", declared.status());
        assertTrue(declared.feedback().contains("declared variable"));
        assertTrue(v("y = foo(x)", "y", "m", "x", "m").feedback().contains("Unknown function"));
    }

    @Test void latexBasics() {
        balanced("KE = \\frac{1}{2} m v^2", "KE", "J", "m", "kg", "v", "m/s");
        balanced("$F = m a$", "F", "N", "m", "kg", "a", "m/s^2");
        balanced("T = 2\\pi\\sqrt{\\frac{L}{g}}", "T", "s", "L", "m", "g", "m/s^2");
        balanced("S = \\sqrt[3]{V^2}", "S", "m^2", "V", "m^3");
        balanced("F = \\frac{G m_1 m_2}{r^2}", "F", "N", "G", "N*m^2/kg^2", "m_1", "kg", "m_2", "kg", "r", "m");
        balanced("x = \\left( a + b \\right) \\cdot t", "x", "m", "a", "m/s", "b", "m/s", "t", "s");
        balanced("\\sin^2 \\theta + \\cos^2 \\theta = 1", "theta", "rad");
        assertFalse(v("d = \\frac{1}{2} g t^3", "d", "m", "g", "m/s^2", "t", "s").isBalanced());
    }

    @Test void latexSymbolsAndSubscripts() {
        balanced("E = \\hbar \\omega", "E", "J", "omega", "1/s");
        balanced("E = \\hbar\\omega_{0}", "E", "J", "omega_0", "1/s");
        balanced("E = ħ ω_0", "E", "J", "\\omega_{0}", "1/s");
        balanced("x_{max} = v_0 t", "x_max", "m", "v_0", "m/s", "t", "s");
        balanced("\\rho (a + b) = c", "rho", "kg/m^3", "a", "m", "b", "m", "c", "kg/m^2");
        balanced("$p = mv$", "p", "kg*m/s", "m", "kg", "v", "m/s");
        assertTrue(v("p = mv", "p", "kg*m/s", "m", "kg", "v", "m/s").feedback().contains("did you mean m*v"));
        balanced("\\tau = \\vec{r} \\times \\vec{F}", "tau", "N*m", "r", "m", "F", "N");
        balanced("E = \\text{m} c^2", "E", "J", "m", "kg", "c", "m/s");
    }

    @Test void latexCalculus() {
        balanced("a = \\frac{d^2x}{dt^2}", "a", "m/s^2", "x", "m", "t", "s");
        balanced("a = \\frac{dv}{dt}", "a", "m/s^2", "v", "m/s", "t", "s");
        balanced("a = \\frac{\\mathrm{d}v}{\\mathrm{d}t}", "a", "m/s^2", "v", "m/s", "t", "s");
        balanced("a = \\frac{d}{dt} v", "a", "m/s^2", "v", "m/s", "t", "s");
        balanced("F = -\\frac{\\partial U}{\\partial x}", "F", "N", "U", "J", "x", "m");
        balanced("F = -\\partial U/\\partial x", "F", "N", "U", "J", "x", "m");
        balanced("a = \\partial^2 x/\\partial t^2", "a", "m/s^2", "x", "m", "t", "s");
        balanced("F = m \\ddot{x}", "F", "N", "m", "kg", "x", "m");
        balanced("M = \\int_0^L \\rho A \\, dx", "M", "kg", "rho", "kg/m^3", "A", "m^2", "L", "m", "x", "m");
        balanced("W = \\int F \\mathrm{d}x", "W", "J", "F", "N", "x", "m");
        balanced("v = \\int_0^t a\\,dt", "v", "m/s", "a", "m/s^2", "t", "s");
        balanced("p = \\sum_{i=1}^{N} m_i v_i", "p", "kg*m/s", "m_i", "kg", "v_i", "m/s", "N", "1");
        unbalanced("W = \\int_0^t F \\, dx", "DIMENSION_MISMATCH", "W", "J", "F", "N", "x", "m", "t", "s");
        assertEquals("SYNTAX", v("a = \\frac{d^2x}{dt}", "a", "m/s^2", "x", "m", "t", "s").status());
    }

    @Test void relationSymbols() {
        balanced("F \\leq m a", "F", "N", "m", "kg", "a", "m/s^2");
        balanced("E ≈ m c^2", "E", "J", "m", "kg", "c", "m/s");
        balanced("F >= m*a", "F", "N", "m", "kg", "a", "m/s^2");
    }

    @Test void latexUnits() {
        balanced("E = m c^2", "E", "\\mathrm{J}", "m", "\\mathrm{kg}", "c", "\\mathrm{m}/\\mathrm{s}");
        balanced("F = m a", "F", "\\mathrm{kg}\\,\\mathrm{m}/\\mathrm{s}^{2}", "m", "kg", "a", "m/s^2");
    }

    @Test void unsupportedLatexIsReported() {
        ValidationResult r = v("x = \\nabla f", "x", "m", "f", "m");
        assertEquals("SYNTAX", r.status());
        assertTrue(r.feedback().contains("\\nabla"));
        assertEquals("SYNTAX", v("x = \\frac{1", "x", "1").status());
        assertEquals("SYNTAX", v("x = \\int a", "x", "1", "a", "1").status());
        assertEquals("SYNTAX", v("x = \\sqrt", "x", "1").status());
    }

    @Test void plainEquationsAreNotReported() {
        ValidationResult r = v("E = m * c^2", "E", "J", "m", "kg", "c", "m/s");
        assertNull(r.warnings());
    }

    @Test void rewrittenEquationIsReported() {
        ValidationResult r = v("a = \\frac{dv}{dt}", "a", "m/s^2", "v", "m/s", "t", "s");
        assertTrue(r.warnings().contains("Equation interpreted as: a = diff(v, t)"), String.valueOf(r.warnings()));
    }

    @Test void neverThrowsOnArbitraryInput() {
        List<String> pieces = List.of("\\frac", "\\sqrt", "\\int", "\\sum", "\\partial", "\\Delta", "\\dot", "\\ddot", "\\sin", "\\left", "\\right", "\\", "{", "}", "(",
                ")", "[", "]", "^", "_", "=", "+", "-", "*", "/", "d", "dx", "dt", "x", "t", "m", "v", "2", "0", ".", " ", ",", "$", "&", "diff(", "integral(",
                "sum(", "inf", "∂", "Δ", "ω", "²", "<", ">", "\\mathrm", "\\text", "\\hbar", "\\cdot", "\\infty", "\\nabla", "%", "\\\\");
        Random rnd = new Random(12345);
        Map<String, String> vars = Map.of("x", "m", "t", "s", "m", "kg", "v", "m/s");
        for (int i = 0; i < 4000; i++) {
            StringBuilder sb = new StringBuilder();
            int n = 1 + rnd.nextInt(14);
            for (int k = 0; k < n; k++) sb.append(pieces.get(rnd.nextInt(pieces.size())));
            String eq = sb.toString();
            try {
                assertNotNull(Analyzer.validate(eq, vars), eq);
            } catch (RuntimeException | StackOverflowError e) {
                fail("Unexpected " + e + " for input: " + eq);
            }
        }
    }

    @Test void deeplyNestedLatexIsRejectedCleanly() {
        String eq = "x = " + "\\frac{1}{".repeat(200) + "x" + "}".repeat(200);
        ValidationResult r = v(eq, "x", "m");
        assertEquals("SYNTAX", r.status());
    }
}
