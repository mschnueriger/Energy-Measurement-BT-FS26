# Energy Measurement User Guide

This guide explains how to install prerequisites, select measurement scenarios, execute repeatable energy runs, and interpret the resulting artifacts. It complements the root [`README.md`](README.md:1) and the in-depth [architecture companion](documentation/ARCHITECTURE.md:1).

## Overview

- **Target application**: Spring Petclinic booted via Gradle `bootRun` using [`ApplicationRunner`](buildSrc/src/main/kotlin/measurement/components/ApplicationRunner.kt:19).
- **Profiler**: JoularCore orchestrated by [`EnergyProfiler`](buildSrc/src/main/kotlin/measurement/components/EnergyProfiler.kt:16).
- **Load injector**: k6 executes JavaScript scripts hosted under [`scenarios/`](scenarios:1) through [`LoadGenerator`](buildSrc/src/main/kotlin/measurement/components/LoadGenerator.kt:15).
- **Coordinator**: The Gradle task [`runMeasuredScenario`](buildSrc/src/main/kotlin/tasks/RunMeasuredScenarioTask.kt:27) delegates to [`MeasurementRunner`](buildSrc/src/main/kotlin/measurement/orchestration/MeasurementRunner.kt:20) to perform prewarm, repetitions, and artifact management.

```mermaid
flowchart TD
    Prep["Verify prerequisites\n(JDK, Gradle, k6, JoularCore)"] --> BuildJoular["./gradlew buildJoularCore\n(optional)"]
    BuildJoular --> ChooseScenario["Select k6 script from scenarios/"]
    ChooseScenario --> Configure["Define Gradle -P options\n(port, iterations, repetitions, JoularCore path)"]
    Configure --> RunTask["./gradlew runMeasuredScenario ..."]
    RunTask --> AppRunner["ApplicationRunner boots Petclinic"]
    AppRunner --> Prewarm["LoadGenerator prewarms scenario"]
    Prewarm --> Loop{Repetitions}
    Loop --> |each rep| Profiler["EnergyProfiler starts JoularCore"]
    Profiler --> LoadGen["LoadGenerator runs k6 iterations"]
    LoadGen --> Artifacts["Metadata, CSV, k6 summary under build/measurements"]
    Artifacts --> Inspect["Inspect / archive Measurement Data"]
```

## Prerequisites

