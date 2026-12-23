package areahint.render;

import net.minecraft.client.Minecraft;

/** Vulkan 模式沿用原有的可用性检查。 */
public class VulkanRender extends TitleHudRenderer {
    public VulkanRender(Minecraft client) {
        super(client, false, "vulkan_title");
    }

    @Override
    protected boolean available() {
        return VulkanModCompat.isUsable();
    }
}
