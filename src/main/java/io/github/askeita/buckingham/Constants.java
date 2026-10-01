package io.github.askeita.buckingham;

import java.util.Map;

/**
 * Physical constants that may be left undeclared in "variables". Only unambiguous names are listed:
 * single letters such as c, h, k or G are deliberately excluded because they usually denote ordinary variables.
 */
final class Constants {
    record Constant(String description, String unit) {}

    private static final Map<String, Constant> TABLE = Map.ofEntries(
            Map.entry("c_0", new Constant("speed of light in vacuum", "m/s")),
            Map.entry("c0", new Constant("speed of light in vacuum", "m/s")),
            Map.entry("h_planck", new Constant("Planck constant", "J*s")),
            Map.entry("hbar", new Constant("reduced Planck constant", "J*s")),
            Map.entry("k_B", new Constant("Boltzmann constant", "J/K")),
            Map.entry("kB", new Constant("Boltzmann constant", "J/K")),
            Map.entry("N_A", new Constant("Avogadro constant", "1/mol")),
            Map.entry("R_gas", new Constant("molar gas constant", "J/(mol*K)")),
            Map.entry("G_N", new Constant("Newtonian gravitational constant", "m^3/(kg*s^2)")),
            Map.entry("g_0", new Constant("standard gravity", "m/s^2")),
            Map.entry("sigma_SB", new Constant("Stefan-Boltzmann constant", "W/(m^2*K^4)")),
            Map.entry("epsilon_0", new Constant("vacuum permittivity", "F/m")),
            Map.entry("eps0", new Constant("vacuum permittivity", "F/m")),
            Map.entry("mu_0", new Constant("vacuum permeability", "H/m")),
            Map.entry("mu0", new Constant("vacuum permeability", "H/m")),
            Map.entry("e_charge", new Constant("elementary charge", "C")),
            Map.entry("m_e", new Constant("electron mass", "kg")),
            Map.entry("m_p", new Constant("proton mass", "kg")),
            Map.entry("m_n", new Constant("neutron mass", "kg")),
            Map.entry("a_0", new Constant("Bohr radius", "m")),
            Map.entry("F_faraday", new Constant("Faraday constant", "C/mol")),
            Map.entry("Z_0", new Constant("impedance of free space", "ohm")),
            Map.entry("alpha_fs", new Constant("fine-structure constant", "1")));

    private Constants() {}

    static Constant get(String name) {
        return TABLE.get(name);
    }

    /** All constants by name, in alphabetical order. */
    static Map<String, Constant> all() {
        return new java.util.TreeMap<>(TABLE);
    }
}
