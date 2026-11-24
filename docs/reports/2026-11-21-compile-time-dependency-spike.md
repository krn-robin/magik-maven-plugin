---
type: Report
title: "Compile-time dependency spike: does foo need bar at build time?"
description: Spike 2 for ADR 0012. Five foo variants (constant, method on bar's exemplar, subclass, bar package, bar condition). Only a method definition on a bar exemplar (case b) fails to build without bar; the other four build and run without it, with jars identical to the control modulo class counter. Loading bar works only with bar.jar on the classpath and beside a copy of majestik.jar.
tags: [report, spike, engine, dependencies, compile-time, adr-0012]
timestamp: 2026-11-21T23:00:00+01:00
resource: ../../src/it/spike-compile-deps/run.sh
---

# Compile-time dependency spike

Question: the [first spike](2026-11-21-dependency-loading-spike.md) showed that `foo` (requires `bar`)
builds with only `foo` staged. Does that still hold when `foo` needs `bar` at compile time? Context:
[0012](../decisions/0012-classpath-module-loading.md) and [docs/architecture.md](../architecture.md#the-driver).

Reproduce with `src/it/spike-compile-deps/run.sh` (wipes and rebuilds `target-spike2/`; no mvn, no edits
to `src/main`, `src/test`, `pom.xml`, or `~/src/majestik`). Engine: `majestik.jar` and `generic_builder.magik`
from `~/src/majestik/compat/engine` (PROVENANCE `gated-green-engine-2026-11-18-3`), Java 25. The driver is the
plugin's `driver.magik.tmpl` rendered by `sed`, the same substitutions as `CompileMojo`.

## Setup

- `modules/bar` (no requires): `spike_bar` exemplar, `_global _constant spike_bar_answer << 42`,
  `spike_bar_proc`, package `spike_pkg` (created by `sw:package.new(:spike_pkg)` in `bar_pkg.magik`), and
  `sw:condition.define_condition(:spike_bar_condition, :error, ...)`.
- `modules/foo_a` .. `foo_e` (each requires bar), one feature each:
  - a: top-level `spike_bar_answer * 2` and a method using `spike_bar_answer`;
  - b: `_method spike_bar.extra()` (method on bar's exemplar);
  - c: `sw:def_slotted_exemplar(:spike_foo_c, {}, {@spike_bar})`, same form as spike 1;
  - d: file in `_package spike_pkg`, uses `spike_pkg_answer`;
  - e: method that raises `spike_bar_condition`.

Build variants per case:

- **only**: comp_root has foo only; `majestik.jar` alone on the build classpath (today's plugin).
- **control**: comp_root has bar and foo; `build_one(foo)`.
- **fix**: foo only; driver calls `sw:sw_module_manager.load_module(:bar)` before `build_one`; a copy of
  `majestik.jar` with `bar.jar` beside it is the only classpath entry (the literal option 2).
- **fixcp**: as fix, but `bar.jar` is also on `-cp` next to the copy of `majestik.jar`.

Runtime: `majestik.jar`, `bar.jar` and `foo_x.jar` all on `-cp` and beside each other (spike step 5b recipe),
`smoke/smoke_x.magik` calls `load_module(:foo_x)` and exercises the feature.

## Results

"Identical" compares the foo jar with control. Raw is the sha256 of the jar. Modulo counter masks the
`__<digits>` class-number in names and class contents, as the builder numbers classes differently when
bar is compiled in the same run (the first spike saw the same thing).

| Case | build only-foo | raw jar = control | identical modulo counter | runtime, only-foo jar | fix (literal) | fixcp |
|---|---|---|---|---|---|---|
| a constant | OK, no warnings | no | yes | OK | FAIL (not registered) | build OK, identical modulo counter; runtime OK |
| b method on bar exemplar | **FAIL** parser_error | n/a | n/a | n/a | FAIL (not registered) | build OK, identical modulo counter; runtime OK |
| c subclass of bar exemplar | OK, no warnings | no | yes | OK | FAIL (not registered) | build OK, identical modulo counter; runtime OK |
| d bar package | OK, no warnings | no | yes | OK | FAIL (not registered) | build OK, identical modulo counter; runtime OK |
| e bar condition | OK, no warnings | no | yes | OK | FAIL (not registered) | build OK, identical modulo counter; runtime OK |

Runtime outputs (only-foo jar, same as fixcp): `SMOKE a_top=84`, `SMOKE a_answer=43`; `SMOKE b_extra=extra from foo_b`
(fixcp); `SMOKE c_greet=foo_c says: hello from bar`; `SMOKE d_value=100`; `SMOKE e_raised=YES spike_bar_condition`.
Each run also prints `SMOKE load_module(:foo_x)=True`.

Key output lines (verbatim):

```
case b, only-foo:   **** Error (parser_error): on line 6 in file "foo_b.magik"
                    _method spike_bar.extra()
case fix, all:      **** Error (sw_module_no_such_module): Module bar.unset not known to the system
case fixcp, b:      built foo_b -> 1 entries
                    MAJESTIK_BUILD_COMPLETE foo_b
case fix, runtime:  **** Error (sw_module_no_such_module): Module foo_a.unset not known to the system
```

## Findings

1. **Compile-time need is real, but only for case b.** A method definition on a bar exemplar needs the
   exemplar at compile time. The only-foo build fails loudly (`parser_error`), so this is not silent. Cases a,
   c, d and e build without bar and produce jars identical to the control modulo counter. Constant use (a)
   gives the same jar with and without bar, so the build does not fold bar's value (the constant is only needed at run time).
2. **Dependency jars must be on `-cp` for registration.** `boot_register_modules` reads `module_manifest.txt`
   from classpath jars and defines the module. `load_module` loads only jars beside `majestik.jar`. A copy
   of `majestik.jar` alone on `-cp` (the literal option 2) therefore fails with `Module bar.unset not known`
   in all five cases. This is the same defect the first spike recorded as a silent no-op. Here it is loud.
3. **Working mechanism (fixcp):** copy `majestik.jar` into a libs dir next to the dependency jars, put both
   the copy and the dependency jars on `-cp`, and call `load_module(:dep)` for each `requires` entry before
   `build_one`. All five cases then build with output identical to control modulo counter, and the runtime
   works.
4. **Dependency sources are not needed.** Jars hold only classes, `module_manifest.txt` and manifest
   (`bar.jar`: 6 entries, no `.magik`). So the plugin cannot take sources from a dependency jar. Compile-time
   use needs the dependency's compiled jar loaded.
5. **Authoring note:** `_package spike_pkg` in a file fails at load unless the package exists.
   `sw:package(:spike_pkg, _true)` and `sw:define_package` do not create it. `sw:package.new(:spike_pkg)` does.

## Conclusion

The plugin needs dependency jars at compile time, but only for dependencies whose exemplars or methods a
module extends at build time (case b). Other shapes (constant, subclass, package, condition) build without
them. Option 2 works only if the dependency jar is on `-cp` (registration) and beside a copy of `majestik.jar`
(loading). That is the fixcp prototype, which fixes case b and is otherwise identical to the control.

Limits: one bar module with one feature per foo variant; the masked comparison hides digits in names of the
form `__<digits>`; the runtime check uses only the spike 5b classpath recipe, not the run-without-classpath
case (already covered by the first spike, 5c).

Recommended plugin change (not made here): in `CompileMojo`, for each resolved `requires` dependency, copy
`majestik.jar` plus the dependency jars into the build libs dir, add the dependency jars to the forked JVM's
`-cp`, and render `load_module(:dep)` for each dependency into the driver before `build_one`. Revisit when
the engine's classpath lookup lands ([0012](../decisions/0012-classpath-module-loading.md)).
