# SPDX-License-Identifier: MIT

SUMMARY = "a4l and what it needs on the target to run an Android app"
DESCRIPTION = "\
    packagegroup-a4l is the a4l executable and the AOSP-built runtime it runs \
    apps on. packagegroup-a4l-services is the host daemons that a4l's service \
    backends talk to over D-Bus, chosen with A4L_SERVICES."
HOMEPAGE = "https://github.com/android-4-linux/a4l"
BUGTRACKER = "https://github.com/android-4-linux/a4l/issues"
SECTION = "base"

inherit packagegroup

# The runtime is architecture-specific, and the services follow DISTRO_FEATURES.
PACKAGE_ARCH = "${TUNE_PKGARCH}"

PACKAGES = "${PN} ${PN}-services"

RDEPENDS:${PN} = "\
    a4l \
    a4l-aosp-runtime \
"

# The host daemons a4l's service backends talk to. a4l links none of them: it
# looks for each on D-Bus when an app starts, and an Android API whose daemon
# is absent answers "none" (no adapter, no network, no battery). So these are
# a product decision, and A4L_SERVICES is the list of what to install:
#
#   bluetooth       bluez5: android.bluetooth
#   zeroconf        avahi-daemon: android.net.nsd
#   battery         upower: BatteryManager
#   power-profiles  power-profiles-daemon: PowerManager's power-save mode
#   storage         udisks2: removable volumes in StorageManager
#   location        geoclue: LocationManager, from GeoClue2 while gpsd has
#                   no fix (a4l's default source, "auto"); with systemd and
#                   pam also a4l-geoclue, the agent GeoClue2 waits for
#   gpsd            gpsd: LocationManager from a GNSS receiver; the default
#                   source uses it first
#   portal          xdg-desktop-portal: open a link or a mail in the desktop's
#                   handler, the file chooser behind an app's Open and Save
#                   As, the dark/light setting, device permissions. It
#                   needs a backend for the desktop in use, which is not chosen
#                   here (xdg-desktop-portal-gtk, -wlr, ...)
#   keyring         a4l-keyring: AndroidKeyStore keys that persist; meta-gnome
#   pipewire        pipewire and wireplumber: audio with ACL_AUDIO=pipewire;
#                   meta-multimedia, and a4l's "pipewire" PACKAGECONFIG
#   modem           modemmanager: TelephonyManager, calls and SMS from the
#                   host's mobile modem; meta-oe, in the default when meta-oe
#                   is in the build. Without it an app is told there is no
#                   SIM and no service.
#   networkmanager, connman   see below
#
# Network state (ConnectivityManager, WifiManager) comes from the daemon that
# already runs the device's network: ConnMan, NetworkManager or
# systemd-networkd, the first found in that order. The default installs none:
# an image has one, and two fight over the interfaces. systemd-networkd is part
# of systemd. Only NetworkManager tells an app about Wi-Fi (SSID, signal); name
# it or connman here only if the image has no other choice made.
#
# udisks2 and xdg-desktop-portal need "polkit" in DISTRO_FEATURES, so they are
# in the default only then. Notifications need a notification daemon on the
# session bus (org.freedesktop.Notifications), which is the shell's.
A4L_SERVICES ?= "\
    ${@bb.utils.filter('DISTRO_FEATURES', 'bluetooth zeroconf', d)} \
    battery location \
    ${@bb.utils.contains('DISTRO_FEATURES', 'polkit', 'storage portal', '', d)} \
    ${@bb.utils.contains('BBFILE_COLLECTIONS', 'gnome-layer', 'keyring', '', d)} \
    ${@bb.utils.contains('BBFILE_COLLECTIONS', 'openembedded-layer', 'modem', '', d)} \
"

A4L_SERVICE_PKGS[bluetooth] = "bluez5"
A4L_SERVICE_PKGS[zeroconf] = "avahi-daemon"
A4L_SERVICE_PKGS[battery] = "upower"
A4L_SERVICE_PKGS[power-profiles] = "power-profiles-daemon"
A4L_SERVICE_PKGS[storage] = "udisks2"
A4L_SERVICE_PKGS[location] = "geoclue ${@bb.utils.contains('DISTRO_FEATURES', 'systemd pam', 'a4l-geoclue', '', d)}"
A4L_SERVICE_PKGS[gpsd] = "gpsd"
A4L_SERVICE_PKGS[portal] = "xdg-desktop-portal"
A4L_SERVICE_PKGS[keyring] = "a4l-keyring"
A4L_SERVICE_PKGS[pipewire] = "pipewire wireplumber"
A4L_SERVICE_PKGS[modem] = "modemmanager"
A4L_SERVICE_PKGS[networkmanager] = "networkmanager"
A4L_SERVICE_PKGS[connman] = "connman"

def a4l_service_pkgs(d):
    known = d.getVarFlags('A4L_SERVICE_PKGS') or {}
    pkgs = []
    for s in (d.getVar('A4L_SERVICES') or '').split():
        if s not in known:
            bb.fatal("A4L_SERVICES: unknown service '%s' (known: %s)" % (s, ' '.join(sorted(known))))
        pkgs += d.expand(known[s]).split()
    return ' '.join(pkgs)

RDEPENDS:${PN}-services = "${@a4l_service_pkgs(d)}"
RRECOMMENDS:${PN} = "${PN}-services"
