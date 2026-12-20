package areahint.api.v1;

import java.util.Optional;

/** 统一诊断编号。持久化用 code()，程序分支用枚举，中文消息仅供开发者阅读。 */
public enum ErrorCode {
    OK("AH-0000", "操作成功", false),
    NO_SESSION("AH-1001", "当前没有游戏会话", true),
    WRONG_THREAD("AH-1002", "调用线程不正确", false),
    NOT_READY("AH-1003", "域名数据尚未就绪", true),
    INVALID_CONTEXT("AH-1004", "玩家上下文无效或已过期", false),
    CALLBACK_LIMIT("AH-1005", "监听器回写次数超限", true),
    AREA_NOT_FOUND("AH-2001", "未找到域名", false),
    DUPLICATE_AREA_ID("AH-2002", "域名UUID重复", false),
    UNKNOWN_DIMENSION("AH-2003", "维度不可用", false),
    PLAYER_OFFLINE("AH-2004", "玩家不在线", true),
    LOAD_FAILED("AH-2005", "域名数据加载失败", false),
    INVALID_COORDINATES("AH-2006", "坐标必须为有限数", false),
    INVALID_AREA_ID("AH-2007", "域名UUID格式错误", false),
    INVALID_PLAYER_ID("AH-2008", "玩家UUID格式错误", false),
    INVALID_COLOR("AH-3001", "颜色格式无效", false),
    INVALID_VERTICES("AH-3002", "域名顶点或边界无效", false),
    INVALID_ALTITUDE("AH-3003", "高度范围无效", false),
    INVALID_NAME("AH-3004", "域名名称无效", false),
    INVALID_HIERARCHY("AH-3005", "域名层级无效", false),
    INVALID_SUBTITLE("AH-3006", "副字幕无效", false),
    INVALID_DESCRIPTION("AH-3007", "描述无效", false),
    INVALID_EDIT("AH-3008", "编辑请求无效", false),
    AREA_NAME_CONFLICT("AH-3009", "域名重名或目标不唯一", false),
    STALE_SNAPSHOT("AH-3010", "快照或域名视图已过期", true),
    EDIT_CONFLICT("AH-3011", "修改与现有数据冲突", true),
    PERMISSION_DENIED("AH-4001", "操作被拒绝", false),
    DIMENSION_MISMATCH("AH-4002", "操作人与目标不在同一维度", false),
    APPROVAL_PENDING("AH-5001", "需要审批或正在等待审批", false),
    APPROVAL_REJECTED("AH-5002", "申请已被拒绝", false),
    APPROVAL_RETURNED("AH-5003", "申请已被退回", false),
    APPROVAL_CANCELLED("AH-5004", "申请已撤回", false),
    APPROVAL_CONFLICT("AH-5005", "审批时数据发生冲突", false),
    APPROVAL_UNAVAILABLE("AH-5006", "申请不存在或不可见", false),
    CANCEL_FAILED("AH-5007", "无法撤回申请", false),
    INVALID_EXTERNAL_APPROVAL("AH-5008", "联动审批参数或模组容器无效", false),
    APPROVAL_ALREADY_REGISTERED("AH-5009", "当前业务版本已在审批队列中", false),
    FIELD_TYPE_MISMATCH("AH-6001", "字段类型不匹配", false),
    FIELD_TOO_LARGE("AH-6002", "字段内容超过字节上限", false),
    INVALID_FIELD_VALUE("AH-6003", "字段值不合法", false),
    FIELD_COMPLEXITY_LIMIT("AH-6004", "字段嵌套或节点数量超限", false),
    FIELD_CODEC_FAILED("AH-6005", "字段编解码失败", false),
    FIELD_OWNER_MISMATCH("AH-6006", "字段归属不匹配", false),
    TRANSACTION_TOO_LARGE("AH-6007", "事务涉及的字段过多", false),
    INVALID_FIELD_DEFINITION("AH-6008", "字段定义无效", false),
    FIELD_ALREADY_REGISTERED("AH-6009", "字段定义或编辑器注册冲突", false),
    TRANSACTION_CLOSED("AH-6010", "事务已提交", false),
    FILE_WRITE_FAILED("AH-7001", "域名文件写入失败", false),
    FILE_READ_FAILED("AH-7002", "域名文件读取失败", false),
    FILE_CHANGED("AH-7003", "磁盘文件与快照不一致", true),
    IO_ERROR("AH-7004", "文件读写失败", false),
    SYNC_TOO_LARGE("AH-8001", "同步数据超过传输上限", false),
    INTERNAL_ERROR("AH-9001", "内部处理异常", false),
    INVALID_QUICK_ACTION("AH-6101", "快捷操作注册参数无效", false),
    QUICK_ACTION_ALREADY_REGISTERED("AH-6102", "快捷操作已注册", false),
    RECURSIVE_QUICK_ACTION_QUERY("AH-6103", "快捷操作展示回调递归查询了操作状态", false);

    private final String code;
    private final String message;
    private final boolean retryable;

    ErrorCode(String code, String message, boolean retryable) {
        this.code = code;
        this.message = message;
        this.retryable = retryable;
    }

    /** 跨版本稳定的 AH-XXXX 字符串。 */
    public String code() { return code; }
    /** 供日志和排错使用的默认说明。 */
    public String message() { return message; }
    /** 等待状态变化或重新取得数据后可考虑重试，写入前仍要核对目标。 */
    public boolean retryable() { return retryable; }

    /** 按完整编号反查，无法识别的新版编号返回空。 */
    public static Optional<ErrorCode> fromCode(String code) {
        for (ErrorCode entry : values()) if (entry.code.equals(code)) return Optional.of(entry);
        return Optional.empty();
    }
}
