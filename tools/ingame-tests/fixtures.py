"""生成测试专用的平坦世界与域名文件，避免复用玩家存档。"""
import json
from zipfile import ZipFile

from suite import write_json
from targets import version_tuple


WORLD = "IngameTest"


def area(name, low, high, parent, color):
    corners = [(low, low), (high, low), (high, high), (low, high)]
    return {"name": name, "vertices": [dict(x=x, z=z) for x, z in corners],
            "second-vertices": [dict(x=x, z=z, y=z) for x, z in reversed(corners)],
            "altitude": {"min": -64, "max": 319}, "level": 2 if parent else 1,
            "base-name": parent, "signature": None, "color": color, "surfacename": None}


def seed_domains(game):
    root = game / "areas-hint"
    directory = root / ("localhost_" + WORLD)
    directory.mkdir(parents=True, exist_ok=True)
    config = dict(submit_approval=True, submit_urban_area=True, force_use_areahint=True,
                  default_gamemode="creative")
    write_json(root / "server-config.json", config)
    write_json(directory / "server-config.json", config)
    write_json(directory / "overworld.json", [
        area("IngameTown", 0, 32, None, "#16B9F2"),
        area("IngameMarket", 12, 20, "IngameTown", "#F541AA")])
    for dim in ("the_nether", "the_end"):
        write_json(directory / (dim + ".json"), [])
    write_json(directory / "dimensional_names.json", [
        dict(dimensionId="minecraft:" + dim, displayName=title, color="#FFFFFF")
        for dim, title in [("overworld", "IngameOverworld"), ("the_nether", "IngameNether"),
                           ("the_end", "IngameEnd")]])


def create_world(game, target, client_jar, *, dedicated=False, allow_commands=True):
    import nbtlib as n
    from nbtlib import Byte, Compound, Int, List, Long, String

    path = (game if dedicated else game / "saves") / WORLD
    path.mkdir(parents=True)
    version = version_tuple(target.mc)
    # 旧客户端 JAR 没有 version.json，1.9 之前亦无 DataVersion。
    with ZipFile(client_jar) as archive:
        manifest = json.loads(archive.read("version.json")) if "version.json" in archive.namelist() else {}
    data_version = manifest.get("world_version", {"1.12.2": 1343}.get(target.mc))
    if isinstance(data_version, dict):
        data_version = data_version["version"]
    level = Compound({
        "LevelName": String(WORLD), "version": Int(19133), "GameType": Int(1),
        "allowCommands": Byte(allow_commands), "initialized": Byte(1), "Difficulty": Byte(0),
        "hardcore": Byte(0), "Time": Long(6000), "DayTime": Long(6000),
        "SpawnX": Int(-4), "SpawnY": Int(80), "SpawnZ": Int(16),
        "RandomSeed": Long(13), "MapFeatures": Byte(0), "generatorName": String("flat"),
        "generatorVersion": Int(0), "LastPlayed": Long(1),
        "GameRules": Compound({"doDaylightCycle": String("false"), "doMobSpawning": String("false")}),
    })
    if data_version:
        level["DataVersion"] = Int(data_version)
        level["Version"] = Compound({"Name": String(target.mc), "Id": Int(data_version),
                                     "Series": String("main"), "Snapshot": Byte(0)})
    if version >= (1, 13):
        floor_height = 143 if version >= (1, 18) else 79
        layers = List[Compound]([Compound({"block": String("minecraft:bedrock"), "height": Int(1)}),
                                 Compound({"block": String("minecraft:stone"), "height": Int(floor_height)})])
    if version >= (1, 16):
        settings = Compound({"biome": String("minecraft:plains"), "layers": layers,
                             "features": Byte(0), "lakes": Byte(0),
                             "structures": Compound({"structures": Compound()}),
                             "structure_overrides": List[String]([])})
        dims = Compound({"minecraft:overworld": Compound({"type": String("minecraft:overworld"),
            "generator": Compound({"type": String("minecraft:flat"), "settings": settings})})})
        for dim, preset in [("the_nether", "nether"), ("the_end", "end")]:
            source = Compound({"type": String("minecraft:the_end" if dim == "the_end" else "minecraft:multi_noise")})
            if dim == "the_nether":
                source["preset"] = String("minecraft:nether")
            if version < (1, 18):
                source["seed"] = Long(13)
            dims["minecraft:" + dim] = Compound({"type": String("minecraft:" + dim),
                "generator": Compound({"type": String("minecraft:noise"), "seed": Long(13),
                                       "settings": String("minecraft:" + preset), "biome_source": source})})
        gen = Compound({"seed": Long(13), "generate_features": Byte(0), "generate_structures": Byte(0),
                        "bonus_chest": Byte(0), "dimensions": dims})
        level["DataPacks"] = Compound({"Enabled": List[String]([String("vanilla")]), "Disabled": List[String]([])})
        if version >= (26,):
            level["spawn"] = Compound({"pos": n.IntArray([-4, 80, 16]), "dimension": String("minecraft:overworld"),
                                       "yaw": n.Float(-90), "pitch": n.Float(0)})
            level["difficulty_settings"] = Compound({"difficulty": String("peaceful"),
                                                      "locked": Byte(0), "hardcore": Byte(0)})
            data = path / "data" / "minecraft"
            data.mkdir(parents=True)
            n.File({"data": gen, "DataVersion": Int(data_version)}, gzipped=True).save(data / "world_gen_settings.dat")
        else:
            level["WorldGenSettings"] = gen
    elif version >= (1, 13):
        # 扁平化后的旧世界从 NBT 复合标签读取地层，传字符串会退回地面仅 Y=4 的预设。
        level["generatorOptions"] = Compound({"biome": String("minecraft:plains"), "layers": layers,
                                              "structures": Compound()})
    else:
        level["generatorOptions"] = String("2;7,79x1;1" if version < (1, 8) else
                                           "3;minecraft:bedrock,79*minecraft:stone;1;")
    n.File({"Data": level}, gzipped=True).save(path / "level.dat")
    seed_domains(game)
