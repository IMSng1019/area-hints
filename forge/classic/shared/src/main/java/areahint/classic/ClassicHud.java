package areahint.classic;

import areahint.render.AreaTitleVisibility;
import areahint.font.TitleFont;
import areahint.data.ConfigData;
import areahint.titleeditor.TitlePlayback;
import areahint.titleeditor.TitleProject;
import areahint.titleeditor.TitleTiming;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 五个客户端共用主版的显示路径、字体度量和动画，平台只负责绘制实际游戏字形。 */
public final class ClassicHud {
    public interface Painter {
        int width(String text);
        int fontHeight();
        void text(String text, float x, float y, float scale, int argb);
        void box(float x, float y, float width, float height, int argb);
    }

    private final Map<String,JsonObject> index = new HashMap<>();
    private final AreaTitleVisibility titleVisibility = new AreaTitleVisibility();
    private List<JsonObject> snapshot;
    private String dimension, name, style, dimensionName, dimensionColor;
    private List<Part> path = Collections.emptyList();
    private String title = "", subtitle = "", subtitleColor;
    private long started, sampled;
    private TitleTiming timing;
    private List<String> lines = Collections.emptyList();
    private int wrapWidth = -1;
    private float wrapScale;
    private Object wrapFont;

    public String title() { return title; }
    public long started() { return started; }

    public void clear() {
        titleVisibility.reset();
        title = subtitle = "";
        dimension = null;
        snapshot = null;
        path = Collections.emptyList();
        index.clear();
        sampled = started = 0;
        timing = null;
        wrapWidth = -1;
    }

    public boolean due(long now) {
        long interval = Math.max(1, Math.round(1e9 / ClassicClientSettings.get().getFrequency()));
        if (sampled != 0 && now - sampled < interval) return false;
        sampled = now;
        return true;
    }

    /** 返回真实域名身份是否改变，联合域的重名不会吞掉切换音效。 */
    public boolean update(ClassicEditor editor, String areaName, String fallback, String fallbackColor, long now) {
        String newStyle = ClassicClientSettings.get().getTitleStyle();
        boolean dimensionChanged = !Objects.equals(dimension,editor.dimension());
        boolean changed = dimensionChanged || !Objects.equals(name,areaName);
        boolean refreshed = snapshot != editor.areas();
        if (refreshed) {
            snapshot = editor.areas();
            index.clear();
            for (JsonObject entry : snapshot) index.put(ClassicArea.string(entry,"name"),entry);
        }
        if (!changed && !refreshed && Objects.equals(newStyle,style)
                && Objects.equals(dimensionName,fallback) && Objects.equals(dimensionColor,fallbackColor)) return false;
        dimension = editor.dimension();
        dimensionName = fallback;
        dimensionColor = fallbackColor;
        name = areaName;
        style = newStyle;
        JsonObject area = index.get(name);
        boolean hideOnReturn = ClassicClientSettings.get().shouldHideParentTitleOnReturn();
        if (dimensionChanged) {
            titleVisibility.reset();
            // 新维度的首次跳字即使同名也应显示。
            if (hideOnReturn) started = 0;
        }
        boolean visible = titleVisibility.update(areaName, hideOnReturn, editor::getParentAreaName);
        List<Part> next = new ArrayList<>();
        if (area == null) {
            next.add(new Part(fallback == null ? dimension : fallback,fallbackColor));
        } else {
            LinkedList<JsonObject> chain = new LinkedList<>();
            Set<String> seen = new HashSet<>();
            boolean parents = "full".equals(style) || ("mixed".equals(style) && area.get("level").getAsInt()==2);
            for (JsonObject item=area; item!=null && seen.add(ClassicArea.string(item,"name"));) {
                chain.addFirst(item);
                if (!parents) break;
                item = index.get(ClassicArea.string(item,"base-name"));
            }
            for (JsonObject item : chain) {
                if (!next.isEmpty()) next.add(new Part("·","#FFFFFF"));
                String surface = ClassicArea.string(item,"surfacename");
                next.add(new Part(surface == null ? ClassicArea.string(item,"name") : surface, ClassicArea.string(item,"color")));
            }
        }
        String sub = area == null ? null : ClassicArea.string(area,"subtitle");
        String color = area == null ? null : ClassicArea.string(area,"subtitlecolor");
        present(next,sub,color,now,visible);
        if (changed) ClassicClientLog.transition(dimension,fallback,area);
        return changed;
    }

    /** 同一协议的早期服务端只发送变化后的提示；缺少快照时仍能显示文本。 */
    public void fromPacket(String text,String color,String sub,String subColor,long now) {
        present(Collections.singletonList(new Part(text,color)),sub,subColor,now,true);
    }

    private void present(List<Part> next,String sub,String color,long now,boolean visible) {
        String normalized = TitlePlayback.normalizeSubtitle(sub);
        String body = normalized == null ? "" : normalized;
        // 即使不播放动画也更新当前域名文本，供调试信息和后续切换使用。
        if (!visible) {
            started = 0;
        } else if (started == 0 || !next.equals(path) || !body.equals(subtitle) || !Objects.equals(color,subtitleColor)) {
            started = now;
            // 在真实触发时锁定三段时长，应用草稿不能让正在退场的跳字重新出现。
            TitleProject project = ClassicClientSettings.get().getTitleProject();
            timing = project == null ? null : project.timing();
            wrapWidth = -1;
        }
        path = next;
        StringBuilder name = new StringBuilder();
        for (Part p : path) name.append(p.text);
        title = name.toString();
        subtitle = body;
        subtitleColor = color;
    }

