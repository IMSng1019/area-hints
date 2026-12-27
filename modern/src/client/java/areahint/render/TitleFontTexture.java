package areahint.render;

import areahint.Areashint;
import areahint.font.TitleFont;
import areahint.util.GuiMatrixCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.lang.ref.WeakReference;

import static areahint.font.TitleFont.SIDE;

/** 原版纹理管理器负责资源生命周期。预览和 HUD 各用固定槽位，防止同一帧提交的文字互相覆盖。 */
final class TitleFontTexture {
    private static final TitleFontTexture[] SLOTS = new TitleFontTexture[TitleFont.SLOTS * 2];
    private final Identifier id;
    private final DynamicTexture texture;
    private WeakReference<TitleFont.Page> uploaded = new WeakReference<>(null);
    private int revision;

    // 仅在客户端线程释放指定画布持有的纹理，下一次使用时重新注册同一标识。
    static void release(boolean preview) {
        int first = preview ? TitleFont.SLOTS : 0;
        for (int i = first; i < first + TitleFont.SLOTS; i++) {
            TitleFontTexture atlas = SLOTS[i];
            if (atlas == null) continue;
            Minecraft.getInstance().getTextureManager().release(atlas.id);
            SLOTS[i] = null;
        }
    }

    private TitleFontTexture(int slot) {
        id = Identifier.fromNamespaceAndPath(Areashint.MOD_ID, "title_font/" + slot);
        texture = new DynamicTexture("Area Hints", SIDE, SIDE, false);
        Minecraft.getInstance().getTextureManager().register(id, texture);
    }

    private void update(TitleFont.Page page) {
        if (uploaded.get() == page && revision == page.revision()) return;
        int[] pixels = page.pixels();
        var image = texture.getPixels();
        for (int y = 0; y < SIDE; y++) {
            for (int x = 0; x < SIDE; x++) {
                image.setPixel(x, y, pixels[y * SIDE + x]);
            }
        }
        texture.upload();
        uploaded = new WeakReference<>(page);
        revision = page.revision();
    }

    static void draw(GuiGraphicsExtractor context, TitleFont.Glyph glyph, float x, int color, boolean preview) {
        draw(context, glyph, x, color, preview, true);
    }

    static void draw(GuiGraphicsExtractor context, TitleFont.Glyph glyph, float x, int color, boolean preview, boolean shade) {
        if (glyph.width == 0 || glyph.height == 0) return;
        int slot = glyph.page.slot + (preview ? TitleFont.SLOTS : 0);
        if (SLOTS[slot] == null) SLOTS[slot] = new TitleFontTexture(slot);
        TitleFontTexture atlas = SLOTS[slot];
        atlas.update(glyph.page);
        GuiMatrixCompat.push(context);
        GuiMatrixCompat.translate(context, x, 0);
        int density = glyph.pixelsPerUnit;
        GuiMatrixCompat.scale(context, 1f / density, 1f / density);
        int shadow = (color & 0xff000000) | ((color & 0xfcfcfc) >> 2);
        if (shade) atlas.blit(context, glyph, glyph.dx + density, glyph.dy + density, shadow);
        atlas.blit(context, glyph, glyph.dx, glyph.dy, color);
        GuiMatrixCompat.pop(context);
    }

    private void blit(GuiGraphicsExtractor context, TitleFont.Glyph glyph, int x, int y, int color) {
        context.blit(RenderPipelines.GUI_TEXTURED, id, x, y, glyph.u, glyph.v, glyph.width, glyph.height, SIDE, SIDE, color);
    }
}
