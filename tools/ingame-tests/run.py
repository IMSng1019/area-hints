"""Areas Hint 多加载器实机回归入口。"""
import argparse
from collections import Counter
from datetime import datetime
import fnmatch
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time
from uuid import uuid4
from zipfile import BadZipFile

from launcher import prepare, game_java, start_guest
from server import LocalServer, loopback_port
from server_install import server_template
from screen_coverage import class_families, summarize_screens
from suite import Context, GameUnavailable, NotRun, missing_requirements, write_json
from targets import ROOT, matrix, version_tuple
from visual_profiles import (DEFAULT_DISPLAYS, METRICS, Display, check_screenshots, check_viewport,
                             gui_evidence, player_state_evidence, player_state_summary, ui_hud_result, visual_summary)


def arguments():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--loader", choices=["fabric", "forge", "neoforge"])
    parser.add_argument("--mc", help="实际启动的 Minecraft 版本")
    parser.add_argument("--all", action="store_true", help="测试完整版本矩阵")
    parser.add_argument("--list-targets", action="store_true")
    parser.add_argument("--list-cases", action="store_true")
    parser.add_argument("--case", dest="patterns", action="append", default=[], help="用例 ID 或 glob，可重复")
    parser.add_argument("--profile", choices=["all", "core", "integrations", "vulkan"], default="all")
    parser.add_argument("--display", dest="displays", action="append", type=Display.parse,
                        help="视觉用例的实际窗口和 GUI 缩放，可重复，例如 --display 960x540@2")
    parser.add_argument("--require-visual-coverage", action="store_true",
                        help="所选目标有已知 GUI/HUD 失败或覆盖缺口时返回非零退出码")
    parser.add_argument("--minecraft-dir", type=Path, default=os.getenv("INGAME_MINECRAFT_DIR"))
    parser.add_argument("--instance", help="启动器中指定的已安装实例 ID")
    parser.add_argument("--mods", type=Path, action="append", default=[], help="目标匹配的联动 JAR 目录")
    parser.add_argument("--provision", action="store_true", help="下载缺少的游戏、加载器和匹配的联动模组")
    parser.add_argument("--jar", type=Path, help="仅测试指定的发布包")
    build = parser.add_mutually_exclusive_group()
    build.add_argument("--build", action="store_true", help="使用 Gradle 增量构建最新发布包（默认）")
    build.add_argument("--no-build", action="store_true", help="仅使用已有的发布包")
    parser.add_argument("--java", type=Path, help="游戏用的 Java 可执行文件或 JDK")
    parser.add_argument("--javac", type=Path, help="编译测试驱动的 javac")
    parser.add_argument("--cache", type=Path, default=ROOT / ".deps/ingame-tests/cache")
    parser.add_argument("--output", type=Path, default=ROOT / ".deps/ingame-tests/runs")
    parser.add_argument("--startup-timeout", type=float, default=180)
    parser.add_argument("--step-timeout", type=float, default=15)
    parser.add_argument("--server-template", type=Path, help="与所选目标匹配的本机测试专服模板")
    parser.add_argument("--server-command", help='专服启动参数的 JSON 数组，支持 {java} 和 {server}')
    parser.add_argument("--servers-dir", type=Path, default=ROOT / ".deps/ingame-tests/templates",
                        help="按 加载器-MC版本 存放可复用测试服模板的目录")
    parser.add_argument("--accept-eula", action="store_true", help="已接受 Minecraft EULA，在本次隔离测试服使用 eula=true")
    args = parser.parse_args()
    args.displays = tuple(dict.fromkeys(args.displays or DEFAULT_DISPLAYS))
    if not (args.all or args.mc or args.loader or args.list_targets or args.list_cases):
        parser.error("请选择 --loader、--mc 或 --all")
    if args.jar and (not args.mc or not args.loader):
        parser.error("--jar 需要同时指定 --mc 和 --loader")
    if args.server_command and not args.server_template:
        parser.error("--server-command 需要指定 --server-template")
    if args.server_template and (not args.loader or not args.mc):
        parser.error("专服模板需要指定匹配的 --loader 与 --mc")
    if args.server_command:
        args.server_command = json.loads(args.server_command)
        if not isinstance(args.server_command, list) or not args.server_command or not all(isinstance(arg, str) for arg in args.server_command):
            parser.error("--server-command 应为非空字符串数组")
    if args.step_timeout <= 0 or args.startup_timeout <= 0:
        parser.error("超时必须为正数")
    if not args.minecraft_dir:
        if sys.platform == "darwin":
            args.minecraft_dir = Path.home() / "Library/Application Support/minecraft"
        else:
            args.minecraft_dir = Path(os.getenv("APPDATA", Path.home())) / ".minecraft"
    for key in ("minecraft_dir", "cache", "output", "jar", "server_template", "servers_dir"):
        if getattr(args, key):
            setattr(args, key, Path(getattr(args, key)).resolve())
    return args


