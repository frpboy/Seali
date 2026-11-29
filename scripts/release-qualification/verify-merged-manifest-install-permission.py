#!/usr/bin/env python3
"""Verify the install-unknown-apps declaration on the MERGED manifests.

The sideload updater and the onboarding "Installing updates" step run on the
generic flavor, so its merged manifest must declare REQUEST_INSTALL_PACKAGES
and REQUEST_IGNORE_BATTERY_OPTIMIZATIONS (per-app battery question).
The Play flavor must never declare it (nor MANAGE_EXTERNAL_STORAGE or REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).

Run after :app:processGenericDebugMainManifest :app:processPlayDebugMainManifest.
Every candidate manifest found for a variant is checked; zero candidates for
a variant fails closed. Prints each manifest's uses-permission list.
"""
import glob
import sys
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
INSTALL = "android.permission.REQUEST_INSTALL_PACKAGES"
ALL_FILES = "android.permission.MANAGE_EXTERNAL_STORAGE"
BATTERY = "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"


def candidates(variant):
    out = []
    for base in ("merged_manifest", "merged_manifests"):
        out += glob.glob(f"app/build/intermediates/{base}/{variant}/*/AndroidManifest.xml")
        out += glob.glob(f"app/build/intermediates/{base}/{variant}/AndroidManifest.xml")
    return sorted(set(out))


def perms(path):
    root = ET.parse(path).getroot()
    return sorted(e.attrib.get(ANDROID + "name", "") for e in root.findall("uses-permission"))


def main():
    failed = False
    for variant, must_have in (("genericDebug", True), ("playDebug", False)):
        found = candidates(variant)
        if not found:
            print(f"FAIL {variant}: no merged manifest found")
            failed = True
            continue
        for path in found:
            p = perms(path)
            print(f"{variant} {path}")
            for name in p:
                print("  uses-permission", name)
            if must_have and (INSTALL not in p or BATTERY not in p):
                print(f"FAIL {variant}: {INSTALL} and {BATTERY} must both be declared")
                failed = True
            if not must_have and (INSTALL in p or ALL_FILES in p or BATTERY in p):
                print(f"FAIL {variant}: Play manifest must not declare install, all-files or battery-exemption permission")
                failed = True
    if failed:
        sys.exit(1)
    print("OK merged manifests: generic declares install permission, play excludes it")


if __name__ == "__main__":
    main()
