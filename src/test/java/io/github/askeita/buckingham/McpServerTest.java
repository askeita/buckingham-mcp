package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.junit.jupiter.api.Test;

class McpServerTest {
    private static CallToolResult call(Map<String, Object> args) {
        return McpServer.call(new CallToolRequest(McpServer.TOOL_NAME, args));
    }

    @Test void toolDefinition() {
        assertEquals("validate_equation_dimensions", McpServer.tool().name());
        assertNotNull(McpServer.tool().inputSchema());
        assertNotNull(McpServer.tool().outputSchema());
    }

    @Test void callTool() {
        CallToolResult r = call(Map.of("equation", "E = m * c^2", "variables", Map.of("E", "J", "m", "kg", "c", "m/s")));
        assertFalse(r.isError());
        Map<?, ?> out = (Map<?, ?>) r.structuredContent();
        assertEquals(true, out.get("is_balanced"));
        assertEquals("kg*m^2/s^2", out.get("left_side_reduced"));
    }

    @Test void mismatchIsNotAToolError() {
        CallToolResult r = call(Map.of("equation", "d = g * t^3 / 2", "variables", Map.of("d", "m", "g", "m/s^2", "t", "s")));
        assertFalse(r.isError());
        assertEquals(false, ((Map<?, ?>) r.structuredContent()).get("is_balanced"));
    }

    @Test void badArgumentsAreToolErrors() {
        assertTrue(call(Map.of()).isError());
        assertTrue(call(Map.of("equation", "a = b", "variables", "m")).isError());
        assertTrue(call(Map.of("equation", "a = b", "variables", Map.of("a", 1))).isError());
    }

    @Test void deeplyNestedInputDoesNotCrash() {
        String deep = "(".repeat(1000) + "x" + ")".repeat(1000);
        CallToolResult r = call(Map.of("equation", "y = " + deep, "variables", Map.of("x", "m", "y", "m")));
        assertEquals("SYNTAX", ((Map<?, ?>) r.structuredContent()).get("status"));
    }

    private static CallToolResult groups(Map<String, Object> args) {
        return McpServer.callGroups(new CallToolRequest(McpServer.GROUPS_TOOL_NAME, args));
    }

    @Test void groupsToolDefinition() {
        assertEquals("find_dimensionless_groups", McpServer.groupsTool().name());
        assertEquals(6, McpServer.toolSpecifications().size());
    }

    @Test void groupsTool() {
        CallToolResult r = groups(Map.of("variables", new java.util.LinkedHashMap<>(Map.of("T", "s")) {{ put("L", "m"); put("g", "m/s^2"); }},
                "repeating_variables", java.util.List.of("L", "g"), "dependent_variable", "T"));
        assertFalse(r.isError());
        Map<?, ?> out = (Map<?, ?>) r.structuredContent();
        assertEquals("ok", out.get("status"));
        assertEquals(1, out.get("number_of_groups"));
        assertEquals("T*g^(1/2)/L^(1/2)", ((Map<?, ?>) ((java.util.List<?>) out.get("groups")).get(0)).get("expression"));
    }

    @Test void groupsToolErrors() {
        assertEquals("SYNTAX", ((Map<?, ?>) groups(Map.of()).structuredContent()).get("status"));
        assertTrue(groups(Map.of("variables", "m")).isError());
        assertTrue(groups(Map.of("variables", Map.of("x", "m"), "repeating_variables", "x")).isError());
        assertTrue(groups(Map.of("variables", Map.of("x", "m"), "repeating_variables", java.util.List.of(1))).isError());
        assertTrue(groups(Map.of("variables", Map.of("x", "m"), "dependent_variable", 3)).isError());
    }

    private static CallToolResult expression(Map<String, Object> args) {
        return McpServer.callExpression(new CallToolRequest(McpServer.EXPRESSION_TOOL_NAME, args));
    }

