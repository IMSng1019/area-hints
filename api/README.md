# Areas Hint Java API v1

联动模组通过 [`areahint.api.v1`](src/main/java/areahint/api/v1/) 访问域名。游戏服务端负责玩法判定和保存，客户端可读取本地玩家所在域名、边界与公开字段。

## 引入依赖

在 Areas Hint 仓库根目录运行 `.\gradlew.bat :1.20.4:areaHintsApiJar`，得到 `versions/1.20.4/build/api/area-hints-api-1.0.0.jar`。将这个 Java 8 接口包复制到联动项目的 `libs/`，在联动项目的 `build.gradle` 中添加以下编译依赖。

```groovy
dependencies {
    compileOnly files('libs/area-hints-api-1.0.0.jar')
}
```

运行时安装与当前游戏、加载器匹配且包含 API v1 的 Areas Hint 本体。联动模组无需打包接口类。若联动是可选功能，先检查模组 ID（Fabric 为 `areas-hint`，Forge 和 NeoForge 为 `areas_hint`）和 `areahint.api.v1.AreasHintApi` 类是否存在，再加载引用 API 的联动类。

## 注册与生命周期

服务端用 `AreasHintApi.server().onReload(callback)` 监听重载完成（包括内容未变的重载）。用 `onSnapshotChanged` 监听每个维度首次加载和实际内容变化。

初始化时取得**联动模组自身**的容器，传给下例的 `MusicIntegration` 构造器。`id` 指联动模组的登记 ID。接口会核对容器实例，直接传字符串或模组主类实例会被拒绝。

| 加载器 | 取得容器的表达式 |
| --- | --- |
| Fabric | `FabricLoader.getInstance().getModContainer(id).get()` |
| NeoForge、Forge 1.14.4 至 1.21.x | `ModList.get().getModContainerById(id).get()` |
| Forge 26.x | `ModList.getModContainerById(id).get()` |
| Forge 1.7.10、1.8.9、1.12.2 | `Loader.instance().getIndexedModList().get(id)` |

常规初始化只注册一次。监听器跨存档保留，停用联动时调用 `close()`。实时查询和写入在所属端游戏主线程执行，后台任务可持有不可变的 `AreaSnapshot` 并调用它的 `locate`。缓存结果时用 `sessionId()`、完整维度 ID 和 `revision()` 区分连接、维度与版本。

## 主要接口

| 目标 | 调用方式 |
| --- | --- |
| 在指定位置查询 | `server().locate(dimensionId, x, y, z)`，维度 ID 包含命名空间 |
| 从上级到下级查看路径 | `AreaLocation.path()` 返回所有命中的普通域名，`leaf()` 为最深的一项 |
| 列举或按真实名称查询 | `AreaSnapshot.areas()`、`findByName(name)`，历史数据可能重名 |
| 在个人目录或多人游戏中读取本地域名 | `client().current()`，可用 `source()` 区分来源 |
| 监听位置变化 | `server().onPlayerChange(listener)`、`client().onLocalChange(listener)` |
| 监听数据变化 | 两端的 `onSnapshotChanged(listener)`、服务端的 `onReload(callback)` |
| 提交内置属性修改 | `server().submit(actor, AreaEdit.recolor(area, color))` 或 `server().submit(actor, AreaEdit.subtitle(area, text))` |

`PlayerAreaChange.left()` 从内向外排列，`entered()` 从外向内排列。玩家从王宫走到同属王都的码头，事件只包含离开王宫、进入码头。域名身份按真实名称和维度匹配，显示名相同不影响判定。事件按游戏刻结束时的位置采样，一刻内穿过又离开的狭窄域名可能不会被观测到。

`INITIAL` 表示首次定位或故障恢复，`POSITION` 包括同维度传送，`DIMENSION_CHANGE` 表示跨维度，`RESPAWN` 表示重生，`DATA_CHANGE` 表示数据变更导致路径变化，`DISCONNECT` 表示离线。奖励类联动应筛选原因，另行记录任务是否已经完成。

## 联动示例

下面的类为每个普通域名保存一首曲目，在玩家进入主世界的“王都”时通知任务系统。`onArrival` 由任务模组提供。客户端和服务端都需注册相同的同步字段。

