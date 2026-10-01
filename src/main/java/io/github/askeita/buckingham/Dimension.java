package io.github.askeita.buckingham;

import java.util.ArrayList;
import java.util.List;

/** A physical dimension: exponents over the 7 SI base dimensions (M, L, T, I, Θ, N, J). */
public final class Dimension {
    /** Order matters: indices line up with {@link #SI_SYMBOLS} and {@link #SYMBOLS}. */
    static final String[] SI_SYMBOLS = {"kg", "m", "s", "A", "K", "mol", "cd"};
    static final String[] SYMBOLS = {"M", "L", "T", "I", "Θ", "N", "J"};

    public static final Dimension NONE = new Dimension(zeros());

    private final Rational[] exp;

    private Dimension(Rational[] exp) { this.exp = exp; }

    private static Rational[] zeros() {
        Rational[] r = new Rational[7];
        java.util.Arrays.fill(r, Rational.ZERO);
        return r;
    }

    static Dimension base(int index) {
        Rational[] r = zeros();
        r[index] = Rational.ONE;
        return new Dimension(r);
    }

    static Dimension of(Rational[] exponents) {
        if (exponents.length != 7) throw new IllegalArgumentException("A dimension has exactly 7 exponents.");
        return new Dimension(exponents.clone());
    }

    Rational exponent(int index) { return exp[index]; }

    public boolean isDimensionless() {
        for (Rational r : exp) if (!r.isZero()) return false;
        return true;
    }

    Dimension multiply(Dimension o) {
        Rational[] r = new Rational[7];
        for (int i = 0; i < 7; i++) r[i] = exp[i].add(o.exp[i]);
        return new Dimension(r);
    }

    Dimension divide(Dimension o) {
        Rational[] r = new Rational[7];
        for (int i = 0; i < 7; i++) r[i] = exp[i].sub(o.exp[i]);
        return new Dimension(r);
    }

    Dimension pow(Rational p) {
        Rational[] r = new Rational[7];
        for (int i = 0; i < 7; i++) r[i] = exp[i].mul(p);
        return new Dimension(r);
    }

    @Override public boolean equals(Object o) { return o instanceof Dimension d && java.util.Arrays.equals(exp, d.exp); }
    @Override public int hashCode() { return java.util.Arrays.hashCode(exp); }

    /** SI base-unit form, e.g. "kg*m^2/s^2" ("1" when dimensionless). */
    public String toSiString() {
        List<String> num = new ArrayList<>(), den = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            Rational e = exp[i];
            if (e.isZero()) continue;
            Rational abs = e.signum() < 0 ? e.negate() : e;
            String term = abs.equals(Rational.ONE) ? SI_SYMBOLS[i] : SI_SYMBOLS[i] + "^" + abs.pretty();
            (e.signum() > 0 ? num : den).add(term);
        }
        if (num.isEmpty() && den.isEmpty()) return "1";
        String top = num.isEmpty() ? "1" : String.join("*", num);
        if (den.isEmpty()) return top;
        return top + "/" + (den.size() > 1 ? "(" + String.join("*", den) + ")" : den.get(0));
    }

    /** Bracket form, e.g. "[M][L]^2[T]^-2" ("[1]" when dimensionless). */
    public String toBracketString() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            Rational e = exp[i];
            if (e.isZero()) continue;
            sb.append('[').append(SYMBOLS[i]).append(']');
            if (!e.equals(Rational.ONE)) sb.append('^').append(e.pretty());
        }
        return sb.length() == 0 ? "[1]" : sb.toString();
    }

    /** Bracket form, SI form and common name together, e.g. "[L][T]^-1 (m/s, velocity)". */
    public String describe() {
        String name = Quantities.name(this);
        return toBracketString() + " (" + toSiString() + (name == null || isDimensionless() ? "" : ", " + name) + ")";
    }

    /** The factor k such that this = k * base, or null when this is not a multiple of base. */
    Rational multipleOf(Dimension base) {
        Rational k = null;
        for (int i = 0; i < 7; i++) {
            if (base.exp[i].isZero()) {
                if (!exp[i].isZero()) return null;
                continue;
            }
            Rational ratio = exp[i].div(base.exp[i]);
            if (k == null) k = ratio;
            else if (!k.equals(ratio)) return null;
        }
        return k;
    }

    @Override public String toString() { return toBracketString(); }
}
