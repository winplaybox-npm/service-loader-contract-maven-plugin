package io.github.winplaybox.serviceloader;

import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Command-line entry point: {@code java -cp <plugin.jar>:<asm.jar> io.github.winplaybox.serviceloader.Cli
 * --artifact app.jar [options]}. Exit code 0 = pass, 1 = violation, 2 = invalid input or incomplete.
 */
public final class Cli {
    private Cli() {
    }

    public static void main(String[] args) {
        System.exit(run(args, new PrintStream(System.out, true, StandardCharsets.UTF_8), new PrintStream(System.err, true, StandardCharsets.UTF_8)));
    }

    static final String USAGE = String.join("\n",
            "usage: service-loader-contract --artifact <jar|dir> [--artifact ...] [options]",
            "  --classpath <entries>       dependency JARs/directories (repeatable, " + File.pathSeparator + "-separated)",
            "  --format text|json          output format (default text)",
            "  --service <name>            expected service type (repeatable)",
            "  --require <service=provider> required provider (repeatable)",
            "  --forbid <provider|service=provider> forbidden provider (repeatable)",
            "  --allow-package <package>   allowed provider package (repeatable)",
            "  --duplicates allow|warn|fail  duplicate policy (default warn)",
            "  --fail-on error|warning     minimum failing severity (default error)",
            "  --max-entries <n> --max-entry-bytes <n> --max-total-bytes <n>  archive limits",
            "");

    static int run(String[] args, PrintStream out, PrintStream err) {
        List<Input> artifacts = new ArrayList<>();
        List<Input> classpath = new ArrayList<>();
        List<String> services = new ArrayList<>();
        List<String> required = new ArrayList<>();
        List<String> forbidden = new ArrayList<>();
        List<String> packages = new ArrayList<>();
        String format = "text";
        DuplicatePolicy duplicates = DuplicatePolicy.WARN;
        Severity failOn = Severity.ERROR;
        Limits d = Limits.DEFAULT;
        long maxEntries = d.maxArchiveEntries();
        long maxEntryBytes = d.maxEntryBytes();
        long maxTotalBytes = d.maxTotalBytes();
        try {
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                if (a.equals("-h") || a.equals("--help")) {
                    out.print(USAGE);
                    return 0;
                }
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("missing value for " + a);
                }
                String v = args[++i];
                switch (a) {
                    case "--artifact" -> artifacts.add(Input.of(Path.of(v)));
                    case "--classpath" -> {
                        for (String p : v.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
                            if (!p.isBlank()) {
                                classpath.add(Input.of(Path.of(p)));
                            }
                        }
                    }
                    case "--format" -> {
                        if (!v.equals("text") && !v.equals("json")) {
                            throw new IllegalArgumentException("--format must be text or json");
                        }
                        format = v;
                    }
                    case "--service" -> services.add(v);
                    case "--require" -> required.add(v);
                    case "--forbid" -> forbidden.add(v);
                    case "--allow-package" -> packages.add(v);
                    case "--duplicates" -> duplicates = DuplicatePolicy.parse(v);
                    case "--fail-on" -> failOn = Severity.parse(v);
                    case "--max-entries" -> maxEntries = Long.parseLong(v);
                    case "--max-entry-bytes" -> maxEntryBytes = Long.parseLong(v);
                    case "--max-total-bytes" -> maxTotalBytes = Long.parseLong(v);
                    default -> throw new IllegalArgumentException("unknown option " + a);
                }
            }
            if (artifacts.isEmpty()) {
                throw new IllegalArgumentException("at least one --artifact is required");
            }
            if (maxEntries > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("--max-entries is too large");
            }
            Policy policy = new Policy(services, required, forbidden, packages, duplicates, failOn);
            Limits limits = new Limits((int) maxEntries, maxEntryBytes, maxTotalBytes);
            Report report = new Analyzer(policy, limits).analyze(artifacts, classpath);
            out.print(format.equals("json") ? report.toJson() : report.toText());
            return report.exitCode();
        } catch (IllegalArgumentException e) {
            err.println("error: " + e.getMessage());
            err.print(USAGE);
            return Report.EXIT_INCOMPLETE;
        }
    }
}
