package io.github.askeita.buckingham;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import io.github.askeita.buckingham.DimensionalException.Kind;

/**
 * Normalizes the notation LLMs and textbooks use (LaTeX, Greek letters, relation symbols, Leibniz fractions)
 * into the plain syntax understood by {@link Parser}.
 */
final class Notation {
    private static final String GREEK_FROM = "αβγδεϵζηθϑικλμµνξπρσςτυφϕχψωΓΔΘΛΞΠΣΦΨΩ";
    private static final String[] GREEK_TO = {"alpha", "beta", "gamma", "delta", "epsilon", "epsilon", "zeta", "eta", "theta", "theta", "iota", "kappa",
            "lambda", "mu", "mu", "nu", "xi", "pi", "rho", "sigma", "sigma", "tau", "upsilon", "phi", "phi", "chi", "psi", "omega",
            "Gamma", "Delta", "Theta", "Lambda", "Xi", "Pi", "Sigma", "Phi", "Psi", "Omega"};
    private static final String[] DIFFERENTIAL_PREFIXES = {"delta", "Delta", "d"};

    private Notation() {}

    /** Canonical form of the variable names so that "\omega_{0}", "ω_0" and "omega_0" all denote the same variable. */
    static Map<String, String> canonicalVariables(Map<String, String> variables) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : variables.entrySet()) out.put(canonicalName(e.getKey()), e.getValue());
        return out;
    }

    static String canonicalName(String name) {
        String s = name.trim();
        if (s.indexOf('\\') >= 0 || s.indexOf('{') >= 0 || s.indexOf('$') >= 0) s = Latex.convert(s, Set.of());
        return canonicalText(s).replaceAll("\\s+", "");
    }

    /** Full normalization pipeline for an equation. */
    static String prepare(String equation, Set<String> declared) {
        if (equation.length() > 4000) throw new DimensionalException(DimensionalException.Kind.SYNTAX, "The equation is too long (limit: 4000 characters).");
        String s = canonicalText(equation);
        if (s.indexOf('\\') >= 0 || s.indexOf('$') >= 0 || s.indexOf('{') >= 0 || s.indexOf('}') >= 0) s = Latex.convert(s, declared);
        s = s.replace("<=", "=").replace(">=", "=").replace('<', '=').replace('>', '=');
        return rewriteLeibniz(s, declared);
    }

    /** Greek letters to ASCII names, typographic operators to ASCII, relation symbols to '='. */
    static String canonicalText(String s) {
        StringBuilder out = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int g = GREEK_FROM.indexOf(c);
            if (g >= 0) {
                if (!out.isEmpty() && Character.isLetterOrDigit(out.charAt(out.length() - 1))) out.append(' ');
                out.append(GREEK_TO[g]);
                boolean fuses = c == 'Δ' || c == 'δ';
                if (!fuses && i + 1 < s.length() && Character.isLetter(s.charAt(i + 1))) out.append(' ');
                continue;
            }
            switch (c) {
                case 'ħ', 'ℏ' -> out.append("hbar");
                case 'ℓ' -> out.append("ell");
                case '∞' -> out.append("inf");
                case '∂' -> out.append('d');
                case '−', '–' -> out.append('-');
                case '÷' -> out.append('/');
                case '≈', '≡', '≃', '≤', '≥', '≪', '≫' -> out.append('=');
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /** If "dt", "Delta_x" or "deltaT" is undeclared but its base is declared, returns the base name (same dimensions). */
    static String differentialBase(String name, Set<String> declared) {
        for (String prefix : DIFFERENTIAL_PREFIXES) {
            if (!name.startsWith(prefix)) continue;
            String rest = name.substring(prefix.length());
            if (rest.startsWith("_")) rest = rest.substring(1);
            if (!rest.isEmpty() && declared.contains(rest)) return rest;
        }
        return null;
    }

    // ---- Leibniz fractions: dx/dt, d^2x/dt^2, d2x/dt2, d(x+y)/dt, (dx)/(dt) -> diff(...)

    private static boolean isNameChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    static String rewriteLeibniz(String s, Set<String> declared) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == 'd' && (i == 0 || (!isNameChar(s.charAt(i - 1)) && s.charAt(i - 1) != '.'))) {
                int[] end = new int[1];
                String replacement = tryLeibniz(s, i, declared, end);
                if (replacement != null) {
                    out.append(replacement);
                    i = end[0];
                    continue;
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** Matches one Leibniz fraction starting at index {@code i} and returns its diff(...) form, or null. */
    static String tryLeibniz(String s, int i, Set<String> declared, int[] end) {
        int j = i + 1;
        int[] orderOut = new int[1];
        int afterOrder = readOrder(s, j, orderOut, true);
        boolean explicitOrder = afterOrder >= 0;
        int order = explicitOrder ? orderOut[0] : 1;
        if (explicitOrder) j = afterOrder;

        String operand;
        boolean group = false;
        if (at(s, j) == '(') {
            int close = matching(s, j);
            if (close < 0) return null;
            operand = s.substring(j + 1, close);
            j = close + 1;
            group = true;
        } else if (Character.isLetter(at(s, j)) || at(s, j) == '_') {
            int start = j;
            while (isNameChar(at(s, j))) j++;
            operand = s.substring(start, j);
        } else {
            return null;
        }

        int k = skipSpaces(s, j);
        if (at(s, k) != '/') return null;
        k = skipSpaces(s, k + 1);
        boolean paren = at(s, k) == '(';
        if (paren) k = skipSpaces(s, k + 1);
        if (at(s, k) != 'd') return null;
        k++;
        if (!(Character.isLetter(at(s, k)) || at(s, k) == '_')) return null;
        int start = k;
        while (isNameChar(at(s, k))) k++;
        String y = s.substring(start, k);
        String denominatorToken = "d" + y;

        int denOrder = 1;
        boolean denExplicit = false;
        if (paren) {
            k = skipSpaces(s, k);
            if (at(s, k) != ')') return null;
            k++;
        }
        int afterDenOrder = readOrder(s, k, orderOut, false);
        if (afterDenOrder >= 0) {
            denOrder = orderOut[0];
            denExplicit = true;
            k = afterDenOrder;
        } else if (!declared.contains(y) || !declared.contains(denominatorToken)) {
            // "dt2": trailing digit as order when "t" is declared and "t2" is not
            if (y.length() > 1 && Character.isDigit(y.charAt(y.length() - 1)) && !declared.contains(y)
                    && declared.contains(y.substring(0, y.length() - 1))) {
                denOrder = y.charAt(y.length() - 1) - '0';
                denExplicit = true;
                denominatorToken = "d" + y;
                y = y.substring(0, y.length() - 1);
            }
        }

        if (declared.contains(denominatorToken) && !denExplicit) return null;
        if (!explicitOrder && !group && declared.contains("d" + operand)) return null;
        if (!group && !declared.contains(operand)) return null;
        if (order != denOrder) {
            throw new DimensionalException(Kind.SYNTAX, "Mismatched derivative orders in \"" + s.substring(i, k) + "\": the numerator has order "
                    + order + " but the denominator has order " + denOrder + ".");
        }
        end[0] = k;
        return "diff(" + operand + ", " + y + (order > 1 ? ", " + order : "") + ")";
    }

    /** Reads an order marker ("^2", "^(2)", "²", or directly attached digits before a name) at index j; returns the index after it, or -1. */
    private static int readOrder(String s, int j, int[] order, boolean digitsBeforeName) {
        char c = at(s, j);
        if (c == '^') {
            int k = j + 1;
            boolean paren = at(s, k) == '(';
            if (paren) k++;
            int start = k;
            while (Character.isDigit(at(s, k))) k++;
            if (k == start || k - start > 1) return -1;
            order[0] = s.charAt(start) - '0';
            if (paren) {
                if (at(s, k) != ')') return -1;
                k++;
            }
            return order[0] >= 1 ? k : -1;
        }
        if (c == '²' || c == '³') {
            order[0] = c == '²' ? 2 : 3;
            return j + 1;
        }
        if (digitsBeforeName && Character.isDigit(c) && (Character.isLetter(at(s, j + 1)) || at(s, j + 1) == '_' || at(s, j + 1) == '(')) {
            order[0] = c - '0';
            return order[0] >= 1 ? j + 1 : -1;
        }
        return -1;
    }

    static int matching(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            if (s.charAt(i) == '(') depth++;
            else if (s.charAt(i) == ')' && --depth == 0) return i;
        }
        return -1;
    }

    private static int skipSpaces(String s, int k) {
        while (k < s.length() && Character.isWhitespace(s.charAt(k))) k++;
        return k;
    }

    private static char at(String s, int k) {
        return k >= 0 && k < s.length() ? s.charAt(k) : 0;
    }
}
