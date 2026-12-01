package areahint.classic;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;

/** 在服务端按客户端设置解析模组翻译，原版客户端也能收到可读文字。 */
final class LegacyMessages {
    private static final Field PLAYER_LANGUAGE = languageField();
    private static final Map<String, Map<String, String>> TABLES = new HashMap<>();

    static String lookup(ICommandSender sender, String key) {
        if (key.isEmpty()) return "";
        // 原版指令消息交由原版客户端自行翻译。
        if (key.startsWith("commands.")) return null;
        String locale = Locale.getDefault().toString();
        if (sender instanceof EntityPlayerMP && PLAYER_LANGUAGE != null) {
            try {
                locale = (String) PLAYER_LANGUAGE.get(sender);
            } catch (IllegalAccessException ignored) {
                // 私有字段受限时沿用服务端语言。
            }
        }
        String text = translate(locale, key);
        return text != null ? text : translate("en_us", key);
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

    private static String translate(String locale, String key) {
        if (locale == null || !locale.matches("[a-zA-Z]{2}_[a-zA-Z]{2}(?:_[a-zA-Z]+)?")) return null;
        String code = locale.toLowerCase(Locale.ROOT);
        Map<String, String> table = TABLES.get(code);
        if (table == null) {
            String prefix = "/assets/areas-hint/lang/";
            InputStream stream = LegacyMessages.class.getResourceAsStream(prefix + code + ".lang");
            if (stream == null) {
                // 1.7 与 1.8 的资源包使用 zh_CN 等大小写组合。
                String oldName = code.substring(0, 3) + code.substring(3, 5).toUpperCase(Locale.ROOT) + code.substring(5);
                stream = LegacyMessages.class.getResourceAsStream(prefix + oldName + ".lang");
            }
            if (stream == null) return null;
            table = new HashMap<>();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    int pos = line.indexOf('=');
                    if (pos > 0) table.put(line.substring(0, pos), line.substring(pos + 1));
                }
            } catch (IOException e) {
                return null;
            }
            TABLES.put(code, table);
        }
        return table.get(key);
    }
}
