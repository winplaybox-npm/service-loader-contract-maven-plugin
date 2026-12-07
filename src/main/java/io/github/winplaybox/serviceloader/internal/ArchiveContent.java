package io.github.winplaybox.serviceloader.internal;

import io.github.winplaybox.serviceloader.Finding;
import java.util.List;
import java.util.Map;

/**
 * The entries of one input that matter for the analysis.
 *
 * @param name            display name
 * @param classes         class file bytes keyed by entry path without any multi-release prefix
 * @param descriptors     {@code META-INF/services/...} bytes keyed by entry path
 * @param moduleInfoPath  entry path of the selected {@code module-info.class}, or {@code null}
 * @param moduleInfo      bytes of the selected {@code module-info.class}, or {@code null}
 * @param findings        problems found while reading
 * @param readable        false when the input could not be opened at all
 */
public record ArchiveContent(
        String name,
        Map<String, byte[]> classes,
        Map<String, byte[]> descriptors,
        String moduleInfoPath,
        byte[] moduleInfo,
        List<Finding> findings,
        boolean readable) {
}
