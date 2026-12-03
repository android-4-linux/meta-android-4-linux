#!/bin/bash
# SPDX-License-Identifier: MIT
#
# Stage what a4l needs from an AOSP tree into one tarball, for the
# a4l-aosp-runtime recipe to package. Yocto cannot build these: ART, the
# framework jars and bionic come out of Soong, and a4l's own dex jars are
# compiled against the framework with the tree's javac and d8.
#
# It only reads the AOSP tree and the a4l checkout. Everything it uses has to
# be built already; see a4l's README (x86-64: `lunch aosp_x86_64-eng`, host
# ART, the framework, tools/aosp/graphics_jni and gles_jni) and, for arm64,
# tools/aosp/glibc-arm64/README.md.
#
# Usage:
#   a4l-stage-aosp-runtime.sh --arch x86_64|aarch64 --a4l <a4l checkout> [options]
#
#   --aosp DIR      AOSP tree (default $ACL_AOSP_ROOT; one of the two is required)
#   --out FILE      default ./a4l-aosp-runtime-<arch>.tar.zst
#   --prefix DIR    where the recipe installs it on the target: A4L_RUNTIME_DIR,
#                   default /usr/lib/a4l. Only the boot image depends on it.
#   --webview       add AOSP's prebuilt Chromium WebView APK (about 100 MB)
#   --boot-image    build an ART boot image for the staged boot classpath with
#                   the tree's x86-64 dex2oat. Not yet run on a target.
#   --no-strip      keep symbols in the ART libraries
#
# The a4l checkout must be at the commit the a4l recipe builds (A4L_SRCREV):
# a4l's dex jars and its bionic-side libraries are built from it here, and
# they have to match the executable. libacl_graphics_jni.so and
# libacl_gles_jni.so come from the AOSP tree as last built there, from a copy
# of the checkout's tools/aosp/graphics_jni and gles_jni. Each carries a stamp
# of the sources it was compiled from, and this script refuses one whose stamp
# is not that of the checkout's sources (a4l's tools/sync-aosp-jni.sh copies
# them into the tree; then build the two libraries there).
#
# Beside the tarball it writes <out minus .tar.zst>.bionic-offsets.h: the layout
# of bionic's thread block in the tree staged from, measured by a4l's
# tools/gen-bionic-offsets.sh. The a4l recipe compiles against it, and the
# tarball's MANIFEST has its sha256.
#
# Tarball layout (version 3), installed as it is under --prefix:
#   art/      ACL_ART_HOME: lib64/, bin/, apex/*/javalib/, ICU and tz data
#   fw/       bcp/*.jar, aclshims.jar, hostboot.jar, framework-res.apk, a font,
#             and <isa>/boot.art with --boot-image
#   bionic/   linker64, stub, bionic/*.so (the app-side NDK runtime)
#   system/   etc/fonts.xml and fonts/, bound at /system for native engines
#   webview/  webview.apk, with --webview
#   licenses/ NOTICE files of the AOSP projects most of it is built from
#   MANIFEST  what it was staged from
set -euo pipefail
unset -f grep egrep fgrep sed awk ls find 2>/dev/null || true

die() {
    echo "a4l-stage-aosp-runtime: $*" >&2
    exit 1
}
first() {
    local p
    for p in "$@"; do [ -e "$p" ] && {
        printf '%s\n' "$p"
        return
    }; done
    return 0
}

ARCH="" A4L="" AOSP="${ACL_AOSP_ROOT:-}" OUT="" PREFIX=/usr/lib/a4l
WEBVIEW=0 BOOTIMG=0 STRIP=1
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
        --webview)
            WEBVIEW=1
            shift
            ;;
        --boot-image)
            BOOTIMG=1
            shift
            ;;
        --no-strip)
            STRIP=0
            shift
            ;;
        -h | --help)
            sed -n '3,41p' "$0" | sed 's/^# \{0,1\}//'
            exit 0
            ;;
        *) die "unknown argument: $1 (see --help)" ;;
    esac
done

# ARCH is the Yocto TARGET_ARCH; the other names are what AOSP and ART call it.
case "$ARCH" in
    x86_64)
        ISA=x86_64
        WV=x86_64
        ;;
    aarch64 | arm64)
        ARCH=aarch64
        ISA=arm64
        WV=arm64
        ;;
    *) die "--arch must be x86_64 or aarch64" ;;
