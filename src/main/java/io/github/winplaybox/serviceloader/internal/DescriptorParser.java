package io.github.winplaybox.serviceloader.internal;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Parses provider-configuration files with the rules of {@link java.util.ServiceLoader}: UTF-8,
 * one binary name per line, {@code #} starts a comment, surrounding whitespace is ignored and blank
 * lines are skipped.
 */
public final class DescriptorParser {
    private DescriptorParser() {
    }

    /** A provider line. */
    public record Line(int number, String provider) {
    }

    /** Parse result; {@code utf8Error} is non-null when the bytes are not valid UTF-8. */
    public record Result(List<Line> providers, List<Line> invalid, String utf8Error) {
    }

    public static Result parse(byte[] data) {
        CharBuffer chars;
        try {
            chars = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data));
        } catch (CharacterCodingException e) {
            return new Result(List.of(), List.of(), "content is not valid UTF-8");
        }
        String text = chars.toString();
        List<Line> providers = new ArrayList<>();
        List<Line> invalid = new ArrayList<>();
        int lineNo = 0;
        int pos = 0;
        while (pos <= text.length()) {
            int end = pos;
            while (end < text.length() && text.charAt(end) != '\n' && text.charAt(end) != '\r') {
                end++;
            }
            lineNo++;
            String line = text.substring(pos, end);
            int hash = line.indexOf('#');
            if (hash >= 0) {
                line = line.substring(0, hash);
            }
            line = line.trim();
            if (!line.isEmpty()) {
                if (BinaryNames.isValid(line)) {
                    providers.add(new Line(lineNo, line));
                } else {
                    invalid.add(new Line(lineNo, line));
                }
            }
            if (end >= text.length()) {
                break;
            }
            pos = end + (text.charAt(end) == '\r' && end + 1 < text.length() && text.charAt(end + 1) == '\n' ? 2 : 1);
        }
        return new Result(providers, invalid, null);
    }

}
