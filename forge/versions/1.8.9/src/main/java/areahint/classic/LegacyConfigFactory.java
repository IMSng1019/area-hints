package areahint.classic;

import java.util.Collections;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.fml.client.IModGuiFactory;

/** 模组列表中的配置入口同样使用玩家个人配置草稿。 */
public final class LegacyConfigFactory implements IModGuiFactory {
    public void initialize(Minecraft client) {}
    public Set<RuntimeOptionCategoryElement> runtimeGuiCategories() { return Collections.emptySet(); }
    public Class<? extends GuiScreen> mainConfigGuiClass() { return Settings.class; }
    public RuntimeOptionGuiHandler getHandlerFor(RuntimeOptionCategoryElement option) { return null; }
    public static final class Settings extends LegacyMenuScreen {
        public Settings(GuiScreen parent) { super(parent,"settings",null); }
    }
}
