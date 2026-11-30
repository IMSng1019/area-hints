package areahint.util;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** 旧版 Fabric 缺少客户端聊天事件，从对应版本的原版聊天处理入口派发。 */
public final class LegacyChat {
    private static final List<BiConsumer<Text, GameProfile>> receive = new ArrayList<>();
    private static final List<Predicate<String>> chat = new ArrayList<>();
    private static final List<Predicate<String>> commands = new ArrayList<>();

    private LegacyChat() {}

    public static void onReceive(BiConsumer<Text, GameProfile> listener) { receive.add(listener); }
    public static void allowChat(Predicate<String> listener) { chat.add(listener); }
    public static void allowCommand(Predicate<String> listener) { commands.add(listener); }

    public static void received(Text message, GameProfile sender) {
        receive.forEach(listener -> listener.accept(message, sender));
    }

    public static void received(Text message, UUID id) {
        var connection = MinecraftClient.getInstance().getNetworkHandler();
        var entry = connection == null ? null : connection.getPlayerListEntry(id);
        received(message, entry == null ? new GameProfile(id, null) : entry.getProfile());
    }

    public static boolean allow(String message) {
        boolean command = message.startsWith("/");
        String body = command ? message.substring(1) : message;
        for (Predicate<String> listener : command ? commands : chat) {
            if (!listener.test(body)) return false;
        }
        return true;
    }
}
