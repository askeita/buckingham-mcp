package io.github.askeita.buckingham;

import java.io.IOException;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.modelcontextprotocol.json.McpJsonDefaults;

/** Command-line front end. Exit code 0 on success (balanced, groups found), 1 otherwise, 2 on usage errors. */
final class Cli {
    static final String USAGE = """
            Usage:
              buckingham-mcp                                   start the MCP server on stdio
              buckingham-mcp check <equation> [var=unit ...] [--json]
              buckingham-mcp dimensions <expression> [var=unit ...] [--json]
              buckingham-mcp groups var=unit ... [--repeating a,b,c] [--dependent x] [--json]
              buckingham-mcp convert <value> <from> <to> [--json]
              buckingham-mcp units [query] [--dimension unit] [--limit n] [--json]
              buckingham-mcp --version
              buckingham-mcp --help

            Examples:
              buckingham-mcp check "E = m * c^2" E=J m=kg c=m/s
              buckingham-mcp dimensions "m*v^2/2" m=kg v=m/s
              buckingham-mcp groups rho=kg/m^3 v=m/s L=m mu=Pa*s
              buckingham-mcp convert 100 degC K
              buckingham-mcp convert 60 km/h m/s
              buckingham-mcp units pressure
              buckingham-mcp units --dimension "kg*m^2/s^2"
            """;

    private Cli() {}

    static boolean handles(String[] args) {
        return args.length > 0;
    }

    /** Parsed command line: positional arguments, name=unit assignments and options. */
    private record Args(List<String> positional, Map<String, String> variables, boolean json, List<String> repeating, String dependent) {}

    private static final class UsageException extends Exception {
        UsageException(String message) { super(message); }
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        if (args[0].equals("--version") || args[0].equals("-V")) {
            out.println("buckingham-mcp " + Version.get());
            return 0;
        }
        if (args[0].equals("--help") || args[0].equals("-h") || args[0].equals("help")) {
            out.print(USAGE);
            return 0;
        }
        try {
            return switch (args[0]) {
                case "check" -> check(parse(args, 1, 1), out, err);
                case "dimensions" -> dimensions(parse(args, 1, 1), out, err);
                case "groups" -> groups(parse(args, 1, 0), out, err);
                case "convert" -> convert(parse(args, 1, 3), out, err);
                case "units" -> units(args, out, err);
                default -> throw new UsageException(null);
            };
        } catch (UsageException e) {
            if (e.getMessage() != null) err.println(e.getMessage());
            err.print(USAGE);
            return 2;
        }
    }

