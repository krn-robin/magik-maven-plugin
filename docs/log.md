# docs/ Update Log

## 2026-12-22

### Fat-jar rule dropped (decision 0018)

- [0018](decisions/0018-fat-jar-membership-is-the-engines.md): NEW, proposed. The plugin no longer checks `ships_in_fat_jar`; Majestik decides fat-jar membership from `scripts/layer-manifest.txt`. Needs an engine entry point that declares a module's layer before per-module compile works on the new engine.
- [architecture.md](architecture.md): the `ModuleDef` row, the fat-jar paragraph and the generate-poms bullet read the engine rule; timestamp bumped.
- [0018](decisions/0018-fat-jar-membership-is-the-engines.md) and [plan.md](plan.md): record the engine's single-target build (uncommitted, untested on the engine side) and that the local snapshots fail with `Undefined global: generic_builder`, so neither is pinned. The plugin stays on 2026.11.18.3.
- [plan.md](plan.md): phase 1 and 2 lines drop the fat-jar rejection; engine gaps list the layer declaration, the checkout smoke failure and the release checksum mismatch (candidates, not filed); timestamp bumped.

## 2026-12-17

### Plan status refreshed

- [plan.md](plan.md): status line moved to commit 43b0161 with the current counts, 180 unit tests and 15 ITs, both verified green by `mvn verify` and `mvn -Prun-its verify`. Previous count (167 unit tests, 11 ITs in the 2026-11-24 entry) was stale. Timestamp bumped.

## 2026-11-24

### Opt-in fast engine start

- [decisions/0017-fork-batching-deferred.md](decisions/0017-fork-batching-deferred.md): status note. The fast-start option is implemented as `magik.fastStart`, not `magik.jvmArgs`. Batching is still deferred. C1 is not yet timed on a large module.
- [plan.md](plan.md): phase 4 fast-start line marked done, with C1 validation still open.
- [architecture.md](architecture.md): one paragraph on fast start after the incremental build section.
- Code: `engine/FastStart` (flags, per-project archive named by classpath digest, pruning), used by `CompileMojo` and `TestMojo`; `EngineLibs` keeps mtimes. IT `fast-start`. Measured with the spike's harness: fork median 1.30 s default, 1.36 s with a cold archive, 1.01 s with a warm archive; output jar byte-identical.

### magik:test implemented

- [plan.md](plan.md): phase 5 done; ITs, design points and unverified items listed.
- [architecture.md](architecture.md), [decisions/0016-magik-test-packaging.md](decisions/0016-magik-test-packaging.md), [decisions/index.md](decisions/index.md): magik:test implemented, 0016 still proposed.

### magik:test decisions and fork batching, 0015 to 0017

- [decisions/0015-tests-in-sibling-project.md](decisions/0015-tests-in-sibling-project.md): new, accepted. Magik tests live in a sibling `<module>_test` project, decided by the user on 2026-11-24, so test modules stay loadable in a real Smallworld session. Summarises the munit spike: `build_one` skips `*_test` modules, tests compile through `module_source_files`, munit transients are run by hand, test jars get no manifest row, and a plugin listener's `RESULT`/`SUMMARY` lines become Surefire XML. Evidence: the [munit spike](reports/2026-11-24-munit-test-spike.md).
- [decisions/0007-tests-deferred.md](decisions/0007-tests-deferred.md): amended by 0015 (`amended_by` and a one-line note; status stays `accepted`). Its open point on test location is answered.
- [decisions/0016-magik-test-packaging.md](decisions/0016-magik-test-packaging.md): new, proposed. `magik-test` packaging and its lifecycle (check-dependencies, test-compile driver, `magik:test` in the test phase, package, install/deploy 3.1.3); munit from the engine release artifact `com.keronic.majestik:munit`; results to `target/surefire-reports/TEST-<module>.xml`; failure rules; honours `skipTests` and `maven.test.failure.ignore`. Implementation in progress, not done and not verified by an IT.
- [decisions/0017-fork-batching-deferred.md](decisions/0017-fork-batching-deferred.md): new, proposed. One fork per reactor is deferred until measured on a real product. The cheaper first step is opt-in fast-start JVM options (AppCDS, C1, SerialGC: about 0.4 s per fork), with C1 to be validated on a large module. Evidence: the [fork-overhead spike](reports/2026-11-24-fork-overhead-spike.md).
- [decisions/index.md](decisions/index.md): lists 0015, 0016 and 0017; 0007 noted as amended by 0015.

### generate-poms in architecture and plan

- [architecture.md](architecture.md): components table adds `GeneratePomsMojo`, `ProductScanner`, `PomTemplates` and `PluginDefaults` (filtered `defaults.properties`). New sections "Converting an existing product" and "Testing (in progress, 0015/0016)". Timestamp bumped.
- [plan.md](plan.md): status as of 2026-11-24 (commit 6f53498; 146 unit tests and 11 ITs green). Phase 4: `generate-poms` done, no archetype needed for now; one fork per reactor deferred per 0017; fast-start JVM options planned. New Phase 5, `magik:test`, marked in progress. Later keeps engine publishing. Timestamp bumped.
- [AGENTS.md](../AGENTS.md): layout lists `generate-poms`, the `generate/` package and `src/main/resources-filtered/`. Timestamp bumped.

### Engine gaps list