esac
[ -n "$A4L" ] && [ -f "$A4L/meson.build" ] && [ -d "$A4L/framework/acl_host" ] ||
    die "--a4l must name an a4l checkout"
A4L=$(cd "$A4L" && pwd)
[ -n "$AOSP" ] || die "name the AOSP tree with --aosp or in ACL_AOSP_ROOT"
[ -d "$AOSP/out/host/linux-x86" ] || die "no host build under $AOSP/out/host/linux-x86"
AOSP=$(cd "$AOSP" && pwd)
# a4l's own tools read the tree from this variable, and from no default.
export ACL_AOSP_ROOT="$AOSP"
case "$PREFIX" in /*) ;; *) die "--prefix must be absolute" ;; esac
OUT="${OUT:-$PWD/a4l-aosp-runtime-$ARCH.tar.zst}"
case "$OUT" in /*) ;; *) OUT="$PWD/$OUT" ;; esac
for t in readelf zip tar zstd git python3; do
    command -v "$t" >/dev/null 2>&1 || die "$t not found"
done

X="$AOSP/out/host/linux-x86"
INT="$AOSP/out/soong/.intermediates"
LLVM=$(first "$AOSP"/prebuilts/clang/host/linux-x86/clang-r450784d/bin)
[ -n "$LLVM" ] || die "no clang-r450784d under $AOSP/prebuilts/clang/host/linux-x86"

A4L_REV=$(git -C "$A4L" rev-parse HEAD)
A4L_DIRTY=no
[ -z "$(git -C "$A4L" status --porcelain --untracked-files=no)" ] || A4L_DIRTY=yes
AOSP_TAG=$(sed -n 's/^  branch: "\(.*\)".*/\1/p' "$A4L/third_party/aosp/METADATA")

# Beside the output, not in /tmp: the tree is several hundred megabytes.
W=$(mktemp -d "$(dirname "$OUT")/.a4l-stage.XXXXXX")
trap 'rm -rf "$W"' EXIT
R="$W/root"
mkdir -p "$R"

# --- art/ ---------------------------------------------------------------------
echo "== art/ ($ARCH)"
if [ "$ARCH" = aarch64 ]; then
    [ -f "$INT/art/runtime/libart/linux_glibc_arm64_shared/libart.so" ] ||
        die "no linux_glibc_arm64 libart.so in the tree (tools/aosp/glibc-arm64/README.md)"
    ACL_ART_LIBC=glibc "$A4L/tools/assemble-arm64-art.sh" "$R/art" "$AOSP"
else
    mkdir -p "$R/art/lib64" "$R/art/bin"
    declare -A seen=()
    closure() { # an ELF file's NEEDED libraries that the host tree has, into art/lib64
        local dep
        for dep in $(readelf -d "$1" 2>/dev/null | awk '/NEEDED/{gsub(/[][]/,"",$5);print $5}'); do
            [ -n "${seen[$dep]:-}" ] && continue
            seen["$dep"]=1
            if [ -f "$X/lib64/$dep" ]; then
                cp "$X/lib64/$dep" "$R/art/lib64/"
                closure "$X/lib64/$dep"
            fi
        done
    }
    # libart, then what ART and the framework load by name and no NEEDED entry
    # lists (tools/assemble-arm64-art.sh has the reasons), then a4l's two.
    for l in libart libandroid_runtime libicu_jni libjavacore libopenjdk libandroidio \
        libnativehelper libopenjdkjvm libart-compiler libjavacrypto \
        libopenjdkjvmti libart-dexlayout libacl_graphics_jni libacl_gles_jni; do
        if [ -f "$X/lib64/$l.so" ]; then
            seen["$l.so"]=1
            cp "$X/lib64/$l.so" "$R/art/lib64/"
            closure "$X/lib64/$l.so"
        else
            case "$l" in
                libopenjdkjvmti | libart-dexlayout) ;;
                *) echo "  NOTE: $l.so is not built in $X/lib64" ;;
            esac
        fi
    done
    # dex2oat64 compiles an app's own code on the target (a4l's ACL_AOT).
    for b in dalvikvm64 dex2oat64; do
        [ -f "$X/bin/$b" ] || continue
        cp "$X/bin/$b" "$R/art/bin/"
        closure "$X/bin/$b"
    done
    for a in com.android.art com.android.i18n com.android.conscrypt; do
        mkdir -p "$R/art/apex/$a/javalib"
    done
    for j in core-oj core-libart okhttp bouncycastle apache-xml; do
        cp "$X/apex/com.android.art/javalib/$j.jar" "$R/art/apex/com.android.art/javalib/"
    done
    cp "$X/apex/com.android.i18n/javalib/core-icu4j.jar" "$R/art/apex/com.android.i18n/javalib/"
    cp "$X/apex/com.android.conscrypt/javalib/conscrypt.jar" "$R/art/apex/com.android.conscrypt/javalib/"
    for d in com.android.i18n/etc/icu com.android.tzdata/etc/tz com.android.tzdata/etc/icu \
        com.android.tzdata/etc/tzdata; do
        if [ -e "$X/$d" ]; then
            mkdir -p "$R/art/$(dirname "$d")"
            cp -r "$X/$d" "$R/art/$d"
        fi
    done
