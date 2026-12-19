# 10. Installers with jpackage, released from version tags

- Status: accepted
- Date: 2026-12-19

## Context

A reviewer should be able to install the application without a JDK or Gradle. Each operating system needs its own
installer, built on that operating system.

## Decision

- **jpackage through the Compose Gradle plugin** (`nativeDistributions`): MSI for Windows, DMG for macOS and DEB for
  Linux, with a bundled, trimmed Java runtime (only the JDK modules the application needs), the application icon,
  and the version from `gradle.properties`. The Windows installer has a fixed upgrade UUID, so a new version replaces
  the installed one; it installs per user and lets the user choose the folder.
- **A headless self-check**: `SEPA Ledger --self-check` runs migrations, the demo data, an export validated against
  the pain.001 schema and a file delivery on a throwaway database, then exits with 0 or 1. It proves that the
  packaged runtime contains every module the application needs, on a build server without a display.
- **GitHub Actions**:
  - `build.yml`, on every push to `main` and every pull request: `./gradlew check` on Linux, with the reports kept as
    an artifact.
  - `release.yml`, on tags `v*`: checks that the tag matches the Gradle version, then on Windows, macOS and Linux
    runs `check`, `packageDistributionForCurrentOS` and the self-check of the packaged application, and finally
    attaches the three installers to the GitHub release of the tag in a single job.
- The icon is drawn in code (`AppIcon`) and rendered to PNG, ICO and ICNS by `./gradlew renderIcons`; the files are
  committed so that packaging does not depend on rendering.

## Consequences

- Publishing a version is: set `version` in `gradle.properties`, update the changelog, push a tag.
- The installers are not signed: Windows SmartScreen and macOS Gatekeeper warn on first launch. Signing needs
  certificates the owner would have to buy and keep as repository secrets.
- MSI needs WiX, which the Compose plugin downloads into the build folder; nothing is installed on the machine.
