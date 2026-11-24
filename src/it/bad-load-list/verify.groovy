def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

def log = new File(basedir, "build.log")
if (!log.isFile()) {
    fail("missing build.log")
}
def text = log.text
// The load list is checked before the engine is launched, so the build fails with a short list of missing files.
if (!text.contains("no_such_file")) {
    fail("build.log does not name the missing entry no_such_file")
}
if (!text.contains("not found")) {
    fail("build.log does not report the missing file as 'not found'")
}
if (text.contains("Compiling Magik module")) {
    fail("the engine was launched although the load list is invalid")
}
if (new File(basedir, "target/bad-load-list-1.0.jar").exists()) {
    fail("a jar was packaged although the build must fail")
}
true
