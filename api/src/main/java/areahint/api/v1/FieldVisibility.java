package areahint.api.v1;

/** 默认 {@code SERVER_ONLY} 仅保存在服务端，{@code SYNCED} 会向接收该维度数据的客户端公开整个字段。 */
public enum FieldVisibility { SERVER_ONLY, SYNCED }
