package io.github.askeita.buckingham;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import io.github.askeita.buckingham.DimensionalException.Kind;

/** Buckingham π theorem: finds a set of independent dimensionless groups of a list of variables, with exact rational exponents. */
public final class DimensionlessGroups {
    static final int MAX_VARIABLES = 50;

    /** One dimensionless group: a product of powers of the variables. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Group(
            @JsonProperty("expression") String expression,
            @JsonProperty("exponents") Map<String, String> exponents) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Result(
            @JsonProperty("status") String status,
            @JsonProperty("number_of_variables") Integer numberOfVariables,
            @JsonProperty("rank") Integer rank,
            @JsonProperty("number_of_groups") Integer numberOfGroups,
            @JsonProperty("repeating_variables") List<String> repeatingVariables,
            @JsonProperty("groups") List<Group> groups,
            @JsonProperty("feedback") String feedback,
            @JsonProperty("warnings") List<String> warnings) {

        static Result error(DimensionalException e) {
            return new Result(e.kind().name(), null, null, null, null, null, e.getMessage(), null);
        }
    }

    private DimensionlessGroups() {}

    /**
     * @param variables   variable name to unit, in priority order: earlier variables are preferred as repeating variables
     * @param repeating   optional explicit repeating variables (must be independent and as many as the rank of the dimension matrix)
     * @param dependent   optional variable to solve for; it is never a repeating variable, so it appears in exactly one group
     */
    public static Result find(Map<String, String> variables, List<String> repeating, String dependent) {
        try {
            return compute(variables == null ? Map.of() : variables, repeating == null ? List.of() : repeating, dependent);
        } catch (DimensionalException e) {
            return Result.error(e);
        } catch (ArithmeticException e) {
            return Result.error(new DimensionalException(Kind.INVALID_OPERATION, "The dimension exponents are too large to be handled exactly."));
        }
    }

    private static Result compute(Map<String, String> declared, List<String> repeatingRequest, String dependentRequest) {
        if (declared.isEmpty()) throw new DimensionalException(Kind.SYNTAX, "Provide at least one variable.");
        if (declared.size() > MAX_VARIABLES) throw new DimensionalException(Kind.SYNTAX, "Too many variables (limit: " + MAX_VARIABLES + ").");
        Map<String, String> units = Notation.canonicalVariables(declared);
        List<String> names = new ArrayList<>(units.keySet());
        if (names.size() != declared.size()) throw new DimensionalException(Kind.SYNTAX, "Two variable names denote the same symbol after normalisation (Greek letters, subscripts).");
        Map<String, Dimension> dims = new LinkedHashMap<>();
        for (String n : names) dims.put(n, Analyzer.parseUnit(n, units.get(n)).dim());

        String dependent = dependentRequest == null || dependentRequest.isBlank() ? null : Notation.canonicalName(dependentRequest);
        if (dependent != null && !dims.containsKey(dependent)) {
            throw new DimensionalException(Kind.UNKNOWN_VARIABLE, "The dependent variable '" + dependent + "' is not among the variables.");
        }
        List<String> explicit = new ArrayList<>();
        for (String r : repeatingRequest) {
            String name = Notation.canonicalName(r);
            if (!dims.containsKey(name)) throw new DimensionalException(Kind.UNKNOWN_VARIABLE, "The repeating variable '" + name + "' is not among the variables.");
            if (explicit.contains(name)) throw new DimensionalException(Kind.SYNTAX, "The repeating variable '" + name + "' is listed twice.");
            if (name.equals(dependent)) throw new DimensionalException(Kind.INVALID_OPERATION, "The dependent variable '" + name + "' cannot also be a repeating variable.");
            explicit.add(name);
        }

        int rank = rank(names.stream().map(n -> column(dims.get(n))).toList());
        List<String> repeating = explicit.isEmpty() ? chooseRepeating(names, dims, dependent, rank) : checkRepeating(explicit, dims, rank);

        List<Group> groups = new ArrayList<>();
        for (Rational[] exponents : groupExponents(names, dims, repeating)) groups.add(toGroup(names, exponents, dims));

        List<String> warnings = new ArrayList<>();
        long dimensionless = names.stream().filter(n -> dims.get(n).isDimensionless()).count();
        if (dimensionless > 0) warnings.add(dimensionless + " variable(s) are already dimensionless and form groups by themselves.");
        String feedback = groups.isEmpty()
                ? "No dimensionless group exists: the " + names.size() + " variable(s) are dimensionally independent (rank " + rank + "), so the relation cannot be reduced."
                : names.size() + " variables with a dimension matrix of rank " + rank + " give " + groups.size() + " independent dimensionless group(s) (Buckingham π theorem)"
                        + (repeating.isEmpty() ? "." : ", using " + String.join(", ", repeating) + " as repeating variables.")
                        + " Groups are not unique: any product of powers of the groups is also dimensionless, and other repeating variables give other sets.";
        return new Result("ok", names.size(), rank, groups.size(), repeating, groups, feedback, warnings.isEmpty() ? null : warnings);
    }

