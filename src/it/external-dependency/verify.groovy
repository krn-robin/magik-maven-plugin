def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

def log = new File(basedir, "build.log")
if (!log.isFile() || log.text.contains("BUILD FAILURE") || log.text.count("BUILD SUCCESS") < 2) {
    fail("build.log does not show two successful invocations")
}

// extbar was installed into the IT local repository by the first invocation.
def installed = new File(localRepo, "it/magik/extbar/1.0/extbar-1.0.jar")
if (!installed.isFile()) {
    fail("extbar not installed at " + installed)
}

// extfoo's assemble step must have copied extbar.jar next to extfoo.jar and majestik.jar.
def runtime = new File(basedir, "extfoo/target/magik-runtime")
["majestik.jar", "extbar.jar", "extfoo.jar", "run.sh"].each { name ->
    if (!new File(runtime, name).isFile()) {
        fail("missing " + new File(runtime, name))
    }
}

// Runtime smoke: extfoo is loaded with load_module and its answer goes through extbar.
def smoke = new File(runtime, "smoke.magik")
smoke.text = '''#% text_encoding = iso8859_1
_package user

_block
  sw:write("SMOKE load_module(:extfoo)=", sw:sw_module_manager.load_module(:extfoo))
  sw:write("SMOKE answer=", it_extfoo.new().answer())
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
