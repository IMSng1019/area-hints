package example;

import areahint.api.v1.*;
import java.util.UUID;

/** 只依赖 SDK 的联动逻辑。点击后在主面板内显示本次命中的域名和维度。 */
public final class QuickActionExample implements QuickAction {
    private String lastLocation = "";
    private UUID session;

    public static AutoCloseable install(Object owner) {
        return AreasHintApi.client().registerQuickAction(owner, "locate", new QuickActionExample());
    }

    @Override public String label() {
        // 注册项跨存档保留，旧连接的定位结果只在原会话内显示。
        return AreasHintApi.client().current().value().filter(location -> location.sessionId().equals(session))
                .map(location -> lastLocation).orElse("定位");
    }
    @Override public String group() { return "示例"; }
    @Override public int priority() { return -10; }
    @Override public boolean enabled() { return AreasHintApi.client().current().success(); }
    @Override public String tooltip() { return enabled() ? "点击读取当前位置的域名" : "等待域名数据同步"; }
    @Override public boolean closeOnClick() { return false; }

    @Override public void execute(QuickActionContext context) {
        context.location().value().ifPresent(location -> {
            session = location.sessionId();
            lastLocation = location.displayName() + " (" + location.dimension().id() + ")";
        });
    }
}
