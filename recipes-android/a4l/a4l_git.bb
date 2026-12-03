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

# A4L_SRCREV is after the 0.1.0 release: an optimized build of 0.1.0 crashes
# in the first app library that calls GetEnv, which a4l PR #412 fixed.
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
# a4l's pinned manifest (tools/aosp/manifests). See do_configure.
SRCREV_jni-headers = "a5d8524764012eec093f12f53f4e36886dd5b1c5"
SRCREV_dmabuf-codec = "e1e147143836d84857d3a118c9ee37dee19f7830"
SRCREV_drm-cxx = "ed9fd75e52a267fabecec5e9be8867ad148690a2"

inherit meson pkgconfig features_check

REQUIRED_DISTRO_FEATURES = "\
    wayland \
    ${@bb.utils.contains('PACKAGECONFIG', 'skia', 'vulkan', '', d)} \
    ${@bb.utils.contains('PACKAGECONFIG', 'gl', 'opengl', '', d)} \
"

# On arm64 a4l is built with clang, as upstream builds it. GCC does not link
# it: src/ndk/bionic_runtime.cpp defines the variables its arm64 down-call
# assembly reads inside `extern "C" { }` in an unnamed namespace, where GCC
# gives them internal linkage and mangled names and clang gives them their C
# names, so with GCC the assembly's references are undefined. The x86-64 code
# has no such variables and builds with the default toolchain, as upstream's
# CI does.
TOOLCHAIN:aarch64 = "clang"

# In-process ART is a glibc build, for these two architectures.
COMPATIBLE_HOST = "(x86_64|aarch64).*-linux"
COMPATIBLE_HOST:libc-musl = "null"

# a4l's Meson build has no switches for its optional parts: each one is built
# when pkg-config finds its dependency. A PACKAGECONFIG here therefore only
# puts the dependency in the sysroot, or leaves it out.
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
PACKAGECONFIG[skia] = "-Dskia_prefix=${STAGING_LIBDIR}/a4l-skia,-Dskia_prefix=/nonexistent,a4l-skia freetype fontconfig vulkan-loader vulkan-headers libdrm"
PACKAGECONFIG[gl] = ",,virtual/egl virtual/libgles2 virtual/libgbm libdrm"
PACKAGECONFIG[dmabuf-codec] = ""
PACKAGECONFIG[drm-cxx] = ",,libdrm virtual/libgbm"
PACKAGECONFIG[alsa] = ",,alsa-lib"
PACKAGECONFIG[pipewire] = ",,pipewire"
PACKAGECONFIG[ffmpeg] = ",,ffmpeg,libavcodec libavformat libavutil libswresample"
PACKAGECONFIG[gstreamer] = ",,gstreamer1.0 gstreamer1.0-plugins-base"
PACKAGECONFIG[libcamera] = ",,libcamera"
PACKAGECONFIG[sdbus] = ",,sdbus-c++"
PACKAGECONFIG[secret] = ",,libsecret"
# Only libcrypto's headers are used to build; libcrypto.so.3 is loaded at run
# time to check an APK's signature.
PACKAGECONFIG[crypto] = ",,openssl,libcrypto"

WCS_ROOT = "${S}/subprojects/wayland-cxx-scanner"

EXTRA_OEMESON = "\
    -Dtests=false \
    -Dwcs_root=${WCS_ROOT} \
"

# meson.build looks for an AOSP checkout (default /mnt/dev/aosp) to take the
# SDK's android.jar from, and bakes that path into the executable. Point it
# at nothing, so that the build machine's files are not picked up.
export ACL_AOSP_ROOT = "${WORKDIR}/no-aosp"

# Under ${S}, which the debug prefix maps cover: the directory is on the
# compiler's command line and so in the debug information.
JDK_HEADERS = "${S}/jdk-headers"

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

    # a4l includes jni.h and jvmti.h, and its meson.build takes them from the
    # JDK of whichever `java` is on PATH: it asks that program for java.home,
    # and wants include/jni.h and lib/server/libjvm.so under it. Without them
    # the ART backend does not compile either. There is no JDK here and none
    # is needed for more than those headers, so stand up that much of one:
    # the headers from AOSP's OpenJDK sources (GPL-2.0 with the Classpath
    # exception; nothing of them is in the output), a `java` that answers the
    # one question, and a libjvm.so that exists and is not a library, so that
    # nothing links it. With no bin/javac the JVM-side framework classes,
    # which only --vm=jvm uses, are not built.
    oj=${UNPACKDIR}/oj-libjdwp/src
    rm -rf ${JDK_HEADERS}
    install -d ${JDK_HEADERS}/bin ${JDK_HEADERS}/include/linux ${JDK_HEADERS}/lib/server/libjvm.so
    install -m 0644 $oj/share/javavm/export/jni.h $oj/share/javavm/export/jvmti.h \
        $oj/share/javavm/export/classfile_constants.h ${JDK_HEADERS}/include/
    install -m 0644 $oj/solaris/javavm/export/jni_md.h ${JDK_HEADERS}/include/linux/
    printf '#!/bin/sh\necho "    java.home = %s" >&2\n' "${JDK_HEADERS}" > ${JDK_HEADERS}/bin/java
    chmod 0755 ${JDK_HEADERS}/bin/java
    export PATH="${JDK_HEADERS}/bin:$PATH"
}

# meson.build writes the paths of that JDK's javac and libjvm.so into
# acl_config.h, for --vm=jvm. Neither is a path on the target. Leave javac
# unset and let libjvm.so be found by name (LD_LIBRARY_PATH), for a target
# that has a JRE.
do_configure:append() {
    sed -i -e 's|^#define ACL_JAVAC .*|#define ACL_JAVAC ""|' \
           -e 's|^#define ACL_JVM_LIBJVM .*|#define ACL_JVM_LIBJVM "libjvm.so"|' ${B}/acl_config.h
    grep -q '^#define ACL_HAVE_JNI 1' ${B}/acl_config.h || bbfatal "meson did not find the JNI headers"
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
