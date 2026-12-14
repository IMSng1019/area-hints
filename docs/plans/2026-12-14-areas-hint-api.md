# Areas Hint 域名 API 设计提案

> 本文保留基于 `4.9.0` 的历史设计提案。当前接口、构建命令及可编译的联动示例见 [API v1 接入指南](../../api/README.md)。

## 首版联动场景

| 联动 | 调用方需要知道什么 | 建议入口 |
| --- | --- | --- |
| 任务模组 | 玩家刚进入王都，还是从王都内的王宫走到码头？ | 服务端订阅 `onPlayerChange`，检查本次新进入的域名 |
| 传送点、商店 | 指定坐标属于哪个域名？它的上级有哪些？ | 服务端按坐标或在线玩家 UUID 查询完整路径 |
| 地图、HUD、背景音乐 | 当前该显示什么名字？边界或颜色更新了吗？ | 客户端读取当前域名、订阅本地变化，地图按快照版本刷新 |
| 自定义玩法 | 音乐模组怎样为王宫设置曲目，任务模组怎样独立维护入场条件？ | 注册各自的扩展字段，在指定域名上增、查、改、删 |

**建议首版提供查询、事件和自定义字段。** 普通域名的内置字段保持只读，联动模组可以独立维护自己的扩展字段。内置字段的编辑需要处理玩家身份、权限和审批，放到第二阶段。HTTP、脚本绑定和插件桥接可作为后续独立适配器。

## 接入示例

假设主世界有一级域名“王都”，下辖二级域名“王宫”和“码头”。王宫的联合域名为“皇城”。下面的方法放在联动模组里，使用 `areahint.api.v1` 和 JDK 标准类型。

```java
// 站在王宫内也算身处王都。空结果表示暂时无法判断。
static Optional<Boolean> inCapital(UUID playerId) {
    return AreasHintApi.server().locatePlayer(playerId).value()
        .map(here -> "minecraft:overworld".equals(here.dimension().id())
            && here.path().stream().anyMatch(area -> "王都".equals(area.name())));
}

// 只处理同维度的位置变化，包含同维度传送。重登、重生和重载不会触发这项任务。
static Subscription watchCapital(Consumer<UUID> onArrival) {
    return AreasHintApi.server().onPlayerChange(change -> {
        if (change.cause() != ChangeCause.POSITION) return;
        for (AreaView area : change.entered()) {
            if ("minecraft:overworld".equals(area.dimensionId()) && "王都".equals(area.name())) {
                onArrival.accept(change.playerId());
            }
        }
    });
}

// 客户端显示“皇城”。没有命中普通域名时显示维度域名，等待同步时暂不绘制。
static Optional<String> hudLabel() {
    return AreasHintApi.client().current().value().map(AreaLocation::displayName);
}

// 音乐模组初始化时登记一次曲目字段，保存返回的句柄供后续读写。
static AreaField<String> registerTrack(FieldRegistry music) {
    return music.register("track", String.class, FieldVisibility.SYNCED);
}
```

任务模组在初始化时注册一次，保存返回的 `Subscription`，停用联动时调用 `close()`。如果任务只能完成一次，由任务模组记录完成状态。玩家真正离开后再进城，API 仍会报告新的一次进入。

## 公共接口

`AreasHintApi.server()` 和 `AreasHintApi.client()` 分别返回 `ServerAreas` 和 `ClientAreas`。两个入口都可在模组初始化时取得。单人游戏内两端同时存在，始终由调用方显式选择。公共类型只依赖 JDK，专服加载入口时无需解析任何客户端游戏类。

