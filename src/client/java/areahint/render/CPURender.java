package areahint.render;

import net.minecraft.client.MinecraftClient;

/** CPU 模式沿用半透明背景，文字按游戏字体或导入的标题字体绘制。 */
public class CPURender extends TitleHudRenderer {
    public CPURender(MinecraftClient client) {
        super(client, true);
    }
}
