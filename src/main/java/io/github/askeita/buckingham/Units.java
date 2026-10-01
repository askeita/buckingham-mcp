package io.github.askeita.buckingham;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Unit symbol registry: dimension plus the size of each unit in coherent SI units. Scales follow the SI/NIST definitions;
 * customary volumes are the US ones and "hp" is the mechanical horsepower. Units whose size depends on the convention
 * (ton, therm, mil, dB, ...) have an unknown scale (NaN). Offset units (degC, degF) are temperature differences here.
 */
final class Units {
    /** An affine temperature scale: kelvin = value * factor + offset. Only used by unit conversion. */
    record Affine(double factor, double offset) {}

    private static final Map<String, Unit> UNITS = new LinkedHashMap<>();
    private static final Set<String> PREFIXABLE = new HashSet<>();
    private static final Map<String, Double> PREFIXES = new LinkedHashMap<>();
    private static final Map<String, Affine> AFFINE = Map.of(
            "K", new Affine(1, 0), "kelvin", new Affine(1, 0),
            "degC", new Affine(1, 273.15), "°C", new Affine(1, 273.15), "celsius", new Affine(1, 273.15),
            "degF", new Affine(5.0 / 9, 459.67 * 5.0 / 9), "°F", new Affine(5.0 / 9, 459.67 * 5.0 / 9), "fahrenheit", new Affine(5.0 / 9, 459.67 * 5.0 / 9),
            "degR", new Affine(5.0 / 9, 0));
    private static final double NAN = Double.NaN;

