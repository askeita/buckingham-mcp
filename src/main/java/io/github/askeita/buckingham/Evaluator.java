package io.github.askeita.buckingham;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import io.github.askeita.buckingham.DimensionalException.Kind;

/**
 * Walks an expression tree and computes its {@link Dimension}. Alongside it tracks the size of the result in SI units
 * ({@code scale}, from the declared units) so that mixing km with m or h with s can be reported as a warning.
 */
final class Evaluator {
    private static final Set<String> DIMENSIONLESS_FUNCTIONS = Set.of(
            "exp", "expm1", "ln", "log", "log10", "log2", "log1p");
    private static final Set<String> TRIG_FUNCTIONS = Set.of(
            "sin", "cos", "tan", "sec", "csc", "cot", "asin", "acos", "atan", "arcsin", "arccos", "arctan",
            "sinh", "cosh", "tanh", "asinh", "acosh", "atanh");
    private static final Set<String> SAME_DIM_FUNCTIONS = Set.of("min", "max", "hypot");
    private static final Set<String> KEEP_DIM_FUNCTIONS = Set.of("abs");
    private static final Set<String> ROUNDING_FUNCTIONS = Set.of("floor", "ceil", "round");
    static final Map<String, Double> CONSTANTS = Map.of("pi", Math.PI, "e", Math.E, "inf", Double.POSITIVE_INFINITY, "infinity", Double.POSITIVE_INFINITY);
    private static final Dimension TIME = Dimension.base(2);
    private static final Rational HALF = new Rational(1, 2), THIRD = new Rational(1, 3);

    /**
     * A sub-expression: its dimension, its numeric value when it is a pure constant expression (else null), its size in SI units
     * ({@code scale}, NaN when unknown) and the product of the numeric literals multiplied into it ({@code coef}, NaN when unknown).
     * The literals let an explicit conversion factor such as {@code x_km = x_m / 1000} be told apart from a forgotten one.
     */
    record Typed(Dimension dim, Double value, double scale, double coef) {
        Typed(Dimension dim, Double value) { this(dim, value, 1.0, 1.0); }

        Typed withDim(Dimension d) { return new Typed(d, null, scale, coef); }
    }

    /** What the evaluation needs: variable sizes, a label for error messages and an optional sink for scale warnings. */
    record Env(Function<String, Unit> vars, String where, List<String> warnings) {
        Env bind(String name, Unit unit) {
            return new Env(n -> n.equals(name) ? unit : vars.apply(n), where, warnings);
        }

        void warn(String message) {
            if (warnings != null && !warnings.contains(message)) warnings.add(message);
        }
    }

    static final String SCALE_PREFIX = "Unit scale:";

    private Evaluator() {}

    static Typed eval(Node n, Env env) {
        return switch (n) {
            case Node.Num x -> new Typed(Dimension.NONE, x.value(), 1.0, literal(x.value()));
            case Node.Var v -> {
                Unit u = env.vars().apply(v.name());
                Double c = CONSTANTS.get(v.name());
                if (u == null && c != null) yield new Typed(Dimension.NONE, c, 1.0, literal(c));
                if (u == null) throw new DimensionalException(Kind.UNKNOWN_VARIABLE, "No unit provided for variable '" + v.name() + "'.");
                yield new Typed(u.dim(), null, u.scale(), 1.0);
            }
            case Node.Neg g -> {
                Typed a = eval(g.arg(), env);
                yield new Typed(a.dim(), a.value() == null ? null : -a.value(), a.scale(), a.coef());
            }
            case Node.Bin b -> evalBinary(b, env);
            case Node.Call c -> evalCall(c, env);
            case Node.Deriv d -> {
                Typed body = eval(d.body(), env);
                Typed wrt = d.wrt() == null ? new Typed(TIME, null) : eval(d.wrt(), env);
                double order = d.order();
                yield new Typed(body.dim().divide(wrt.dim().pow(new Rational(d.order(), 1))), null,
                        body.scale() / Math.pow(wrt.scale(), order), body.coef() / Math.pow(wrt.coef(), order));
            }
            case Node.Integral i -> evalIntegral(i, env);
            case Node.Sum s -> {
                Typed body = eval(s.body(), env.bind(s.index(), Unit.NONE));
                for (Node bound : new Node[]{s.from(), s.to()}) {
                    Dimension d = eval(bound, env).dim();
                    if (!d.isDimensionless()) {
                        throw new DimensionalException(Kind.INVALID_OPERATION, "The bounds of a sum must be dimensionless (in the " + env.where() + ") but one is "
                                + d.describe() + ".");
                    }
                }
                yield new Typed(body.dim(), null, body.scale(), body.coef());
            }
        };
    }

