package io.github.askeita.buckingham;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.askeita.buckingham.DimensionalException.Kind;

/** Validates an equation by propagating {@link Dimension}s through its expression tree. */
public final class Analyzer {
    static final DimensionalException OVERFLOW = new DimensionalException(Kind.INVALID_OPERATION, "The exponents in the expression are too large to be handled exactly.");

    private Analyzer() {}

    public static ValidationResult validate(String equation, Map<String, String> variables) {
        List<String> warnings = new ArrayList<>();
        try {
            return analyze(equation, variables == null ? Map.of() : variables, warnings);
        } catch (DimensionalException e) {
            return ValidationResult.error(e, warnings.isEmpty() ? null : warnings);
        } catch (ArithmeticException e) {
            return ValidationResult.error(OVERFLOW, warnings.isEmpty() ? null : warnings);
        }
    }

    private static ValidationResult analyze(String equation, Map<String, String> declaredUnits, List<String> warnings) {
        if (equation == null || equation.isBlank()) throw new DimensionalException(Kind.SYNTAX, "The equation is empty.");
        Map<String, String> variables = Notation.canonicalVariables(declaredUnits);
        String interpreted = interpret(equation, variables.keySet());
        boolean rewritten = !interpreted.equals(equation.trim());
        if (rewritten) warnings.add("Equation interpreted as: " + interpreted);
        String[] sides = interpreted.replace("==", "=").split("=", -1);
        if (sides.length != 2) {
            throw new DimensionalException(Kind.SYNTAX, "The equation must contain exactly one '=' sign but contains " + (sides.length - 1) + "."
                    + (rewritten ? " (Interpreted as: " + interpreted + ")" : ""));
        }
        if (sides[0].isBlank() || sides[1].isBlank()) throw new DimensionalException(Kind.SYNTAX, "Both sides of '=' must be non-empty.");

        Node left, right;
        try {
            left = Parser.parse(sides[0]);
            right = Parser.parse(sides[1]);
        } catch (DimensionalException e) {
            if (!rewritten) throw e;
            throw new DimensionalException(e.kind(), e.getMessage() + " (Equation interpreted as: " + interpreted + ")");
        }

        Map<String, Unit> units = resolveVariables(List.of(left, right), variables, warnings, "equation");

        Evaluator.Typed leftTyped = Evaluator.eval(left, new Evaluator.Env(units::get, "left side", warnings));
        Evaluator.Typed rightTyped = Evaluator.eval(right, new Evaluator.Env(units::get, "right side", warnings));
        boolean zeroSide = Evaluator.isZero(leftTyped) != Evaluator.isZero(rightTyped);
        Dimension l = Evaluator.isZero(leftTyped) && zeroSide ? rightTyped.dim() : leftTyped.dim();
        Dimension r = Evaluator.isZero(rightTyped) && zeroSide ? leftTyped.dim() : rightTyped.dim();
        boolean balanced = l.equals(r);
        if (balanced) Evaluator.compareSides(leftTyped, rightTyped, warnings);
        boolean scaleIssue = warnings.stream().anyMatch(w -> w.startsWith(Evaluator.SCALE_PREFIX));

        String feedback = balanced
                ? "Dimensionally consistent: both sides have dimensions " + l.describe() + "."
                        + (zeroSide ? " One side is the constant 0, which is compatible with any dimension." : "")
                        + (scaleIssue ? " However, the declared units raise unit-scale warnings (see 'warnings')." : "")
                : "Dimensional mismatch: left side is " + l.describe() + " but right side is "
                        + r.describe() + ". The right side divided by the left side has dimensions "
                        + r.divide(l).toBracketString() + ", so a factor with dimensions " + l.divide(r).toBracketString()
                        + " is missing from the right side (or a term has a wrong exponent).";
        List<String> suggestions = balanced ? List.of() : Suggestions.forMismatch(left, right, l, r, units);
        return new ValidationResult(balanced, "ok", l.toSiString(), r.toSiString(), l.toBracketString(), r.toBracketString(),
                suggestions.isEmpty() ? feedback : feedback + " See 'suggestions' for possible fixes.", suggestions.isEmpty() ? null : suggestions, warnings.isEmpty() ? null : warnings);
    }

