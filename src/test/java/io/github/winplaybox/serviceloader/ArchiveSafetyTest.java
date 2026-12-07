package io.github.winplaybox.serviceloader;

import static io.github.winplaybox.serviceloader.Fixtures.text;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArchiveSafetyTest {
    @TempDir
    Path tmp;

    Report run(Path jar, Limits limits) {
        return new Analyzer(Policy.DEFAULT, limits).analyze(List.of(new Input("x.jar", jar)), List.of());
    }

    @Test
    void corruptArchiveIsInvalidInput() throws IOException {
        Path jar = Files.write(tmp.resolve("bad.jar"), "not a zip".getBytes(StandardCharsets.UTF_8));
        Report r = run(jar, Limits.DEFAULT);
        assertEquals(Set.of(Rule.SLC001), Set.copyOf(r.findings().stream().map(Finding::rule).toList()));
        assertEquals(2, r.exitCode());
        assertEquals(2, run(tmp.resolve("missing.jar"), Limits.DEFAULT).exitCode());
    }

    @Test
    void randomBytesNeverThrow() throws IOException {
        Random random = new Random(42);
        for (int i = 0; i < 200; i++) {
            byte[] data = Fixtures.zip(Map.of("META-INF/services/a.B", text("a.C\n"), "a/C.class", new byte[] {1, 2, 3}));
            for (int j = 0; j < 1 + random.nextInt(8); j++) {
                data[random.nextInt(data.length)] = (byte) random.nextInt();
            }
            Path jar = Files.write(tmp.resolve("fuzz" + i + ".jar"), data);
            Report r = run(jar, Limits.DEFAULT);
            assertTrue(r.exitCode() >= 0 && r.exitCode() <= 2);
        }
    }

    @Test
    void zipBombEntryIsBoundedByDecompressedSize() throws IOException {
        Map<String, byte[]> e = Fixtures.entries();
        e.put("META-INF/services/a.B", new byte[4 * 1024 * 1024]);
        Path jar = Fixtures.jar(tmp.resolve("bomb.jar"), e);
        assertTrue(Files.size(jar) < 64 * 1024);
        Report r = run(jar, new Limits(100, 1024 * 1024, 8 * 1024 * 1024));
        assertEquals(Rule.SLC004, r.findings().get(0).rule());
        assertFalse(r.complete());
        Report total = run(jar, new Limits(100, 8 * 1024 * 1024, 1024 * 1024));
        assertTrue(total.findings().get(0).message().contains("maxTotalBytes"));
    }

    @Test
    void tooManyEntries() throws IOException {
        Map<String, byte[]> e = Fixtures.entries();
        for (int i = 0; i < 20; i++) {
            e.put("f" + i + ".txt", new byte[0]);
        }
        Report r = run(Fixtures.jar(tmp.resolve("many.jar"), e), new Limits(10, 1024, 4096));
        assertEquals(Rule.SLC004, r.findings().get(0).rule());
        assertEquals(2, r.exitCode());
    }

    @Test
    void unsafeEntryNamesAreIgnored() throws IOException {
        Map<String, byte[]> e = Fixtures.entries();
        e.put("../../evil.class", new byte[] {1});
        e.put("/abs/Evil.class", new byte[] {1});
        e.put("META-INF/services/..\\x", text("a.B"));
        Report r = run(Fixtures.jar(tmp.resolve("evil.jar"), e), Limits.DEFAULT);
        assertEquals(3, r.findings().stream().filter(f -> f.rule() == Rule.SLC002).count(), r.toText());
        assertEquals(1, r.exitCode());
    }

    @Test
    void duplicateZipEntriesAreReported() throws IOException {
        Map<String, byte[]> e = Fixtures.entries();
        e.put("META-INF/services/a.B", text("a.C\n"));
        e.put("META-INF/services/a.X", text("a.D\n"));
        byte[] data = Fixtures.zip(e);
        byte[] from = "META-INF/services/a.X".getBytes(StandardCharsets.US_ASCII);
        byte[] to = "META-INF/services/a.B".getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i + from.length <= data.length; i++) {
            boolean match = true;
            for (int j = 0; j < from.length && match; j++) {
                match = data[i + j] == from[j];
            }
            if (match) {
                System.arraycopy(to, 0, data, i, to.length);
            }
        }
        Report r = run(Files.write(tmp.resolve("dup.jar"), data), Limits.DEFAULT);
        assertTrue(r.findings().stream().anyMatch(f -> f.rule() == Rule.SLC003), r.toText());
    }

    @Test
    void corruptClassFileMakesAnalysisIncomplete() throws IOException {
        Map<String, byte[]> e = Fixtures.entries();
        e.put("a/C.class", new byte[] {(byte) 0xCA, (byte) 0xFE, 0, 1});
        Report r = run(Fixtures.jar(tmp.resolve("cls.jar"), e), Limits.DEFAULT);
        assertEquals(Rule.SLC005, r.findings().get(0).rule());
        assertEquals(2, r.exitCode());
    }
}
