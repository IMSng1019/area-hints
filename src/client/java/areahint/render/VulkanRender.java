package areahint.render;

import net.minecraft.client.MinecraftClient;

/** Vulkan 模式沿用原有的可用性检查。 */
public class VulkanRender extends TitleHudRenderer {
    public VulkanRender(MinecraftClient client) {
        super(client, false);
    }

    @Override
    protected boolean available() {
        return VulkanModCompat.isUsable();
    }
}
