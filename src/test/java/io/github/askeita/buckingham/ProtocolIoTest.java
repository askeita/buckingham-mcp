package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class ProtocolIoTest {
    @Test void invalidLinesAreAnsweredAndValidOnesForwarded() throws Exception {
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        ProtocolIo.AtomicOutput out = new ProtocolIo.AtomicOutput(sink);
        AtomicBoolean eof = new AtomicBoolean();
        String valid = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}";
        String input = "{oops\n\n[1]\n" + valid + "\n";
        var in = new ProtocolIo.ValidatingInput(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)), out, () -> eof.set(true), 0);
        assertEquals(valid + "\n", new String(in.readAllBytes(), StandardCharsets.UTF_8));
        String replies = sink.toString(StandardCharsets.UTF_8);
        assertTrue(replies.contains("-32700"));
        assertTrue(replies.contains("-32600"));
        assertTrue(eof.get());
    }
}
