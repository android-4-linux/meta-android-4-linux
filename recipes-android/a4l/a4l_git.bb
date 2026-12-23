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
# (a4l PR #412), GCC 15 does not link its arm64 build (#413), its optional
# parts and JNI headers could not be chosen by option (#415),
# libsoundpool.so was not installed (#416), and bionic's thread layout could
# only be read from an AOSP tree on the build machine (#417).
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
    ${@'file://${A4L_AOSP_RUNTIME_DIR}/${A4L_BIONIC_OFFSETS}' if d.getVar('A4L_AOSP_RUNTIME_DIR') else ''} \
"
SRCREV_FORMAT = "a4l"
SRCREV_a4l = "${A4L_SRCREV}"
SRCREV_wcs = "1f2048ebc810cfad156bde42f0150f6361499e05"
# AOSP's copy of OpenJDK's jni.h, jni_md.h and jvmti.h, at the revision of
# a4l's pinned manifest (tools/aosp/manifests). See JNI_HEADERS.
SRCREV_jni-headers = "a5d8524764012eec093f12f53f4e36886dd5b1c5"
SRCREV_dmabuf-codec = "e1e147143836d84857d3a118c9ee37dee19f7830"
SRCREV_drm-cxx = "ed9fd75e52a267fabecec5e9be8867ad148690a2"

inherit meson pkgconfig features_check systemd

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
#   modem         TelephonyManager, calls and SMS from ModemManager; needs
#                 sdbus. Off, an app is told there is no SIM and no service
#   location      LocationManager's sources: GeoClue2 (with sdbus), gpsd,
#                 NMEA, replay. Off, the only position is one set with
#                 ACL_LOCATION_LATLON
#   desktop-entry an app installed through an install session gets a
#                 freedesktop.org desktop entry and icon in the data home,
#                 which runs `a4l open <package>`. Off for a system with no
#                 desktop that reads them (an IVI shell, a kiosk)
#   systemd-units a4l-broker.socket and a4l-broker.service as systemd user
#                 units: systemd listens on the app broker's socket in each
#                 user session and starts the broker for the first app or
#                 `a4l open`; the socket is enabled for every user. Off, or
#                 without systemd, a4l open and a4l run start a broker
#                 themselves. On by default with systemd in DISTRO_FEATURES
#   bus-activation the broker's name on the session bus,
#                 io.github.android_4_linux.a4l.Broker, with a D-Bus service
#                 file by which the bus starts it (through a4l-broker.service
#                 with systemd-units). Needs sdbus
# The daemons behind modem and location are installed by
# packagegroup-a4l-services (A4L_SERVICES "modem" and "location"); an image
# that turns one of these off leaves its service out of A4L_SERVICES too.
PACKAGECONFIG ??= "automotive skia gl dmabuf-codec alsa gstreamer sdbus secret crypto modem location desktop-entry bus-activation \
                   ${@bb.utils.contains('DISTRO_FEATURES', 'systemd', 'systemd-units', '', d)}"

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
PACKAGECONFIG[modem] = "-Dmodem=enabled,-Dmodem=disabled"
PACKAGECONFIG[location] = "-Dlocation=enabled,-Dlocation=disabled"
PACKAGECONFIG[desktop-entry] = "-Ddesktop_entry=enabled,-Ddesktop_entry=disabled"
PACKAGECONFIG[bus-activation] = "-Dbus_activation=enabled,-Dbus_activation=disabled,dbus"
PACKAGECONFIG[systemd-units] = "-Dsystemd_units=enabled,-Dsystemd_units=disabled,systemd"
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
# block by hand, and needs that block's layout. The staging script measures it
# in the AOSP tree and writes it beside the tarball; a4l-aosp-runtime checks
# that the two belong together. The header is in SRC_URI by its absolute
# path, which the fetcher keeps under UNPACKDIR. With no
# A4L_AOSP_RUNTIME_DIR there is no layout: a4l builds without attach, and
# reads no tree for one.
# What answers an app's Open, Attach or Save As (a file picker):
#   portal  xdg-desktop-portal's file chooser, from the desktop in use. With
#           no portal on the machine every picker is answered as cancelled
#   zenity  zenity --file-selection, for a bare compositor with no portal;
#           zenity is in meta-gnome
A4L_FILE_CHOOSER ?= "portal"
EXTRA_OEMESON += "-Dfile_chooser=${A4L_FILE_CHOOSER}"

EXTRA_OEMESON += "${@'-Dbionic_attach=enabled -Dbionic_offsets=${UNPACKDIR}${A4L_AOSP_RUNTIME_DIR}/${A4L_BIONIC_OFFSETS}' if d.getVar('A4L_AOSP_RUNTIME_DIR') else '-Dbionic_attach=disabled'}"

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

# The broker's D-Bus service file (bus-activation), which the session bus reads
# to start it by name; not in the default FILES.
FILES:${PN} += "${datadir}/dbus-1/services"

# libsoundpool.so, built with FFmpeg, is installed to ${libdir}/a4l and opened
# by path. The default FILES of the package covers that directory.

# vulkan-loader and libsecret are loaded with dlopen and zenity run as a
# program, so no NEEDED entry names them. libsecret is opened at run time so
# that its OpenSSL does not load ahead of host ART's BoringSSL.
# shared-mime-info gives zenity's dialog its file type filters; without it
# every file is shown.
RDEPENDS:${PN} += "\
    ${@'zenity' if d.getVar('A4L_FILE_CHOOSER') == 'zenity' else ''} \
    ${@bb.utils.contains('PACKAGECONFIG', 'secret', 'libsecret', '', d)} \
    ${@bb.utils.contains('PACKAGECONFIG', 'skia', 'vulkan-loader', '', d)} \
"
RRECOMMENDS:${PN} += "${@'shared-mime-info' if d.getVar('A4L_FILE_CHOOSER') == 'zenity' else ''}"

# a4l builds its GStreamer decoder from the highest-ranked parser and decoder
# installed, and links none: a board's own decoder elements come from its BSP.
# These are the parsers and the V4L2 decoders.
RRECOMMENDS:${PN} += "${@bb.utils.contains('PACKAGECONFIG', 'gstreamer', 'gstreamer1.0-plugins-bad-videoparsersbad gstreamer1.0-plugins-good-video4linux2', '', d)}"

# The app broker's socket, enabled for every user session (systemctl --global);
# it starts a4l-broker.service.
SYSTEMD_SERVICE:${PN} = "${@bb.utils.contains('PACKAGECONFIG', 'systemd-units', 'a4l-broker.socket', '', d)}"
