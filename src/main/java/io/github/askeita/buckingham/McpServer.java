package io.github.askeita.buckingham;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceResult;
import io.modelcontextprotocol.spec.McpSchema.Resource;
import io.modelcontextprotocol.spec.McpSchema.ServerCapabilities;
import io.modelcontextprotocol.spec.McpSchema.TextResourceContents;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;

/** MCP server (official Java SDK, stdio transport) exposing the {@value #TOOL_NAME} tool. */
public final class McpServer {
    static final String TOOL_NAME = "validate_equation_dimensions";
    static final String GROUPS_TOOL_NAME = "find_dimensionless_groups";
    static final String EXPRESSION_TOOL_NAME = "get_expression_dimensions";
    static final String CONVERT_TOOL_NAME = "convert_units";
    static final String BATCH_TOOL_NAME = "validate_equations";
    static final String UNITS_TOOL_NAME = "list_units";
    static final String SYNTAX_URI = "buckingham://syntax", UNITS_URI = "buckingham://units", CONSTANTS_URI = "buckingham://constants";
    private static final McpJsonMapper JSON = McpJsonDefaults.getMapper();

    private McpServer() {}

    /** Starts the server on the given streams; the SDK keeps running until the input stream closes. */
    public static McpSyncServer start(InputStream in, OutputStream out) {
        return io.modelcontextprotocol.server.McpServer.sync(new StdioServerTransportProvider(JSON, in, out))
                .serverInfo("buckingham-mcp", Version.get())
                .instructions("Validates the dimensional consistency of physics equations (Buckingham π-style dimensional analysis). "
                        + "Call " + TOOL_NAME + " with an equation and a unit for every variable. "
                        + "Call " + EXPRESSION_TOOL_NAME + " to get the dimensions of a single expression (for example to find what a right-hand side should be). "
                        + "Call " + GROUPS_TOOL_NAME + " to derive the dimensionless groups (Buckingham π theorem) of a set of variables. "
                        + "Call " + BATCH_TOOL_NAME + " to check every equation of a derivation at once, and " + UNITS_TOOL_NAME + " to search the known unit symbols and constants. "
                        + "Call " + CONVERT_TOOL_NAME + " to convert a value between units (for example degC to K, or km/h to m/s). "
                        + "Dimensional checks ignore the size of units; mixing km with m, or degrees in sin(), is reported as a 'Unit scale' warning.")
                .capabilities(ServerCapabilities.builder().tools(false).resources(false, false).build())
                .tools(toolSpecifications())
                .resources(resourceSpecifications())
                .build();
    }

    static List<SyncToolSpecification> toolSpecifications() {
        return List.of(
                SyncToolSpecification.builder().tool(tool()).callHandler((exchange, request) -> call(request)).build(),
                SyncToolSpecification.builder().tool(groupsTool()).callHandler((exchange, request) -> callGroups(request)).build(),
                SyncToolSpecification.builder().tool(expressionTool()).callHandler((exchange, request) -> callExpression(request)).build(),
                SyncToolSpecification.builder().tool(convertTool()).callHandler((exchange, request) -> callConvert(request)).build(),
                SyncToolSpecification.builder().tool(batchTool()).callHandler((exchange, request) -> callBatch(request)).build(),
                SyncToolSpecification.builder().tool(unitsTool()).callHandler((exchange, request) -> callUnits(request)).build());
    }

    static List<SyncResourceSpecification> resourceSpecifications() {
        return List.of(
                resource(SYNTAX_URI, "syntax", "Input syntax", "How to write equations, units and LaTeX for these tools.", "text/markdown", McpServer::syntaxGuide),
                resource(UNITS_URI, "units", "Known units", "Every unit symbol with its dimensions and size in SI (prefixes apply to the entries marked accepts_prefixes).", "application/json",
                        () -> json(Catalog.search("", null, Catalog.MAX_LIMIT))),
                resource(CONSTANTS_URI, "constants", "Physical constants", "Constants that may be left out of 'variables', with their assumed unit.", "application/json",
                        () -> json(Catalog.search("", null, Catalog.MAX_LIMIT).constants())));
    }

    private static SyncResourceSpecification resource(String uri, String name, String title, String description, String mimeType, Supplier<String> content) {
        Resource resource = Resource.builder().uri(uri).name(name).title(title).description(description).mimeType(mimeType).build();
        return new SyncResourceSpecification(resource, (exchange, request) -> new ReadResourceResult(List.of(new TextResourceContents(uri, mimeType, content.get()))));
    }

