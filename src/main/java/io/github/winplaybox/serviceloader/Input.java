package io.github.winplaybox.serviceloader;

import java.nio.file.Path;
import java.util.Objects;

/**
 * A JAR file or class directory to analyze or to use for type resolution.
 *
 * @param name display name used in reports; keep it free of absolute paths
 * @param path location of the JAR or directory
 */
public record Input(String name, Path path) {
    public Input {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(path, "path");
    }

    /** Uses the file name as display name. */
    public static Input of(Path path) {
        Path file = path.getFileName();
        return new Input(file == null ? path.toString() : file.toString(), path);
    }
}
