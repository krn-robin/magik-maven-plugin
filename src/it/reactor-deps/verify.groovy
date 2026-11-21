def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

def log = new File(basedir, "build.log")
if (!log.isFile() || !log.text.contains("BUILD SUCCESS")) {
    fail("build.log does not show BUILD SUCCESS")
}

// magik:assemble runs in foo's package phase (foo/pom.xml) and writes the runnable runtime there.
def runtime = new File(basedir, "foo/target/magik-runtime")
["majestik.jar", "bar.jar", "foo.jar", "run.sh"].each { name ->
    if (!new File(runtime, name).isFile()) {
        fail("missing " + new File(runtime, name))
    }
}
def runScript = new File(runtime, "run.sh")
if (!runScript.canExecute()) {
    fail(runScript + " is not executable")
}
if (new File(runtime, "lib").exists()) {
    fail("lib/ was created although the reactor has no plain runtime jars")
}

// Runtime smoke: foo is loaded with load_module, and its value is computed through bar.jar.
def smoke = new File(runtime, "smoke.magik")
smoke.text = '''#% text_encoding = iso8859_1
_package user

_block
  sw:write("SMOKE load_module(:foo)=", sw:sw_module_manager.load_module(:foo))
  sw:write("SMOKE answer=", it_foo.new().answer())
_endblock
$
'''

def javaBin = new File(System.getProperty("java.home"), "bin")
def pb = new ProcessBuilder("sh", "run.sh", "smoke.magik")
        .directory(runtime).redirectErrorStream(true)
pb.environment().put("PATH", javaBin.absolutePath + File.pathSeparator + pb.environment().get("PATH"))
def proc = pb.start()
def out = proc.inputStream.getText("UTF-8")
def exit = proc.waitFor()
println out
if (exit != 0 || !out.contains("SMOKE answer=42")) {
    fail("run.sh smoke failed (exit " + exit + "):\n" + out)
}
true
