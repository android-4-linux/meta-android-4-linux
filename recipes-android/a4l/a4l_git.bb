# SPDX-License-Identifier: MIT

SUMMARY = "Android apps on Linux, without an emulator and without a device image"
DESCRIPTION = "\
    a4l runs an unmodified APK on ART in one glibc process, as a Wayland client \
    (an xdg-toplevel or an ivi-shell surface) of the compositor the product \
    already runs. This recipe builds the a4l executable. To run an app it also \
    needs ART, the framework jars and the bionic runtime, which are built in an \
    AOSP tree and packaged by a4l-aosp-runtime."
HOMEPAGE = "https://github.com/android-4-linux/a4l"
BUGTRACKER = "https://github.com/android-4-linux/a4l/issues"
SECTION = "graphics"

# a4l is Apache-2.0. wayland-cxx-scanner's wl/ headers and dmabuf-codec are
# MIT and are compiled into the executable.
LICENSE = "Apache-2.0 & MIT"
LIC_FILES_CHKSUM = "\
    file://LICENSE;md5=a130844ff283af923769ec0299a765d0 \
    file://subprojects/wayland-cxx-scanner/LICENSE;md5=8992d37861cd7e48b171be43673f1d7f \
"

DEPENDS = "\
    fmt \
    libxkbcommon \
    pugixml-native \
    wayland \
    wayland-native \
    wayland-protocols \
    zlib \
"

# A4L_SRCREV is after the 0.1.0 release, for what a Yocto build needs: an
# optimized build of 0.1.0 crashes in the first app library that calls GetEnv
# (a4l PR #412), GCC 15 does not link its arm64 build (#413), and its optional
# parts and JNI headers could not be chosen by option (#415).
PV = "0.1.0+git"

# The three dependencies are the revisions of a4l's subprojects/*.wrap at
# A4L_SRCREV. Meson runs with --wrap-mode=nodownload, so they are fetched here.
SP = "${BB_GIT_DEFAULT_DESTSUFFIX}/subprojects"
SRC_URI = "\
    git://github.com/android-4-linux/a4l.git;protocol=https;branch=main;name=a4l \
    git://github.com/jwinarske/wayland-cxx-scanner.git;protocol=https;nobranch=1;name=wcs;destsuffix=${SP}/wayland-cxx-scanner \
    git://android.googlesource.com/platform/external/oj-libjdwp;protocol=https;nobranch=1;name=jni-headers;destsuffix=oj-libjdwp \
    ${@bb.utils.contains('PACKAGECONFIG', 'dmabuf-codec', 'git://github.com/jwinarske/dmabuf-codec.git;protocol=https;nobranch=1;name=dmabuf-codec;destsuffix=${SP}/dmabuf-codec', '', d)} \
    ${@bb.utils.contains('PACKAGECONFIG', 'drm-cxx', 'git://github.com/jwinarske/drm-cxx.git;protocol=https;nobranch=1;name=drm-cxx;destsuffix=${SP}/drm-cxx', '', d)} \
"
SRCREV_FORMAT = "a4l"
SRCREV_a4l = "${A4L_SRCREV}"
SRCREV_wcs = "8778c1c394170f0f48dd3205d2b4b0b3c691bf68"
# AOSP's copy of OpenJDK's jni.h, jni_md.h and jvmti.h, at the revision of
# a4l's pinned manifest (tools/aosp/manifests). See JNI_HEADERS.
SRCREV_jni-headers = "a5d8524764012eec093f12f53f4e36886dd5b1c5"
SRCREV_dmabuf-codec = "e1e147143836d84857d3a118c9ee37dee19f7830"
SRCREV_drm-cxx = "ed9fd75e52a267fabecec5e9be8867ad148690a2"

inherit meson pkgconfig features_check

REQUIRED_DISTRO_FEATURES = "\
    wayland \
    ${@bb.utils.contains('PACKAGECONFIG', 'skia', 'vulkan', '', d)} \
    ${@bb.utils.contains('PACKAGECONFIG', 'gl', 'opengl', '', d)} \
"

# In-process ART is a glibc build, for these two architectures.
COMPATIBLE_HOST = "(x86_64|aarch64).*-linux"
COMPATIBLE_HOST:libc-musl = "null"

# One Meson feature option per optional part. Each is set to enabled or
# disabled here, so a part whose dependency is missing fails at configure and
# is not silently left out.
#
#   skia          Ganesh Vulkan present path (ACL_PRESENT_GPU=1), which real
#                 apps need: without it a4l presents through wl_shm
#   gl            host EGL/GLES device: GLSurfaceView, SDL2, Unity, libGDX
#   dmabuf-codec  hardware video decode: V4L2, and OpenMAX and VA-API when the
#                 device has them (both loaded at run time)
#   drm-cxx       KMS scanout sink of the split-process path, no compositor
#   ffmpeg        software decode and SoundPool; builds libsoundpool.so.
#                 Off by default: the ffmpeg recipe needs the "commercial"
#                 license flag accepted
#   pipewire, libcamera   need meta-multimedia
PACKAGECONFIG ??= "automotive skia gl dmabuf-codec alsa gstreamer sdbus secret crypto"