```java
public interface ServerAreas {
    Query<AreaLocation> locate(String dimensionId, double x, double y, double z);
    Query<AreaLocation> locatePlayer(UUID playerId);
    Query<AreaSnapshot> snapshot(String dimensionId);
    Subscription onPlayerChange(Consumer<PlayerAreaChange> listener);
    Subscription onSnapshotChanged(Consumer<AreaSnapshot> listener);
}

public interface ClientAreas {
    Query<AreaLocation> current();
    Query<AreaSnapshot> snapshot();
    Subscription onLocalChange(Consumer<PlayerAreaChange> listener);
    Subscription onSnapshotChanged(Consumer<AreaSnapshot> listener);
}

public interface Query<T> {
    QueryStatus status();
    Optional<T> value();
}

public interface AreaSnapshot {
    UUID sessionId();
    long revision();
    DataSource source();
    DimensionView dimension();
    List<AreaView> areas();
    List<AreaView> findByName(String name);
    AreaLocation locate(double x, double y, double z);
}

public interface AreaLocation {
    UUID sessionId();
    long revision();
    DataSource source();
    DimensionView dimension();
    List<AreaView> path();
    Optional<AreaView> leaf();
    String displayName();
}

public interface PlayerAreaChange {
    UUID playerId();
    ChangeCause cause();
    Optional<AreaLocation> before();
    Optional<AreaLocation> after();
    List<AreaView> left();
    List<AreaView> entered();
}

public interface Subscription extends AutoCloseable {
    @Override void close();
}

public enum QueryStatus {
    READY, NO_SESSION, NOT_READY, PLAYER_OFFLINE, UNKNOWN_DIMENSION, LOAD_FAILED
}

public enum ChangeCause {
    INITIAL, POSITION, DIMENSION_CHANGE, RESPAWN, DATA_CHANGE, DISCONNECT
}

public enum DataSource { SERVER, SYNCED, PERSONAL }

public interface FieldRegistry {
    default <T> AreaField<T> register(String key, Class<T> type) {
        return register(key, type, FieldVisibility.SERVER_ONLY);
    }
    <T> AreaField<T> register(String key, Class<T> type, FieldVisibility visibility);
}

public interface AreaField<T> {
    Optional<T> get(AreaView area);
    FieldWriteStatus set(AreaView area, T value);
    FieldWriteStatus remove(AreaView area);
}

public enum FieldVisibility { SERVER_ONLY, SYNCED }

public enum FieldWriteStatus {
    CREATED, UPDATED, REMOVED, UNCHANGED, CONFLICT, DENIED, INVALID, IO_ERROR
}
```

### 查询结果与身份

- `Query.value()` 仅在 `READY` 时有值。其余状态区分 `NO_SESSION`（未开服或未连接）、`NOT_READY`（等待数据）、`PLAYER_OFFLINE`、`UNKNOWN_DIMENSION` 和 `LOAD_FAILED`。调用方可以据此延后任务判定。无效坐标（NaN 或无穷大）属于调用错误，抛出 `IllegalArgumentException`。
- `DimensionView` 提供 `id()`、`displayName()`、`supportsPolygons()`。维度域名的概念等级为 0.5，单独返回。普通域名的 `level()` 保持正整数。已知但没有多边形文件映射的自定义维度只返回维度信息，`supportsPolygons()` 为假。始终匹配完整维度 ID，`other:overworld` 不能借用主世界数据。
- `path()` 从顶级排到最深命中项。王宫内返回 `[王都, 王宫]`，`leaf()` 为王宫。身处普通域名之外仍为 `READY`，路径为空，`leaf()` 为空，显示名回退到维度域名。未命名维度显示完整 ID。
- 每次开服或客户端连接分配独立的 `sessionId`。同一会话内，以完整维度 ID 和真实 `name` 识别普通域名。`surfacename` 只参与显示。改名会使旧名称失效，首版不为 JSON 补写永久 ID。
- `areas()` 保留文件顺序。`findByName` 精确匹配真实名称，返回所有匹配项。对能加载重名记录的版本，位置查询沿用原有选择规则。联动方绑定唯一目标时应要求恰好一项，同一路径的同名记录无法可靠区分。经典 Forge 沿用现有的重名加载失败规则。

### 只读数据

| 对象 | 对外字段与规则 |
| --- | --- |
| `AreaView` 身份 | `dimensionId()`、`name()`、`level()`、`baseName()`。`baseName` 对应 `base-name`，允许缺省 |
| `AreaView` 显示 | `surfaceName()` 对应 `surfacename`。`displayName()` 优先非空白联合域名，再取真实名称。`color()` 保留十六进制或 `FLASH_*` 语义。另有可选副字幕和副字幕颜色 |
| `AreaView` 属性 | `type()` 缺省为 `rural`。`signatures()` 返回原签名与附加签名去重后的只读列表。`gamemode()` 只表示域名显式设置，不推算玩家实际模式 |
| `AreaView` 几何 | `vertices()` 为只读的一级顶点 `(x, z)` 列表。`bounds()` 提供 `minX/maxX/minZ/maxZ`，隐藏 `second-vertices` 的存储差异。`minY()/maxY()` 为空表示该方向无限制 |
| `AreaLocation` 显示 | `displayName()` 取最深命中项的显示名或维度域名。标题样式、动画、隐藏上级标题等客户端设置不改变路径和事件 |

