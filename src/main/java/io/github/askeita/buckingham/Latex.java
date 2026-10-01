package io.github.askeita.buckingham;

import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.askeita.buckingham.DimensionalException.Kind;

/**
 * Converts the LaTeX subset used in physics formulas into the plain syntax understood by {@link Parser}:
 * fractions, roots, sub/superscripts, Greek letters, functions, derivatives ({@code \frac{d}{dt}}, {@code \partial}, {@code \dot}),
 * integrals and sums. Unsupported commands are reported instead of being guessed.
 */
final class Latex {
    private static final int MAX_DEPTH = 30;
    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("alpha", "alpha"), Map.entry("beta", "beta"), Map.entry("gamma", "gamma"), Map.entry("epsilon", "epsilon"),
            Map.entry("varepsilon", "epsilon"), Map.entry("zeta", "zeta"), Map.entry("eta", "eta"), Map.entry("theta", "theta"),
            Map.entry("vartheta", "theta"), Map.entry("iota", "iota"), Map.entry("kappa", "kappa"), Map.entry("lambda", "lambda"),
            Map.entry("mu", "mu"), Map.entry("nu", "nu"), Map.entry("xi", "xi"), Map.entry("pi", "pi"), Map.entry("rho", "rho"),
            Map.entry("varrho", "rho"), Map.entry("sigma", "sigma"), Map.entry("varsigma", "sigma"), Map.entry("tau", "tau"),
            Map.entry("upsilon", "upsilon"), Map.entry("phi", "phi"), Map.entry("varphi", "phi"), Map.entry("chi", "chi"),
            Map.entry("psi", "psi"), Map.entry("omega", "omega"), Map.entry("Gamma", "Gamma"), Map.entry("Theta", "Theta"),
            Map.entry("Lambda", "Lambda"), Map.entry("Xi", "Xi"), Map.entry("Pi", "Pi"), Map.entry("Sigma", "Sigma"),
            Map.entry("Phi", "Phi"), Map.entry("Psi", "Psi"), Map.entry("Omega", "Omega"), Map.entry("hbar", "hbar"),
            Map.entry("ell", "ell"), Map.entry("infty", "inf"));
    private static final Map<String, String> OPERATORS = Map.ofEntries(
            Map.entry("cdot", "*"), Map.entry("times", "*"), Map.entry("ast", "*"), Map.entry("div", "/"),
            Map.entry("approx", "="), Map.entry("simeq", "="), Map.entry("equiv", "="), Map.entry("le", "="), Map.entry("leq", "="),
            Map.entry("ge", "="), Map.entry("geq", "="), Map.entry("lt", "="), Map.entry("gt", "="), Map.entry("ll", "="), Map.entry("gg", "="));
    private static final Set<String> FUNCTIONS = Set.of("sin", "cos", "tan", "cot", "sec", "csc", "arcsin", "arccos", "arctan", "sinh", "cosh",
            "tanh", "ln", "log", "lg", "exp", "min", "max");
    private static final Set<String> WRAPPERS = Set.of("text", "textrm", "textit", "textbf", "mathrm", "mathit", "mathbf", "mathsf", "mathtt",
            "mathcal", "mathbb", "boldsymbol", "bm", "operatorname", "vec", "bar", "overline", "underline", "tilde");
    private static final Set<String> KNOWN_WORDS = Set.of("sin", "cos", "tan", "cot", "sec", "csc", "asin", "acos", "atan", "arcsin", "arccos",
            "arctan", "sinh", "cosh", "tanh", "exp", "ln", "log", "log2", "log10", "sqrt", "cbrt", "min", "max", "abs", "floor", "ceil", "round",
            "sign", "hypot", "atan2", "pow", "pi", "inf", "diff", "integral", "sum", "dot", "ddot");
    private static final Pattern CLEAN_SPACING = Pattern.compile("\\\\\\\\|\\\\[,;:! ]|\\\\(?:quad|qquad|displaystyle|textstyle|limits|nolimits)(?![A-Za-z])|~");
    private static final Pattern CLEAN_DELIMITERS = Pattern.compile("\\\\(?:left|right|bigl|bigr|Bigl|Bigr|biggl|biggr|Biggl|Biggr|bigg|Bigg|big|Big)(?![A-Za-z])");
    private static final Pattern CLEAN_DIFFERENTIAL = Pattern.compile("\\\\(?:mathrm|text|operatorname|mathit|textrm)\\{d\\}");
    private static final Pattern OPERATOR_NUMERATOR = Pattern.compile("d(?:\\^\\(?(\\d)\\)?)?");
    private static final Pattern DENOMINATOR = Pattern.compile("d\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*(?:\\^\\(?(\\d)\\)?)?");

    private final String s;
    private final Set<String> declared;
    private final boolean split;
    private final int depth;
    private final StringBuilder out = new StringBuilder();
    private int pos;

    private Latex(String s, Set<String> declared, boolean split, int depth) {
        this.s = s;
        this.declared = declared;
        this.split = split;
        this.depth = depth;
    }

    static String convert(String source, Set<String> declared) {
        String t = source.replace("$", " ");
        t = CLEAN_DIFFERENTIAL.matcher(t).replaceAll("d");
        t = CLEAN_DELIMITERS.matcher(t).replaceAll("");
        t = CLEAN_SPACING.matcher(t).replaceAll(" ");
        return new Latex(t, declared, true, 0).run();
    }

    private String run() {
        while (pos < s.length()) step();
        return out.toString();
    }

    private Latex child(String raw, boolean splitLetters) {
        if (depth >= MAX_DEPTH) throw error("expression is nested too deeply");
        return new Latex(raw, declared, splitLetters, depth + 1);
    }

    private String sub(String raw) {
        return child(raw, split).run().trim();
    }

    private DimensionalException error(String message) {
        return new DimensionalException(Kind.SYNTAX, "LaTeX: " + message + ".");
    }

    private char peek() {
        return pos < s.length() ? s.charAt(pos) : 0;
    }

    private void skipWs() {
        while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++;
    }

    /** Output that starts a new operand gets an explicit '*' when it would otherwise glue onto the previous one ("m\\frac{1}{2}"). */
    private void beginOperand() {
        if (out.isEmpty()) return;
        char last = out.charAt(out.length() - 1);
        if (Character.isLetterOrDigit(last) || last == ')') out.append('*');
    }

    private void step() {
        char c = s.charAt(pos);
        switch (c) {
            case '\\' -> command();
            case '{' -> {
                pos++;
                beginOperand();
                out.append('(').append(sub(braceContent())).append(')');
            }
            case '}' -> throw error("unbalanced '}'");
            case '^' -> {
                pos++;
                out.append('^');
                if (peek() == '{') {
                    pos++;
                    out.append('(').append(sub(braceContent())).append(')');
                }
            }
            case '_' -> {
                pos++;
                out.append('_').append(sub(arg()).replaceAll("[^A-Za-z0-9_]", ""));
            }
            case '[' -> { out.append('('); pos++; }
            case ']' -> { out.append(')'); pos++; }
            case '&' -> { out.append(' '); pos++; }
            default -> {
                if (Character.isLetter(c)) letters();
                else { out.append(c); pos++; }
            }
        }
    }

    /** In LaTeX a run of letters such as "mv" means m*v, unless it is a declared name, a known function or a differential like "dx". */
    private void letters() {
        int start = pos;
        while (pos < s.length() && Character.isLetter(s.charAt(pos))) pos++;
        String run = s.substring(start, pos);
        boolean attached = pos < s.length() && (s.charAt(pos) == '_' || Character.isDigit(s.charAt(pos)));
        boolean keep = !split || run.length() < 2 || attached || run.charAt(0) == 'd' || declared.contains(run) || KNOWN_WORDS.contains(run)
                || Constants.get(run) != null;
        if (!keep && run.chars().allMatch(ch -> declared.contains(String.valueOf((char) ch)))) {
            out.append(String.join(" ", run.split("")));
        } else {
            out.append(run);
        }
    }

    private void command() {
        pos++;
        if (pos >= s.length()) throw error("dangling backslash");
        char c = s.charAt(pos);
        if (!Character.isLetter(c)) {
            pos++;
            switch (c) {
                case '{' -> out.append('(');
                case '}' -> out.append(')');
                case '%', '_' -> out.append(c);
                default -> throw error("unsupported command '\\" + c + "'");
            }
            return;
        }
        int start = pos;
        while (pos < s.length() && Character.isLetter(s.charAt(pos))) pos++;
        String name = s.substring(start, pos);
        switch (name) {
            case "frac", "dfrac", "tfrac" -> fraction();
            case "sqrt" -> root();
            case "int" -> integral();
            case "sum" -> sum();
            case "dot", "ddot" -> {
                String body = sub(arg());
                beginOperand();
                out.append(name).append('(').append(body).append(')');
            }
            case "partial" -> {
                emitName("d");
                skipWs();
                if (peek() == '^') {
                    pos++;
                    out.append('^').append(sub(arg()).replaceAll("[^0-9]", ""));
                    skipWs();
                }
            }
            case "Delta", "delta" -> {
                emitName(name);
                skipWs();
                if (peek() == '{') {
                    pos++;
                    out.append(sub(braceContent()));
                } else if (peek() == '(') {
                    out.append('*');
                }
            }
            default -> {
                if (WRAPPERS.contains(name)) {
                    String content = child(arg(), false).run().trim();
                    beginOperand();
                    out.append(content);
                    afterName(true);
                } else if (NAMES.containsKey(name)) {
                    emitName(NAMES.get(name));
                    afterName(true);
                } else if (OPERATORS.containsKey(name)) {
                    out.append(OPERATORS.get(name));
                } else if (FUNCTIONS.contains(name)) {
                    function(name);
                } else {
                    throw error("unsupported command '\\" + name + "'");
                }
            }
        }
    }

    private void emitName(String name) {
        beginOperand();
        out.append(name);
    }

    /** Keeps the following token apart from a just-emitted name and turns "\\rho (x)" into a product rather than a call. */
    private void afterName(boolean product) {
        char next = peek();
        if (Character.isLetterOrDigit(next) || next == '\\' || next == '{') {
            out.append(' ');
            return;
        }
        int k = pos;
        while (k < s.length() && Character.isWhitespace(s.charAt(k))) k++;
        if (product && k < s.length() && s.charAt(k) == '(') out.append('*');
    }

    private void function(String name) {
        String fn = name.equals("lg") ? "log10" : name;
        int save = pos;
        skipWs();
        beginOperand();
        if (peek() == '^') {
            pos++;
            String exponent = sub(arg());
            out.append(fn).append('(').append(sub(atom())).append(")^(").append(exponent).append(')');
            return;
        }
        pos = save;
        out.append(fn);
        skipWs();
        if (peek() != '(') out.append('(').append(sub(atom())).append(')');
    }

    private void fraction() {
        String numerator = sub(arg()), denominator = sub(arg());
        Matcher num = OPERATOR_NUMERATOR.matcher(numerator), den = DENOMINATOR.matcher(denominator);
        if (num.matches() && den.matches()) {
            int order = num.group(1) == null ? 1 : Integer.parseInt(num.group(1));
            int denOrder = den.group(2) == null ? 1 : Integer.parseInt(den.group(2));
            if (order != denOrder) throw error("the numerator and denominator of a derivative have different orders");
            String operand = sub(atom());
            beginOperand();
            out.append("diff(").append(operand).append(", ").append(den.group(1)).append(order > 1 ? ", " + order : "").append(')');
            return;
        }
        String candidate = numerator.replaceFirst("^d\\s+", "d").replaceFirst("^(d\\^\\(?\\d\\)?)\\s+", "$1") + "/" + denominator.replaceFirst("^d\\s+", "d");
        int[] end = new int[1];
        String derivative = candidate.startsWith("d") ? Notation.tryLeibniz(candidate, 0, declared, end) : null;
        beginOperand();
        if (derivative != null && end[0] == candidate.length()) out.append(derivative);
        else out.append("((").append(numerator).append(")/(").append(denominator).append("))");
    }

    private void root() {
        skipWs();
        String index = null;
        if (peek() == '[') {
            int close = s.indexOf(']', pos);
            if (close < 0) throw error("missing ']' after \\sqrt");
            index = sub(s.substring(pos + 1, close));
            pos = close + 1;
        }
        String radicand = sub(arg());
        beginOperand();
        if (index == null) out.append("sqrt(").append(radicand).append(')');
        else out.append("((").append(radicand).append(")^(1/(").append(index).append(")))");
    }

    private String[] limits() {
        String lower = null, upper = null;
        while (true) {
            skipWs();
            if (peek() == '_') { pos++; lower = arg(); }
            else if (peek() == '^') { pos++; upper = arg(); }
            else return new String[]{lower, upper};
        }
    }

    private void integral() {
        String[] limits = limits();
        String rest = s.substring(pos);
        int[] span = findDifferential(rest);
        if (span == null) throw error("an integral needs a differential such as \\int f \\, dx");
        String body = rest.substring(0, span[0]).trim();
        if (body.isEmpty()) throw error("the integral has no integrand");
        String variable = rest.substring(span[2], span[3]);
        pos += span[1];
        beginOperand();
        out.append("integral(").append(sub(body)).append(", ").append(sub(variable));
        if (limits[0] != null && limits[1] != null) out.append(", ").append(sub(limits[0])).append(", ").append(sub(limits[1]));
        out.append(')');
    }

    /** Finds the differential ending the integrand: returns {start of "d", end of the differential, start of variable, end of variable}. */
    private static int[] findDifferential(String rest) {
        int depth = 0;
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (c == '{' || c == '(' || c == '[') depth++;
            else if (c == '}' || c == ')' || c == ']') depth--;
            if (depth != 0 || c != 'd') continue;
            if (i > 0 && (Character.isLetterOrDigit(rest.charAt(i - 1)) || rest.charAt(i - 1) == '\\' || rest.charAt(i - 1) == '_')) continue;
            int j = i + 1;
            while (j < rest.length() && Character.isWhitespace(rest.charAt(j))) j++;
            int varStart = j;
            if (j < rest.length() && rest.charAt(j) == '\\') {
                j++;
                while (j < rest.length() && Character.isLetter(rest.charAt(j))) j++;
            } else if (j < rest.length() && Character.isLetter(rest.charAt(j))) {
                j++;
            } else {
                continue;
            }
            if (j < rest.length() && rest.charAt(j) == '_') {
                j++;
                if (j < rest.length() && rest.charAt(j) == '{') {
                    int close = rest.indexOf('}', j);
                    if (close < 0) continue;
                    j = close + 1;
                } else if (j < rest.length()) {
                    j++;
                }
            }
            int k = j;
            while (k < rest.length() && Character.isWhitespace(rest.charAt(k))) k++;
            if (k == rest.length() || "+-=,)}]&".indexOf(rest.charAt(k)) >= 0 || rest.startsWith("\\approx", k) || rest.startsWith("\\equiv", k)
                    || rest.startsWith("\\le", k) || rest.startsWith("\\ge", k)) {
                return new int[]{i, j, varStart, j};
            }
        }
        return null;
    }

    private void sum() {
        String[] limits = limits();
        String index = "i", lower = "0";
        if (limits[0] != null) {
            int eq = limits[0].indexOf('=');
            if (eq >= 0) {
                index = sub(limits[0].substring(0, eq));
                lower = sub(limits[0].substring(eq + 1));
            } else {
                index = sub(limits[0]);
            }
        }
        String upper = limits[1] == null ? "0" : sub(limits[1]);
        skipWs();
        int start = pos, depth = 0, stop = s.length();
        for (int i = pos; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{' || c == '(' || c == '[') depth++;
            else if (c == '}' || c == ')' || c == ']') depth--;
            boolean relation = c == '\\' && (s.startsWith("\\approx", i) || s.startsWith("\\equiv", i) || s.startsWith("\\le", i) || s.startsWith("\\ge", i));
            if (depth < 0 || (depth == 0 && (((c == '+' || c == '-') && i > start) || c == '=' || c == ',' || relation))) {
                stop = i;
                break;
            }
        }
        String body = s.substring(start, stop).trim();
        if (body.isEmpty()) throw error("the sum has no summand");
        pos = stop;
        beginOperand();
        out.append("sum(").append(sub(body)).append(", ").append(index).append(", ").append(lower).append(", ").append(upper).append(')');
    }

    /** Reads a braced group (the opening brace already consumed) and returns its raw content. */
    private String braceContent() {
        int depth = 1, start = pos;
        while (pos < s.length()) {
            char c = s.charAt(pos++);
            if (c == '\\' && pos < s.length()) { pos++; continue; }
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return s.substring(start, pos - 1);
        }
        throw error("missing '}'");
    }

    /** One LaTeX argument: a braced group or a single token. */
    private String arg() {
        skipWs();
        if (pos >= s.length()) throw error("a command is missing its argument");
        if (peek() == '{') {
            pos++;
            return braceContent();
        }
        return token();
    }

    private String token() {
        int start = pos;
        char c = s.charAt(pos++);
        if (c == '\\') {
            if (pos < s.length() && Character.isLetter(s.charAt(pos))) {
                while (pos < s.length() && Character.isLetter(s.charAt(pos))) pos++;
            } else if (pos < s.length()) {
                pos++;
            }
        }
        return s.substring(start, pos);
    }

    /** The operand a prefix operator applies to: a braced or parenthesised group, or one symbol with its subscript. */
    private String atom() {
        skipWs();
        if (pos >= s.length()) throw error("missing operand");
        if (peek() == '{') {
            pos++;
            return braceContent();
        }
        if (peek() == '(') {
            int close = Notation.matching(s, pos);
            if (close < 0) throw error("missing ')'");
            String group = s.substring(pos, close + 1);
            pos = close + 1;
            return group;
        }
        int start = pos;
        if (Character.isDigit(peek()) || peek() == '.') {
            while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) pos++;
        } else {
            token();
            if (peek() == '_') {
                pos++;
                arg();
            }
        }
        return s.substring(start, pos);
    }
}
