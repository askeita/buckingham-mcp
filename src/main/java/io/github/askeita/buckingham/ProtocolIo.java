package io.github.askeita.buckingham;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;

/**
 * Guards the SDK's stdio transport. The SDK drops the whole session on a malformed line instead of answering
 * with a JSON-RPC error, and never notices when stdin closes. This filter answers invalid lines itself
 * (-32700 parse error, -32600 invalid request), forwards only valid messages, and reports end of input.
 */
final class ProtocolIo {
    /** The SDK closes its output as soon as it sees EOF, so replies to the last requests need a moment to be written first. */
    static final long EOF_DRAIN_MS = 500;
    private static final McpJsonMapper JSON = McpJsonDefaults.getMapper();

    private ProtocolIo() {}

    /** Output stream whose content is emitted atomically on flush, so our error replies never interleave with SDK messages. */
    static final class AtomicOutput extends OutputStream {
        private final OutputStream target;
        private final ByteArrayOutputStream pending = new ByteArrayOutputStream();

        AtomicOutput(OutputStream target) { this.target = target; }

        @Override public synchronized void write(int b) { pending.write(b); }

        @Override public synchronized void write(byte[] b, int off, int len) { pending.write(b, off, len); }

        @Override public synchronized void flush() throws IOException {
            pending.writeTo(target);
            pending.reset();
            target.flush();
        }

        synchronized void writeLine(String line) throws IOException {
            target.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            target.flush();
        }
    }

    static final class ValidatingInput extends InputStream {
        private final BufferedReader reader;
        private final AtomicOutput out;
        private final Runnable onEof;
        private final long drainMs;
        private byte[] buffer = new byte[0];
        private int pos;
        private boolean eof;

        ValidatingInput(InputStream in, AtomicOutput out, Runnable onEof, long drainMs) {
            this.reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            this.out = out;
            this.onEof = onEof;
            this.drainMs = drainMs;
        }

        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) return 0;
            while (pos >= buffer.length) {
                if (eof || !fill()) return -1;
            }
            int n = Math.min(len, buffer.length - pos);
            System.arraycopy(buffer, pos, b, off, n);
            pos += n;
            return n;
        }

        /** Reads lines until a valid one is buffered; returns false at end of input. */
        private boolean fill() throws IOException {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                Object parsed;
                try {
                    parsed = JSON.readValue(line, Object.class);
                } catch (IOException | RuntimeException e) {
                    out.writeLine(errorReply(-32700, "Parse error"));
                    continue;
                }
                if (!(parsed instanceof Map)) {
                    out.writeLine(errorReply(-32600, "Invalid Request"));
                    continue;
                }
                buffer = (line + "\n").getBytes(StandardCharsets.UTF_8);
                pos = 0;
                return true;
            }
            eof = true;
            try {
                Thread.sleep(drainMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            onEof.run();
            return false;
        }
    }

    static String errorReply(int code, String message) {
        return "{\"jsonrpc\":\"2.0\",\"id\":null,\"error\":{\"code\":" + code + ",\"message\":\"" + message + "\"}}";
    }
}