    // 单独缓存预览的折行结果，保留各级颜色，禁止试播修改检测、去重和音效状态。
    ClassicHud snapshot() {
        ClassicHud copy = new ClassicHud();
        copy.path = path;
        copy.title = title;
        copy.subtitle = subtitle;
        copy.subtitleColor = subtitleColor;
        return copy;
    }

    public void render(Painter painter,int width,int height,long now,boolean cpu) {
        if (started == 0 || title.isEmpty()) return;
        long elapsed = (now-started)/1_000_000L;
        TitleTiming active = timing == null ? TitleTiming.DEFAULT : timing;
        if (elapsed < 0 || elapsed >= active.totalMs()) return;
        ConfigData config = ClassicClientSettings.get();
        draw(painter,width,height,config.getTitleSize(),config.getSubtitleSize(),cpu,
                active.at(elapsed),timing == null ? System.currentTimeMillis() : elapsed);
    }

    void draw(Painter painter,int width,int height,String titleSize,String subtitleSize,boolean cpu,
              TitleTiming.Frame frame,long millis) {
        if (!TitlePlayback.visible(frame)) return;
        int alpha = (int)(255*frame.alpha);
        float x = width/2;
        float y = height/4 + frame.offsetY;
        float titleScale = ConfigData.getSizeScale(titleSize);
        line(painter,path,x,y,titleScale,alpha,cpu,millis);
        if (subtitle.isEmpty()) return;
        float scale = ClassicClientSettings.scale(titleSize,subtitleSize);
        Object metrics = ClassicClientSettings.titleFonts.current()==null ? painter : ClassicClientSettings.titleFonts.current();
        if (width!=wrapWidth || scale!=wrapScale || wrapFont!=metrics) {
            lines = wrap(painter,subtitle,width,scale);
            wrapWidth=width; wrapScale=scale; wrapFont=metrics;
        }
        y += Math.round(painter.fontHeight()*titleScale)+4;
        for (String text : lines) {
            line(painter,Collections.singletonList(new Part(text,subtitleColor)),x,y,scale,alpha,cpu,millis);
            y+=Math.max(1,Math.round((painter.fontHeight()+2)*scale));
        }
    }

    private static List<String> wrap(Painter p,String text,int width,float scale) {
        List<String> result = new ArrayList<>();
        if (text.indexOf('\n')>=0) {
            for (String part : text.split("\\r?\\n")) if (!part.trim().isEmpty()) result.add(part.trim());
        } else {
            int limit = Math.max(80,(int)(width*.70f/scale));
            TitleFont custom=ClassicClientSettings.titleFonts.current();
            if (custom!=null) return custom.wrap(text,limit,p::width);
            StringBuilder line = new StringBuilder();
            int used = 0;
            for (int i=0;i<text.length();) {
                String glyph = new String(Character.toChars(text.codePointAt(i)));
                int advance = p.width(glyph);
                if (used+advance>limit && line.length()>0) {
                    if (!line.toString().trim().isEmpty()) result.add(line.toString().trim());
                    line.setLength(0);
                    used=0;
                }
                line.append(glyph);
                used+=advance;
                i+=glyph.length();
            }
            if (!line.toString().trim().isEmpty()) result.add(line.toString().trim());
        }
        return result;
    }

    private static void line(Painter p,List<Part> parts,float center,float y,float scale,int alpha,boolean cpu,long millis) {
        TitleFont custom=ClassicClientSettings.titleFonts.current();
        if (custom!=null) {
            float width=0;
            for (Part part:parts) width+=custom.width(part.text,p::width);
            float start=center-width*scale/2;
            if (cpu) p.box(start-4*scale,y-2*scale,(width+8)*scale,(p.fontHeight()+4)*scale,(alpha/2)<<24);
            for (Part part:parts) {
                float origin=start;
                start+=scale*custom.walk(part.text,p::width,(glyph,missing,x,rgb,index) -> {
                    int color=alpha<<24 | (rgb==-1 ? ClassicClientSettings.rgb(part.color,millis,index) : rgb);
                    if (glyph==null) p.text(missing,origin+x*scale,y,scale,color);
                    else ClassicFontTexture.draw(glyph,origin+x*scale,y,scale,color);
                });
            }
            return;
        }
        int width = 0;
        for (Part part : parts) width+=p.width(part.text);
        float left = center-(width/2)*scale;
        if (cpu) p.box(left-4*scale,y-2*scale,(width+8)*scale,(p.fontHeight()+4)*scale,(alpha/2)<<24);
        int opacity = alpha<<24;
        for (Part part : parts) {
            if (part.color!=null && part.color.endsWith("_CHAR")) {
                int index=0;
                for (int i=0;i<part.text.length();) {
                    String glyph = new String(Character.toChars(part.text.codePointAt(i)));
                    p.text(glyph,left,y,scale,opacity|ClassicClientSettings.rgb(part.color,millis,index++));
                    left+=p.width(glyph)*scale;
                    i+=glyph.length();
                }
            } else {
                p.text(part.text,left,y,scale,opacity|ClassicClientSettings.rgb(part.color,millis,0));
                left+=p.width(part.text)*scale;
            }
        }
    }

    private static final class Part {
        final String text,color;
        Part(String text,String color) { this.text=text==null ? "" : text; this.color=color; }
        @Override public boolean equals(Object object) {
            if (!(object instanceof Part)) return false;
            Part other=(Part)object;
            return text.equals(other.text) && Objects.equals(color,other.color);
        }
        @Override public int hashCode() { return Objects.hash(text,color); }
    }
}