def match(id_, patterns):
    return not patterns or any(fnmatch.fnmatchcase(id_, pattern) for pattern in patterns)


def profile_for(case):
    if "vulkanmod" in case.requires:
        return "vulkan"
    if any(not key.startswith("!") for key in case.requires):
        return "integrations"
    return "core"


def case_catalog(target, *, older_classic=False):
    import approval_gui_cases
    import area_gui_cases
    import cases
    import book_gui_cases
    import classic_approval_gui
    import gui_cases
    import hud_cases
    import integrations
    import player_text
    import world_cases
    # 在其他提交请求的用例之前检查新建测试服的空待审列表。
    classic_approvals = () if older_classic else classic_approval_gui.scenarios(target)
    scenarios = [*approval_gui_cases.scenarios(target), *classic_approvals,
                 *cases.scenarios(target), *world_cases.scenarios(target),
                 *integrations.scenarios(target), *hud_cases.scenarios(target), *player_text.scenarios(target), *gui_cases.scenarios(target),
                 *book_gui_cases.scenarios(target), *area_gui_cases.scenarios(target, older_classic=older_classic)]
    ids = [s.id for s in scenarios]
    if len(set(ids)) != len(ids):
        raise ValueError("用例 ID 重复：" + ", ".join(k for k,v in Counter(ids).items() if v > 1))
    return scenarios


def select_cases(target, args, catalog=None):
    return [case for case in (case_catalog(target) if catalog is None else catalog) if match(case.id, args.patterns) and
            (args.profile == "all" or profile_for(case) == args.profile)]


def planned_profiles(selected, displays, server_template):
    for index, display in enumerate(displays):
        groups = {}
        for case in selected:
            if index and not case.visual:
                continue
            if case.private_world:
                # 开放局域网后无法在同一次会话中关闭，使用独立存档和进程。
                label = profile_for(case) + "-private"
            else:
                label = profile_for(case) + ("-server" if server_template or case.dedicated else "")
            if case.fresh_client:
                # 消费分享包前必须重建进程、素材目录和配置，不能命中上一项的磁盘或内存缓存。
                label += "-" + case.id
            groups.setdefault(label, []).append(case)
        for label, group in groups.items():
            yield (label if not index else label + "-" + display.key), display, group