- [plan.md](plan.md): new "Engine gaps (candidate tasks, not filed)" section. Six gaps from the munit spike (`build_one` exit code for unknown modules, no manifest row for `*_test` jars, no munit transients run for a `-cp` jar, `munit_xml_base` only as source, no documented listener base class, no test-class enumeration). From earlier work: the `generic_builder` Grammar comment on root `load_list` paths, and draft task 14380 (not filed).

### Compile with dependency jars implemented

- [decisions/0014-compile-with-dependency-jars.md](decisions/0014-compile-with-dependency-jars.md): status line now implemented and verified by the `compile-time-dependency` IT.
- [plan.md](plan.md), [architecture.md](architecture.md): 0014 marked done; `EngineLibs` stages majestik.jar and dependency jars in `target/magik/engine-libs/`.

### Compile with dependency jars, decision 0014

- [decisions/0014-compile-with-dependency-jars.md](decisions/0014-compile-with-dependency-jars.md): new, accepted. Compile puts `majestik.jar` and the resolved dependency jars on the fork's classpath, and the driver calls `load_module` for each dependency before `build_one`; the build stamp includes the dependency jar hashes. Evidence: the [compile-time dependency spike](reports/2026-11-21-compile-time-dependency-spike.md). Implementation in progress, not verified by an IT.
- [decisions/0012-classpath-module-loading.md](decisions/0012-classpath-module-loading.md): amended by 0014 (status stays `accepted`). Its compile classpath point is replaced; engine task 14380 and the `magik:assemble` stopgap stand.
- [decisions/index.md](decisions/index.md): lists 0014 under Dependencies; 0012 noted as amended by 0014.

### Architecture and plan after the code commit

- [architecture.md](architecture.md): components table adds `LoadList`, `BuildStamp`, `JavaSelector`, `ToolchainJava`, `ModuleJars` and `RuntimeAssembler`; `AssembleMojo` is no longer "in progress". New build data flow section (load-list check, stamp, stage, engine classpath, driver, fork, check, stamp) and an incremental build section (`-Dmagik.force`, `-Dmagik.skip`). Compile classpath section follows 0014 and marks it in progress.
- [plan.md](plan.md): status as of 2026-11-24. Phase 2 done (hello, module-dir, bad-load-list, fat-jar-rejected). Phase 3 done apart from compile with dependency jars (in progress, IT `compile-time-dependency` planned). Phase 4: incremental build and JDK/`magik.java` selection done; one fork per reactor and archetype still open. Known issues: the compile-time dependency item is resolved by the spike and 0014; the load-list grammar comment in `generic_builder` is a candidate engine doc fix.

### Code commit accabac

- Recorded from the commit: incremental compile with a `build.stamp`, JDK selection (`magik.java`, toolchain, `java.home`), load-list pre-check in `LoadList`, six new ITs (`module-dir`, `bad-load-list`, `fat-jar-rejected`, `sync-fixes-drift`, `external-dependency`, `incremental`), and the compile-time dependency spike and report.

## 2026-11-21

### magik:assemble, reactor ITs, install-plugin pin

- [plan.md](plan.md): `magik:assemble`, the `reactor-deps` and `dependency-drift` ITs done; Maven 4 install-plugin issue and the 3.1.3 pin in `components.xml` recorded.
- [decisions/0012-classpath-module-loading.md](decisions/0012-classpath-module-loading.md), [plan.md](plan.md): engine task number 14380 filled in.

### Dependency loading spike, decision 0012

- [reports/](reports/index.md): new directory index; lists the [dependency-loading spike](reports/2026-11-21-dependency-loading-spike.md).
- [decisions/0012-classpath-module-loading.md](decisions/0012-classpath-module-loading.md): new, accepted. Compile uses `majestik.jar` alone; per-jar modules load from the classpath via engine task 14380 (`~/src/majestik/tasks/tasks/task14380-load-module-finds-classpath-module-jars.md`, draft); `magik:assemble` is a stopgap.
- [decisions/0008-prebuilt-dependency-compilation.md](decisions/0008-prebuilt-dependency-compilation.md): status `superseded` by 0012; superseded note added. No other change.
- [architecture.md](architecture.md): components table updated to the code; compile classpath and dependency section per 0012; engine-provided modules come from `module_manifest.txt` (15 modules).
- [plan.md](plan.md): phase 0 done, phase 1 done, phase 2 done (hello IT), phase 3 mostly done; known issues and follow-ups added.

### Engine version scheme, decision 0013

- [decisions/0013-engine-version-scheme.md](decisions/0013-engine-version-scheme.md): new, proposed. Version `YYYY.MM.DD.N` from the PROVENANCE `engine_tag` (first installed: `2026.11.18.3`); installed by `scripts/install-engine-release.sh`; builder zip classifier `builder`; checksums against `ENGINE.sha256`.
- [decisions/index.md](decisions/index.md): lists 0012 and 0013; 0008 marked superseded; 0010 and 0011 noted as implemented, awaiting confirmation.

### Implementation status and AGENTS.md

- [AGENTS.md](../AGENTS.md): build table gains `scripts/install-engine-release.sh <release-dir>` and the `-Dbuild.dir=target-x` tip for parallel builds.
- [index.md](index.md): links the reports directory.

### Project setup

- [index.md](index.md): new OKF bundle root.
- [architecture.md](architecture.md): first version of the architecture.
- [plan.md](plan.md): phases 0–4, starting with the dependency-loading spike.
- [decisions/](decisions/index.md): decisions 0001–0011 from the setup interview (0008 open, 0010–0011 proposed).
