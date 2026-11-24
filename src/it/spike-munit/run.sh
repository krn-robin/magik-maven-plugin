#!/bin/sh
# Reproducer for the magik:test spike (docs/reports/2026-11-24-munit-test-spike.md).
# Stages calc + calc_test, builds calc.jar with the plugin driver template, compiles calc_test,
# runs its munit tests on a co-located majestik.jar + munit-1.jar, and captures the results.
# No Maven. Writes everything under target-spike3/ (never under ~/src/majestik).
set -u
HERE=$(cd "$(dirname "$0")" && pwd)
PLUGIN=$(cd "$HERE/../../.." && pwd)
ENGINE=${ENGINE:-/Users/robin.putters/src/majestik/compat/engine}
MUNIT_DIR=${MUNIT_DIR:-/Users/robin.putters/src/munit}
TPL=$PLUGIN/src/main/resources/com/keronic/majestik/maven/engine/driver.magik.tmpl
OUT=$PLUGIN/target-spike3
LOG=$OUT/logs
rm -rf "$OUT"; mkdir -p "$OUT/comp_root/spike/modules" "$OUT/libs" "$OUT/engine-libs" "$OUT/run" "$LOG"

echo "## 1. stage comp_root (product.def + modules) and build calc.jar with the plugin driver"
printf 'spike layered_product\n' > "$OUT/comp_root/spike/product.def"
cp -R "$HERE/calc" "$HERE/calc_test" "$OUT/comp_root/spike/modules/"
cp "$ENGINE/majestik.jar" "$OUT/engine-libs/"
sed -e "s|\${builderPath}|$ENGINE/generic_builder.magik|g" -e "s|\${compRoot}|$OUT/comp_root|g" \
    -e "s|\${libsDir}|$OUT/libs|g" -e "s|\${moduleName}|calc|g" -e 's|\${preloads}||g' "$TPL" > "$OUT/driver-calc.magik"
(cd "$OUT" && java -cp engine-libs/majestik.jar com.keronic.majestik.runtime.Main driver-calc.magik) > "$LOG/build-calc.log" 2>&1
echo "exit=$? calc.jar=$(test -f "$OUT/libs/calc.jar" && echo present || echo MISSING)"

echo "## 2a. build_one on the test module (generic_builder skips *_test)"
sed -e "s|\${builderPath}|$ENGINE/generic_builder.magik|g" -e "s|\${compRoot}|$OUT/comp_root|g" \
    -e "s|\${libsDir}|$OUT/libs|g" -e "s|\${moduleName}|calc_test|g" -e 's|\${preloads}||g' "$TPL" > "$OUT/driver-build_one-calc_test.magik"
(cd "$OUT" && java -cp engine-libs/majestik.jar com.keronic.majestik.runtime.Main driver-build_one-calc_test.magik) > "$LOG/build_one-calc_test.log" 2>&1
echo "exit=$? (no jar produced: $(test -f "$OUT/libs/calc_test.jar" || echo yes))"; cat "$LOG/build_one-calc_test.log"

echo "## 2b. compile calc_test through module_source_files (build_munit_jar style)"
sed -e "s|\${builderPath}|$ENGINE/generic_builder.magik|g" -e "s|\${modulesDir}|$OUT/comp_root/spike/modules|g" \
    -e "s|\${libsDir}|$OUT/libs|g" -e 's|\${moduleName}|calc_test|g' "$HERE/build_test_module.magik.tpl" > "$OUT/driver-test-calc_test.magik"
(cd "$OUT" && java -cp engine-libs/majestik.jar com.keronic.majestik.runtime.Main driver-test-calc_test.magik) > "$LOG/build-calc_test.log" 2>&1
echo "exit=$?"; cat "$LOG/build-calc_test.log"

echo "## 3. co-locate jars and run the tests"
cp "$ENGINE/majestik.jar" "$ENGINE/munit-1.jar" "$OUT/libs/calc.jar" "$OUT/libs/calc_test.jar" "$OUT/run/"
cp "$HERE/run_tests.magik" "$HERE/run_xml.magik" "$OUT/run/"
cd "$OUT/run"
java -cp majestik.jar:munit-1.jar:calc.jar:calc_test.jar com.keronic.majestik.runtime.Main run_tests.magik > "$LOG/run-listener.log" 2>&1
echo "listener exit=$?"; grep -E '^(RESULT|SUMMARY)' "$LOG/run-listener.log"
SPIKE_MUNIT_DIR="$MUNIT_DIR" java -cp majestik.jar:munit-1.jar:calc.jar:calc_test.jar com.keronic.majestik.runtime.Main run_xml.magik > "$OUT/junit-like.xml" 2> "$LOG/run-xml.stderr"
echo "xml-runner exit=$?"; sed -n '/^<?xml/,/^<\/testsuite>/p' "$OUT/junit-like.xml" | head -20
