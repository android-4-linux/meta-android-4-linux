#!/bin/sh
# SPDX-License-Identifier: MIT
#
# Lint, then format, what this layer holds: the recipes with oelint-adv, the
# shell scripts with shellcheck and shfmt. Run it from anywhere; it needs the
# three tools on PATH (pip install oelint-adv shellcheck-py shfmt-py).
#
# Usage: scripts/lint.sh [--fix]
#   --fix   let shfmt rewrite the shell scripts; without it, it prints a diff.
#           oelint-adv only reports: its own --fix fails on multi-line values
#           (IndexError in its multilineident rule, oelint-adv 9.x).
set -eu

cd "$(dirname "$0")/.."
shfmt_mode=-d
[ "${1:-}" = --fix ] && shfmt_mode=-w

sh_files="
    recipes-android/a4l-aosp-runtime/files/a4l-run
    recipes-android/a4l-aosp-runtime/files/a4l-cacerts
    dynamic-layers/gnome-layer/recipes-android/a4l-keyring/files/a4l-keyring-unlock
    scripts/lint.sh
"
bash_files="scripts/a4l-stage-aosp-runtime.sh"

# Two rules do not apply to any recipe here: nothing in the layer is built for
# the build machine or an SDK (BBCLASSEXTEND), and a4l has no CVE product name.
# shellcheck disable=SC2046
oelint-adv --release wrynose --quiet --nobackup \
    --constantmods=+.oelint-constants.json \
    --suppress oelint.var.bbclassextend \
    --suppress oelint.var.suggestedvar.CVE_PRODUCT \
    $(find . -name '*.bb' -o -name '*.bbappend' | sort)

# shellcheck disable=SC2086
shellcheck -s sh $sh_files
# shellcheck disable=SC2086
shellcheck $bash_files

# Formatting last, so that no fix above undoes it.
# shellcheck disable=SC2086
shfmt "$shfmt_mode" -ln posix -i 4 -ci $sh_files
# shellcheck disable=SC2086
shfmt "$shfmt_mode" -ln bash -i 4 -ci $bash_files
