# SPDX-License-Identifier: MIT

SUMMARY = "Skia at the commit a4l is pinned to, as a static prefix"
DESCRIPTION = "\
    a4l links one Skia build, pinned in its third_party/skia/METADATA (chrome/m150), \
    and takes it as a prefix of headers and static archives through -Dskia_prefix. \
    This recipe runs Skia's GN build with the arguments of wayland-cxx-scanner's \
    scripts/build-skia.sh, which is the recipe a4l names, and installs that prefix \
    at ${libdir}/a4l-skia. Nothing from it is installed on the target."
HOMEPAGE = "https://skia.org"
BUGTRACKER = "https://issues.skia.org"
SECTION = "graphics"
CVE_PRODUCT = "google:skia"

# Skia and the third-party libraries it is built with here (the bundled ones,
# not the system's): libpng, libjpeg-turbo, libwebp, zlib, expat, HarfBuzz,
# ICU, the DNG SDK, piex, wuffs and the Vulkan memory allocator.
LICENSE = "BSD-3-Clause & Libpng & IJG & Zlib & MIT & Unicode-3.0 & Apache-2.0 & Adobe-DNG-SDK"
LIC_FILES_CHKSUM = "\
    file://LICENSE;md5=822f02cc7736281816581cd064afbb1c \
    file://third_party/externals/dng_sdk/LICENSE;md5=5fa3cae4b8f96acc19a8e3ce5caf28c8 \
"
NO_GENERIC_LICENSE[Adobe-DNG-SDK] = "third_party/externals/dng_sdk/LICENSE"

# EGL and GLES headers for the GL backend (skia_use_gl, skia_use_egl). The
# Vulkan headers are Skia's own.
DEPENDS = "\
    fontconfig \
    freetype \
    gn-native \
    ninja-native \
    virtual/egl \
    virtual/libgles2 \
"

# The Skia commit is third_party/skia/METADATA `sha` in a4l. The others are
# the entries of Skia's DEPS at that commit that this configuration compiles;
# tools/git-sync-deps would fetch all of DEPS, and needs the network.
EXT = "${BB_GIT_DEFAULT_DESTSUFFIX}/third_party/externals"
SRC_URI = "\
    git://skia.googlesource.com/skia.git;protocol=https;branch=chrome/m150;name=skia \
    git://android.googlesource.com/platform/external/dng_sdk.git;protocol=https;nobranch=1;name=dng-sdk;destsuffix=${EXT}/dng_sdk \
    git://chromium.googlesource.com/external/github.com/libexpat/libexpat.git;protocol=https;nobranch=1;name=expat;destsuffix=${EXT}/expat \
    git://chromium.googlesource.com/external/github.com/harfbuzz/harfbuzz.git;protocol=https;nobranch=1;name=harfbuzz;destsuffix=${EXT}/harfbuzz \
    git://chromium.googlesource.com/chromium/deps/icu.git;protocol=https;nobranch=1;name=icu;destsuffix=${EXT}/icu \
    git://chromium.googlesource.com/chromium/deps/libjpeg_turbo.git;protocol=https;nobranch=1;name=libjpeg-turbo;destsuffix=${EXT}/libjpeg-turbo \
    git://skia.googlesource.com/third_party/libpng.git;protocol=https;nobranch=1;name=libpng;destsuffix=${EXT}/libpng \
    git://chromium.googlesource.com/webm/libwebp.git;protocol=https;nobranch=1;name=libwebp;destsuffix=${EXT}/libwebp \
    git://android.googlesource.com/platform/external/piex.git;protocol=https;nobranch=1;name=piex;destsuffix=${EXT}/piex \
    git://chromium.googlesource.com/external/github.com/GPUOpen-LibrariesAndSDKs/VulkanMemoryAllocator;protocol=https;nobranch=1;name=vma;destsuffix=${EXT}/vulkanmemoryallocator \
    git://skia.googlesource.com/external/github.com/google/wuffs-mirror-release-c.git;protocol=https;nobranch=1;name=wuffs;destsuffix=${EXT}/wuffs \
    git://chromium.googlesource.com/chromium/src/third_party/zlib;protocol=https;nobranch=1;name=zlib;destsuffix=${EXT}/zlib \
"
SRCREV_FORMAT = "skia"
SRCREV_skia = "59690b53c2d37dd7a3dc7cc8e5718384f51ca200"
SRCREV_dng-sdk = "dbe0a676450d9b8c71bf00688bb306409b779e90"
SRCREV_expat = "6154446fccefbf3ca644894f598969113b0c7bcd"
SRCREV_harfbuzz = "9cb1fee51069b206effb4736e443b038d230789d"
SRCREV_icu = "364118a1d9da24bb5b770ac3d762ac144d6da5a4"
SRCREV_libjpeg-turbo = "e14cbfaa85529d47f9f55b0f104a579c1061f9ad"
SRCREV_libpng = "d5515b5b8be3901aac04e5bd8bd5c89f287bcd33"
SRCREV_libwebp = "845d5476a866141ba35ac133f856fa62f0b7445f"
SRCREV_piex = "bb217acdca1cc0c16b704669dd6f91a1b509c406"
SRCREV_vma = "a6bfc237255a6bac1513f7c1ebde6d8aed6b5191"
SRCREV_wuffs = "e3f919ccfe3ef542cfc983a82146070258fb57f8"
SRCREV_zlib = "646b7f569718921d7d4b5b8e22572ff6c76f2596"

