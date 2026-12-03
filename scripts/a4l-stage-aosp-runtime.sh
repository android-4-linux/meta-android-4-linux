#!/bin/bash
# SPDX-License-Identifier: MIT
#
# Stage what a4l needs from an AOSP tree for the a4l-aosp-runtime recipe: one
# tarball and, beside it, the bionic layout header the a4l recipe compiles
# against. Yocto cannot build these: ART, the framework jars and bionic come
# out of Soong, and a4l's own dex jars are compiled against the framework with
# the tree's javac and d8.
#
# The staging is a4l's own tools/stage-runtime.sh (a4l PR #423), which writes
# the layout this layer's recipes read. This script calls it with the names
# the recipes look for in A4L_AOSP_RUNTIME_DIR, and prints the tarball's
# sha256 for A4L_AOSP_RUNTIME_SHA256. It only reads the AOSP tree and the a4l
# checkout; stage-runtime.sh names everything the tree lacks before it writes.
#
# Usage:
#   a4l-stage-aosp-runtime.sh --arch x86_64|aarch64 --a4l <a4l checkout> [options]
#
#   --aosp DIR      AOSP tree (default $ACL_AOSP_ROOT; one of the two is required)
#   --out FILE      default ./a4l-aosp-runtime-<arch>.tar.zst. The header is
#                   written beside it as <FILE minus .tar.zst>.bionic-offsets.h
#   --prefix DIR    where the recipe installs it on the target: A4L_RUNTIME_DIR,
#                   default /usr/lib/a4l. Only the boot image depends on it.
#   --webview       add AOSP's prebuilt Chromium WebView APK (about 100 MB)
#   --boot-image    build an ART boot image for the staged boot classpath
#   --no-strip      keep symbols in the ART libraries
#
# The a4l checkout must be at the commit the a4l recipe builds (A4L_SRCREV):
# a4l's dex jars and its bionic-side libraries are built from it, and the
# recipe refuses a tarball staged from another commit. libacl_graphics_jni.so
# and libacl_gles_jni.so are taken as the AOSP tree last built them, and
# stage-runtime.sh refuses them unless they carry the stamp of the checkout's
# sources (a4l's tools/sync-aosp-jni.sh copies those into the tree; then build
# the two libraries there).
#
# No CA store is staged (stage-runtime.sh --cacerts): a4l-aosp-runtime builds
# it from the roots the image trusts.
set -euo pipefail

die() {
    echo "a4l-stage-aosp-runtime: $*" >&2
    exit 1
}

ARCH="" A4L="" AOSP="${ACL_AOSP_ROOT:-}" OUT="" PREFIX=/usr/lib/a4l
FLAGS=()
while [ $# -gt 0 ]; do
    case "$1" in
        --arch)
            ARCH="${2:-}"
            shift 2
            ;;
        --a4l)
            A4L="${2:-}"
            shift 2
            ;;
        --aosp)
            AOSP="${2:-}"
            shift 2
            ;;
        --out)
            OUT="${2:-}"
            shift 2
            ;;
        --prefix)
            PREFIX="${2:-}"
            shift 2
            ;;
        --webview | --boot-image | --no-strip)
            FLAGS+=("$1")
            shift
            ;;
        -h | --help)
            sed -n '3,37p' "$0" | sed 's/^# \{0,1\}//'
            exit 0
            ;;
        *) die "unknown argument: $1 (see --help)" ;;
    esac
done

case "$ARCH" in
    x86_64 | aarch64) ;;
    arm64) ARCH=aarch64 ;;
    *) die "--arch must be x86_64 or aarch64" ;;
esac
[ -n "$A4L" ] && [ -f "$A4L/meson.build" ] || die "--a4l must name an a4l checkout"
A4L=$(cd "$A4L" && pwd)
[ -x "$A4L/tools/stage-runtime.sh" ] ||
    die "$A4L has no tools/stage-runtime.sh: the checkout is older than the a4l this layer builds"
[ -n "$AOSP" ] || die "name the AOSP tree with --aosp or in ACL_AOSP_ROOT"
[ -d "$AOSP" ] || die "no such AOSP tree: $AOSP"
AOSP=$(cd "$AOSP" && pwd)
case "$PREFIX" in /*) ;; *) die "--prefix must be absolute" ;; esac
OUT="${OUT:-$PWD/a4l-aosp-runtime-$ARCH.tar.zst}"
case "$OUT" in /*) ;; *) OUT="$PWD/$OUT" ;; esac
case "$OUT" in *.tar.zst) ;; *) die "--out must end in .tar.zst" ;; esac
OFFSETS="${OUT%.tar.zst}.bionic-offsets.h"
mkdir -p "$(dirname "$OUT")"

# stage-runtime.sh writes a directory and packs it; only the tarball and the
# header are kept. Both are written under other names first, so that a failed
# run leaves the last good pair as it was.
W=$(mktemp -d "$(dirname "$OUT")/.a4l-stage.XXXXXX")
trap 'rm -rf "$W"' EXIT

ACL_AOSP_ROOT="$AOSP" "$A4L/tools/stage-runtime.sh" --arch "$ARCH" --out "$W/runtime" \
    --prefix "$PREFIX" --tar "$W/runtime.tar.zst" --offsets "$W/bionic-offsets.h" \
    ${FLAGS[@]+"${FLAGS[@]}"} || die "tools/stage-runtime.sh failed"

want=$(sed -n 's/^bionic_offsets_sha256=//p' "$W/runtime/MANIFEST")
echo "$want  $W/bionic-offsets.h" | sha256sum -c --quiet - ||
    die "the header stage-runtime.sh wrote is not the one its MANIFEST names"

mv -f "$W/bionic-offsets.h" "$OFFSETS"
mv -f "$W/runtime.tar.zst" "$OUT"
chmod 0644 "$OFFSETS" "$OUT"
echo "tarball:        $OUT"
echo "bionic offsets: $OFFSETS"
echo "sha256=$(sha256sum "$OUT" | cut -d' ' -f1)   (for A4L_AOSP_RUNTIME_SHA256)"
