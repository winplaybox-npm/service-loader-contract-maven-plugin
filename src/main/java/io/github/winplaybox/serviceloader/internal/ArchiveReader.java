package io.github.winplaybox.serviceloader.internal;

import io.github.winplaybox.serviceloader.DuplicatePolicy;
import io.github.winplaybox.serviceloader.Finding;
import io.github.winplaybox.serviceloader.Limits;
import io.github.winplaybox.serviceloader.Rule;
import io.github.winplaybox.serviceloader.Severity;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads JARs and class directories as untrusted input. Entry names are validated before use,
 * entry and total sizes are bounded by actually counting decompressed bytes, symbolic links are
 * not followed and nothing is ever extracted to disk.
 */
public final class ArchiveReader {
    private static final String SERVICES = "META-INF/services/";
    private static final String VERSIONS = "META-INF/versions/";

    private final Limits limits;
    private final DuplicatePolicy duplicatePolicy;

    public ArchiveReader(Limits limits, DuplicatePolicy duplicatePolicy) {
        this.limits = limits;
        this.duplicatePolicy = duplicatePolicy;
    }

    public ArchiveContent read(String name, Path path) {
        State state = new State(name);
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            state.add(Rule.SLC001, Severity.ERROR, "", "input does not exist");
            return state.finish(false);
        }
        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            return readDirectory(path, state);
        }
        return readZip(path, state);
    }

    private ArchiveContent readZip(Path path, State state) {
        try (ZipFile zip = new ZipFile(path.toFile(), StandardCharsets.UTF_8)) {
            Set<String> seen = new HashSet<>();
            Enumeration<? extends ZipEntry> entries = zip.entries();
            int count = 0;
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (++count > limits.maxArchiveEntries()) {
                    state.add(Rule.SLC004, Severity.ERROR, "", "more than " + limits.maxArchiveEntries() + " entries; remaining entries were not analyzed");
                    break;
                }
                String entryName = entry.getName();
                if (!seen.add(entryName)) {
                    if (duplicatePolicy != DuplicatePolicy.ALLOW) {
                        state.add(Rule.SLC003, duplicateSeverity(), entryName, "entry appears more than once; only the first copy is visible to the JVM");
                    }
                    continue;
                }
                if (!isSafeName(entryName)) {
                    state.add(Rule.SLC002, Severity.ERROR, sanitize(entryName), "entry name is absolute, contains '..', backslashes or control characters; entry ignored");
                    continue;
                }
                if (entry.isDirectory() || !isRelevant(entryName)) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    byte[] data = readBounded(in, entryName, state);
                    if (data != null) {
                        state.accept(entryName, data);
                    }
                } catch (IOException | RuntimeException e) {
                    state.add(Rule.SLC001, Severity.ERROR, entryName, "entry could not be decompressed: " + describe(e));
                }
                if (state.stopped) {
                    break;
                }
            }
        } catch (IOException | RuntimeException e) {
            state.add(Rule.SLC001, Severity.ERROR, "", "not a readable JAR/ZIP: " + describe(e));
            return state.finish(false);
        }
        return state.finish(true);
    }

    private ArchiveContent readDirectory(Path root, State state) {
        int[] count = {0};
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    if (!attrs.isRegularFile()) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (++count[0] > limits.maxArchiveEntries()) {
                        state.add(Rule.SLC004, Severity.ERROR, "", "more than " + limits.maxArchiveEntries() + " files; remaining files were not analyzed");
                        return FileVisitResult.TERMINATE;
                    }
                    StringBuilder rel = new StringBuilder();
                    for (Path part : root.relativize(file)) {
                        if (rel.length() > 0) {
                            rel.append('/');
                        }
                        rel.append(part);
                    }
                    String entryName = rel.toString();
                    if (!isSafeName(entryName)) {
                        state.add(Rule.SLC002, Severity.ERROR, sanitize(entryName), "file name contains backslashes or control characters; file ignored");
                        return FileVisitResult.CONTINUE;
                    }
                    if (isRelevant(entryName)) {
                        try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                            byte[] data = readBounded(in, entryName, state);
                            if (data != null) {
                                state.accept(entryName, data);
                            }
                        }
                    }
                    return state.stopped ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    state.add(Rule.SLC001, Severity.ERROR, sanitize(root.relativize(file).toString()), "file could not be read: " + describe(e));
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException | RuntimeException e) {
            state.add(Rule.SLC001, Severity.ERROR, "", "directory could not be read: " + describe(e));
            return state.finish(false);
        }
        return state.finish(true);
    }

    private byte[] readBounded(InputStream in, String entryName, State state) throws IOException {
        long remaining = limits.maxTotalBytes() - state.totalBytes;
        long cap = Math.min(limits.maxEntryBytes(), remaining);
        byte[] data = in.readNBytes((int) Math.min(cap + 1, Integer.MAX_VALUE - 8));
        if (data.length > cap) {
            if (cap < limits.maxEntryBytes()) {
                state.add(Rule.SLC004, Severity.ERROR, entryName, "input exceeds maxTotalBytes=" + limits.maxTotalBytes() + "; remaining entries were not analyzed");
                state.stopped = true;
            } else {
                state.add(Rule.SLC004, Severity.ERROR, entryName, "entry exceeds maxEntryBytes=" + limits.maxEntryBytes() + "; entry not analyzed");
            }
            return null;
        }
        state.totalBytes += data.length;
        return data;
    }

    private Severity duplicateSeverity() {
        return duplicatePolicy == DuplicatePolicy.FAIL ? Severity.ERROR : Severity.WARNING;
    }

    private static boolean isRelevant(String name) {
        return name.startsWith(SERVICES) || name.endsWith(".class");
    }

    static boolean isSafeName(String name) {
        if (name.isEmpty() || name.startsWith("/") || name.indexOf('\\') >= 0) {
            return false;
        }
        if (name.length() >= 2 && name.charAt(1) == ':') {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            if (Character.isISOControl(name.charAt(i))) {
                return false;
            }
        }
        String trimmed = name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
        for (String part : trimmed.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                return false;
            }
        }
        return true;
    }

    static String sanitize(String name) {
        StringBuilder sb = new StringBuilder();
        name.codePoints().limit(512).forEach(cp -> {
            if (Character.isISOControl(cp)) {
                sb.append(String.format("\\u%04x", cp));
            } else {
                sb.appendCodePoint(cp);
            }
        });
        return sb.toString();
    }

    private static String describe(Exception e) {
        String msg = e.getMessage();
        return e.getClass().getSimpleName() + (msg == null ? "" : ": " + sanitize(msg));
    }

    private static final class State {
        final String name;
        final Map<String, byte[]> classes = new TreeMap<>();
        final Map<String, Integer> classVersion = new TreeMap<>();
        final Map<String, byte[]> descriptors = new TreeMap<>();
        final List<Finding> findings = new ArrayList<>();
        String moduleInfoPath;
        byte[] moduleInfo;
        int moduleInfoVersion = -1;
        long totalBytes;
        boolean stopped;

        State(String name) {
            this.name = name;
        }

        void add(Rule rule, Severity severity, String location, String message) {
            findings.add(new Finding(rule, severity, name, location, message));
        }

        void accept(String entryName, byte[] data) {
            if (entryName.startsWith(SERVICES)) {
                descriptors.put(entryName, data);
                return;
            }
            int version = 0;
            String path = entryName;
            if (entryName.startsWith(VERSIONS)) {
                int slash = entryName.indexOf('/', VERSIONS.length());
                if (slash < 0) {
                    return;
                }
                try {
                    version = Integer.parseInt(entryName.substring(VERSIONS.length(), slash));
                } catch (NumberFormatException e) {
                    return;
                }
                if (version < 9) {
                    return;
                }
                path = entryName.substring(slash + 1);
            } else if (entryName.startsWith("META-INF/")) {
                return;
            }
            if (path.equals("module-info.class")) {
                if (version > moduleInfoVersion) {
                    moduleInfoVersion = version;
                    moduleInfoPath = entryName;
                    moduleInfo = data;
                }
                return;
            }
            Integer existing = classVersion.get(path);
            if (existing == null || (existing != 0 && version < existing)) {
                classes.put(path, data);
                classVersion.put(path, version);
            }
        }

        ArchiveContent finish(boolean readable) {
            return new ArchiveContent(name, classes, descriptors, moduleInfoPath, moduleInfo, findings, readable);
        }
    }
}
