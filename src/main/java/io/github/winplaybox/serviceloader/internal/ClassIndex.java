package io.github.winplaybox.serviceloader.internal;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Resolves class models by binary name: first the analyzed input, then the other inputs and the
 * class path, then the running JDK's own class files read through the {@code jrt:} file system.
 */
public final class ClassIndex {
    /** Answer to an assignability question that may not be decidable from the available classes. */
    public enum Answer { YES, NO, UNKNOWN }

    private static final int JDK_CLASS_LIMIT = 4 * 1024 * 1024;
    private static final Map<String, Optional<ClassModel>> JDK_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private final Map<String, ClassModel> local;
    private final Map<String, ClassModel> external;

    public ClassIndex(Map<String, ClassModel> local, Map<String, ClassModel> external) {
        this.local = local;
        this.external = external;
    }

    public boolean isLocal(String binaryName) {
        return local.containsKey(binaryName);
    }

    public Optional<ClassModel> find(String binaryName) {
        ClassModel m = local.get(binaryName);
        if (m == null) {
            m = external.get(binaryName);
        }
        if (m != null) {
            return Optional.of(m);
        }
        return JDK_CACHE.computeIfAbsent(binaryName, ClassIndex::loadFromJdk);
    }

    /** Whether {@code type} is {@code target} or a subtype of it. */
    public Answer isAssignable(String type, String target) {
        if (type.equals(target) || target.equals("java.lang.Object")) {
            return find(type).isPresent() ? Answer.YES : Answer.UNKNOWN;
        }
        Deque<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        queue.add(type);
        boolean unknown = false;
        while (!queue.isEmpty()) {
            String current = queue.poll();
            if (!seen.add(current)) {
                continue;
            }
            if (current.equals(target)) {
                return Answer.YES;
            }
            Optional<ClassModel> model = find(current);
            if (model.isEmpty()) {
                unknown = true;
                continue;
            }
            ClassModel m = model.get();
            if (m.superName() != null) {
                queue.add(m.superName());
            }
            queue.addAll(m.interfaces());
        }
        return unknown ? Answer.UNKNOWN : Answer.NO;
    }

    /** The first type in the hierarchy of {@code type} that could not be found, if any. */
    public Optional<String> firstUnresolved(String type) {
        Deque<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        queue.add(type);
        while (!queue.isEmpty()) {
            String current = queue.poll();
            if (!seen.add(current)) {
                continue;
            }
            Optional<ClassModel> model = find(current);
            if (model.isEmpty()) {
                return Optional.of(current);
            }
            if (model.get().superName() != null) {
                queue.add(model.get().superName());
            }
            queue.addAll(model.get().interfaces());
        }
        return Optional.empty();
    }

    private static Optional<ClassModel> loadFromJdk(String binaryName) {
        if (!BinaryNames.isValid(binaryName)) {
            return Optional.empty();
        }
        String pkg = BinaryNames.packageOf(binaryName);
        if (pkg.isEmpty()) {
            return Optional.empty();
        }
        try {
            FileSystem jrt = jrt();
            if (jrt == null) {
                return Optional.empty();
            }
            Path pkgDir = jrt.getPath("/packages", pkg);
            if (!Files.isDirectory(pkgDir)) {
                return Optional.empty();
            }
            String file = BinaryNames.toInternal(binaryName) + ".class";
            try (DirectoryStream<Path> modules = Files.newDirectoryStream(pkgDir)) {
                for (Path module : modules) {
                    Path classFile = jrt.getPath("/modules", module.getFileName().toString(), file);
                    if (Files.isRegularFile(classFile)) {
                        try (InputStream in = Files.newInputStream(classFile)) {
                            byte[] data = in.readNBytes(JDK_CLASS_LIMIT);
                            return Optional.of(Bytecode.readClass(data));
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    private static FileSystem jrt() {
        try {
            return FileSystems.getFileSystem(URI.create("jrt:/"));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Builds a name-to-model map, keeping the first model seen for a name. */
    public static void putAll(Map<String, ClassModel> target, Map<String, ClassModel> source) {
        for (Map.Entry<String, ClassModel> e : source.entrySet()) {
            target.putIfAbsent(e.getKey(), e.getValue());
        }
    }

    static Map<String, ClassModel> empty() {
        return new HashMap<>();
    }
}
