---
type: Report
title: "Fork overhead spike: one engine fork per module vs one per reactor"
description: Measures what one engine fork costs (boot, builder load, a small compile) and what batching N independent per-jar modules into one fork saves, with JVM flags and AppCDS for comparison. One fork per module costs about 1.4 s each; one batch fork for 20 modules takes about 2 s, but the plugin's mojo model makes batching a medium-sized change. Recommends trying the cheap JVM and AppCDS options first.
tags: [report, spike, engine, performance, fork, appcds, reactor]
timestamp: 2026-11-24T14:00:00+01:00
resource: ../../src/it/spike-fork/run.sh
---

# Fork overhead spike

Question from [plan.md phase 4](../plan.md) ("one fork per reactor") and [0010](../decisions/0010-forked-jvm-driver.md)
("a later optimisation could build a whole reactor in one fork"): is one JVM per module worth removing?

## Machine and JVM

- CPU: Apple M3 Max (`machdep.cpu.brand_string`), 14 logical cores (`hw.ncpu`), macOS Darwin 27.2.0.
- Java: OpenJDK 25.0.5.1+2 (64-Bit Server VM, sharing enabled), `java -version`.
- Engine: `majestik.jar` and `generic_builder.magik` from `compat/engine`, read only.
- Every number is a wall-clock time, 3 runs, reported as the median. Runs are sequential, nothing else was running.

## Results (median seconds, runs in brackets)

| # | Case | Median | Runs |
|---|---|---|---|
| 1 | Bare engine boot (driver prints one line) | 1.40 | 1.40, 1.65, 1.19 |
| 1 | boot, `-XX:TieredStopAtLevel=1 -XX:+UseSerialGC` | 1.02 | 1.10, 0.99, 1.02 |
| 1 | boot, AppCDS (`-XX:SharedArchiveFile`) | 1.01 | 1.01, 1.01, 0.95 |
| 1 | boot, AppCDS + C1 + SerialGC | 0.84 | 0.83, 0.84, 0.87 |
| 2 | boot + `runtime_driver.run(generic_builder.magik)` | 1.16 | 2.90, 1.16, 1.14 |
| 2 | same, AppCDS | 0.98 | 0.99, 0.97, 0.98 |
| 3 | one module, `hello` (plugin-style driver, `build_one`) | 1.28 | 1.30, 1.27, 1.28 |
| 3 | same, C1 + SerialGC | 1.16 | 1.17, 1.15, 1.16 |
| 3 | same, AppCDS | 1.14 | 1.19, 1.14, 1.09 |
| 3 | same, AppCDS + C1 + SerialGC | 1.03 | 1.01, 1.03, 1.04 |
| 4a | N=5, one fork per module (sequential) | 6.64 | 7.06, 6.64, 6.40 |
| 4b | N=5, one fork, `build_separate_jars(names)` | 1.56 | 1.48, 1.56, 1.61 |
| 4c | N=5, one fork, sequential `build_one` calls | 1.71 | 1.88, 1.71, 1.56 |
| 4a | N=10, one fork per module | 13.74 | 13.56, 13.74, 14.43 |
| 4b | N=10, `build_separate_jars` | 1.80 | 1.87, 1.73, 1.80 |
| 4c | N=10, `build_one` loop | 1.75 | 1.75, 1.70, 1.75 |
| 4a | N=20, one fork per module | 28.60 | 29.56, 28.60, 27.41 |
| 4b | N=20, `build_separate_jars` | 1.96 | 1.96, 1.81, 1.96 |
| 4c | N=20, `build_one` loop | 2.26 | 3.01, 2.22, 2.26 |
| 4a | N=20, one fork per module, AppCDS + C1 + SerialGC | 23.41 | 23.41, 24.23, 23.18 |
| 4b | N=20, `build_separate_jars`, AppCDS + C1 + SerialGC | 1.55 | 1.61, 1.55, 1.54 |

Per-fork cost in the fork model is about 1.33 s (N=5), 1.37 s (N=10) and 1.43 s (N=20) per module.
Reference (5, one run only): `src/it/reactor-deps` invoker `build.log` (2026-11-24 17:40) reports
`Total time: 3.706 s` for a 3-module reactor with 2 engine forks (bar, foo). Maven's own JVM start is not
included in that figure.

### Module set (case 4)

Independent modules `fk001` … `fk020`, each `ships_in_fat_jar false`, no `requires`, one exemplar with `new()`.
Same shape as `src/it/hello`. Chains were not measured.

- 4a stages one comp_root per module, as the plugin does, and runs one `build_one` driver per fork.
- 4b stages one comp_root with the first N modules and calls `build_separate_jars(names)` once.
- 4c uses the same comp_root and calls `build_one` N times in one driver.

### Output equivalence

`compare.py` checks every module jar against its per-fork jar. The class counter (`__<digits>`) is masked
for the second comparison.

- Fork vs batch (N=20): 20 of 20 modules are identical after masking the class counter. Raw sha256 matches
  only for `fk001`; the rest differ by the counter, as in
  [the dependency-loading report](2026-11-21-dependency-loading-spike.md) (`foo__foo__77` vs `foo__foo__76`).
