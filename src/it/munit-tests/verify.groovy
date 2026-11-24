import groovy.xml.XmlSlurper

def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

def log = new File(basedir, "build.log")
if (!log.isFile() || !log.text.contains("BUILD SUCCESS")) {
    fail("build.log does not show BUILD SUCCESS")
}
if (!log.text.contains("Tests run: 2, Failures: 0, Errors: 0")) {
    fail("build.log does not report the two passing tests")
}

def report = new File(basedir, "calc_test/target/surefire-reports/TEST-calc_test.xml")
if (!report.isFile()) {
    fail("missing " + report)
}
def suite = new XmlSlurper().parse(report)
if (suite.@name.text() != "calc_test" || suite.@tests.text() != "2" || suite.@failures.text() != "0" || suite.@errors.text() != "0") {
    fail("unexpected suite attributes in " + report + ": " + suite.attributes())
}
def names = suite.testcase.collect { it.@name.text() + "@" + it.@classname.text() }.sort()
if (names != ["test_add_more_passes@calc_test_case", "test_add_passes@calc_test_case"]) {
    fail("unexpected test cases " + names)
}
true
