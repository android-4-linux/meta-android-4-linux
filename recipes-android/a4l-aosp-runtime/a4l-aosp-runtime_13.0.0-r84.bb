# SPDX-License-Identifier: MIT

SUMMARY = "ART, the Android framework and the bionic runtime a4l runs apps on"
DESCRIPTION = "\
    What a4l needs at run time and Yocto cannot build: host ART, the framework \
    boot jars, a4l's own dex jars and JNI libraries, and the bionic linker and \
    libraries, all built in an AOSP tree at android-13.0.0_r84. This recipe \
    packages a tarball staged from that tree with \
    scripts/a4l-stage-aosp-runtime.sh, and adds a CA store and the a4l-run \
    launcher."
HOMEPAGE = "https://github.com/android-4-linux/a4l"
BUGTRACKER = "https://github.com/android-4-linux/a4l/issues"
SECTION = "graphics"

# What AOSP's host ART, framework and bionic are under, in the main. The
# tarball is prebuilt and carries the notices of the projects most of it comes
# from (licenses/), not of every one: whoever ships an image with it has to
# go by the AOSP tree it was built in. With --webview it also holds AOSP's
# prebuilt Chromium WebView.
LICENSE = "Apache-2.0 & BSD-2-Clause & BSD-3-Clause & MIT & Unicode-3.0 & OFL-1.1"
LIC_FILES_CHKSUM = "\
    file://licenses/art.NOTICE;md5=4ab100ff2ca243683b3bea325bb81d3f \
    file://licenses/bionic-libc.NOTICE;md5=9f192bf8aa807ce94c8bbc38e7a4df26 \
    file://licenses/libcore.NOTICE;md5=96f3f6e5085d7ec8eba5fcff553dfb9b \
    file://licenses/frameworks-base.NOTICE;md5=6e944c6e89aae013d84539db125275ba \
    file://licenses/external-conscrypt.NOTICE;md5=667ae490513652362c1a2c609fea2b8d \
    file://licenses/external-icu.NOTICE;md5=63752c57bd0b365c9af9f427ef79c819 \
    file://licenses/external-roboto-fonts.NOTICE;md5=3b83ef96387f14655fc854ddc3c6bd57 \
"

DEPENDS = "ca-certificates-native openssl-native"

# "1": refuse a tarball staged from another a4l commit than A4L_SRCREV. a4l's
# dex jars call natives the executable registers, and the two change together.
A4L_AOSP_RUNTIME_STRICT ?= "1"

# The tarball is prebuilt code that the image runs, and bitbake checks no
# checksum of a file:// source. Set this to the sha256 the staging script
# printed, per architecture (A4L_AOSP_RUNTIME_SHA256:aarch64 = "..."), and a
# tarball that is not the one you staged is refused.
A4L_AOSP_RUNTIME_SHA256 ?= ""
A4L_AOSP_RUNTIME_TARBALL = "${A4L_AOSP_RUNTIME_DIR}/a4l-aosp-runtime-${TARGET_ARCH}.tar.zst"

# Without a tarball there is nothing to build, and the reason should be what
# bitbake prints for anything that asks for this recipe. Skipping it at parse
# time does that, and only anonymous Python can.
# nooelint: oelint.task.noanonpython
python () {
    if not d.getVar('A4L_AOSP_RUNTIME_DIR'):
        raise bb.parse.SkipRecipe(
            "A4L_AOSP_RUNTIME_DIR is not set: stage a tarball with "
            "meta-android-4-linux/scripts/a4l-stage-aosp-runtime.sh and point it at the directory")
}

SRC_URI = "\
    file://${A4L_AOSP_RUNTIME_TARBALL};subdir=runtime \
    file://${A4L_AOSP_RUNTIME_DIR}/${A4L_BIONIC_OFFSETS} \
    file://a4l-run \
    file://a4l-cacerts \
"

S = "${UNPACKDIR}/runtime"