可选文本用 `Optional<String>`，可选高度用 `OptionalDouble`。对象和嵌套列表均不可修改，禁止直接返回内部 `AreaData`、可变顶点、Gson 对象或世界目录。地图批量查询时只取一次 `snapshot`，在同一版本上反复调用 `locate`。

## 自定义域名字段

以“王宫”的域名 JSON 片段为例。音乐和任务模组可以使用相同的字段名 `enabled`，也可以独立删除自己的字段。

```json
{
  "name": "王宫",
  "level": 2,
  "base-name": "王都",
  "extensions": {
    "palace_music": { "enabled": true, "track": "palace_music:royal_hall" },
    "city_quests": { "enabled": true, "required_rank": 3 }
  }
}
```

### 注册与读写

1. **登记定义。** 模组在初始化时通过 `AreasHintApi.fields(owner)` 获取自己的 `FieldRegistry`。`owner` 由加载器适配层依据注册方身份提供，一个命名空间对应一个模组。重复登记相同定义返回原句柄，类型或可见性冲突时报错。登记本身不改任何域名文件。
2. **读写单个域名。** `track` 是上例登记的 `AreaField<String>`，表中每一行的 `palace` 均指服务端新查询到的王宫。操作仅影响这个域名的 `extensions.palace_music.track`，其他共享联合域名的区域保持原样。

| 操作 | 调用 | 结果 |
| --- | --- | --- |
| 新增 | `track.set(palace, "palace_music:royal_hall")` | 字段不存在时返回 `CREATED` |
| 读取 | `track.get(palace)` | 返回该快照上的值，缺省时为 `Optional.empty()` |
| 修改 | `track.set(palace, "palace_music:evening")` | 已有值改变时返回 `UPDATED` |
| 删除 | `track.remove(palace)` | 返回 `REMOVED`，保留 `enabled` 和任务模组的全部数据 |

3. **明确删除范围。** 删除只移除指定域名上的值。最后一个字段被删后清理空的模组对象，最后一个模组对象被删后省略 `extensions`。写入相同值或重复删除返回 `UNCHANGED`。`false`、`0` 和空字符串都是有效值，禁止用 `null` 表示删除。卸载模组不会清除存档数据。
4. **限制可写内容。** 首版接受 `String`、`Boolean`、`Integer`、`Long` 和有限的 `Double`，按字段类型及大小校验。键名只表示单个字段，不解析为 JSON 路径。新增字段无需修改 Areas Hint 源码。内置的 `name`、`vertices`、`level`、`signature` 等字段以及其他模组的命名空间无法通过这个接口改写。命名空间防止联动误写，同进程模组仍需相互信任。

### 持久化与同步

- **写入以服务端为准。** 服务端主线程只接受本会话的正式 `AreaView`，核对所属维度、唯一真实名称和快照版本。过期、重名或目标消失时返回 `CONFLICT`，调用方重新查询后决定是否重试。每次写入成功后都应获取新视图。联动模组负责验证玩家发起的业务请求，客户端没有直接写入通道。
- **保留其他数据。** 在最新正式记录上只合并目标字段，原子保存成功后更新快照并通知 `onSnapshotChanged`，不触发玩家进出事件。保存失败返回 `IO_ERROR`，旧值继续生效。拒绝越权写入返回 `DENIED`，非法值返回 `INVALID`。旧审批、可视化编辑和客户端提交的整条记录均不能覆盖其间新写入的扩展字段。
- **默认仅服务端可见。** 仅已注册、类型合法且声明为 `SYNCED` 的字段可下发，如曲目 ID。任务条件、未注册字段和类型不匹配的旧值留在服务端。客户端只读。同步按各端可见的内容计算版本，服务端私有字段更新无需向客户端广播。高频计数、逐玩家进度和密钥不适合写入域名文件。
- **跟随真实域名。** 改名、改色、调整边界保留扩展字段。删除域名同时删除其字段，重建同名域名从空数据开始。分割产生多个新域名时，建议默认不复制奖励等配置，允许字段所有者显式声明可复制。旧文件不含 `extensions` 仍可读取。

### 现有代码需要配合的地方

[FileManager](../../src/main/java/areahint/file/FileManager.java) 会将域名列表读入 `AreaData` 再写出，[JsonHelper](../../src/main/java/areahint/file/JsonHelper.java) 和 [AreaDataConverter](../../src/main/java/areahint/util/AreaDataConverter.java) 还有显式字段转换。各路径都必须保留完整 `extensions`，包括暂时卸载的模组和未知类型的原始数据。不能依赖已注册字段列表重建存档。