    private static double literal(double v) {
        return v == 0 || Double.isNaN(v) || Double.isInfinite(v) ? Double.NaN : Math.abs(v);
    }

    private static Typed evalIntegral(Node.Integral i, Env env) {
        Typed body = eval(i.body(), env), variable = eval(i.variable(), env);
        for (Node bound : new Node[]{i.from(), i.to()}) {
            if (bound == null) continue;
            Typed b = eval(bound, env);
            boolean unbounded = b.value() != null && Double.isInfinite(b.value());
            if (!unbounded && !isZero(b) && !b.dim().equals(variable.dim())) {
                throw new DimensionalException(Kind.DIMENSION_MISMATCH, "An integration bound in the " + env.where() + " must have the dimensions of the integration variable "
                        + variable.dim().describe() + " but is " + b.dim().describe() + ".");
            }
            if (!unbounded && !isZero(b)) warnIfScalesDiffer(env, "an integration bound and the integration variable", variable.scale(), b.scale());
        }
        return new Typed(body.dim().multiply(variable.dim()), null, body.scale() * variable.scale(), body.coef() * variable.coef());
    }

    private static Typed evalBinary(Node.Bin b, Env env) {
        Typed l = eval(b.left(), env), r = eval(b.right(), env);
        Double lv = l.value(), rv = r.value();
        boolean both = lv != null && rv != null;
        switch (b.op()) {
            case '+', '-' -> {
                if (!l.dim().equals(r.dim()) && !isZero(l) && !isZero(r)) {
                    throw new DimensionalException(Kind.DIMENSION_MISMATCH, "Cannot " + (b.op() == '+' ? "add" : "subtract")
                            + " quantities with different dimensions in the " + env.where() + ": " + l.dim().describe() + " " + b.op() + " " + r.dim().describe()
                            + ". Only terms with identical dimensions can be added or subtracted: the first term divided by the second has dimensions "
                            + l.dim().divide(r.dim()).toBracketString() + ", so one of the terms is missing a factor with those dimensions (or has a wrong exponent).");
                }
                Double value = both ? (b.op() == '+' ? lv + rv : lv - rv) : null;
                if (isZero(l)) return new Typed(r.dim(), value, r.scale(), r.coef());
                if (isZero(r)) return new Typed(l.dim(), value, l.scale(), l.coef());
                warnIfScalesDiffer(env, "the terms of a " + (b.op() == '+' ? "sum" : "difference"), l.scale(), r.scale());
                double scale = differ(l.scale(), r.scale()) ? Double.NaN : l.scale();
                return new Typed(l.dim(), value, scale, close(l.coef(), r.coef()) ? l.coef() : Double.NaN);
            }
            case '*' -> { return new Typed(l.dim().multiply(r.dim()), both ? lv * rv : null, l.scale() * r.scale(), l.coef() * r.coef()); }
            case '/' -> { return new Typed(l.dim().divide(r.dim()), both ? lv / rv : null, l.scale() / r.scale(), l.coef() / r.coef()); }
            case '^' -> { return evalPower(l, r, env); }
            default -> throw new DimensionalException(Kind.SYNTAX, "Unsupported operator '" + b.op() + "'.");
        }
    }