COMPATIBLE_HOST = "(x86_64|aarch64).*-linux"
COMPATIBLE_HOST:libc-musl = "null"

A4L_ISA = "${@{'aarch64': 'arm64'}.get(d.getVar('TARGET_ARCH'), d.getVar('TARGET_ARCH'))}"

do_configure[noexec] = "1"
do_compile[noexec] = "1"

do_install() {
    if [ -n "${A4L_AOSP_RUNTIME_SHA256}" ]; then
        echo "${A4L_AOSP_RUNTIME_SHA256}  ${A4L_AOSP_RUNTIME_TARBALL}" | sha256sum -c - ||
            bbfatal "${A4L_AOSP_RUNTIME_TARBALL} does not have the sha256 in A4L_AOSP_RUNTIME_SHA256"
    fi
    [ -f ${S}/MANIFEST ] || bbfatal "no MANIFEST in the tarball: not staged by a4l-stage-aosp-runtime.sh"
    m_layout=$(sed -n 's/^layout=//p' ${S}/MANIFEST)
    m_arch=$(sed -n 's/^arch=//p' ${S}/MANIFEST)
    m_rev=$(sed -n 's/^a4l_rev=//p' ${S}/MANIFEST)
    m_dirty=$(sed -n 's/^a4l_dirty=//p' ${S}/MANIFEST)
    m_image=$(sed -n 's/^boot_image=//p' ${S}/MANIFEST)
    m_prefix=$(sed -n 's/^prefix=//p' ${S}/MANIFEST)
    m_offsets=$(sed -n 's/^bionic_offsets_sha256=//p' ${S}/MANIFEST)
    [ "$m_layout" = 3 ] || bbfatal "tarball layout $m_layout, this recipe reads layout 3: stage it again"
    # a4l is compiled against the header beside the tarball, and builds an
    # app thread's bionic thread block from it. It has to be the layout of
    # the bionic in this tarball.
    echo "$m_offsets  ${UNPACKDIR}${A4L_AOSP_RUNTIME_DIR}/${A4L_BIONIC_OFFSETS}" | sha256sum -c - ||
        bbfatal "${A4L_AOSP_RUNTIME_DIR}/${A4L_BIONIC_OFFSETS} is not the header this tarball was staged with: stage it again"
    [ "$m_arch" = "${TARGET_ARCH}" ] || bbfatal "the tarball is for $m_arch, the target is ${TARGET_ARCH}"
    if [ "$m_rev" != "${A4L_SRCREV}" ]; then
        msg="the tarball was staged from a4l $m_rev, the a4l recipe builds ${A4L_SRCREV}"
        if [ "${A4L_AOSP_RUNTIME_STRICT}" = 1 ]; then
            bbfatal "$msg (stage it again from that commit, or set A4L_AOSP_RUNTIME_STRICT = \"0\")"
        fi
        bbwarn "$msg"
    fi
    if [ "$m_dirty" = yes ]; then
        bbwarn "the tarball was staged from an a4l checkout with uncommitted changes"
    fi
    # The boot image names every boot classpath jar by its path on the target.
    if [ "$m_image" = 1 ] && [ "$m_prefix" != "${A4L_RUNTIME_DIR}" ]; then
        bbfatal "the boot image was built for $m_prefix, A4L_RUNTIME_DIR is ${A4L_RUNTIME_DIR}"
    fi

    r=${D}${A4L_RUNTIME_DIR}
    install -d $r
    cp -R --no-preserve=ownership ${S}/. $r/

    # Fonts. The framework and a native engine's Skia take the families from
    # /system/etc/fonts.xml and each face it names from /system/fonts; a face
    # that is named and missing is a family with no glyphs, and for sans-serif
    # that is every default text. Refuse a tree where that would happen, and
    # one whose named faces are not all in the package that is always
    # installed (A4L_FONTS_CORE).
    fx=$r/system/etc/fonts.xml
    [ -f $fx ] || bbfatal "the tarball has no system/etc/fonts.xml"
    grep -q '<family name="sans-serif"' $fx || bbfatal "system/etc/fonts.xml has no sans-serif family"
    for f in $(sed -n 's/.*<font[^>]*>\([^<]*\)<\/font>.*/\1/p' $fx | sort -u); do
        [ -s $r/system/fonts/$f ] || bbfatal "system/etc/fonts.xml names $f, which is missing or empty in system/fonts"
        case " ${A4L_FONTS_CORE} " in
            *" $f "*) ;;
            *) bbfatal "system/etc/fonts.xml names $f, which is not in A4L_FONTS_CORE" ;;
        esac
    done

    # For an image that cannot use the bubblewrap namespace: the same tree at
    # the paths Android code reads, as links in the root file system.
    ln -s ${A4L_RUNTIME_DIR}/system ${D}/system
    ln -s ${A4L_RUNTIME_DIR}/system/fonts ${D}/fonts
    install -d ${D}/apex
    ln -s ${A4L_RUNTIME_DIR}/art/com.android.tzdata ${D}/apex/com.android.tzdata

    # The CA store, in the layout conscrypt reads: one PEM per root, named by
    # the hash OpenSSL used before 1.0 (a4l tools/gen-cacerts.sh). Without it
    # every HTTPS connection an app makes is refused. The roots are the
    # ca-certificates recipe's, the ones the image itself trusts; built here
    # so that the store is there on a read-only root file system. a4l-cacerts
    # rewrites it on the target when the system's roots change. conscrypt
    # looks under $ANDROID_ROOT, which is art/; Dart and an app's own native
    # TLS look under /system, where a4l-run binds system/.
    certs=$r/system/etc/security/cacerts
    # A tarball staged with --cacerts has the staging machine's roots. The
    # image's are the ones to trust.
    rm -rf $certs
    install -d $certs
    find ${STAGING_DATADIR_NATIVE}/ca-certificates -name '*.crt' | sort | while read -r pem; do
        h=$(openssl x509 -subject_hash_old -noout -in "$pem") || continue
        i=0
        while [ -e $certs/$h.$i ]; do i=$(expr $i + 1); done
        openssl x509 -in "$pem" -out $certs/$h.$i
    done
    [ -n "$(ls $certs)" ] || bbfatal "no CA certificates found in ca-certificates-native"
    # The tarball has both of these as relative links. Absolute ones, so that
    # a4l-cacerts can replace the store's directory on the target.
    install -d $r/art/etc/security
    ln -sfn ${A4L_RUNTIME_DIR}/system/etc/security/cacerts $r/art/etc/security/cacerts
    # Skia's Android font manager and a WebView take faces from
    # $ANDROID_ROOT/fonts.
    ln -sfn ${A4L_RUNTIME_DIR}/system/fonts $r/art/fonts

    # A hook of update-ca-certificates; see the script.
    install -D -m 0755 ${UNPACKDIR}/a4l-cacerts ${D}${sysconfdir}/ca-certificates/update.d/a4l-cacerts
    sed -i -e 's|@A4L_RUNTIME_DIR@|${A4L_RUNTIME_DIR}|' ${D}${sysconfdir}/ca-certificates/update.d/a4l-cacerts

    install -D -m 0755 ${UNPACKDIR}/a4l-run ${D}${bindir}/a4l-run
    sed -i -e 's|@A4L_RUNTIME_DIR@|${A4L_RUNTIME_DIR}|' \
           -e 's|@bindir@|${bindir}|' \
           -e 's|@A4L_ISA@|${A4L_ISA}|' ${D}${bindir}/a4l-run
}

