package areahint.render;

import areahint.Areashint;
import areahint.font.TitleFont;
import areahint.util.GuiMatrixCompat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.lang.ref.WeakReference;

import static areahint.font.TitleFont.SIDE;

/** 原版纹理管理器负责资源生命周期。预览和 HUD 各用固定槽位，防止同一帧提交的文字互相覆盖。 */
final class TitleFontTexture {
    private static final TitleFontTexture[] SLOTS = new TitleFontTexture[TitleFont.SLOTS * 2];
    private final Identifier id;
    private final NativeImageBackedTexture texture;
    private WeakReference<TitleFont.Page> uploaded = new WeakReference<>(null);
    private int revision;

    // 仅在客户端线程释放指定画布持有的纹理，下一次使用时重新注册同一标识。
    static void release(boolean preview) {
        int first = preview ? TitleFont.SLOTS : 0;
        for (int i = first; i < first + TitleFont.SLOTS; i++) {
            TitleFontTexture atlas = SLOTS[i];
            if (atlas == null) continue;
            MinecraftClient.getInstance().getTextureManager().destroyTexture(atlas.id);
            SLOTS[i] = null;
        }
    }

    private TitleFontTexture(int slot) {
        id = Identifier.tryParse(Areashint.MOD_ID + ":title_font/" + slot);
        //? if >=1.21.5 {
        /*texture = new NativeImageBackedTexture("Area Hints", SIDE, SIDE, false);*/
        //?} else {
        texture = new NativeImageBackedTexture(SIDE, SIDE, false);
        //?}
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, texture);
    }

    private void update(TitleFont.Page page) {
        if (uploaded.get() == page && revision == page.revision()) return;
        int[] pixels = page.pixels();
        var image = texture.getImage();
        for (int y = 0; y < SIDE; y++) {
            for (int x = 0; x < SIDE; x++) {
                // 新版直接写 ARGB，旧版按 ABGR 顺序上传彩色原稿。
                //? if >=1.21.2 {
                /*image.setColorArgb(x, y, pixels[y * SIDE + x]);*/
                //?} else {
                image.setColor(x, y, TitleFont.Page.abgr(pixels[y * SIDE + x]));
                //?}
            }
        }
        texture.upload();
        uploaded = new WeakReference<>(page);
        revision = page.revision();
    }

    static void draw(DrawContext context, TitleFont.Glyph glyph, float x, int color, boolean preview) {
        draw(context, glyph, x, color, preview, true);
    }

    static void draw(DrawContext context, TitleFont.Glyph glyph, float x, int color, boolean preview, boolean shade) {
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

    private void blit(DrawContext context, TitleFont.Glyph glyph, int x, int y, int color) {
        //? if <=1.21.1 {
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(((color >> 16) & 255) / 255f,
                ((color >> 8) & 255) / 255f, (color & 255) / 255f, (color >>> 24) / 255f);
        context.drawTexture(id, x, y, glyph.u, glyph.v, glyph.width, glyph.height, SIDE, SIDE);
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1, 1, 1, 1);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        //?} else if <1.21.6 {
        /*context.drawTexture(net.minecraft.client.render.RenderLayer::getGuiTextured, id, x, y, glyph.u, glyph.v, glyph.width, glyph.height, SIDE, SIDE, color);*/
        //?} else {
        /*context.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, id, x, y, glyph.u, glyph.v, glyph.width, glyph.height, SIDE, SIDE, color);*/
        //?}
    }
}
