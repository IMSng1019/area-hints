"""为隔离的客户端实例构建测试模组，只将测试驱动自己的类写入 JAR。"""

import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZIP_DEFLATED, ZipFile

from targets import version_tuple


SOURCE = Path(__file__).with_name("driver")
PACKAGE = "areahint.testdriver"
MOD_ID = "areahint_testdriver"
CLASSIC = {"1.7.10", "1.8.9", "1.12.2"}


def loader_files(loader, mc):
    if loader == "fabric":
        return {"fabric.mod.json": json.dumps({
            "schemaVersion": 1, "id": MOD_ID, "version": "1.0",
            "name": "Areas Hint In-Game Tests", "environment": "client",
            "entrypoints": {"client": [PACKAGE + ".TestDriver::initializeFabric"]},
            "depends": {"fabricloader": "*", "areas-hint": "*"},
        })}
    if loader not in ("forge", "neoforge"):
        raise ValueError(f"未知加载器 {loader}")
    if loader == "forge" and mc in CLASSIC:
        return {"mcmod.info": json.dumps([{
            "modid": MOD_ID, "name": "Areas Hint In-Game Tests",
            "version": "1.0", "mcversion": mc,
        }])}
    modern_neo = loader == "neoforge" and tuple(map(int, mc.split("."))) >= (1, 20, 5)
    metadata = "META-INF/neoforge.mods.toml" if modern_neo else "META-INF/mods.toml"
    return {metadata: f'''modLoader="javafml"
loaderVersion="[1,)"
license="MIT"
[[mods]]
modId="{MOD_ID}"
version="1.0"
displayName="Areas Hint In-Game Tests"
description="Runs scenarios in an isolated test client."
'''}


def _registration(loader, mc):
    """仅为编译入口生成加载器的注解/事件类型签名，游戏运行时由真实加载器提供这些类型。"""
    if loader == "fabric":
        return {}
    legacy = loader == "forge" and mc in CLASSIC
    classic = loader == "forge" and (legacy or mc in ("1.14.4", "1.16.5"))
    fml = "cpw.mods.fml" if mc == "1.7.10" else "net.minecraftforge.fml"
    if loader == "neoforge" and mc != "1.20.1":
        fml = "net.neoforged.fml"
    annotation = fml + ".common.Mod"
    attributes = "String modid(); String name(); String version(); String acceptableRemoteVersions();" if legacy else "String value();"
    if mc == "1.7.10":
        attributes += " @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME) public @interface EventHandler {}"
    sources = {annotation: f"package {fml}.common;\n"
               "@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)\n"
               f"public @interface Mod {{ {attributes} }}\n"}
    arguments = f'modid="{MOD_ID}",name="Areas Hint In-Game Tests",version="1.0",acceptableRemoteVersions="*"' if legacy else f'"{MOD_ID}"'
    if classic:
        if legacy:
            event_package = fml + ".common.gameevent"
            subscriber = fml + ".common.eventhandler.SubscribeEvent"
        else:
            event_package = "net.minecraftforge.event"
            subscriber = "net.minecraftforge.eventbus.api.SubscribeEvent"
        sources[event_package + ".TickEvent"] = f"package {event_package}; public class TickEvent {{ public static class ClientTickEvent extends TickEvent {{}} public static class ServerTickEvent extends TickEvent {{}} }}"
        sources[subscriber] = f"package {subscriber.rsplit('.', 1)[0]};\n@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME) public @interface SubscribeEvent {{}}"
        entry = f'''
    public LoaderEntry() {{ TestDriver.registerClassic(this, "{fml}", {str(legacy).lower()}); }}
    @{subscriber}
    public void tick({event_package}.TickEvent.ClientTickEvent event) {{ TestDriver.classicTick(event); }}
    @{subscriber}
    public void serverTick({event_package}.TickEvent.ServerTickEvent event) {{ TestDriver.classicServerTick(event); }}
'''
        if mc == "1.7.10":
            event = fml + ".common.event.FMLLoadCompleteEvent"
            sources[event] = f"package {fml}.common.event; public class FMLLoadCompleteEvent {{}}"
            entry += f'''
    @{annotation}.EventHandler
    public void loadComplete({event} event) {{ TestDriver.awaitLegacySoundStartup(); }}
'''
    else:
        entry = f'    public LoaderEntry() {{ TestDriver.registerPort("{loader}"); }}'
    sources[PACKAGE + ".LoaderEntry"] = f'''package {PACKAGE};
@{annotation}({arguments})
public final class LoaderEntry {{
{entry}
}}
'''
    return sources


