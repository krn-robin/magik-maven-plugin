#!/bin/bash
# Spike 2 (compile-time dependency): does foo need bar AT COMPILE TIME?
# Cases a-e are foo variants (see modules/foo_*). For each case:
#   only    = comp_root has foo only; majestik.jar alone on the build classpath (plugin behaviour)
#   control = comp_root has bar AND foo; build_one(foo)
#   fix     = foo only, driver first calls load_module(:bar); majestik.jar copy with bar.jar beside it,
#             copy alone on -cp (task-literal option 2)
#   fixcp   = as fix, but bar.jar is ALSO on -cp (registration needs it: boot_register_modules reads
#             module_manifest.txt from classpath jars; load_module only finds jars beside majestik.jar)
# Then runs foo.jar (only, fix, fixcp) with majestik.jar, bar.jar and foo.jar on -cp AND beside each other
# (the spike's step 5b recipe).
# Reproduces everything from a clean target-spike2/. No mvn, no edits to src/main, src/test, pom.xml,
# or ~/src/majestik (majestik.jar and the builder are only read and copied).
set -u

SPIKE_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$SPIKE_DIR/../../.." && pwd)"
OUT="$ROOT/target-spike2"
ENGINE=/Users/robin.putters/src/majestik/compat/engine
JAR="$ENGINE/majestik.jar"
BUILDER="$ENGINE/generic_builder.magik"
TEMPLATE="$ROOT/src/main/resources/com/keronic/majestik/maven/engine/driver.magik.tmpl"
MAIN=com.keronic.majestik.runtime.Main
CASES="a b c d e"

rm -rf "$OUT"
mkdir -p "$OUT/logs" "$OUT/drivers" "$OUT/comp" "$OUT/libs" "$OUT/run"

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
stage "$OUT/comp/bar_only" bar
for c in $CASES; do
  stage "$OUT/comp/only_$c"    foo_$c
  stage "$OUT/comp/control_$c" bar foo_$c
done

# --- drivers: the plugin's driver.magik.tmpl rendered as CompileMojo does (compat mode) ----
D="$OUT/drivers"
render() {   # render <out> <comp_root> <libs_dir> <module>   (driver body = plugin template)
  sed -e "s#\${builderPath}#$BUILDER#g" -e "s#\${compRoot}#$2#g" \
      -e "s#\${libsDir}#$3#g" -e "s#\${moduleName}#$4#g" "$TEMPLATE" > "$1"
}
render_fix() {   # same, plus the option-2 preload of bar before build_one
  render "$1" "$2" "$3" "$4"
  local n; n=$(grep -n '_local builder' "$1" | cut -d: -f1)
  { head -n $((n-1)) "$1"; echo '  sw:sw_module_manager.load_module(:bar)'; tail -n +$n "$1"; } > "$1.tmp"
  mv "$1.tmp" "$1"
}

# --- runner: full log per step, prints exit code + key lines ----------------
step() {   # step <name> <cmd...>   (run from $D)
  local name="$1"; shift
  local log="$OUT/logs/$name.log"
  (cd "$D" && "$@") > "$log" 2>&1
  local rc=$?
  echo "== $name (exit $rc)"
  echo "   \$ ${*//$ROOT/<root>}"
  grep -E "$PAT" "$log" | sed 's/^/   | /' | head -25
  return 0
}
PAT='MAJESTIK_BUILD_COMPLETE|^built |PRELOAD|rror|xception|arning|SMOKE|MODULE'

echo "### Step 1: build bar.jar (bar-only comp_root, majestik.jar alone on classpath)"
render "$D/driver_bar.magik" "$OUT/comp/bar_only" "$OUT/libs/base" bar
mkdir -p "$OUT/libs/base"
step build_bar java -cp "$JAR" $MAIN driver_bar.magik
cp "$OUT/libs/base/bar.jar" "$OUT/libs/bar.jar" 2>/dev/null || echo "   !! bar.jar not produced"

