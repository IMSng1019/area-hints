package areahint.render;

import net.minecraft.client.Minecraft;

/** OpenGL 使用无背景的域名标题。 */
public class GLRender extends TitleHudRenderer {
    public GLRender(Minecraft client) {
        super(client, false, "opengl_title");
    }
}