def forge_pack_metadata(client_jar):
    """从实际启动的客户端读取资源包和数据包的格式。"""
    with ZipFile(client_jar) as jar:
        formats = json.loads(jar.read("version.json"))["pack_version"]
    return json.dumps({"pack": {
        "description": "Areas Hint In-Game Tests",
        "min_format": [formats["resource_major"], formats["resource_minor"]],
        "max_format": [formats["data_major"], formats["data_minor"]],
    }})


def build_driver(loader, mc, destination, *, classpath, javac="javac", client_jar=None):
    """classpath 使用该实例的运行库。构建 JDK 支持 8 及以上，输出字节码兼容 Java 8。"""
    metadata = loader_files(loader, mc)
    if loader == "forge" and version_tuple(mc) >= (26,):
        # Forge 26.x 会在加载警告界面关闭事件总线，测试模组也需要有效的资源包描述。
        if client_jar is None:
            raise ValueError("Forge 26.x 测试驱动需要客户端 JAR 来确定资源包格式")
        metadata["pack.mcmeta"] = forge_pack_metadata(client_jar)
    destination = Path(destination)
    destination.parent.mkdir(parents=True, exist_ok=True)
    # Mojang 历代客户端均携带 Gson，显式限用此库可避免跨版本引用 MC 的混淆类名。
    gson = [Path(p).resolve() for p in classpath if Path(p).name.startswith("gson-")
            and Path(p).is_file() and not Path(p).stem.endswith(("-sources", "-javadoc"))]
    if not gson:
        raise ValueError("客户端运行库中缺少 gson-*.jar")
    with tempfile.TemporaryDirectory(dir=destination.parent, prefix="driver-build-") as directory:
        temp = Path(directory)
        classes = temp / "classes"
        classes.mkdir()
        files = sorted(SOURCE.rglob("*.java"))
        for name, source in _registration(loader, mc).items():
            file = temp / "src" / (name.replace(".", "/") + ".java")
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text(source, encoding="utf-8")
            files.append(file)
        # 参数文件兼容 Windows 命令长度和工作目录中的空格、中文。
        version = subprocess.run([str(javac), "-version"], capture_output=True, check=True)
        match = re.search(rb"javac (?:1\.)?(\d+)", version.stdout + version.stderr)
        if match is None or int(match.group(1)) < 8:
            raise ValueError("测试驱动需要 JDK 8 或更新版本的 javac")
        # 新 JDK 通过 --release 同时限定可链接的类库，防止测试代码意外调用 Java 9+ 专有方法。
        target = ["--release", "8"] if int(match.group(1)) > 8 else ["-source", "8", "-target", "8"]
        options = ["-encoding", "UTF-8", "-proc:none", *target,
                   "-Xlint:-options", "-cp", os.pathsep.join(map(str, gson)), "-d", str(classes)]
        argfile = temp / "compile.args"
        with argfile.open("w", encoding="utf-8", newline="\n") as stream:
            for arg in [*options, *map(str, files)]:
                stream.write('"' + arg.replace("\\", "/").replace('"', '\\"') + '"\n')
        subprocess.run([str(javac), "-J-Dfile.encoding=UTF-8", "@" + str(argfile)], check=True)
        prepared = temp / "driver.jar"
        with ZipFile(prepared, "w", ZIP_DEFLATED) as jar:
            for path in sorted((classes / "areahint" / "testdriver").rglob("*.class")):
                jar.write(path, path.relative_to(classes).as_posix())
            for name, value in metadata.items():
                jar.writestr(name, value)
        os.replace(prepared, destination)
    return destination