for c in $CASES; do
  echo "### Case $c"
  mkdir -p "$OUT/libs/only_$c" "$OUT/libs/control_$c" "$OUT/libs/fix_$c" "$OUT/libs/fixcp_$c"
  render "$D/driver_only_$c.magik"    "$OUT/comp/only_$c"    "$OUT/libs/only_$c"    foo_$c
  render "$D/driver_control_$c.magik" "$OUT/comp/control_$c" "$OUT/libs/control_$c" foo_$c
  render_fix "$D/driver_fix_$c.magik"   "$OUT/comp/only_$c"    "$OUT/libs/fix_$c"     foo_$c
  render_fix "$D/driver_fixcp_$c.magik" "$OUT/comp/only_$c"    "$OUT/libs/fixcp_$c"   foo_$c
  step "build_only_$c"    java -cp "$JAR" $MAIN driver_only_$c.magik
  step "build_control_$c" java -cp "$JAR" $MAIN driver_control_$c.magik
  # fix: a private copy of majestik.jar with bar.jar beside it (load_module looks beside majestik.jar)
  cp "$JAR" "$OUT/libs/fix_$c/majestik.jar"
  cp "$OUT/libs/bar.jar" "$OUT/libs/fix_$c/bar.jar"
  step "build_fix_$c" java -cp "$OUT/libs/fix_$c/majestik.jar" $MAIN driver_fix_$c.magik
  cp "$JAR" "$OUT/libs/fixcp_$c/majestik.jar"
  cp "$OUT/libs/bar.jar" "$OUT/libs/fixcp_$c/bar.jar"
  step "build_fixcp_$c" java -cp "$OUT/libs/fixcp_$c/majestik.jar:$OUT/libs/fixcp_$c/bar.jar" $MAIN driver_fixcp_$c.magik
done

echo "### Build outputs: foo jar identity (sha256, first 16 hex)"
for c in $CASES; do
  for v in only control fix fixcp; do
    f="$OUT/libs/${v}_$c/foo_$c.jar"
    if [ -f "$f" ]; then
      echo "   $v/foo_$c.jar = $(shasum -a 256 "$f" | cut -c1-16)"
    else
      echo "   $v/foo_$c.jar = MISSING"
    fi
  done
  o="$OUT/libs/only_$c/foo_$c.jar"; k="$OUT/libs/control_$c/foo_$c.jar"
  if [ -f "$o" ] && [ -f "$k" ] && cmp -s "$o" "$k"; then echo "   case $c: only == control (identical)"; else echo "   case $c: only != control or missing"; fi
  for v in fix fixcp; do
    f="$OUT/libs/${v}_$c/foo_$c.jar"
    if [ -f "$f" ] && [ -f "$k" ] && cmp -s "$f" "$k"; then echo "   case $c: $v == control (identical)"; else echo "   case $c: $v != control or missing"; fi
  done
done

# Identity modulo the class counter: the builder numbers classes (foo_x__foo_x__76 vs __78) depending on
# whether bar was compiled in the same run. Compare each jar's entries with __<digits> masked.
norm_sig() {   # norm_sig <jar>  -> "<masked entry name> <masked content sha>" lines
  local t; t=$(mktemp -d)
  (cd "$t" && unzip -q "$1")
  (cd "$t" && find . -type f | sort | while read -r f; do
      n=$(echo "$f" | LC_ALL=C sed -E 's/__[0-9]+/__N/g')
      s=$(LC_ALL=C sed -E 's/__[0-9]+/__N/g' "$f" | shasum -a 256 | cut -c1-16)
      echo "$n $s"
    done)
  rm -rf "$t"
}
echo "### Identity modulo class counter (masked __<digits>): each variant vs control"
for c in $CASES; do
  k="$OUT/libs/control_$c/foo_$c.jar"
  for v in only fix fixcp; do
    f="$OUT/libs/${v}_$c/foo_$c.jar"
    if [ -f "$f" ] && [ -f "$k" ]; then
      if [ "$(norm_sig "$f")" = "$(norm_sig "$k")" ]; then r="SAME modulo counter"; else r="DIFFERENT"; fi
      echo "   case $c $v vs control: $r"
    else
      echo "   case $c $v vs control: n/a (no jar)"
    fi
  done
done

echo "### Runtime: spike step 5b recipe, majestik.jar + bar.jar + foo.jar on -cp AND beside each other"
for c in $CASES; do
  for v in only fix fixcp; do
    src="$OUT/libs/${v}_$c/foo_$c.jar"
    r="$OUT/run/${v}_$c"
    mkdir -p "$r"
    cp "$JAR" "$r/majestik.jar"
    cp "$OUT/libs/bar.jar" "$r/bar.jar"
    if [ -f "$src" ]; then cp "$src" "$r/foo_$c.jar"; fi
    (cd "$r" && java -cp "$r/majestik.jar:$r/bar.jar:$r/foo_$c.jar" $MAIN "$SPIKE_DIR/smoke/smoke_$c.magik") > "$OUT/logs/run_${v}_$c.log" 2>&1
    rc=$?
    echo "== run $v/foo_$c (exit $rc)"
    grep -E 'SMOKE|xception|rror' "$OUT/logs/run_${v}_$c.log" | sed 's/^/   | /' | head -10
  done
done
