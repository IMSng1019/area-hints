package areahint.api.internal;


import areahint.api.v1.*;
import areahint.integration.ApiOwner;

public final class Entrypoint extends AreasHintApi {
    // 显式列出运行时已实现的能力，新版 SDK 的枚举成员不会自动变为可用。
    private static final java.util.Set<ApiFeature> FEATURES = java.util.EnumSet.of(
            ApiFeature.QUERY, ApiFeature.PLAYER_EVENTS, ApiFeature.CLIENT, ApiFeature.HIERARCHY,
            ApiFeature.GEOMETRY, ApiFeature.PERSISTENT_IDS, ApiFeature.CUSTOM_FIELDS,
            ApiFeature.FIELD_TRANSACTIONS, ApiFeature.FIELD_EDITORS, ApiFeature.AREA_EDIT,
            ApiFeature.APPROVAL, ApiFeature.DIMENSION_EDIT, ApiFeature.DESCRIPTION,
            ApiFeature.CHANGE_EVENTS, ApiFeature.SCRIPT, ApiFeature.ERROR_CODES, ApiFeature.QUICK_ACTIONS,
            ApiFeature.ADVANCED_QUICK_ACTIONS, ApiFeature.EXTERNAL_APPROVALS);
    protected boolean available(ApiFeature feature) { return FEATURES.contains(feature); }
    protected String report() {
        return "Areas Hint API " + version() + " | fields=" + Extensions.count() + " [" + Extensions.names() + "]"
                + " | server=" + ApiRuntime.SERVER.diagnostics() + " | client=" + ApiRuntime.CLIENT.diagnostics()
                + " | " + QuickActions.summary();
    }
    protected ServerAreas serverAccess() { return ApiRuntime.SERVER; }
    protected ClientAreas clientAccess() { return ApiRuntime.CLIENT; }
    protected FieldRegistry registry(Object owner) { return Extensions.registry(ApiOwner.id(owner)); }
}
