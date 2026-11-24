def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

// The invoker appends every invocation to one build.log, each starting with the "Building incremental" header.
def log = new File(basedir, "build.log")
if (!log.isFile()) {
    fail("missing " + log)
}
def runs = log.text.split(/(?m)^\[INFO\] Building incremental /).findAll { it.contains("BUILD ") }
if (runs.size() != 2) {
    fail("expected 2 invocations in build.log, found " + runs.size())
}
def first = runs[0]
def second = runs[1]

if (!first.contains("MAJESTIK_BUILD_COMPLETE incremental")) {
    fail("first invocation did not run the engine (no MAJESTIK_BUILD_COMPLETE incremental)")
}
if (!second.contains("Magik module 'incremental' is up to date")) {
    fail("second invocation did not log 'is up to date'")
}
if (second.contains("MAJESTIK_BUILD_COMPLETE") || second.contains("Compiling Magik module")) {
    fail("second invocation forked the engine although nothing changed")
}
if (!second.contains("BUILD SUCCESS")) {
    fail("second invocation did not succeed")
}

if (!new File(basedir, "target/magik/build.stamp").isFile()) {
    fail("missing target/magik/build.stamp")
}
if (!new File(basedir, "target/incremental-1.0.jar").isFile() && !new File(basedir, "target/magik/libs/incremental.jar").isFile()) {
    fail("module jar missing")
}
true
