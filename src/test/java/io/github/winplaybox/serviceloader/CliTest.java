package io.github.winplaybox.serviceloader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CliTest {
    @TempDir
    Path tmp;

    record Result(int code, String out, String err) {
    }

    Result cli(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = Cli.run(args, new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Result(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    @Test
    void exitCodes() throws IOException {
        Map<String, byte[]> ok = Fixtures.entries();
        ok.put("META-INF/services/java.lang.Runnable", Fixtures.text("a.R\n"));
        ok.put("a/R.class", Fixtures.cls("a.R").implementing("java.lang.Runnable").bytes());
        Path good = Fixtures.jar(tmp.resolve("good.jar"), ok);
        Result pass = cli("--artifact", good.toString());
        assertEquals(0, pass.code(), pass.out());
        assertTrue(pass.out().startsWith("service-loader-contract: PASS (exit 0)"));

        Result fail = cli("--artifact", good.toString(), "--require", "java.lang.Runnable=a.Other", "--format", "json");
        assertEquals(1, fail.code());
        assertTrue(fail.out().contains("\"rule\": \"SLC500\""));

        assertEquals(2, cli("--artifact", tmp.resolve("nope.jar").toString()).code());
        Result usage = cli("--bogus", "x");
        assertEquals(2, usage.code());
        assertTrue(usage.err().contains("unknown option --bogus"));
        assertEquals(2, cli().code());
        assertEquals(2, cli("--artifact", good.toString(), "--service", "not a name").code());
        assertEquals(0, cli("--help").code());
    }
}
