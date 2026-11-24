---
type: Report
title: "magik:test spike: running munit tests of a per-jar module"
description: Spike for the deferred magik:test goal (ADR 0007). A calc module and a calc_test munit module build and run end to end without Maven. generic_builder.build_one cannot target *_test modules (it exits 0 silently), so the test module is compiled through module_source_files and its transients are run from the classpath. Results come out as one RESULT line per test (a Magik listener) or as munit's own JUnit-like XML, but neither path makes the process exit non-zero for XML. Recommends a sibling <module>_test module, compiled to a jar, with the plugin deciding pass or fail from the parsed results.
tags: [report, spike, testing, munit, engine, magik-test]
timestamp: 2026-11-24T14:00:00+01:00
resource: ../../src/it/spike-munit/run.sh
---

# magik:test spike: running munit tests of a per-jar module

Question: how could a future `magik:test` goal compile and run munit tests for a module, and collect
results it can turn into a build verdict? This is the spike that [0007](../decisions/0007-tests-deferred.md)
left open. Everything is reproduced by [`src/it/spike-munit/run.sh`](../../src/it/spike-munit/run.sh).
No Maven was run and nothing under `~/src/majestik` was modified. Outputs are in `target-spike3/`.

## Engine facts gathered

- **Test convention.** SW tests live in a sibling `<module>_test` module. Its `module.def` has
  `requires <module> munit_base` and, for munit's own suites, a `tests_modules` cross-link and a `test`
  stanza (`name`, `framework munit`, `args <test_case>`). See
  `~/src/munit/munit/modules/magik_mock_test/module.def`. The engine's own test modules follow the same
  shape (`src/test/magik/majestik_test/vm/runtime_test/module.def`), with `tests_modules` cross-links.
- **Test case.** A subclass of `sw:test_case` (`def_slotted_exemplar(..., @sw:test_case)`), with
  `test_*` methods and `assert_equals(expected, actual, message)`. Failures are `assertion_failed_warning`;
  any other condition is an error.
- **Builder.** `generic_builder.discover_modules()` (through `list_modules_dir`) skips every
  `*_test` directory, so `build_one("calc_test")` finds no module. `build_munit_jar.magik` shows the way
  round this: `generic_builder.module_source_files(unit)` reads `<project_root>/<unit>/load_list.txt` for
  any unit name, and the caller compiles the files itself with `magik_compiler`.
- **Runtime.** `munit-1.jar` holds munit's classes (`magik.majestik.munit__*`) and a `compiledBootstrap.list`.
  `Main` does **not** run those transients for a `-cp` jar. `run_runtime_tests.magik` and
  `tooling/tools/gap_drivers/load_krn_core.magik` call
  `majestik:compiled_module_runner.run_transients(system_class_loader(), "magik.majestik.munit__")` first.
  Without it, `sw:test_case` and `sw:mtest_result` are unset.
- **Reporting in the engine.** `run_runtime_tests.magik` prints `[case] TESTS: N passed, M failed, K skipped`
  lines and a `TESTS:` total, exits non-zero on failure, and writes JUnit XML when `MAJESTIK_JUNIT_XML` is set
  (`runtime_test_reporter.int!write_junit_report`). That reporter belongs to the engine's own harness. It is not
  reusable for a user module without a copy.
- **munit's reporters.** `munit_base` has `mtest_result` with listeners (`add_listener`), notified through
  `notify_listeners`. `munit_xml_base` (not in `munit-1.jar`, sources only) has `xml_test_runner`, which writes a
  JUnit-like `<testsuite>`/`<testcase>` document.

## Commands

```sh
sh src/it/spike-munit/run.sh
```

What it does, in order:

1. Stages `comp_root/spike/product.def` and `comp_root/spike/modules/{calc,calc_test}`, copies `majestik.jar`
   to `engine-libs/`, and generates `driver-calc.magik` from the plugin's `driver.magik.tmpl` (same
   substitutions as `CompileMojo`). Runs `java -cp engine-libs/majestik.jar com.keronic.majestik.runtime.Main`.
2. Negative check: the same driver with `calc_test` as the module name, to see what `build_one` does.
3. Compiles `calc_test` through `module_source_files` (`build_test_module.magik.tpl`, the `build_munit_jar`
   pattern).
