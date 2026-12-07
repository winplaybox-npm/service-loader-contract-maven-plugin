package io.github.winplaybox.serviceloader;

/**
 * Resource limits applied to every archive or directory that is read.
 *
 * @param maxArchiveEntries maximum number of entries in one input
 * @param maxEntryBytes     maximum uncompressed size of one entry that is read
 * @param maxTotalBytes     maximum uncompressed bytes read from one input
 */
public record Limits(int maxArchiveEntries, long maxEntryBytes, long maxTotalBytes) {

    /** 100 000 entries, 16 MiB per entry, 512 MiB per input. */
    public static final Limits DEFAULT = new Limits(100_000, 16L * 1024 * 1024, 512L * 1024 * 1024);

    public Limits {
        if (maxArchiveEntries < 1 || maxEntryBytes < 1 || maxTotalBytes < 1) {
            throw new IllegalArgumentException("limits must be positive");
        }
        if (maxEntryBytes > Integer.MAX_VALUE - 8) {
            throw new IllegalArgumentException("maxEntryBytes must be below 2 GiB");
        }
    }
}