# The faces a4l's system/etc/fonts.xml (tools/aosp/fonts-min.xml) names:
# sans-serif and the default family, serif and monospace. They are in the main
# package's dependency, so text draws whatever else an image leaves out.
# do_install checks this list against the fonts.xml in the tarball.
A4L_FONTS_CORE ?= "RobotoStatic-Regular.ttf NotoSerif-Regular.ttf DroidSansMono.ttf"

def a4l_fonts_core_files(d):
    fonts = d.getVar('A4L_RUNTIME_DIR') + '/system/fonts/'
    return ' '.join(fonts + name for name in d.getVar('A4L_FONTS_CORE').split())

# How the installed tree gets to /system, where Android code looks for its
# fonts (and to /fonts and /apex/com.android.tzdata). Without one of these no
# app draws text.
#
#   bubblewrap    a4l-run binds it there in a namespace of the app's own, and
#                 the root file system has no Android paths in it. Needs
#                 unprivileged user namespaces in the kernel.
#   rootfs-links  the root file system has /system, /fonts and /apex as links
#                 to the tree, and a4l-run uses no namespace. For a kernel
#                 without user namespaces, or a product that does not want
#                 bubblewrap in the image.
#
# No DISTRO_FEATURE says whether the kernel has unprivileged user namespaces
# (it is CONFIG_USER_NS and a sysctl), so the choice is made here. A distro
# makes it with PACKAGECONFIG:pn-a4l-aosp-runtime. Both may be set: the links
# then win, and bubblewrap is there for ACL_SANDBOX_UID.
PACKAGECONFIG ??= "bubblewrap"
PACKAGECONFIG[bubblewrap] = ",,,bubblewrap"
PACKAGECONFIG[rootfs-links] = ",,,${PN}-rootfs-links"

