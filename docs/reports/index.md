# Reports

* [Dependency loading spike](2026-11-21-dependency-loading-spike.md) - tests whether a per-jar dependency is loadable from the classpath; it is not, so the compile classpath is majestik.jar alone ([0012](../decisions/0012-classpath-module-loading.md)).
* [Compile-time dependency spike](2026-11-21-compile-time-dependency-spike.md) - does foo need bar at build time? Only a method on bar's exemplar fails without bar; loading bar needs bar.jar on the classpath and beside a copy of majestik.jar.