```java
import areahint.api.v1.*;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

public final class MusicIntegration implements AutoCloseable {
    private final AreaField<String> track;
    private final Subscription watch;

    public MusicIntegration(Object owner, Consumer<UUID> onArrival) {
        track = AreasHintApi.fields(owner).register("track", String.class, FieldVisibility.SYNCED);
        watch = AreasHintApi.server().onPlayerChange(change -> {
            if (change.cause() != ChangeCause.POSITION) return;
            for (AreaView area : change.entered()) {
                if ("minecraft:overworld".equals(area.dimensionId()) && "王都".equals(area.name())) {
                    onArrival.accept(change.playerId());
                }
            }
        });
    }

    // 服务端每次操作都重新查询，选中玩家所在的最深层域名。
    private Optional<AreaView> target(UUID playerId) {
        return AreasHintApi.server().locatePlayer(playerId).value().flatMap(AreaLocation::leaf);
    }

    public Optional<FieldWriteStatus> setTrack(UUID playerId, String song) {
        return target(playerId).map(area -> track.set(area, song));
    }

    public Optional<FieldWriteStatus> clearTrack(UUID playerId) {
        return target(playerId).map(track::remove);
    }

    // 仅在客户端调用。
    public Optional<String> localTrack() {
        return AreasHintApi.client().current().value()
            .flatMap(AreaLocation::leaf).flatMap(track::get);
    }

    // 服务端按真实发起人的权限和审批策略编辑内置字段。
    public Optional<EditResult> recolor(UUID playerId, String color) {
        ServerAreas server = AreasHintApi.server();
        return server.context(playerId).flatMap(actor -> target(playerId)
            .map(area -> server.submit(actor, AreaEdit.recolor(area, color))));
    }

    @Override public void close() { watch.close(); }
}
```

## 处理返回值

- **查询。** `server().locate("minecraft:overworld", 100, 64, 200)` 和 `locatePlayer` 返回 `Query<AreaLocation>`。仅 `READY` 有值，`leaf()` 为空表示未命中普通域名。`NOT_READY`、`NO_SESSION`、`PLAYER_OFFLINE`、`UNKNOWN_DIMENSION`、`LOAD_FAILED` 表示当前无法判断。示例为简洁起见将这些情况合并成空结果。
- **名称与层级。** `path()` 从顶级排到最深命中项，0.5 级维度域名单独从 `dimension()` 读取。按真实 `name()` 判断身份。`displayName()` 可显示联合域名，在域外回退到维度域名。`snapshot(dimensionId)` 的 `findByName` 返回全部同名结果，写入要求唯一匹配。
- **事件。** 从“王都 / 王宫”走到“王都 / 码头”，`left()` 仅含王宫，`entered()` 仅含码头。`POSITION` 包括同维度传送。首次采样、跨维度、重生、数据变更和离线有独立原因。仅曲目或颜色变化时用 `onSnapshotChanged` 刷新缓存。客户端可用 `onLocalChange` 监听本地玩家。
- **内置字段。** `AreaEdit.subtitle(area, text)` 可设置副字幕。请从真实的服务端操作中取得玩家 UUID，提交时重新取得 `context`。`APPLIED` 表示已生效，`PENDING_APPROVAL` 可通过 `requestId()` 追踪申请。`DENIED`、`INVALID`、`CONFLICT`、`IO_ERROR` 分别代表拒绝、参数错误、冲突和读写失败。

## 扩展字段规则

字段保存在域名的 `extensions.<模组 ID>.<字段名>` 下。键允许 1 至 128 个英文字母、数字、下划线、点和短横线，点是键的一部分。支持 `String`（UTF-8 最多 16384 字节）、`Boolean`、`Integer`、`Long` 和有限的 `Double`。`register(key, type)` 默认仅服务端可见。第四个参数 `copyOnSplit` 为 `true` 时，分割产生的新域名继承该字段，默认为 `false`。同一字段重复注册须保持定义一致。

`set` 新增或修改值，`remove` 仅删除指定域名上的该字段。返回 `CREATED`、`UPDATED`、`REMOVED` 或 `UNCHANGED`。失败状态与内置编辑同名。**每次成功写入后重新查询域名。** 旧视图仍代表历史数据，继续写入会遇到 `CONFLICT`。卸载联动模组会保留存档中的字段，未注册的字段不会同步给客户端。

扩展字段写入由联动模组在服务端自行授权。不要直接信任客户端提交的玩家 UUID、域名或字段值。命名空间用于区分数据归属，同一进程中的模组仍需相互信任。