def exclusions_for(target, patterns, profile, *, older_classic=False):
    import integrations
    from command_coverage import is_classic
    exclusions = integrations.exclusions(target)
    if is_classic(target):
        for name in ("gui.approval-empty", "gui.approval-player", "gui.approval-reject"):
            exclusions[name] = "经典版本的审批图形流程见 gui.classic-approval，审批指令见 commands.approval"
        exclusions["gui.area-management"] = "此项针对现代地图管理面板，经典地图入口另有 integration.xaero.interaction"
        if older_classic:
            exclusions["gui.classic-approval"] = "此候选 JAR 使用旧版菜单，审批由 commands.approval 验证"
            exclusions["gui.area-editor-search"] = "此候选 JAR 使用旧版域名选择器，没有可搜索的域名树"
    elif "integration.xaero.interaction" in exclusions:
        exclusions["gui.area-management"] = exclusions["integration.xaero.interaction"]
    if "integration.vulkan" in exclusions:
        exclusions["hud.position.vulkan"] = exclusions["integration.vulkan"]
        exclusions["gui.title-gallery-vulkan"] = exclusions["integration.vulkan"]
        exclusions["gui.title-gallery-presets-vulkan"] = exclusions["integration.vulkan"]
    if profile != "all":
        groups = {case.id: profile_for(case) for case in integrations.definitions(target)}
        groups["hud.position.vulkan"] = "vulkan"
        groups["gui.title-gallery-vulkan"] = "vulkan"
        groups["gui.title-gallery-presets-vulkan"] = "vulkan"
        groups.update(dict.fromkeys(("gui.approval-empty", "gui.approval-player", "gui.approval-reject"), "core"))
        groups["gui.area-management"] = "integrations"
        groups.update(dict.fromkeys(("gui.classic-approval", "gui.area-editor-search"), "core"))
        exclusions = {k: v for k, v in exclusions.items() if groups.get(k) == profile}
    return {k: v for k, v in exclusions.items() if match(k, patterns)}


def row(case, status, detail=""):
    return {"id": case.id, "title": case.title, "status": status, "detail": detail}


def command_summary(target, profiles):
    from command_coverage import expected_paths
    expected = expected_paths(target)
    executed, verified = set(), set()
    for profile in profiles:
        for case in profile["cases"]:
            commands = case.get("commands", {})
            executed.update(commands.get("executed", ()))
            if case["status"] == "passed":
                verified.update(commands.get("verified", ()))
    return {"expected": len(expected), "executed": len(expected & executed), "verified": len(expected & verified),
            "unverified_paths": sorted(expected - verified)}


def measure_display(ctx, *, prepare=False):
    if ctx.requested_display is None:
        raise NotRun("缺少本轮请求的显示配置")
    view = ctx.call("ui", action="viewport")
    display = ctx.requested_display
    error = check_viewport(display, view)
    if prepare and error and (view.get("windowWidth"), view.get("windowHeight")) != (display.width, display.height):
        try:
            ctx.call("ui", action="restore-window", width=display.width, height=display.height)
            def measured():
                current = ctx.call("ui", action="viewport")
                return current if check_viewport(display, current) is None else None
            view = ctx.wait(measured, f"等待测试窗口恢复为 {display.key}", timeout=4)
            error = None
        except GameUnavailable:
            raise
        except (AssertionError, RuntimeError) as exc:
            raise NotRun(f"{error}。本轮恢复游戏窗口后仍无法取得目标尺寸：{exc}") from exc
    if error:
        raise NotRun(error)
    return {key: view[key] for key in METRICS}


