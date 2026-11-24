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

// Runtime smoke: foo is loaded with load_module, and bar's exemplar gets the method foo defines.
def smoke = new File(runtime, "smoke.magik")
smoke.text = '''#% text_encoding = iso8859_1
_package user

_block
  sw:write("SMOKE load_module(:foo)=", sw:sw_module_manager.load_module(:foo))
  sw:write("SMOKE extra=", ctd_bar.new().extra())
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
if (exit != 0 || !out.contains("SMOKE extra=extra from ctd_foo")) {
    fail("run.sh smoke failed (exit " + exit + "):\n" + out)
}
true
