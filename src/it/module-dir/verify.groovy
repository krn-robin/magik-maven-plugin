import java.util.zip.ZipFile

def fail = { String msg -> throw new RuntimeException("IT verify failed: " + msg) }

def log = new File(basedir, "build.log")
if (!log.isFile() || !log.text.contains("MAJESTIK_BUILD_COMPLETE module_dir_demo")) {
    fail("build.log has no MAJESTIK_BUILD_COMPLETE module_dir_demo line")
}

// The packaged jar is named after the project (module-dir-project), but its module name is module_dir_demo.
def jar = new File(basedir, "target/module-dir-project-1.0.jar")
if (!jar.isFile()) {
    fail("missing " + jar)
}
new ZipFile(jar).withCloseable { zip ->
    def mf = zip.getEntry("META-INF/MANIFEST.MF")
    if (mf == null) {
        fail("jar " + jar + " has no manifest")
    }
    def text = zip.getInputStream(mf).text
    if (!text.contains("Magik-Module: true")) {
        fail("manifest of " + jar + " lacks Magik-Module: true")
    }
    if (!text.contains("Bundle-Name: module_dir_demo")) {
        fail("manifest of " + jar + " lacks Bundle-Name: module_dir_demo:\n" + text)
    }
}

// Staging: the module directory is copied as <comp_root>/<product>/<group>/module_dir_demo and nothing else.
def compRoot = new File(basedir, "target/magik/comp_root")
def staged = []
compRoot.eachFileRecurse { f ->
    if (f.isDirectory() && f.name == "module_dir_demo") {
        staged << f
    }
}
if (staged.size() != 1) {
    fail("expected exactly one staged module_dir_demo directory under " + compRoot + ", found " + staged)
}
def stagedDir = staged[0]
if (stagedDir.parentFile.name != "modules") {
    fail("module staged in an unexpected group: " + stagedDir)
}
def stagedFiles = []
stagedDir.eachFileRecurse { stagedFiles << stagedDir.toPath().relativize(it.toPath()).toString() }
stagedFiles = stagedFiles.sort()
println "staged files: " + stagedFiles
["module.def", "load_list.txt", "source/load_list.txt", "source/module_dir_demo.magik"].each { name ->
    if (!stagedFiles.contains(name)) {
        fail("staged module lacks " + name)
    }
}
// Nothing from outside the module directory: no pom.xml, no verify.groovy, no sibling module, no target/.
stagedFiles.each { name ->
    if (name.endsWith("pom.xml") || name.endsWith("verify.groovy") || name.contains("not_staged")) {
        fail("file from outside the module directory was staged: " + name)
    }
}
if (new File(compRoot, "modules").exists() && new File(compRoot, "modules/not_staged").exists()) {
    fail("sibling module not_staged was staged")
}
if (new File(compRoot.parentFile, "module-dir-project").exists()) {
    fail("project folder was staged as a module")
}
true
