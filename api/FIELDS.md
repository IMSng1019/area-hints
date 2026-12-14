# 域名扩展字段

[接入指南](README.md)介绍了怎样引入 SDK、取得联动模组的容器和查询域名。下面以音乐模组为例，示范如何让下级域名沿用上级曲单、一次保存多个值，并在客户端注册曲单编辑入口。

## Java 8 示例

在联动模组初始化时创建一次 `PlaylistFields`。客户端也要注册相同的公开字段，才能从本地快照读取曲单和音量。编辑者 UUID 与内部设置采用默认的服务端可见性。

```java
import areahint.api.v1.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class PlaylistFields {
    public static final class Volume {
        public final int percent;
        public Volume(int percent) {
            if (percent < 0 || percent > 100) throw new IllegalArgumentException();
            this.percent = percent;
        }
    }

    private static final FieldCodec<Volume> VOLUME = new FieldCodec<Volume>() {
        public Object encode(Volume value) {
            return Collections.singletonMap("percent", value.percent);
        }
        public Volume decode(Object json) {
            Object n = ((Map<?, ?>) json).get("percent");
            if (!(n instanceof BigDecimal)) throw new IllegalArgumentException();
            return new Volume(((BigDecimal) n).intValueExact());
        }
    };

    private final FieldRegistry fields;
    private final AreaField<List<String>> tracks;
    private final AreaField<Volume> volume;
    private final AreaField<UUID> lastEditor;
    private final AreaField<Map<String, Object>> settings;

    public PlaylistFields(Object ownerContainer) {
        fields = AreasHintApi.fields(ownerContainer);
        // 公开曲单和音量，允许从上级读取，分割后不复制。
        tracks = fields.registerList("tracks", String.class, FieldVisibility.SYNCED, false, true);
        volume = fields.registerCodec("volume", Volume.class, VOLUME, FieldVisibility.SYNCED, false, true);
        lastEditor = fields.register("last_editor", UUID.class);
        settings = fields.registerJson("settings");
    }

    // 在服务端主线程完成身份、权限和参数检查后调用，area 必须来自最新服务端快照。
    public FieldWriteStatus save(AreaView area, UUID actor, List<String> songs, int percent) {
        if (percent < 0 || percent > 100) return FieldWriteStatus.INVALID;
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("fade", Arrays.asList(10, 20));
        config.put("mode", Collections.singletonMap("repeat", true));
        return fields.transaction(area)
            .set(tracks, songs)
            .set(volume, new Volume(percent))
            .set(lastEditor, actor)
            .set(settings, config)
            .commit();
    }

    public FieldWriteStatus reset(AreaView area) {
        return fields.transaction(area)
            .remove(tracks).remove(volume).remove(lastEditor).remove(settings).commit();
    }

    public List<String> playlist(AreaView area) {
        return tracks.getInherited(area).orElse(Collections.emptyList());
    }

    // 只在客户端初始化时调用。界面由联动模组实现，停用时关闭返回的订阅。
    public Subscription bindEditor(Supplier<String> localizedLabel, Consumer<AreaView> openScreen) {
        return fields.registerEditor(tracks, new FieldEditor() {
            public String label() { return localizedLabel.get(); }
            public void open(AreaView area) { openScreen.accept(area); }
        });
    }
}
```

## 根据错误码处理写入

从 1.4.0 起，用 `field.setDetailed(area, value)` 写入、`field.removeDetailed(area)` 删除，或用 `fields.transaction(area).set(...).commitDetailed()` 提交整批。三者都返回 `ApiResult<FieldWriteStatus>`。只需要原状态时继续用 `set`、`remove`、`commit`，对同一次请求避免重复调用。

| 现象 | 详细结果 | 建议 |
| --- | --- | --- |
| 写入 `INVALID` | `AH-6001` 类型不匹配、`AH-6002` 字节超限、`AH-6004` 结构过深或过大、`AH-6005` 编解码失败 | 检查 `details().get("field")` 指向的字段和对应上限 |
| 单个字段合规，整份公开数据过大 | `AH-8001` | 检查同步投影的总量，考虑缩小公开值 |
| 写入 `CONFLICT` | `AH-3010` 旧视图、`AH-7003` 磁盘已变化 | 核对文件后刷新，按 UUID 获取当前域名 |
| 写入 `DENIED` | `AH-6006` 注册方不一致、`AH-1005` 监听回写超限 | 核对注册表或将多次回写合并为一个事务 |

