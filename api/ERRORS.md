# Areas Hint API 1.7.0 错误码手册

[接入指南](README.md) · [接口参考](REFERENCE.md) · [扩展字段](FIELDS.md) · [兼容与迁移](COMPATIBILITY.md) · [ErrorCode 源码](src/main/java/areahint/api/v1/ErrorCode.java)

## 先看本次调用的结果

同一个 `INVALID` 可能表示颜色格式错误、字段值类型不符或同步内容过大。对本次返回的结果调用 `error()` 获取具体原因，调用 `code()` 获取稳定编号。保留结果对象即可，不需要再提交一次。状态枚举本身只有通用映射。

| 方法 | 如何使用 |
| --- | --- |
| `status()` | 保留业务语义，如 `PENDING_APPROVAL`、`UNCHANGED`、`LOAD_FAILED` |
| `success()` | 只有 `AH-0000` 返回真。待审批会返回假，请单独处理 |
| `error()` | 返回 `ErrorCode` 枚举，适合用 `switch` 区分不同原因 |
| `code()` | 适合写入日志、工单或脚本，格式为 `AH-XXXX`。用 `ErrorCode.fromCode(code)` 反查，未知编号返回空 |
| `message()` | 供开发者阅读的中文默认说明。玩家界面可按稳定编号自行本地化 |
| `details()` | 只读的附加信息。没有额外信息时为空映射 |
| `retryable()` | 为真时，可在状态变化后重新查询再决定是否重试。勿在监听回调中循环提交 |

### 实际示例

以下 Java 8 示例在服务端主线程调用。假设联动模组已经验证玩家有权更换当前域名的曲目，传入已注册的字段、最新域名和目标曲目名。

```java
import areahint.api.v1.*;

public final class TrackWriter {
    public static String save(AreaField<String> track, AreaView area, String song) {
        ApiResult<FieldWriteStatus> result = track.setDetailed(area, song);
        if (result.success()) return result.status().name();
        switch (result.error()) {
            case FIELD_TOO_LARGE:
                return result.code() + " 字节上限 " + result.details().get("maxBytes");
            case STALE_SNAPSHOT:
            case FILE_CHANGED:
                return result.code() + " 请刷新后核对域名 " + area.id();
            default:
                return result.code() + " " + result.message();
        }
    }
}
```

例如把 6,000 个“域”字写入字符串字段 `music:track`，以 JSON 展示结果如下。Java 端直接读取方法返回值即可。

```json
{
  "success": false,
  "status": "INVALID",
  "code": "AH-6002",
  "error": "FIELD_TOO_LARGE",
  "message": "字段内容超过字节上限",
  "details": {
    "field": "music:track",
    "actualBytes": 18000,
    "maxBytes": 16384
  },
  "retryable": false
}
```

### 哪些状态需要单独判断