4. Co-locates `majestik.jar`, `munit-1.jar`, `calc.jar` and `calc_test.jar` in `target-spike3/run/` and runs
   `run_tests.magik` (listener) and `run_xml.magik` (munit XML runner).

Key commands, as run:

```sh
java -cp engine-libs/majestik.jar com.keronic.majestik.runtime.Main driver-calc.magik
java -cp engine-libs/majestik.jar com.keronic.majestik.runtime.Main driver-build_one-calc_test.magik
java -cp engine-libs/majestik.jar com.keronic.majestik.runtime.Main driver-test-calc_test.magik
java -cp majestik.jar:munit-1.jar:calc.jar:calc_test.jar com.keronic.majestik.runtime.Main run_tests.magik
SPIKE_MUNIT_DIR=~/src/munit java -cp majestik.jar:munit-1.jar:calc.jar:calc_test.jar com.keronic.majestik.runtime.Main run_xml.magik
```

## Verbatim output

Step 1, `calc.jar` (exit 0):

```
=== calc (calc) ===
  [1/1] spike/modules/calc/source/calc.magik
  wrote 1 entries to /Users/robin.putters/src/magik-maven-plugin/target-spike3/libs/calc.jar
built calc -> 1 entries
MAJESTIK_BUILD_COMPLETE calc
```

Step 2a, `build_one` on the test module (exit **0**, no jar):

```
build_one: unknown module calc_test
```

Step 2b, `calc_test` compiled through `module_source_files` (exit 0, `calc_test.jar` written):

```
=== compiling calc_test (1 files) ===
  + /Users/robin.putters/src/magik-maven-plugin/target-spike3/comp_root/spike/modules/calc_test/source/calc_test_case.magik
MAJESTIK_BUILD_COMPLETE calc_test
```

Step 3, listener run (exit **1**):

```
RESULT calc_test_case test_add_errors() error test_add_errors() [user:calc_test_case] : 'condition(does_not_understand: Object a calc does not understand message subtract() with arguments: 2, 1)'
RESULT calc_test_case test_add_passes() pass 
RESULT calc_test_case test_add_fails() fail test_add_fails() [user:calc_test_case] : 'deliberately wrong expectation'
SUMMARY tests=3 failures=1 errors=1
```

Step 3, munit XML runner (`junit-like.xml`, exit **0** despite one failure and one error):

```
<?xml version="1.0" encoding="ISO-8859-15" ?>
<testsuite errors="1" failures="1" tests="3" name="calc_test_case" time="0.12100000">
  <testcase classname="calc_test_case" name="test_add_errors()" time="0.047000000" status="Failed">
    <error type="condition(does_not_understand: Object a calc does not understand message subtract() with arguments: 2, 1)">
      <![CDATA[
---- traceback ----
...
      ]]>
    </error>
  </testcase>
  <testcase classname="calc_test_case" name="test_add_passes()" time="0.0090000000" status="Passed"/>
  <testcase classname="calc_test_case" name="test_add_fails()" time="0.032000000" status="Failed">
    <failure message="deliberately wrong expectation" type="assertion_failed_warning">
      <![CDATA[
...
      ]]>
    </failure>
  </testcase>
</testsuite>
```

The XML runner's stdout also carries load noise before and after the document (`Removing exemplar match`,
`mixin test_listener_interface already exists`, and so on, from loading `munit_xml_base` sources). It is
separated with `sed -n '/^<?xml/,/^<\/testsuite>/p'`. The stderr log is empty.

## Findings

1. **Test modules cannot go through `build_one`.** `build_one("calc_test")` returns `_unset` after printing
   "unknown module", and the driver's sentinel check is skipped, so the process exits 0. `CompileMojo`'s
   sentinel check would catch it, but the engine should fail loudly.
2. **Test modules can be compiled without the builder's discovery.** `module_source_files("calc_test")` plus
   `magik_compiler` works with `majestik.jar` alone, with no munit on the compile classpath, because
   `@sw:test_case` only has to exist at load time. The jar is `calc_test.jar`, with the same layout as `calc.jar`.
