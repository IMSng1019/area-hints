"""Areas Hint 对玩家提供的可执行指令合同，在运行时与实际注册树双向对账。"""

import re
import shlex


_BRANCHES = {}


def _declare(names, branches):
    # 竖线之间为空表示顶层指令本身也可执行；<> 表示一个 Brigadier 参数节点。
    for name in names.split():
        _BRANCHES[name] = tuple(part.strip() for part in branches.split("|"))


_declare("help reload editviz on off firstdimname_skip boundviz", "")
_declare("debug", "|on|off|status")
_declare("add firstdimname serverlanguage", "<>")
_declare("check udp settp frequency hintrender soundlevel", "|<>")
_declare("delete rename deletesubtitle", "|select <>|confirm|cancel")
_declare("dimensionalityname", "|select <>|name <>|confirm|cancel")
_declare("dimensionalitycolor", "|select <>|color <>|confirm|cancel")
_declare("adddescription replacedescription adddimensionalitydescription replacedimensionalitydescription",
         "|search|search <>|select <>|text|text <>|confirm|cancel")
_declare("deletedescription deletedimensionalitydescription", "|search|search <>|select <>|confirm|confirm2|cancel")
_declare("addsignature", "|select <>|name <>|confirm|cancel")
_declare("deletesignature", "|select <>|name <>|confirm|confirm2|cancel")
_declare("titlestyle titlesize replacesubtitlesize language", "|select <>|cancel")
_declare("recolor addsubtitle replacesubtitle replacesubtitlecolor", "|select <>|color <>|confirm|cancel")
_declare("easyadd addarea crosshairadd", "|level <>|base <>|continue|undo|finish|altitude auto|altitude custom|altitude unlimited|color <>|save|cancel")
_declare("expandarea shrinkarea", "|<>|select <>|continue|save|cancel")
_declare("dividearea", "|select <>|continue|save|name <>|level <>|base <>|color <>|cancel")
_declare("replaceareagamemode", "|select <> <>|mode <> <> <>|gui|gui select <> <>|gui mode <> <> <>")
_declare("applyurbanarea", "|select <> <>|gui|gui select <> <>")
_declare("tcp", "|<>|approval <>|approval <> <>")
_declare("sethigh", "|<>|custom <>|unlimited <>|cancel")
_declare("addhint", "|select <>|continue|submit|cancel|approval <>|approval <> <>")
_declare("deletehint", "|select <>|toggle <>|submit|cancel|approval <>|approval <> <>")
_declare("replacebutton", "|confirm|cancel")
_declare("replacesoundevent", "|category <>|category <> <>|instrument <>|instrument <> <>|select <> <>|none|cancel")

_CLASSIC = {"1.7.10", "1.8.9", "1.12.2", "1.14.4", "1.16.5"}


def is_classic(target):
    return target.loader.lower() == "forge" and target.mc in _CLASSIC


def expected_paths(target):
    branches = dict(_BRANCHES)
    if is_classic(target):
        # 经典加载器在 ICommand 的参数分发器内还提供这些可以直接输入的入口。
        branches.update({"": ("",), "vizedit": ("",), "description": ("",),
                         "approval": ("", "list", "show <>", "approve <> <>", "approve <> <> <>",
                                      "return <> <>", "return <> <> <>", "reject <> <>", "reject <> <> <>",
                                      "edit <> <>", "resubmit <> <>", "resubmit <> <> <>", "cancel")})
        for name in ("easyadd", "addarea", "crosshairadd", "rename"):
            branches[name] += ("name <>",)
        branches["rename"] += ("surface <>",)
        for name in ("easyadd", "addarea", "crosshairadd"):
            branches[name] += ("surface <>", "altitude custom <> <>")
        for name in ("titlestyle", "titlesize", "replacesubtitlesize", "language"):
            branches[name] += ("<>",)
        for name in ("addsubtitle", "replacesubtitle"):
            branches[name] += ("text <>",)
        for name in ("expandarea", "shrinkarea", "dividearea", "addhint"):
            branches[name] += ("point <> <>",)
        branches["dividearea"] += ("surface <>",)
        branches["sethigh"] += ("custom <> <>", "select <>", "unlimited", "confirm")
        branches["replacesoundevent"] += ("select <>",)
    return {(name + " " + tail).strip() for name, tails in branches.items() for tail in tails}


def canonical(raw):
    words = raw.strip().lstrip("/").split()
    if words and words[0] == "areahint":
        words.pop(0)
    return re.sub(r"<[^>]*>", "<>", " ".join(words))


def compare_commands(target, observed):
    if not isinstance(observed, dict) or not isinstance(observed.get("paths"), list):
        raise ValueError("驱动没有提供真实指令路径")
    observed_paths = set()
    has_root = False
    for path in observed["paths"]:
        if not isinstance(path, str):
            raise ValueError("驱动返回了无效的指令路径")
        parts = path.lstrip("/").split()
        if parts and parts[0] == "areahint":
            has_root = True
            observed_paths.add(canonical(path))
    expected = expected_paths(target)
    if observed.get("legacy"):
        if not is_classic(target):
            raise ValueError("当前目标需要提供完整的 Brigadier 可执行指令树")
        if not has_root:
            return {"areahint"}, set()
        # 旧版可只注册一个 ICommand，实际子命令由每个功能用例调用并断言。
        names = {path.split()[0] for path in observed_paths if path}
        expected_names = {path.split()[0] for path in expected if path}
        missing = expected_names - names if observed.get("completeNames") else set()
        return missing, names - expected_names
    return expected - observed_paths, observed_paths - expected


def path_for(paths, command):
    # 按 Brigadier 字面量优先的规则匹配；贪婪参数中的空格不应被当作新子命令。
    words = shlex.split(command)
    if words and words[0].lstrip("/") == "areahint":
        words.pop(0)
    matches = []
    for path in paths:
        parts = path.split()
        if len(parts) > len(words):
            continue
        if len(parts) != len(words) and (not parts or parts[-1] != "<>"):
            continue
        if all(token == "<>" or token == word for token, word in zip(parts, words)):
            matches.append((sum(token != "<>" for token in parts), len(parts), path))
    if not matches:
        raise ValueError(f"用例调用了清单外的命令 {command!r}")
    return max(matches)[2]