[ServerNetworking](../../src/main/java/areahint/network/ServerNetworking.java) 目前会发送文件原文。实现前要统一过滤普通同步、分片、审批预览及编辑响应中的扩展数据，并在 `modern/src/` 和经典 Forge 对应路径执行相同规则。集成服要区分服务端原始记录与客户端可见视图，即使双方共用同一个文件。降级到没有扩展字段支持的旧模组可能丢字段或发送原文，降级前需备份并移出私有数据。

## 玩家进出事件

一个玩家的一次切换只发一个 `PlayerAreaChange`。同一维度下比较新旧路径的最长公共前缀，保留共同上级。`left()` 从最深层向外排列，`entered()` 从外向内排列。跨维度时共同前缀必为空，即使两边都有同名域名。

| 切换前 | 切换后 | `left()` | `entered()` | 任务示例触发 |
| --- | --- | --- | --- | --- |
| 主世界域外 | 王都 / 王宫 | 空 | 王都、王宫 | 一次 |
| 王都 / 王宫 | 王都 / 码头 | 王宫 | 码头 | 否 |
| 王都 / 码头 | 王都 | 码头 | 空 | 否 |
| 王都 / 王宫 | 主世界域外 | 王宫、王都 | 空 | 否 |
| 王都 | 下界的王都 | 主世界的王都 | 下界的王都 | 否 |
| 王都 / 王宫 | 管理员将王宫改名为内殿 | 王宫 | 内殿 | 否 |

`cause()` 说明触发原因。普通位置变化为 `POSITION`，包括同维度传送。跨维度为 `DIMENSION_CHANGE`，重生为 `RESPAWN`，正式数据变更导致的路径变化为 `DATA_CHANGE`。只改颜色、副字幕或联合域名时，仅通知 `onSnapshotChanged`。从王宫走到同样叫“皇城”的另一个域名，仍按真实名称判定切换。

- 有位置监听者时，在对应端每刻结束采样一次。坐标、维度和快照版本均未变化时跳过几何计算。服务端读取自身的玩家坐标，独立于游戏模式开关和客户端日志。客户端限本地玩家。事件按采样点判定，不补发两次采样间穿过的狭窄域名。
- 第一次有效采样为 `INITIAL`，`before()` 为空。离线为 `DISCONNECT`，`after()` 为空。缺失的一端按空路径计算。首个监听者接入时建立基线，后续监听者可主动查询初始状态。取消最后一个监听后释放跟踪状态。
- 快照变更时先发布新快照，再按上次坐标重算旧位置，按需发 `DATA_CHANGE`，最后处理本刻移动。普通采样路径相同不发事件。重生、跨维度优先于上述比较，两者同时发生记为 `RESPAWN`。目标维度等待同步时保留切换前的路径，数据就绪后一次通知。加载失败时暂停比较，恢复后以 `INITIAL` 重建基线。
- `Subscription` 继承 `AutoCloseable`，`close()` 可重复调用且不抛受检异常。订阅持续到主动取消，世界状态在停服或断线时清理。按注册顺序在对应端主线程回调，单个监听器抛出的异常记录后隔离。事件不可取消。回调内的传送等操作在下次采样处理。

## 接入现有代码

### 查询与同步

1. **复用域名判定。** 从 [AreaGamemodeResolver](../../src/main/java/areahint/gamemode/AreaGamemodeResolver.java) 提取能返回完整路径的查询，原 `findArea` 取最后一项。沿用 [AreaSpatialIndex](../../src/main/java/areahint/geometry/AreaSpatialIndex.java) 的高度、二级顶点、中心距离和同距文件顺序，再做多边形判断。只在选中的上级下继续查找，保持原有高度跳级规则。路径取自本次实际命中过程，避免按名字反查时串到同名上级。怪物保护有独立的几何规则，保持原状。
2. **服务端发布正式数据。** 在 [Areashint](../../src/main/java/areahint/Areashint.java) 完成世界目录初始化、审批事务恢复和维度域名加载后建立快照。正式写入、审批通过、维度名称变更和 `/areahint reload` 共用刷新入口。对照 [ServerNetworking](../../src/main/java/areahint/network/ServerNetworking.java) 的广播路径核对覆盖范围，刷新由提交成功触发，零在线玩家或发包失败也要更新。草稿、审批预览、拒绝与回滚不进入快照。
3. **客户端只读当前维度。** 在 [ClientNetworking](../../src/client/java/areahint/network/ClientNetworking.java) 接收完整文件、[AreaDetector](../../src/client/java/areahint/detection/AreaDetector.java) 换入新索引后发布。`DataSource` 区分服务端正式数据 `SERVER`、客户端同步副本 `SYNCED` 和个人目录 `PERSONAL`。本地查询独立于标题开关。旧连接的异步结果和等待同步超时后的旧缓存不能标成 `SYNCED`。切换数据源时重建会话。发奖励与权限判定只用服务端结果。
4. **快照一致性。** 在所属端主线程调用实时入口，已取得的只读快照可跨线程查询。每个会话按维度维护单调递增的 `revision`，首次发布和实际内容改变时通知一次，重复广播与无变化重载不递增。有效空数组发布为空快照，解析失败返回 `LOAD_FAILED`，不模拟全员离域。旧快照仍可读，但只代表历史。手工改文件后用重载命令生效。查询本身不读盘、不发包。