3. **`load_module` does not register a test jar.** `write_bare_jvm` leaves `*_test` modules out of
   `per_jar_spec`, so `calc_test.jar` has no `module_manifest.txt` row. `load_module(:calc_test)` fails with
   `sw_module_no_such_module` ("Module calc_test.unset not known"). `calc.jar` does have the row, and
   `load_module(:calc)` works when `calc.jar` is beside `majestik.jar` and on `-cp` (0014). Running the test jar's
   transients directly works: `cmr.run_transients(cmr.system_class_loader(), "magik.majestik.calc_test__")`.
4. **munit's transients must be run explicitly.** Without `run_transients(..., "magik.majestik.munit__")`,
   `sw:test_case` is unset, and the test class fails to define.
5. **Listener contract.** `mtest_result` notifies ten messages (`start_test`, `end_test`, `add_error`,
   `add_failure`, `start_suite`, `end_suite`, `report_assert`, `not_run_slow_test`, `add_info` and the undocumented
   `after_each_test_run`). The listener must implement all of them. The `test_listener_interface` mixin is not
   defined from `munit-1.jar`, so the listener has no parent.
6. **Exit codes differ by reporter.** The listener path exits 1 on any failure or error. The XML runner exits 0
   regardless, so the plugin has to read `failures`/`errors` from the XML itself.
7. **Test discovery is hard-coded in the spike.** The runner names `calc_test_case`. A real `magik:test` needs the
   list of test classes. The SW source for that is the module.def `test` stanza (`args`), not enumeration.
8. **`test_*` names carry a `()` suffix** (`test_add_passes()`). Strip it when producing report names.

## Recommendation for the `magik:test` design

**(a) Where test modules live: a sibling `<module>_test` project.** It matches SW convention, the munit examples,
and 0007's note. `requires` names the module under test and `munit_base`, and the `test` stanza gives the
class names. The plugin then needs the test module built through the `module_source_files` route, not
`build_one`, and must not stage it under a real product group. An in-module test directory would be easier for Maven
but would differ from how SW lays out tests, so it is the second choice.

**(b) Compile to a jar, then run from the classpath.** The compile step then catches syntax and load-list errors
before any test runs, the way `magik:compile` does for the module. It needs no munit on the compile classpath.
Load from source at test time (what `run_runtime_tests` does with `load_file_list_runner.run`) is also possible,
but it moves compile errors into the test phase. Use `run_transients` for the test jar, not `load_module`, until
the manifest row exists (finding 3).

**(c) Results.** Ship a fixed Magik listener template with the plugin (as `driver.magik.tmpl` is), printing one
`RESULT <class> <test> <status> <detail>` line per test and a `SUMMARY` line, then
a completion sentinel such as `MAJESTIK_TEST_COMPLETE <module>`. The plugin parses those lines into
`target/surefire-reports/TEST-<class>.xml`, then fails the build (`MojoFailureException`) when the fork
exits non-zero, the sentinel or `SUMMARY` is missing, or `failures + errors > 0`. Treat a missing `SUMMARY` as a
failure, so a crashed run never reads as green. munit's `xml_test_runner` gives the same data in a
JUnit-like form with timing and tracebacks, but it needs `munit_xml_base` sources at run time (engine gap 4 below) and
exits 0, so it is the second choice.

**(d) Engine gaps (candidate engine tasks, not filed):**

1. `generic_builder.build_one` on a `*_test` module (or any unknown module) should exit non-zero.
2. `write_bare_jvm` should write the `module_manifest.txt` row for `*_test` modules too, or the engine should provide
   a supported test-jar load (today `load_module` of a test jar fails).
3. `Main` should run a `-cp` jar's `compiledBootstrap.list` transients for munit, or munit should expose one call
   (`munit.run_bootstrap()`), so a test runner does not need the `run_transients` prefix call.
4. Ship `munit_xml_base` in `munit-1.jar` (or a `munit-xml-1.jar`), so the XML reporter does not need sources,
   and keep its load noise off stdout.
5. A supported result-listener surface in munit: the ten-message contract should be documented, with a default
   no-op base class (or a mixin that is loaded in `munit-1.jar`).
6. Provide a supported way to enumerate a module's test classes from its `test` stanza.

The spike used the engine release pair from `compat/engine` (`majestik.jar`, `munit-1.jar`, `generic_builder.magik`)
and the munit checkout at `~/src/munit`. The run did not depend on any engine change.
