package areahint.classic;

import areahint.render.AreaTitleVisibility;
import areahint.render.FlashColorHelper;
import areahint.font.TitleFont;
import areahint.font.TitleSprites;
import areahint.titleeditor.TitleMedia;
import areahint.data.ConfigData;
import areahint.titleeditor.TitleAudio;
import areahint.titleeditor.TitleContext;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleEditorPanel;
import areahint.titleeditor.TitleLayout;
import areahint.titleeditor.TitlePlayback;
import areahint.titleeditor.TitleProject;
import areahint.titleeditor.TitleSequence;
import areahint.titleeditor.TitleSound;
import areahint.titleeditor.TitleTiming;
import areahint.titleeditor.TitleVisits;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.lwjgl.opengl.GL11;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;

/** 五个客户端共用主版的显示路径、字体度量和动画，平台只负责绘制实际游戏字形。 */
public final class ClassicHud {
    public interface Painter {
        int width(String text);
        int fontHeight();
        void text(String text, float x, float y, float scale, int argb);
        default void glyph(String text, float x, float y, float scale, int argb, boolean shadow) {
            text(text,x,y,scale,argb);
        }
        void box(float x, float y, float width, float height, int argb);

        // 原版字形和导入字体共用同一套屏幕变换，避免分行和下划线各自旋转。
        default void begin(float x,float y,float rotation,float stretch) {
            GL11.glPushMatrix();
            GL11.glTranslatef(x,y,0);
            GL11.glRotatef(rotation,0,0,1);
            GL11.glScalef(1,stretch,1);
            GL11.glTranslatef(-x,-y,0);
        }

        default void end() { GL11.glPopMatrix(); }
    }

    private static final TitleProject.Layer MAIN = new TitleProject.Layer(TitleProject.Source.TITLE);
    private final Map<String,JsonObject> index = new HashMap<>();
    private final AreaTitleVisibility titleVisibility = new AreaTitleVisibility();
    private final TitleVisits visits = new TitleVisits();
    private final TitleSequence sequence = new TitleSequence();
    private TitleSound sound;
    private DoubleSupplier output;
    private ConfigData audioConfig, sequenceConfig;
    private boolean customSound, paused;
    private long pausedAt, pausedNanos;
    private volatile boolean reloadSound;
    private TitleContext context;
    private boolean sequenced;
    private List<JsonObject> snapshot;
    private String dimension, name, style, dimensionName, dimensionColor;
    private List<Part> path = Collections.emptyList();
    private String title = "", subtitle = "", subtitleColor;
    private long started, sampled;
    private TitleTiming timing;
    private List<String> lines = Collections.emptyList();
    private int wrapWidth = -1;
    private float wrapScale;
    // 预览画笔会反向持有编辑器、原稿和撤销历史，分行缓存只借用其身份。
    private WeakReference<Object> wrapFont;
    private String wrapText;

    public String title() { return title; }
    public long started() { return started; }
    TitleContext context() { return context; }

    // 仅物理客户端提供真实资源和音频输出，独立预览画布不接管游戏音轨。
    public void audio(TitleSound sound,DoubleSupplier output) {
        this.sound = sound;
        this.output = output;
    }
    public boolean customSound() { return customSound; }
    public void reloadSound() { reloadSound = true; }

    void attach(TitleEditorPanel panel, ClassicMenuFlow.Host host, Runnable pastePath) {
        if (sound == null) return;
        refreshSound();
        ConfigData config = ClassicClientSettings.get();
        sound.configured(config.getSoundEvent(),config.getSoundPitch());
        ClassicSounds.catalog(sound,host.soundIds());
        sound.chooser(() -> host.pickAsset(pastePath));
        sound.attach(panel);
    }

    private void refreshSound() {
        if (reloadSound && sound != null) {
            reloadSound = false;
            sound.reload();
            releaseTextures();
        }
        if (output != null) sound.outputLevel((float)output.getAsDouble());
    }

    // 单机游戏菜单会暂停世界，音画一起冻结。纯视觉工程和编辑器仍沿用各自的原时钟。
    public void pause(boolean value,long now) {
        if (audioConfig == null || value == paused) return;
        paused = value;
        if (paused) {
            pausedAt = now;
            if (sound != null) sound.stopHud();
        } else pausedNanos += now - pausedAt;
    }

    private long sequenceMs(long now) { return ((paused ? pausedAt : now) - pausedNanos) / 1_000_000L; }