### 多版本与分发

建议只维护一份 `api/src/main/java/areahint/api/v1/`，公共接口按 Java 8 编译，兼容[经典 Forge 的编译目标](../../forge/gradle/classic.gradle)。现有模组各自保留原 Java 版本。加载器类型、游戏对象、映射名和事件总线留在适配层。

| 源码路径 | 接入重点 |
| --- | --- |
| `src/`、`legacy/` 及复用这些源码的 Fabric、Forge、NeoForge 节点 | 接服务端生命周期、数据提交和客户端索引，核对旧版源码转换与各版本覆盖文件 |
| `modern/src/` 和 Forge、NeoForge 的 `modern/` | 26.x 使用相同的公共类型，在独立的游戏源码中适配，复用相同测试数据 |
| `forge/classic/` 的 1.7.10、1.8.9、1.12.2、1.14.4、1.16.5 | 由 [ClassicAreas](../../forge/classic/shared/src/main/java/areahint/classic/ClassicAreas.java) 的 `Dimension.find` 提供路径，沿用本地解析与维度映射，分别接通 `legacyfml` 和 `fml` 生命周期 |

开发者使用单独的 `area-hints-api` JAR 作为 `compileOnly` 依赖。运行时由模组本体携带同一份 API，联动模组不要重复打包。可选联动先检查模组 ID（Fabric 为 `areas-hint`，Forge 和 NeoForge 为 `areas_hint`）和支持 v1 的最低模组版本，再加载联动类。API 单独版本化，v1 保留已发布方法签名与含义，破坏兼容的改动进入新包。

## 第二阶段的内置字段编辑接口

建议先开放 `submit(EditContext actor, AreaEdit edit)`，支持改色和设置副字幕。`EditContext` 由服务端适配层从真实操作上下文创建。`AreaEdit` 携带会话、维度、真实名称、预期版本和具体操作参数。调用方不能指定权限等级或跳过审批。

复用[改色](../../src/main/java/areahint/command/RecolorCommand.java)与[副字幕](../../src/main/java/areahint/subtitle/SubtitleCommand.java)的权限节点、签名规则和参数校验，再走现有[审批流程](../../src/main/java/areahint/approval/ApprovalManager.java)。结果区分 `APPLIED`、`PENDING_APPROVAL`（含申请编号）、`DENIED`、`INVALID` 和 `CONFLICT`。审批通过提交时再次校验冲突。仅正式提交成功才刷新快照和同步客户端。

## 首版验收

1. 对照 [AreaGamemodeResolverTest](../../src/test/java/areahint/gamemode/AreaGamemodeResolverTest.java) 验证高度上下界、凹多边形、边界点、重叠同距和上级选择。对有效域名，同一位置的 `leaf()` 应和原检测一致。分别保留经典版与主线对异常旧文件的既有规则。
2. 把上表转为事件测试，追加同名联合域名、标题关闭、静止改边界、重复重载、审批驳回、断线重连、空数据与损坏文件恢复。验证无监听时无新增玩家扫描，历史快照不随新数据变化。
3. 用同一个示例联动模组的公共代码验证三种加载器，覆盖 Java 8 经典版、1.20.4 基线、1.21.x 和 26.x，核对全部构建节点的公开签名。验证专服不加载客户端类、单人两端事件隔离、可选依赖缺失时联动模组仍可启动。
4. 让两个模组分别增改同名字段，删除其中一个值，验证另一个值不变。覆盖卸载后改色、重启重装、旧审批提交、改名、分割、同名重建和写入失败。分别检查普通包、分片、审批响应和集成服客户端视图，确保未公开字段不会下发。
