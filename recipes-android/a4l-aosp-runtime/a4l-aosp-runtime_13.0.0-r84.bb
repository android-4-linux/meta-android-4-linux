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
# An arm64 runtime adds what its dex2oat64 links; see LIC_FILES_CHKSUM below.
LICENSE:append:aarch64 = " & ISC & OpenSSL & PD & SunPro & Zlib"
LIC_FILES_CHKSUM = "\
    file://licenses/art.NOTICE;md5=4ab100ff2ca243683b3bea325bb81d3f \
    file://licenses/bionic-libc.NOTICE;md5=9f192bf8aa807ce94c8bbc38e7a4df26 \
    file://licenses/libcore.NOTICE;md5=96f3f6e5085d7ec8eba5fcff553dfb9b \
    file://licenses/frameworks-base.NOTICE;md5=6e944c6e89aae013d84539db125275ba \
    file://licenses/external-conscrypt.NOTICE;md5=667ae490513652362c1a2c609fea2b8d \
    file://licenses/external-icu.NOTICE;md5=63752c57bd0b365c9af9f427ef79c819 \
    file://licenses/external-roboto-fonts.NOTICE;md5=3b83ef96387f14655fc854ddc3c6bd57 \
"
# An arm64 runtime also has art/bin/dex2oat64, AOSP's static dex2oats for
# linux_bionic arm64 (a4l PR #665), and the notices of what it links:
# BoringSSL (OpenSSL and ISC), bionic's libm (BSD and SunPro), libc++, lz4,
# the LZMA SDK (public domain), VIXL and zlib.
LIC_FILES_CHKSUM:append:aarch64 = "\
    file://licenses/bionic-libm.NOTICE;md5=3405538b88a7de023b310b621915b217 \
    file://licenses/external-boringssl.NOTICE;md5=9b082148f9953258347788edb83e401b \
    file://licenses/external-libcxx.NOTICE;md5=7b3a0e1b99822669d630011defe9bfd9 \
    file://licenses/external-libcxxabi.NOTICE;md5=5b2821cbe8fd0f576085ad7b006f432a \
    file://licenses/external-lz4-lib.NOTICE;md5=ebc2ea4814a64de7708f1571904b32cc \
    file://licenses/external-lzma.NOTICE;md5=f674f0d130de10683e9761e84871d546 \
    file://licenses/external-vixl.NOTICE;md5=4f6ff711edb2b2454e35db595cda179c \
    file://licenses/external-zlib.NOTICE;md5=f09575dbfb09420642318b413159496f \
"

DEPENDS = "ca-certificates-native openssl-native patchelf-native"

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

    # The runtime's art/bin programs (dex2oat64, which compiles an installed
    # app's code, and dalvikvm64) name the loader of the machine they were
    # built for. An x86-64 runtime's ask for /lib64/ld-linux-x86-64.so.2, and
    # an image with usrmerge has no /lib64, so the kernel finds no loader and
    # they do not start. Each is given the image's own loader; a static one
    # (an arm64 runtime's dex2oat64) has none and is left as it is.
    for b in $r/art/bin/*; do
        [ -f "$b" ] || continue
        interp=$(patchelf --print-interpreter "$b" 2>/dev/null) || continue
        loader=${base_libdir}/$(basename "$interp")
        [ -e "${STAGING_DIR_HOST}$loader" ] ||
            bbfatal "$b asks for $interp, and the target's glibc has no $loader"
        [ "$interp" = "$loader" ] || patchelf --set-interpreter "$loader" "$b"
    done

    # The fonts are checked by a4l_check_fonts, after this.

    # For an image whose kernel has no user namespaces: the same tree at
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
           -e 's|@bindir@|${bindir}|' ${D}${bindir}/a4l-run
}

# The faces system/etc/fonts.xml names. The tarball's fonts.xml is the one the
# AOSP target builds: 205 of the 208 files in system/fonts, about 75 MB. A face
# can be on the line after its <font> tag, so the file is read as XML.
def a4l_fonts_named(path):
    import xml.etree.ElementTree as ET
    root = ET.parse(path).getroot()
    names = {(f.text or '').strip() for f in root.iter('font')} - {''}
    sans = any(f.get('name') == 'sans-serif' for f in root.iter('family'))
    return sorted(names), sans

# The framework and a native engine's Skia take the families from
# /system/etc/fonts.xml and each face it names from /system/fonts; a face that
# is named and missing is a family with no glyphs, and for sans-serif that is
# every default text. Refuse a tree where that would happen.
python a4l_check_fonts() {
    import os
    r = d.getVar('D') + d.getVar('A4L_RUNTIME_DIR')
    fx = os.path.join(r, 'system/etc/fonts.xml')
    if not os.path.isfile(fx):
        bb.fatal('the tarball has no system/etc/fonts.xml')
    names, sans = a4l_fonts_named(fx)
    if not sans:
        bb.fatal('system/etc/fonts.xml has no sans-serif family')
    for name in names:
        if os.path.basename(name) != name:
            bb.fatal('system/etc/fonts.xml names %s, which is not a file name' % name)
        p = os.path.join(r, 'system/fonts', name)
        if not os.path.isfile(p) or os.path.getsize(p) == 0:
            bb.fatal('system/etc/fonts.xml names %s, which is missing or empty in system/fonts' % name)
}
a4l_check_fonts[doc] = "Checks that system/etc/fonts.xml has sans-serif and that every face it names is installed"
do_install[postfuncs] += "a4l_check_fonts"

# -fonts-core is fonts.xml and every face it names, so text draws in every
# family the list offers whatever else an image leaves out.
python populate_packages:prepend() {
    rd = d.getVar('A4L_RUNTIME_DIR')
    names, _ = a4l_fonts_named(d.getVar('PKGD') + rd + '/system/etc/fonts.xml')
    files = [rd + '/system/etc/fonts.xml'] + [rd + '/system/fonts/' + n for n in names]
    d.setVar('FILES:%s-fonts-core' % d.getVar('PN'), ' '.join(files))
}

# How the installed tree gets to /system, where Android code looks for its
# fonts (and to /fonts and /apex/com.android.tzdata). Without it an app draws
# no text and a WebView app crashes.
#
#   (default)     a4l makes /system for the app in a root of its own, when the
#                 machine has none. As a user other than root it needs
#                 unprivileged user namespaces in the kernel.
#   rootfs-links  the root file system has /system, /fonts and /apex as links
#                 to the tree, and a4l makes nothing. For a kernel without
#                 user namespaces.
#   bubblewrap    installs bwrap, which a4l-run uses for ACL_SANDBOX_UID: the
#                 app under another uid. Not needed for /system.
#
# No DISTRO_FEATURE says whether the kernel has unprivileged user namespaces
# (it is CONFIG_USER_NS and a sysctl). A distro sets the PACKAGECONFIG with
# PACKAGECONFIG:pn-a4l-aosp-runtime.
PACKAGECONFIG ??= ""
PACKAGECONFIG[bubblewrap] = ",,,bubblewrap"
PACKAGECONFIG[rootfs-links] = ",,,${PN}-rootfs-links"

# -fonts-extra is the rest of system/fonts, the faces fonts.xml does not name
# (the clock face, and Droid Sans as two links: a few KB). -fonts-core's FILES
# is set in populate_packages.
PACKAGES = "${PN}-webview ${PN}-rootfs-links ${PN}-fonts-core ${PN}-fonts-extra ${PN}"
FILES:${PN}-webview += "${A4L_RUNTIME_DIR}/webview"
FILES:${PN}-rootfs-links += "/system /fonts /apex"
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
