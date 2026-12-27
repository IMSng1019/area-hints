package areahint.classic;

import areahint.font.TitleFont;
import org.lwjgl.opengl.GL11;
import java.lang.ref.WeakReference;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

import static areahint.font.TitleFont.SIDE;

/** 经典 Forge 使用固定管线绘制相同的字形图集，离开时恢复原版纹理、颜色和混合状态。 */
final class ClassicFontTexture {
    private static final ClassicFontTexture[] SLOTS = new ClassicFontTexture[TitleFont.SLOTS * 2];
    private static IntBuffer buffer;
    private final int id = GL11.glGenTextures();
    private WeakReference<TitleFont.Page> page = new WeakReference<>(null);
    private int revision;

    // 在客户端线程回收本机纹理，关编辑器时仍保留 HUD 正在使用的图集。
    static void release(boolean preview) {
        int first = preview ? TitleFont.SLOTS : 0;
        for (int i = first; i < first + TitleFont.SLOTS; i++) {
            if (SLOTS[i] == null) continue;
            GL11.glDeleteTextures(SLOTS[i].id);
            SLOTS[i] = null;
        }
        for (ClassicFontTexture slot : SLOTS) if (slot != null) return;
        buffer = null;
    }

    static void draw(TitleFont.Glyph glyph, float x, float y, float scale, int argb, boolean shade, boolean preview) {
        if (glyph.width == 0 || glyph.height == 0) return;
        int slot = glyph.page.slot + (preview ? TitleFont.SLOTS : 0);
        if (SLOTS[slot] == null) SLOTS[slot] = new ClassicFontTexture();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT);
        try {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            SLOTS[slot].bind(glyph.page);
            int shadow = (argb & 0xff000000) | ((argb & 0xfcfcfc) >> 2);
            if (shade) quad(glyph, x + scale, y + scale, scale / glyph.pixelsPerUnit, shadow);
            quad(glyph, x, y, scale / glyph.pixelsPerUnit, argb);
        } finally {
            GL11.glPopAttrib();
        }
    }

    private void bind(TitleFont.Page next) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        if (page.get() == next && revision == next.revision()) return;
        if (buffer == null) buffer = ByteBuffer.allocateDirect(SIDE * SIDE * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
        buffer.clear();
        // GL_RGBA 按字节读取，缓冲区按本机整数顺序写入。
        for (int argb : next.pixels()) {
            int abgr = TitleFont.Page.abgr(argb);
            buffer.put(ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN ? abgr : Integer.reverseBytes(abgr));
        }
        buffer.flip();
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, SIDE, SIDE, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
        page = new WeakReference<>(next);
        revision = next.revision();
    }

    private static void quad(TitleFont.Glyph g, float x, float y, float unit, int color) {
        float left = x + g.dx * unit, right = left + g.width * unit;
        float top = y + g.dy * unit, bottom = top + g.height * unit;
        float u = g.u / (float) SIDE, v = g.v / (float) SIDE;
        float u1 = (g.u + g.width) / (float) SIDE, v1 = (g.v + g.height) / (float) SIDE;
        GL11.glColor4f((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, (color >>> 24) / 255f);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(u, v); GL11.glVertex2f(left, top);
        GL11.glTexCoord2f(u, v1); GL11.glVertex2f(left, bottom);
        GL11.glTexCoord2f(u1, v1); GL11.glVertex2f(right, bottom);
        GL11.glTexCoord2f(u1, v); GL11.glVertex2f(right, top);
        GL11.glEnd();
    }
}
