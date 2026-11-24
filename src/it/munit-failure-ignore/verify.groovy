import groovy.xml.XmlSlurper

def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

def log = new File(basedir, "build.log")
if (!log.isFile() || !log.text.contains("BUILD SUCCESS")) {
    fail("build.log does not show BUILD SUCCESS with maven.test.failure.ignore")
}
if (!log.text.contains("ignored (maven.test.failure.ignore)")) {
    fail("build.log does not say the failures were ignored")
}

def report = new File(basedir, "calc_test/target/surefire-reports/TEST-calc_test.xml")
if (!report.isFile()) {
    fail("missing " + report)
}
def suite = new XmlSlurper().parse(report)
if (suite.@tests.text() != "3" || suite.@failures.text() != "1" || suite.@errors.text() != "1") {
    fail("unexpected suite attributes in " + report + ": " + suite.attributes())
}
true
