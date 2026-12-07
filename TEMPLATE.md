# Using this template

This repository is the winplaybox-npm template for **JVM / Maven Central** packages. Create a new repository from it under the `winplaybox-npm` organization:

```sh
gh repo create winplaybox-npm/<repo> --public --template winplaybox-npm/template-jvm-maven
```

The publish workflow does nothing in the template itself. It only runs once the repository is created from the template.

## Checklist

1. Check the package name is free: search `io.github.winplaybox:<name>` on central.sonatype.com; it must not exist.
2. Replace every `my-package` / `mypackage` placeholder: `grep -rn "my-package\|mypackage" .`
   Files: `settings.gradle.kts`, `build.gradle.kts`, `README.md`, `.github/workflows/publish.yml`, and rename `src/*/java/io/github/winplaybox/mypackage/`.
3. Write the README description, usage and API sections, and the first `CHANGELOG.md` entry.
4. Replace the example code and tests with the real package.
5. Enable vulnerability alerts and private vulnerability reporting:
   `gh api -X PUT repos/winplaybox-npm/<repo>/vulnerability-alerts` and
   `gh api -X PUT repos/winplaybox-npm/<repo>/private-vulnerability-reporting`
6. Set the repo description, topics and homepage (the registry page).
1. Create the GitHub environment `maven-central` and add the secrets `CENTRAL_USERNAME`, `CENTRAL_PASSWORD`, `SIGNING_KEY` and `SIGNING_PASSWORD` (same values as in `jvm-json-compat-testkit`). The groupId must stay `io.github.winplaybox`, which is the verified namespace.
2. Create the GitHub release `v0.1.0`.
Delete this file once the checklist is done.
