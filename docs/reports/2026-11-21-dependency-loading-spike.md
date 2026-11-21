---
type: Report
title: "Dependency loading spike: per-jar dependency bar.jar for foo"
description: Spike for ADR 0008. Classpath alone does not make a per-jar dependency loadable; the runtime only finds sibling jars beside majestik.jar and silently no-ops otherwise. The builder compiles foo fine without bar. Recommends an engine-side entry point (option 3) over the classpath (option 1) or a driver preload (option 2).
tags: [report, spike, engine, dependencies, adr-0008]
timestamp: 2026-11-21T20:00:00+01:00
resource: ../../src/it/spike/run-spike.sh
---

# Dependency loading spike (ADR 0008)

Question: can `foo` (requires `bar`, `bar` shipped as its own `bar.jar`) be built and run when only
`foo` is staged for the builder? Is putting `bar.jar` on the JVM classpath enough? Options are in
[0008](../decisions/0008-prebuilt-dependency-compilation.md).

Reproduce everything with `src/it/spike/run-spike.sh` (wipes and rebuilds `target-spike/`; no mvn,
no edits to `src/main`, `src/test`, `pom.xml`, or `~/src/majestik`). Engine pair used: `majestik.jar`
and `generic_builder.magik` from `~/src/majestik/compat/engine` (PROVENANCE tag
`gated-green-engine-2026-11-18-3`). Java 25.

## Setup

Sources in `src/it/spike/modules/`:

- `bar` (version 1, `ships_in_fat_jar false`, no requires). `source/bar.magik` defines exemplar
  `spike_bar` with `new()` (returns `_clone`), method `hello()` returning `"hello from bar"`, and
  global proc `spike_bar_proc`.
- `foo` (version 1, `requires bar`, `ships_in_fat_jar false`). `source/foo.magik` defines exemplar
  `spike_foo` as `sw:def_slotted_exemplar(:spike_foo, {}, {@spike_bar})` (load-time use of bar),
  a global `spike_foo_load_value << spike_bar_proc()` (load-time call), and method `greet()` that
  calls `_self.hello()` and `spike_bar_proc()` (runtime use).

Layout, confirmed from `read_load_list` / `int!walk_load_list` / `load_file_list_runner.int!each_entry`:

```
<module>/module.def
<module>/load_list.txt          # root list is REQUIRED; contains "source/"
<module>/source/load_list.txt   # contains "bar" (entry without .magik)
<module>/source/bar.magik
```

`read_load_list` raises `file_does_not_exist` when only `source/load_list.txt` exists. Entries are
`.magik`-suffixed by `each_entry`; subdirectory entries (trailing `/`) recurse. Module path must be
`<product>/<group>/<module>/` under comp_root, with `<product>/product.def` containing
`spike layered_product`. Group `modules` (never `build` or `test`).

comp_root variants (staged by the script):

- `target-spike/comp_root_bar/` : bar only
- `target-spike/comp_root_foo/` : foo only (key experiment)
- `target-spike/comp_root_both/`: bar and foo (control)

Driver shape (compat mode, same as compat `build.sh` `write_driver`): `majestik:runtime_driver.run`
on the builder file, then `majestik:generic_builder.new(comp_root, libs).build_one(name)`, then
`sw:write_error("MAJESTIK_BUILD_COMPLETE <name>")`.

## Experiments

### Step 3: build bar.jar

Command: `java -jar majestik.jar driver_bar.magik` (driver `build_one("bar")`, libs `target-spike/libs`).

```
=== bar (bar) ===
  [1/1] spike/modules/bar/source/bar.magik
  wrote 1 entries to .../target-spike/libs/bar.jar
built bar -> 1 entries
MAJESTIK_BUILD_COMPLETE bar
```

Jar listing: `META-INF/MANIFEST.MF` (763 B), `compiledBootstrap.list` (65 B; `# rt-transient magik.majestik.bar__bar__76`),
`magik/majestik/bar__bar__76.class`, `class_info`, `module_manifest.txt` (`bar	1		bar	spike	`).
Manifest: `Bundle-SymbolicName: majestik.bar`, `Magik-Module: true`, `Main-Class: com.keronic.majestik.runtime.Main`.

### Step 4 (KEY): build foo with only foo staged, bar.jar on the classpath

Command: `java -cp majestik.jar:target-spike/libs/bar.jar com.keronic.majestik.runtime.Main driver_foo.magik`

```
built foo -> 1 entries
MAJESTIK_BUILD_COMPLETE foo
```
Exit 0, no warnings and no errors mentioning bar. `foo.jar` `module_manifest.txt`: `foo	1	bar	foo	spike	`
(requires recorded as `bar`).

Result: **succeeds.** The builder silently skips `bar` (not under comp_root), as 0008 predicted.

