package io.github.askeita.buckingham;

/**
 * A unit: its {@link Dimension} and its size in coherent SI units ({@code scale}, e.g. 1000 for km, 3600 for h).
 * A NaN scale means the size is unknown or ambiguous (for example "ton"), so nothing is concluded from it.
 */
record Unit(Dimension dim, double scale) {
    static final Unit NONE = new Unit(Dimension.NONE, 1.0);

    boolean hasScale() { return !Double.isNaN(scale); }
}