fi
[ -f "$R/art/lib64/libart.so" ] || die "no libart.so was staged"
for l in libandroid_runtime libacl_graphics_jni libacl_gles_jni libjavacrypto; do
    [ -f "$R/art/lib64/$l.so" ] || echo "  WARNING: $l.so missing: apps on the real framework will not run"
done
if [ "$STRIP" = 1 ]; then
    for f in "$R"/art/lib64/*.so "$R"/art/bin/*; do
        [ -f "$f" ] && {
            chmod u+w "$f"
            "$LLVM/llvm-strip" --strip-unneeded "$f" 2>/dev/null || true
        }
    done
fi

# a4l's two JNI libraries were built in the tree from a copy of the checkout's
# sources. Each has a marker with the stamp of what it was compiled from;
# a4l compares it when it loads the library, and warns at every start when it
# differs. Stop here instead. A stripped library keeps the marker.
jni_stamp_of() { # <kind> <library>
    grep -a -o -m 1 "A4L_JNI_STAMP:$1:[0-9a-f]\{64\}" "$2" | sed -n '1s/.*://p' || true
}
JNI_STAMPS=""
for k in graphics gles; do
    want=$(python3 "$A4L/tools/stamp_jni.py" stamp "$A4L/tools/aosp/${k}_jni") ||
        die "tools/stamp_jni.py could not stamp tools/aosp/${k}_jni"
    got=$(jni_stamp_of "$k" "$R/art/lib64/libacl_${k}_jni.so")
    [ -n "$got" ] || die "libacl_${k}_jni.so in $AOSP has no source stamp: run $A4L/tools/sync-aosp-jni.sh and build it there again"
    [ "$got" = "$want" ] ||
        die "libacl_${k}_jni.so in $AOSP was built from other sources than this checkout's (stamp $got, want $want): run $A4L/tools/sync-aosp-jni.sh and build it there again"
    JNI_STAMPS="${JNI_STAMPS}jni_stamp_$k=$got
"
done

# --- fw/ ----------------------------------------------------------------------
# What tools/stage-arm64-framework.sh stages; all of it is dex or data, so one
# x86-64 AOSP build serves both architectures.
echo "== fw/"
mkdir -p "$R/fw/bcp"
BCP=()
for m in framework-minus-apex framework-graphics ext telephony-common voip-common ims-common; do
    j=$(first "$AOSP"/out/target/product/*/obj/JAVA_LIBRARIES/"${m}"_intermediates/javalib.jar)
    [ -n "$j" ] || die "boot jar $m is not built (m $m)"
    cp "$j" "$R/fw/bcp/$m.jar"
    BCP+=("fw/bcp/$m.jar")
done
MP=$(first "$INT"/packages/providers/MediaProvider/apex/framework/framework-mediaprovider/*/dex/framework-mediaprovider.jar)
if [ -n "$MP" ]; then
    cp "$MP" "$R/fw/bcp/framework-mediaprovider.jar"
    BCP+=("fw/bcp/framework-mediaprovider.jar")
else
    echo "  NOTE: framework-mediaprovider is not built; apps that use MediaStore will fail"
fi
FRES=$(first "$AOSP"/out/target/product/*/system/framework/framework-res.apk)
[ -n "$FRES" ] || die "framework-res.apk is not built (m framework-res)"
cp "$FRES" "$R/fw/"
cp "$AOSP/external/roboto-fonts/Roboto-Regular.ttf" "$R/fw/"

