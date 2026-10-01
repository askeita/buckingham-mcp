package io.github.askeita.buckingham;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import io.github.askeita.buckingham.DimensionalException.Kind;

/** Lists and searches the unit symbols and physical constants the server understands. */
public final class Catalog {
    static final int DEFAULT_LIMIT = 40, MAX_LIMIT = 500;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record UnitEntry(
            @JsonProperty("name") String name,
            @JsonProperty("dimensions") String dimensions,
            @JsonProperty("si_units") String siUnits,
            @JsonProperty("quantity") String quantity,
            @JsonProperty("size_in_si") Double sizeInSi,
            @JsonProperty("accepts_prefixes") boolean acceptsPrefixes,
            @JsonProperty("note") String note) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ConstantEntry(
            @JsonProperty("name") String name,
            @JsonProperty("description") String description,
            @JsonProperty("unit") String unit,
            @JsonProperty("dimensions") String dimensions,
            @JsonProperty("quantity") String quantity) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Result(
            @JsonProperty("status") String status,
            @JsonProperty("units") List<UnitEntry> units,
            @JsonProperty("constants") List<ConstantEntry> constants,
            @JsonProperty("total_units") Integer totalUnits,
            @JsonProperty("total_constants") Integer totalConstants,
            @JsonProperty("feedback") String feedback) {

        static Result error(DimensionalException e) {
            return new Result(e.kind().name(), null, null, null, null, e.getMessage());
        }
    }

    private Catalog() {}

    /**
     * @param query     case-insensitive text matched against unit names, constant names and descriptions, and quantity names such as "pressure"; may be empty
     * @param dimension optional unit expression (for example "kg/(m*s^2)"): only entries with exactly these dimensions are returned
     * @param limit     maximum number of units and of constants returned; null for the default
     */
    public static Result search(String query, String dimension, Integer limit) {
        try {
            return doSearch(query == null ? "" : query.trim(), dimension == null || dimension.isBlank() ? null : dimension, limit);
        } catch (DimensionalException e) {
            return Result.error(e);
        } catch (ArithmeticException e) {
            return Result.error(Analyzer.OVERFLOW);
        }
    }

    private static Result doSearch(String query, String dimension, Integer limit) {
        if (limit != null && (limit < 1 || limit > MAX_LIMIT)) throw new DimensionalException(Kind.SYNTAX, "'limit' must be between 1 and " + MAX_LIMIT + ".");
        int max = limit == null ? DEFAULT_LIMIT : limit;
        Dimension wanted = dimension == null ? null : Analyzer.parseUnit("dimension", dimension).dim();
        String q = query.toLowerCase(Locale.ROOT);

        List<UnitEntry> units = new ArrayList<>();
        for (String name : Units.names()) units.add(unitEntry(name));
        if (!q.isEmpty() && Units.names().stream().noneMatch(n -> n.equals(query)) && Units.resolve(query) != null) units.add(unitEntry(query));
        units.removeIf(e -> !matchesUnit(e, q) || wanted != null && !dimensionOf(e).equals(wanted));
        units.sort(order(q, UnitEntry::name));

        List<ConstantEntry> constants = new ArrayList<>();
        for (Map.Entry<String, Constants.Constant> c : Constants.all().entrySet()) constants.add(constantEntry(c.getKey(), c.getValue()));
        constants.removeIf(e -> !matchesConstant(e, q) || wanted != null && !constantDimension(e).equals(wanted));
        constants.sort(order(q, ConstantEntry::name));

        int totalUnits = units.size(), totalConstants = constants.size();
        String feedback = totalUnits + " unit(s) and " + totalConstants + " constant(s) match"
                + (totalUnits > max || totalConstants > max ? "; showing at most " + max + " of each (narrow the query or raise 'limit')." : ".")
                + " Prefixes (k, m, µ, M, … or kilo, milli, …) apply to the entries with accepts_prefixes. size_in_si is the size of the unit in SI units; "
                + "it is absent for units without a single size (ton, therm, mil, dB).";
        return new Result("ok", units.stream().limit(max).toList(), constants.stream().limit(max).toList(), totalUnits, totalConstants, feedback);
    }

    private static <T> Comparator<T> order(String q, java.util.function.Function<T, String> name) {
        return Comparator.<T>comparingInt(e -> {
            String n = name.apply(e).toLowerCase(Locale.ROOT);
            return n.equals(q) ? 0 : !q.isEmpty() && n.startsWith(q) ? 1 : 2;
        }).thenComparing(name, String.CASE_INSENSITIVE_ORDER);
    }

    static UnitEntry unitEntry(String name) {
        Unit u = Units.resolve(name);
        String ambiguity = Units.ambiguity(name);
        return new UnitEntry(name, u.dim().toBracketString(), u.dim().toSiString(), Quantities.name(u.dim()),
                u.hasScale() ? u.scale() : null, Units.acceptsPrefixes(name), ambiguity);
    }

    static ConstantEntry constantEntry(String name, Constants.Constant c) {
        Dimension d = Analyzer.parseUnit(name, c.unit()).dim();
        return new ConstantEntry(name, c.description(), c.unit(), d.toBracketString(), Quantities.name(d));
    }

    private static Dimension dimensionOf(UnitEntry e) {
        return Units.resolve(e.name()).dim();
    }

    private static Dimension constantDimension(ConstantEntry e) {
        return Analyzer.parseUnit(e.name(), e.unit()).dim();
    }

    private static boolean matchesUnit(UnitEntry e, String q) {
        return q.isEmpty() || e.name().toLowerCase(Locale.ROOT).contains(q) || e.quantity() != null && e.quantity().contains(q)
                || e.siUnits().toLowerCase(Locale.ROOT).equals(q);
    }

    private static boolean matchesConstant(ConstantEntry e, String q) {
        return q.isEmpty() || e.name().toLowerCase(Locale.ROOT).contains(q) || e.description().toLowerCase(Locale.ROOT).contains(q)
                || e.quantity() != null && e.quantity().contains(q);
    }
}
