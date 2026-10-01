package io.github.askeita.buckingham;

/** Exact fraction, used for dimension exponents so that sqrt(m^2) or m^(1/3) stay exact. */
record Rational(long num, long den) {
    static final Rational ZERO = new Rational(0, 1);
    static final Rational ONE = new Rational(1, 1);

    Rational {
        if (den == 0) throw new ArithmeticException("zero denominator");
        if (den < 0) { num = -num; den = -den; }
        long g = gcd(Math.abs(num), den);
        if (g > 1) { num /= g; den /= g; }
    }

    static Rational of(long n) { return new Rational(n, 1); }

    /** Approximates a double by a small-denominator fraction, or returns null if none is close enough. */
    static Rational fromDouble(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) return null;
        for (int den = 1; den <= 12; den++) {
            long n = Math.round(d * den);
            if (Math.abs(d * den - n) < 1e-9) return new Rational(n, den);
        }
        return null;
    }

    Rational add(Rational o) { return new Rational(Math.addExact(Math.multiplyExact(num, o.den), Math.multiplyExact(o.num, den)), Math.multiplyExact(den, o.den)); }
    Rational sub(Rational o) { return add(o.negate()); }
    Rational mul(Rational o) { return new Rational(Math.multiplyExact(num, o.num), Math.multiplyExact(den, o.den)); }
    Rational div(Rational o) { return mul(new Rational(o.den, o.num)); }
    Rational negate() { return new Rational(-num, den); }
    boolean isZero() { return num == 0; }
    int signum() { return Long.signum(num); }

    /** Formats as "2", "-1" or "(1/2)". */
    String pretty() { return den == 1 ? Long.toString(num) : "(" + num + "/" + den + ")"; }

    private static long gcd(long a, long b) { return b == 0 ? Math.max(a, 1) : gcd(b, a % b); }
}