    @Test void expressionTool() {
        assertEquals("get_expression_dimensions", McpServer.expressionTool().name());
        CallToolResult r = expression(Map.of("expression", "m*v^2/2", "variables", Map.of("m", "kg", "v", "m/s")));
        assertFalse(r.isError());
        Map<?, ?> out = (Map<?, ?>) r.structuredContent();
        assertEquals("kg*m^2/s^2", out.get("si_units"));
        assertEquals("[M][L]^2[T]^-2", out.get("dimensions"));
    }

    @Test void expressionToolErrors() {
        assertTrue(expression(Map.of()).isError());
        assertTrue(expression(Map.of("expression", "a", "variables", "m")).isError());
        assertEquals("SYNTAX", ((Map<?, ?>) expression(Map.of("expression", "a = b", "variables", Map.of())).structuredContent()).get("status"));
        String deep = "(".repeat(1000) + "x" + ")".repeat(1000);
        assertEquals("SYNTAX", ((Map<?, ?>) expression(Map.of("expression", deep, "variables", Map.of("x", "m"))).structuredContent()).get("status"));
    }

    private static CallToolResult convert(Map<String, Object> args) {
        return McpServer.callConvert(new CallToolRequest(McpServer.CONVERT_TOOL_NAME, args));
    }

    @Test void convertTool() {
        assertEquals("convert_units", McpServer.convertTool().name());
        CallToolResult r = convert(Map.of("value", 100, "from", "degC", "to", "K"));
        assertFalse(r.isError());
        Map<?, ?> out = (Map<?, ?>) r.structuredContent();
        assertEquals("ok", out.get("status"));
        assertEquals(373.15, ((Number) out.get("result")).doubleValue(), 1e-9);
        assertEquals(1.5, ((Number) ((Map<?, ?>) convert(Map.of("value", 1.5, "from", "m", "to", "m")).structuredContent()).get("result")).doubleValue(), 0);
    }

    @Test void convertToolErrors() {
        assertTrue(convert(Map.of()).isError());
        assertTrue(convert(Map.of("value", "1", "from", "m", "to", "km")).isError());
        assertTrue(convert(Map.of("value", 1, "from", 3, "to", "km")).isError());
        assertTrue(convert(Map.of("value", 1, "from", "m")).isError());
        assertEquals("DIMENSION_MISMATCH", ((Map<?, ?>) convert(Map.of("value", 1, "from", "m", "to", "s")).structuredContent()).get("status"));
        String deep = "(".repeat(1000) + "m" + ")".repeat(1000);
        assertNotNull(((Map<?, ?>) convert(Map.of("value", 1, "from", deep, "to", "m")).structuredContent()).get("status"));
    }

    @Test void everyToolIsReadOnlyAndHasATitle() {
        for (var spec : McpServer.toolSpecifications()) {
            var tool = spec.tool();
            assertNotNull(tool.title(), tool.name());
            assertNotNull(tool.annotations(), tool.name());
            assertTrue(tool.annotations().readOnlyHint(), tool.name());
            assertTrue(tool.annotations().idempotentHint(), tool.name());
            assertFalse(tool.annotations().destructiveHint(), tool.name());
            assertFalse(tool.annotations().openWorldHint(), tool.name());
            assertNotNull(tool.outputSchema(), tool.name());
        }
        assertEquals(java.util.Set.of("validate_equation_dimensions", "get_expression_dimensions", "find_dimensionless_groups", "convert_units", "validate_equations", "list_units"),
                McpServer.toolSpecifications().stream().map(sp -> sp.tool().name()).collect(java.util.stream.Collectors.toSet()));
    }