| Area | Requirement | Notes |
| --- | --- | --- |
| Java runtime | JDK 21+ | Matches the Petclinic baseline bundled in [`spring-petclinic/`](spring-petclinic:1).
| Build tool | Gradle wrapper (`./gradlew`) | Drives helper tasks such as [`buildJoularCore`](build.gradle.kts:1).
| Load generator | [k6](https://k6.io/docs/get-started/installation/) | Must be discoverable on `PATH` for [`LoadGenerator.runScenario()`](buildSrc/src/main/kotlin/measurement/components/LoadGenerator.kt:61).
| Profiler | JoularCore binary (`joularcore` or `joularcore.exe`) | Build via `./gradlew buildJoularCore -Pcargo.path=/path/to/cargo` or provide a pre-built executable.
| Rust toolchain | `cargo` | Only required when invoking [`buildJoularCore`](build.gradle.kts:1).

> Tip: Store absolute paths in shell variables (e.g., `export JOULARCORE_BIN=...`) to keep Gradle commands short and reproducible.

## Scenario catalog

- Method/Component level scripts live in [`scenarios/Unit Test Scenarios`](scenarios/Unit Test Scenarios:1) and mirror the owners / vets flows covered by automated tests.
- Full-sequence flows such as [`component-full-flow-100.js`](scenarios/component-full-flow-100.js:1) or [`sequence-6-cross-component.js`](scenarios/sequence-6-cross-component.js:1) exercise multiple Petclinic features consecutively.
- Every script reads the Petclinic base URL from the `BASE_URL` env var that [`LoadGenerator`](buildSrc/src/main/kotlin/measurement/components/LoadGenerator.kt:15) injects before spawning k6.

## Running `runMeasuredScenario`

1. **(Optional) Build the profiler**
   ```bash
   ./gradlew buildJoularCore -Pcargo.path=/usr/local/bin/cargo
   ```
2. **Run a measurement**
   ```bash
   ./gradlew runMeasuredScenario \
     -Pscenario="scenarios/Unit Test Scenarios/Method Tests/owners-list-50.js" \
     -PappPort=8080 \
     -PjoularCoreExecutablePath=$(pwd)/build/tools/joularcore-src/joularcore-<ver>/target/release/joularcore \
     -Piterations=50 \
     -PtestRepetitions=3
   ```
3. **Inspect artifacts** under `build/measurements/<scenario>_n<reps>_i<itersLabel>__<timestamp>/` or move curated data into [`Measurement Data/`](Measurement Data:1).

### Key parameters

| Property | Purpose | Default |
| --- | --- | --- |
| `-Pscenario` | Absolute or relative path to the k6 script. | _Required_. |
| `-PappPort` | Port used by Petclinic and referenced via `BASE_URL`. | 8080. |
| `-PjoularCoreExecutablePath` | File path to the JoularCore binary. | _Required for energy capture_. |
| `-Piterations` | Fixed iteration count passed to [`LoadGenerator.runScenario()`](buildSrc/src/main/kotlin/measurement/components/LoadGenerator.kt:61). | Duration-based (`-Piterations` omitted). |
| `-PprewarmIterations` / `-PprewarmDurationSeconds` | Controls cache/JIT warm-up within [`LoadGenerator.prewarmScenario()`](buildSrc/src/main/kotlin/measurement/components/LoadGenerator.kt:30). | 20 s prewarm duration. |
| `-PtestRepetitions` | How many repetitions the orchestrator executes per scenario via [`MeasurementRunner`](buildSrc/src/main/kotlin/measurement/orchestration/MeasurementRunner.kt:32). | 1. |
| `-PresultsRootDir` | Directory for generated artifacts consumed by [`RunLayout`](buildSrc/src/main/kotlin/measurement/model/RunLayout.kt:1). | `build/measurements`. |

### Result layout

```
build/measurements/
└── owners-list-50_n3_i50__02-05-2026-19-07-24/
    ├── petclinic.log
    ├── k6-prewarm-stdout.log
    ├── owners-list-50_n3_i50__02-05-2026-19-07-24/
    │   ├── joularcore.csv
    │   ├── owners-list-50_n3_i50__02-05-2026-19-07-24.joular.log
    │   ├── k6-summary.json
    │   ├── k6-stdout.log
    │   └── metadata.json
    └── ...
```

- `metadata.json` captures timestamps, detected PID, iteration settings, and any error notes produced by [`MeasurementRunner`](buildSrc/src/main/kotlin/measurement/orchestration/MeasurementRunner.kt:189).
- `joularcore.csv` holds raw energy samples per repetition. Correlate them with k6 timings using `k6-summary.json` from the same directory.
- `petclinic.log` is the aggregated Spring Boot output for the entire scenario batch, useful when verifying readiness or warm-up anomalies.

## Troubleshooting checklist

| Symptom | Suggested action |
| --- | --- |
| `k6` command not found | Confirm PATH contains the binary and rerun `./gradlew runMeasuredScenario`. |
| JoularCore skipped with warning | Verify `-PjoularCoreExecutablePath` points to a built binary or rerun [`buildJoularCore`](build.gradle.kts:1). |
| Petclinic fails to start | Inspect `petclinic.log`, free the desired port, and rerun. The orchestrator still writes `metadata.json` with the captured failure reason. |
| No metadata generated | Ensure `-PresultsRootDir` is writable and that the Gradle task completed without fatal errors. |

## Local toolchain overrides

- Copy [`gradle-local.properties.example`](gradle-local.properties.example:1) to `gradle-local.properties` (ignored via [`.gitignore`](.gitignore:1)). Add `org.gradle.java.home` and `cargo.path` entries that point to your workstation’s JDK and cargo binaries. The wrapper sources this file before the shared [`gradle.properties`](gradle.properties:1), so contributors keep their preferred toolchains locally while CI continues using the portable defaults checked into the repo.

## Local toolchain overrides

- [`gradle-local.properties`](gradle-local.properties:1) is pre-populated with this machine’s Corretto 21 and Cargo locations; adjust as needed or copy [`gradle-local.properties.example`](gradle-local.properties.example:1) to bootstrap different paths on another box. Source [`scripts/gradle-local.sh`](scripts/gradle-local.sh:1) (for example `source scripts/gradle-local.sh && ./gradlew test`) to export those overrides into your shell before running Gradle. CI continues using the portable defaults in [`gradle.properties`](gradle.properties:1).

## GitHub automation prerequisites

The dashboard workflow in [`.github/workflows/energy-measurements.yml`](.github/workflows/energy-measurements.yml:1) runs automatically on push / PR, but the repository must be prepared once so other operators receive artifacts:

1. **Enable GitHub Pages for Actions deployments**: navigate to *Settings → Pages*, choose “GitHub Actions” as the source, and save. Without this, the `actions/deploy-pages@v4` step in the `publish-dashboard` job cannot publish the static bundle generated from [`tools/dashboard`](tools/dashboard/package.json:1).
2. **Provision optional secrets**: add `JOULARCORE_VERSION_OVERRIDE` when you need to pin a custom JoularCore archive and `K6_TOKENS` if k6 cloud endpoints require authentication. The workflow references these through environment variables so unset secrets simply fall back to defaults.
3. **Confirm repository permissions**: leave the default `Read` contents permission for GitHub Actions and ensure Pages is permitted for the organization (private repositories may need an administrator to enable Pages globally). Without these permissions the workflow will fail before the measurement stages execute.
4. **Run ad-hoc measurement rehearsals**: the workflow exposes a `workflow_dispatch` trigger with an optional `scenario_glob` input (e.g., `scenarios/**/owners*.js`). From the Actions tab select **energy-measurements → Run workflow**, pick the branch you want to validate, provide a glob if you want to limit coverage, and start the run. Non-main branches will automatically skip the Pages deployment because [`publish-dashboard`](.github/workflows/energy-measurements.yml:155) is gated to `refs/heads/main`.

For deeper architectural insights, continue with [ARCHITECTURE.md](documentation/ARCHITECTURE.md:1).
