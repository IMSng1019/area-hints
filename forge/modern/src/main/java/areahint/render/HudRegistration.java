package areahint.render;

import areahint.Areashint;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.gui.overlay.ForgeLayer;

public final class HudRegistration {
    private static final Map<String, ForgeLayer> layers = new LinkedHashMap<>();

    public static void install() {
        AddGuiOverlayLayersEvent.BUS.addListener(event -> event.getLayeredDraw().add(
                Identifier.fromNamespaceAndPath(Areashint.MOD_ID, "hud"), (graphics, delta) -> {
                    for (var layer : layers.values()) layer.extract(graphics, delta);
                }));
    }

    public static void register(String path, ForgeLayer layer) {
        layers.put(path, layer);
    }
}