    private static Typed evalPower(Typed base, Typed exp, Env env) {
        if (!exp.dim().isDimensionless()) {
            throw new DimensionalException(Kind.INVALID_OPERATION, "An exponent must be dimensionless (in the " + env.where() + ") but is "
                    + exp.dim().describe() + ".");
        }
        Double value = base.value() != null && exp.value() != null ? Math.pow(base.value(), exp.value()) : null;
        double scale = exp.value() != null ? Math.pow(base.scale(), exp.value()) : close(base.scale(), 1) ? 1.0 : Double.NaN;
        double coef = exp.value() != null ? Math.pow(base.coef(), exp.value()) : close(base.coef(), 1) ? 1.0 : Double.NaN;
        if (base.dim().isDimensionless()) return new Typed(Dimension.NONE, value, scale, coef);
        if (exp.value() == null) {
            throw new DimensionalException(Kind.INVALID_OPERATION, "The exponent applied to a quantity with dimensions "
                    + base.dim().toBracketString() + " in the " + env.where() + " must be a numeric constant, since the resulting dimension "
                    + "would otherwise be undefined.");
        }
        Rational p = Rational.fromDouble(exp.value());
        if (p == null) {
            throw new DimensionalException(Kind.INVALID_OPERATION, "Exponent " + exp.value() + " is not a simple fraction, so the dimension of the result is not representable.");
        }
        return new Typed(base.dim().pow(p), value, scale, coef);
    }

    private static Typed evalCall(Node.Call c, Env env) {
        String f = c.name().toLowerCase();
        List<Typed> args = c.args().stream().map(a -> eval(a, env)).toList();
        int arity = switch (f) {
            case "min", "max", "hypot", "atan2", "pow" -> 2;
            default -> 1;
        };
        boolean known = TRIG_FUNCTIONS.contains(f) || DIMENSIONLESS_FUNCTIONS.contains(f) || SAME_DIM_FUNCTIONS.contains(f)
                || KEEP_DIM_FUNCTIONS.contains(f) || ROUNDING_FUNCTIONS.contains(f) || Set.of("sqrt", "cbrt", "atan2", "pow", "sign", "sgn").contains(f);
        if (!known) {
            boolean isVariable = env.vars().apply(c.name()) != null;
            throw new DimensionalException(Kind.SYNTAX, (isVariable ? "'" + c.name() + "' is a declared variable, not a function in the " + env.where() + ": write it without arguments, or use '*' for a product."
                    : "Unknown function '" + c.name() + "' in the " + env.where() + " (for a product write '*'; for a quantity that depends on other variables, declare it and write it without arguments).")
                    + " Supported functions: trig/hyperbolic, exp, ln, log, log10, log2, sqrt, cbrt, abs, min, max, hypot, atan2, pow, floor, ceil, round, sign, diff, integral, sum.");
        }
        if (args.size() != arity) throw new DimensionalException(Kind.SYNTAX, "Function " + c.name() + " expects " + arity + " argument(s) but got " + args.size() + ".");

        Typed a0 = args.get(0);
        Dimension d0 = a0.dim();
        if (TRIG_FUNCTIONS.contains(f)) {
            requireDimensionless(d0, "Arguments to trigonometric functions must be dimensionless or angles", c, env);
            warnIfArgumentScaled(env, c, a0);
            return new Typed(Dimension.NONE, null);
        }
        if (DIMENSIONLESS_FUNCTIONS.contains(f)) {
            requireDimensionless(d0, "Arguments to exponential and logarithmic functions must be dimensionless", c, env);
            warnIfArgumentScaled(env, c, a0);
            return new Typed(Dimension.NONE, null);
        }
        switch (f) {
            case "sqrt" -> { return new Typed(d0.pow(HALF), null, Math.sqrt(a0.scale()), Math.sqrt(a0.coef())); }
            case "cbrt" -> { return new Typed(d0.pow(THIRD), null, Math.cbrt(a0.scale()), Math.cbrt(a0.coef())); }
            case "abs", "floor", "ceil", "round" -> { return new Typed(d0, null, a0.scale(), f.equals("abs") ? a0.coef() : 1.0); }
            case "sign", "sgn" -> { return new Typed(Dimension.NONE, null); }
            case "pow" -> { return evalPower(a0, args.get(1), env); }
            default -> { }
        }
        Typed a1 = args.get(1);
        Dimension d1 = a1.dim();
        if (isZero(a0)) d0 = d1;
        else if (isZero(a1)) d1 = d0;
        if (!d0.equals(d1)) {
            throw new DimensionalException(Kind.DIMENSION_MISMATCH, "Arguments of " + c.name() + " in the " + env.where() + " must have the same dimensions but are "
                    + d0.toBracketString() + " and " + d1.toBracketString() + ".");
        }
        if (!isZero(a0) && !isZero(a1)) warnIfScalesDiffer(env, "the arguments of " + c.name() + "()", a0.scale(), a1.scale());
        if (f.equals("atan2")) return new Typed(Dimension.NONE, null);
        Typed keep = isZero(a0) ? a1 : a0;
        return new Typed(d0, null, differ(a0.scale(), a1.scale()) ? Double.NaN : keep.scale(), 1.0);
    }

