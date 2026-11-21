def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

def log = new File(basedir, "build.log")
if (!log.isFile()) {
    fail("missing build.log")
}
def text = log.text
if (!text.contains("magik:sync-dependencies")) {
    fail("build.log does not tell the user to run magik:sync-dependencies")
}
if (!text.contains("bar2")) {
    fail("build.log does not mention the missing module bar2")
}
true
