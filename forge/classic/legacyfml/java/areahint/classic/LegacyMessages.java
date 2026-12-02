package areahint.classic;

import java.lang.reflect.Field;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;

/** 在服务端按客户端设置解析模组翻译，原版客户端也能收到可读文字。 */
final class LegacyMessages {
    private static final Field PLAYER_LANGUAGE = languageField();

    static void error(ICommandSender sender,Exception error) {
        String message=error.getMessage();
        if (message==null) message="vizedit.error.invalid";
        if (message.matches("[a-z][a-z0-9_.]+")) LegacyForge.reply(sender,message,"");
        else LegacyForge.reply(sender,"",message);
    }

    static String lookup(ICommandSender sender, String key) {
        if (key.isEmpty()) return "";
        // 原版指令消息交由原版客户端自行翻译。
        if (key.startsWith("commands.")) return null;
        // 模组客户端保留翻译键，在聊天事件中使用玩家锁定的语言，原版客户端仍得到可读字面量。
        if (sender instanceof EntityPlayerMP && LegacyPeers.connected(LegacyChannel.connection((EntityPlayerMP)sender))) return null;
        String locale = null;
        if (sender instanceof EntityPlayerMP && PLAYER_LANGUAGE != null) {
            try {
                locale = (String) PLAYER_LANGUAGE.get(sender);
            } catch (IllegalAccessException ignored) {
                // 私有字段受限时沿用服务端语言。
            }
        }
        String text = translate(locale, key);
        return text != null ? text : ClassicLanguage.server(key);
    }

    private static Field languageField() {
        // 三个版本共用 SRG 字段，开发环境则分别使用两种 MCP 名。
        for (String name : new String[] {"field_71148_cg", "translator", "language"}) {
            try {
                Field field = EntityPlayerMP.class.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                // 继续尝试下一个映射名。
            } catch (SecurityException ignored) {
                return null;
            }
        }
        return null;
    }

    static String translate(String locale, String key) {
        return ClassicLanguage.lookup(locale, key);
    }
}
