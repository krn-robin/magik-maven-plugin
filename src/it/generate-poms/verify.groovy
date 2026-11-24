import groovy.xml.XmlSlurper

def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

def log = new File(basedir, "build.log")
if (!log.isFile()) {
    fail("missing build.log")
}
def text = log.text
// Invocation 1: generate-poms. Invocation 2: install of the generated reactor.
if (!text.contains("generate-poms (default-cli)")) {
    fail("build.log does not show magik:generate-poms running")
}
if (text.count("BUILD SUCCESS") < 2) {
    fail("expected BUILD SUCCESS for both invocations, build.log has " + text.count("BUILD SUCCESS"))
}
if (text.contains("BUILD FAILURE")) {
    fail("build.log contains BUILD FAILURE")
}
if (!text.contains("skipped ") || !text.contains("gen_skip_test")) {
    fail("generate-poms did not report skipping gen_skip_test")
}

// The generated aggregator lists the two real modules, and the magik plugin is inherited from it.
def product = new File(basedir, "product")
def agg = new XmlSlurper().parse(new File(product, "pom.xml"))
if (agg.artifactId.text() != "itprod" || agg.groupId.text() != "it.gen" || agg.packaging.text() != "pom") {
    fail("product/pom.xml has the wrong coordinates")
}
def modules = agg.modules.module*.text() as List
if (modules != ["modules/gen_bar", "modules/gen_foo"]) {
    fail("product/pom.xml modules are " + modules)
}
if (agg.properties."majestik.engine.version".text().isEmpty()) {
    fail("product/pom.xml has no majestik.engine.version property")
}

["modules/gen_bar", "modules/gen_foo"].each { p ->
    if (!new File(product, p + "/pom.xml").isFile()) {
        fail("missing " + p + "/pom.xml")
    }
}
if (new File(product, "modules/gen_skip_test/pom.xml").exists()) {
    fail("gen_skip_test must not get a pom")
}

// gen_foo requires gen_bar: its pom has gen_bar as a magik-module dependency, under the product groupId.
def foo = new XmlSlurper().parse(new File(product, "modules/gen_foo/pom.xml"))
if (foo.packaging.text() != "magik-module" || foo.parent.artifactId.text() != "itprod") {
    fail("gen_foo/pom.xml is not a magik-module with the product as parent")
}
def dep = foo.dependencies.dependency.find { it.artifactId.text() == "gen_bar" }
if (dep == null) {
    fail("gen_foo/pom.xml has no gen_bar dependency")
}
if (dep.groupId.text() != "it.gen" || dep.type.text() != "magik-module") {
    fail("gen_bar dependency is not it.gen:gen_bar of type magik-module")
}
if (dep.version.text() != "1.0.0-SNAPSHOT") {
    fail("gen_bar dependency version is " + dep.version.text() + ", expected the product version")
}

// The second invocation built and installed both modules.
["gen_bar", "gen_foo"].each { m ->
    if (!new File(product, "modules/" + m + "/target/" + m + "-1.0.0-SNAPSHOT.jar").isFile()) {
        fail("missing jar for " + m)
    }
    def installed = new File(localRepo, "it/gen/" + m + "/1.0.0-SNAPSHOT/" + m + "-1.0.0-SNAPSHOT.jar")
    if (!installed.isFile()) {
        fail("not installed: " + installed)
    }
}
true
