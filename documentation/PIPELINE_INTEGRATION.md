# Energy Measurement Pipeline Integration

This document explains how to execute every available k6 scenario on each GitHub push and surface their energy metrics on a published dashboard. It complements the operator instructions in [`documentation/USER_GUIDE.md`](documentation/USER_GUIDE.md:1) and the runtime design in [`documentation/ARCHITECTURE.md`](documentation/ARCHITECTURE.md:1).

## Objectives

1. Guarantee that every scenario under [`scenarios/`](scenarios:1) is executed in CI using the Gradle task [`runMeasuredScenario`](buildSrc/src/main/kotlin/tasks/RunMeasuredScenarioTask.kt:27).
2. Capture profiler (`joularcore.csv`) and k6 artifacts per scenario and persist them as GitHub Action artifacts.
3. Normalize results into dashboard-friendly JSON so stakeholders can visualize regressions across commits.

## Trigger and environments

| Concern | Decision |
| --- | --- |
| CI trigger | `push` and `pull_request` events on the default branch. |
| Runner image | `ubuntu-latest` with Docker disabled (k6 is executed as a binary by [`LoadGenerator`](buildSrc/src/main/kotlin/measurement/components/LoadGenerator.kt:15)). |
| Tooling | JDK 21 (aligns with [`spring-petclinic/`](spring-petclinic:1)), k6 CLI, JoularCore binary (built via `./gradlew buildJoularCore`). |
| Secrets | Optional `JOULARCORE_VERSION_OVERRIDE`, `K6_TOKENS` if private cloud endpoints are used. |
| Concurrency | Single runner executes a matrix of scenarios sequentially to avoid oversubscription of profiler resources. |

> Tip: cache the JoularCore build directory (`build/tools/joularcore-src`) and Gradle caches to keep runtimes acceptable (<20 minutes for the full scenario suite).

## Pipeline overview

```mermaid
flowchart TD
    Push[GitHub push or PR] --> CI[CI workflow dispatch]
    CI --> Prep[Checkout + JDK 21 + cache restore]
    Prep --> JoularCore[buildJoularCore task]
    JoularCore --> Matrix[Scenario matrix job]
    Matrix --> Run[runMeasuredScenario per scenario]
    Run --> Artifacts[Upload build/measurements + metadata.json]
    Artifacts --> Summaries[Aggregate summary JSON]
    Summaries --> Dashboard[Publish dashboard bundle]
```

## Scenario coverage

| Category | Glob | Description | Execution profile |
| --- | --- | --- | --- |
| Method tests | `scenarios/Unit Test Scenarios/Method Tests/*.js` | CRUD flows mapped to automated test coverage (owners, vets). | `-Piterations=50`, `-PtestRepetitions=3`. |
| Component tests | `scenarios/Unit Test Scenarios/Component Tests/*.js` | Chained view flows and partial sequences. | `-Piterations=20`, `-PtestRepetitions=3`. |
| End-to-end sequences | `scenarios/*.js` (non-unit folders) | Long-running cross-component journeys (e.g., [`component-full-flow-100.js`](scenarios/component-full-flow-100.js:1)). | Duration-based (`-Piterations` omitted), `-PtestRepetitions=2`. |

The matrix definition pulls scenario file paths via `git ls-files 'scenarios/**/*.js' | grep -v archive` to ensure new scripts are automatically covered.

## Workflow stages

1. **Preparation**
   - Restore Gradle and JoularCore caches.
   - Run `./gradlew buildJoularCore --no-daemon --console=plain -Pcargo.path=$CARGO_PATH` once; mark the resulting binary path in the job outputs for reuse.
2. **Scenario matrix execution**
   - Define a `strategy.matrix.scenario` with entries `{ path, iterations, repetitions }` derived from the table above.
   - For each matrix entry run:
     ```bash
     ./gradlew runMeasuredScenario \
       -Pscenario="${{ matrix.scenario.path }}" \
       -Piterations=${{ matrix.scenario.iterations }} \
       -PtestRepetitions=${{ matrix.scenario.repetitions }} \
       -PjoularCoreExecutablePath="${{ needs.build.outputs.joularcore_path }}" \
       -PappPort=$((8000 + ${{ strategy.job-index }}))
     ```
   - Persist `build/measurements/**` and top-level `metadata.json` files using `actions/upload-artifact` with the scenario-safe name.
3. **Summary generation**
   - After the matrix completes, run a `node` (or Kotlin) script that parses each uploaded `metadata.json` and `k6-summary.json` to produce a normalized payload:
     ```json
     {
       "commit": "<sha>",
       "scenario": "owners-list-50",
       "meanWatts": 28.6,
       "joules": 92.1,
       "k6P95": 310
     }
     ```
   - Store summaries under `build/dashboard/data/<commit>.json`.
4. **Dashboard publish**
   - Zip `build/dashboard` (static HTML + charts) and deploy via `actions/upload-pages-artifact` so GitHub Pages reflects the latest measurements.

## Dashboard architecture

```mermaid
flowchart LR
    Raw[build/measurements run folders] --> Parser[Summary parser]
    Parser --> Catalog[data/catalog.json]
    Catalog --> Charts[Static dashboard]
    Charts --> Pages[GitHub Pages]
```