    static {
        Object[][] shortPrefixes = {{"da", 1e1}, {"y", 1e-24}, {"z", 1e-21}, {"a", 1e-18}, {"f", 1e-15}, {"p", 1e-12}, {"n", 1e-9}, {"µ", 1e-6}, {"μ", 1e-6},
                {"u", 1e-6}, {"m", 1e-3}, {"c", 1e-2}, {"d", 1e-1}, {"h", 1e2}, {"k", 1e3}, {"M", 1e6}, {"G", 1e9}, {"T", 1e12}, {"P", 1e15}, {"E", 1e18},
                {"Z", 1e21}, {"Y", 1e24}};
        Object[][] longPrefixes = {{"deca", 1e1}, {"deka", 1e1}, {"hecto", 1e2}, {"kilo", 1e3}, {"mega", 1e6}, {"giga", 1e9}, {"tera", 1e12}, {"peta", 1e15},
                {"exa", 1e18}, {"zetta", 1e21}, {"yotta", 1e24}, {"deci", 1e-1}, {"centi", 1e-2}, {"milli", 1e-3}, {"micro", 1e-6}, {"nano", 1e-9},
                {"pico", 1e-12}, {"femto", 1e-15}, {"atto", 1e-18}, {"zepto", 1e-21}, {"yocto", 1e-24}};
        for (Object[] p : shortPrefixes) PREFIXES.put((String) p[0], (Double) p[1]);
        for (Object[] p : longPrefixes) PREFIXES.put((String) p[0], (Double) p[1]);

        Dimension M = Dimension.base(0), L = Dimension.base(1), T = Dimension.base(2), I = Dimension.base(3),
                TH = Dimension.base(4), N = Dimension.base(5), J = Dimension.base(6), ONE = Dimension.NONE;
        Dimension force = M.multiply(L).divide(T.multiply(T));
        Dimension energy = force.multiply(L);
        Dimension power = energy.divide(T);
        Dimension charge = I.multiply(T);
        Dimension voltage = power.divide(I);
        Dimension pressure = force.divide(L.multiply(L));
        Dimension area = L.multiply(L);
        Dimension volume = area.multiply(L);
        Dimension flux = voltage.multiply(T);
        Dimension freq = ONE.divide(T);
        double pi = Math.PI, gallon = 3.785411784e-3, cubicFoot = 0.028316846592, ft = 0.3048, inch = 0.0254, au = 149597870700.0;

        // SI base (gram is the prefixable root of kg, so kg = 1000 g = 1 in SI)
        putP(M, 1e-3, "g", "gram", "gramme");
        putP(L, 1, "m", "meter", "metre");
        putP(T, 1, "s", "sec", "second");
        putP(I, 1, "A", "amp", "ampere");
        putP(TH, 1, "K", "kelvin");
        putP(N, 1, "mol", "mole");
        putP(J, 1, "cd", "candela");
        // dimensionless in SI: angles, solid angles, ratios
        putP(ONE, 1, "rad", "radian", "sr", "steradian", "Np", "neper");
        put(ONE, 1, "1");
        put(ONE, pi / 180, "deg", "degree", "°");
        put(ONE, pi / 10800, "arcmin");
        put(ONE, pi / 648000, "arcsec");
        put(ONE, 2 * pi, "rev", "turn");
        put(ONE, 0.01, "percent", "%");
        put(ONE, 1e-6, "ppm");
        put(ONE, 1e-9, "ppb");
        put(ONE, NAN, "dB", "bel");
        // SI derived
        putP(freq, 1, "Hz", "hertz", "Bq", "becquerel");
        putP(force, 1, "N", "newton");
        putP(force, 1e-5, "dyn", "dyne");
        putP(pressure, 1, "Pa", "pascal");
        putP(pressure, 1e5, "bar");
        putP(pressure, 101325.0 / 760, "Torr", "torr");
        putP(energy, 1, "J", "joule");
        putP(energy, 1.602176634e-19, "eV", "electronvolt");
        putP(energy, 4.184, "cal", "calorie");
        putP(energy, 1e-7, "erg");
        putP(power, 1, "W", "watt");
        putP(charge, 1, "C", "coulomb");
        putP(voltage, 1, "V", "volt");
        putP(charge.divide(voltage), 1, "F", "farad");
        putP(voltage.divide(I), 1, "ohm", "Ω", "Ohm");
        putP(I.divide(voltage), 1, "S", "siemens", "mho");
        putP(flux, 1, "Wb", "weber");
        putP(flux, 1e-8, "Mx", "maxwell");
        putP(flux.divide(area), 1, "T", "tesla");
        putP(flux.divide(area), 1e-4, "G", "gauss");
        putP(flux.divide(I), 1, "H", "henry");
        putP(J, 1, "lm", "lumen");
        putP(J.divide(area), 1, "lx", "lux");
        putP(energy.divide(M), 1, "Gy", "gray", "Sv", "sievert");
        putP(N.divide(T), 1, "kat", "katal");
        // accepted non-SI, CGS and common units
        putP(volume, 1e-3, "L", "l", "liter", "litre");
        put(volume, 1e-6, "cc");
        put(T, 60, "min", "minute");
        put(T, 3600, "h", "hr", "hour");
        put(T, 86400, "d", "day");
        put(T, 604800, "wk", "week");
        put(T, 31557600, "yr", "year");
        put(T, 1209600, "fortnight");
        putP(M, 1000, "t", "tonne");
        putP(M, 1.66053906660e-27, "Da", "u", "amu", "dalton");
        put(M, 0.45359237, "lb", "lbm");
        put(M, 0.028349523125, "oz");
        put(M, 14.593902937, "slug");
        put(M, NAN, "ton");
        put(M, 6.479891e-5, "grain");
        putP(energy, 3600, "Wh");
        put(energy, 1055.05585262, "BTU", "Btu");
        put(energy, NAN, "therm");
        put(pressure, 101325, "atm");
        put(pressure, 133.322387415, "mmHg");
        put(pressure, 3386.389, "inHg");
        put(pressure, 6894.757293168, "psi");
        put(pressure, 6894757.293168, "ksi");
        put(pressure, 98.0665, "cmH2O");
        put(L, inch, "in", "inch");
        put(L, ft, "ft", "foot", "feet");
        put(L, 0.9144, "yd", "yard");
        put(L, 1609.344, "mi", "mile");
        put(L, 1852, "nmi");
        put(L, 1e-10, "angstrom", "Å");
        put(L, au, "au", "AU");
        put(L, 9460730472580800.0, "ly");
        put(L, 2.54e-5, "thou");
        put(L, NAN, "mil");
        put(L, 1.8288, "fathom");
        putP(L, 3.0856775814913673e16, "pc", "parsec");
        put(area, 1e4, "ha");
        put(area, 1e-28, "barn");
        put(area, 4046.8564224, "acre");
        put(volume, gallon, "gal", "gallon");
        put(volume, gallon / 4, "qt", "quart");
        put(volume, gallon / 8, "pt", "pint");
        put(volume, gallon / 16, "cup");
        put(volume, gallon / 256, "tbsp");
        put(volume, gallon / 768, "tsp");
        put(power, 745.69987158227, "hp");
        put(power, 735.49875, "PS");
        put(force, 4.4482216152605, "lbf");
        put(force, 9.80665, "kgf");
        put(force, 0.138254954376, "pdl", "poundal");
        put(L.divide(T), 1852.0 / 3600, "kn", "knot");
        put(L.divide(T), 0.44704, "mph");
        put(L.divide(T), 1000.0 / 3600, "kph");
        put(freq, 2 * pi / 60, "rpm");
        put(freq, 3.7e10, "Ci", "curie");
        putP(M.divide(L.multiply(T)), 0.1, "P", "poise");
        putP(area.divide(T), 1e-4, "St", "stokes");
        // atomic, astronomy, radiation, magnetism
        put(L, 5.29177210903e-11, "a0", "bohr");
        put(L, 6.957e8, "Rsun", "R_sun");
        put(L, 6.3781e6, "Rearth", "R_earth");
        put(L, 5.0292, "rod");
        put(L, 201.168, "furlong");
        put(L, 20.1168, "chain");
        put(energy, 4.3597447222071e-18, "Eh", "hartree");
        put(energy, 2.1798723611035e-18, "Ry", "rydberg");
        put(energy, 4.1868e10, "toe");
        put(energy, 6.1178632e9, "boe");
        put(energy, 1.05505585262e18, "quad");
        put(power, 3516.8528420667, "ton_TR");
        put(M, 1.98841e30, "Msun", "M_sun");
        put(M, 5.9722e24, "Mearth", "M_earth");
        put(M, 1.89813e27, "Mjup", "M_jup");
        put(power, 3.828e26, "Lsun", "L_sun");
        put(M.divide(T.multiply(T)), 1e-26, "Jy");
        put(energy.divide(M), 0.01, "rem");
        put(energy.divide(M), 0.0093, "rep");
        put(I.divide(L), 1000 / (4 * pi), "Oe", "oersted");
        put(I, 10 / (4 * pi), "Gb", "gilbert");
        // information (the bit is the reference)
        putP(ONE, 1, "bit");
        putP(ONE, 8, "byte", "B");
        putP(ONE, 1 / Math.log(2), "nat");
        putP(freq, 1, "baud", "bps");
        // flow rates and compound aliases
        put(volume.divide(T), gallon / 60, "gpm");
        put(volume.divide(T), cubicFoot / 60, "cfm");
        put(volume.divide(T), 1e-3 / 60, "lpm");
        put(area, ft * ft, "sq_ft");
        put(area, inch * inch, "sq_in");
        put(area, 1609.344 * 1609.344, "sq_mi");
        put(area, 0.9144 * 0.9144, "sq_yd");
        put(volume, cubicFoot, "cu_ft");
        put(volume, inch * inch * inch, "cu_in");
        put(volume, 0.9144 * 0.9144 * 0.9144, "cu_yd");
        put(pressure, 249.08891, "inH2O", "inWC");
        put(pressure, 9.80665, "mmH2O");
        put(TH, 1, "degC", "°C");
        put(TH, 5.0 / 9, "degF", "°F", "degR");
    }