### Step 4b (control): foo only, bar.jar NOT on classpath

Command: `java -cp majestik.jar com.keronic.majestik.runtime.Main driver_foo_nobar.magik`

```
built foo -> 1 entries
MAJESTIK_BUILD_COMPLETE foo
```

Result: **succeeds**. The build does not need bar at all, for this module shape.

### Step 4c (control): comp_root has bar and foo, build_one("foo")

Command: `java -cp majestik.jar com.keronic.majestik.runtime.Main driver_both_foo.magik`

```
built foo -> 1 entries
MAJESTIK_BUILD_COMPLETE foo
```

Bar is recompiled in memory (`load_sources_only`). The foo.jar bytes differ from 4/4b only because
the class counter is shared (`foo__foo__77` vs `foo__foo__76`). Not a functional difference.

### Step 6 (workaround): driver calls load_module(:bar) before build_one("foo")

Command: `java -cp libs-loaddeps/majestik.jar:libs/bar.jar com.keronic.majestik.runtime.Main driver_foo_loaddeps.magik`

```
PRELOAD load_module(:bar)=True
built foo -> 1 entries
MAJESTIK_BUILD_COMPLETE foo
```

foo.jar sha256 prefix is the same as 4 and 4b (`130abdd77c0dbbbb`): **identical output**. Preloading
bar is harmless for the build, but also not needed for it.

Determinism summary (sha256 prefixes): `libs/foo.jar` (bar on cp) = `130abdd77c0dbbbb`,
`libs-nobar/foo.jar` = `130abdd77c0dbbbb`, `libs-loaddeps/foo.jar` = `130abdd77c0dbbbb`,
`libs-both/foo.jar` = `8dd3b041a8854050` (class-counter difference only).

### Step 5: runtime smoke

Smoke scripts: `smoke_plain.magik` (calls `spike_foo.new().greet()` directly) and `smoke_load.magik`
(calls `sw:sw_module_manager.load_module(:foo)` first, then the same). Expected output:
`SMOKE greet=foo says: hello from bar / bar proc result`.

| Step | Command (jars) | Result |
|---|---|---|
| 5a | `-cp majestik.jar:bar.jar:foo.jar`, smoke_plain | **FAIL** `Error (does_not_understand): Object unset does not understand message new()` |
| 5a2 | `-cp libs/majestik.jar:bar.jar:foo.jar`, smoke_plain (copy of majestik.jar beside the jars) | **FAIL**, same error |
| 5b | `-cp libs/majestik.jar:bar.jar:foo.jar`, smoke_load | **PASS** (below) |
| 5c | `-cp majestik.jar:bar.jar:foo.jar`, smoke_load (jars not beside majestik.jar) | **FAIL** silently: `SMOKE load_module(:foo)=True`, `SMOKE bar loaded=True`, then `does_not_understand ... unset ... new()` |
| 5d | `-cp libs/majestik.jar:foo.jar` (no bar), smoke_load | **FAIL**: `Error (sw_module_required_module_not_defined): Module foo.1 cannot be loaded because bar.unset is not defined` |
| 5e | `-cp majestik.jar:foo.jar` (no bar, no load), smoke_plain | **FAIL**, same as 5a |

Step 5b verbatim output:

```
SMOKE load_module(:foo)=True
SMOKE bar loaded=True
SMOKE greet=foo says: hello from bar / bar proc result
SMOKE load_value=bar proc result
```

Step 6b (probe): `-cp libs/majestik.jar:bar.jar`, smoke_bar_load: `SMOKE load_module(:bar)=True`,
`SMOKE bar_proc=bar proc result`, `SMOKE bar_hello=hello from bar`.

## Why the classpath does not work (engine source)

1. **Main's boot loop skips per-jar module jars.** `main_class_builder.magik` (boot loop comment and
   generated code): a jar on the classpath that is not the boot jar and carries a `module_manifest.txt`
   is skipped; "load_module runs it". So `-cp ...:bar.jar` does not run bar's transients at launch.
   This is why 5a and 5a2 fail. The `module_manifest.txt` row is still read by `boot_register_modules`, so
   `bar` is *defined* (`sw:smallworld_product.module(:bar)` is set) but its code is not loaded.
2. **load_module finds sibling jars only.** `sw_module_manager.load_compiled_module` builds the jar path as
   `int!libs_directory + <jar_base>.jar`. `int!libs_directory` is the directory of the classpath entry
   named like the boot jar (`majestik.jar`). A jar anywhere else is not found, and the module is marked
   loaded anyway. That is the silent no-op in 5c (`load_module` answers `True`, nothing is defined).
   The `libs/majestik.jar` copy in 5a2/5b/5d is what makes the difference: same jar bytes, different
   directory.
