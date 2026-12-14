package areahint.api.internal;

import areahint.api.v1.AreaEdit;
import areahint.api.v1.ErrorCode;

// 现代与经典编辑器共用错误键。仅返回公开枚举，避免泄露异常原文、磁盘路径或审批详情。
public final class EditErrors {
    private EditErrors() {}

    public static ErrorCode code(String key, AreaEdit.Kind kind) {
        if (key.startsWith("vizedit.error.geometry_")) return ErrorCode.INVALID_VERTICES;
        if (key.startsWith("description.")) return ErrorCode.INVALID_DESCRIPTION;
        switch (key) {
            case "vizedit.error.color": return ErrorCode.INVALID_COLOR;
            case "vizedit.error.altitude": return ErrorCode.INVALID_ALTITUDE;
            case "vizedit.error.level":
            case "vizedit.error.parent":
            case "vizedit.error.children":
            case "vizedit.error.cycle": return ErrorCode.INVALID_HIERARCHY;
            case "vizedit.error.dimension": return ErrorCode.UNKNOWN_DIMENSION;
            case "vizedit.error.duplicate": return ErrorCode.AREA_NAME_CONFLICT;
            case "vizedit.error.description_conflict":
            case "vizedit.error.conflict":
            case "approval.error.conflict": return ErrorCode.EDIT_CONFLICT;
            case "vizedit.error.size": return ErrorCode.SYNC_TOO_LARGE;
            case "vizedit.error.invalid":
                // 旧编辑器对部分字段只提供通用校验失败，需要结合请求类型区分。
                switch (kind) {
                    case RENAME:
                    case SURFACE_NAME:
                    case CREATE:
                    case DIMENSION_NAME: return ErrorCode.INVALID_NAME;
                    case DESCRIPTION: return ErrorCode.INVALID_DESCRIPTION;
                    case SUBTITLE: return ErrorCode.INVALID_SUBTITLE;
                    default: return ErrorCode.INVALID_EDIT;
                }
            default: return ErrorCode.INVALID_EDIT;
        }
    }
}
