import groovy.xml.XmlSlurper

def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

def log = new File(basedir, "build.log")
if (!log.isFile()) {
    fail("missing build.log")
}
def text = log.text
if (!text.contains("Tests run: 3, Failures: 1, Errors: 1")) {
    fail("build.log does not report one failure and one error")
}
["test_add_fails", "test_add_errors"].each { name ->
    if (!text.contains(name)) {
        fail("build.log does not mention " + name)
    }
}

def report = new File(basedir, "calc_test/target/surefire-reports/TEST-calc_test.xml")
if (!report.isFile()) {
    fail("missing " + report)
}
def suite = new XmlSlurper().parse(report)
if (suite.@tests.text() != "3" || suite.@failures.text() != "1" || suite.@errors.text() != "1") {
    fail("unexpected suite attributes in " + report + ": " + suite.attributes())
}
if (suite.testcase.findAll { it.failure.size() == 1 }.collect { it.@name.text() } != ["test_add_fails"]) {
    fail("the failing test is not test_add_fails")
}
if (suite.testcase.findAll { it.error.size() == 1 }.collect { it.@name.text() } != ["test_add_errors"]) {
    fail("the erroring test is not test_add_errors")
}
true
