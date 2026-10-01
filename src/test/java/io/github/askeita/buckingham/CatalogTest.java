package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class CatalogTest {
    private static List<String> names(Catalog.Result r) {
        return r.units().stream().map(Catalog.UnitEntry::name).toList();
    }

    @Test void searchByNameFindsExactMatchFirst() {
        Catalog.Result r = Catalog.search("bar", null, null);
        assertEquals("ok", r.status());
        assertEquals("bar", r.units().get(0).name());
        assertTrue(r.units().get(0).acceptsPrefixes());
        assertEquals(1e5, r.units().get(0).sizeInSi(), 1e-6);
    }

    @Test void searchByQuantityName() {
        List<String> n = names(Catalog.search("pressure", null, null));
        assertTrue(n.containsAll(List.of("Pa", "bar", "atm", "mmHg", "psi")), n.toString());
        assertTrue(names(Catalog.search("energy", null, 500)).containsAll(List.of("J", "eV", "Wh", "cal")));
    }

    @Test void prefixedSymbolsAreResolvedOnDemand() {
        Catalog.Result r = Catalog.search("kPa", null, null);
        assertEquals(List.of("kPa"), names(r));
        assertEquals(1000, r.units().get(0).sizeInSi(), 1e-9);
        assertEquals("[M][L]^-1[T]^-2", r.units().get(0).dimensions());
        assertTrue(names(Catalog.search("GeV", null, null)).contains("GeV"));
        assertTrue(Catalog.search("zzzz", null, null).units().isEmpty());
    }

    @Test void filterByDimension() {
        Catalog.Result r = Catalog.search("", "kg*m^2/s^2", 500);
        assertTrue(names(r).containsAll(List.of("J", "eV", "erg", "cal")));
        assertFalse(names(r).contains("Pa"));
        assertTrue(r.constants().isEmpty());
        assertEquals(List.of("hbar", "h_planck"), Catalog.search("", "J*s", null).constants().stream().map(Catalog.ConstantEntry::name).sorted(java.util.Comparator.reverseOrder()).toList());
        assertEquals(names(Catalog.search("", "N/m^2", 500)), names(Catalog.search("", "Pa", 500)));
    }

    @Test void constantsAreSearchableByDescription() {
        Catalog.Result r = Catalog.search("boltzmann", null, null);
        assertEquals(List.of("kB", "k_B", "sigma_SB").stream().sorted().toList(), r.constants().stream().map(Catalog.ConstantEntry::name).sorted().toList());
        assertEquals("J/K", r.constants().stream().filter(c -> c.name().equals("k_B")).findFirst().orElseThrow().unit());
    }

    @Test void ambiguousUnitsAreFlagged() {
        Catalog.UnitEntry ton = Catalog.search("ton", null, null).units().stream().filter(u -> u.name().equals("ton")).findFirst().orElseThrow();
        assertNull(ton.sizeInSi());
        assertNotNull(ton.note());
    }

    @Test void limitAndTotals() {
        Catalog.Result r = Catalog.search("", null, 5);
        assertEquals(5, r.units().size());
        assertTrue(r.totalUnits() > 200);
        assertEquals(Units.names().size(), r.totalUnits());
        assertTrue(r.feedback().contains("showing at most 5"));
        assertEquals("SYNTAX", Catalog.search("", null, 0).status());
        assertEquals("SYNTAX", Catalog.search("", null, Catalog.MAX_LIMIT + 1).status());
        assertEquals("ok", Catalog.search("", null, Catalog.MAX_LIMIT).status());
    }

    @Test void everyListedEntryIsConsistentWithTheParser() {
        for (Catalog.UnitEntry e : Catalog.search("", null, Catalog.MAX_LIMIT).units()) {
            Unit u = Analyzer.parseUnit("x", e.name());
            assertEquals(u.dim().toBracketString(), e.dimensions(), e.name());
            if (e.sizeInSi() != null) assertEquals(u.scale(), e.sizeInSi(), 0, e.name());
        }
        for (Catalog.ConstantEntry c : Catalog.search("", null, Catalog.MAX_LIMIT).constants()) {
            assertEquals(Analyzer.parseUnit(c.name(), c.unit()).dim().toBracketString(), c.dimensions(), c.name());
        }
    }

    @Test void badDimensionIsReported() {
        assertEquals("UNKNOWN_UNIT", Catalog.search("", "zorkmids", null).status());
        assertEquals("UNKNOWN_UNIT", Catalog.search("", "m\\", null).status());
        assertEquals("ok", Catalog.search(null, "  ", null).status());
    }
}
