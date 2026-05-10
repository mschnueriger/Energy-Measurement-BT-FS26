# Energy Measurement Architecture

This document describes the architecture that powers the `runMeasuredScenario` workflow. It highlights the main modules, their responsibilities, and the orchestration sequence executed during a measurement run.

## Module map

| Module | Implementation | Responsibility |
| --- | --- | --- |
| Orchestrator | [`MeasurementRunner`](buildSrc/src/main/kotlin/measurement/orchestration/MeasurementRunner.kt:20) | Coordinates application startup, warm-up, repetitions, and artifact creation. |
| Gradle task facade | [`RunMeasuredScenarioTask`](buildSrc/src/main/kotlin/tasks/RunMeasuredScenarioTask.kt:27) | Converts Gradle properties into a [`MeasurementConfig`](buildSrc/src/main/kotlin/measurement/model/MeasurementConfig.kt:10) and triggers the orchestrator. |
| App lifecycle | [`ApplicationRunner`](buildSrc/src/main/kotlin/measurement/components/ApplicationRunner.kt:19) | Boots Petclinic via `bootRun`, discovers the bound PID, and performs cleanup. |
| Load generation | [`LoadGenerator`](buildSrc/src/main/kotlin/measurement/components/LoadGenerator.kt:15) | Invokes k6 for prewarm and measured iterations, exporting logs and summaries. |
| Energy profiling | [`EnergyProfiler`](buildSrc/src/main/kotlin/measurement/components/EnergyProfiler.kt:16) | Wraps the JoularCore binary, ensuring CSV output per repetition. |
| Layout helpers | [`RunLayout`](buildSrc/src/main/kotlin/measurement/model/RunLayout.kt:1) & [`FileUtils`](buildSrc/src/main/kotlin/measurement/util/FileUtils.kt:1) | Guarantee deterministic directory structures and safe I/O. |

```mermaid
flowchart LR
    GradleTask["RunMeasuredScenarioTask"] --> Config["MeasurementConfig"]
    Config --> Runner["MeasurementRunner"]
    Runner --> App["ApplicationRunner"]
    Runner --> Profiler["EnergyProfiler"]
    Runner --> Load["LoadGenerator"]
    Runner --> Layout["RunLayout/FileUtils"]
    App --> Petclinic["Spring Petclinic\nbootRun"]
    Load --> K6["k6 CLI"]
    Profiler --> JoularCore["JoularCore"]
```

## Runtime sequence

```mermaid
sequenceDiagram
    participant Gradle as Gradle Task
    participant Runner as MeasurementRunner
    participant App as ApplicationRunner
    participant Loader as LoadGenerator
    participant Prof as EnergyProfiler

    Gradle->>Runner: build MeasurementConfig + run()
    Runner->>App: start(port)
    App-->>Runner: PID discovered
    Runner->>Loader: prewarmScenario()
    loop For each repetition
        Runner->>Prof: start(joularcore, pid, csv)
        Runner->>Loader: runScenario()
        Loader-->>Runner: k6 summary + stdout
        Runner->>Prof: stop()
        Runner->>Layout: write metadata/k6/joular files
    end
    Runner->>App: stop()
```

### Error handling tactics

1. **Application startup failures**: [`MeasurementRunner`](buildSrc/src/main/kotlin/measurement/orchestration/MeasurementRunner.kt:45) writes a single metadata file and aborts gracefully.
2. **Profiler/k6 failures**: Exceptions are caught per repetition; error notes are normalized before being persisted in `metadata.json`.
3. **Process cleanup**: Both [`ApplicationRunner.stop()`](buildSrc/src/main/kotlin/measurement/components/ApplicationRunner.kt:95) and [`EnergyProfiler.stop()`](buildSrc/src/main/kotlin/measurement/components/EnergyProfiler.kt:93) attempt graceful termination before escalating.

## Class relationships

```mermaid
classDiagram
    class RunMeasuredScenarioTask {
        +DirectoryProperty petclinicDir
        +RegularFileProperty scenarioFile
        +Property<Int> appPort
        +Property<String> joularCoreExecutablePath
        +DirectoryProperty resultsRootDir
        +Property<Int> iterations
        +runMeasuredScenario()
    }
    class MeasurementRunner {
        -MeasurementConfig config
        +run(): File?
    }
    class MeasurementConfig {
        +File petclinicDir
        +File scenarioFile
        +Int appPort
        +String joularCoreExecutablePath
        +File resultsRootDir
        +Int? iterations
        +Int? prewarmIterations
        +Int prewarmDurationSeconds
        +Int testRepetitions
    }
    class ApplicationRunner {
        +start(port:Int)
        +waitUntilReady(...): Long?
        +stop()
        +setDiscoveredPid(pid:Long)
    }
    class LoadGenerator {
        +prewarmScenario(...)
        +runScenario(...)
    }
    class EnergyProfiler {
        +start(...)
        +stop()
    }

    RunMeasuredScenarioTask --> MeasurementRunner : delegates
    MeasurementRunner --> MeasurementConfig : owns
    MeasurementRunner --> ApplicationRunner : composes
    MeasurementRunner --> LoadGenerator : composes
    MeasurementRunner --> EnergyProfiler : composes
```

## Data and artifacts

- **Scenario directory**: Created once per invocation by [`RunLayout.createScenarioDir()`](buildSrc/src/main/kotlin/measurement/model/RunLayout.kt:1); stores `petclinic.log`, `k6-prewarm-stdout.log`, and all repetition subfolders.
- **Repetition directory**: Houses `joularcore.csv`, `k6-summary.json`, raw stdout, and `metadata.json`. Each entry inherits deterministic naming to enable post-processing scripts to correlate repetitions with scenario batches.
- **Metadata schema**: Captures scenario name, absolute script path, timestamps, ports, resolved PID, artifact paths, and optional `error` notes. Designed for ingestion by analysis tools located in [`buildSrc/src/test/java/analysis`](buildSrc/src/test/java/analysis:1).

## Extensibility notes

1. Swap k6 for another generator by implementing [`ILoadGenerator`](buildSrc/src/main/kotlin/measurement/components/RunnerInterfaces.kt:24) and injecting the factory into [`MeasurementRunner`](buildSrc/src/main/kotlin/measurement/orchestration/MeasurementRunner.kt:28).
2. Add new profiler backends via [`IEnergyProfiler`](buildSrc/src/main/kotlin/measurement/components/RunnerInterfaces.kt:19), keeping JoularCore as the default.
3. Introduce additional orchestration steps (e.g., synthetic data seeding) by extending [`MeasurementRunner.run()`](buildSrc/src/main/kotlin/measurement/orchestration/MeasurementRunner.kt:32) before the repetition loop.
4. Export richer metadata by updating [`RunLayout`](buildSrc/src/main/kotlin/measurement/model/RunLayout.kt:1) to generate extra files and referencing them from `metadata.json`.

Refer back to the [User Guide](documentation/USER_GUIDE.md:1) for operator-centric instructions.
