package areahint.classic;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.Iterator;
import java.util.LinkedHashMap;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/** CPU 生成抗锯齿字形；动态颜色和渐变只改变四边形颜色，不重复生成位图。 */
public final class ClassicCpuTitle {
    private static final Font FONT = new Font(Font.SANS_SERIF,Font.BOLD,32);
    private static final FontRenderContext CONTEXT = new FontRenderContext(null,true,true);
    private static final LinkedHashMap<Integer,Glyph> CACHE = new LinkedHashMap<>(128,.75f,true);

    private ClassicCpuTitle() {}

    public static void draw(int slot,String text,int centerX,int y,float scale,int argb) {
        draw(slot,text,centerX,y,scale,argb,null,0);
    }

    public static void draw(int slot,String text,int centerX,int y,float scale,int argb,String colorSpec,long millis) {
        if (text == null || text.isEmpty()) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        try {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
            int advance=0;
            int[] points = text.codePoints().toArray();
            for (int code : points) advance += glyph(code).advance;
            // 标准字号以 Minecraft 的九像素字体高度为基准。
            float ratio = scale/4f, x = centerX - advance*ratio/2f;
            for (int i=0;i<points.length;i++) {
                Glyph g = glyph(points[i]);
                int rgb = colorSpec == null ? argb : ClassicClientSettings.rgb(colorSpec,millis,i);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D,g.texture);
                GL11.glColor4ub((byte)0,(byte)0,(byte)0,(byte)((argb>>>24)/2));
                quad(x+scale,y+scale,ratio*g.width,ratio*g.height);
                GL11.glColor4ub((byte)(rgb>>16),(byte)(rgb>>8),(byte)rgb,(byte)(argb>>>24));
                quad(x,y,ratio*g.width,ratio*g.height);
                x += g.advance*ratio;
            }
        } finally {
            GL11.glPopClientAttrib();
            GL11.glPopAttrib();
        }
    }

    private static void quad(float x,float y,float w,float h) {
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0,0); GL11.glVertex2f(x,y);
        GL11.glTexCoord2f(0,1); GL11.glVertex2f(x,y+h);
        GL11.glTexCoord2f(1,1); GL11.glVertex2f(x+w,y+h);
        GL11.glTexCoord2f(1,0); GL11.glVertex2f(x+w,y);
        GL11.glEnd();
    }

    private static Glyph glyph(int code) {
        Glyph glyph = CACHE.get(code);
        if (glyph != null) return glyph;
        if (CACHE.size()>=512) {
            Iterator<Glyph> oldest=CACHE.values().iterator();
            GL11.glDeleteTextures(oldest.next().texture);
            oldest.remove();
        }
        glyph = new Glyph(new String(Character.toChars(code)));
        CACHE.put(code,glyph);
        return glyph;
    }

    private static final class Glyph {
        final int texture, advance, width, height;
        Glyph(String character) {
            advance = (int)Math.ceil(FONT.getStringBounds(character,CONTEXT).getWidth());
            width = Math.max(1,advance+4);
            height = (int)Math.ceil(FONT.getLineMetrics(character,CONTEXT).getHeight())+2;
            BufferedImage bitmap = new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = bitmap.createGraphics();
            try {
                graphics.setFont(FONT);
                graphics.setColor(Color.WHITE);
                graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                graphics.drawString(character,1,graphics.getFontMetrics().getAscent());
            } finally { graphics.dispose(); }
            ByteBuffer pixels = BufferUtils.createByteBuffer(width*height);
            for (int y=0;y<height;y++) for (int x=0;x<width;x++) pixels.put((byte)(bitmap.getRGB(x,y)>>>24));
            pixels.flip();
            texture=GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D,texture);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT,1);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL11.GL_ALPHA,width,height,0,GL11.GL_ALPHA,GL11.GL_UNSIGNED_BYTE,pixels);
        }
    }
}
