# Areas Hint Java API v1.7.0

联动模组通过 [`areahint.api.v1`](src/main/java/areahint/api/v1/) 访问域名。游戏服务端负责玩法判定和保存，客户端可读取本地玩家所在域名、边界与公开字段。

## 文档导航

| 目标 | 对应文档 |
| --- | --- |
| 第一次接入、编译 SDK、注册事件 | [引入依赖](#引入依赖)和[联动示例](#联动示例) |
| 接入其他模组的审批流程 | [联动审批](#联动审批)和[可编译示例](examples/java/example/PublicationReview.java) |
| 为长按主面板添加按钮 | [快捷操作](#注册客户端快捷操作)和[可运行示例](#体验示例模组) |
| 按类型和方法查找用法 | [接口参考](REFERENCE.md)及[带中文 JavaDoc 的公开源码](src/main/java/areahint/api/v1/) |
| 识别失败原因、记录日志、决定是否重试 | [统一错误码手册](ERRORS.md) |
| 自定义字段、批量写入、继承与同步 | [扩展字段指南](FIELDS.md) |
| 升级旧版、迁移 UUID、检查版本与线程 | [兼容矩阵、版本记录与常见问题](COMPATIBILITY.md) |

**从 1.3.0 升级**　原有方法和业务状态可继续使用。查询与编辑结果可直接读取 `code()` 和 `error()`。需要详细诊断的字段写入可换为 `setDetailed`、`removeDetailed` 或 `commitDetailed`。这些调用本身会写入，同一次操作只选一种写法。要同时运行在旧版模组上，请先做[能力检测](COMPATIBILITY.md#同时兼容多个-api-版本)。

## 引入依赖

在 Areas Hint 仓库根目录运行 `.\gradlew.bat :1.20.4:areaHintsApiBundle`，在 `versions/1.20.4/build/api/` 生成 `area-hints-sdk-1.7.0.zip`。CI 的 `Area-Hints-Java-SDK` 产物也包含这个压缩包。解压后可找到公开接口 JAR、对应的 `-sources.jar`、接入文档和示例。仅需接口包时可继续使用 `:1.20.4:areaHintsApiJar`。

将 Java 8 接口包复制到联动项目的 `libs/`，在联动项目的 `build.gradle` 中添加以下编译依赖。

```groovy
dependencies {
    compileOnly files('libs/area-hints-api-1.7.0.jar')
}
```

运行时安装与当前游戏、加载器匹配且包含 API v1 的 Areas Hint 本体。联动模组无需打包接口类。要在 IDE 中查看中文 JavaDoc，可将 `api/src/main/java` 作为接口包的源码目录关联。若联动是可选功能，先检查模组 ID（Fabric 为 `areas-hint`，Forge 和 NeoForge 为 `areas_hint`）和 `areahint.api.v1.AreasHintApi` 类是否存在，再加载引用 API 的联动类。

## 注册与生命周期

服务端用 `AreasHintApi.server().onReload(callback)` 监听重载完成（包括内容未变的重载）。用 `onSnapshotChanged` 监听每个维度首次加载和实际内容变化。

`AreasHintApi.version()` 返回接口版本。可用 `AreasHintApi.supports(ApiFeature.FIELD_TRANSACTIONS)` 等判断功能。兼容 1.0.0 的可选联动先用反射检查 `AreasHintApi.class.getMethod("version")` 是否存在，再加载使用新增类型的类。接口版本独立于模组版本，接口包名保持 v1。

初始化时取得**联动模组自身**的容器，传给下例的 `MusicIntegration` 构造器。`id` 指联动模组的登记 ID。接口会核对容器实例，直接传字符串或模组主类实例会被拒绝。

| 加载器 | 取得容器的表达式 |
| --- | --- |
| Fabric | `FabricLoader.getInstance().getModContainer(id).get()` |
| NeoForge、Forge 1.14.4 至 1.21.x | `ModList.get().getModContainerById(id).get()` |
| Forge 26.x | `ModList.getModContainerById(id).get()` |
| Forge 1.7.10、1.8.9、1.12.2 | `Loader.instance().getIndexedModList().get(id)` |

常规初始化只注册一次。普通监听器跨存档保留，审批监听器绑定服务端会话，停用联动时调用 `close()`。实时查询和写入在所属端游戏主线程执行，后台任务可持有不可变的 `AreaSnapshot` 并调用它的 `locate`。缓存结果时用 `sessionId()`、完整维度 ID 和 `revision()` 区分连接、维度与版本。

## 注册客户端快捷操作

API 1.5.0 起，联动模组可以在玩家长按绑定键打开的主面板中添加按钮。先按[兼容说明](COMPATIBILITY.md#同时兼容多个-api-版本)确认运行时支持 `QUICK_ACTIONS`。在客户端初始化时，用自己的模组容器注册，每个操作注册一次。下面的 `localize` 和 `openMap` 由联动模组实现。

```java
Subscription mapButton = AreasHintApi.client().registerQuickAction(
        owner, "map", () -> localize("mymod.open_map"), this::openMap);
// 停用时调用 mapButton.close()，切换世界无需重新注册。
```

简单按钮默认按注册顺序排列。返回空字符串可隐藏操作。有效点击会先关闭主面板，再在客户端线程执行回调。按钮与域名字段、录点流程无关，玩家在域名外也可以使用。涉及服务端变更时，联动模组仍需校验玩家身份、权限和当前数据。

API 1.6.0 的 `ADVANCED_QUICK_ACTIONS` 增加了动态禁用、悬停说明、分组、优先级和原地执行。以下示例在玩家命中普通域名时启用按钮，并在点击时重新读取域名。示例中的 `showName` 由联动模组提供。

```java
Subscription showButton = AreasHintApi.client().registerQuickAction(owner, "show", new QuickAction() {
    public String label() { return "查看域名"; }
    public String group() { return "地图"; }
    public int priority() { return 10; }
    public boolean enabled() {
        return AreasHintApi.client().current().value().flatMap(AreaLocation::leaf).isPresent();
    }
    public String tooltip() { return enabled() ? "查看当前位置的域名" : "请先进入普通域名"; }
    public boolean closeOnClick() { return false; }
    public void execute(QuickActionContext context) {
        context.location().value().flatMap(AreaLocation::leaf).ifPresent(area -> showName(area.name()));
    }
});
```

打开主面板期间每 5 个游戏刻检查展示状态。只在按钮变化时重建，点击前还会复核注册、可见性、标题和可用性。请使用快速、无副作用的展示方法，把网络请求和写入放到执行回调中。详见[接口参考](REFERENCE.md#客户端快捷操作)。

### 体验示例模组

1. 在 Fabric 1.20.4 客户端安装提供 API 1.7.0 的 Areas Hint 本体及其依赖，将 SDK 中 `examples/area-hints-example-fabric-1.20.4-1.7.0.jar` 放到同一实例的 `mods` 目录。接口包和源码包只供开发使用。
2. 进入世界，在非录点状态长按绑定键，找到“示例 · 定位”。等待同步时按钮禁用，悬停可看说明。点击后面板保持打开，按钮显示本次定位结果。
3. 使用 `/areahint api actions` 查看本机状态，示例标识为 `area_hints_example:locate`。在旧版本本体或未安装本体时，示例会跳过注册。

查看[通用联动逻辑](examples/java/example/QuickActionExample.java)、[独立能力检测](examples/java/example/AreaApiSupport.java)和[仅客户端加载的 Fabric 入口](examples/fabric/example/ExampleClient.java)。移植到其他加载器时替换初始化入口和模组容器获取方式。实际联动请通过自己的翻译资源提供按钮文字。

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

`PlayerAreaChange.left()` 从内向外排列，`entered()` 从外向内排列。玩家从王宫走到同属王都的码头，事件只包含离开王宫、进入码头。玩家进出按维度、UUID 和真实名称判定，改名产生数据变化事件，显示名相同不影响判定。事件按游戏刻结束时的位置采样，一刻内穿过又离开的狭窄域名可能不会被观测到。

`INITIAL` 表示首次定位或故障恢复，`POSITION` 包括同维度传送，`DIMENSION_CHANGE` 表示跨维度，`RESPAWN` 表示重生，`DATA_CHANGE` 表示数据变更导致路径变化，`DISCONNECT` 表示离线。奖励类联动应筛选原因，另行记录任务是否已经完成。

## 存档、层级和几何

- **永久 ID** 使用普通域名顶层 `id`，值为 UUID 字符串。旧文件首次需要补齐时在同目录保存一次 `<文件名>.pre-api-id.bak`，请将备份作为服务端数据保管。非法或同文件重复 ID 会使加载失败，原文件保留。改名、改色、修改边界保留 ID。新建、分割产生新 ID。旧服务端下发的无 ID 副本只能提供临时标识。
- **重新绑定** 用 `server.findById(uuid)` 或 `snapshot.findById(uuid)` 取得当前对象。跨维度有多个匹配时全局查询返回空。查看可查询维度用 `server.dimensions()`，查询站在本域名或其命中下级内的在线玩家用 `server.playersIn(area)`。
- **上级与下级** 在同一快照上调用 `parent`、`children`、`ancestors`、`descendants`、`siblings`、`root`。上级从近到远，下级按层遍历。上级缺失、重名或等级错误时停止追溯。用 `snapshot.members("皇城")` 取得有效显示名相同的成员。维度域名另有 `color()` 和 `signature()`。
- **几何** 用 `AreaGeometry.contains(area,x,y,z)` 判断单个域名，`intersects(a,b)` 考虑维度与高度且包括接触边界。`area(area)` 为水平面积，`center(area)` 为平面质心，凹多边形的质心可能在域名外。`distanceToBoundary(area,x,z)` 计算水平距离。`snapshot.nearestArea(x,y,z)` 优先返回当前位置命中的最深层域名，否则按三维距离取最近域名。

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

### 新版错误诊断

`Query<T>`、`EditResult`、`ApprovalInfo` 和详细字段结果都实现了 `ApiResult<S>`。保留原始结果，用 `status()` 判断业务进度，按 `error()` 区分具体原因。日志使用 `code()` 给出的稳定编号。详见[全部编号及处理建议](ERRORS.md#编号索引)。

下面的例子由服务端处理玩家发起的改色请求。预检只判断当前操作是否允许，正式提交可能因数据变化或权限调整失败。发生冲突时先刷新并让玩家核对目标，避免重复提交。

```java
import areahint.api.v1.*;
import java.util.Optional;
import java.util.UUID;

public final class AreaRecolor {
    public static String request(UUID playerId, UUID areaId, String color) {
        ServerAreas server = AreasHintApi.server();
        Optional<EditContext> actor = server.context(playerId);
        if (!actor.isPresent()) return "玩家上下文不可用";
        Query<AreaView> target = server.queryById(areaId);
        if (!target.success()) return target.code() + " " + target.message();
        AreaEdit edit = AreaEdit.recolor(target.value().get(), color);
        EditResult check = server.preflight(actor.get(), edit);
        if (!check.success() && check.status() != EditStatus.PENDING_APPROVAL)
            return check.code() + " " + check.message();

        EditResult result = server.submit(actor.get(), edit);
        if (result.status() == EditStatus.PENDING_APPROVAL)
            return "已提交申请 " + result.requestId().get();
        if (result.error() == ErrorCode.INVALID_COLOR) return "请使用 #RRGGBB 格式的颜色";
        return result.code() + " " + result.message();
    }
}
```

### 原有状态与返回值

- **查询。** `server().locate("minecraft:overworld", 100, 64, 200)` 和 `locatePlayer` 返回 `Query<AreaLocation>`。仅 `READY` 有值，`leaf()` 为空表示未命中普通域名。`NOT_READY`、`NO_SESSION`、`PLAYER_OFFLINE`、`UNKNOWN_DIMENSION`、`LOAD_FAILED` 表示当前无法判断。示例为简洁起见将这些情况合并成空结果。
- **名称与层级。** `path()` 从顶级排到最深命中项，0.5 级维度域名单独从 `dimension()` 读取。长期关联使用持久化的 `id()`，按名称筛选时使用 `name()`。`displayName()` 可显示联合域名，在域外回退到维度域名。`snapshot(dimensionId)` 的 `findByName` 返回全部同名结果，写入要求唯一匹配。
- **事件。** 从“王都 / 王宫”走到“王都 / 码头”，`left()` 仅含王宫，`entered()` 仅含码头。`POSITION` 包括同维度传送。首次采样、跨维度、重生、数据变更和离线有独立原因。仅曲目或颜色变化时用 `onSnapshotChanged` 刷新缓存。客户端可用 `onLocalChange` 监听本地玩家。
- **内置字段。** `AreaEdit.subtitle(area, text)` 可设置副字幕。请从真实的服务端操作中取得玩家 UUID，提交时重新取得 `context`。`APPLIED` 表示已生效，`PENDING_APPROVAL` 可通过 `requestId()` 追踪申请。`DENIED`、`INVALID`、`CONFLICT`、`IO_ERROR` 分别代表拒绝、参数错误、冲突和读写失败。

## 变更通知

两端均有 `onChange`、`onAreaCreated`、`onAreaDeleted`、`onAreaRenamed`、`onAreaUpdated`、`onBoundaryChanged`、`onHierarchyChanged`、`onAreaSplit`、`onFieldChanged` 和 `onDimensionChanged`。首次载入只发布快照。修改同一个域名的多个属性时，总监听器收到一个带多种 `kinds()` 的事件。使用 `before()`、`after()`、`changedKeys()`、`changedFields()`、`origin()` 和 `actor()` 获取详情，操作者只在已知时提供。维度属性变更直接比较 `previous().dimension()` 和 `current().dimension()`。

服务端分割事件用 `splitResults()` 返回新记录。客户端的普通文件同步无法恢复操作来源，按实际增删事件处理。服务端的快照、变更与审批监听器合计每条通知链允许一次主动回写，每刻最多 32 次回写。超过限制返回 `DENIED`。多项修改请合并为一次事务，避免在监听器中无条件写回。

## 权限与审批

`server.permission(actor,edit)` 提供 `DIRECT`、`REQUIRES_APPROVAL`、`DENIED` 三种预检结果。无效或过期的请求也可能被拒绝。正式提交时重新校验身份、维度、版本、权限和审批策略。玩家重生、断线或切换存档后应重新获取上下文。

| 操作 | 构造请求 |
|---|---|
| 创建、删除 | `AreaEdit.create(snapshot,name,level,baseName,vertices,minY,maxY)`、`AreaEdit.delete(area)` |
| 改名、联合域名 | `AreaEdit.rename(area,name)`、`AreaEdit.surfaceName(area,text)` |
| 整体替换轮廓、调整高度 | `AreaEdit.boundary(area,vertices)`、`AreaEdit.altitude(area,minY,maxY)`，高度可用 null 表示无限制 |
| 改色、副字幕 | `AreaEdit.recolor(area,color)`、`AreaEdit.subtitle(area,text)` |
| 描述 | 通过 `server.description(area)` 读取，使用 `AreaEdit.description(area,text)` 修改，联合域名成员共享描述 |
| 维度域名名称和颜色 | `AreaEdit.dimensionName(snapshot,name)`、`AreaEdit.dimensionColor(snapshot,color)` |

申请人可通过 `server.approval(actor,requestId)` 查询摘要，用 `server.cancel(actor,requestId)` 撤回仍可撤回的申请。用 `server.onApproval(actor,callback)` 监听在线期间状态变化。可能状态有 `PENDING`、`APPROVED`、`REJECTED`、`RETURNED`、`CONFLICT` 和 `CANCELLED`。审批记录与事件按申请人隔离，断线后重新查询最终状态。结构编辑沿用可视化编辑的几何、签名、审批及描述规则。

## 联动审批

API 1.7.0 增加 `EXTERNAL_APPROVALS`。其他模组可把公告发布、建筑方案等待审项送到域名审批面板。申请人只能查看自己的记录，管理员可看摘要、同意、打回或拒绝。申请的编辑和重提仍由来源模组处理。此入口不修改域名文件，也不受域名编辑的 `submit_approval` 开关控制。

1. 先按[可选联动检查](COMPATIBILITY.md#同时兼容多个-api-版本)检测能力。只在检测成功时加载引用 `ExternalApproval` 的类。服务端启动并建立会话后，用加载器的模组容器注册每个待审版本。申请人可离线，姓名与 UUID 应来自服务端记录。
2. 将 `registerApproval` 返回的 `Ticket` 与业务版本关联。回调收到审批人的 UUID、结果、意见和 `done`。复核权限、版本、占用和业务状态，持久化后在服务端主线程调用一次 `done.accept(true)`。保存了拒绝或打回也传 true。业务冲突、角色离线或保存失败时传 false，原申请可再次处理。跨刻复核期间不要阻塞线程。
3. 来源模组自己完成审批时调用 `ticket.resolve(reviewerId, reviewerName, result, comment)`。撤回时调用 `ticket.close()`。不要同时用回调和 `resolve` 确认同一次操作。
4. 来源模组负责持久化待审状态。重启或重新提交后重新注册，生成新的申请号。域名保存已完成的回复。申请人可用 `queryApproval` 查询摘要，用 `onApproval` 监听变化。

[可编译的公告审批示例](examples/java/example/PublicationReview.java)展示了从业务版本到审批回调的完整注册流程。[接口参考](REFERENCE.md#联动审批)列出参数限制和异常。

## 扩展字段与工具

详见 [扩展字段指南](FIELDS.md)，包含标量、列表、UUID、嵌套 JSON、自定义编解码器、上级继承、分割复制、批量事务及客户端编辑入口。

- 管理员可用 `/areahint api` 查看服务端进程的接口版本、字段定义、监听器和快捷操作注册摘要。专服不会查询远程客户端。
- 本地客户端用 `/areahint api actions` 查看快捷操作状态，Forge 1.7.10、1.8.9、1.12.2 用 `/areahintfields actions`。
- `/areahint fields` 打开本地注册的编辑器选择界面。经典 Forge 1.14.4 和 1.16.5 用 `/areahint fields [序号]`，1.7.10、1.8.9、1.12.2 用 `/areahintfields [序号]`。编辑器由联动模组提供，写入请求仍须在服务端自行授权。
- [KubeJS 服务端脚本示例](examples/kubejs/server_scripts/area_hints.js) 使用 `Java.loadClass` 加载 `AreaScripts`。脚本环境需要允许加载该类。`player(uuid字符串)`、`at(维度,x,y,z)`、`local()` 返回只读 Map。先检查 `status` 是否为 `READY`，域名外没有 `name` 和 `id`。只有 `local()` 在客户端线程调用。1.4.0 起可通过 `result.get("code")` 读取诊断编号。
