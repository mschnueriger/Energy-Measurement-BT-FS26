# Energy Measurement - Tasks

This repository contains Gradle tasks for running measured scenarios against the Petclinic app.

Important files and how to use:

- Registerable tasks (from root [`build.gradle.kts`](build.gradle.kts:1)):
  - `buildJoularCore` - downloads/unpacks and builds JoularCore (requires `cargo`); writes placeholder packaging artifact.
  - `runMeasuredScenario` - runs a measured scenario using modular components (ApplicationRunner, EnergyProfiler, LoadGenerator).

Run examples:
- ./gradlew help
- ./gradlew tasks
- ./gradlew buildJoularCore
- ./gradlew runMeasuredScenario -Pscenario=scenarios/owners-list.js

### Using your self-hosted runner

```yaml
# Use this YAML in your workflow file for each job
runs-on: self-hosted
```

buildJoularCore details:
- If `build/tools/joularcore-src/joularcore-<version>` is missing, the task attempts to download `https://github.com/joular/joularcore/archive/refs/tags/<version>.zip` and unzip it.
- Cargo must be available via `-Pcargo.path=/path/to/cargo` or the `CARGO_PATH` environment variable or on PATH.
- The task runs `cargo build --release` and fails the Gradle build if cargo returns a non-zero exit code.

runMeasuredScenario details:
- The task will create a run directory under [`build/measurements`](build/measurements:1) and write `metadata.json`.
- The orchestrator attempts to start Petclinic (via gradlew bootRun), detect the spawned JVM PID, start JoularCore and run k6.
- If Petclinic is not reachable, the orchestrator writes metadata and exits (tolerant mode).
- To perform a full end-to-end run, ensure k6 and joularcore are available or start Petclinic manually.

### Repetitions

You can run the same scenario multiple times to detect outliers and compute averages. Use the `-PtestRepetitions=<n>` property when invoking Gradle. Example:

./gradlew runMeasuredScenario -Pscenario="scenarios/Unit Test Scenarios/Method Tests/owners-list-20.js" -PtestRepetitions=5

When not provided the default is 1 (backwards compatible).

### Results directory layout

Measured results are written under [`build/measurements`](build/measurements:1) using a stable, machine-friendly naming scheme to avoid accidentally mixing runs over time.

Top-level scenario directory format:

<safeScenario>_n<repetitions>_i<iterationsLabel>__<timestamp>

- safeScenario: sanitized scenario filename
- n<repetitions>: number of test repetitions (from `-PtestRepetitions`)
- i<iterationsLabel>: iteration count used for k6. When iterations are not provided (duration-based runs) this is `i0` (i.e., i0 == "duration-based run").
- timestamp: creation time for this scenario batch (format dd-MM-yyyy-HH-mm-ss)

Example:

[`build/measurements/owners-list-20_n5_i0__02-05-2026-19-07-24`](build/measurements:1)

Per-run subdirectories (one per repetition) are created inside the scenario directory and contain the profiler CSV, k6 summary and metadata. They use the same naming scheme so you can trace back which scenario-batch the run belongs to:

[`build/measurements/owners-list-20_n5_i0__02-05-2026-19-07-24/owners-list-20_n5_i0__02-05-2026-19-07-36`](build/measurements:1)

Notes

- i0 indicates a duration-based k6 run (no `-Piterations` was passed). This is intentional to keep the directory names predictable and easily parseable. If you prefer a different label (e.g. `iDuration`) or to omit the `i` part when iterations are not provided, I can update the naming scheme accordingly.
- The task starts the Spring application once per scenario-batch and reuses it across repetitions to reduce JVM startup overhead; JoularCore is started and stopped per repetition so each repetition has an independent profiler CSV.

Contact: repository maintainers.
