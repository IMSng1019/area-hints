"""在 Forge 的平台入口和旧版游戏源码合并后，生成可编译的目标源码。"""

import shutil
import sys
from pathlib import Path

import client
import server


def main():
    source, output = (Path(arg).resolve() for arg in sys.argv[1:3])
    version = tuple(map(int, sys.argv[3].split(".")))
    if output.parts[-4:] != ("build", "generated", "sources", "forgeLegacy"):
        raise ValueError(f"Unexpected output directory: {output}")
    # 清除上一次生成时留下的类，包括旧版本独有的 Mixin。
    if output.exists():
        shutil.rmtree(output)
    shutil.copytree(source, output)
    client.apply(output, version)
    server.apply(output, version)


if __name__ == "__main__":
    main()
