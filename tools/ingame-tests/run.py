"""Areas Hint 多加载器实机回归入口。"""
import argparse
from collections import Counter
from datetime import datetime
import fnmatch
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import time
from uuid import uuid4

from launcher import prepare, game_java, start_guest
from server import LocalServer, loopback_port
from server_install import server_template
from suite import Context, GameUnavailable, NotRun, missing_requirements, write_json
from targets import ROOT, matrix, version_tuple


def arguments():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--loader", choices=["fabric", "forge", "neoforge"])
    parser.add_argument("--mc", help="实际启动的 Minecraft 版本")
    parser.add_argument("--all", action="store_true", help="测试完整版本矩阵")
    parser.add_argument("--list-targets", action="store_true")
    parser.add_argument("--list-cases", action="store_true")
    parser.add_argument("--case", dest="patterns", action="append", default=[], help="用例 ID 或 glob，可重复")
    parser.add_argument("--profile", choices=["all", "core", "integrations", "vulkan"], default="all")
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


def select_cases(target, args):
    import cases
    import integrations
    import world_cases
    scenarios = [*cases.scenarios(target), *world_cases.scenarios(target), *integrations.scenarios(target)]
    ids = [s.id for s in scenarios]
    if len(set(ids)) != len(ids):
        raise ValueError("用例 ID 重复：" + ", ".join(k for k,v in Counter(ids).items() if v > 1))
    return [case for case in scenarios if match(case.id, args.patterns) and
            (args.profile == "all" or profile_for(case) == args.profile)]


def exclusions_for(target, patterns, profile):
    import integrations
    exclusions = integrations.exclusions(target)
    if profile != "all":
        groups = {case.id: profile_for(case) for case in integrations.definitions(target)}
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


def execute_cases(ctx, selected, results, report_path):
    for i, case in enumerate(selected):
        ctx.case_id = case.id
        ctx.command_coverage = None
        recovery_error = None
        start = time.monotonic()
        missing = missing_requirements(case, ctx.installed)
        if missing:
            result = row(case, "not_run", "运行条件未满足：" + ", ".join(missing))
        else:
            print(f"  {case.id}  {case.title}", flush=True)
            try:
                outcome = case.run(ctx)
                result = row(case, "passed", outcome if outcome is not None else "")
            except NotRun as exc:
                result = row(case, "not_run", str(exc))
            except GameUnavailable as exc:
                interrupted = row(case, "failed", str(exc))
                if ctx.command_coverage:
                    interrupted["commands"] = ctx.command_coverage
                results.append(interrupted)
                results.extend(row(remaining, "not_run", "游戏连接已中断") for remaining in selected[i+1:])
                write_json(report_path, results)
                return
            except Exception as exc:
                result = row(case, "failed", f"{type(exc).__name__}: {exc}")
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
    if not first.get("world") or not first.get("player"):
        def in_world():
            ready = ctx.call("ready")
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


def run_profile(target, args, profile, selected, release, directory):
    directory.mkdir()
    game = directory / "game"
    game.mkdir()
    requested = {key for case in selected for key in case.requires if not key.startswith("!")}
    rows = []
    diagnostics = {"profile": profile, "cases": rows, "directory": str(directory)}
    process = server = ctx = None
    try:
        use_server = args.server_template or any(case.dedicated for case in selected)
        if use_server:
            java = game_java(target.java, args.java)
            template, server_argv = server_template(target, args, java)
        port = loopback_port() if use_server else None
        command, mods, notes, instance = prepare(target, args, game, requested, release,
                                               f"127.0.0.1:{port}" if port else None)
        diagnostics.update(instance=instance, installed_files=sorted(mods), dependency_errors=notes)
        if use_server:
            server = LocalServer(template, server_argv, directory / "server",
                                 game / "mods", java, port, args.accept_eula)
            server.wait_text("Done (", timeout=args.startup_timeout)
        with (directory / "client.log").open("wb") as log:
            process = subprocess.Popen(command, cwd=game, stdout=log, stderr=subprocess.STDOUT)
        ctx = Context(target, game, process.poll)
        ctx.server = server
        ctx.server_dir = server.directory if server else None
        ready = verified_ready(ctx, args.startup_timeout)
        diagnostics["runtime"] = ready
        ctx.timeout = args.step_timeout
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
    selections = {t: select_cases(t, args) for t in targets}
    excluded = {t: exclusions_for(t, args.patterns, args.profile) for t in targets}
    if not any(selections.values()) and not any(excluded.values()):
        raise SystemExit("没有匹配的用例")
    if args.list_cases:
        for target, selected in selections.items():
            for item in selected:
                profile = profile_for(item) + ("-server" if item.dedicated else "")
                print(f"{target.key}  {profile}  {item.id}  {item.title}")
            for id_, reason in excluded[target].items():
                print(f"{target.key}  N/A  {id_}  {reason}")
        return 0
    stamp = datetime.now().strftime("%Y%m%d-%H%M%S") + "-" + uuid4().hex[:8]
    directory = args.output / stamp
    directory.mkdir(parents=True)
    summary = {"scope": {"case": args.patterns, "profile": args.profile}, "targets": []}
    built = {}
    bad = False
    for target, selected in selections.items():
        subdir = directory / target.key
        subdir.mkdir()
        print(f"{target.key}  {subdir}", flush=True)
        report = {"target": vars(target), "profiles": [], "not_applicable": excluded[target]}
        summary["targets"].append(report)
        if not selected:
            report["counts"] = {"not_applicable": len(excluded[target])}
            write_json(directory / "report.json", summary)
            continue
        try:
            build, release = target.build()
            release = args.jar or release
            if release not in built and not args.jar and not args.no_build:
                with (subdir / "build.log").open("wb") as log:
                    subprocess.run(build, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, check=True)
            if release not in built:
                built[release] = hashlib.sha256(release.read_bytes()).hexdigest()
            report.update(jar=str(release), sha256=built[release])
            for profile in ("core", "integrations", "vulkan"):
                for dedicated in ((True,) if args.server_template else (False, True)):
                    group = [case for case in selected if profile_for(case) == profile and
                             (args.server_template or case.dedicated == dedicated)]
                    if group:
                        label = profile + ("-server" if dedicated else "")
                        report["profiles"].append(run_profile(target, args, label, group, release, subdir / label))
                        write_json(directory / "report.json", summary)
        except Exception as exc:
            report["error"] = str(exc)
            report["profiles"].append({"profile": "setup", "cases": [row(c, "not_run", str(exc)) for c in selected]})
        counts = Counter(r["status"] for p in report["profiles"] for r in p["cases"])
        if excluded[target]:
            counts["not_applicable"] = len(excluded[target])
        report["counts"] = counts
        report["command_coverage"] = command_summary(target, report["profiles"])
        bad |= bool(counts["failed"] or counts["not_run"] or "error" in report or
                    any("error" in profile for profile in report["profiles"]))
        print(dict(counts), flush=True)
        write_json(directory / "report.json", summary)
    print(directory / "report.json", flush=True)
    return int(bad)


if __name__ == "__main__":
    sys.exit(main())
