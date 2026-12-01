package areahint.classic;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** 旧版 FML 的服务端状态只由逻辑服务端线程访问。 */
final class LegacyServer {
    static final String USAGE = "/areahint <easyadd|editviz|boundviz|check|on|off|reload|add JSON>";
    private static final Logger LOG = LogManager.getLogger("areas_hint");
    private final Map<UUID, String> lastTitles = new HashMap<>();
    private final LegacyEditing editing = new LegacyEditing();
    private ClassicAreas areas;
    private File configDir;
    private String worldName;

    void start(File configDir, String levelName, String motd) {
        this.configDir = configDir;
        worldName = levelName;
        if ((levelName == null || levelName.trim().isEmpty() || "world".equals(levelName)) && motd != null && !motd.trim().isEmpty()) {
            worldName = motd;
        }
        try {
            reload();
        } catch (IOException e) {
            // 保留目录上下文，服主可修复 JSON 后执行 reload 恢复检测。
            LOG.error("无法读取域名文件", e);
        }
    }

    private void reload() throws IOException {
        if (areas == null) {
            areas = ClassicAreas.open(configDir, worldName);
        } else {
            areas.reload();
        }
        lastTitles.clear();
    }

    void stop() {
        editing.clear();
        areas = null;
        lastTitles.clear();
    }

    void logout(EntityPlayerMP player) {
        editing.logout(player);
        lastTitles.remove(player.getUniqueID());
    }

    void tick(EntityPlayerMP player) {
        // 玩家每五刻检测一次，跨维度时即使域名相同也重新显示。
        UUID id = player.getUniqueID();
        if (areas == null || player.ticksExisted % 5 != 0) return;
        editing.tick(areas, player);
        if (LegacyPreferences.isDisabled(player)) return;
        String dimension = ClassicAreas.dimension(player.dimension);
        ClassicAreas.Hint hint = areas.hint(dimension, player.posX, player.posY, player.posZ);
        if (hint.title == null || hint.title.isEmpty()) {
            clear(player);
            return;
        }
        String key = dimension + '\0' + hint.title + '\0' + hint.subtitle;
        if (!key.equals(lastTitles.put(id, key))) {
            // 旧版网络包有字符串长度上限；保存的域名和副标题不作截断。
            LegacyForge.show(player, displayText(hint.title), displayText(hint.subtitle));
        }
    }

    private void clear(EntityPlayerMP player) {
        if (lastTitles.remove(player.getUniqueID()) != null) LegacyForge.clear(player);
    }

    private static String displayText(String text) {
        if (text == null) return "";
        if (text.length() <= 1024) return text;
        int end = Character.isHighSurrogate(text.charAt(1023)) ? 1023 : 1024;
        return text.substring(0, end);
    }

    void command(ICommandSender sender, String[] args) {
        String command = args.length == 0 ? "help" : args[0];
        if (("reload".equals(command) || "add".equals(command)) && !LegacyForge.isOperator(sender)) {
            LegacyForge.reply(sender, "commands.generic.permission", "");
            return;
        }
        try {
            if ("reload".equals(command) && args.length == 1) {
                reload();
                LegacyForge.reply(sender, "command.message.area.dimension", "");
            } else if ("help".equals(command) || args.length == 0) {
                LegacyForge.reply(sender, "", USAGE);
            } else if (!(sender instanceof EntityPlayerMP)) {
                LegacyForge.reply(sender, "command.error.general_10", "");
            } else {
                playerCommand((EntityPlayerMP) sender, args);
            }
        } catch (IOException e) {
            LOG.warn("域名命令执行失败", e);
            LegacyForge.reply(sender, "command.error.general_2", " " + e.getMessage());
        }
    }

    private void playerCommand(EntityPlayerMP player, String[] args) throws IOException {
        UUID id = player.getUniqueID();
        String command = args[0];
        if (args.length == 1 && ("on".equals(command) || "off".equals(command))) {
            if ("on".equals(command)) {
                LegacyPreferences.setDisabled(player, false);
                lastTitles.remove(id);
                LegacyForge.reply(player, "command.message.general_26", "");
            } else {
                LegacyPreferences.setDisabled(player, true);
                clear(player);
                LegacyForge.reply(player, "command.message.general_27", "");
            }
            return;
        }
        if (areas == null) {
            LegacyForge.reply(player, "message.error.general_60", "");
            return;
        }
        String dimension = ClassicAreas.dimension(player.dimension);
        if ("check".equals(command) && args.length == 1) {
            LegacyForge.reply(player, "command.title.area.surface.list", "");
            for (String name : areas.names(dimension)) LegacyForge.reply(player, "", name);
        } else if ("add".equals(command) && args.length > 1) {
            String json = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
            String name = areas.add(dimension, json);
            LegacyForge.reply(player, "command.success.area.add", " " + name);
        } else if (!editing.command(areas, player, args)) {
            LegacyForge.reply(player, "", USAGE);
        }
    }
}
