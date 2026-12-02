package areahint.classic.xaero;

import areahint.classic.ClassicAreas;
import java.util.List;
import java.util.Objects;
import java.util.function.ToIntFunction;
import org.lwjgl.opengl.GL11;
import static areahint.classic.xaero.XaeroMembers.*;

/** 编辑器复用 Xaero 已上传的地图纹理和源瓦片，所有读取都限定在当前客户端世界。 */
public final class ClassicMapTerrain {
    private static boolean absent;
    private static Boolean layered;
    private ClassicMapTerrain() {}

    public static boolean available() {
        if (!absent) try { type("xaero.map.WorldMapSession"); }
        catch (ClassNotFoundException | LinkageError missing) { absent=true; }
        return !absent;
    }

    private static Object processor(Object world,String dimension) throws ReflectiveOperationException {
        if (absent || world == null || dimension == null) return null;
        Object session = call(type("xaero.map.WorldMapSession"),"getCurrentSession");
        if (session == null || !Boolean.TRUE.equals(call(session,"isUsable"))) return null;
        Object p = call(session,"getMapProcessor");
        if (p == null || call(p,"getWorld") != world || Boolean.TRUE.equals(call(p,"isWaitingForWorldUpdate"))) return null;
        Object map = call(p,"getMapWorld");
        Object current = map == null ? null : call(map,"getCurrentDimension");
        if (current == null) return null;
        Object key = call(current,"getDimId");
        boolean matches = key instanceof Number ? dimension.equals(ClassicAreas.dimension(((Number)key).intValue()))
                : key != null && key.toString().endsWith(" / " + dimension + "]");
        if (!matches) return null;
        if (layered == null) {
            try { p.getClass().getMethod("getMapTile",int.class,int.class,int.class); layered = true; }
            catch (NoSuchMethodException older) { layered = false; }
        }
        Object future = call(current,"getFutureMultiworldUnsynced");
        if (future != null && !Objects.equals(future,call(current,"getCurrentMultiworld"))) return null;
        if (layered) {
            Object playerMap = call(current,"getPlayerMapKey");
            if (playerMap == null || !playerMap.equals(call(current,"getSelectedMapKeyUnsynced"))) return null;
        }
        return p;
    }

    private static Object at(Object p,String name,int x,int z) throws ReflectiveOperationException {
        return layered ? call(p,name,Integer.MAX_VALUE,x,z) : call(p,name,x,z);
    }

    public static byte[] read(Object world,String dimension,int cx,int cz,ToIntFunction<Object> classify) {
        try {
            Object p = processor(world,dimension);
            if (p == null) return null;
            Object region = layered ? call(p,"getLeafMapRegion",Integer.MAX_VALUE,cx>>5,cz>>5,false)
                    : call(p,"getMapRegion",cx>>5,cz>>5,false);
            if (region == null) return null;
            synchronized (field(region,"writerThreadPauseSync")) {
                synchronized (region) {
                    if (number(call(region,"getLoadState")) == 1) return null;
                    Object tile = at(p,"getMapTile",cx,cz);
                    if (tile == null || !Boolean.TRUE.equals(call(tile,"isLoaded"))) return null;
                    if (layered && number(call(tile,"getWrittenCaveStart")) != Integer.MAX_VALUE) return null;
                    byte[] result = new byte[256];
                    for (int x=0;x<16;x++) for (int z=0;z<16;z++) {
                        Object block = call(tile,"getBlock",x,z);
                        if (block == null || !layered && Boolean.TRUE.equals(call(block,"isCaveBlock"))) continue;
                        int ground = classify.applyAsInt(call(block,"getState"));
                        if (ground != 0) {
                            List<?> overlays = (List<?>)call(block,"getOverlays");
                            if (overlays != null) for (Object overlay : overlays) {
                                if (overlay == null || !Boolean.TRUE.equals(call(overlay,"isWater"))) { ground=0; break; }
                                ground=2;
                            }
                        }
                        result[x*16+z]=(byte)ground;
                    }
                    return result;
                }
            }
        } catch (ClassNotFoundException missing) { absent=true; }
        catch (ReflectiveOperationException | LinkageError unavailable) { warn(unavailable); }
        return null;
    }

    public static void draw(Object world,String dimension,double west,double north,double scale,int l,int t,int r,int b) {
        if (absent || !(scale > 0)) return;
        double size = 64*scale;
        // 只在能辨认源图块的缩放级别逐块绘制，极远缩放仍由网格和域名轮廓提供定位。
        if ((Math.ceil((r-l)/size)+1)*(Math.ceil((b-t)/size)+1) > 1024) return;
        try {
            Object p = processor(world,dimension);
            if (p == null) return;
            GL11.glPushAttrib(GL11.GL_TEXTURE_BIT | GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
            try {
                GL11.glEnable(GL11.GL_TEXTURE_2D);
                GL11.glDisable(GL11.GL_CULL_FACE);
                GL11.glColor4f(1,1,1,1);
                int firstX=(int)Math.floor(west/64),firstZ=(int)Math.floor(north/64);
                int lastX=(int)Math.floor((west+(r-l)/scale)/64),lastZ=(int)Math.floor((north+(b-t)/scale)/64);
                for (int x=firstX;x<=lastX;x++) for (int z=firstZ;z<=lastZ;z++) {
                    Object chunk=at(p,"getMapChunk",x,z);
                    if (chunk == null) continue;
                    int texture=((Number)call(chunk,"getGlColorTexture")).intValue();
                    if (texture <= 0 || !GL11.glIsTexture(texture)) continue;
                    double x0=l+(64.0*x-west)*scale, y0=t+(64.0*z-north)*scale;
                    double x1=Math.max(l,x0),y1=Math.max(t,y0),x2=Math.min(r,x0+size),y2=Math.min(b,y0+size);
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D,texture);
                    GL11.glBegin(GL11.GL_QUADS);
                    vertex(x1,y1,x0,y0,size); vertex(x2,y1,x0,y0,size);
                    vertex(x2,y2,x0,y0,size); vertex(x1,y2,x0,y0,size);
                    GL11.glEnd();
                }
            } finally { GL11.glPopAttrib(); }
        } catch (ClassNotFoundException missing) { absent=true; }
        catch (ReflectiveOperationException | LinkageError unavailable) { warn(unavailable); }
    }

    private static void vertex(double x,double y,double x0,double y0,double size) {
        GL11.glTexCoord2d((x-x0)/size,(y-y0)/size);
        GL11.glVertex2d(x,y);
    }

    private static boolean warned;
    private static void warn(Throwable error) {
        if (!warned) java.util.logging.Logger.getLogger("areas_hint/xaero").warning("Xaero terrain: " + error);
        warned=true;
    }
}
