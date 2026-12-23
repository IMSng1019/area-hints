package areahint.classic;

import areahint.data.ConfigData;
import areahint.font.TitleFont;
import areahint.titleeditor.TitleEditorPanel;
import areahint.titleeditor.TitleTiming;
import org.lwjgl.opengl.GL11;

import java.io.IOException;

/** 桥接经典版菜单与共用编辑器，预览画布按真实游戏窗口排版，再缩放至面板。 */
final class ClassicTitleEditor implements TitleEditorPanel.Canvas, ClassicHud.Painter {
    final TitleEditorPanel panel;
    private final ClassicMenuFlow ui;
    private final ConfigData outerDraft;
    private final ClassicHud livePreview;
    private final ClassicHud sample = new ClassicHud();
    private final boolean cpu;
    private ClassicMenuLayout.Paint paint;
    private int width, height;

    ClassicTitleEditor(ClassicMenuFlow ui,ConfigData outerDraft) {
        this.ui = ui;
        this.outerDraft = outerDraft;
        ClassicHud hud = ui.host.hud();
        boolean live = hud != null && !hud.title().isEmpty();
        livePreview = live ? hud.snapshot() : null;
        sample.fromPacket(ui.t("areahint.title_editor.sample"),"#FFFFFF",
                ui.t("areahint.title_editor.sample_subtitle"),"#FFE0A3",1L);
        TitleFont font = ClassicClientSettings.titleFonts.current();
        ConfigData active = ClassicClientSettings.get();
        cpu = "CPU".equals(active.getHintRender());
        panel = new TitleEditorPanel(active,font == null ? "Minecraft" : font.name(),live,ui::t);
    }

    void draw(ClassicMenuLayout.Paint paint,int width,int height,int mx,int my) {
        this.paint = paint;
        this.width = width;
        this.height = height;
        panel.draw(this,width,height,mx,my,System.nanoTime()/1_000_000L);
    }

    void press(int x,int y,int button) {
        TitleEditorPanel.Action action = panel.press(x,y,button,System.nanoTime()/1_000_000L);
        if (action == TitleEditorPanel.Action.CANCEL) ui.back();
        if (action != TitleEditorPanel.Action.APPLY) return;
        // 只提交编辑器负责的字段；外层设置未确认的字体、声音等仍由外层控制。
        ConfigData next = ClassicClientSettings.get().copy();
        panel.mergeInto(next);
        try {
            ClassicClientSettings.save(next);
        } catch (IOException | SecurityException error) {
            panel.failed();
            return;
        }
        panel.mergeInto(outerDraft);
        ui.back();
    }

    @Override public int width(String value) { return paint.width(value); }
    @Override public int fontHeight() { return paint.fontHeight(); }
    @Override public void box(int l,int t,int r,int b,int color) { paint.box(l,t,r,b,color); }
    @Override public void text(String value,int x,int y,int color) { paint.text(value,x,y,color); }

    @Override public void preview(int x,int y,int w,int h,String titleSize,String subtitleSize,
                                  TitleTiming.Frame frame,long elapsedMs) {
        if (frame.finished || w <= 0 || h <= 0 || width <= 0 || height <= 0) return;
        int pixelsX = paint.framebufferWidth(), pixelsY = paint.framebufferHeight();
        if (pixelsX <= 0 || pixelsY <= 0) return;
        float scale = Math.min((float)w/width,(float)h/height);
        // 裁剪区使用从左下角开始的物理像素，避免长域名和多行副字幕覆盖时间轴。
        GL11.glPushAttrib(GL11.GL_SCISSOR_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(x*pixelsX/width,(height-y-h)*pixelsY/height,w*pixelsX/width,h*pixelsY/height);
            GL11.glTranslatef(x+(w-width*scale)/2,y+(h-height*scale)/2,0);
            GL11.glScalef(scale,scale,1);
            ClassicHud preview = panel.useLive() && livePreview != null ? livePreview : sample;
            preview.draw(this,width,height,titleSize,subtitleSize,cpu,frame,elapsedMs);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    @Override public void box(float x,float y,float w,float h,int color) {
        paint.box(Math.round(x),Math.round(y),Math.round(x+w),Math.round(y+h),color);
    }

    @Override public void text(String value,float x,float y,float scale,int color) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x,y,0);
            GL11.glScalef(scale,scale,1);
            paint.text(value,0,0,color);
        } finally { GL11.glPopMatrix(); }
    }
}
