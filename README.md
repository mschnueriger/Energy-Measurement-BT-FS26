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

buildJoularCore details:
- If `build/tools/joularcore-src/joularcore-<version>` is missing, the task attempts to download `https://github.com/joular/joularcore/archive/refs/tags/<version>.zip` and unzip it.
- Cargo must be available via `-Pcargo.path=/path/to/cargo` or the `CARGO_PATH` environment variable or on PATH.
- The task runs `cargo build --release` and fails the Gradle build if cargo returns a non-zero exit code.

runMeasuredScenario details:
- The task will create a run directory under `build/measurements/<timestamp>__<scenario>` and write `metadata.json`.
- The orchestrator attempts to start Petclinic (via gradlew bootRun), detect the spawned JVM PID, start JoularCore and run k6.
- If Petclinic is not reachable, the orchestrator writes metadata and exits (tolerant mode).
- To perform a full end-to-end run, ensure k6 and joularcore are available or start Petclinic manually.

Contact: repository maintainers.