- **查询**　`READY` 且 `leaf()` 为空表示当前位置没有普通域名，仍可读取维度域名。按 UUID 查找时，`NOT_FOUND`、`AMBIGUOUS` 分别表示未命中、多个已加载维度同时命中。已有唯一命中会直接返回。没有命中且有维度不可用时，优先报告加载失败或等待同步。
- **预检**　`server.preflight(actor, edit)` 返回 `APPLIED` 表示可以直接提交，`PENDING_APPROVAL` 表示需要审批。预检不修改文件，两者都没有申请编号。正式提交会重新校验。
- **提交**　调用一次 `server.submit(actor, edit)`。若为 `PENDING_APPROVAL`，保存 `requestId()` 跟踪进度。不要重复提交。旧接口 `permission` 仅区分允许、需审批与拒绝。
- **审批**　`queryApproval` 成功只表示读取到申请。继续检查 `query.value().get().status()` 区分待审、通过、拒绝、退回、撤销与冲突。不可见和不存在的申请返回相同诊断。撤回成功时 `cancelDetailed` 返回 `true` 和 `AH-0000`，申请本身变为 `CANCELLED`。
- **扩展字段**　`setDetailed`、`removeDetailed`、`commitDetailed` 只执行一次写入。创建、更新、删除和无变化均为成功。同步尺寸检查在保存前执行，保存成功后实际发送失败会写入服务端日志，不能依靠保存结果判断每个客户端已接收。
- **可选值**　`get`、`description`、`context` 等仍返回 `Optional`。空值可能表示缺失、不可见或暂不可用。旧的 `findById`、`approval`、`cancel` 要获取详细原因可改用[对应的新接口](REFERENCE.md#读取结果)。

### 字段错误详情

| 可选键 | 说明 |
| --- | --- |
| `field` | 失败字段的 `模组ID:字段名`，不含字段值 |
| `maxBytes` | 本次触发的 UTF-8 字节上限 |
| `actualBytes`、`minimumBytes` | 完整测量时给实际大小，提前停止时只给已知下限。整个复合值的测量包含 JSON 标点和转义 |
| `maxDepth`、`maxNodes` | 触发的深度或节点数上限 |
| `maxFields` | 单个事务允许的不同字段数 |

详细结果保留批次的首个错误。一次事务不会部分写入。每种错误只带当时可确认的信息，联动模组应允许某个键缺失。文件读写阶段无法确定时返回 `AH-7004`，服务端日志提供更多上下文。

## 编号索引

首位数字表示类别。编号不依赖 Java 枚举顺序。建议在日志里同时记录 API 版本、操作类型与编号。可重试表示等待登录、同步、重载或重新查询后再判断，不能原样自动重放写入。

### 成功

| 编号 | ErrorCode | 含义 | 可重试 | 处理建议 |
| --- | --- | --- | --- | --- |
| `AH-0000` | `OK` | 操作成功 | 否 | 读取业务状态和返回值 |

### 会话与线程

| 编号 | ErrorCode | 含义 | 可重试 | 处理建议 |
| --- | --- | --- | --- | --- |
| `AH-1001` | `NO_SESSION` | 当前没有游戏会话 | 是 | 等待进入世界或服务端启动 |
| `AH-1002` | `WRONG_THREAD` | 调用线程不正确 | 否 | 切回所属端主线程或使用已取得的不可变快照 |
| `AH-1003` | `NOT_READY` | 域名数据尚未就绪 | 是 | 等待快照加载或同步完成 |
| `AH-1004` | `INVALID_CONTEXT` | 玩家上下文无效或已过期 | 否 | 确认操作人在线并重新取得上下文 |
| `AH-1005` | `CALLBACK_LIMIT` | 监听器回写次数超限 | 是 | 合并事务并避免递归写入 |

### 域名查询与 ID

| 编号 | ErrorCode | 含义 | 可重试 | 处理建议 |
| --- | --- | --- | --- | --- |
| `AH-2001` | `AREA_NOT_FOUND` | 未找到域名 | 否 | 用最新快照和持久化域名 UUID 查询 |
| `AH-2002` | `DUPLICATE_AREA_ID` | 域名UUID重复 | 否 | 检查重复记录和跨维度副本，先备份再消除歧义 |
| `AH-2003` | `UNKNOWN_DIMENSION` | 维度不可用 | 否 | 检查完整维度标识和当前可用维度 |
| `AH-2004` | `PLAYER_OFFLINE` | 玩家不在线 | 是 | 等待玩家上线后重新定位 |
| `AH-2005` | `LOAD_FAILED` | 域名数据加载失败 | 否 | 查看日志并检查域名文件结构 |
| `AH-2006` | `INVALID_COORDINATES` | 坐标必须为有限数 | 否 | 排除 NaN 和正负无穷 |
| `AH-2007` | `INVALID_AREA_ID` | 域名UUID格式错误 | 否 | 检查顶层 `id` 的标准连字符格式 |
| `AH-2008` | `INVALID_PLAYER_ID` | 玩家UUID格式错误 | 否 | 传入玩家的标准 UUID 字符串 |

### 编辑与数据校验

| 编号 | ErrorCode | 含义 | 可重试 | 处理建议 |
| --- | --- | --- | --- | --- |
| `AH-3001` | `INVALID_COLOR` | 颜色格式无效 | 否 | 检查颜色值，例如 `#12AB34` |
| `AH-3002` | `INVALID_VERTICES` | 域名顶点或边界无效 | 否 | 至少提供三个有效顶点并检查轮廓 |
| `AH-3003` | `INVALID_ALTITUDE` | 高度范围无效 | 否 | 检查有限数值和上下限次序 |
| `AH-3004` | `INVALID_NAME` | 域名名称无效 | 否 | 检查名称内容和长度 |
| `AH-3005` | `INVALID_HIERARCHY` | 域名层级无效 | 否 | 检查等级、上级和包含关系 |
| `AH-3006` | `INVALID_SUBTITLE` | 副字幕无效 | 否 | 检查副字幕内容和长度 |
| `AH-3007` | `INVALID_DESCRIPTION` | 描述无效 | 否 | 检查描述内容和长度 |
| `AH-3008` | `INVALID_EDIT` | 编辑请求无效 | 否 | 检查请求类型、参数及当前维度的支持范围 |
| `AH-3009` | `AREA_NAME_CONFLICT` | 域名重名或目标不唯一 | 否 | 先解决重名再编辑 |
| `AH-3010` | `STALE_SNAPSHOT` | 快照或域名视图已过期 | 是 | 重新查询并核对目标后构造请求 |
| `AH-3011` | `EDIT_CONFLICT` | 修改与现有数据冲突 | 是 | 刷新数据并核对变更 |

### 权限

| 编号 | ErrorCode | 含义 | 可重试 | 处理建议 |
| --- | --- | --- | --- | --- |
| `AH-4001` | `PERMISSION_DENIED` | 操作被拒绝 | 否 | 检查操作权限和调用条件 |
| `AH-4002` | `DIMENSION_MISMATCH` | 操作人与目标不在同一维度 | 否 | 确认玩家所在维度 |

### 审批

| 编号 | ErrorCode | 含义 | 可重试 | 处理建议 |
| --- | --- | --- | --- | --- |
| `AH-5001` | `APPROVAL_PENDING` | 需要审批或正在等待审批 | 否 | 预检后按需提交，已提交时用申请编号跟踪 |
| `AH-5002` | `APPROVAL_REJECTED` | 申请已被拒绝 | 否 | 查看审批意见 |
| `AH-5003` | `APPROVAL_RETURNED` | 申请已被退回 | 否 | 按意见修正后重新申请 |
| `AH-5004` | `APPROVAL_CANCELLED` | 申请已撤回 | 否 | 停止追踪该申请 |
| `AH-5005` | `APPROVAL_CONFLICT` | 审批时数据发生冲突 | 否 | 重新获取目标并核对变更 |
| `AH-5006` | `APPROVAL_UNAVAILABLE` | 申请不存在或不可见 | 否 | 核实申请编号和当前玩家身份 |
| `AH-5007` | `CANCEL_FAILED` | 无法撤回申请 | 否 | 查询申请状态，不要假定已经撤回 |
| `AH-5008` | `INVALID_EXTERNAL_APPROVAL` | 联动审批参数或模组容器无效 | 否 | 检查来源容器、业务键、摘要长度及处理器 |
| `AH-5009` | `APPROVAL_ALREADY_REGISTERED` | 当前业务版本已在审批队列中 | 否 | 复用待审凭据，业务版本变化时先撤下旧申请 |

### 扩展字段

| 编号 | ErrorCode | 含义 | 可重试 | 处理建议 |
| --- | --- | --- | --- | --- |
| `AH-6001` | `FIELD_TYPE_MISMATCH` | 字段类型不匹配 | 否 | 核对注册类型和列表元素 |
| `AH-6002` | `FIELD_TOO_LARGE` | 字段内容超过字节上限 | 否 | 根据实际 UTF-8 字节数缩减内容 |
| `AH-6003` | `INVALID_FIELD_VALUE` | 字段值不合法 | 否 | 检查空值、非有限数、Unicode和存储结构 |
| `AH-6004` | `FIELD_COMPLEXITY_LIMIT` | 字段嵌套或节点数量超限 | 否 | 减少层数或节点数 |
| `AH-6005` | `FIELD_CODEC_FAILED` | 字段编解码失败 | 否 | 检查自定义编解码器及其输出 |
| `AH-6006` | `FIELD_OWNER_MISMATCH` | 字段归属不匹配 | 否 | 使用注册该字段的模组容器和注册表 |
| `AH-6007` | `TRANSACTION_TOO_LARGE` | 事务涉及的字段过多 | 否 | 一次事务最多修改 256 个不同字段 |
| `AH-6008` | `INVALID_FIELD_DEFINITION` | 字段定义无效 | 否 | 检查键名、类型、可见性与编解码器 |
| `AH-6009` | `FIELD_ALREADY_REGISTERED` | 字段定义或编辑器注册冲突 | 否 | 复用相同定义，避免重复绑定编辑器 |
| `AH-6010` | `TRANSACTION_CLOSED` | 事务已提交 | 否 | 新建事务再进行修改 |

### 快捷操作

两种注册方式共用下列错误码。展示属性求值失败时该按钮暂时隐藏，客户端诊断显示 `ERROR`。请按模组 ID 和操作名查看日志。禁用或撤销后点击旧按钮不会执行操作或关闭界面。

| 编号 | ErrorCode | 含义 | 可重试 | 处理建议 |
| --- | --- | --- | --- | --- |
| `AH-6101` | `INVALID_QUICK_ACTION` | 快捷操作注册参数无效 | 否 | 核对模组容器、操作名格式、标题提供器和点击回调 |
| `AH-6102` | `QUICK_ACTION_ALREADY_REGISTERED` | 同一模组已注册同名操作 | 否 | 避免在每次进服时重新注册，需要替换时先关闭旧订阅 |
| `AH-6103` | `RECURSIVE_QUICK_ACTION_QUERY` | 展示方法内部再次查询全部操作状态 | 否 | 展示方法只读业务状态，在回调外调用 `client.quickActions()` |

### 文件存储

| 编号 | ErrorCode | 含义 | 可重试 | 处理建议 |
| --- | --- | --- | --- | --- |
| `AH-7001` | `FILE_WRITE_FAILED` | 域名文件写入失败 | 否 | 核对写入权限和磁盘空间，先确认数据是否已保存 |
| `AH-7002` | `FILE_READ_FAILED` | 域名文件读取失败 | 否 | 检查文件是否存在和可读 |
| `AH-7003` | `FILE_CHANGED` | 磁盘文件与快照不一致 | 是 | 确认文件内容并重载后再编辑 |
| `AH-7004` | `IO_ERROR` | 文件读写失败 | 否 | 查看服务端日志并核对数据状态 |

### 网络同步

| 编号 | ErrorCode | 含义 | 可重试 | 处理建议 |
| --- | --- | --- | --- | --- |
| `AH-8001` | `SYNC_TOO_LARGE` | 同步数据超过传输上限 | 否 | 减少公开字段或域名数据量 |

### 内部异常

| 编号 | ErrorCode | 含义 | 可重试 | 处理建议 |
| --- | --- | --- | --- | --- |
| `AH-9001` | `INTERNAL_ERROR` | 内部处理异常 | 否 | 记录操作、接口版本和日志后排查 |

## 调用异常

业务失败可直接检查返回结果。错误线程、无效注册、重复提交事务等调用错误保留原有 Java 异常语义。

| 异常 | 仍可用的捕获类型 | 常见情形 |
| --- | --- | --- |
| `ApiArgumentException` | `IllegalArgumentException` | 非有限坐标、脚本玩家 UUID 无法解析、模组容器无效、字段定义无效、过期上下文注册审批监听 |
| `ApiStateException` | `IllegalStateException` | 非所属线程实时调用、重复使用已提交的事务、注册定义冲突 |

两种异常都能用 `error()` 和 `code()` 读取原因，`getMessage()` 给出调用上下文。传入违反方法约定的空引用、手工构造不一致的结果仍可能触发标准 Java 异常。脚本查询正常返回时提供同名字段，非法调用仍可能抛出异常。
