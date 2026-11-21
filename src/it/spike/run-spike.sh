#!/bin/bash
# Spike for docs/decisions/0008: can a module compile/run against a per-jar
# dependency (bar.jar) that is only available as a built jar?
#
# Reproduces everything from a clean target-spike/. Does NOT run mvn, does NOT
# touch src/main, src/test, pom.xml or ~/src/majestik (majestik.jar is only read
# and copied). Outputs: target-spike/{comp_root_*,libs*,drivers,logs}.
set -u

SPIKE_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$SPIKE_DIR/../../.." && pwd)"
OUT="$ROOT/target-spike"
ENGINE=/Users/robin.putters/src/majestik/compat/engine
JAR="$ENGINE/majestik.jar"
BUILDER="$ENGINE/generic_builder.magik"
MAIN=com.keronic.majestik.runtime.Main

rm -rf "$OUT"
mkdir -p "$OUT/logs" "$OUT/drivers" "$OUT/libs" "$OUT/libs-nobar" "$OUT/libs-both" "$OUT/libs-loaddeps"

# --- staging: comp_root/<product>/product.def + comp_root/<product>/<group>/<module>/
stage() {   # stage <comp_root> <module>...
  local croot="$1"; shift
  local m
  mkdir -p "$croot/spike/modules"
  printf 'spike layered_product\n' > "$croot/spike/product.def"
  for m in "$@"; do
    cp -R "$SPIKE_DIR/modules/$m" "$croot/spike/modules/$m"
  done
}
stage "$OUT/comp_root_bar"  bar
stage "$OUT/comp_root_foo"  foo
stage "$OUT/comp_root_both" bar foo

# --- drivers: compat mode (builder from file path, no source preloads) ------
D="$OUT/drivers"
write_driver() {   # write_driver <file> <comp_root> <libs_dir> <module>
  cat > "$1" <<DRV
#% text_encoding = iso8859_1
_package user

_block
  majestik:runtime_driver.run("$BUILDER")
  _local builder << majestik:generic_builder.new("$2", "$3")
  _local m << builder.build_one("$4")
  _if m _isnt _unset
  _then
    sw:write_error("built ", m[:name], " -> ", m[:entries].default(sw:rope.new()).size, " entries")
    sw:write_error("MAJESTIK_BUILD_COMPLETE $4")
  _endif
_endblock
\$
DRV
}
write_driver "$D/driver_bar.magik"        "$OUT/comp_root_bar"  "$OUT/libs"          bar
write_driver "$D/driver_foo.magik"        "$OUT/comp_root_foo"  "$OUT/libs"          foo
write_driver "$D/driver_foo_nobar.magik"  "$OUT/comp_root_foo"  "$OUT/libs-nobar"    foo
write_driver "$D/driver_both_foo.magik"   "$OUT/comp_root_both" "$OUT/libs-both"     foo
# Workaround (option 2): load bar explicitly before build_one(foo).
sed -e "s#@BUILDER@#$BUILDER#" -e "s#@DEP@#bar#g" -e "s#@COMP_ROOT@#$OUT/comp_root_foo#" \
    -e "s#@LIBS@#$OUT/libs-loaddeps#" -e "s#@TARGET@#foo#g" \
    "$SPIKE_DIR/driver_loaddeps.magik.in" > "$D/driver_foo_loaddeps.magik"
cp "$SPIKE_DIR"/smoke_*.magik "$SPIKE_DIR/list_modules.magik" "$D/"

# Runtime layout: per-jar modules are loaded by sw_module_manager.load_module from the
# directory that holds majestik.jar (int!libs_directory). "colo" = that dir, holding a
# copy of majestik.jar plus the built jars.
cp "$JAR" "$OUT/libs/majestik.jar"
cp "$JAR" "$OUT/libs-loaddeps/majestik.jar"

# --- runner: full log per step, prints exit code + key lines ----------------
step() {   # step <name> <grep-regex> <cmd...>   (run from $D)
  local name="$1" pat="$2"; shift 2
  local log="$OUT/logs/$name.log"
  (cd "$D" && "$@") > "$log" 2>&1
  local rc=$?
  echo "== $name (exit $rc)"
  echo "   \$ ${*//$ROOT/<root>}"
  grep -E "$pat" "$log" | sed 's/^/   | /' | head -25
  return 0
}
PAT='MAJESTIK_BUILD_COMPLETE|^built |PRELOAD|rror|xception|arning|SMOKE'

