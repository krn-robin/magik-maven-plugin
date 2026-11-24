# Reports

* [Dependency loading spike](2026-11-21-dependency-loading-spike.md) - tests whether a per-jar dependency is loadable from the classpath; it is not, so the compile classpath is majestik.jar alone ([0012](../decisions/0012-classpath-module-loading.md)).
* [Compile-time dependency spike](2026-11-21-compile-time-dependency-spike.md) - does foo need bar at build time? Only a method on bar's exemplar fails without bar; loading bar needs bar.jar on the classpath and beside a copy of majestik.jar.
* [magik:test spike](2026-11-24-munit-test-spike.md) - runs munit tests of calc/calc_test without Maven: test modules cannot go through build_one (it exits 0 silently), so compile via module_source_files and run_transients; results as RESULT lines or munit XML (which exits 0 on failure). Recommends a sibling _test module, compiled to a jar, with the plugin judging pass/fail.
* [Fork overhead spike](2026-11-24-fork-overhead-spike.md) - measures one engine fork at about 1.3 s; one fork for 20 modules takes about 2 s vs 29 s for 20 forks. Cheap JVM flags and AppCDS cut about 0.4 s per fork; a reactor-level batch is a medium-sized change, recommended after those.
