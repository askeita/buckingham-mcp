package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpSyncServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Drives the real SDK server (with the stdio guard in front of it) through JSON-RPC lines. */
class McpProtocolTest {
    private PipedOutputStream client;
    private ByteArrayOutputStream serverOutput;
    private McpSyncServer server;

    @BeforeEach void start() throws IOException {
        client = new PipedOutputStream();
        serverOutput = new ByteArrayOutputStream();
        var out = new ProtocolIo.AtomicOutput(serverOutput);
        server = McpServer.start(new ProtocolIo.ValidatingInput(new PipedInputStream(client), out, () -> { }, 0), out);
    }

    @AfterEach void stop() {
        Thread closer = new Thread(server::closeGracefully);
        closer.setDaemon(true);
        closer.start();
    }

    private void send(String line) throws IOException {
        client.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        client.flush();
    }

    /** Waits for the response carrying the given id (null = the error reply to an unparseable message). */
    @SuppressWarnings("unchecked")
    private Map<String, Object> await(Object id) throws Exception {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            for (String line : serverOutput.toString(StandardCharsets.UTF_8).split("\n")) {
                if (line.isBlank()) continue;
                Map<String, Object> msg = McpJsonDefaults.getMapper().readValue(line, Map.class);
                if (msg.containsKey("id") && java.util.Objects.equals(msg.get("id"), id)) return msg;
            }
            Thread.sleep(25);
        }
        return fail("No response for id " + id + ". Output so far: " + serverOutput.toString(StandardCharsets.UTF_8));
    }

    private void handshake() throws Exception {
        send("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},\"clientInfo\":{\"name\":\"t\",\"version\":\"1\"}}}");
        assertEquals("2025-06-18", ((Map<?, ?>) await(1).get("result")).get("protocolVersion"));
        send("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");
    }

    @Test void listsAndCallsTheTool() throws Exception {
        handshake();
        send("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
        assertTrue(await(2).toString().contains("validate_equation_dimensions"));
        send("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"validate_equation_dimensions\","
                + "\"arguments\":{\"equation\":\"d = g*t^3/2\",\"variables\":{\"d\":\"m\",\"g\":\"m/s^2\",\"t\":\"s\"}}}}");
        Map<?, ?> result = (Map<?, ?>) await(3).get("result");
        assertEquals(false, ((Map<?, ?>) result.get("structuredContent")).get("is_balanced"));
    }

    @Test void callsTheDimensionlessGroupsTool() throws Exception {
        handshake();
        send("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
        assertTrue(await(2).toString().contains("find_dimensionless_groups"));
        send("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"find_dimensionless_groups\","
                + "\"arguments\":{\"variables\":{\"rho\":\"kg/m^3\",\"v\":\"m/s\",\"L\":\"m\",\"mu\":\"Pa*s\"}}}}");
        Map<?, ?> result = (Map<?, ?>) await(3).get("result");
        assertEquals(false, result.get("isError"));
        assertEquals(1, ((Map<?, ?>) result.get("structuredContent")).get("number_of_groups"));
        send("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"get_expression_dimensions\","
                + "\"arguments\":{\"expression\":\"m*v^2/2\",\"variables\":{\"m\":\"kg\",\"v\":\"m/s\"}}}}");
        Map<?, ?> expression = (Map<?, ?>) await(4).get("result");
        assertEquals("kg*m^2/s^2", ((Map<?, ?>) expression.get("structuredContent")).get("si_units"));
    }

    @Test void advertisesAnnotationsAndServesResources() throws Exception {
        handshake();
        send("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
        String tools = await(2).toString();
        assertTrue(tools.contains("readOnlyHint=true"), tools);
        assertTrue(tools.contains("validate_equations") && tools.contains("list_units"));
        send("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"resources/list\"}");
        String list = await(3).toString();
        assertTrue(list.contains("buckingham://syntax") && list.contains("buckingham://units") && list.contains("buckingham://constants"), list);
        send("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"resources/read\",\"params\":{\"uri\":\"buckingham://constants\"}}");
        assertTrue(await(4).toString().contains("Boltzmann constant"));
        send("{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"resources/read\",\"params\":{\"uri\":\"buckingham://nope\"}}");
        assertNotNull(await(5).get("error"));
    }

    @Test void callsTheBatchAndUnitsTools() throws Exception {
        handshake();
        send("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"validate_equations\","
                + "\"arguments\":{\"variables\":{\"d\":\"m\",\"g\":\"m/s^2\",\"t\":\"s\"},\"equations\":[{\"equation\":\"d = g*t^2/2\"},{\"equation\":\"d = g*t^3/2\"}]}}}");
        Map<?, ?> batch = (Map<?, ?>) ((Map<?, ?>) await(2).get("result")).get("structuredContent");
        assertEquals(1, batch.get("first_failure"));
        send("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"list_units\",\"arguments\":{\"query\":\"mmHg\"}}}");
        assertTrue(await(3).toString().contains("mmHg"));
    }

    @Test void callsTheConvertTool() throws Exception {
        handshake();
        send("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
        assertTrue(await(2).toString().contains("convert_units"));
        send("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"convert_units\","
                + "\"arguments\":{\"value\":60,\"from\":\"km/h\",\"to\":\"m/s\"}}}");
        Map<?, ?> result = (Map<?, ?>) await(3).get("result");
        assertEquals(false, result.get("isError"));
        assertEquals(16.6666666667, ((Number) ((Map<?, ?>) result.get("structuredContent")).get("result")).doubleValue(), 1e-9);
    }

    @Test void answersProtocolErrorsAndSurvivesThem() throws Exception {
        handshake();
        send("{oops");
        assertEquals(-32700, ((Map<?, ?>) await(null).get("error")).get("code"));
        send("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"nope\"}");
        assertEquals(-32601, ((Map<?, ?>) await(4).get("error")).get("code"));
        send("{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\",\"params\":{\"name\":\"missing\",\"arguments\":{}}}");
        assertEquals(-32602, ((Map<?, ?>) await(5).get("error")).get("code"));
        send("{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"ping\"}");
        assertNotNull(await(6).get("result"));
    }
}
