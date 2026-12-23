package areahint.render;

import net.minecraft.client.MinecraftClient;

/** OpenGL 使用无背景的域名标题。 */
public class GLRender extends TitleHudRenderer {
    public GLRender(MinecraftClient client) {
        super(client, false);
    }
}
