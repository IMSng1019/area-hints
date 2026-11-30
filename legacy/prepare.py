"""从 Stonecutter 共享源码和版本覆盖生成旧版 Fabric 的完整源码树。"""

from pathlib import Path
import shutil
import sys

from client import transform as client
from gui import transform as gui
from shared import transform as shared


def main(baseline: Path, output: Path, version: str):
    # 只覆盖本任务专属的生成目录，删除已从上游移除的类和资源。
    if output.resolve().parts[-3:] != ("build", "generated", "legacy"):
        raise ValueError(f"Unexpected output directory: {output}")
    if output.exists():
        shutil.rmtree(output)
    shutil.copytree(baseline / "build/generated/stonecutter", output)
    shutil.copytree(baseline / "src", output, dirs_exist_ok=True)
    # 早期 Fabric API 的模组 ID 为 fabric，后续旧版发行物也提供这个别名。
    metadata = output / "main/resources/fabric.mod.json"
    metadata.write_text(metadata.read_text("utf-8").replace('"fabric-api":', '"fabric":'), "utf-8")
    client.apply(output, version)
    gui.apply(output, version)
    shared.apply(output, version)
    if version == "1.16.5":
        from client import render116
        render116.apply(output)


if __name__ == "__main__":
    main(Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3])