    private static String syntaxGuide() {
        try (InputStream in = McpServer.class.getResourceAsStream("/syntax.md")) {
            return in == null ? "The syntax guide is not available." : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "The syntax guide could not be read: " + e.getMessage();
        }
    }

    private static String json(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (IOException e) {
            throw new IllegalStateException("Could not serialize the result: " + e.getMessage(), e);
        }
    }

    /** All tools only compute: they read nothing, write nothing and give the same answer for the same input. */
    private static ToolAnnotations annotations(String title) {
        return ToolAnnotations.builder().title(title).readOnlyHint(true).destructiveHint(false).idempotentHint(true).openWorldHint(false).build();
    }

    static Tool tool() {
        Map<String, Object> inputSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "equation", Map.of("type", "string",
                                "description", "Equation with exactly one '=' (or one of \u2248 \u2264 \u2265 < >), e.g. \"E = m * c^2\". Plain text or LaTeX: operators + - * / ^, functions such as sqrt, sin, exp, ln, "
                                        + "derivatives (dv/dt, d^2x/dt^2, \\partial U/\\partial x, diff(x, t), \\frac{d^2x}{dt^2}), integrals (\\int_0^L \\rho A\\,dx, integral(f, x, a, b)) and sums (\\sum_{i=1}^{N} m_i v_i)."),
                        "variables", Map.of("type", "object",
                                "description", "Maps each variable in the equation to its unit, e.g. {\"E\": \"J\", \"m\": \"kg\", \"c\": \"m/s\"}. Use \"1\" for dimensionless.",
                                "additionalProperties", Map.of("type", "string"))),
                "required", List.of("equation", "variables"));
        Map<String, Object> string = Map.of("type", "string");
        Map<String, Object> outputSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "is_balanced", Map.of("type", "boolean"),
                        "status", string,
                        "left_side_reduced", string,
                        "right_side_reduced", string,
                        "left_side_dimensions", string,
                        "right_side_dimensions", string,
                        "feedback", string,
                        "suggestions", Map.of("type", "array", "items", string,
                                "description", "On a mismatch: concrete fixes, such as an exponent to change or a variable to multiply by."),
                        "warnings", Map.of("type", "array", "items", string)),
                "required", List.of("is_balanced", "status", "feedback"));
        return Tool.builder()
                .name(TOOL_NAME)
                .title("Validate equation dimensions")
                .annotations(annotations("Validate equation dimensions"))
                .description("Checks whether an equation is dimensionally consistent. Reduces both sides to SI base dimensions "
                        + "(kg, m, s, A, K, mol, cd) and compares them. Rejects addition of unlike dimensions and non-dimensionless "
                        + "arguments of sin/cos/exp/ln/... . On a mismatch it suggests fixes (an exponent to change, a variable to multiply by). Radians and steradians are dimensionless. Numbers, pi and e are dimensionless. "
                        + "Understands derivatives, integrals, sums and LaTeX input; the warnings show how the equation was interpreted.")
                .inputSchema(inputSchema)
                .outputSchema(outputSchema)
                .build();
    }

    static CallToolResult call(CallToolRequest request) {
        Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
        if (!(args.get("equation") instanceof String equation)) return badArguments("'equation' must be a string");
        Map<String, String> variables;
        try {
            variables = variablesArgument(args);
        } catch (IllegalArgumentException e) {
            return badArguments(e.getMessage());
        }
        ValidationResult result;
        try {
            result = Analyzer.validate(equation, variables);
        } catch (StackOverflowError e) {
            result = ValidationResult.error(new DimensionalException(DimensionalException.Kind.SYNTAX, "Expression is too deeply nested."), null);
        }
        return respond(result); // a dimensional mismatch is a valid analysis outcome, not a tool failure
    }

    static Tool expressionTool() {
        Map<String, Object> string = Map.of("type", "string");
        Map<String, Object> inputSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "expression", Map.of("type", "string",
                                "description", "An expression without '=', e.g. \"m*v^2/2\" or \"sqrt(L/g)\". Same syntax as the equations of " + TOOL_NAME + " (plain text, LaTeX, derivatives, integrals, sums)."),
                        "variables", Map.of("type", "object",
                                "description", "Maps each variable in the expression to its unit, e.g. {\"m\": \"kg\", \"v\": \"m/s\"}. Use \"1\" for dimensionless.",
                                "additionalProperties", string)),
                "required", List.of("expression", "variables"));
        Map<String, Object> outputSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "status", string,
                        "dimensions", string,
                        "si_units", string,
                        "quantity", Map.of("type", "string", "description", "Common name of the quantity when the dimensions have one, e.g. \"velocity\"."),
                        "is_dimensionless", Map.of("type", "boolean"),
                        "feedback", string,
                        "warnings", Map.of("type", "array", "items", string)),
                "required", List.of("status", "feedback"));
        return Tool.builder()
                .name(EXPRESSION_TOOL_NAME)
                .title("Get expression dimensions")
                .annotations(annotations("Get expression dimensions"))
                .description("Computes the dimensions of an expression: the SI base units (kg, m, s, A, K, mol, cd) and the bracket form such as [M][L]^2[T]^-2. "
                        + "Use it to find what dimensions a missing factor or a whole side of an equation must have, or to check that an argument of sin/exp/ln is dimensionless.")
                .inputSchema(inputSchema)
                .outputSchema(outputSchema)
                .build();
    }

    static CallToolResult callExpression(CallToolRequest request) {
        Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
        if (!(args.get("expression") instanceof String expression)) return badArguments("'expression' must be a string");
        Map<String, String> variables;
        try {
            variables = variablesArgument(args);
        } catch (IllegalArgumentException e) {
            return badArguments(e.getMessage());
        }
        try {
            return respond(Analyzer.dimensionsOf(expression, variables));
        } catch (StackOverflowError e) {
            return respond(ExpressionResult.error(new DimensionalException(DimensionalException.Kind.SYNTAX, "Expression is too deeply nested."), null));
        }
    }

    static Tool groupsTool() {
        Map<String, Object> string = Map.of("type", "string");
        Map<String, Object> inputSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "variables", Map.of("type", "object",
                                "description", "Maps each variable to its unit, e.g. {\"rho\": \"kg/m^3\", \"v\": \"m/s\", \"L\": \"m\", \"mu\": \"Pa*s\", \"F\": \"N\"}. "
                                        + "Order matters: earlier variables are preferred as repeating variables.",
                                "additionalProperties", string),
                        "repeating_variables", Map.of("type", "array", "items", string,
                                "description", "Optional. Variables to repeat in every group; must be independent and as many as the rank of the dimension matrix (at most 7)."),
                        "dependent_variable", Map.of("type", "string",
                                "description", "Optional. The variable to solve for; it is never a repeating variable, so it appears in exactly one group.")),
                "required", List.of("variables"));
        Map<String, Object> group = Map.of("type", "object", "properties", Map.of(
                "expression", string,
                "exponents", Map.of("type", "object", "additionalProperties", string)));
        Map<String, Object> outputSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "status", string,
                        "number_of_variables", Map.of("type", "integer"),
                        "rank", Map.of("type", "integer"),
                        "number_of_groups", Map.of("type", "integer"),
                        "repeating_variables", Map.of("type", "array", "items", string),
                        "groups", Map.of("type", "array", "items", group),
                        "feedback", string,
                        "warnings", Map.of("type", "array", "items", string)),
                "required", List.of("status", "feedback"));
        return Tool.builder()
                .name(GROUPS_TOOL_NAME)
                .title("Find dimensionless groups")
                .annotations(annotations("Find dimensionless groups"))
                .description("Applies the Buckingham π theorem: given variables and their units, returns a complete set of independent dimensionless groups "
                        + "(for example Reynolds number from density, velocity, length and viscosity) with exact exponents. "
                        + "Use it to reduce a problem before fitting or to find which combinations of variables can appear inside sin, exp or ln.")
                .inputSchema(inputSchema)
                .outputSchema(outputSchema)
                .build();
    }

    static CallToolResult callGroups(CallToolRequest request) {
        Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
        Map<String, String> variables;
        List<String> repeating = new java.util.ArrayList<>();
        try {
            variables = variablesArgument(args);
            if (args.get("repeating_variables") instanceof List<?> list) {
                for (Object o : list) {
                    if (!(o instanceof String name)) throw new IllegalArgumentException("'repeating_variables' must be an array of strings");
                    repeating.add(name);
                }
            } else if (args.get("repeating_variables") != null) {
                throw new IllegalArgumentException("'repeating_variables' must be an array of strings");
            }
            if (args.get("dependent_variable") != null && !(args.get("dependent_variable") instanceof String)) {
                throw new IllegalArgumentException("'dependent_variable' must be a string");
            }
        } catch (IllegalArgumentException e) {
            return badArguments(e.getMessage());
        }
        try {
            return respond(DimensionlessGroups.find(variables, repeating, (String) args.get("dependent_variable")));
        } catch (RuntimeException e) {
            return badArguments("Could not compute the dimensionless groups: " + e.getMessage());
        }
    }

    static Tool convertTool() {
        Map<String, Object> string = Map.of("type", "string");
        Map<String, Object> inputSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "value", Map.of("type", "number", "description", "The number to convert."),
                        "from", Map.of("type", "string", "description", "The unit of the value: a symbol or an expression such as \"km/h\", \"mmHg\", \"eV\", \"degC\", \"kW*h\"."),
                        "to", Map.of("type", "string", "description", "The target unit; it must have the same dimensions as 'from'.")),
                "required", List.of("value", "from", "to"));
        Map<String, Object> outputSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "status", string,
                        "result", Map.of("type", "number"),
                        "factor", Map.of("type", "number", "description", "result = value * factor + offset"),
                        "offset", Map.of("type", "number", "description", "Only present between temperature scales with different zero points."),
                        "dimensions", string,
                        "si_units", string,
                        "feedback", string,
                        "warnings", Map.of("type", "array", "items", string)),
                "required", List.of("status", "feedback"));
        return Tool.builder()
                .name(CONVERT_TOOL_NAME)
                .title("Convert units")
                .annotations(annotations("Convert units"))
                .description("Converts a value between two units of the same dimensions, e.g. 100 degC to K, 60 km/h to m/s, 1 eV to J, 760 mmHg to Pa. "
                        + "Handles the offset temperature scales (degC, degF). Refuses units whose size is ambiguous (ton, therm, dB) and conversions between different dimensions.")
                .inputSchema(inputSchema)
                .outputSchema(outputSchema)
                .build();
    }

    static CallToolResult callConvert(CallToolRequest request) {
        Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
        if (!(args.get("value") instanceof Number value)) return badArguments("'value' must be a number");
        if (!(args.get("from") instanceof String from)) return badArguments("'from' must be a string");
        if (!(args.get("to") instanceof String to)) return badArguments("'to' must be a string");
        try {
            return respond(UnitConverter.convert(value.doubleValue(), from, to));
        } catch (StackOverflowError e) {
            return respond(ConversionResult.error(new DimensionalException(DimensionalException.Kind.SYNTAX, "Unit expression is too deeply nested.")));
        }
    }

    static Tool batchTool() {
        Map<String, Object> string = Map.of("type", "string");
        Map<String, Object> variables = Map.of("type", "object", "additionalProperties", string);
        Map<String, Object> item = Map.of("type", "object",
                "properties", Map.of("equation", string, "variables", variables),
                "required", List.of("equation"));
        Map<String, Object> inputSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "equations", Map.of("type", "array", "items", item, "minItems", 1, "maxItems", Batch.MAX_EQUATIONS,
                                "description", "The equations to check, each {\"equation\": \"...\", \"variables\": {...}}. Variables of an item override the shared ones."),
                        "variables", Map.of("type", "object", "additionalProperties", string,
                                "description", "Optional. Variables (name to unit) shared by every equation, e.g. the symbols of a whole derivation.")),
                "required", List.of("equations"));
        Map<String, Object> outputSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "status", string,
                        "count", Map.of("type", "integer"),
                        "balanced_count", Map.of("type", "integer"),
                        "all_balanced", Map.of("type", "boolean"),
                        "first_failure", Map.of("type", "integer", "description", "Index of the first equation that is not balanced."),
                        "results", Map.of("type", "array", "items", Map.of("type", "object", "properties", Map.of(
                                "index", Map.of("type", "integer"), "equation", string, "result", Map.of("type", "object")))),
                        "feedback", string),
                "required", List.of("status", "feedback"));
        return Tool.builder()
                .name(BATCH_TOOL_NAME)
                .title("Validate several equations")
                .annotations(annotations("Validate several equations"))
                .description("Checks up to " + Batch.MAX_EQUATIONS + " equations in one call, e.g. every step of a derivation, with variables shared between them. "
                        + "Each result is exactly what " + TOOL_NAME + " returns for that equation.")
                .inputSchema(inputSchema)
                .outputSchema(outputSchema)
                .build();
    }

    static CallToolResult callBatch(CallToolRequest request) {
        Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
        if (!(args.get("equations") instanceof List<?> equations)) return badArguments("'equations' must be an array of {equation, variables} objects");
        try {
            return respond(Batch.validate(equations, variablesArgument(args)));
        } catch (IllegalArgumentException e) {
            return badArguments(e.getMessage());
        }
    }

    static Tool unitsTool() {
        Map<String, Object> string = Map.of("type", "string");
        Map<String, Object> inputSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "query", Map.of("type", "string", "description", "Optional. Text to look for in unit names, constant names and descriptions, or a quantity such as \"pressure\" or \"energy\". An exact symbol such as \"kPa\" is always found."),
                        "dimension", Map.of("type", "string", "description", "Optional. A unit expression such as \"kg/(m*s^2)\": only units and constants with exactly these dimensions are returned."),
                        "limit", Map.of("type", "integer", "minimum", 1, "maximum", Catalog.MAX_LIMIT, "description", "Maximum entries per list (default " + Catalog.DEFAULT_LIMIT + ").")),
                "required", List.of());
        Map<String, Object> outputSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "status", string,
                        "units", Map.of("type", "array", "items", Map.of("type", "object")),
                        "constants", Map.of("type", "array", "items", Map.of("type", "object")),
                        "total_units", Map.of("type", "integer"),
                        "total_constants", Map.of("type", "integer"),
                        "feedback", string),
                "required", List.of("status", "feedback"));
        return Tool.builder()
                .name(UNITS_TOOL_NAME)
                .title("List units and constants")
                .annotations(annotations("List units and constants"))
                .description("Searches the unit symbols and physical constants this server understands, with their dimensions and size in SI. "
                        + "Use it to find the right symbol (\"pressure\" lists Pa, bar, atm, mmHg, psi, …) or every unit of a given dimension.")
                .inputSchema(inputSchema)
                .outputSchema(outputSchema)
                .build();
    }

    static CallToolResult callUnits(CallToolRequest request) {
        Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
        if (args.get("query") != null && !(args.get("query") instanceof String)) return badArguments("'query' must be a string");
        if (args.get("dimension") != null && !(args.get("dimension") instanceof String)) return badArguments("'dimension' must be a string");
        Integer limit = null;
        if (args.get("limit") != null) {
            if (!(args.get("limit") instanceof Number n) || n.doubleValue() != Math.rint(n.doubleValue())) return badArguments("'limit' must be an integer");
            limit = (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, n.longValue()));
        }
        try {
            return respond(Catalog.search((String) args.get("query"), (String) args.get("dimension"), limit));
        } catch (StackOverflowError e) {
            return respond(Catalog.Result.error(new DimensionalException(DimensionalException.Kind.SYNTAX, "Unit expression is too deeply nested.")));
        }
    }

    /** Reads the "variables" argument (name to unit string); throws IllegalArgumentException with a message for the caller when malformed. */
    private static Map<String, String> variablesArgument(Map<String, Object> args) {
        Map<String, String> variables = new LinkedHashMap<>();
        Object v = args.get("variables");
        if (v instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!(e.getValue() instanceof String unit)) throw new IllegalArgumentException("Unit of variable '" + e.getKey() + "' must be a string");
                variables.put(String.valueOf(e.getKey()), unit);
            }
        } else if (v != null) {
            throw new IllegalArgumentException("'variables' must be an object mapping names to unit strings");
        }
        return variables;
    }

    private static CallToolResult respond(Object result) {
        try {
            return CallToolResult.builder()
                    .addTextContent(JSON.writeValueAsString(result))
                    .structuredContent(JSON.convertValue(result, Map.class))
                    .isError(false)
                    .build();
        } catch (IOException e) {
            return badArguments("Could not serialize the result: " + e.getMessage());
        }
    }

    private static CallToolResult badArguments(String message) {
        return CallToolResult.builder().addTextContent(message).isError(true).build();
    }
}