# a4l's two dex jars, as tools/run-apk.sh builds them (see its header for why
# there are two): framework/acl_host compiled against the real framework, the
# android.* shims for the boot classpath, the rest for the app classpath.
echo "== fw/ a4l dex jars from $A4L_REV"
D8="$X/bin/d8"
JAVAC=$(first "$AOSP"/prebuilts/jdk/jdk11/linux-x86/bin/javac "$AOSP"/prebuilts/jdk/jdk17/linux-x86/bin/javac)
FWCLASSES=$(first "$AOSP"/out/target/common/obj/JAVA_LIBRARIES/framework-minus-apex_intermediates/classes.jar)
CORECLASSES=$(first "$AOSP"/out/host/common/obj/JAVA_LIBRARIES/core-libart-hostdex_intermediates/classes.jar)
[ -x "$D8" ] || die "d8 not found at $D8"
[ -n "$JAVAC" ] || die "javac not found under $AOSP/prebuilts/jdk"
[ -n "$FWCLASSES" ] || die "framework-minus-apex classes.jar is not built (m framework-minus-apex)"
mkdir -p "$W/cls" "$W/bootdex" "$W/appdex"
find "$A4L/framework/acl_host" -name '*.java' >"$W/sources.txt"
"$JAVAC" -cp "$FWCLASSES${CORECLASSES:+:$CORECLASSES}" --release 8 -d "$W/cls" \
    @"$W/sources.txt" >"$W/javac.log" 2>&1 || {
    tail -n 40 "$W/javac.log" >&2
    die "javac failed"
}
{
    find "$W/cls/android" -name '*.class' 2>/dev/null
    find "$W/cls/org/acl/internal" -name 'BluetoothBridge*.class' 2>/dev/null
    find "$W/cls/org/acl/internal" -name 'NsdBridge*.class' 2>/dev/null
} >"$W/boot.txt"
find "$W/cls/org" -name '*.class' | grep -vE '/(BluetoothBridge|NsdBridge)' >"$W/app.txt"
if ! { "$D8" --min-api 24 --output "$W/bootdex" @"$W/boot.txt" &&
    "$D8" --min-api 24 --output "$W/appdex" @"$W/app.txt"; } >"$W/d8.log" 2>&1; then
    tail -n 40 "$W/d8.log" >&2
    die "d8 failed"
fi
(cd "$W/bootdex" && zip -X -0 -q "$R/fw/aclshims.jar" classes*.dex)
(cd "$W/appdex" && zip -X -0 -q "$R/fw/hostboot.jar" classes*.dex)
BCP+=("fw/aclshims.jar")

# --- bionic/ ------------------------------------------------------------------
echo "== bionic/"
if [ "$ARCH" = aarch64 ]; then
    ACL_BIONIC_ARCH=arm64 "$A4L/tools/stage-bionic-runtime.sh" "$R/bionic"
else
    "$A4L/tools/stage-bionic-runtime.sh" "$R/bionic"
fi

# The layout of the thread block of the bionic just staged, for a4l to attach
# an app's native threads with. It is compiled into the a4l executable, so it
# goes beside the tarball and not in it.
OFFSETS="${OUT%.tar.zst}.bionic-offsets.h"
"$A4L/tools/gen-bionic-offsets.sh" --require "$W/bionic-offsets.h" "$ARCH" ||
    die "tools/gen-bionic-offsets.sh could not measure bionic's layout in $AOSP"