    private void stopSequence() {
        sequence.clear();
        sequenceConfig = null;
        if (audioConfig != null && sound != null) sound.stopHud();
        audioConfig = null;
        paused = false;
        pausedNanos = 0;
    }

    // 即便两个工程的片段结构相同，重新链接后的素材和播放快照也应随应用而切换。
    void projectApplied() {
        stopSequence();
        if (sound != null) sound.reload();
        ClassicFontTexture.release(false);
        started = 0;
        sequenced = false;
    }

    // 只在宿主替换设置快照时比较工程，调整总音量不重启片段，也不再解析素材。
    private void syncAudio(long now) {
        refreshSound();
        if (!sequence.active()) sequenceConfig = null;
        if (audioConfig == null) return;
        ConfigData config = ClassicClientSettings.get();
        if (config != audioConfig) {
            if (!Objects.equals(audioConfig.titleProjectJson(),config.titleProjectJson())) {
                stopSequence();
                started = 0;
                sequenced = false;
                return;
            }
            audioConfig = config;
        }
        if (!sequence.active()) stopSequence();
        else if (!paused && sound != null) sound.update(sequence,sequenceMs(now),config.getSoundLevel());
    }

    // 只在真正断开或更换连接时清除本次到访记录。
    public void clear() {
        releaseTextures();
        visits.clear();
        clearDisplay();
        if (sound != null) sound.clear();
    }

    private void releaseTextures() {
        ClassicFontTexture.release(true);
        ClassicFontTexture.release(false);
        if (ClassicClientSettings.titleFonts != null) ClassicClientSettings.titleFonts.releasePages();
        wrapFont = null;
        wrapWidth = -1;
    }

    // 在新维度快照抵达前就返回原维度，也属于一次回访。
    public void leaveDimension() {
        visits.leave();
    }

    // 换维度、重载或暂时关闭都要清空队列，但仍保留各维度的首访状态。
    public void clearDisplay() {
        titleVisibility.reset();
        stopSequence();
        customSound = false;
        sequenced = false;
        context = null;
        title = subtitle = "";
        dimension = null;
        snapshot = null;
        path = Collections.emptyList();
        index.clear();
        sampled = started = 0;
        timing = null;
        lines = Collections.emptyList();
        wrapText = null;
        wrapFont = null;
        wrapWidth = -1;
    }

