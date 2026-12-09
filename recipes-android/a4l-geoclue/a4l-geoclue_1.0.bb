# SPDX-License-Identifier: MIT

SUMMARY = "A GeoClue2 agent and a4l's GeoClue2 permission"
DESCRIPTION = "\
    GeoClue2 holds each new client at Manager.GetClient until a location \
    agent of the client's user registers. A desktop shell is that agent; a \
    board that boots to a bare compositor has none, and a4l gets no location \
    from GeoClue2 there. This runs GeoClue's demo agent in every user's \
    session and allows a4l's DesktopId, as a4l's docs/pi-location.md \
    describes."
HOMEPAGE = "https://github.com/android-4-linux/a4l"
BUGTRACKER = "https://github.com/android-4-linux/a4l/issues"
SECTION = "base"

# The two files are this layer's and say so on their first line.
LICENSE = "MIT"
LIC_FILES_CHKSUM = "\
    file://a4l-geoclue-agent.service;beginline=1;endline=1;md5=b2dccaa94b3629a08bfb4f983cad6f89 \
    file://90-a4l.conf;beginline=1;endline=1;md5=b2dccaa94b3629a08bfb4f983cad6f89 \
"

SRC_URI = "\
    file://a4l-geoclue-agent.service \
    file://90-a4l.conf \
"

S = "${UNPACKDIR}"

inherit allarch systemd features_check

# The unit is a user unit: it needs a systemd user session.
REQUIRED_DISTRO_FEATURES = "systemd pam"

do_configure[noexec] = "1"
do_compile[noexec] = "1"

do_install() {
    install -D -m 0644 ${UNPACKDIR}/a4l-geoclue-agent.service \
        ${D}${systemd_user_unitdir}/a4l-geoclue-agent.service
    sed -i -e 's|@libexecdir@|${libexecdir}|' ${D}${systemd_user_unitdir}/a4l-geoclue-agent.service
    install -D -m 0644 ${UNPACKDIR}/90-a4l.conf ${D}${sysconfdir}/geoclue/conf.d/90-a4l.conf
}

# Found in the user unit directory, so systemd.bbclass enables it for users.
SYSTEMD_SERVICE:${PN} = "a4l-geoclue-agent.service"

FILES:${PN} += "${systemd_user_unitdir}"

# geoclue installs the agent, built with its "agent" PACKAGECONFIG (the default).
RDEPENDS:${PN} = "geoclue"