PACKAGECONFIG[automotive] = "-Dprofile_automotive=true,-Dprofile_automotive=false"
PACKAGECONFIG[skia] = "-Dskia=enabled -Dvulkan=enabled -Dskia_prefix=${STAGING_LIBDIR}/a4l-skia,-Dskia=disabled -Dvulkan=disabled,a4l-skia freetype fontconfig vulkan-loader vulkan-headers libdrm"
PACKAGECONFIG[gl] = "-Dgl=enabled,-Dgl=disabled,virtual/egl virtual/libgles2 virtual/libgbm libdrm"
PACKAGECONFIG[dmabuf-codec] = "-Ddmabuf_codec=enabled,-Ddmabuf_codec=disabled"
PACKAGECONFIG[drm-cxx] = "-Ddrm_cxx=enabled,-Ddrm_cxx=disabled,libdrm virtual/libgbm"
PACKAGECONFIG[alsa] = "-Dalsa=enabled,-Dalsa=disabled,alsa-lib"
PACKAGECONFIG[pipewire] = "-Dpipewire=enabled,-Dpipewire=disabled,pipewire"
PACKAGECONFIG[ffmpeg] = "-Dffmpeg=enabled,-Dffmpeg=disabled,ffmpeg,libavcodec libavformat libavutil libswresample"
PACKAGECONFIG[gstreamer] = "-Dgstreamer=enabled,-Dgstreamer=disabled,gstreamer1.0 gstreamer1.0-plugins-base"
PACKAGECONFIG[libcamera] = "-Dlibcamera=enabled,-Dlibcamera=disabled,libcamera"
PACKAGECONFIG[sdbus] = "-Dsdbus=enabled,-Dsdbus=disabled,sdbus-c++"
PACKAGECONFIG[secret] = "-Dsecret=enabled,-Dsecret=disabled,libsecret"
# Only libcrypto's headers are used to build; libcrypto.so.3 is loaded at run
# time to check an APK's signature.
PACKAGECONFIG[crypto] = "-Dcrypto=enabled,-Dcrypto=disabled,openssl,libcrypto"

WCS_ROOT = "${S}/subprojects/wayland-cxx-scanner"

# a4l includes jni.h and jvmti.h. Upstream takes them from the build machine's
# JDK; here they are AOSP's OpenJDK sources (GPL-2.0 with the Classpath
# exception; nothing of them is in the output), so no JDK is needed. Under
# ${S}, which the debug prefix maps cover: the directory is on the compiler's
# command line and so in the debug information.
JNI_HEADERS = "${S}/jni-headers"

# libjvm=libjvm.so: --vm=jvm finds a JRE's library by name on the target, if
# there is one. android_jar=none: no AOSP checkout is looked in for the SDK's
# android.jar.
EXTRA_OEMESON = "\
    -Dtests=false \
    -Dwayland=enabled \
    -Dwcs_root=${WCS_ROOT} \
    -Djni_include=${JNI_HEADERS} \
    -Dlibjvm=libjvm.so \
    -Dandroid_jar=none \
"

# a4l attaches an app's native threads to bionic by building a bionic thread
# block by hand, and takes that block's layout from an AOSP checkout while it
# compiles (tools/gen-bionic-offsets.sh: bionic's private headers, with the
# tree's prebuilt clang). The script reads $AOSP and defaults to a path on the
# machine a4l was developed on. A4L_AOSP_ROOT names the tree, which has to be
# the one the runtime tarball was staged from. Unset, a4l builds with no
# offsets and apps whose native code starts threads do not run.
A4L_AOSP_ROOT ?= ""
export AOSP = "${@d.getVar('A4L_AOSP_ROOT') or '${WORKDIR}/no-aosp'}"

do_configure:prepend() {
    # The scanner generates C++ headers from protocol XML while a4l compiles,
    # so it has to run on the build machine. With -Dwcs_root a4l takes it from
    # <root>/build/src: build it there, from the pinned source, for the build
    # machine. (Left to the wrap, Meson would build it for the target.)
    install -d ${WCS_ROOT}/build/src
    ${BUILD_CXX} ${BUILD_CXXFLAGS} -std=c++17 -DWLSCANNER_BUILD -I${WCS_ROOT}/src \
        ${WCS_ROOT}/src/*.cpp \
        -o ${WCS_ROOT}/build/src/wayland-cxx-scanner \
        ${BUILD_LDFLAGS} -lpugixml

    oj=${UNPACKDIR}/oj-libjdwp/src
    rm -rf ${JNI_HEADERS}
    install -d ${JNI_HEADERS}/linux
    install -m 0644 $oj/share/javavm/export/jni.h $oj/share/javavm/export/jvmti.h \
        $oj/share/javavm/export/classfile_constants.h ${JNI_HEADERS}/
    install -m 0644 $oj/solaris/javavm/export/jni_md.h ${JNI_HEADERS}/linux/
}

do_compile:append() {
    if ! grep -q '^#define ACL_BIONIC_OFFSETS_AVAILABLE 1' ${B}/src/ndk/bionic_offsets.h; then
        bbwarn "a4l is built with no bionic offsets: apps whose native code starts threads will not run. Set A4L_AOSP_ROOT to the AOSP tree the runtime tarball was staged from."
    fi
}

# Meson installs the executable alone. libsoundpool.so is loaded by name at
# run time (ACL_ART_LIBPATH) and is built only with FFmpeg.
do_install:append() {
    if [ -f ${B}/src/audio/libsoundpool.so ]; then
        install -D -m 0755 ${B}/src/audio/libsoundpool.so ${D}${libdir}/a4l/libsoundpool.so
    fi
}

# Loaded with dlopen, so no NEEDED entry names them.
RDEPENDS:${PN} += "${@bb.utils.contains('PACKAGECONFIG', 'skia', 'vulkan-loader', '', d)}"

# a4l builds its GStreamer decoder from the highest-ranked parser and decoder
# installed, and links none: a board's own decoder elements come from its BSP.
# These are the parsers and the V4L2 decoders.
RRECOMMENDS:${PN} += "${@bb.utils.contains('PACKAGECONFIG', 'gstreamer', 'gstreamer1.0-plugins-bad-videoparsersbad gstreamer1.0-plugins-good-video4linux2', '', d)}"
