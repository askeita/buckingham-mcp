package io.github.askeita.buckingham;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Concrete repair hints for an equation whose sides do not match: a changed exponent or a factor that could be missing. */
final class Suggestions {
    private static final int MAX_EXPONENT_FIXES = 3, MAX_SUGGESTIONS = 5;

    /**
     * A variable that is a multiplicative factor of a side. {@code written} is its exponent as written and {@code weight} how often it counts
     * toward the side (-1 in a denominator, 1/2 inside a sqrt, ...), so the side changes by {@code weight * delta} when the exponent changes by delta.
     */
    private record Factor(String name, Rational written, Rational weight, boolean explicit, boolean onLeft) {}

    private Suggestions() {}

    static List<String> forMismatch(Node left, Node right, Dimension l, Dimension r, Map<String, Unit> units) {
        Dimension need = l.divide(r); // what the right side lacks
        List<Factor> factors = new ArrayList<>();
        if (!(left instanceof Node.Var)) collect(left, Rational.ONE, true, factors);
        if (!(right instanceof Node.Var)) collect(right, Rational.ONE, false, factors);

        Set<String> explicitFixes = new LinkedHashSet<>(), bareFixes = new LinkedHashSet<>();
        for (Factor f : factors) {
            Unit u = units.get(f.name());
            if (u == null || u.dim().isDimensionless()) continue;
            Rational k = need.multipleOf(u.dim());
            if (k == null) continue;
            if (f.onLeft()) k = k.negate();
            Rational next = f.written().add(k.div(f.weight()));
            if (next.den() > 4 || Math.abs(next.num()) > 10L * next.den()) continue;
            String text = "In the " + (f.onLeft() ? "left" : "right") + " side, " + (next.isZero()
                    ? "drop the factor " + show(f.name(), f.written())
                    : "change " + show(f.name(), f.written()) + " to " + show(f.name(), next))
                    + "; both sides would then be " + (f.onLeft() ? r : l).toBracketString() + ".";
            (f.explicit() ? explicitFixes : bareFixes).add(text);
        }

        List<String> out = new ArrayList<>();
        explicitFixes.stream().limit(MAX_EXPONENT_FIXES).forEach(out::add);
        bareFixes.stream().limit(MAX_EXPONENT_FIXES - Math.min(out.size(), MAX_EXPONENT_FIXES)).forEach(out::add);

        Set<String> usedOnRight = new LinkedHashSet<>();
        factors.stream().filter(f -> !f.onLeft()).forEach(f -> usedOnRight.add(f.name()));
        Dimension inverse = r.divide(l);
        for (Map.Entry<String, Unit> e : units.entrySet()) {
            Dimension d = e.getValue().dim();
            if (d.isDimensionless() || usedOnRight.contains(e.getKey()) || out.size() >= MAX_SUGGESTIONS) continue;
            if (d.equals(need)) out.add("Multiply the right side by " + e.getKey() + ", which is " + d.describe() + ", if that quantity belongs in the formula.");
            else if (d.equals(inverse)) out.add("Divide the right side by " + e.getKey() + ", which is " + d.describe() + ", if that quantity belongs in the formula.");
        }
        return out;
    }

    /** Collects the variables that are multiplicative factors of a side (not those inside sums or other functions). */
    private static void collect(Node n, Rational weight, boolean onLeft, List<Factor> out) {
        switch (n) {
            case Node.Var v -> out.add(new Factor(v.name(), Rational.ONE, weight, false, onLeft));
            case Node.Neg g -> collect(g.arg(), weight, onLeft, out);
            case Node.Bin b when b.op() == '*' -> { collect(b.left(), weight, onLeft, out); collect(b.right(), weight, onLeft, out); }
            case Node.Bin b when b.op() == '/' -> { collect(b.left(), weight, onLeft, out); collect(b.right(), weight.negate(), onLeft, out); }
            case Node.Bin b when b.op() == '^' -> {
                Double p = constant(b.right());
                Rational exponent = p == null ? null : Rational.fromDouble(p);
                if (exponent == null || exponent.isZero()) return;
                if (b.left() instanceof Node.Var v) out.add(new Factor(v.name(), exponent, weight, true, onLeft));
                else collect(b.left(), weight.mul(exponent), onLeft, out);
            }
            case Node.Call c when c.name().equals("sqrt") && c.args().size() == 1 -> collect(c.args().get(0), weight.mul(new Rational(1, 2)), onLeft, out);
            default -> { }
        }
    }

    private static Double constant(Node n) {
        return switch (n) {
            case Node.Num x -> x.value();
            case Node.Neg g -> constant(g.arg()) instanceof Double d ? Double.valueOf(-d) : null;
            default -> null;
        };
    }

    private static String show(String name, Rational exponent) {
        if (exponent.equals(Rational.ONE)) return name;
        if (exponent.den() == 1 && exponent.num() >= 0) return name + "^" + exponent.num();
        return exponent.den() == 1 ? name + "^(" + exponent.num() + ")" : name + "^" + exponent.pretty();
    }
}
