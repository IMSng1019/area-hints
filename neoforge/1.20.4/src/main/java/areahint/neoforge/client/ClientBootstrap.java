package areahint.neoforge.client;

import areahint.AreashintClient;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

public final class ClientBootstrap {
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        // 在游戏主线程创建客户端管理器并将本轮初始化得到的按键交给选项菜单。
        new AreashintClient().onInitializeClient();
        KeyBindingHelper.registerAll(event);
    }
}