    /** Cap on the number of candidate repeating sets examined; beyond it the first independent variables in the given order are used. */
    private static final int MAX_CANDIDATE_SETS = 3000;

    /**
     * Picks the repeating variables: among independent sets of the right size, the first one (in the order the variables were given)
     * whose groups have the fewest fractional exponents.
     */
    private static List<String> chooseRepeating(List<String> names, Map<String, Dimension> dims, String dependent, int rank) {
        List<String> candidates = names.stream().filter(n -> !n.equals(dependent) && !dims.get(n).isDimensionless()).toList();
        List<String> greedy = new ArrayList<>();
        List<Rational[]> columns = new ArrayList<>();
        for (String n : candidates) {
            if (greedy.size() == rank) break;
            columns.add(column(dims.get(n)));
            if (rank(columns) > greedy.size()) greedy.add(n);
            else columns.remove(columns.size() - 1);
        }
        if (greedy.size() < rank) {
            throw new DimensionalException(Kind.INVALID_OPERATION, "The dependent variable '" + dependent + "' carries a dimension that no other variable has, "
                    + "so no set of " + rank + " independent repeating variables exists without it.");
        }
        if (rank == 0 || combinations(candidates.size(), rank) > MAX_CANDIDATE_SETS) return greedy;

        List<String> best = greedy;
        long bestScore = score(names, dims, greedy);
        if (bestScore == 0) return greedy;
        int[] idx = new int[rank];
        for (int i = 0; i < rank; i++) idx[i] = i;
        while (true) {
            List<String> set = new ArrayList<>();
            for (int i : idx) set.add(candidates.get(i));
            if (rank(set.stream().map(n -> column(dims.get(n))).toList()) == rank) {
                long score = score(names, dims, set);
                if (score < bestScore) { best = set; bestScore = score; }
                if (bestScore == 0) break;
            }
            int k = rank - 1;
            while (k >= 0 && idx[k] == candidates.size() - rank + k) k--;
            if (k < 0) break;
            idx[k]++;
            for (int j = k + 1; j < rank; j++) idx[j] = idx[j - 1] + 1;
        }
        return best;
    }

    private static long combinations(int n, int k) {
        long c = 1;
        for (int i = 1; i <= k; i++) {
            c = c * (n - k + i) / i;
            if (c > MAX_CANDIDATE_SETS) return c;
        }
        return c;
    }

    /** Number of fractional exponents over all groups; lower is better. */
    private static long score(List<String> names, Map<String, Dimension> dims, List<String> repeating) {
        long fractional = 0;
        for (Rational[] exponents : groupExponents(names, dims, repeating)) for (Rational e : exponents) if (e.den() != 1) fractional++;
        return fractional;
    }

    /** For each non-repeating variable, its group: that variable to the power 1 times the repeating variables to the powers that cancel its dimensions. */
    private static List<Rational[]> groupExponents(List<String> names, Map<String, Dimension> dims, List<String> repeating) {
        List<Rational[]> basis = repeating.stream().map(n -> column(dims.get(n))).toList();
        List<Rational[]> result = new ArrayList<>();
        for (String name : names) {
            if (repeating.contains(name)) continue;
            Rational[] exponents = new Rational[names.size()];
            java.util.Arrays.fill(exponents, Rational.ZERO);
            exponents[names.indexOf(name)] = Rational.ONE;
            if (!basis.isEmpty()) {
                Rational[] negated = column(dims.get(name));
                for (int i = 0; i < negated.length; i++) negated[i] = negated[i].negate();
                Rational[] solution = solve(basis, negated);
                for (int k = 0; k < repeating.size(); k++) exponents[names.indexOf(repeating.get(k))] = solution[k];
            }
            result.add(exponents);
        }
        return result;
    }

