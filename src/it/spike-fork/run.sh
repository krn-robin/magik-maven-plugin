#!/bin/bash
# Reproducer for docs/reports/2026-11-24-fork-overhead-spike.md.
# Measures engine boot, builder load, single-module compile and N-module compile
# (one fork per module vs one fork for the whole set) plus JVM/AppCDS options.
# Reads majestik.jar and generic_builder.magik only. Outputs under target-spike4/.
# Usage: REPS=3 NS="5 10 20" src/it/spike-fork/run.sh
set -u
SPIKE_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$SPIKE_DIR/../../.." && pwd)"
OUT="$ROOT/target-spike4"
ENGINE=/Users/robin.putters/src/majestik/compat/engine
JAR="$ENGINE/majestik.jar"
BUILDER="$ENGINE/generic_builder.magik"
MAIN=com.keronic.majestik.runtime.Main
REPS=${REPS:-3}
NS=${NS:-"5 10 20"}
NMAX=20
CP="$JAR"
HELLO="$ROOT/src/it/hello"
D="$OUT/drivers"
RES="$OUT/results.tsv"

rm -rf "$OUT"
mkdir -p "$D" "$OUT/logs" "$OUT/libs" "$OUT/cr"
printf 'label\trep\tseconds\trc\n' > "$RES"

# bench <label> <cwd> <shell command>: REPS timed runs, appended to results.tsv
bench() {
  local label="$1" cwd="$2" cmd="$3" r out
  for r in $(seq 1 "$REPS"); do
    out=$(python3 -I "$SPIKE_DIR/wall.py" "$OUT/logs/$(echo "$label" | tr ' /' '__').log" "$cwd" "$cmd")
    printf '%s\t%s\t%s\n' "$label" "$r" "$out" >> "$RES"
    echo "   $label rep $r: $out"
  done
}

# stage <comp_root> <module-src-dir> <module-name>: product "spike", group "modules"
stage() {
  mkdir -p "$1/spike/modules/$3"
  printf 'spike layered_product\n' > "$1/spike/product.def"
  cp -R "$2/." "$1/spike/modules/$3/"
}

# module_def <name> : per-jar module (ships_in_fat_jar false), no requires
module_src() {   # module_src <dir> <name>
  local m="$2"
  mkdir -p "$1/source"
  printf '%s\t1\n\ndescription\n\tSpike fork module %s.\nend\n\nrequires\nend\n\nships_in_fat_jar\n\tfalse\nend\n' "$m" "$m" > "$1/module.def"
  printf 'source/\n' > "$1/load_list.txt"
  printf '%s\n' "$m" > "$1/source/load_list.txt"
  cat > "$1/source/$m.magik" <<MAG
#% text_encoding = iso8859_1
_package user
_pragma(classify_level=advanced)
sw:def_slotted_exemplar(:$m, {}, {})
\$
_pragma(classify_level=advanced)
_method $m.new()
  >> _clone
_endmethod
\$
MAG
}

# head/tail of a driver that builds through generic_builder in a fresh JVM
drv_open() {   # drv_open <file> <comp_root> <libs>
  cat > "$1" <<DRV
#% text_encoding = iso8859_1
_package user
_block
  majestik:runtime_driver.run("$BUILDER")
  _local builder << majestik:generic_builder.new("$2", "$3")
DRV
}
drv_close() { printf '_endblock\n\$\n' >> "$1"; }

NAMES=(); for i in $(seq -w 1 "$NMAX"); do NAMES+=("fk0$i"); done

# --- sources for the N-module set (independent modules, no requires) ---
mkdir -p "$OUT/src"
for m in "${NAMES[@]}"; do module_src "$OUT/src/$m" "$m"; done

# --- drivers -----------------------------------------------------------------
printf '#%% text_encoding = iso8859_1\n_package user\n_block\n  sw:write_error("BOOT_OK")\n_endblock\n$\n' > "$D/boot.magik"
printf '#%% text_encoding = iso8859_1\n_package user\n_block\n  majestik:runtime_driver.run("%s")\n  sw:write_error("LOADED_BUILDER")\n_endblock\n$\n' "$BUILDER" > "$D/load_builder.magik"

# single module (hello), staged like the plugin: one module per comp_root
stage "$OUT/cr/hello" "$HELLO" hello
mkdir -p "$OUT/libs/hello"
drv_open "$D/hello.magik" "$OUT/cr/hello" "$OUT/libs/hello"
cat >> "$D/hello.magik" <<DRV
  _local m << builder.build_one("hello")
  _if m _isnt _unset
  _then
    sw:write_error("built ", m[:name], " -> ", m[:entries].default(sw:rope.new()).size, " entries")
    sw:write_error("MAJESTIK_BUILD_COMPLETE hello")
  _endif
DRV
drv_close "$D/hello.magik"

# one fork per module: comp_root holds only that module (plugin style)
for m in "${NAMES[@]:0:$NMAX}"; do
  stage "$OUT/cr/fork/$m" "$OUT/src/$m" "$m"
  mkdir -p "$OUT/libs/fork"
  drv_open "$D/fork_$m.magik" "$OUT/cr/fork/$m" "$OUT/libs/fork"
  cat >> "$D/fork_$m.magik" <<DRV
  _local m << builder.build_one("$m")
  _if m _isnt _unset
  _then
    sw:write_error("built ", m[:name], " -> ", m[:entries].default(sw:rope.new()).size, " entries")
    sw:write_error("MAJESTIK_BUILD_COMPLETE $m")
  _endif
DRV
  drv_close "$D/fork_$m.magik"
done