def execute_cases(ctx, selected, results, report_path):
    for i, case in enumerate(selected):
        ctx.case_id = case.id
        ctx.command_coverage = None
        ctx.visual_evidence = {}
        ctx.case_screens.clear()
        before = after = None
        previous = set()
        evidence_dir = ctx.channel / "evidence"
        recovery_error = None
        start = time.monotonic()
        missing = missing_requirements(case, ctx.installed)
        if missing:
            result = row(case, "not_run", "运行条件未满足：" + ", ".join(missing))
        elif case.visual and ctx.visual_issue:
            result = row(case, "not_run", ctx.visual_issue)
        else:
            print(f"  {case.id}  {case.title}", flush=True)
            try:
                previous = {p.name for p in evidence_dir.glob("*.png")} if case.visual else set()
                if case.visual:
                    before = measure_display(ctx, prepare=True)
                    ctx.viewport = before.copy()
                outcome = case.run(ctx)
                if case.visual:
                    after = measure_display(ctx)
                    if before != after:
                        raise NotRun("视觉用例执行期间，窗口、帧缓冲或 GUI 缩放发生变化")
                    check_screenshots(evidence_dir, previous, ctx.visual_evidence, before)
                result = row(case, "passed", outcome if outcome is not None else "")
            except NotRun as exc:
                result = row(case, "not_run", str(exc))
            except GameUnavailable as exc:
                interrupted = row(case, "failed", str(exc))
                if ctx.command_coverage:
                    interrupted["commands"] = ctx.command_coverage
                if ctx.visual_evidence:
                    interrupted["visual"] = ctx.visual_evidence
                results.append(interrupted)
                results.extend(row(remaining, "not_run", "游戏连接已中断") for remaining in selected[i+1:])
                write_json(report_path, results)
                return
            except Exception as exc:
                result = row(case, "failed", f"{type(exc).__name__}: {exc}")
                if getattr(exc, "__notes__", None):
                    result["notes"] = exc.__notes__
                try:
                    result["screenshot"] = ctx.call("screenshot", name="fail-" + case.id)
                except Exception as shot_error:
                    result["screenshot_error"] = str(shot_error)
                try:
                    ctx.call("recover")
                except Exception as exc:
                    recovery_error = str(exc)
                    result["recovery_error"] = recovery_error
        result["seconds"] = round(time.monotonic() - start, 3)
        if ctx.command_coverage:
            result["commands"] = ctx.command_coverage
        if case.visual:
            result["visual"] = ctx.visual_evidence
            if before and after is None:
                try:
                    after = measure_display(ctx)
                except RuntimeError as error:
                    result["display_error"] = str(error)
            result["display_verified"] = before is not None and before == after
            result["viewport"] = {"before": before, "after": after}
            result["screens_observed"] = sorted(ctx.case_screens)
            if case.player_states and result["display_verified"]:
                try:
                    verified = player_state_evidence(case, evidence_dir, previous, ctx.visual_evidence, before)
                    result["player_states"] = verified
                    missing_states = [state for state in case.player_states if state not in verified]
                    if result["status"] == "passed" and missing_states:
                        raise AssertionError("未核实玩家操作的结果：" + ", ".join(missing_states))
                except (AssertionError, OSError) as error:
                    if result["status"] == "passed":
                        result.update(status="failed", detail=str(error))
                    else:
                        result["player_state_error"] = str(error)
            if case.id.startswith("gui.") and result["display_verified"]:
                layout, entries = gui_evidence(
                    evidence_dir, previous, ctx.visual_evidence, before, result["status"] == "passed")
                result["visual"].update(layoutEvidence=layout, entriesWithEvidence=entries)
                claimed = {key for key, entry in ctx.visual_evidence.get("observedRoutes", {}).items()
                           if entry.get("status") == "passed"}
                if result["status"] == "passed" and claimed - set(entries):
                    result.update(status="failed", detail="缺少独立对应页面截图的入口：" + ", ".join(sorted(claimed - set(entries))))
        results.append(result)
        write_json(report_path, results)
        if recovery_error:
            results.extend(row(rest, "not_run", "上一用例结束后无法恢复游戏输入：" + recovery_error)
                           for rest in selected[i+1:])
            write_json(report_path, results)
            return


def verified_ready(ctx, timeout):
    ctx.timeout = timeout
    first = ctx.call("ready")
    if first.get("protocol") != 1:
        raise GameUnavailable(f"驱动协议不匹配：{first}")
    if first.get("worldError"):
        raise GameUnavailable("无法进入测试世界：" + first["worldError"])
    if not first.get("world") or not first.get("player"):
        def in_world():
            ready = ctx.call("ready")
            if ready.get("worldError"):
                raise GameUnavailable("无法进入测试世界：" + ready["worldError"])
            return ready if ready.get("world") and ready.get("player") else None
        first = ctx.wait(in_world, "测试玩家进入世界", timeout)
    if first.get("mc") != ctx.target.mc or first.get("loader") != ctx.target.loader:
        raise GameUnavailable(f"实际运行游戏/加载器与目标不符：{first.get('mc')} / {first.get('loader')}")
    mods = first.get("mods")
    if not isinstance(mods, dict) or not ({"areas_hint", "areas-hint"} & mods.keys()):
        raise GameUnavailable("实际加载清单中没有 Areas Hint 发布包")
    ctx.installed = set(mods)
    ctx.player_name = first["player"]
    normalized = {key.lower(): value for key, value in mods.items()}
    loader_id = {"fabric": "fabricloader", "forge": "forge", "neoforge": "neoforge"}[ctx.target.loader]
    actual = normalized.get(loader_id)
    if not actual and ctx.target.loader == "neoforge" and ctx.target.mc == "1.20.1":
        actual = normalized.get("forge")
    if not actual:
        raise GameUnavailable("运行中的加载器没有报告其版本")
    first["loader_version"] = actual
    first["matches_build_loader"] = (actual == ctx.target.loader_version)
    # 加载地形期间客户端已经有 player，但玩家命令通道和坐标可能尚未同步。
    ctx.wait(lambda: ctx.state().get("screen") in (None, ""), "加载画面关闭、玩家可以操作", timeout)
    return first