    private static List<String> checkRepeating(List<String> explicit, Map<String, Dimension> dims, int rank) {
        if (explicit.size() != rank) {
            throw new DimensionalException(Kind.INVALID_OPERATION, "Exactly " + rank + " repeating variables are needed (the rank of the dimension matrix) but " + explicit.size() + " were given.");
        }
        if (rank(explicit.stream().map(n -> column(dims.get(n))).toList()) != rank) {
            throw new DimensionalException(Kind.INVALID_OPERATION, "The repeating variables " + String.join(", ", explicit) + " are not dimensionally independent; "
                    + "choose " + rank + " variables whose dimensions cannot be built from one another.");
        }
        return explicit;
    }

    private static Group toGroup(List<String> names, Rational[] exponents, Map<String, Dimension> dims) {
        Dimension total = Dimension.NONE;
        Map<String, String> shown = new LinkedHashMap<>();
        List<String> num = new ArrayList<>(), den = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            Rational e = exponents[i];
            if (e.isZero()) continue;
            total = total.multiply(dims.get(names.get(i)).pow(e));
            shown.put(names.get(i), e.den() == 1 ? Long.toString(e.num()) : e.num() + "/" + e.den());
            Rational abs = e.signum() < 0 ? e.negate() : e;
            (e.signum() > 0 ? num : den).add(abs.equals(Rational.ONE) ? names.get(i) : names.get(i) + "^" + abs.pretty());
        }
        if (!total.isDimensionless()) throw new IllegalStateException("internal error: group is not dimensionless (" + total + ")");
        String top = num.isEmpty() ? "1" : String.join("*", num);
        String expression = den.isEmpty() ? top : top + "/" + (den.size() > 1 ? "(" + String.join("*", den) + ")" : den.get(0));
        return new Group(expression, shown);
    }

    private static Rational[] column(Dimension d) {
        Rational[] c = new Rational[7];
        for (int i = 0; i < 7; i++) c[i] = d.exponent(i);
        return c;
    }

    /** Rank of the matrix whose columns are given, by exact Gaussian elimination. */
    static int rank(List<Rational[]> columns) {
        int cols = columns.size();
        Rational[][] m = new Rational[7][cols];
        for (int c = 0; c < cols; c++) for (int r = 0; r < 7; r++) m[r][c] = columns.get(c)[r];
        return reduce(m, cols, null);
    }

    /** Solves basis * x = rhs for linearly independent basis columns; rhs must lie in their span. */
    private static Rational[] solve(List<Rational[]> basis, Rational[] rhs) {
        int cols = basis.size();
        Rational[][] m = new Rational[7][cols + 1];
        for (int c = 0; c < cols; c++) for (int r = 0; r < 7; r++) m[r][c] = basis.get(c)[r];
        for (int r = 0; r < 7; r++) m[r][cols] = rhs[r];
        int[] pivotRows = new int[cols];
        reduce(m, cols, pivotRows);
        Rational[] x = new Rational[cols];
        for (int c = 0; c < cols; c++) x[c] = m[pivotRows[c]][cols];
        for (int r = 0; r < 7; r++) {
            boolean isPivot = false;
            for (int p : pivotRows) if (p == r) isPivot = true;
            if (!isPivot && !m[r][cols].isZero()) throw new IllegalStateException("internal error: variable is outside the span of the repeating variables");
        }
        return x;
    }

    /** Reduced row echelon form over the first {@code pivotColumns} columns; records the pivot row of each column. Returns the rank. */
    private static int reduce(Rational[][] m, int pivotColumns, int[] pivotRows) {
        int row = 0, width = m[0].length;
        for (int col = 0; col < pivotColumns && row < m.length; col++) {
            int p = -1;
            for (int r = row; r < m.length; r++) if (!m[r][col].isZero()) { p = r; break; }
            if (p < 0) continue;
            Rational[] swap = m[p]; m[p] = m[row]; m[row] = swap;
            Rational pivot = m[row][col];
            Rational inverse = new Rational(pivot.den(), pivot.num());
            for (int c = 0; c < width; c++) m[row][c] = m[row][c].mul(inverse);
            for (int r = 0; r < m.length; r++) {
                if (r == row || m[r][col].isZero()) continue;
                Rational f = m[r][col];
                for (int c = 0; c < width; c++) m[r][c] = m[r][c].sub(f.mul(m[row][c]));
            }
            if (pivotRows != null) pivotRows[col] = row;
            row++;
        }
        return row;
    }
}