# -fonts-extra is the rest of AOSP's system/fonts (other scripts, CJK, emoji:
# about 75 MB), which a4l falls back to for a glyph the core faces lack.
PACKAGES = "${PN}-webview ${PN}-rootfs-links ${PN}-fonts-core ${PN}-fonts-extra ${PN}"
FILES:${PN}-webview += "${A4L_RUNTIME_DIR}/webview"
FILES:${PN}-rootfs-links += "/system /fonts /apex"
FILES:${PN}-fonts-core += "\
    ${A4L_RUNTIME_DIR}/system/etc/fonts.xml \
    ${@a4l_fonts_core_files(d)} \
"
FILES:${PN}-fonts-extra += "${A4L_RUNTIME_DIR}/system/fonts"
FILES:${PN} += "${A4L_RUNTIME_DIR} ${sysconfdir}/ca-certificates/update.d/a4l-cacerts"
ALLOW_EMPTY:${PN}-webview = "1"

# ca-certificates: the system's own roots, which update-ca-certificates
# maintains and the a4l-cacerts hook follows; it brings the openssl command
# the hook uses. What a4l does on the host side of an app (GStreamer or FFmpeg
# fetching a stream) trusts those, not the Android store.
RDEPENDS:${PN} = "${PN}-fonts-core a4l ca-certificates"
RDEPENDS:${PN}-fonts-extra = "${PN}-fonts-core"
RDEPENDS:${PN}-rootfs-links = "${PN}"
RDEPENDS:${PN}-webview = "${PN}"
RRECOMMENDS:${PN} = "${PN}-fonts-extra ${PN}-webview"

# Prebuilt by another toolchain, stripped when staged, and half of it is for
# another C library: bionic's libraries must not be offered to, or resolved
# against, the image's own.
INHIBIT_PACKAGE_STRIP = "1"
INHIBIT_PACKAGE_DEBUG_SPLIT = "1"
INHIBIT_SYSROOT_STRIP = "1"
EXCLUDE_FROM_SHLIBS = "1"
# The two QA checks that cannot hold for it, for the same reason: the files
# are what Soong and dex2oat built, and a recipe cannot rebuild them to pass.
# ldflags: the .oat files of the boot image have no GNU_HASH section.
# file-rdeps: the bionic and ART libraries need each other by names (libc.so,
# libc++.so) that no package provides, by design.
# nooelint: oelint.vars.insaneskip
INSANE_SKIP:${PN} = "file-rdeps ldflags"