def run_profile(target, args, profile, selected, release, directory, display=DEFAULT_DISPLAYS[0], families=None):
    directory.mkdir()
    game = directory / "game"
    game.mkdir()
    requested = {key for case in selected for key in case.requires if not key.startswith("!")}
    rows = []
    display_info = {"requested": display.key, "matched": None}
    diagnostics = {"profile": profile, "cases": rows, "directory": str(directory), "display": display_info}
    process = server = ctx = None
    try:
        private_world = any(case.private_world for case in selected)
        use_server = not private_world and (args.server_template or any(case.dedicated for case in selected))
        if use_server:
            java = game_java(target.java, args.java)
            template, server_argv = server_template(target, args, java)
        port = loopback_port() if use_server else None
        command, mods, notes, instance = prepare(target, args, game, requested, release,
                                               f"127.0.0.1:{port}" if port else None, display=display,
                                               allow_commands=not private_world)
        # 新世界的移动教程会遮住绘画工具栏及角落题签，只改本轮图像测试的独立实例。
        gallery = any(case.id.startswith("gui.title-gallery-") for case in selected)
        if gallery:
            command.insert(1, "-Dareahint.test.titleFrames=true")
        if gallery or any(case.id.startswith("gui.title-art-") for case in selected):
            with (game / "options.txt").open("a", encoding="utf-8") as settings:
                settings.write("tutorialStep:none\n")
        diagnostics.update(instance=instance, installed_files=sorted(mods), dependency_errors=notes)
        if use_server:
            server = LocalServer(template, server_argv, directory / "server",
                                 game / "mods", java, port, args.accept_eula)
            server.wait_text("Done (", timeout=args.startup_timeout)
        with (directory / "client.log").open("wb") as log:
            process = subprocess.Popen(command, cwd=game, stdout=log, stderr=subprocess.STDOUT)
        ctx = Context(target, game, process.poll)
        ctx.release = game / "mods" / release.name
        ctx.requested_display = display
        ctx.server = server
        ctx.server_dir = server.directory if server else None
        ready = verified_ready(ctx, args.startup_timeout)
        diagnostics["runtime"] = ready
        ctx.timeout = args.step_timeout
        if any(case.visual for case in selected):
            try:
                ctx.viewport = measure_display(ctx, prepare=True)
                display_info["observed"] = ctx.viewport
            except GameUnavailable:
                raise
            except RuntimeError as error:
                ctx.visual_issue = f"无法取得游戏实际显示尺寸：{error}"
            display_info["matched"] = ctx.visual_issue is None
            if ctx.visual_issue:
                display_info["reason"] = ctx.visual_issue
            if families:
                try:
                    diagnostics["screen_bases"] = ctx.call("ui", action="screen-bases", names=sorted(families))
                except GameUnavailable:
                    raise
                except RuntimeError as error:
                    diagnostics["screen_inventory_error"] = str(error)
        if server:
            ctx.guest = lambda: start_guest(target, args, game, port)
            for jar in (server.directory / "mods").glob("*.jar"):
                from mods import mod_info
                ctx.installed.update(mod_info(jar)[0] & {"bluemap", "luckperms"})
        execute_cases(ctx, selected, rows, directory / "results.json")
    except (Exception, KeyboardInterrupt) as exc:
        detail = f"{type(exc).__name__}: {exc}"
        diagnostics["error"] = detail
        done = {record["id"] for record in rows}
        rows.extend(row(c, "not_run", detail) for c in selected if c.id not in done)
        if isinstance(exc, KeyboardInterrupt):
            raise
    finally:
        if ctx is not None:
            diagnostics["screens_observed"] = sorted(ctx.screens_observed)
        if process and process.poll() is None:
            try:
                if ctx and "runtime" in diagnostics:
                    ctx.timeout = min(4, args.step_timeout)
                    ctx.call("shutdown")
                    process.wait(timeout=25)
            except Exception as shutdown_error:
                diagnostics["shutdown_error"] = str(shutdown_error)
            finally:
                if process.poll() is None:
                    diagnostics["terminated"] = True
                    process.terminate()
                    try:
                        process.wait(timeout=8)
                    except subprocess.TimeoutExpired:
                        process.kill()
                        process.wait()
        if process:
            diagnostics["exit_code"] = process.returncode
            if "runtime" in diagnostics and (process.returncode or diagnostics.get("terminated")):
                diagnostics["error"] = f"客户端退出异常（{process.returncode}），详见 client.log"
        if server:
            try:
                server.stop()
                diagnostics["server_exit_code"] = server.process.returncode
                if server.process.returncode:
                    diagnostics["error"] = f"服务端退出异常（{server.process.returncode}）"
            except (OSError, subprocess.SubprocessError) as exc:
                diagnostics["error"] = f"停止服务端失败：{exc}"
        write_json(directory / "results.json", rows)
    return diagnostics


