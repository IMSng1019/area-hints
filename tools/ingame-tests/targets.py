"""从项目的发布基线生成逐游戏版本的实机测试矩阵。"""
from dataclasses import dataclass
from pathlib import Path
import os


ROOT = Path(__file__).resolve().parents[2]


def version_tuple(version):
    return tuple(map(int, version.split(".")))


def properties(path):
    return dict(line.split("=", 1) for line in path.read_text("utf-8").splitlines()
                if "=" in line and not line.lstrip().startswith(("#", "!")))


# 对应仓库发布清单中的真实加载器构建，相邻 MC 可以共享模组包，但不能共用加载器。
FORGE = {
    "1.7.10": "10.13.4.1614", "1.8.9": "11.15.1.2318", "1.12.2": "14.23.5.2859",
    "1.14.4": "28.2.26", "1.16.5": "36.2.34", "1.18": "38.0.17", "1.18.1": "39.1.2",
    "1.18.2": "40.3.12", "1.19": "41.1.0", "1.19.1": "42.0.9", "1.19.2": "43.5.2",
    "1.19.3": "44.1.23", "1.19.4": "45.4.5", "1.20": "46.0.14", "1.20.1": "47.4.29",
    "1.20.2": "48.1.0", "1.20.3": "49.0.2", "1.20.4": "49.2.13", "1.20.6": "50.2.15",
    "1.21": "51.0.33", "1.21.1": "52.1.21", "1.21.3": "53.1.16", "1.21.4": "54.1.22",
    "1.21.5": "55.1.18", "1.21.6": "56.0.9", "1.21.7": "57.0.3", "1.21.8": "58.1.26",
    "1.21.9": "59.0.5", "1.21.10": "60.1.18", "1.21.11": "61.1.0",
    "26.1": "62.0.9", "26.1.1": "63.0.2", "26.1.2": "64.1.5", "26.2": "65.1.5", "26.3": "66.1.9",
}
NEOFORGE = {
    "1.20.1": "47.1.106", "1.20.2": "20.2.93", "1.20.3": "20.3.8-beta", "1.20.4": "20.4.253",
    "1.20.5": "20.5.21-beta", "1.20.6": "20.6.144", "1.21": "21.0.167", "1.21.1": "21.1.268",
    "1.21.2": "21.2.1-beta", "1.21.3": "21.3.100", "1.21.4": "21.4.161", "1.21.5": "21.5.97",
    "1.21.6": "21.6.20-beta", "1.21.7": "21.7.25-beta", "1.21.8": "21.8.57",
    "1.21.9": "21.9.16-beta", "1.21.10": "21.10.64", "1.21.11": "21.11.42",
    "26.1": "26.1.0.19-beta", "26.1.1": "26.1.1.6-beta", "26.1.2": "26.1.2.130",
    "26.2": "26.2.0.95", "26.3": "26.3.0.118",
}


@dataclass(frozen=True)
class Target:
    loader: str
    mc: str
    baseline: str
    java: int
    loader_version: str

    @property
    def key(self):
        return f"{self.loader}-{self.mc}"

    def build(self):
        """返回仓库现有包装器命令和确切的成品路径。"""
        base = self.baseline
        wrapper = "gradlew.bat" if os.name == "nt" else "gradlew"
        cmd = [str(ROOT / wrapper)]
        platform = ROOT / self.loader
        node = platform / "versions" / base
        if self.loader == "fabric":
            modern = version_tuple(base)[0] >= 26
            output = (ROOT / "modern" if modern else ROOT) / "versions" / base / "build"
            cmd.append((":" + ("modern:" if modern else "") + base + ":build"))
        elif self.java == 8:
            cmd = [str(platform / "classic" / wrapper), "-p", str(node), "build"]
            output = node / "build"
        elif version_tuple(base) <= (1, 20, 4):
            cmd.extend(["-p", str(node), "build"])
            output = node / "build"
        elif version_tuple(base)[0] >= 26:
            cmd.extend(["-p", str(platform / "modern"), f"-Pminecraft={base}", "build"])
            output = platform / "modern" / "build" / base
        else:
            cmd.extend(["-p", str(platform), f"-PtargetMc={base}", "build"])
            output = platform / "build" / base
        cfg = properties(ROOT / "gradle.properties")
        filename = f"{cfg['archives_base_name']}-{self.loader}-{base}-{cfg['mod_version']}.jar"
        return cmd, output / "libs" / filename


def matrix():
    cfg = properties(ROOT / "gradle.properties")
    for p in (ROOT / "versions").glob("*/gradle.properties"):
        cfg.update(properties(p))
    fabric = {}
    for key, base in cfg.items():
        if key != f"deps.{base}.minecraft":
            continue
        prefix = f"deps.{base}."
        for mc in cfg.get(prefix + "mc_depends", base).split(","):
            if mc in fabric:
                raise ValueError(f"Fabric {mc} 对应多个发布包")
            fabric[mc] = Target("fabric", mc, base, int(cfg.get(prefix + "java", 17)), cfg[prefix + "loader"])
    targets = list(fabric.values())
    for loader, versions in (("forge", FORGE), ("neoforge", NEOFORGE)):
        for mc, loader_version in versions.items():
            base = fabric[mc].baseline if mc in fabric else mc
            if loader == "neoforge" and mc == "1.20.3":
                base = mc
            java = 8 if loader == "forge" and version_tuple(mc) <= (1, 16, 5) else fabric[mc].java
            targets.append(Target(loader, mc, base, java, loader_version))
    return sorted(targets, key=lambda target: (target.loader, version_tuple(target.mc)))
