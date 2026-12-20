# Areas Hint Java API 1.7.0 接口参考

[接入指南](README.md) · [错误码](ERRORS.md) · [扩展字段](FIELDS.md) · [兼容与迁移](COMPATIBILITY.md) · [公开源码](src/main/java/areahint/api/v1/)

`areahint.api.v1` 下的类型可供联动模组使用。服务端负责玩法判定和保存，客户端可以展示本地玩家命中的域名与公开信息。本文中 `server` 和 `client` 分别表示 `AreasHintApi.server()` 和 `AreasHintApi.client()`。

- [读取结果](#读取结果)
- [入口与能力检测](#入口与能力检测)
- [客户端快捷操作](#客户端快捷操作)
- [实时查询](#实时查询)
- [位置和层级](#位置和层级)
- [域名数据和几何](#域名数据和几何)
- [监听变化](#监听变化)
- [编辑和审批](#编辑和审批)
- [联动审批](#联动审批)
- [扩展字段](#扩展字段)
- [脚本接口](#脚本接口)

## 读取结果

[ApiResult&lt;S&gt;](src/main/java/areahint/api/v1/ApiResult.java) 将业务状态和本次操作的具体原因放在同一个结果中。状态枚举自身只提供通用原因。例如 `field.setDetailed(area, value).error()` 可以区分类型错误和字节超限，`FieldWriteStatus.INVALID.error()` 只能表示字段值无效。

| 要做的事 | 保留的简明调用 | 需要具体原因时使用 |
| --- | --- | --- |
| 查询位置或快照 | `query.status()`、`query.value()` | 同一个 `Query<T>` 上的 `error()`、`code()` |
| 跨维度查 UUID | `server.findById(id)` | `server.queryById(id)` → `Query<AreaView>` |
| 预检权限和参数 | `server.permission(actor, edit)` | `server.preflight(actor, edit)` → `EditResult` |
| 提交修改 | `server.submit(actor, edit)` | 直接读取本次返回的 `EditResult` |
| 查询审批 | `server.approval(actor, id)` | `server.queryApproval(actor, id)` → `Query<ApprovalInfo>` |
| 撤回申请 | `server.cancel(actor, id)` | `server.cancelDetailed(actor, id)` → `ApiResult<Boolean>` |
| 设置、删除字段 | `field.set(area, value)`、`field.remove(area)` | `setDetailed(area, value)`、`removeDetailed(area)` → `ApiResult<FieldWriteStatus>` |
| 提交字段事务 | `transaction.commit()` | `transaction.commitDetailed()` → `ApiResult<FieldWriteStatus>` |

同一写入只调用一次。详细结果的 `status()` 已含原业务状态。使用 `error()` 返回的 `ErrorCode` 编写分支，`code()` 记录稳定的 `AH-XXXX` 编号，`ErrorCode.fromCode(code)` 可反查枚举。`message()` 供开发者阅读，`details()` 是只读映射，具体键随错误变化。`success()` 仅在 `error() == ErrorCode.OK` 时为真。`retryable()` 提示条件变化后是否值得重试，不能保证重复写入安全。

非法调用仍可能抛出异常，例如注册无效字段的 `ApiArgumentException` 和在错误线程执行实时操作的 `ApiStateException`。二者分别继承 `IllegalArgumentException` 和 `IllegalStateException`，可读取 `error()`、`code()` 和 `getMessage()`。详见[错误码与排查建议](ERRORS.md)。

编写适配器时可用 `ApiResult.of(status, error[, details])` 封装结果。`Query.ready(value)`、`Query.of(status, error, value)` 要求成功时有值、失败时值为 `null`。`EditResult.of(status[, error])` 表示普通结果，`pending(requestId)` 表示有编号的待审申请，`preview(permission)` 把原有权限结论转换为预检结果。这些构造方法只封装数据，不会发出请求。

## 入口与能力检测

| `AreasHintApi` 静态方法 | 返回值和用途 |
| --- | --- |
| `version()` | 接口版本字符串，例如 `1.7.0` |
| `supports(ApiFeature)` | 当前本体是否实现某项能力。需兼容 1.0.0 或 1.3.0 时先看[可选联动检查](COMPATIBILITY.md#同时兼容多个-api-版本) |
| `supports(String)` | 1.6.0 起支持按枚举名精确检测。未知名称或空值返回 false。旧版运行时请用[独立工具](examples/java/example/AreaApiSupport.java) |
| `diagnostics()` | 当前进程的版本、字段、会话状态、监听器数量及快捷操作数量和标识摘要，不读取字段值或执行客户端回调 |
| `server()`、`client()` | 分别取得 `ServerAreas`、`ClientAreas`，实时访问应在对应端的游戏线程进行 |
| `fields(owner)` | 传入加载器提供的联动模组容器，取得该模组的 `FieldRegistry` |

`ApiFeature` 按用途分组如下。

| 用途 | 常量 |
| --- | --- |
| 定位与域名数据 | `QUERY`、`CLIENT`、`HIERARCHY`、`GEOMETRY`、`PERSISTENT_IDS` |
| 事件与脚本 | `PLAYER_EVENTS`、`CHANGE_EVENTS`、`SCRIPT` |
| 内置编辑 | `AREA_EDIT`、`APPROVAL`、`DIMENSION_EDIT`、`DESCRIPTION` |
| 联动审批 | `EXTERNAL_APPROVALS` |
| 扩展字段 | `CUSTOM_FIELDS`、`FIELD_TRANSACTIONS`、`FIELD_EDITORS` |
| 诊断 | `ERROR_CODES` |
| 客户端快捷面板 | `QUICK_ACTIONS`、`ADVANCED_QUICK_ACTIONS` |

## 客户端快捷操作

`client.registerQuickAction(owner, key, label, action)` 返回可重复关闭的 `Subscription`。传入加载器提供的模组容器、模组内唯一的操作名、`Supplier<String>` 本地化标题和 `Runnable` 点击操作。操作名允许 1 至 128 位英文字母、数字、点、下划线或连字符。不同模组可以使用相同的操作名。

高级重载 `client.registerQuickAction(owner, key, QuickAction)` 与简单入口共享同一组标识。请在客户端初始化时注册一次。停用时关闭订阅。接口能力表示运行时支持该接口，不能代替加载器的客户端环境判断。

| 方法 | 行为 |
| --- | --- |
| `visible()` | 默认 true。返回 false 时跳过标题和其余展示方法 |
| `label()` | 必填的本地化标题。null、空字符串或仅空格时隐藏 |
| `enabled()` | 默认 true。禁用时保留灰色按钮和提示，无法点击 |
| `tooltip()` | 本地化悬停说明，默认空 |
| `group()` | 本地化组名，默认空。非空时显示“组名 · 标题”，相同组名的按钮相邻 |
| `priority()` | 默认为 0。先按数值从大到小稳定排序，再将同组按钮集中到该组第一次出现的位置。未分组按钮各自排序 |
| `closeOnClick()` | 默认 true。返回 false 时由当前面板继续处理交互 |
| `execute(context)` | 有效点击时在客户端线程执行。默认先关闭面板。传入点击时采样的只读信息 |

`context.playerId()` 为本地玩家 UUID 的 Optional。`context.location()` 为 `Query<AreaLocation>`，同步期间可能为 `NOT_READY`，未命中普通域名时也能得到维度信息。玩家 UUID 不能作为服务端授权凭据。

每次打开、重建和面板停留期间每 5 刻检查展示属性。点击前重新确认当前注册、可见性、标题非空与启用状态。已撤销或被同名替换的按钮无法执行，也不会关闭主面板。运行时异常与链接错误按操作隔离。见[注册示例](README.md#注册客户端快捷操作)。

`client.quickActions()` 在客户端线程重新读取展示属性，返回以 `模组ID:操作名` 为键的只读状态快照。可用、禁用、隐藏和展示求值失败分别为 `ENABLED`、`DISABLED`、`HIDDEN` 和 `ERROR`。在游戏中可用 `/areahint api actions` 读取，Forge 1.7.10 至 1.12.2 用 `/areahintfields actions`。诊断不会触发点击。

## 实时查询

维度 ID 使用完整命名空间，例如 `minecraft:overworld`。坐标为世界坐标，X、Y、Z 均须是有限数，Y 表示高度。`Query<T>.value()` 仅在 `QueryStatus.READY` 时有值。

| 调用 | 返回值和语义 |
| --- | --- |
| `server.locate(dimensionId, x, y, z)` | `Query<AreaLocation>`，在指定维度定位 |
| `server.locatePlayer(playerId)` | `Query<AreaLocation>`，用在线玩家 UUID 取得当前坐标和路径 |
| `server.snapshot(dimensionId)` | `Query<AreaSnapshot>`，读取指定维度的最新快照 |
| `server.dimensions()` | 有可用快照的维度 ID 列表，按字符串排序 |
| `server.queryById(id)` | 使用普通域名 UUID 查询，区分未命中、跨维度重号和数据不可用 |
| `server.playersIn(area)` | 命中路径包含该视图的在线玩家 UUID 列表，包括站在下级内的玩家。过期视图返回空列表 |
| `server.description(area)` | 从当前视图读取可选描述。联合域名成员共享描述 |
| `client.current()` | `Query<AreaLocation>`，读取本地玩家位置 |
| `client.snapshot()` | `Query<AreaSnapshot>`，读取本地玩家当前维度快照 |

下面的例子分别处理查询失败、仅命中维度域名和命中普通域名三种情况。

```java
import areahint.api.v1.*;
import java.util.UUID;

public final class AreaLookup {
    public static String describe(UUID playerId) {
        Query<AreaLocation> result = AreasHintApi.server().locatePlayer(playerId);
        if (!result.success()) return result.code() + " " + result.message();
        AreaLocation here = result.value().get();
        return here.leaf()
            .map(area -> area.displayName() + " (" + area.id() + ")")
            .orElse(here.dimension().displayName());
    }
}
```

## 位置和层级

`AreaLocation` 和 `AreaSnapshot` 都有 `sessionId()`、`revision()`、`source()`、`dimension()`。缓存应区分会话、完整维度 ID 和快照版本。`DataSource.SERVER` 表示服务端，`SYNCED` 表示同步副本，`PERSONAL` 表示个人目录。

`AreaLocation.path()` 返回从顶级到最深命中的普通域名路径。`leaf()` 为路径最后一项，域外为空。`displayName()` 优先使用最深命中项的显示名，域外回退到维度显示名。`DimensionView` 通过 `id()`、`displayName()`、`level()`、`color()` 和 `signature()` 提供维度信息。维度等级为 0.5，不计入 `path()`。`supportsPolygons()` 表示该维度有普通域名数据源，数据源可以是空数组。

[AreaSnapshot](src/main/java/areahint/api/v1/AreaSnapshot.java) 可交给后台任务查询。下列层级方法接受**同一快照**内的 `AreaView`。持有旧视图时，用新快照的 `findById(old.id())` 重新取得对象。

| 方法 | 规则 |
| --- | --- |
| `areas()`、`findByName(name)`、`findById(id)` | 全部记录、精确匹配真实名称的列表、当前维度内可选的 UUID 匹配项 |
| `members(displayName)` | 所有有效显示名相同的记录，含未设置联合域名但真实名称相同的记录 |
| `parent(area)`、`children(area)` | 直接上级、直接下级。上级必须名称唯一且等级数字恰好小 1 |
| `ancestors(area)`、`descendants(area)` | 所有上级从近到远排列，所有下级按层遍历，均不含自身 |
| `siblings(area)`、`root(area)` | 同一上级下的其他域名、所在分支的顶级域名。一级域名的同级为其他一级域名，上级链断开时无法取得根 |
| `locate(x, y, z)`、`nearestArea(x, y, z)` | 直接返回 `AreaLocation`、可选的最近普通域名。数据固定在这份快照内 |

例如“王都 → 王宫 → 内殿”中，`ancestors(内殿)` 的顺序为“王宫、王都”，站在内殿时 `path()` 的顺序为“王都、王宫、内殿”。前者读取配置的层级，后者依据实际位置逐级判定。

## 域名数据和几何

[AreaView](src/main/java/areahint/api/v1/AreaView.java) 是只读记录。长期绑定使用 `id()`，显示时使用 `displayName()`。旧服务端副本的临时 UUID 规则见[迁移说明](COMPATIBILITY.md#uuid-与旧存档迁移)。

| 方法 | 数据 |
| --- | --- |
| `id()`、`dimensionId()` | 普通域名 UUID、完整维度 ID |
| `name()`、`level()`、`baseName()` | 真实名称、整数等级、可选的上级名称引用 `base-name` |
| `surfaceName()`、`displayName()` | 可选的联合域名 `surfacename`、有效显示名。后者优先使用联合域名 |
| `color()`、`subtitle()`、`subtitleColor()` | 颜色默认 `#FFFFFF`，副字幕及副字幕颜色可为空 |
| `type()`、`gamemode()`、`signatures()` | 类型默认 `rural`，可选的游戏模式，合并单个和多个签名的只读列表 |
| `vertices()`、`bounds()` | 一级顶点列表和由一级顶点计算的水平包围盒 |
| `minY()`、`maxY()` | `OptionalDouble`，空表示对应方向没有高度限制 |

`new Vertex(x, z)` 通过 `x()`、`z()` 读取水平坐标。`new Bounds(minX, minZ, maxX, maxZ)` 通过 `minX()`、`minZ()`、`maxX()`、`maxZ()` 读取边界。包围盒适合初筛，精确计算使用 [AreaGeometry](src/main/java/areahint/api/v1/AreaGeometry.java) 的静态方法。

| 方法 | 规则 |
| --- | --- |
| `contains(area, x, y, z)` | 判断单个多边形及其高度，包含高度上下限。水平轮廓按射线法判定，不检查上级是否命中 |
| `intersects(first, second)` | 同时考虑维度、高度和水平轮廓，边界接触算相交 |
| `area(area)`、`center(area)` | 水平面积和质心。退化多边形面积为零时质心回退到首点，凹多边形质心可能在域外 |
| `distanceToBoundary(area, x, z)` | 到最近水平边界线段的距离，域内也可大于零 |
| `nearestArea(snapshot, x, y, z)` | 优先返回最深的命中项，域外按三维距离选择。没有普通域名时为空 |

## 监听变化

监听器返回 `Subscription`，停用时调用 `close()` 取消该次注册。每条通知里应尽快完成工作，耗时计算可以交给持有不可变快照的后台任务。

| 关注点 | 注册方法 |
| --- | --- |
| 玩家所在域名变化 | `server.onPlayerChange(listener)`、`client.onLocalChange(listener)` |
| 首次载入及后续快照变化 | 两端的 `onSnapshotChanged(listener)`，接收新快照 |
| 重载完成 | `server.onReload(runnable)`，内容相同时也会收到通知 |
| 记录或维度变化 | 两端均实现 `AreaEvents`。`onChange(listener)` 订阅全部，`onChange(kind, listener)` 按 `AreaChange.Kind` 过滤 |

`PlayerAreaChange.playerId()` 标识玩家。`before()`、`after()` 返回可选的位置结果。比较路径时按维度、UUID 和真实名称跳过共同前缀。`left()` 从内向外排列，`entered()` 从外向内排列。`cause()` 返回的 `ChangeCause` 可能为首次采样或恢复 `INITIAL`、移动或同维度传送 `POSITION`、跨维度 `DIMENSION_CHANGE`、重生 `RESPAWN`、数据引起的路径变更 `DATA_CHANGE` 或离线 `DISCONNECT`。发放奖励时先筛选原因并自行去重。

`AreaChange.kinds()` 可同时包括多种变化。以下快捷方法均接收 `Consumer<AreaChange>`。

| 方法 | 类别及条件 |
| --- | --- |
| `onAreaCreated`、`onAreaDeleted` | `CREATED`、`DELETED`，首次载入只发布快照 |
| `onAreaRenamed`、`onAreaUpdated` | `RENAMED` 为真实名称变化，`UPDATED` 为已有记录的内置数据变化。仅扩展字段变化时使用 `onFieldChanged` |
| `onBoundaryChanged`、`onHierarchyChanged` | `BOUNDARY` 对应顶点、二级顶点或高度，`HIERARCHY` 对应等级或上级引用 |
| `onAreaSplit` | 服务端识别的 `SPLIT` 也有 `DELETED` 类别，`splitResults()` 返回新记录，每条新记录还有单独的 `CREATED` 事件 |
| `onFieldChanged` | `FIELD`。`changedFields()` 以模组 ID 为键，值为发生变化的字段名集合，点按字面含义处理 |
| `onDimensionChanged` | `DIMENSION` 对应维度显示名、颜色或签名变化 |

用 `previous()`、`current()` 对比维度快照。新增时 `before()` 为空，删除时 `after()` 为空，维度属性变化时两者均为空。`changedKeys()` 提供更新时差异的顶层键名。`origin()` 返回 `AreaChange.Origin`，包括 `STORAGE`、`SYNC`、`RELOAD`、`API_EDIT`、`FIELD_WRITE`、`APPROVAL` 和 `SPLIT`。`actor()` 仅在操作者已知时提供玩家 UUID。客户端同步只能观察副本中的差异。

快照、数据变化、重载和审批通知触发的主动回写，每条通知链最多一次，每刻最多 32 次。多项扩展字段修改可以合并为一笔事务。监听器中先过滤字段和来源，避免循环触发。

## 编辑和审批

在服务端取得真实玩家的 `server.context(playerId)`，其 `EditContext.playerId()` 绑定当前实体和服务端会话。操作人必须与目标在同一维度，重生或重新连接后重新取得上下文。请直接使用最新服务端视图或快照构造 [AreaEdit](src/main/java/areahint/api/v1/AreaEdit.java)。

| `AreaEdit` 静态方法 | 参数约定 |
| --- | --- |
| `create(snapshot, name, level, baseName, vertices, minY, maxY)` | 顶级为 `1`、`baseName` 为 `null`。下级填写直接上级真实名称 |
| `delete(area)`、`rename(area, name)` | 删除目标，或修改真实名称 |
| `boundary(area, vertices)` | 按轮廓顺序传入至少三个有限坐标的 `Vertex`，整体替换边界 |
| `altitude(area, minY, maxY)` | 高度参数为 `Double`，各端可用 `null` 解除限制。下限不得高于上限 |
| `recolor(area, color)`、`subtitle(area, text)` | 颜色例如 `#12ABEF`，空字符串清除副字幕 |
| `surfaceName(area, name)`、`description(area, text)` | 设置联合域名或描述，空字符串清除 |
| `dimensionName(snapshot, name)`、`dimensionColor(snapshot, color)` | 修改快照对应维度的名称或颜色 |

`kind()` 返回 `AreaEdit.Kind`，`dimensionId()` 返回目标维度。创建与维度编辑通过 `snapshot()` 取快照，其他操作通过 `target()` 取普通域名，另一项为 `null`。按操作种类读取 `value()`、`level()`、`baseName()`、`vertices()`、`minY()` 和 `maxY()`。

1. 可选预检。`permission(actor, edit)` 给出 `EditPermission.DIRECT`、`REQUIRES_APPROVAL` 或 `DENIED`。`preflight(actor, edit)` 返回详细结果，`EditStatus.APPLIED` 表示可直接提交，`PENDING_APPROVAL` 表示需要审批。预检不会写入或生成申请。
2. 正式提交。`submit(actor, edit)` 重新验证身份、目标、权限和审批策略。读取 `EditResult.status()`，`APPLIED` 表示已生效。若为 `PENDING_APPROVAL`，保存 `requestId()` 提供的申请编号，等待审批。
3. 查询和监听。`queryApproval(actor, requestId)` 的查询成功仅说明读到了摘要。检查 `ApprovalInfo.status()` 的 `ApprovalStatus` 了解审批进度，另有 `requestId()`、`applicant()`、`operation()`。`onApproval(actor, listener)` 接收当前会话内可见的审批变化。
4. 撤回申请。对仍允许撤回的申请调用 `cancelDetailed(actor, requestId)`。若撤回成功，撤回操作的结果为成功，审批单随后处于 `CANCELLED` 状态。

## 联动审批

通过 `EXTERNAL_APPROVALS` 探测能力。详见[注册示例和生命周期](README.md#联动审批)。所有操作和回调在当前服务端主线程执行。

| 方法 | 契约 |
| --- | --- |
| `new ExternalApproval(key, applicant, applicantName, dimension, title, details)` | 业务键长 1 至 128，仅限字母、数字、点、下划线、连字符。申请人 UUID 必填，姓名最多 64 字符。维度可为空，最多 128 字符。标题非空且最多 128 字符。详情最多 4096 字符，只放可展示的纯文本 |
| `server.registerApproval(owner, form, handler)` | 返回 `ExternalApproval.Ticket`。加载器核对来源容器，在来源模组命名空间内按业务键去重。无会话、非主线程、参数错误、重复注册分别报告 AH-1001、AH-1002、AH-5008、AH-5009 |
| `ticket.requestId()` | 当前注册的随机申请编号。`ApprovalInfo.operation()` 为模组 ID 加冒号和业务键 |
| `handler.review(reviewer, result, comment, done)` | 面板校验管理员身份和修订号后调用。结果为 `APPROVED`、`RETURNED` 或 `REJECTED`。意见最多 4000 字符。待确认期间拒绝并发操作，重复或过期的确认无效 |
| `ticket.resolve(reviewer, name, result, comment)` | 来源入口提交后登记回复，返回是否生效。审核人姓名非空且不超过 64 字符。处理中的回调、无效结果和已失效的凭据返回 false |
| `ticket.close()` | 从面板撤下待审项，发送 `CANCELLED` 事件，不保留待审副本。重复调用安全。普通的 `cancelDetailed` 无法撤销其他模组的业务 |

## 扩展字段

[详细指南与完整示例](FIELDS.md)列出支持类型、容量限制和编解码规则。

| 类型 | 调用与用途 |
| --- | --- |
| `FieldRegistry` | `register(key, type)` 注册标量，`registerList(key, elementType)` 注册列表，`registerJson(key)` 注册对象，`registerCodec(key, type, codec)` 使用自定义类型。`fields()` 枚举当前模组的已注册字段 |
| `FieldVisibility` | 默认 `SERVER_ONLY`。`SYNCED` 会公开整个值。完整注册重载在类型参数之后依次接受 `visibility`、`copyOnSplit`、`inherit`，后两项默认关闭 |
| `AreaField<T>` | `owner()`、`key()`、`visibility()`、`copyOnSplit()`、`inheritable()` 读取定义。`get(area)` 仅读本地，`getInherited(area)` 在开启继承后可向上查找。写入和删除用 `setDetailed`、`removeDetailed` |
| `FieldTransaction` | `registry.transaction(area)` 绑定同一模组和域名，链式 `set(field, value)`、`remove(field)`，最后 `commitDetailed()` 一次。任一无效操作会使整批作废 |
| `FieldCodec<T>` | `encode(value)` 输出 JSON 值，`decode(json)` 读取只读容器和 `BigDecimal` 数字。解码可能在后台运行 |
| `FieldEditor` | `registry.registerEditor(field, editor)` 绑定客户端入口。`label()` 返回本地化标题，`open(area)` 打开界面。涉及玩家操作的字段写入必须由联动模组在服务端鉴权 |

## 脚本接口

`AreaScripts.player(uuidString)` 和 `AreaScripts.at(dimensionId, x, y, z)` 在服务端调用，`AreaScripts.local()` 在客户端调用。传给 `player` 的字符串须能解析成 UUID。

返回的只读 `Map<String, Object>` 包含 `status`、`code`、`success`、`error`、`message`、`retryable` 和 `details`。`error` 为枚举名字符串。定位成功后可读 `dimension`、`displayName`、`source`、`path`。仅命中普通域名时才有 `id`、`name`、`level`、`color` 和 `signatures`。参见 [KubeJS 服务端脚本示例](examples/kubejs/server_scripts/area_hints.js)。