def main():
    if not __debug__:
        raise SystemExit("实机测试需要启用 Python 断言，请移除 -O")
    args = arguments()
    targets = [t for t in matrix() if (not args.mc or t.mc == args.mc) and
               (not args.loader or t.loader == args.loader)]
    if not targets:
        raise SystemExit("仓库没有声明这个游戏版本与加载器组合")
    if args.list_targets:
        for t in targets:
            print(f"{t.key:19} JAR {t.baseline:8} Java {t.java}  {t.loader} {t.loader_version}")
        return 0
    from command_coverage import is_classic
    from gui_cases import has_older_classic_menu
    historical = set()
    for target in targets:
        if is_classic(target) and (args.no_build or args.jar):
            try:
                if has_older_classic_menu(args.jar or target.build()[1]):
                    historical.add(target)
            except (OSError, BadZipFile):
                # 构建和启动阶段统一报告缺失、损坏及读不出的成品。
                pass
    catalogs = {t: case_catalog(t, older_classic=t in historical) for t in targets}
    selections = {t: select_cases(t, args, catalogs[t]) for t in targets}
    excluded = {t: exclusions_for(t, args.patterns, args.profile, older_classic=t in historical) for t in targets}
    if not any(selections.values()) and not any(excluded.values()):
        raise SystemExit("没有匹配的用例")
    if args.list_cases:
        for target, selected in selections.items():
            for item in selected:
                profile = profile_for(item) + ("-server" if item.dedicated else "")
                displays = "  " + ", ".join(d.key for d in args.displays) if item.visual else ""
                print(f"{target.key}  {profile}  {item.id}  {item.title}{displays}")
            for id_, reason in excluded[target].items():
                print(f"{target.key}  N/A  {id_}  {reason}")
        return 0
    stamp = datetime.now().strftime("%Y%m%d-%H%M%S") + "-" + uuid4().hex[:8]
    directory = args.output / stamp
    directory.mkdir(parents=True)
    summary = {"complete": False, "scope": {"case": args.patterns, "profile": args.profile,
               "target_ids": [t.key for t in targets], "displays": [d.key for d in args.displays],
               "require_visual_coverage": args.require_visual_coverage}, "targets": []}
    write_json(directory / "report.json", summary)
    built = {}
    hierarchies = {}
    bad = False
    for target, selected in selections.items():
        subdir = directory / target.key
        subdir.mkdir()
        print(f"{target.key}  {subdir}", flush=True)
        report = {"target": vars(target), "profiles": [], "not_applicable": excluded[target]}
        summary["targets"].append(report)
        if not selected:
            report["counts"] = {"not_applicable": len(excluded[target])}
            report["suite_status"] = "not_selected"
            report["visual_coverage"] = visual_summary(catalogs[target], selected, args.displays, [])
            report["player_state_coverage"] = player_state_summary(catalogs[target], selected, args.displays, [])
            report["ui_hud_result"] = "not_reviewed"
            bad |= args.require_visual_coverage
            write_json(directory / "report.json", summary)
            continue
        try:
            build, release = target.build()
            release = args.jar or release
            if release not in built and not args.jar and not args.no_build:
                with (subdir / "build.log").open("wb") as log:
                    subprocess.run(build, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, check=True)
            if release not in built:
                # 一轮的多种窗口和加载组合共用同一份发布包，构建目录中的后续重建不影响已有证据。
                frozen = subdir / "candidate" / release.name
                frozen.parent.mkdir()
                shutil.copyfile(release, frozen)
                hierarchies[release] = class_families(frozen)
                built[release] = (frozen, hashlib.sha256(frozen.read_bytes()).hexdigest())
            frozen, digest = built[release]
            report.update(jar=str(release), tested_jar=str(frozen), sha256=digest)
            for label, display, group in planned_profiles(selected, args.displays, args.server_template):
                report["profiles"].append(run_profile(target, args, label, group, frozen, subdir / label,
                                                      display, hierarchies[release]))
                write_json(directory / "report.json", summary)
        except Exception as exc:
            report["error"] = str(exc)
            done = {p["profile"] for p in report["profiles"]}
            for label, display, group in planned_profiles(selected, args.displays, args.server_template):
                if label not in done:
                    report["profiles"].append({"profile": label, "display": {"requested": display.key},
                                               "cases": [row(c, "not_run", str(exc)) for c in group]})
        counts = Counter(r["status"] for p in report["profiles"] for r in p["cases"])
        if excluded[target]:
            counts["not_applicable"] = len(excluded[target])
        report["counts"] = counts
        report["command_coverage"] = command_summary(target, report["profiles"])
        report["visual_coverage"] = visual_summary(catalogs[target], selected, args.displays, report["profiles"])
        if "jar" in report:
            from gui_cases import expected_routes
            report["screen_coverage"] = summarize_screens(hierarchies[release], args.displays, report["profiles"],
                                                          expected_routes(target, frozen))
        report["player_state_coverage"] = player_state_summary(catalogs[target], selected, args.displays, report["profiles"])
        report["ui_hud_result"] = ui_hud_result(report["visual_coverage"], report.get("screen_coverage", {}),
                                               report["player_state_coverage"])
        execution_error = "error" in report or any("error" in p for p in report["profiles"])
        full_suite = len(selected) == len(catalogs[target])
        missing_required_visuals = (args.require_visual_coverage or full_suite) and report["ui_hud_result"] != "passed_for_configured_checks"
        incomplete = (len(selected) != len(catalogs[target]) or counts["not_run"] or
                      report["command_coverage"]["unverified_paths"] or
                      report["visual_coverage"]["status"] != "passed_for_tested_scope" or missing_required_visuals)
        if execution_error or counts["failed"]:
            report["suite_status"] = "failed"
        elif incomplete:
            report["suite_status"] = "incomplete"
        else:
            report["suite_status"] = "passed_for_tested_scope"
        bad |= bool(counts["failed"] or counts["not_run"] or execution_error or missing_required_visuals or
                    (len(selected) == len(catalogs[target]) and incomplete))
        print(dict(counts), flush=True)
        print(f"GUI/HUD {report['ui_hud_result']}", flush=True)
        write_json(directory / "report.json", summary)
    summary["complete"] = True
    summary["result"] = "needs_attention" if bad else "passed_for_requested_scope"
    if not any(selections.values()):
        summary["result"] = "not_applicable"
    write_json(directory / "report.json", summary)
    print(directory / "report.json", flush=True)
    return int(bad)


if __name__ == "__main__":
    sys.exit(main())
