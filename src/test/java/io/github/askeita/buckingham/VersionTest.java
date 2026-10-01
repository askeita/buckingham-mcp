package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class VersionTest {
    @Test void versionIsFilledInByMaven() {
        assertTrue(Version.get().matches("\\d+\\.\\d+\\.\\d+.*"), Version.get());
    }

    @Test void cliPrintsTheVersion() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertEquals(0, Cli.run(new String[]{"--version"}, new PrintStream(out, true, StandardCharsets.UTF_8), System.err));
        assertEquals("buckingham-mcp " + Version.get(), out.toString(StandardCharsets.UTF_8).trim());
        out.reset();
        assertEquals(0, Cli.run(new String[]{"-V"}, new PrintStream(out, true, StandardCharsets.UTF_8), System.err));
        assertTrue(out.toString(StandardCharsets.UTF_8).startsWith("buckingham-mcp "));
    }
}
