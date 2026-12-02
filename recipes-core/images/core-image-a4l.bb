# SPDX-License-Identifier: MIT

SUMMARY = "A Weston image that runs Android apps with a4l"
DESCRIPTION = "\
    core-image-weston's base with a4l, the AOSP-built runtime it runs apps on \
    and the host daemons its service backends use (packagegroup-a4l). Copy an \
    APK to the target and start it from the Weston session with \
    `a4l-run app.apk --present`."
HOMEPAGE = "https://github.com/android-4-linux/a4l"
BUGTRACKER = "https://github.com/android-4-linux/a4l/issues"
SECTION = "images"

# Like core-image-weston, without its GTK demo: a compositor, a terminal to
# start an app from, and ssh to copy an APK over.
IMAGE_FEATURES += "splash package-management ssh-server-dropbear hwcodecs weston"

LICENSE = "MIT"

inherit core-image features_check

# a4l-aosp-runtime needs A4L_AOSP_RUNTIME_DIR; until it is set that recipe is
# skipped and this image cannot be built. See the layer's README.
CORE_IMAGE_BASE_INSTALL += "packagegroup-a4l"

# wayland for Weston and a4l; vulkan and opengl for a4l's default present and
# GL paths; pam because weston-init starts Weston in a user session, which is
# also the session a4l's session-bus backends and keyring run in.
REQUIRED_DISTRO_FEATURES = "wayland vulkan opengl pam"

# Room for APKs and their data: an app's files, and the code ART compiles for
# it, live in the user's home directory. 1 GiB, in KiB.
IMAGE_ROOTFS_EXTRA_SPACE:append = " + 1048576"

# ART asks for a 512 MB heap, and the WebView is large.
QB_MEM = "-m 2048"