inherit pkgconfig python3native features_check

REQUIRED_DISTRO_FEATURES = "opengl"

# Skia supports clang; its optimized paths are written for it. The C++ runtime
# stays the distribution's (libstdc++ by default), which is the one a4l links.
TOOLCHAIN = "clang"

COMPATIBLE_HOST = "(x86_64|aarch64).*-linux"

B = "${WORKDIR}/build"

SKIA_PREFIX = "${libdir}/a4l-skia"

def a4l_skia_cpu(d):
    arch = d.getVar('TARGET_ARCH')
    return {'aarch64': 'arm64', 'x86_64': 'x64'}.get(arch, arch)

# A GN list of strings, with the quotes escaped for the double-quoted shell
# word GN_ARGS is passed in.
def a4l_gn_list(d, flags):
    return '[' + ','.join('\\"%s\\"' % f for f in flags.split()) + ']'

# GN does not take CFLAGS. The archives end up in the a4l executable, so they
# get the distribution's stack protector and fortify flags, where it has any.
# Not lcl_maybe_fortify itself: it carries the distribution's -O level, and
# Skia's official build sets its own.
SKIA_HARDENING = "${@d.getVar('SECURITY_STACK_PROTECTOR') or ''} ${@'-D_FORTIFY_SOURCE=2' if 'FORTIFY' in (d.getVar('lcl_maybe_fortify') or '') else ''}"
SKIA_CC_FLAGS = "${HOST_CC_ARCH}${TOOLCHAIN_OPTIONS} ${DEBUG_PREFIX_MAP} ${SKIA_HARDENING} -fPIC -DEGL_NO_X11 -DMESA_EGL_NO_X11_HEADERS"
SKIA_LD_FLAGS = "${HOST_CC_ARCH}${TOOLCHAIN_OPTIONS}"

# wayland-cxx-scanner scripts/build-skia.sh GN_ARGS, with the cross toolchain.
# FreeType and fontconfig are the system's, as in that script.
GN_ARGS = "\
    target_os=\"linux\" target_cpu=\"${@a4l_skia_cpu(d)}\" \
    cc=\"${HOST_PREFIX}clang\" cxx=\"${HOST_PREFIX}clang++\" ar=\"${HOST_PREFIX}llvm-ar\" \
    is_official_build=true is_component_build=false is_debug=false \
    skia_use_system_harfbuzz=false skia_use_system_icu=false \
    skia_use_system_libpng=false skia_use_system_libjpeg_turbo=false \
    skia_use_system_libwebp=false skia_use_system_zlib=false \
    skia_use_system_expat=false \
    skia_system_freetype2_include_path=\"${STAGING_INCDIR}/freetype2\" \
    skia_use_x11=false \
    skia_use_gl=true skia_use_vulkan=true skia_use_egl=true \
    skia_use_icu=true skia_use_harfbuzz=true \
    skia_enable_skparagraph=true \
    skia_enable_svg=false skia_enable_pdf=false skia_enable_skottie=false \
    extra_cflags=${@a4l_gn_list(d, d.getVar('SKIA_CC_FLAGS'))} \
    extra_asmflags=${@a4l_gn_list(d, d.getVar('SKIA_LD_FLAGS'))} \
    extra_ldflags=${@a4l_gn_list(d, d.getVar('SKIA_LD_FLAGS'))} \
"

do_configure[cleandirs] = "${B}"
do_configure() {
    gn gen ${B} --root=${S} --args="${GN_ARGS}"
}

do_compile[progress] = "outof:^\[(\d+)/(\d+)\]\s+"
do_compile() {
    ninja -C ${B} ${PARALLEL_MAKE} skia skparagraph skshaper skunicode_core skunicode_icu
}

# The layout build-skia.sh installs: Skia's headers include each other as
# "include/core/..." and "modules/<m>/include/...", and public module headers
# include private ones under src/, so src/ ships its headers.
do_install() {
    p=${D}${SKIA_PREFIX}
    install -d $p/lib $p/modules/skcms/src
    cp -R --no-preserve=ownership ${S}/include $p/
    cd ${S}
    find src -name '*.h' | cpio -pdm --quiet $p
    for m in skparagraph skshaper skunicode; do
        if [ -d modules/$m/include ]; then
            install -d $p/modules/$m
            cp -R --no-preserve=ownership modules/$m/include $p/modules/$m/
        fi
        if [ -d modules/$m/src ]; then
            find modules/$m/src -name '*.h' | cpio -pdm --quiet $p
        fi
    done
    install -m 0644 modules/skcms/skcms.h $p/modules/skcms/
    install -m 0644 modules/skcms/src/*.h $p/modules/skcms/src/
    install -m 0644 ${B}/*.a $p/lib/
    # cpio keeps the build user as owner.
    chown -R root:root $p
    chmod -R u=rwX,go=rX $p
}

FILES:${PN}-staticdev += "${SKIA_PREFIX}/lib/*.a"
FILES:${PN}-dev += "${SKIA_PREFIX}"
ALLOW_EMPTY:${PN} = "1"
