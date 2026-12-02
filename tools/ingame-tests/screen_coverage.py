"""从待测 JAR 的继承关系和真实客户端记录核对 GUI 页面覆盖。"""
from collections import defaultdict
import struct
from zipfile import ZipFile


# 这些是安装包实际使用的原版 Screen/书本基类，其他外部父类由本轮客户端辨认。
SCREEN_BASES = {"net.minecraft.class_437", "net.minecraft.class_3872",
                "net.minecraft.client.gui.GuiScreen", "net.minecraft.client.gui.screen.Screen",
                "net.minecraft.client.gui.screens.Screen", "net.minecraft.client.gui.screen.ingame.BookScreen",
                "net.minecraft.client.gui.screens.inventory.BookViewScreen"}


def _class_header(raw):
    if raw[:4] != b"\xca\xfe\xba\xbe":
        raise ValueError("无效的 Java class 文件")
    count = struct.unpack_from(">H", raw, 8)[0]
    pool = [None] * count
    index, offset = 1, 10
    sizes = {3:4, 4:4, 5:8, 6:8, 8:2, 9:4, 10:4, 11:4, 12:4, 15:3, 16:2, 17:4, 18:4, 19:2, 20:2}
    while index < count:
        kind = raw[offset]
        offset += 1
        if kind == 1:
            size = struct.unpack_from(">H", raw, offset)[0]
            offset += 2
            pool[index] = raw[offset:offset + size]
            offset += size
        elif kind == 7:
            pool[index] = struct.unpack_from(">H", raw, offset)[0]
            offset += 2
        else:
            offset += sizes[kind]
            if kind in (5, 6):
                index += 1
        index += 1
    flags, _, parent = struct.unpack_from(">HHH", raw, offset)
    return flags, pool[pool[parent]].decode("utf-8").replace("/", ".") if parent else ""


def class_families(release):
    """将所有可实例化的模组类按第一个外部父类分组，覆盖内部类和没有 Screen 后缀的对话框。"""
    with ZipFile(release) as jar:
        classes = {path[:-6].replace("/", "."): _class_header(jar.read(path)) for path in jar.namelist()
                   if path.startswith("areahint/") and path.endswith(".class")}
    families = defaultdict(list)
    for name, (flags, parent) in classes.items():
        if flags & 0x600:  # ACC_INTERFACE 或 ACC_ABSTRACT。
            continue
        visited = set()
        while parent in classes:
            if parent in visited:
                raise ValueError(f"{name} 的类继承关系存在环")
            visited.add(parent)
            parent = classes[parent][1]
        if parent and not parent.startswith(("java.", "javax.")):
            families[parent].append(name)
    return {base: sorted(names) for base, names in sorted(families.items())}


def summarize_screens(families, displays, profiles, expected_entries=()):
    roots = set(SCREEN_BASES)
    resolved, seen = set(), set()
    for profile in profiles:
        seen.update(profile.get("screens_observed", []))
        report = profile.get("screen_bases")
        if report:
            roots.update(report["screens"])
            unavailable = set(report["unresolved"])
            resolved.update(families.keys() - unavailable)
    local = {name for names in families.values() for name in names}
    screens = {name for base, names in families.items() if base in roots for name in names}
    screens.update(local & seen)
    coverage = {}
    for display in displays:
        observed, checked = set(), set()
        flows = []
        entries = {}
        passed_entries = set()
        unexpected_entries = set()
        for profile in profiles:
            actual = profile.get("display", {})
            if actual.get("requested") != display.key or not actual.get("matched"):
                continue
            for row in profile["cases"]:
                if not row.get("display_verified"):
                    continue
                observed.update(row.get("screens_observed", []))
                checked.update(row.get("visual", {}).get("layoutEvidence", {}))
                if row["status"] == "passed" and row["id"].startswith("gui.") and row["id"] != "gui.command-entries":
                    flows.append(row["id"])
                if row["id"] == "gui.command-entries":
                    entries = row.get("visual", {}).get("observedRoutes", {})
                    passed_entries.update(row.get("visual", {}).get("entriesWithEvidence", []))
                    unexpected_entries.update(row.get("visual", {}).get("inventory", {}).get("unexpected", []))
        observed = (observed | checked) & screens
        checked &= screens
        failed_entries = {name for name, item in entries.items() if item.get("status") == "failed"}
        passed_entries.intersection_update(expected_entries)
        coverage[display.key] = {
            "layout_checked": sorted(checked), "observed_without_layout_check": sorted(observed - checked),
            "not_observed": sorted(screens - observed), "verified_workflows": flows,
            "menu_entries": {"expected": len(expected_entries), "passed": len(passed_entries),
                             "failed": sorted(failed_entries), "unexpected": sorted(unexpected_entries),
                             "not_run": sorted(set(expected_entries) - passed_entries - failed_entries)},
        }
    unresolved = sorted(families.keys() - resolved - roots)
    runtime_hierarchy = any(p.get("screen_bases") for p in profiles)
    has_gaps = not runtime_hierarchy or bool(unresolved) or not screens
    for view in coverage.values():
        menu = view["menu_entries"]
        has_gaps |= bool(view["not_observed"] or view["observed_without_layout_check"] or
                         menu["not_run"] or menu["failed"] or menu["unexpected"])
    return {"status": "coverage_gaps" if has_gaps else "known_layouts_checked",
            "classes": sorted(screens), "by_display": coverage, "observed_in_any_profile": sorted(local & seen),
            "unresolved_external_bases": unresolved, "hierarchy_checked_in_game": runtime_hierarchy}
