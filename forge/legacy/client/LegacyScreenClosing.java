package areahint.forge.client;

import net.minecraft.client.gui.screen.Screen;
import net.minecraftforge.client.event.ScreenEvent;

/** 为 1.18 系列提供按具体界面实例释放地图编辑器和输入回调的事件。 */
public final class LegacyScreenClosing extends ScreenEvent {
    public LegacyScreenClosing(Screen screen) {
        super(screen);
    }
}
