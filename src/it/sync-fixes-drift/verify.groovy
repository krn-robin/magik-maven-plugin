import groovy.xml.XmlSlurper

def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

def log = new File(basedir, "build.log")
if (!log.isFile()) {
    fail("missing build.log")
}
def text = log.text
// Two invocations: magik:sync-dependencies on foo, then install on the reactor.
if (!text.contains("sync-dependencies (default-cli) @ foo")) {
    fail("build.log does not show magik:sync-dependencies running on foo")
}
if (text.count("BUILD SUCCESS") < 2) {
    fail("expected BUILD SUCCESS for both invocations, build.log has " + text.count("BUILD SUCCESS"))
}
if (text.contains("BUILD FAILURE")) {
    fail("build.log contains BUILD FAILURE")
}

// The sync must have added the bar dependency to foo's pom, as a magik-module dependency.
def foo = new XmlSlurper().parse(new File(basedir, "foo/pom.xml"))
def dep = foo.dependencies.dependency.find { it.artifactId.text() == "bar" }
if (dep == null) {
    fail("foo/pom.xml has no bar dependency after sync-dependencies")
}
if (dep.groupId.text() != "it.magik" || dep.type.text() != "magik-module") {
    fail("bar dependency in foo/pom.xml is not it.magik:bar of type magik-module: groupId=" + dep.groupId.text()
            + " type=" + dep.type.text())
}

// The second invocation (install) must have produced and installed foo.
["foo/target/foo-1.0.jar", "bar/target/bar-1.0.jar"].each { p ->
    if (!new File(basedir, p).isFile()) {
        fail("missing " + p)
    }
}
["foo/1.0/foo-1.0.jar", "bar/1.0/bar-1.0.jar"].each { p ->
    def installed = new File(localRepo, "it/magik/" + p)
    if (!installed.isFile()) {
        fail("not installed: " + installed)
    }
}

// majestik.engine.version reaches every invocation: each compile must use the version the IT passes in.
def expected = new File(majestikJar).name.replaceFirst(/^majestik-/, "").replaceFirst(/\.jar$/, "")
def engineLines = text.readLines().findAll { it.contains("with engine ") }
if (engineLines.size() != 2) {
    fail("expected 2 compile runs (bar, foo) in build.log, found " + engineLines.size())
}
engineLines.each { line ->
    if (!line.endsWith("with engine " + expected)) {
        fail("compile ran with an unexpected engine version: " + line + " (expected " + expected + ")")
    }
}
true