- **Parser inputs**: `metadata.json`, `k6-summary.json`, `joularcore.csv` per repetition.
- **Catalog schema**: commit SHA, scenario, iteration count, JoularCore aggregates (mean watts, joules), k6 latency percentiles, pass/fail flag.
- **Visualization**: static site (e.g., SvelteKit or vanilla HTML) using Plotly or Chart.js with filters by scenario category and date.

## Sample GitHub Actions skeleton

```yaml
name: energy-measurements

on:
  push:
    branches: [ main ]
  pull_request:

jobs:
  build-tools:
    runs-on: ubuntu-latest
    outputs:
      joularcore: ${{ steps.locate.outputs.path }}
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '21'
      - uses: actions/cache@v4
        with:
          path: |
            ~/.gradle/caches
            ~/.gradle/wrapper
            build/tools/joularcore-src
          key: ${{ runner.os }}-${{ hashFiles('buildSrc/**', 'build.gradle.kts') }}
      - run: ./gradlew buildJoularCore --no-daemon --console=plain
      - id: locate
        run: |
          echo "path=$(pwd)/build/tools/joularcore-src/joularcore-*/target/release/joularcore" >> "$GITHUB_OUTPUT"

  run-scenarios:
    needs: build-tools
    strategy:
      matrix:
        scenario:
          - { path: "scenarios/Unit Test Scenarios/Method Tests/owners-list-50.js", iterations: 50, repetitions: 3 }
          - { path: "scenarios/component-full-flow-100.js", iterations: 0, repetitions: 2 }
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '21'
      - run: sudo apt-get update && sudo apt-get install -y k6
      - name: Run scenario
        run: |
          EXTRA_ITERATIONS=""
          if [ ${{ matrix.scenario.iterations }} -gt 0 ]; then
            EXTRA_ITERATIONS="-Piterations=${{ matrix.scenario.iterations }}"
          fi
          ./gradlew runMeasuredScenario \
            -Pscenario="${{ matrix.scenario.path }}" \
            -PtestRepetitions=${{ matrix.scenario.repetitions }} \
            $EXTRA_ITERATIONS \
            -PjoularCoreExecutablePath="${{ needs.build-tools.outputs.joularcore }}"
      - uses: actions/upload-artifact@v4
        with:
          name: measurements-${{ matrix.scenario.path }}
          path: build/measurements/**

  publish-dashboard:
    needs: run-scenarios
    runs-on: ubuntu-latest
    if: github.ref == 'refs/heads/main'
    steps:
      - uses: actions/checkout@v4
      - run: npm ci --prefix tools/dashboard && npm run build --prefix tools/dashboard
      - uses: actions/upload-pages-artifact@v3
        with:
          path: tools/dashboard/dist
       - uses: actions/deploy-pages@v4
```

## Repository implementation status

- The production workflow lives at [`.github/workflows/energy-measurements.yml`](.github/workflows/energy-measurements.yml:1) and follows the four-stage topology (build tools → scenario matrix → summarize → publish).
- Scenario enumeration is automated by [`scripts/materialize-scenario-matrix.mjs`](scripts/materialize-scenario-matrix.mjs:1), which keeps the job matrix aligned with [`scenarios/`](scenarios:1).
- Measurement normalization is handled by [`scripts/collect-measurements.mjs`](scripts/collect-measurements.mjs:1), producing `build/dashboard/data/*.json` artifacts consumed in CI and locally.
- The static dashboard bundle under [`tools/dashboard`](tools/dashboard/package.json:1) exposes a lightweight build (`npm run build --prefix tools/dashboard`) that copies `build/dashboard/data` into a deployable Pages artifact.
- Manual rehearsals are supported through the workflow’s `workflow_dispatch` trigger; operators can specify an optional `scenario_glob` input (same glob syntax as `git ls-files`) to limit runs when testing feature branches without opening PRs.

## Operational considerations

- **Runtime**: Expect 4-6 minutes per scenario; stagger matrix entries if GitHub applies job limits. Consider splitting method/component/end-to-end suites into parallel jobs.
- **Flakiness**: capture `petclinic.log` and `k6-stdout.log` (already emitted by [`RunLayout`](buildSrc/src/main/kotlin/measurement/model/RunLayout.kt:1)) for debugging; surface failure reasons in dashboard metadata.
- **Version skew**: pin k6 and JoularCore versions via workflow inputs so historical runs remain comparable.
- **Security**: JoularCore build pulls sources from GitHub; verify checksums if the runner is within a restricted network.

## Next steps

1. Create `tools/dashboard` scaffolding (CLI or web bundle) that consumes the summary JSON.
2. Implement a parser (`scripts/collect-measurements.ts`) that walks `build/measurements` and emits dashboard catalog files.
3. Update `.github/workflows/ci.yml` to import the new jobs, replacing the placeholder CI once stability is validated.
4. Add alerts (e.g., GitHub Checks annotations) when energy metrics regress beyond configurable thresholds.

Coordinate future edits with the guidance in this document to keep the CI workflow, measurement orchestration, and dashboard output aligned.