    /** {@code positionals} leading arguments are taken verbatim (for example the equation); the remaining ones must be name=unit or options. */
    private static Args parse(String[] args, int from, int positionals) throws UsageException {
        List<String> positional = new ArrayList<>();
        Map<String, String> variables = new LinkedHashMap<>();
        List<String> repeating = new ArrayList<>();
        String dependent = null;
        boolean json = false;
        for (int i = from; i < args.length; i++) {
            String a = args[i];
            if (positional.size() < positionals) {
                positional.add(a);
            } else if (a.equals("--json")) {
                json = true;
            } else if (a.equals("--repeating") || a.equals("--dependent")) {
                if (++i >= args.length) throw new UsageException("Option " + a + " needs a value.");
                if (a.equals("--dependent")) dependent = args[i];
                else Arrays.stream(args[i].split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(repeating::add);
            } else {
                int eq = a.indexOf('=');
                if (eq <= 0 || eq == a.length() - 1) throw new UsageException("Invalid variable '" + a + "': expected name=unit (for example m=kg).");
                variables.put(a.substring(0, eq).trim(), a.substring(eq + 1).trim());
            }
        }
        if (positional.size() < positionals) throw new UsageException(null);
        return new Args(positional, variables, json, repeating, dependent);
    }

    private static int check(Args a, PrintStream out, PrintStream err) {
        ValidationResult r = Analyzer.validate(a.positional().get(0), a.variables());
        if (a.json()) {
            if (!printJson(r, out, err)) return 2;
        } else {
            print(r, out);
        }
        return r.isBalanced() ? 0 : 1;
    }

    private static int dimensions(Args a, PrintStream out, PrintStream err) {
        ExpressionResult r = Analyzer.dimensionsOf(a.positional().get(0), a.variables());
        if (a.json()) {
            if (!printJson(r, out, err)) return 2;
        } else {
            out.println(r.status().equals("ok") ? r.dimensions() + "  " + r.siUnits() : "ERROR (" + r.status() + ")");
            out.println(r.feedback());
            if (r.warnings() != null) r.warnings().forEach(w -> out.println("warning: " + w));
        }
        return r.status().equals("ok") ? 0 : 1;
    }

    private static int groups(Args a, PrintStream out, PrintStream err) {
        DimensionlessGroups.Result r = DimensionlessGroups.find(a.variables(), a.repeating(), a.dependent());
        if (a.json()) {
            if (!printJson(r, out, err)) return 2;
        } else {
            print(r, out);
        }
        return r.status().equals("ok") ? 0 : 1;
    }

    private static int convert(Args a, PrintStream out, PrintStream err) throws UsageException {
        if (!a.variables().isEmpty()) throw new UsageException("convert takes exactly <value> <from> <to>.");
        double value;
        try {
            value = Double.parseDouble(a.positional().get(0));
        } catch (NumberFormatException e) {
            throw new UsageException("Invalid value '" + a.positional().get(0) + "': expected a number.");
        }
        ConversionResult r = UnitConverter.convert(value, a.positional().get(1), a.positional().get(2));
        if (a.json()) {
            if (!printJson(r, out, err)) return 2;
        } else {
            out.println(r.status().equals("ok") ? r.feedback() : "ERROR (" + r.status() + ")" + System.lineSeparator() + r.feedback());
            if (r.warnings() != null) r.warnings().forEach(w -> out.println("warning: " + w));
        }
        return r.status().equals("ok") ? 0 : 1;
    }

    private static int units(String[] args, PrintStream out, PrintStream err) throws UsageException {
        String query = null, dimension = null;
        Integer limit = null;
        boolean json = false;
        for (int i = 1; i < args.length; i++) {
            switch (args[i]) {
                case "--json" -> json = true;
                case "--dimension" -> {
                    if (++i >= args.length) throw new UsageException("Option --dimension needs a value.");
                    dimension = args[i];
                }
                case "--limit" -> {
                    if (++i >= args.length) throw new UsageException("Option --limit needs a value.");
                    try {
                        limit = Integer.parseInt(args[i].trim());
                    } catch (NumberFormatException e) {
                        throw new UsageException("Invalid limit '" + args[i] + "': expected an integer.");
                    }
                }
                default -> {
                    if (query != null || args[i].startsWith("--")) throw new UsageException("Unexpected argument '" + args[i] + "'.");
                    query = args[i];
                }
            }
        }
        Catalog.Result r = Catalog.search(query, dimension, limit);
        if (json) {
            if (!printJson(r, out, err)) return 2;
        } else if (!r.status().equals("ok")) {
            out.println("ERROR (" + r.status() + ")");
            out.println(r.feedback());
        } else {
            r.units().forEach(u -> out.println(String.format("%-14s %-22s %-22s %s%s", u.name(), u.dimensions(), u.siUnits(),
                    u.sizeInSi() == null ? "size varies" : "= " + Evaluator.number(u.sizeInSi()) + " SI", u.acceptsPrefixes() ? "  (prefixes)" : "")));
            r.constants().forEach(c -> out.println(String.format("%-14s %-22s %s  %s", c.name(), c.dimensions(), c.unit(), c.description())));
            out.println(r.feedback());
        }
        return r.status().equals("ok") ? 0 : 1;
    }

    private static boolean printJson(Object value, PrintStream out, PrintStream err) {
        try {
            out.println(McpJsonDefaults.getMapper().writeValueAsString(value));
            return true;
        } catch (IOException e) {
            err.println("Could not serialize the result: " + e.getMessage());
            return false;
        }
    }

    private static void print(ValidationResult r, PrintStream out) {
        out.println(r.isBalanced() ? "BALANCED" : "NOT BALANCED" + (r.status().equals("ok") ? "" : " (" + r.status() + ")"));
        if (r.leftSideReduced() != null) {
            out.println("  left : " + r.leftSideDimensions() + "  " + r.leftSideReduced());
            out.println("  right: " + r.rightSideDimensions() + "  " + r.rightSideReduced());
        }
        out.println(r.feedback());
        if (r.suggestions() != null) r.suggestions().forEach(x -> out.println("suggestion: " + x));
        if (r.warnings() != null) r.warnings().forEach(w -> out.println("warning: " + w));
    }

    private static void print(DimensionlessGroups.Result r, PrintStream out) {
        if (!r.status().equals("ok")) {
            out.println("ERROR (" + r.status() + ")");
        } else {
            out.println(r.numberOfGroups() + " dimensionless group(s), rank " + r.rank());
            r.groups().forEach(g -> out.println("  " + g.expression()));
        }
        out.println(r.feedback());
        if (r.warnings() != null) r.warnings().forEach(w -> out.println("warning: " + w));
    }
}
