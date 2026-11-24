def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

def log = new File(basedir, "build.log")
if (!log.isFile()) {
    fail("missing build.log")
}
def text = log.text
if (!text.contains("ships_in_fat_jar")) {
    fail("build.log does not mention ships_in_fat_jar")
}
if (!text.contains("ships in the fat jar")) {
    fail("build.log does not explain that the module ships in the fat jar")
}
if (text =~ /(?m)\[engine\] MAJESTIK_BUILD_COMPLETE/) {
    fail("the engine ran although the module must be rejected before compiling")
}
true