    /** The constant 0 is compatible with every dimension (e.g. "F - m*a = 0", "max(x, 0)"). */
    static boolean isZero(Typed t) {
        return t.value() != null && t.value() == 0.0;
    }

    private static void requireDimensionless(Dimension d, String rule, Node.Call c, Env env) {
        if (!d.isDimensionless()) {
            throw new DimensionalException(Kind.INVALID_OPERATION, rule + ". Got " + d.describe() + " as argument of " + c.name() + "() in the " + env.where() + ".");
        }
    }

    // ---- scale diagnostics

    static boolean close(double a, double b) {
        return Math.abs(a - b) <= 1e-9 * Math.max(Math.abs(a), Math.abs(b));
    }

    private static boolean finite(double d) {
        return !Double.isNaN(d) && !Double.isInfinite(d) && d > 0;
    }

    private static boolean differ(double a, double b) {
        return finite(a) && finite(b) && !close(a, b);
    }

    private static void warnIfScalesDiffer(Env env, String what, double a, double b) {
        if (!differ(a, b)) return;
        env.warn(SCALE_PREFIX + " " + what + " in the " + env.where() + " are expressed in different units of the same dimension (sizes in SI: "
                + number(a) + " and " + number(b) + ", ratio " + number(Math.max(a, b) / Math.min(a, b)) + "); convert them to one unit first.");
    }

    private static void warnIfArgumentScaled(Env env, Node.Call c, Typed arg) {
        if (Double.isNaN(arg.scale()) || close(arg.scale(), 1)) return;
        env.warn(SCALE_PREFIX + " the argument of " + c.name() + "() in the " + env.where() + " is expressed in a unit of size " + number(arg.scale())
                + " (for example degrees or percent), but " + c.name() + " expects a plain number (radians for angles); convert it first.");
    }

    /**
     * Compares the sizes of the two sides in SI units. A difference is explained, and not reported, when the numeric literals
     * of the equation compensate for it (an explicit conversion factor such as {@code x_km = x_m / 1000}).
     */
    static void compareSides(Typed left, Typed right, List<String> warnings) {
        if (isZero(left) || isZero(right) || !differ(left.scale(), right.scale())) return;
        double ratio = left.scale() / right.scale();
        if (!finite(left.coef()) || !finite(right.coef()) || close(ratio, left.coef() / right.coef())) return;
        warnings.add(SCALE_PREFIX + " the dimensions match, but the declared units make the left side " + (ratio > 1 ? number(ratio) + " times larger" : number(1 / ratio) + " times smaller")
                + " than the right side (sizes in SI: " + number(left.scale()) + " vs " + number(right.scale()) + "). "
                + "Unless the equation contains a conversion factor of " + number(ratio > 1 ? ratio : 1 / ratio) + ", declare coherent units (for example m, s, kg) or convert the values first.");
    }

    static String number(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e15) return Long.toString((long) d);
        String s = String.format(java.util.Locale.ROOT, "%.6g", d);
        if (s.contains("e")) {
            String[] parts = s.split("e");
            return strip(parts[0]) + "e" + Integer.parseInt(parts[1]);
        }
        return strip(s);
    }

    private static String strip(String s) {
        return s.contains(".") ? s.replaceAll("0+$", "").replaceAll("\\.$", "") : s;
    }
}