- Fork vs loop (N=20): same result, 20 of 20 after masking.
- Every batch and loop build reported `built <name>` for each module, and every run exited 0.

### AppCDS

`-XX:ArchiveClassesAtExit=target-spike4/app.jsa` was trained on the `hello` compile (`cds_train.log`, exit 0,
archive 16.8 MB). With `-Xshare:on -XX:SharedArchiveFile=…` the boot loads 2068 of 3439 classes from the
archive. Default boot loads 1037 of 3679 from the JDK base archive. So the archive is really used. Other
training workloads (for example the batch) were not tried.

## Findings

1. A fork costs about 1.3 s, almost all of it boot plus builder load (1.16 s for boot + builder against 1.28 s
   for boot + compiling hello). The compile itself for a tiny module is about 0.1 s.
2. Batching removes the per-module boot. 20 modules take 1.96 s in one fork against 28.6 s in 20 forks, a
   14x difference. The batch uses the engine's own `build_separate_jars` topo walk, and its outputs match the
   per-fork jars apart from the class counter.
3. JVM flags and AppCDS cut the fork cost by about 0.4 s (1.28 s to 1.03 s for hello, 1.40 s to 0.84 s for a
   bare boot). For 20 forks that is 28.6 s down to 23.4 s, about 18%. They do not change the fork count.
4. C1-only (`TieredStopAtLevel=1`) lowers peak compile speed. These numbers come from tiny modules, so the
   compile-time cost on a real, larger module was not measured. Check that before shipping the flag.
5. `build_one` in a loop (4c) is about 10–15% slower than `build_separate_jars` (4b) at N=20 and gives the same
   output. It is a fallback if the topo walk ever needs to be avoided. Batch is not required for the saving,
   only the single JVM is.
6. Not measured: real product modules (where compile time probably dominates the 1.3 s boot), chains of
   `requires` (where each fork reloads the whole dependency closure today), `-XX:+AutoCreateSharedArchive`
   (JDK 19+, could replace the explicit training step), and the Maven-side overhead of the reactor.

## Complexity of one fork per reactor

What it takes, against the plugin's per-project mojo model (`CompileMojo` runs once per module):

- A session-scoped aggregator goal (`aggregator=true`, bound before `compile` in the root project, or a
  reactor-scoped plugin context) that collects all `magik-module` projects from `session.getProjects()` and
  stages one comp_root with every product and group.
- A batch driver that calls `build_separate_jars(names)` with the stale modules only. The stamp per module
  (`BuildStamp`) decides which names go in.
- Output routing: the batch writes into one libs dir, so each module's `target/magik/libs/<jar>` must be
  copied or linked back. The per-module `CompileMojo` then checks the jar and the sentinel as today.
- Failure handling: one bad module fails the whole batch. Per-module logs and the `MAJESTIK_BUILD_COMPLETE`
  check need to be split back out per module.
- Maven threading: `-T` parallel builds break the "built before the mojo reads it" ordering, so the
  aggregator must block or each mojo must wait on the shared result. Maven 4 changed the project and session
  types (see the known-issues note in `plan.md`), so this needs an IT on each.
- Engine state: the builder is process-global ([0010](../decisions/0010-forked-jvm-driver.md)), so a batch of
  two different engine versions cannot mix. The batch must be keyed by engine version.

Estimate: medium to high, two to four days including IT. It touches `CompileMojo`, `CompRootStager`,
`DriverWriter`, `BuildStamp` and adds a goal.

## Recommendation

(a) Do not implement one-fork-per-reactor yet. Its benefit is about 1.3 s per module and grows with the
number of small modules; a 5-module reactor saves about 5 s. Real modules may be far bigger than `hello`,
so the saving may be small next to compile time. Measure one real product module first. Revisit batching only
if fork overhead is still a large share of the reactor build afterwards.

(b) Try the cheap options first. `-XX:TieredStopAtLevel=1 -XX:+UseSerialGC` and AppCDS together cut each fork
by about 0.4 s, with one archive written under `target/magik/` at first build. Before adopting C1, time a
large module compile to check it does not regress. A quick test to add: `-XX:+AutoCreateSharedArchive
-XX:SharedArchiveFile=target/magik/engine.jsa`, which avoids a separate training step.

## Reproduce

```sh
REPS=3 NS="5 10 20" src/it/spike-fork/run.sh
```

The script rebuilds `target-spike4/` from scratch (it does not touch other `target*` dirs), prints per-run
lines, the output equivalence and a summary. Helpers: `src/it/spike-fork/wall.py` (timing) and
`src/it/spike-fork/compare.py` (jar comparison). Raw results: `target-spike4/results.tsv`; logs:
`target-spike4/logs/`; full run output: `target-spike4/run.out`.

Commands used for the AppCDS measurement, as run inside `target-spike4/drivers/`:

```sh
java -XX:ArchiveClassesAtExit=../app.jsa -cp $JAR com.keronic.majestik.runtime.Main hello.magik
java -XX:SharedArchiveFile=../app.jsa -cp $JAR com.keronic.majestik.runtime.Main hello.magik
```
