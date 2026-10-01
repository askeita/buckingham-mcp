package io.github.askeita.buckingham;

import java.util.HashMap;
import java.util.Map;

/** Common names of physical quantities for a dimension, used to make feedback readable ("[L][T]^-1 (m/s, velocity)"). */
final class Quantities {
    private static final Map<Dimension, String> NAMES = new HashMap<>();

    static {
        // name, then the exponents of M, L, T, I, Θ, N, J
        q("mass", 1, 0, 0, 0, 0, 0, 0);
        q("length", 0, 1, 0, 0, 0, 0, 0);
        q("time", 0, 0, 1, 0, 0, 0, 0);
        q("electric current", 0, 0, 0, 1, 0, 0, 0);
        q("temperature", 0, 0, 0, 0, 1, 0, 0);
        q("amount of substance", 0, 0, 0, 0, 0, 1, 0);
        q("luminous intensity or luminous flux", 0, 0, 0, 0, 0, 0, 1);
        q("area", 0, 2, 0, 0, 0, 0, 0);
        q("volume", 0, 3, 0, 0, 0, 0, 0);
        q("wavenumber or curvature", 0, -1, 0, 0, 0, 0, 0);
        q("velocity", 0, 1, -1, 0, 0, 0, 0);
        q("acceleration", 0, 1, -2, 0, 0, 0, 0);
        q("jerk", 0, 1, -3, 0, 0, 0, 0);
        q("frequency or angular velocity", 0, 0, -1, 0, 0, 0, 0);
        q("angular acceleration", 0, 0, -2, 0, 0, 0, 0);
        q("momentum or impulse", 1, 1, -1, 0, 0, 0, 0);
        q("force", 1, 1, -2, 0, 0, 0, 0);
        q("energy, work or torque", 1, 2, -2, 0, 0, 0, 0);
        q("power", 1, 2, -3, 0, 0, 0, 0);
        q("pressure, stress or energy density", 1, -1, -2, 0, 0, 0, 0);
        q("power density", 1, -1, -3, 0, 0, 0, 0);
        q("density", 1, -3, 0, 0, 0, 0, 0);
        q("specific volume", -1, 3, 0, 0, 0, 0, 0);
        q("mass flow rate", 1, 0, -1, 0, 0, 0, 0);
        q("volumetric flow rate", 0, 3, -1, 0, 0, 0, 0);
        q("dynamic viscosity", 1, -1, -1, 0, 0, 0, 0);
        q("kinematic viscosity or diffusivity", 0, 2, -1, 0, 0, 0, 0);
        q("angular momentum or action", 1, 2, -1, 0, 0, 0, 0);
        q("moment of inertia", 1, 2, 0, 0, 0, 0, 0);
        q("surface tension or spring constant", 1, 0, -2, 0, 0, 0, 0);
        q("specific energy or absorbed dose", 0, 2, -2, 0, 0, 0, 0);
        q("energy flux or irradiance", 1, 0, -3, 0, 0, 0, 0);
        q("compressibility", -1, 1, 2, 0, 0, 0, 0);
        q("gravitational constant", -1, 3, -2, 0, 0, 0, 0);
        q("electric charge", 0, 0, 1, 1, 0, 0, 0);
        q("voltage", 1, 2, -3, -1, 0, 0, 0);
        q("resistance", 1, 2, -3, -2, 0, 0, 0);
        q("conductance", -1, -2, 3, 2, 0, 0, 0);
        q("capacitance", -1, -2, 4, 2, 0, 0, 0);
        q("inductance", 1, 2, -2, -2, 0, 0, 0);
        q("magnetic flux", 1, 2, -2, -1, 0, 0, 0);
        q("magnetic flux density", 1, 0, -2, -1, 0, 0, 0);
        q("electric field", 1, 1, -3, -1, 0, 0, 0);
        q("current density", 0, -2, 0, 1, 0, 0, 0);
        q("charge density", 0, -3, 1, 1, 0, 0, 0);
        q("permittivity", -1, -3, 4, 2, 0, 0, 0);
        q("permeability", 1, 1, -2, -2, 0, 0, 0);
        q("heat capacity or entropy", 1, 2, -2, 0, -1, 0, 0);
        q("specific heat capacity", 0, 2, -2, 0, -1, 0, 0);
        q("thermal conductivity", 1, 1, -3, 0, -1, 0, 0);
        q("thermal expansion coefficient", 0, 0, 0, 0, -1, 0, 0);
        q("molar mass", 1, 0, 0, 0, 0, -1, 0);
        q("amount concentration", 0, -3, 0, 0, 0, 1, 0);
        q("molar energy or chemical potential", 1, 2, -2, 0, 0, -1, 0);
        q("molar heat capacity or molar entropy", 1, 2, -2, 0, -1, -1, 0);
        q("catalytic activity", 0, 0, -1, 0, 0, 1, 0);
        q("illuminance", 0, -2, 0, 0, 0, 0, 1);
    }

    private Quantities() {}

    private static void q(String name, int m, int l, int t, int i, int th, int n, int j) {
        int[] e = {m, l, t, i, th, n, j};
        Rational[] r = new Rational[7];
        for (int k = 0; k < 7; k++) r[k] = Rational.of(e[k]);
        if (NAMES.putIfAbsent(Dimension.of(r), name) != null) throw new IllegalStateException("Duplicate dimension for " + name);
    }

    /** A common name for the dimension ("velocity"), "dimensionless", or null when there is none. */
    static String name(Dimension d) {
        return d.isDimensionless() ? "dimensionless" : NAMES.get(d);
    }
}