echo "### Step 3: build bar.jar"
step step3_build_bar "$PAT" java -jar "$JAR" driver_bar.magik
echo "   jar listing:";   unzip -l "$OUT/libs/bar.jar" | sed 's/^/   | /'
echo "   MANIFEST.MF:";   unzip -p "$OUT/libs/bar.jar" META-INF/MANIFEST.MF | sed 's/^/   | /'
echo "   module_manifest.txt:"; unzip -p "$OUT/libs/bar.jar" module_manifest.txt | sed 's/^/   | /'

echo "### Step 4 (KEY): build foo (comp_root has only foo); bar.jar on JVM classpath"
step step4_build_foo_bar_on_cp "$PAT" \
  java -cp "$JAR:$OUT/libs/bar.jar" $MAIN driver_foo.magik
echo "   foo.jar module_manifest.txt:"; unzip -p "$OUT/libs/foo.jar" module_manifest.txt | sed 's/^/   | /'

echo "### Step 4b (control): build foo, bar.jar NOT on classpath"
step step4b_build_foo_no_bar_on_cp "$PAT" \
  java -cp "$JAR" $MAIN driver_foo_nobar.magik

echo "### Step 4c (control): comp_root has bar AND foo; build_one(foo)"
step step4c_build_foo_both_roots "$PAT" \
  java -cp "$JAR" $MAIN driver_both_foo.magik

echo "### Step 6 (workaround): driver calls load_module(:bar) before build_one(foo)"
step step6_build_foo_loaddeps "$PAT" \
  java -cp "$OUT/libs-loaddeps/majestik.jar:$OUT/libs/bar.jar" $MAIN driver_foo_loaddeps.magik

echo "### Step 5: smoke (runtime)"
step step5a_plain_jars_classpath_only "$PAT" \
  java -cp "$JAR:$OUT/libs/bar.jar:$OUT/libs/foo.jar" $MAIN smoke_plain.magik
step step5a2_plain_colocated_no_load "$PAT" \
  java -cp "$OUT/libs/majestik.jar:$OUT/libs/bar.jar:$OUT/libs/foo.jar" $MAIN smoke_plain.magik
step step5b_load_colocated_bar_foo "$PAT" \
  java -cp "$OUT/libs/majestik.jar:$OUT/libs/bar.jar:$OUT/libs/foo.jar" $MAIN smoke_load.magik
step step5c_load_jars_not_colocated "$PAT" \
  java -cp "$JAR:$OUT/libs/bar.jar:$OUT/libs/foo.jar" $MAIN smoke_load.magik
step step5d_load_colocated_no_bar "$PAT" \
  java -cp "$OUT/libs/majestik.jar:$OUT/libs/foo.jar" $MAIN smoke_load.magik
step step5e_plain_no_bar_no_load "$PAT" \
  java -cp "$JAR:$OUT/libs/foo.jar" $MAIN smoke_plain.magik
step step6b_bar_probe_colocated "$PAT" \
  java -cp "$OUT/libs/majestik.jar:$OUT/libs/bar.jar" $MAIN smoke_bar_load.magik

echo "### Build determinism: is foo.jar identical with and without bar loaded at build time?"
echo "   sha256 libs/foo.jar (bar on cp)        = $(shasum -a 256 "$OUT/libs/foo.jar" | cut -c1-16)"
echo "   sha256 libs-nobar/foo.jar (no bar)     = $(shasum -a 256 "$OUT/libs-nobar/foo.jar" | cut -c1-16)"
echo "   sha256 libs-loaddeps/foo.jar (loaded)  = $(shasum -a 256 "$OUT/libs-loaddeps/foo.jar" | cut -c1-16)"
echo "   sha256 libs-both/foo.jar (bar in root) = $(shasum -a 256 "$OUT/libs-both/foo.jar" | cut -c1-16)"
echo "   sha256 ENGINE majestik.jar copy vs source: $(shasum -a 256 "$OUT/libs/majestik.jar" "$JAR" | awk '{print $1}' | uniq | wc -l | tr -d ' ') distinct (1 = identical)"

echo "### Step 7b: runtime module list (boot only, no load)"
step step7_list_modules_runtime "MODULE" java -cp "$JAR" $MAIN list_modules.magik

echo "### Step 7: modules provided by majestik.jar"
unzip -p "$JAR" module_manifest.txt > "$OUT/logs/engine_module_manifest.txt"
echo "   module_manifest.txt rows: $(wc -l < "$OUT/logs/engine_module_manifest.txt" | tr -d ' ')"
echo "   compiledBootstrap.list rt-transient lines: $(unzip -p "$JAR" compiledBootstrap.list | grep -c '^# rt-transient')"
echo "   product_manifest.txt identical to module_manifest.txt: $(cmp -s <(unzip -p "$JAR" product_manifest.txt) "$OUT/logs/engine_module_manifest.txt" && echo yes || echo no)"