    public boolean due(long now) {
        // 隐藏 HUD 时仍按客户端时间淘汰过期片段，不等待下一次域名检测。
        if (sequence.active()) sequence.advance(sequenceMs(now));
        syncAudio(now);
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
            stopSequence();
            // 新维度的首次跳字即使同名也应显示。
            if (hideOnReturn) started = 0;
        }
        boolean visible = titleVisibility.update(areaName, hideOnReturn, editor::getParentAreaName);
        JsonElement id = area == null ? null : area.get("id");
        String stableId = id != null && id.isJsonPrimitive() && id.getAsJsonPrimitive().isString() ? id.getAsString() : null;
        TitleProject.Visit visit = visits.enter(dimension,name,stableId);
        // 只在真实变化或快照刷新时沿当前索引取父链，排队项与试播不再依赖可变世界数据。
        context = TitleContext.create(dimension,fallback,fallbackColor,style,node(area),key -> node(index.get(key)));
        String sub = area == null ? null : ClassicArea.string(area,"subtitle");
        String color = area == null ? null : ClassicArea.string(area,"subtitlecolor");
        present(context.parts(MAIN),sub,color,now,visible,visit);
        if (changed) ClassicClientLog.transition(dimension,fallback,area);
        return visit != null;
    }

    private static TitleContext.Node node(JsonObject area) {
        if (area == null) return null;
        return new TitleContext.Node(ClassicArea.string(area,"name"),area.get("level").getAsInt(),
                ClassicArea.string(area,"base-name"),ClassicArea.string(area,"surfacename"),ClassicArea.string(area,"color"),
                ClassicArea.string(area,"subtitle"),ClassicArea.string(area,"subtitlecolor"));
    }

    /** 同一协议的早期服务端只发送变化后的提示；缺少快照时仍能显示文本。 */
    public void fromPacket(String text,String color,String sub,String subColor,long now) {
        context = null;
        present(Collections.singletonList(new Part(text,color)),sub,subColor,now,true,null);
    }

    private void present(List<Part> next,String sub,String color,long now,boolean visible,TitleProject.Visit visit) {
        syncAudio(now);
        String normalized = TitlePlayback.normalizeSubtitle(sub);
        String body = normalized == null ? "" : normalized;
        ConfigData config = ClassicClientSettings.get();
        TitleProject project = config.getTitleProject();
        // 工程以真实到达为准，纯时长方案也能区分同名联合域名。无工程时保留原来的文本去重。
        boolean managed = context != null && project != null;
        // 所有完整工程的旧提示音都随队列启动；宿主仍负责未启用工程和纯时长方案的旧提示。
        TitleAudio.Clip prompt = managed && project.advanced() && sound != null
                ? sound.prompt(project,context,visit,config.getSoundEvent(),config.getSoundPitch()) : null;
        customSound = prompt != null || managed && project.handlesSound(context,visit);
        boolean trigger = managed ? visit != null : sequenced || started == 0 || !next.equals(path)
                || !body.equals(subtitle) || !Objects.equals(color,subtitleColor);
        // 即使不播放动画也更新当前域名文本，供调试信息和后续切换使用。
        if (!visible) {
            started = 0;
            sequenced = false;
            stopSequence();
        } else if (trigger) {
            started = now;
            sequenced = managed && project.advanced();
            if (sequenced) {
                // 静音工程也会排队和并行，仅在设置快照发生变化且下一次触发时比较创作内容。
                if (sequenceConfig != null && sequenceConfig != config
                        && !Objects.equals(sequenceConfig.titleProjectJson(), config.titleProjectJson())) stopSequence();
                sequenceConfig = config;
                if (prompt != null || !project.legacySound && project.hasCustomSound()) audioConfig = config;
                sequence.trigger(project,context,visit,sequenceMs(now),prompt);
                syncAudio(now);
            } else {
                stopSequence();
                // 在真实触发时锁定三段时长，应用草稿不能让正在退场的跳字重新出现。
                timing = project == null ? null : project.timing();
                wrapWidth = -1;
            }
        }
        path = next;
        StringBuilder name = new StringBuilder();
        for (Part p : path) name.append(p.text);
        title = name.toString();
        subtitle = body;
        subtitleColor = color;
    }

    public void render(Painter painter,int width,int height,long now,boolean cpu) {
        ConfigData config = ClassicClientSettings.get();
        syncAudio(now);
        if (sequenced) {
            if (sequence.active()) drawSequence(painter,width,height,config.getTitleSize(),config.getSubtitleSize(),cpu,
                    sequence.frames(sequenceMs(now)));
            return;
        }
        if (started == 0 || title.isEmpty()) return;
        long elapsed = (now-started)/1_000_000L;
        TitleTiming active = timing == null ? TitleTiming.DEFAULT : timing;
        if (elapsed < 0 || elapsed >= active.totalMs()) return;
        draw(painter,width,height,config.getTitleSize(),config.getSubtitleSize(),cpu,
                active.at(elapsed),timing == null ? System.currentTimeMillis() : elapsed);
    }

    // 编辑器与实播只传入各自时间轴的画面，经典版绘制器负责字形、精确颜色和 CPU 底纹。
    void drawSequence(Painter painter,int width,int height,String titleSize,String subtitleSize,boolean cpu,
                      List<TitleSequence.Frame> frames) {
        drawSequence(painter,width,height,titleSize,subtitleSize,cpu,frames,null,ClassicClientSettings.titleFont());
    }

    void drawSequence(Painter painter,int width,int height,String titleSize,String subtitleSize,boolean cpu,
                      List<TitleSequence.Frame> frames,Consumer<TitleLayout.Bounds> bounds,TitleFont inherited) {
        boolean preview = bounds != null;
        TitleLayout.Painter target = new TitleLayout.Painter() {
            private TitleFont font = inherited;
            @Override public TitleFont typeface() { return font; }
            @Override public TitleMedia media() { return sound == null ? null : sound.media(); }
            @Override public TitleSprites sprites() { return sound == null ? null : sound.sprites(preview); }
            @Override public void sprite(TitleFont.Glyph sprite,float x,float y,float scale,float alpha,boolean shadow) {
                ClassicFontTexture.draw(sprite,x,y,scale,(Math.round(alpha*255)<<24) | 0xffffff,shadow,preview);
            }
            @Override public void font(String id) {
                font = ClassicClientSettings.titleFonts.resolve(id,inherited);
            }
            @Override public Object metricsKey() { return font == null ? painter : font; }
            @Override public boolean cpu() { return cpu; }
            @Override public List<String> wrap(String text,int width,float scale) {
                return wrapped(painter,text,width,scale,font);
            }
            @Override public float width(String text) {
                return font == null ? painter.width(text) : font.width(text,painter::width);
            }
            @Override public float advance(Part part) {
                TitleFont.Glyph glyph = font == null ? null : font.cluster(part.text);
                return glyph == null ? painter.width(part.text) : glyph.advance;
            }
            @Override public void glyph(Part part,int index,float x,float y,float scale,float alpha,long millis,
                                        boolean shadow) {
                if (alpha * 255 < 4 || scale <= 0) return;
                int color = ((int)(alpha*255)<<24) | ClassicClientSettings.rgb(part.color,millis,index);
                TitleFont.Glyph glyph = font == null ? null : font.display(part.text, scale);
                if (glyph == null) painter.glyph(part.text,x,y,scale,color,shadow);
                else ClassicFontTexture.draw(glyph,x,y,scale,color,shadow,preview);
            }
            @Override public void box(float left,float top,float width,float height,int argb) {
                painter.box(left,top,width,height,argb);
            }
            @Override public void begin(float x,float y,float rotation,float stretch) {
                painter.begin(x,y,rotation,stretch);
            }
            @Override public void end() { painter.end(); }
            @Override public void line(List<Part> parts,float x,float y,float scale,float alpha,long millis) {
                ClassicHud.line(painter,parts,x,y,scale,(int)(alpha*255),cpu,millis,font,preview);
            }
            @Override public void decoration(float left,float top,float width,float alpha) {
                painter.box(left,top,width,1,((int)(alpha*255)<<24) | 0xffffff);
            }
        };
        try (TitleFont.Batch ignored = new TitleFont.Batch()) {
            TitleLayout.draw(frames,width,height,ConfigData.getSizeScale(titleSize),
                    ClassicClientSettings.scale(titleSize,subtitleSize),painter.fontHeight(),target,bounds);
        }
    }

    private void draw(Painter painter,int width,int height,String titleSize,String subtitleSize,boolean cpu,
                      TitleTiming.Frame frame,long millis) {
        if (!TitlePlayback.visible(frame)) return;
        int alpha = (int)(255*frame.alpha);
        float x = width/2;
        float y = height/4 + frame.offsetY;
        float titleScale = ConfigData.getSizeScale(titleSize);
        TitleFont font = ClassicClientSettings.titleFont();
        line(painter,path,x,y,titleScale,alpha,cpu,millis,font,false);
        if (subtitle.isEmpty()) return;
        float scale = ClassicClientSettings.scale(titleSize,subtitleSize);
        y += Math.round(painter.fontHeight()*titleScale)+4;
        for (String text : wrapped(painter,subtitle,width,scale,font)) {
            line(painter,Collections.singletonList(new Part(text,subtitleColor)),x,y,scale,alpha,cpu,millis,font,false);
            y+=Math.max(1,Math.round((painter.fontHeight()+2)*scale));
        }
    }

    private List<String> wrapped(Painter p,String text,int width,float scale,TitleFont custom) {
        Object metrics = custom == null ? p : custom;
        if (width!=wrapWidth || scale!=wrapScale || wrapFont==null || wrapFont.get()!=metrics || !text.equals(wrapText)) {
            lines = wrap(p,text,width,scale,custom);
            wrapWidth=width; wrapScale=scale; wrapFont=new WeakReference<>(metrics); wrapText=text;
        }
        return lines;
    }

    private static List<String> wrap(Painter p,String text,int width,float scale,TitleFont custom) {
        List<String> result = new ArrayList<>();
        if (text.indexOf('\n')>=0) {
            for (String part : text.split("\\r?\\n")) if (!part.trim().isEmpty()) result.add(part.trim());
        } else {
            int limit = Math.max(80,(int)(width*.70f/scale));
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

    private static void line(Painter p,List<Part> parts,float center,float y,float scale,int alpha,boolean cpu,long millis,
                             TitleFont custom, boolean preview) {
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
                    else ClassicFontTexture.draw(glyph,origin+x*scale,y,scale,color,true,preview);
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
            if (FlashColorHelper.isPerCharMode(part.color)) {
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

}