    /**
     * Turns the declared units into dimensions and adds what the equation uses but did not declare: differentials of declared variables
     * and well-known physical constants (both reported as warnings). Throws UNKNOWN_VARIABLE for anything else.
     */
    private static Map<String, Unit> resolveVariables(List<Node> trees, Map<String, String> variables, List<String> warnings, String subject) {
        Set<String> declared = variables.keySet();
        Map<String, Unit> dims = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, String> v : variables.entrySet()) {
            dims.put(v.getKey(), parseUnit(v.getKey(), v.getValue()));
        }

        Set<String> used = new LinkedHashSet<>(), missing = new LinkedHashSet<>(), aliased = new LinkedHashSet<>();
        for (Node tree : trees) collectVariables(tree, used);
        for (String name : used) {
            if (dims.containsKey(name) || Evaluator.CONSTANTS.containsKey(name)) continue;
            String base = Notation.differentialBase(name, declared);
            if (base != null) {
                dims.put(name, dims.get(base));
                aliased.add(base);
                warnings.add("Variable '" + name + "' was not declared; interpreted as a differential or increment of '" + base + "' (same dimensions).");
                continue;
            }
            Constants.Constant k = Constants.get(name);
            if (k == null) {
                missing.add(name);
            } else {
                dims.put(name, parseUnit(name, k.unit()));
                warnings.add("Variable '" + name + "' was not declared; interpreted as the " + k.description() + " (" + k.unit() + ").");
            }
        }
        if (!missing.isEmpty()) {
            List<String> unitLike = missing.stream().filter(n -> Units.resolve(n) != null).toList();
            List<String> products = missing.stream().filter(n -> n.length() > 1 && n.chars().allMatch(ch -> declared.contains(String.valueOf((char) ch))))
                    .map(n -> n + " (did you mean " + String.join("*", n.split("")) + "?)").toList();
            throw new DimensionalException(Kind.UNKNOWN_VARIABLE, "No unit provided for variable(s): " + String.join(", ", missing)
                    + ". Add them to 'variables' (use \"1\" for dimensionless quantities)."
                    + (products.isEmpty() ? "" : " Note: " + String.join(", ", products) + ".")
                    + (unitLike.isEmpty() ? "" : " Note: " + String.join(", ", unitLike) + " look(s) like unit symbols; units cannot be written inside"
                            + " the " + subject + ", so use a variable (e.g. \"E = m*c^2\") and declare its unit in 'variables'."));
        }
        for (String name : declared) if (!used.contains(name) && !aliased.contains(name)) warnings.add("Variable '" + name + "' is declared but not used in the " + subject + ".");
        return dims;
    }

    /** Dimensions of a single expression (no '='), e.g. "m*v^2/2" or "sqrt(L/g)". */
    public static ExpressionResult dimensionsOf(String expression, Map<String, String> variables) {
        List<String> warnings = new ArrayList<>();
        try {
            return expressionDimensions(expression, variables == null ? Map.of() : variables, warnings);
        } catch (DimensionalException e) {
            return ExpressionResult.error(e, warnings.isEmpty() ? null : warnings);
        } catch (ArithmeticException e) {
            return ExpressionResult.error(OVERFLOW, warnings.isEmpty() ? null : warnings);
        }
    }

    private static ExpressionResult expressionDimensions(String expression, Map<String, String> declaredUnits, List<String> warnings) {
        if (expression == null || expression.isBlank()) throw new DimensionalException(Kind.SYNTAX, "The expression is empty.");
        Map<String, String> variables = Notation.canonicalVariables(declaredUnits);
        String interpreted = interpret(expression, variables.keySet());
        boolean rewritten = !interpreted.equals(expression.trim());
        if (rewritten) warnings.add("Expression interpreted as: " + interpreted);
        if (interpreted.indexOf('=') >= 0) {
            throw new DimensionalException(Kind.SYNTAX, "An expression must not contain '=' (relation symbols included). To compare two sides use validate_equation_dimensions."
                    + (rewritten ? " (Interpreted as: " + interpreted + ")" : ""));
        }
        Node tree;
        try {
            tree = Parser.parse(interpreted);
        } catch (DimensionalException e) {
            if (!rewritten) throw e;
            throw new DimensionalException(e.kind(), e.getMessage() + " (Expression interpreted as: " + interpreted + ")");
        }
        Map<String, Unit> units = resolveVariables(List.of(tree), variables, warnings, "expression");
        Dimension d = Evaluator.eval(tree, new Evaluator.Env(units::get, "expression", warnings)).dim();
        return new ExpressionResult("ok", d.toBracketString(), d.toSiString(), Quantities.name(d), d.isDimensionless(),
                "The expression has dimensions " + d.describe() + ".", warnings.isEmpty() ? null : warnings);
    }

    private static String interpret(String equation, Set<String> declared) {
        try {
            return Notation.prepare(equation, declared).trim();
        } catch (DimensionalException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new DimensionalException(Kind.SYNTAX, "The equation could not be interpreted: " + e.getMessage());
        }
    }

    /** Parses a unit expression such as "kg*m^2/s^2" into its dimension and its size in SI units. */
    static Unit parseUnit(String variable, String unit) {
        return parseUnit(variable, unit, null);
    }

    /** As {@link #parseUnit(String, String)}; the names of the units whose size is ambiguous (e.g. ton, dB) are added to {@code ambiguous}. */
    static Unit parseUnit(String variable, String unit, Set<String> ambiguous) {
        if (unit == null || unit.isBlank()) throw new DimensionalException(Kind.UNKNOWN_UNIT, "Empty unit for variable '" + variable + "'; use \"1\" for dimensionless.");
        Node tree;
        try {
            tree = Parser.parse(unit.indexOf('\\') >= 0 || unit.indexOf('$') >= 0 ? Latex.convert(unit, Set.of()) : unit);
        } catch (DimensionalException e) {
            throw new DimensionalException(Kind.UNKNOWN_UNIT, "Cannot parse unit \"" + unit + "\" of variable '" + variable + "': " + e.getMessage());
        } catch (RuntimeException e) {
            throw new DimensionalException(Kind.UNKNOWN_UNIT, "Cannot parse unit \"" + unit + "\" of variable '" + variable + "'.");
        }
        try {
            Evaluator.Typed t = Evaluator.eval(tree, new Evaluator.Env(name -> {
                Unit u = Units.resolve(name);
                if (u == null) throw new DimensionalException(Kind.UNKNOWN_UNIT, "Unknown unit symbol '" + name + "'.");
                if (!u.hasScale() && ambiguous != null) ambiguous.add(name);
                return u;
            }, "unit", null));
            return new Unit(t.dim(), t.scale());
        } catch (DimensionalException e) {
            throw new DimensionalException(Kind.UNKNOWN_UNIT, "Invalid unit \"" + unit + "\" for variable '" + variable + "': " + e.getMessage());
        }
    }

    private static void collectVariables(Node n, Set<String> out) {
        collectVariables(n, out, Set.of());
    }

    private static void collectVariables(Node n, Set<String> out, Set<String> bound) {
        switch (n) {
            case Node.Var v -> { if (!bound.contains(v.name())) out.add(v.name()); }
            case Node.Neg g -> collectVariables(g.arg(), out, bound);
            case Node.Bin b -> { collectVariables(b.left(), out, bound); collectVariables(b.right(), out, bound); }
            case Node.Call c -> c.args().forEach(a -> collectVariables(a, out, bound));
            case Node.Deriv d -> { collectVariables(d.body(), out, bound); if (d.wrt() != null) collectVariables(d.wrt(), out, bound); }
            case Node.Integral i -> {
                collectVariables(i.body(), out, bound);
                collectVariables(i.variable(), out, bound);
                if (i.from() != null) { collectVariables(i.from(), out, bound); collectVariables(i.to(), out, bound); }
            }
            case Node.Sum s -> {
                Set<String> inner = new java.util.HashSet<>(bound);
                inner.add(s.index());
                collectVariables(s.body(), out, inner);
                collectVariables(s.from(), out, bound);
                collectVariables(s.to(), out, bound);
            }
            case Node.Num x -> { }
        }
    }
}
