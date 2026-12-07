# my-package

[![CI](https://github.com/winplaybox-npm/my-package/actions/workflows/ci.yml/badge.svg)](https://github.com/winplaybox-npm/my-package/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.winplaybox/my-package.svg)](https://central.sonatype.com/artifact/io.github.winplaybox/my-package)

One-sentence description of what the package does and why it exists.

## Install

```sh
// Gradle
implementation("io.github.winplaybox:my-package:0.1.0")
```

## Usage

```java
import io.github.winplaybox.mypackage.Greeter;

Greeter.greet("world"); // "Hello, world!"
```

## API

Document every public function or type, its parameters, return value and errors.

## Development

```sh
./gradlew build
```

## Releasing

Update the version and `CHANGELOG.md`, then create a GitHub release `vX.Y.Z`. `publish.yml` signs the artifacts and uploads them to the Maven Central Portal.

## License

MIT