    @Test void resourcesAreReadable() {
        var specs = McpServer.resourceSpecifications();
        assertEquals(3, specs.size());
        for (var spec : specs) {
            var contents = spec.readHandler().apply(null, new io.modelcontextprotocol.spec.McpSchema.ReadResourceRequest(spec.resource().uri()));
            var text = (io.modelcontextprotocol.spec.McpSchema.TextResourceContents) contents.contents().get(0);
            assertEquals(spec.resource().uri(), text.uri());
            assertFalse(text.text().isBlank(), spec.resource().uri());
        }
        var units = specs.stream().filter(sp -> sp.resource().uri().equals(McpServer.UNITS_URI)).findFirst().orElseThrow();
        var body = ((io.modelcontextprotocol.spec.McpSchema.TextResourceContents) units.readHandler().apply(null,
                new io.modelcontextprotocol.spec.McpSchema.ReadResourceRequest(McpServer.UNITS_URI)).contents().get(0)).text();
        assertTrue(body.contains("\"mmHg\"") && body.contains("\"total_units\""));
        var syntax = specs.stream().filter(sp -> sp.resource().uri().equals(McpServer.SYNTAX_URI)).findFirst().orElseThrow();
        assertTrue(((io.modelcontextprotocol.spec.McpSchema.TextResourceContents) syntax.readHandler().apply(null,
                new io.modelcontextprotocol.spec.McpSchema.ReadResourceRequest(McpServer.SYNTAX_URI)).contents().get(0)).text().contains("list_units"));
    }

    private static CallToolResult batch(Map<String, Object> args) {
        return McpServer.callBatch(new CallToolRequest(McpServer.BATCH_TOOL_NAME, args));
    }

    @Test void batchTool() {
        CallToolResult r = batch(Map.of("variables", Map.of("m", "kg", "c", "m/s", "E", "J"),
                "equations", java.util.List.of(Map.of("equation", "E = m*c^2"), Map.of("equation", "E = m*c"))));
        assertFalse(r.isError());
        Map<?, ?> out = (Map<?, ?>) r.structuredContent();
        assertEquals(2, out.get("count"));
        assertEquals(1, out.get("balanced_count"));
        assertEquals(1, out.get("first_failure"));
        assertEquals(false, out.get("all_balanced"));
    }

    @Test void batchToolErrors() {
        assertTrue(batch(Map.of()).isError());
        assertTrue(batch(Map.of("equations", "x = y")).isError());
        assertTrue(batch(Map.of("equations", java.util.List.of())).isError());
        assertTrue(batch(Map.of("equations", java.util.List.of(Map.of("equation", "x = x")), "variables", "m")).isError());
        assertFalse(batch(Map.of("equations", java.util.List.of(5))).isError());
    }

    private static CallToolResult units(Map<String, Object> args) {
        return McpServer.callUnits(new CallToolRequest(McpServer.UNITS_TOOL_NAME, args));
    }

    @Test void unitsTool() {
        CallToolResult r = units(Map.of("query", "pressure"));
        assertFalse(r.isError());
        Map<?, ?> out = (Map<?, ?>) r.structuredContent();
        assertEquals("ok", out.get("status"));
        assertTrue(out.get("units").toString().contains("mmHg"));
        assertFalse(units(Map.of()).isError());
        assertEquals(2, ((java.util.List<?>) ((Map<?, ?>) units(Map.of("query", "kPa", "limit", 2)).structuredContent()).get("units")).size() + 1);
    }

    @Test void unitsToolErrors() {
        assertTrue(units(Map.of("query", 3)).isError());
        assertTrue(units(Map.of("dimension", 3)).isError());
        assertTrue(units(Map.of("limit", "5")).isError());
        assertTrue(units(Map.of("limit", 1.5)).isError());
        assertEquals("SYNTAX", ((Map<?, ?>) units(Map.of("limit", 0)).structuredContent()).get("status"));
        assertEquals("SYNTAX", ((Map<?, ?>) units(Map.of("limit", 99999999999L)).structuredContent()).get("status"));
        assertEquals("UNKNOWN_UNIT", ((Map<?, ?>) units(Map.of("dimension", "zorkmids")).structuredContent()).get("status"));
    }
}