事务提交报告首个暂存失败，任何失败都会取消整批写入。已提交事务再次调用 `set`、`remove` 或提交方法会抛出 `ApiStateException`，错误码为 `AH-6010`。查看[完整编号、字节数与示例](ERRORS.md#实际示例)。

## 数据归属与可见性

每个域名的 `extensions` 对象以加载器登记的模组 ID 为命名空间。字段名允许 1 至 128 个英文字母、数字、下划线、点和短横线。点属于键名。通过 `fields.fields()` 得到当前注册方的只读字段列表，每项提供 `owner()`、`key()`、`visibility()`、`copyOnSplit()` 和 `inheritable()`。

- `SERVER_ONLY` 为默认值。未注册的字段也留在服务端文件中，原模组恢复后可以重新读取。
- `SYNCED` 将整个字段值发送给接收该维度文件的客户端。嵌套对象的所有键都公开，私有信息应放入单独的服务端字段。普通审批和几何编辑包省略扩展值。
- 同一进程中的模组需要相互信任。注册时核验加载器提供的容器。跨注册方的事务返回 `DENIED`。
- `registerEditor` 每个字段最多绑定一个客户端入口，`Subscription.close()` 可撤下入口。控件接收只读域名视图。若需修改，联动模组负责自己的请求协议，由服务端根据实际连接确认玩家身份、核验权限和目标域名、重新读取服务端快照并写入。注册控件不会授予玩家写入权。

## 字段类型

| 方法 | 支持的值 |
| --- | --- |
| `register` | `String`、`Boolean`、`Integer`、`Long`、有限的 `Double`、`UUID` |
| `registerList` | 元素类型为上述任意一种，禁止空元素，结果列表只读 |
| `registerJson` | 以字符串键 `Map` 为根，可嵌套对象、列表、字符串、布尔值、有限数字和 `null` |
| `registerCodec` | 使用 `FieldCodec<T>` 在业务类型与 JSON 值之间转换，根值可为对象、列表或标量 |

JSON 和自定义解码器中的数字用 `BigDecimal` 表示，容器逐层只读。UUID 以标准连字符格式存盘。自定义解码器也可能在后台快照查询中执行，应保持线程安全和无副作用。重复注册同一字段时应复用同一份定义和编解码器实例。

单个字符串和对象键各限 16,384 个 UTF-8 字节。复合值按紧凑 JSON 编码后最多 65,536 个 UTF-8 字节，最多 16 层容器和 4,096 个值节点，根值计入节点数。超限、类型不符、非法代理项、非有限数字或编解码失败都会使写入返回 `INVALID`。现存的无法解码的值读取为空，过滤和查询不会改写原文件。

## 继承和分割

`get(area)` 始终只查当前域名。将注册参数 `inherit` 设为 `true` 后，`getInherited(area)` 优先返回本地值，缺少可用值时沿同一快照的上级链查找。零、空列表和 `false` 都是有效值。删除本地值后可重新读取上级配置。默认关闭继承。

`copyOnSplit` 独立控制分割时是否复制原域名的本地字段，默认关闭。显式允许复制时，分割产生的新域名各自持有副本。

## 写入与冲突

`set` 新增或替换本地值，`remove` 删除本地值。一次事务绑定同一注册方的一个域名，最多操作 256 个不同字段。每次 `set` 都立即复制待写值，同一字段以最后一次操作为准。任一次无效操作都会取消整批写入。事务只允许提交一次。

| 返回值 | 含义 |
| --- | --- |
| `CREATED`、`UPDATED`、`REMOVED` | 已保存。混合多种实际变化时返回 `UPDATED` |
| `UNCHANGED` | 没有实际变化，无需写盘 |
| `CONFLICT` | 目标视图已过期、名称有歧义或文件与快照不一致，重新查询后再决定是否重试 |
| `DENIED` | 缺少可用服务端会话、注册方不匹配或触发监听回写限制 |
| `INVALID` | 字段值无效、批次超限或公开文件超过当前加载器的同步上限 |
| `IO_ERROR` | 读写文件失败，先核对服务端日志和正式文件 |

成功写入后重新查询域名。旧视图仍反映原快照，含继承读取得到的上级值。事务每次只保存一次文件，并在公开字段实际变化时请求客户端同步。写入返回值反映服务端保存结果，客户端接收取决于当前连接。
