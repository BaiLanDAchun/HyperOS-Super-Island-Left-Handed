#!/usr/bin/env python3
"""Check that an extracted miui.systemui.plugin APK still exposes every hook point.

Usage:
    pip install androguard
    python tools/verify_plugin.py miui.systemui.plugin.apk

Exit code 0 means every required class, method, field and constructor is present.
The script does not execute SystemUI code; it is an early warning for ROM updates.
"""

from __future__ import annotations

import sys
import zipfile

try:
    from androguard.core.dex import DEX
except ImportError:  # pragma: no cover - convenience message for end users
    print("androguard is required: pip install androguard", file=sys.stderr)
    raise SystemExit(2)


HELPER = "Lmiui/systemui/dynamicisland/window/content/helpers/DynamicIslandContentViewPhoneHelper;"
PARAMS = "Lmiui/systemui/dynamicisland/model/IslandContentViewCalculationParams;"
RESULT = "Lmiui/systemui/dynamicisland/model/IslandContentViewCalculationResult;"
BASE = "Lmiui/systemui/dynamicisland/window/content/DynamicIslandBaseContentView;"
UTILS = "Lmiui/systemui/dynamicisland/DynamicIslandUtils;"

# class -> methods (name, descriptor)
REQUIRED_METHODS: dict[str, list[tuple[str, str]]] = {
    HELPER: [
        ("calculateBigIslandWidth", f"({PARAMS}){RESULT}"),
    ],
    PARAMS: [
        ("getScreenWidth", "()I"),
        ("getSmallIslandViewWidth", "()I"),
        ("getSpace", "()I"),
        ("isRtl", "()Z"),
    ],
    RESULT: [
        ("getBigIslandViewWidth", "()I"),
        ("getBigIslandLeftWidth", "()I"),
        ("getBigIslandRightWidth", "()I"),
        ("getBigIslandX", "()I"),
        ("getBigIslandMarginWidth", "()I"),
        ("getBigIslandViewWidthHasSmallIsland", "()I"),
        ("getBigIslandLeftWidthHasSmallIsland", "()I"),
        ("getBigIslandRightWidthHasSmallIsland", "()I"),
        ("getBigIslandXHasSmallIsland", "()I"),
    ],
    BASE: [
        ("hasSmallIsland", "()Z"),
        ("getBigIslandX", "()I"),
        ("getBigIslandViewWidth", "()I"),
        ("computeBigIslandTx", "(IIII)F"),
        (
            "updateBigIslandLayoutWithAnim",
            "(Landroid/widget/FrameLayout;Landroid/widget/FrameLayout;"
            "Landroid/widget/LinearLayout;Landroid/widget/FrameLayout;"
            "Lmiui/systemui/dynamicisland/window/content/DynamicIslandContentView;Z)V",
        ),
    ],
    UTILS: [
        ("getScreenWidthOld", "(Landroid/content/Context;)I"),
    ],
}

# class -> fields
REQUIRED_FIELDS: dict[str, list[str]] = {
    BASE: ["bigIslandTransX"],
}

# class -> constructors
REQUIRED_CONSTRUCTORS: dict[str, list[str]] = {
    RESULT: ["(IIIIIIIII)V"],
}


def normalize(descriptor: str) -> str:
    """androguard pretty-prints descriptors with spaces; JVM descriptors have none."""
    return descriptor.replace(" ", "")


def main(arguments: list[str]) -> int:
    if len(arguments) != 2:
        print(__doc__.strip(), file=sys.stderr)
        return 2

    apk = arguments[1]
    found: dict[str, dict] = {}
    try:
        with zipfile.ZipFile(apk) as archive:
            for name in archive.namelist():
                if not name.endswith(".dex"):
                    continue
                dex = DEX(archive.read(name))
                for wanted in (*REQUIRED_METHODS, *REQUIRED_FIELDS, *REQUIRED_CONSTRUCTORS):
                    if wanted in found:
                        continue
                    clazz = dex.get_class(wanted)
                    if not clazz:
                        continue
                    methods = {
                        (method.get_name(), normalize(method.get_descriptor()))
                        for method in clazz.get_methods()
                    }
                    fields = {field.get_name() for field in clazz.get_fields()}
                    constructors = {
                        normalize(method.get_descriptor())
                        for method in clazz.get_methods()
                        if method.get_name() == "<init>"
                    }
                    found[wanted] = {
                        "methods": methods,
                        "fields": fields,
                        "constructors": constructors,
                    }
    except (OSError, zipfile.BadZipFile) as error:
        print(f"cannot read {apk}: {error}", file=sys.stderr)
        return 2

    missing: list[str] = []
    for clazz, methods in REQUIRED_METHODS.items():
        info = found.get(clazz)
        if info is None:
            missing.append(f"missing class {clazz}")
            continue
        for method in methods:
            if method not in info["methods"]:
                missing.append(f"missing method {clazz}->{method[0]}{method[1]}")
    for clazz, fields in REQUIRED_FIELDS.items():
        info = found.get(clazz)
        if info is None:
            missing.append(f"missing class {clazz}")
            continue
        for field in fields:
            if field not in info["fields"]:
                missing.append(f"missing field {clazz}->{field}")
    for clazz, constructors in REQUIRED_CONSTRUCTORS.items():
        info = found.get(clazz)
        if info is None:
            missing.append(f"missing class {clazz}")
            continue
        for constructor in constructors:
            if constructor not in info["constructors"]:
                missing.append(f"missing constructor {clazz}->{constructor}")

    if missing:
        print(f"FAILED: {len(missing)} required hook point(s) are missing:")
        for item in missing:
            print(f"  - {item}")
        return 1

    print(f"OK: all hook points are present in {apk}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
