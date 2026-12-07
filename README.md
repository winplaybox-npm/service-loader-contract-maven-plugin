# service-loader-contract-maven-plugin

[![CI](https://github.com/winplaybox-npm/service-loader-contract-maven-plugin/actions/workflows/ci.yml/badge.svg)](https://github.com/winplaybox-npm/service-loader-contract-maven-plugin/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.winplaybox/service-loader-contract-maven-plugin.svg)](https://central.sonatype.com/artifact/io.github.winplaybox/service-loader-contract-maven-plugin)

Maven plugin that checks the `java.util.ServiceLoader` contract of the JAR you actually ship: `META-INF/services` descriptors, JPMS `uses` / `provides ... with ...` declarations, and shaded/uber JARs whose descriptors were overwritten during packaging.

Broken service registration usually only shows up at runtime as a `ServiceConfigurationError` or a provider that is silently missing. This plugin finds it during `mvn verify`.

- **Static and safe:** class files are parsed as data with ASM. Provider classes are never loaded, constructors and static initializers never run, and no project code is executed.
- **Untrusted input:** archive entry count, per-entry and total decompressed size are bounded (ZIP-bomb safe), unsafe entry names (`..`, absolute, backslashes, control characters) are rejected, and nothing is extracted to disk.
- **Offline:** after Maven has resolved the project's dependencies, nothing is downloaded or uploaded.
- **Deterministic:** stable rule IDs, sorted findings, no timestamps or absolute paths in the reports.
- **No false passes:** if something could not be analyzed (unreadable archive, exceeded limit, unresolvable supertype), the result is `incomplete`, not `pass`.

## Usage

```xml
<plugin>
  <groupId>io.github.winplaybox</groupId>
  <artifactId>service-loader-contract-maven-plugin</artifactId>
  <version>0.1.0</version>
  <executions>
    <execution>
      <goals>
        <goal>check</goal>
      </goals>
    </execution>
  </executions>
</plugin>
```

`check` runs in the `verify` phase, so it sees the final artifact, including the output of `maven-shade-plugin`. It writes `target/service-loader-contract/report.txt` and `report.json` and fails the build on violations or incomplete analysis. `report` writes the same files without failing.

```sh
mvn verify                                            # bound execution
mvn io.github.winplaybox:service-loader-contract-maven-plugin:0.1.0:report
```

Requirements: Maven 3.9+ and JDK 17+ to run the plugin. The inspected bytecode can target any Java version from 8 up to what ASM 9.9 supports.

## Configuration

| Parameter | Property | Default | Meaning |
| --- | --- | --- | --- |
| `artifacts` | | main artifact, else `target/classes` | JARs or class directories to analyze |
| `serviceTypes` | `slc.serviceTypes` | | Services that must be declared by at least one analyzed artifact |
| `requiredProviders` | | | `service=provider` pairs that must be declared |
| `forbiddenProviders` | | | `provider` or `service=provider` entries that must not be declared |
| `allowedProviderPackages` | | | Providers must live in one of these packages or a sub-package |
| `duplicatePolicy` | `slc.duplicatePolicy` | `warn` | `allow`, `warn` or `fail` for duplicate lines, duplicate ZIP entries and the same provider in several artifacts |
| `failOn` | `slc.failOn` | `error` | `error` or `warning` |
| `failOnIncomplete` (`check`) | `slc.failOnIncomplete` | `true` | Fail when the analysis is incomplete |
| `includeTestArtifacts` | `slc.includeTestArtifacts` | `false` | Also analyze test classes / the `tests` JAR and use test-scoped dependencies |
| `scanReactorArtifacts` | `slc.scanReactorArtifacts` | `false` | Also analyze the main artifacts of the other reactor projects |
| `maxArchiveEntries` | `slc.maxArchiveEntries` | `100000` | Entry limit per archive |
| `maxEntryBytes` | `slc.maxEntryBytes` | `16777216` | Decompressed size limit per read entry |
| `maxTotalBytes` | `slc.maxTotalBytes` | `536870912` | Decompressed bytes limit per archive |
| `outputDirectory` | `slc.outputDirectory` | `target/service-loader-contract` | Report directory |
| `skip` | `slc.skip` | `false` | Skip the goal |

```xml
<configuration>
  <serviceTypes>
    <serviceType>com.acme.spi.Codec</serviceType>
  </serviceTypes>
  <requiredProviders>
    <requiredProvider>com.acme.spi.Codec=com.acme.codec.Gzip</requiredProvider>
  </requiredProviders>
  <allowedProviderPackages>
    <allowedProviderPackage>com.acme</allowedProviderPackage>
  </allowedProviderPackages>
  <duplicatePolicy>fail</duplicatePolicy>
</configuration>
```

Types are resolved from the analyzed artifact, the project's resolved dependencies and the running JDK's own class files (read through `jrt:`, not loaded).

## Rules

| ID | Name | Severity | What it means |
| --- | --- | --- | --- |
| SLC001 | archive-unreadable | error, incomplete | Input missing, not a ZIP/JAR, or an entry cannot be decompressed |
| SLC002 | archive-unsafe-entry-name | error | Absolute path, `..`, backslash or control character in an entry name; entry ignored |
| SLC003 | archive-duplicate-entry | duplicatePolicy | Same entry name twice; only the first is visible |
| SLC004 | archive-limit-exceeded | error, incomplete | `maxArchiveEntries`, `maxEntryBytes` or `maxTotalBytes` exceeded |
| SLC005 | class-file-unreadable | error, incomplete | Malformed or unsupported class file, or class name does not match its path |
| SLC100 | descriptor-not-utf8 | error | Descriptor is not valid UTF-8 |
| SLC101 | descriptor-invalid-service-name | error | Descriptor file name is not a binary name |
| SLC102 | descriptor-invalid-provider-name | error | A line is not a binary name |
| SLC103 | descriptor-duplicate-provider | duplicatePolicy | Provider listed twice in one descriptor |
| SLC104 | descriptor-empty | warning | Descriptor lists no providers |
| SLC105 | descriptor-ignored-location | warning | Descriptor in a sub-directory of `META-INF/services`, which ServiceLoader ignores |
| SLC200 | service-type-missing | error | Service type not found in the artifact, dependencies or JDK |
| SLC201 | provider-class-missing | error | Provider class not found |
| SLC202 | provider-not-public | error | Provider class is not public |
| SLC203 | provider-not-instantiable | error | Provider is an interface, abstract, an enum, or a non-static/local/anonymous class |
| SLC204 | provider-not-assignable | error | Provider is not a subtype of the service |
| SLC205 | provider-no-public-noarg-constructor | error | No public no-argument constructor (and, in a module, no `provider()` method) |
| SLC206 | type-hierarchy-unresolved | warning, incomplete | A supertype is unavailable, so assignability cannot be proven |
| SLC300 | module-provider-not-in-module | error | `provides ... with X` where X is not a class of the module |
| SLC301 | module-provider-method-invalid | error | `public static provider()` returns a type that is not the service or a subtype |
| SLC302 | module-uses-service-missing | error | `uses X` where X cannot be found |
| SLC310 | module-provider-not-in-descriptor | warning | Module provides a provider that its own `META-INF/services` file omits (class-path users miss it) |
| SLC311 | descriptor-provider-not-in-module | warning | `META-INF/services` entry that a named module ignores |
| SLC400 | duplicate-provider-across-artifacts | duplicatePolicy | Same service/provider pair declared by several analyzed artifacts |
| SLC401 | bundled-provider-not-registered | error | A dependency registers a provider, the provider class is bundled in this artifact, but this artifact does not register it: the typical shading bug. Use `ServicesResourceTransformer` |
| SLC500 | required-provider-missing | error | `requiredProviders` entry not declared |
| SLC501 | forbidden-provider-present | error | `forbiddenProviders` entry declared |
| SLC502 | provider-package-not-allowed | error | Provider outside `allowedProviderPackages` |
| SLC503 | expected-service-missing | error | `serviceTypes` entry not declared |

## Result and exit codes

`report.json` contains `status`, `exitCode`, `complete`, a summary and every finding with `rule`, `name`, `severity`, `incomplete`, `artifact`, `location` and `message`.

| Exit code | Status | Meaning |
| --- | --- | --- |
| 0 | `pass` | Complete analysis, no finding at or above `failOn` |
| 1 | `fail` | At least one violation at or above `failOn` |
| 2 | `incomplete` | No violation, but the input was invalid or the analysis incomplete |

## Command line

The same analysis runs without Maven:

```sh
java -cp service-loader-contract-maven-plugin-0.1.0.jar:asm-9.9.jar \
  io.github.winplaybox.serviceloader.Cli \
  --artifact target/app.jar --classpath "$(cat cp.txt)" --format json
```

Options: `--artifact`, `--classpath`, `--format text|json`, `--service`, `--require`, `--forbid`, `--allow-package`, `--duplicates`, `--fail-on`, `--max-entries`, `--max-entry-bytes`, `--max-total-bytes`. Usage errors exit with 2.

## Development

```sh
mvn verify   # unit tests and Maven Invoker integration tests in src/it
```

Integration tests cover a valid class-path provider, a missing provider, a JPMS module with a `provider()` method, and a multi-module reactor whose shaded JAR loses a descriptor.

## Releasing

Update the version and `CHANGELOG.md`, then create a GitHub release `vX.Y.Z`. `publish.yml` builds, tests, signs and publishes the plugin, sources and Javadoc to Maven Central, and attaches a build provenance attestation.

## License

MIT