# one shared comp_root with the first N modules, per-N drivers for batch and loop
for n in $NS; do
  croot="$OUT/cr/set$n"
  mkdir -p "$croot/spike/modules"; printf 'spike layered_product\n' > "$croot/spike/product.def"
  for m in "${NAMES[@]:0:$n}"; do cp -R "$OUT/src/$m" "$croot/spike/modules/$m"; done
  mkdir -p "$OUT/libs/batch$n" "$OUT/libs/loop$n"
  # (b) one fork, build_separate_jars(names)
  drv_open "$D/batch$n.magik" "$croot" "$OUT/libs/batch$n"
  { echo '  _local names << sw:rope.new()'
    for m in "${NAMES[@]:0:$n}"; do echo "  names.add_last(\"$m\")"; done
    echo '  _local built << builder.build_separate_jars(names)'
    echo '  sw:write_error("built ", built.size, " modules")'
    echo "  sw:write_error(\"MAJESTIK_BUILD_COMPLETE batch$n\")"; } >> "$D/batch$n.magik"
  drv_close "$D/batch$n.magik"
  # (c) one fork, sequential build_one calls
  drv_open "$D/loop$n.magik" "$croot" "$OUT/libs/loop$n"
  { for m in "${NAMES[@]:0:$n}"; do
      echo "  sw:write_error(\"built \", builder.build_one(\"$m\")[:name])"; done
    echo "  sw:write_error(\"MAJESTIK_BUILD_COMPLETE loop$n\")"; } >> "$D/loop$n.magik"
  drv_close "$D/loop$n.magik"
done

# --- AppCDS archive: train on the hello compile (boot + builder + build) ----
CDS="$OUT/app.jsa"
(cd "$D" && java -XX:ArchiveClassesAtExit="$CDS" -cp "$CP" $MAIN hello.magik) > "$OUT/logs/cds_train.log" 2>&1
echo "AppCDS training exit=$? archive=$(stat -f %z "$CDS" 2>/dev/null) bytes"
FLAGS_FAST="-XX:TieredStopAtLevel=1 -XX:+UseSerialGC"
CDS_FLAGS="-XX:SharedArchiveFile=$CDS"

J() { echo "java $1 -cp $CP $MAIN"; }   # J <jvm flags>

echo "### 1. bare engine boot"
bench "1 boot default"            "$D" "$(J "") boot.magik"
bench "1 boot C1 + SerialGC"      "$D" "$(J "$FLAGS_FAST") boot.magik"
bench "1 boot AppCDS"             "$D" "$(J "$CDS_FLAGS") boot.magik"
bench "1 boot AppCDS + C1 + SGC"  "$D" "$(J "$CDS_FLAGS $FLAGS_FAST") boot.magik"

echo "### 2. boot + load generic_builder"
bench "2 load builder default"    "$D" "$(J "") load_builder.magik"
bench "2 load builder AppCDS"     "$D" "$(J "$CDS_FLAGS") load_builder.magik"

echo "### 3. single module (hello) compile"
bench "3 hello default"           "$D" "$(J "") hello.magik"
bench "3 hello C1 + SerialGC"     "$D" "$(J "$FLAGS_FAST") hello.magik"
bench "3 hello AppCDS"            "$D" "$(J "$CDS_FLAGS") hello.magik"
bench "3 hello AppCDS + C1 + SGC" "$D" "$(J "$CDS_FLAGS $FLAGS_FAST") hello.magik"

echo "### 4. N independent modules"
for n in $NS; do
  seq_fork=""; for m in "${NAMES[@]:0:$n}"; do seq_fork+="$(J "") fork_$m.magik; "; done
  bench "4a fork x$n default" "$D" "$seq_fork"
  bench "4b batch x$n default" "$D" "$(J "") batch$n.magik"
  bench "4c loop x$n default" "$D" "$(J "") loop$n.magik"
done
# AppCDS and C1 variants at the largest N only (cost of the fork model with cheap boot)
n=${NMAX}
seq_fork=""; for m in "${NAMES[@]:0:$n}"; do seq_fork+="$(J "$CDS_FLAGS $FLAGS_FAST") fork_$m.magik; "; done
bench "4a fork x$n AppCDS+C1+SGC" "$D" "$seq_fork"
bench "4b batch x$n AppCDS+C1+SGC" "$D" "$(J "$CDS_FLAGS $FLAGS_FAST") batch$n.magik"

echo "### output equivalence (fork vs batch vs loop, first N=${NMAX} or largest N)"
nmax=$(echo $NS | tr ' ' '\n' | sort -n | tail -1)
python3 -I "$SPIKE_DIR/compare.py" "$OUT/libs/fork" "$OUT/libs/batch$nmax" "${NAMES[@]:0:$nmax}" | sed 's/^/   fork vs batch: /'
python3 -I "$SPIKE_DIR/compare.py" "$OUT/libs/fork" "$OUT/libs/loop$nmax" "${NAMES[@]:0:$nmax}" | sed 's/^/   fork vs loop: /'

echo "### summary (median of REPS, seconds)"
python3 -I - "$RES" <<'PY'
import collections, statistics, sys
rows = collections.OrderedDict()
for line in open(sys.argv[1]).read().splitlines()[1:]:
    label, rep, rest = line.split("\t")
    sec, rc = rest.split()
    rows.setdefault(label, []).append((float(sec), rc))
for label, v in rows.items():
    secs = [s for s, _ in v]; rcs = {rc for _, rc in v}
    print(f"{label:34s} median={statistics.median(secs):8.3f}  runs={', '.join(f'{s:.2f}' for s in secs)}  rc={','.join(sorted(rcs))}")
PY