# --- system/ ------------------------------------------------------------------
# A native engine (Flutter's Skia) reads /system/etc/fonts.xml and the faces it
# names; a4l-run binds this directory at /system. fonts-min.xml and not the
# target's own fonts.xml, for the reason tools/run-apk.sh gives.
echo "== system/"
SYSXML=$(first "$AOSP"/out/target/product/*/system/etc/fonts.xml)
[ -n "$SYSXML" ] || die "the target's system/etc/fonts.xml is not built"
SYSDIR=$(cd "$(dirname "$SYSXML")/.." && pwd)
mkdir -p "$R/system/etc/security"
cp -r "$SYSDIR/fonts" "$R/system/fonts"
cp "$A4L/tools/aosp/fonts-min.xml" "$R/system/etc/fonts.xml"

# --- webview/ -----------------------------------------------------------------
if [ "$WEBVIEW" = 1 ]; then
    echo "== webview/"
    WVAPK="$AOSP/external/chromium-webview/prebuilt/$WV/webview.apk"
    [ -f "$WVAPK" ] || die "no $WVAPK"
    mkdir -p "$R/webview"
    cp "$WVAPK" "$R/webview/webview.apk"
fi

# --- boot image ---------------------------------------------------------------
# tools/build-boot-image.sh, with two differences: the jars are compiled where
# they are staged and recorded at the paths they will have on the target, and
# the instruction set is the target's.
if [ "$BOOTIMG" = 1 ]; then
    echo "== fw/$ISA/boot.art, for jars under $PREFIX"
    DEX2OAT="$X/bin/dex2oat64"
    [ -x "$DEX2OAT" ] || die "dex2oat64 not found under $X/bin"
    FILES=() LOCS=() ARGS=()
    for spec in com.android.art:core-oj com.android.art:core-libart com.android.art:okhttp \
        com.android.art:bouncycastle com.android.art:apache-xml \
        com.android.i18n:core-icu4j com.android.conscrypt:conscrypt; do
        rel="art/apex/${spec%%:*}/javalib/${spec##*:}.jar"
        [ -f "$R/$rel" ] || die "missing $rel"
        FILES+=("$R/$rel")
        LOCS+=("$PREFIX/$rel")
    done
    for rel in "${BCP[@]}"; do
        FILES+=("$R/$rel")
        LOCS+=("$PREFIX/$rel")
    done
    for i in "${!FILES[@]}"; do ARGS+=(--dex-file="${FILES[$i]}" --dex-location="${LOCS[$i]}"); done
    BCP_FILES=$(
        IFS=:
        printf '%s' "${FILES[*]}"
    )
    BCP_LOCS=$(
        IFS=:
        printf '%s' "${LOCS[*]}"
    )
    mkdir -p "$R/fw/$ISA"
    "$DEX2OAT" --instruction-set="$ISA" --instruction-set-features=default \
        --compiler-filter=speed \
        --image="$R/fw/$ISA/boot.art" --oat-file="$R/fw/$ISA/boot.oat" \
        --base="${ACL_IMAGE_BASE:-0x70000000}" \
        --runtime-arg -Xms64m --runtime-arg -Xmx512m \
        --runtime-arg -Xbootclasspath:"$BCP_FILES" \
        --runtime-arg -Xbootclasspath-locations:"$BCP_LOCS" \
        --android-root="$X" --host "${ARGS[@]}" >"$W/dex2oat.log" 2>&1 ||
        {
            tail -n 25 "$W/dex2oat.log" >&2
            die "dex2oat failed"
        }
    [ -f "$R/fw/$ISA/boot.art" ] || die "dex2oat wrote no boot.art"
    printf '%s\n' "$BCP_LOCS" >"$R/fw/$ISA/boot.bcp"
fi

# --- licenses/ ----------------------------------------------------------------
# The notices of the AOSP projects most of this comes from. Not all of them:
# the tree has one per project, and a product that ships this has to go by
# the tree it was built in.
echo "== licenses/"
mkdir -p "$R/licenses"
for n in art bionic/libc libcore frameworks/base external/conscrypt external/icu \
    external/roboto-fonts; do
    [ -f "$AOSP/$n/NOTICE" ] || die "no $AOSP/$n/NOTICE"
    cp "$AOSP/$n/NOTICE" "$R/licenses/$(printf %s "$n" | tr / -).NOTICE"
done

# --- MANIFEST and the tarball ---------------------------------------------------
{
    echo "layout=3"
    echo "arch=$ARCH"
    echo "a4l_rev=$A4L_REV"
    echo "a4l_dirty=$A4L_DIRTY"
    printf %s "$JNI_STAMPS"
    echo "aosp_tag=$AOSP_TAG"
    echo "prefix=$PREFIX"
    echo "boot_image=$BOOTIMG"
    echo "webview=$WEBVIEW"
    echo "bionic_offsets_sha256=$(sha256sum "$W/bionic-offsets.h" | cut -d' ' -f1)"
    echo "staged=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
} >"$R/MANIFEST"
[ "$A4L_DIRTY" = no ] || echo "WARNING: the a4l checkout has uncommitted changes"

chmod -R u+w,go=rX,u+rX "$R"
tar --zstd --sort=name --owner=0 --group=0 --numeric-owner -cf "$OUT" -C "$R" .
install -m 0644 "$W/bionic-offsets.h" "$OFFSETS"
echo "staged $(du -sh "$R" | cut -f1), $(du -h "$OUT" | cut -f1) compressed: $OUT"
echo "bionic offsets: $OFFSETS"
cat "$R/MANIFEST"
echo "sha256=$(sha256sum "$OUT" | cut -d' ' -f1)   (for A4L_AOSP_RUNTIME_SHA256)"
