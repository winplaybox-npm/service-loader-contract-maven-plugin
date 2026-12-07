package io.github.winplaybox.serviceloader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.winplaybox.serviceloader.internal.BinaryNames;
import io.github.winplaybox.serviceloader.internal.DescriptorParser;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class DescriptorParserTest {

    @Test
    void handlesCommentsWhitespaceBlankLinesAndLineEndings() {
        String text = "# header\r\n  com.acme.A  \n\n\tcom.acme.B # trailing\rcom.acme.\u00e9t\u00e9$Inner\n#only comment\n";
        DescriptorParser.Result r = DescriptorParser.parse(text.getBytes(StandardCharsets.UTF_8));
        assertNull(r.utf8Error());
        assertEquals(List.of(new DescriptorParser.Line(2, "com.acme.A"), new DescriptorParser.Line(4, "com.acme.B"),
                new DescriptorParser.Line(5, "com.acme.\u00e9t\u00e9$Inner")), r.providers());
        assertTrue(r.invalid().isEmpty());
    }

    @Test
    void reportsInvalidNamesWithLineNumbers() {
        DescriptorParser.Result r = DescriptorParser.parse("com.acme.A\ncom..B\n1abc\na b\n\uFEFFx.Y\n".getBytes(StandardCharsets.UTF_8));
        assertEquals(1, r.providers().size());
        assertEquals(List.of(2, 3, 4, 5), r.invalid().stream().map(DescriptorParser.Line::number).toList());
    }

    @Test
    void rejectsMalformedUtf8() {
        DescriptorParser.Result r = DescriptorParser.parse(new byte[] {'a', '.', (byte) 0xC3, (byte) 0x28});
        assertNotNull(r.utf8Error());
    }

    @Test
    void binaryNames() {
        assertTrue(BinaryNames.isValid("a.b.C$D"));
        assertTrue(BinaryNames.isValid("C"));
        assertFalse(BinaryNames.isValid(""));
        assertFalse(BinaryNames.isValid("a."));
        assertFalse(BinaryNames.isValid(".a"));
        assertFalse(BinaryNames.isValid("a/b"));
        assertFalse(BinaryNames.isValid("a.1b"));
        assertTrue(BinaryNames.inPackage("com.acme.impl.X", "com.acme"));
        assertFalse(BinaryNames.inPackage("com.acmex.X", "com.acme"));
    }

    @Test
    void randomInputNeverThrowsAndOnlyValidNamesAreAccepted() {
        Random random = new Random(20261207L);
        String alphabet = "ab.$_# \t\r\n1\u00e9\u0000/";
        for (int i = 0; i < 5000; i++) {
            byte[] data;
            if (i % 3 == 0) {
                data = new byte[random.nextInt(64)];
                random.nextBytes(data);
            } else {
                StringBuilder sb = new StringBuilder();
                int len = random.nextInt(80);
                for (int j = 0; j < len; j++) {
                    sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
                }
                data = sb.toString().getBytes(StandardCharsets.UTF_8);
            }
            DescriptorParser.Result r = DescriptorParser.parse(data);
            for (DescriptorParser.Line line : r.providers()) {
                assertTrue(BinaryNames.isValid(line.provider()), line.provider());
            }
            for (DescriptorParser.Line line : r.invalid()) {
                assertFalse(BinaryNames.isValid(line.provider()), line.provider());
            }
        }
    }
}
