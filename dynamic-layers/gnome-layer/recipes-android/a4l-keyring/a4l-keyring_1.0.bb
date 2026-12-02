# SPDX-License-Identifier: MIT

SUMMARY = "An unlocked Secret Service keyring for a4l's AndroidKeyStore"
DESCRIPTION = "\
    a4l keeps an app's AndroidKeyStore keys in the user's keyring through the \
    freedesktop Secret Service. libsecret is only the client: without a provider \
    on the session bus, or with its keyring locked, a4l keeps keys in memory and \
    they are gone when the app exits. This installs gnome-keyring as the provider \
    and a systemd user unit that starts it with the login keyring unlocked, as \
    a4l's docs/pi-keyring.md describes."
HOMEPAGE = "https://github.com/android-4-linux/a4l"
BUGTRACKER = "https://github.com/android-4-linux/a4l/issues"
SECTION = "base"

# The two files are this layer's and say so on their second line.
LICENSE = "MIT"
LIC_FILES_CHKSUM = "\
    file://a4l-keyring-unlock;beginline=2;endline=2;md5=b2dccaa94b3629a08bfb4f983cad6f89 \
    file://a4l-keyring.service;beginline=1;endline=1;md5=b2dccaa94b3629a08bfb4f983cad6f89 \
"

SRC_URI = "\
    file://a4l-keyring-unlock \
    file://a4l-keyring.service \
"

S = "${UNPACKDIR}"

inherit allarch systemd features_check

# The unit is a user unit: it needs a systemd user session with its bus.
REQUIRED_DISTRO_FEATURES = "systemd pam"

do_configure[noexec] = "1"
do_compile[noexec] = "1"

do_install() {
    install -D -m 0755 ${UNPACKDIR}/a4l-keyring-unlock ${D}${bindir}/a4l-keyring-unlock
    install -D -m 0644 ${UNPACKDIR}/a4l-keyring.service ${D}${systemd_user_unitdir}/a4l-keyring.service
    sed -i -e 's|@bindir@|${bindir}|' ${D}${systemd_user_unitdir}/a4l-keyring.service
}

# Found in the user unit directory, so systemd.bbclass enables it for users.
SYSTEMD_SERVICE:${PN} = "a4l-keyring.service"

FILES:${PN} += "${systemd_user_unitdir}"

RDEPENDS:${PN} = "gnome-keyring"