    private Units() {}

    private static void put(Dimension d, double scale, String... names) {
        for (String n : names) UNITS.put(n, new Unit(d, scale));
    }

    private static void putP(Dimension d, double scale, String... names) {
        put(d, scale, names);
        PREFIXABLE.addAll(Set.of(names));
    }

    /** Every registered unit name without prefixes (used by tests and by the unit listing). */
    static Set<String> names() {
        return java.util.Collections.unmodifiableSet(UNITS.keySet());
    }

    static boolean acceptsPrefixes(String name) {
        return PREFIXABLE.contains(name);
    }

    private static final Map<String, String> AMBIGUOUS = Map.of(
            "ton", "a ton is 1000 kg (metric; use 't' or 'tonne'), 907.18 kg (short) or 1016.05 kg (long); use 't' or 'lb'",
            "therm", "a therm is 105.48 MJ (US) or 105.51 MJ (EC); use 'J' or 'BTU'",
            "mil", "a mil is 1/1000 inch (use 'thou') or a milliradian, depending on the field; use 'thou' or 'mrad'",
            "dB", "decibels are logarithmic and have no fixed size",
            "bel", "bels are logarithmic and have no fixed size");

    /** Why a unit has no single size, or null. */
    static String ambiguity(String name) {
        return AMBIGUOUS.get(name);
    }

    /** The affine temperature scale named exactly by this unit string ("degC", "K", ...), or null. */
    static Affine affine(String unit) {
        return AFFINE.get(unit.trim());
    }

    /**
     * Resolves a symbol such as "kg", "mm", "kPa", "eV" or "kilometers"; exact names win over prefix splits ("min", "cd").
     * Prefixes only apply to units that accept them (not "min", "ft", "psi"...).
     */
    static Unit resolve(String symbol) {
        Unit u = resolveSingular(symbol);
        if (u == null && symbol.length() >= 5 && symbol.endsWith("s") && Character.isLowerCase(symbol.charAt(0))) u = resolveSingular(symbol.substring(0, symbol.length() - 1));
        return u;
    }

    private static Unit resolveSingular(String symbol) {
        Unit exact = UNITS.get(symbol);
        if (exact != null) return exact;
        for (Map.Entry<String, Double> p : PREFIXES.entrySet()) {
            String prefix = p.getKey();
            if (symbol.length() > prefix.length() && symbol.startsWith(prefix)) {
                String rest = symbol.substring(prefix.length());
                if (PREFIXABLE.contains(rest)) {
                    Unit base = UNITS.get(rest);
                    return new Unit(base.dim(), base.scale() * p.getValue());
                }
            }
        }
        return null;
    }
}
