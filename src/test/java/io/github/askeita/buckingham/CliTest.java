package io.github.askeita.buckingham;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class CliTest {
    private record Result(int code, String out, String err) {}

    private static Result run(String... args) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(), e = new ByteArrayOutputStream();
        int code = Cli.run(args, new PrintStream(o, true, StandardCharsets.UTF_8), new PrintStream(e, true, StandardCharsets.UTF_8));
        return new Result(code, o.toString(StandardCharsets.UTF_8), e.toString(StandardCharsets.UTF_8));
    }

    @Test void balancedEquationExitsZero() {
        Result r = run("check", "E = m * c^2", "E=J", "m=kg", "c=m/s");
        assertEquals(0, r.code());
        assertTrue(r.out().startsWith("BALANCED"));
    }

    @Test void unbalancedEquationExitsOne() {
        Result r = run("check", "d = g*t^3/2", "d=m", "g=m/s^2", "t=s");
        assertEquals(1, r.code());
        assertTrue(r.out().startsWith("NOT BALANCED"));
        assertTrue(r.out().contains("[L][T]"));
    }

    @Test void jsonOutput() {
        Result r = run("check", "E = m * c^2", "E=J", "m=kg", "c=m/s", "--json");
        assertEquals(0, r.code());
        assertTrue(r.out().contains("\"is_balanced\":true"));
    }

    @Test void errorsAreReportedWithTheirCategory() {
        Result r = run("check", "y = sin(m)", "y=1", "m=kg");
        assertEquals(1, r.code());
        assertTrue(r.out().contains("INVALID_OPERATION"));
    }

    @Test void usageErrors() {
        assertEquals(2, run("check").code());
        assertEquals(2, run("bogus").code());
        assertEquals(2, run("check", "a = b", "oops").code());
        assertEquals(0, run("--help").code());
    }

    @Test void groupsCommand() {
        Result r = run("groups", "rho=kg/m^3", "v=m/s", "L=m", "mu=Pa*s");
        assertEquals(0, r.code());
        assertTrue(r.out().contains("mu/(rho*v*L)"));
        assertEquals(1, run("groups", "x=zorkmids").code());
        assertEquals(2, run("groups", "x").code());
        assertEquals(2, run("groups", "x=m", "--repeating").code());
    }

    @Test void groupsCommandOptionsAndJson() {
        Result r = run("groups", "T=s", "L=m", "g=m/s^2", "--repeating", "L,g", "--dependent", "T", "--json");
        assertEquals(0, r.code());
        assertTrue(r.out().contains("\"expression\":\"T*g^(1/2)/L^(1/2)\""));
    }

    @Test void dimensionsCommand() {
        Result r = run("dimensions", "m*v^2/2", "m=kg", "v=m/s");
        assertEquals(0, r.code());
        assertTrue(r.out().startsWith("[M][L]^2[T]^-2  kg*m^2/s^2"));
        assertEquals(1, run("dimensions", "sin(m)", "m=kg").code());
        assertEquals(2, run("dimensions").code());
        assertTrue(run("dimensions", "m", "m=kg", "--json").out().contains("\"si_units\":\"kg\""));
    }

    @Test void convertCommand() {
        Result r = run("convert", "100", "degC", "K");
        assertEquals(0, r.code());
        assertTrue(r.out().contains("100 degC = 373.15 K"));
        assertTrue(run("convert", "-40", "degC", "degF").out().contains("= -40 degF"));
        assertTrue(run("convert", "1", "h", "s", "--json").out().contains("\"result\":3600.0"));
        assertEquals(1, run("convert", "1", "m", "s").code());
        assertEquals(1, run("convert", "1", "ton", "kg").code());
        assertEquals(2, run("convert", "x", "m", "km").code());
        assertEquals(2, run("convert", "1", "m").code());
        assertEquals(2, run("convert", "1", "m", "km", "extra=kg").code());
    }

    @Test void unitsCommand() {
        Result r = run("units", "pressure");
        assertEquals(0, r.code());
        assertTrue(r.out().contains("mmHg") && r.out().contains("133.322"));
        assertTrue(run("units", "kPa").out().contains("kPa"));
        assertTrue(run("units", "--dimension", "kg*m^2/s^2", "--limit", "3").out().contains("showing at most 3"));
        assertTrue(run("units", "boltzmann").out().contains("k_B"));
        assertTrue(run("units", "pressure", "--json").out().contains("\"total_units\""));
        assertTrue(run("units", "ton").out().contains("size varies"));
        assertEquals(0, run("units").code());
        assertEquals(1, run("units", "--dimension", "zorkmids").code());
        assertEquals(1, run("units", "--limit", "0").code());
        assertEquals(2, run("units", "--limit", "x").code());
        assertEquals(2, run("units", "--limit").code());
        assertEquals(2, run("units", "a", "b").code());
        assertEquals(2, run("units", "--bogus").code());
    }
}