3. **Build does not check dependencies.** `build_one` silently skips a `requires` entry that is not under
   comp_root (`collect_deps` only walks what it finds), and `magik_compiler` with `skip_execute?` does
   not resolve bar's exemplar at compile time. The foo.jar is produced with no warning.

The 5d message `bar.unset is not defined` shows the missing version is reported as `unset`. Cosmetic,
but worth knowing when reading errors.

Side check: the same `(unset)` symptom explains why earlier probes printed `load_module(:bar)=True` while
bar's globals stayed unset: that run had bar.jar outside the majestik.jar directory.

## Findings

- **Option 1 (classpath is enough): does not work.** Step 5a fails with bar.jar and foo.jar on the
  classpath, and also when they are colocated but nothing calls `load_module` (5a2). Consumers must call
  `sw:sw_module_manager.load_module(:foo)` (or `:bar`), and the dependency jars must sit next to the
  majestik.jar that is actually running.
- **Build-side: the builder does not need dependency jars for this shape.** foo builds with bar absent
  (4b), with bar on the classpath (4), with bar in comp_root (4c), and with bar preloaded (6), with
  byte-identical output except for the class counter in 4c. The plugin's `compile` step therefore does
  not need dependency jars for source-only dependencies like this. Not tested: a dependency that is
  needed at compile time (e.g. a macro or a constant folded from another module). Untested risk.
- **Option 2 (driver preloads bar via load_module): works, but only if co-located.** The preload returns
  `True` and bar loads (6, 6b). If bar.jar is in a different directory from majestik.jar, the preload
  also returns `True` with nothing loaded (5c). So the workaround quietly lies unless the plugin stages
  deps next to the engine jar. The ~/.m2 layout does not provide that. It also depends on engine
  internals (`sw_module_manager.load_module` and the sibling-jar lookup).
- **Engine defect behind option 2's failure: silent no-op.** `load_module` answers `True` for a module
  whose jar it cannot find. This is an engine bug, independent of the plugin.

## Recommendation

Choose **option 3**, an engine-side entry point, plus a small engine fix:

1. Engine: `load_compiled_module` should search every classpath entry for `<jar_base>.jar` (as
   `int!libs_directory` already scans classpath entries for the boot jar), and `load_module` should raise
   when a registered module's jar cannot be found, rather than answer `True`.
2. Builder: `build_one` should report or raise for a `requires` entry that is neither under comp_root
   nor on the classpath (currently silent), so the plugin can fail the build instead of producing a
   jar that only fails at runtime.
3. Plugin: no change needed for compile of source-only dependencies (per 4/4b). Revisit when the engine
   change lands, and for a run/test goal, the plugin must put dep jars beside majestik.jar or call
   `load_module` for each dependency.

Option 2 (driver preload) is not recommended on its own: it passes in the spike only because the jars were
colocated, and it reports success when they are not.

Option 1 is ruled out by 5a/5a2.

## Engine-provided modules (majestik.jar)

Available without building anything:

- `unzip -p majestik.jar module_manifest.txt` (identical to `product_manifest.txt`): **15 rows**, one per
  module shipped in majestik.jar. Columns: name, version, requires (comma list), jar base, owning product,
  containing product, boot-loaded flag ("1" only for `predicates`). Names: `runtime`, `java_interop`,
  `infraction_checker`, `predicates`, `sys_misc`, `threading_tools`, `java_sql`, `java_xml`, `sockets`,
  `ds_src`, `mgr_src`, `simple_xml`, `module_management`, `session_management`, `compiler`.
- Runtime cross-check: `sw:sw_module_manager.defined_modules` at boot returns the same **15** names
  (step 7 of the script, `list_modules.magik`).
- `compiledBootstrap.list`: 692 `# rt-transient` lines (class names, not module names).
- `munit-1.jar` has a `compiledBootstrap.list` (3004 B) and **no** `module_manifest.txt`, so the
  manifest does not list it. Its modules are not in the 15.
- `MANIFEST.MF` has no module list (only `Magik-Module: true`). `PROVENANCE` and `ENGINE.sha256` give the
  build tag, not modules.
- Per-jar modules (bar, foo) are not in majestik.jar's manifest and appear only in their own jar.

So the plugin can derive the engine-provided set by reading `module_manifest.txt` from majestik.jar at
engine-resolution time (one `JarFile` entry read, no JVM). This is the mapping ADR 0003 needs for
`ModuleCoordinates`. It is a convention of the jar format, not a documented API.

## Limits of this spike

- One dependency, one module shape: a source-only `requires`. Compile-time resolution of bar's names
  (macros, constants, inheritance checks at build time) was not tested.
- Only the compat release pair (`majestik.jar` + `generic_builder.magik`) was used. Not the engine source tree.
- No engine or plugin code was changed. The option 3 fix is a recommendation, not implemented.
