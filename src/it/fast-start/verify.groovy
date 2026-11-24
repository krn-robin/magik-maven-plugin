import java.util.zip.ZipFile

def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

// Engine output is logged by magik:compile with the "[engine] " prefix.
def log = new File(basedir, "build.log")
if (!log.isFile() || !log.text.contains("MAJESTIK_BUILD_COMPLETE hello")) {
    fail("build.log has no MAJESTIK_BUILD_COMPLETE hello line")
}

def jar = new File(basedir, "target/hello-1.0.jar")
if (!jar.isFile()) {
    fail("missing " + jar)
}
new ZipFile(jar).withCloseable { zip ->
    def mf = zip.getEntry("META-INF/MANIFEST.MF")
    if (mf == null || !zip.getInputStream(mf).text.contains("Magik-Module: true")) {
        fail("manifest of " + jar + " lacks Magik-Module: true")
    }
}

def installed = new File(localRepo, "it/magik/hello/1.0/hello-1.0.jar")
if (!installed.isFile()) {
    fail("jar not installed at " + installed)
}

// Two invocations with -Dmagik.fastStart=true: the second is forced, so the engine really runs twice.
def invocations = log.text.split(/(?m)^\[INFO\] Building hello /).findAll { it.contains("BUILD ") }
if (invocations.size() != 2) {
    fail("expected 2 invocations in build.log, found " + invocations.size())
}
invocations.eachWithIndex { run, i ->
    def n = i + 1
    if (!run.contains("MAJESTIK_BUILD_COMPLETE hello")) {
        fail("invocation " + n + " did not run the engine")
    }
    if (!run.contains("Engine fast start: C1 + SerialGC, AppCDS archive")) {
        fail("invocation " + n + " did not log the fast start flags")
    }
    if (!run.contains("BUILD SUCCESS")) {
        fail("invocation " + n + " did not succeed")
    }
}
if (!invocations[1].contains("Compiling Magik module 'hello'")) {
    fail("forced second invocation did not compile")
}
def cdsDir = new File(basedir, "target/magik/cds")
if (!cdsDir.isDirectory() || cdsDir.listFiles({ f -> f.name.endsWith(".jsa") } as FileFilter).length != 1) {
    fail("expected one AppCDS archive in " + cdsDir)
}

// Runtime smoke: module jars must sit next to majestik.jar and be loaded with load_module.
def smokeDir = File.createTempDir("hello-smoke", "")
def majestik = new File(majestikJar)
if (!majestik.isFile()) {
    fail("majestik.jar not found at " + majestik)
}
def moduleJar = new File(basedir, "target/magik/libs/hello.jar")
if (!moduleJar.isFile()) {
    fail("missing " + moduleJar)
}
new File(smokeDir, "majestik.jar").bytes = majestik.bytes
new File(smokeDir, "hello.jar").bytes = moduleJar.bytes
def smoke = new File(smokeDir, "smoke.magik")
smoke.text = '''#% text_encoding = iso8859_1
_package user

_block
  sw:write("SMOKE load_module(:hello)=", sw:sw_module_manager.load_module(:hello))
  sw:write("SMOKE greet=", it_hello.new().greet())
_endblock
$
'''

def javaBin = new File(System.getProperty("java.home"), "bin/java").absolutePath
def proc = new ProcessBuilder(javaBin, "-cp", "majestik.jar" + File.pathSeparator + "hello.jar",
        "com.keronic.majestik.runtime.Main", "smoke.magik")
        .directory(smokeDir).redirectErrorStream(true).start()
def out = proc.inputStream.getText("UTF-8")
def exit = proc.waitFor()
println out
if (exit != 0 || !out.contains("hello from it")) {
    fail("runtime smoke failed (exit " + exit + "):\n" + out)
}
true
