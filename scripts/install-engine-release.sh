#!/bin/bash
# Installs an engine release directory into the local Maven repository (~/.m2 by default)
# as com.keronic.majestik:{majestik:jar, majestik:zip:builder, munit:jar}.
# Interim workaround until the engine publishes to a Maven repository
# (docs/decisions/0005-engine-as-maven-artifact.md, plan phase 0).
#
# Usage: scripts/install-engine-release.sh <release-dir> [version]
#   release-dir  e.g. ~/src/majestik/compat/engine (majestik.jar, munit-1.jar,
#                generic_builder.magik, ENGINE.sha256, PROVENANCE, keys.txt)
#   version      optional; default is derived from PROVENANCE engine_tag
#                (gated-green-engine-YYYY-MM-DD-N -> YYYY.MM.DD.N)
# Env:
#   MAVEN_REPO_LOCAL  optional local repository path (passed as -Dmaven.repo.local)
set -euo pipefail

GROUP_ID=com.keronic.majestik

die() { echo "error: $*" >&2; exit 1; }

usage() {
  echo "usage: $(basename "$0") <release-dir> [version]" >&2
  exit 2
}

sha256_of() {
  if command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$1" | awk '{print $1}'
  elif command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  else
    die "neither shasum nor sha256sum found"
  fi
}

[ $# -ge 1 ] && [ $# -le 2 ] || usage
RELEASE_DIR="$1"
VERSION="${2:-}"

[ -d "$RELEASE_DIR" ] || die "not a directory: $RELEASE_DIR"
RELEASE_DIR="$(cd "$RELEASE_DIR" && pwd)"

for f in majestik.jar munit-1.jar generic_builder.magik ENGINE.sha256 PROVENANCE; do
  [ -f "$RELEASE_DIR/$f" ] || die "missing $f in $RELEASE_DIR"
done

# 1. Verify every ENGINE.sha256 line against the files it names.
checked=0
while IFS= read -r line || [ -n "$line" ]; do
  [ -z "$line" ] && continue
  expected="$(printf '%s' "$line" | awk '{print $1}')"
  name="$(printf '%s' "$line" | awk '{print $2}')"
  [ -n "$expected" ] && [ -n "$name" ] || die "malformed ENGINE.sha256 line: $line"
  [ -f "$RELEASE_DIR/$name" ] || die "ENGINE.sha256 names missing file: $name"
  actual="$(sha256_of "$RELEASE_DIR/$name")"
  [ "$actual" = "$expected" ] || die "sha256 mismatch for $name (expected $expected, got $actual)"
  checked=$((checked + 1))
done < "$RELEASE_DIR/ENGINE.sha256"
[ "$checked" -gt 0 ] || die "ENGINE.sha256 has no entries"
echo "verified $checked checksum(s) in $RELEASE_DIR/ENGINE.sha256"

# 2. Version: argument, else derived from PROVENANCE engine_tag.
if [ -z "$VERSION" ]; then
  tag="$(awk -F': *' '/^engine_tag:/ {print $2; exit}' "$RELEASE_DIR/PROVENANCE" | tr -d '[:space:]')"
  if [[ "$tag" =~ ^gated-green-engine-([0-9]{4})-([0-9]{2})-([0-9]{2})-([0-9]+)$ ]]; then
    VERSION="${BASH_REMATCH[1]}.${BASH_REMATCH[2]}.${BASH_REMATCH[3]}.${BASH_REMATCH[4]}"
  else
    die "cannot derive version: PROVENANCE engine_tag '${tag:-<none>}' does not match gated-green-engine-YYYY-MM-DD-N; pass a version explicitly"
  fi
fi
[[ "$VERSION" =~ ^[0-9A-Za-z._-]+$ ]] || die "invalid version: $VERSION"

# 3. Build the builder zip: generic_builder.magik, PROVENANCE, ENGINE.sha256 at the root.
WORK="$(mktemp -d "${TMPDIR:-/tmp}/majestik-engine-install.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
ZIP="$WORK/majestik-$VERSION-builder.zip"
if command -v zip >/dev/null 2>&1; then
  (cd "$RELEASE_DIR" && zip -X -j -q "$ZIP" generic_builder.magik PROVENANCE ENGINE.sha256)
elif command -v python3 >/dev/null 2>&1; then
  python3 -I - "$RELEASE_DIR" "$ZIP" <<'PY'
import sys, zipfile, os
src, out = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    for n in ("generic_builder.magik", "PROVENANCE", "ENGINE.sha256"):
        z.write(os.path.join(src, n), arcname=n)
PY
else
  die "need zip or python3 to build the builder archive"
fi
echo "built $(basename "$ZIP")"

# 4. Install into the local repository.
MVN_ARGS=(-q -B)
if [ -n "${MAVEN_REPO_LOCAL:-}" ]; then
  MVN_ARGS+=("-Dmaven.repo.local=$MAVEN_REPO_LOCAL")
fi

mvn "${MVN_ARGS[@]}" install:install-file \
  -DgroupId="$GROUP_ID" -DartifactId=majestik -Dversion="$VERSION" \
  -Dpackaging=jar -Dfile="$RELEASE_DIR/majestik.jar"

mvn "${MVN_ARGS[@]}" install:install-file \
  -DgroupId="$GROUP_ID" -DartifactId=majestik -Dversion="$VERSION" \
  -Dpackaging=zip -Dclassifier=builder -DgeneratePom=false -Dfile="$ZIP"

mvn "${MVN_ARGS[@]}" install:install-file \
  -DgroupId="$GROUP_ID" -DartifactId=munit -Dversion="$VERSION" \
  -Dpackaging=jar -Dfile="$RELEASE_DIR/munit-1.jar"

# 5. Report.
echo "installed:"
echo "  $GROUP_ID:majestik:jar:$VERSION"
echo "  $GROUP_ID:majestik:zip:builder:$VERSION"
echo "  $GROUP_ID:munit:jar:$VERSION"
echo "use: -Dmagik.engineVersion=$VERSION"
