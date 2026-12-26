package areahint.classic;

import areahint.titleeditor.TitleEditorPanel;
import java.util.*;

/** 菜单命中和滚动共用同一组可见行；长文本在各版本用实际字宽折行。 */
public final class ClassicMenuLayout {
    public interface Paint {
        void box(int left,int top,int right,int bottom,int color);
        void text(String value,int x,int y,int color);
        default void plain(String value,int x,int y,int color) { text(value,x,y,color); }
        int width(String text);
        String trim(String text,int width);
        default int fontHeight() { return 9; }
        default int framebufferWidth() { return 0; }
        default int framebufferHeight() { return 0; }
    }
    private static final int STEP=22;
    private final ClassicMenuFlow ui;
    private final Paint paint;
    public final ClassicMenuText editor;
    private List<ClassicMenuFlow.Entry> rows=new ArrayList<>();
    private List<String> labels=new ArrayList<>();
    private ClassicMenuFlow.Page old;
    private String filter;
    private int oldVersion=-1,oldWidth,top,count,height,left,right,selected;
    public ClassicMenuLayout(ClassicMenuFlow ui,Paint paint) { this.ui=ui; this.paint=paint; editor=new ClassicMenuText(paint); }
    public int fieldLeft(int width) { return Math.max(9,(width-380)/2); }
    public int fieldWidth(int width) { return width-fieldLeft(width)*2; }
    public boolean multiline() { return ui.page!=null && ui.page.multiline; }
    public boolean hasField() { return ui.page!=null && !multiline() && (ui.page.searchable || ui.page.submit!=null); }
    public TitleEditorPanel titleEditor() {
        return ui.page!=null && ui.page.titleEditor!=null ? ui.page.titleEditor.panel : null;
    }

    public void draw(int width,int height,int mx,int my) {
        this.height=height;
        if (titleEditor()!=null) {
            ui.page.titleEditor.draw(paint,width,height,mx,my);
            return;
        }
        paint.box(0,0,width,height,0xa0182128);
        if (ui.page==null) { center(ui.status,width/2,height/2,0xffffd979); return; }
        ClassicMenuFlow.Page page=ui.page;
        left=Math.max(8,(width-500)/2); right=width-left;
        int inner=right-left-12;
        if (multiline()) {
            center(paint.trim(page.title,width-18),width/2,7,0xffffffff);
            editor.draw(page,left,25,right,height-44);
            int mid=width/2;
            button(mid-87,height-23,mid-3,ui.t("commandui.button.back"));
            button(mid+3,height-23,mid+87,ui.t("commandui.button.confirm"));
            center(paint.trim(ui.status,width-16),mid,height-35,0xffffdd88);
            return;
        }
        if (page!=old || ui.version!=oldVersion || !page.text.equals(filter) || width!=oldWidth) {
            rows.clear(); labels.clear();
            if (page!=old) selected=0;
            for (ClassicMenuFlow.Entry entry:page.visible()) {
                if (entry.action!=null) { rows.add(entry); labels.add(paint.trim(entry.label,inner)); }
                else for (String line:entry.label.split("\\r?\\n",-1)) {
                    if (line.isEmpty()) { rows.add(entry); labels.add(""); }
                    for (int start=0;start<line.length();) {
                        String segment=paint.trim(line.substring(start),inner);
                        if (segment.isEmpty()) segment=line.substring(start,start+Character.charCount(line.codePointAt(start)));
                        rows.add(entry); labels.add(segment); start+=segment.length();
                    }
                }
            }
            old=page; oldVersion=ui.version; oldWidth=width; filter=page.text;
        }
        top=hasField()?51:29;
        count=Math.max(1,(height-top-42)/STEP);
        page.offset=Math.max(0,Math.min(page.offset,Math.max(0,rows.size()-count)));
        center(paint.trim(page.title,width-18),width/2,7,0xffffffff);
        if (rows.isEmpty() && page.searchable) center(ui.t("commandui.search.empty"),width/2,top+6,0xffbbbbbb);
        String tooltip="";
        for (int i=0;i<count && page.offset+i<rows.size();i++) {
            int index=page.offset+i,y=top+i*STEP;
            ClassicMenuFlow.Entry entry=rows.get(index);
            boolean button=entry.action!=null, hover=mx>=left && mx<right && my>=y && my<y+20;
            if (hover) tooltip=entry.tooltip;
            if (button) {
                paint.box(left,y,right,y+20,hover && entry.enabled?0xff91a2ad:0xff758088);
                paint.box(left+1,y+1,right-1,y+19,!entry.enabled?0xff25292c:hover?0xff50616c:0xff35434b);
            }
            paint.text(labels.get(index),left+6,y+6,!entry.enabled?0xff909090:button?0xffffffff:0xffccd3d7);
            if (rows.get(index)==page.fontRow && page.fontPreview!=null) {
                String sample=ui.t("screen.areahint.config.font.sample");
                float origin=right-8-page.fontPreview.width(sample,paint::width);
                if (origin>left+12+paint.width(labels.get(index))) {
                    page.fontPreview.walk(sample,paint::width,(glyph,missing,x,rgb,n) -> {
                        if (glyph==null) paint.text(missing,Math.round(origin+x),y+6,0xffffffff);
                        else ClassicFontTexture.draw(glyph,origin+x,y+6,1,0xffffffff,true,true);
                    });
                }
            }
        }
        int fy=height-23;
        button(left,fy,left+36,"‹"); button(right-36,fy,right,"›");
        int mid=width/2;
        button(mid-42,fy,mid+42,ui.t("commandui.button.back"));
        if (!ui.status.isEmpty()) center(paint.trim(ui.status,width-16),mid,fy-12,0xffffdd88);
        else if (rows.size()>count) center((page.offset+1)+"–"+Math.min(rows.size(),page.offset+count)+" / "+rows.size(),mid,fy-12,0xffc4c9ce);
        if (!tooltip.isEmpty()) drawTooltip(tooltip,width,mx,my);
    }
    // 经典版各自的原版提示接口不同，沿用菜单字体宽度折行，并限制在窗口内。
    private void drawTooltip(String text,int width,int mx,int my) {
        List<String> lines=new ArrayList<>();
        int widest=0;
        int limit=Math.max(1,(height-16)/11);
        for (String line:text.split("\\r?\\n",limit)) {
            while (!line.isEmpty() && lines.size()<limit) {
                String part=paint.trim(line,Math.min(260,width-20));
                if (part.isEmpty()) break;
                widest=Math.max(widest,paint.width(part));
                lines.add(part);
                line=line.substring(part.length());
            }
        }
        if (lines.isEmpty()) return;
        int x=Math.max(4,Math.min(mx+10,width-widest-12)), h=lines.size()*11+6;
        int y=my+12+h<height ? my+12 : Math.max(4,my-h-8);
        paint.box(x,y,x+widest+8,y+h,0xf0100010);
        for (int i=0;i<lines.size();i++) paint.text(lines.get(i),x+4,y+4+i*11,0xffffffff);
    }
    private void button(int x,int y,int end,String label) {
        paint.box(x,y,end,y+18,0xff44515c);
        center(label,(x+end)/2,y+5,0xffeeeeee);
    }
    private void center(String label,int x,int y,int color) { paint.text(label,x-paint.width(label)/2,y,color); }
    public void scroll(int amount) {
        if (titleEditor()!=null) return;
        if (multiline()) { editor.scroll(amount); return; }
        if (ui.page!=null) ui.page.offset=Math.max(0,Math.min(Math.max(0,rows.size()-count),ui.page.offset+amount));
    }
    public boolean click(int x,int y) { return click(x,y,0); }
    public boolean click(int x,int y,int button) { return click(x,y,button,false); }
    public boolean click(int x,int y,int button,boolean additive) {
        return click(x,y,button,additive,false,false);
    }
    public boolean click(int x,int y,int button,boolean ctrl,boolean shift,boolean alt) {
        if (titleEditor()!=null) {
            ui.page.titleEditor.press(x,y,button,ctrl,shift,alt);
            return true;
        }
        if (button!=0) return false;
        if (multiline()) {
            int mid=(right+left)/2;
            if (y>=height-23 && y<height-5) {
                if (x>=mid-87 && x<mid-3) ui.back();
                else if (x>=mid+3 && x<mid+87) ui.page.submit.accept(ui.page.text);
                return true;
            }
            return editor.hit(x,y,false);
        }
        if (ui.page==null || old!=ui.page || oldVersion!=ui.version) return false;
        if (y>=height-23 && y<height-5) {
            int center=(right+left)/2;
            if (x>=left && x<left+36) scroll(-count);
            else if (x>=right-36 && x<right) scroll(count);
            else if (x>=center-42 && x<center+42) ui.back();
            else return false;
            return true;
        }
        int i=(y-top)/STEP;
        if (x<left || x>=right || y<top || (y-top)%STEP>=20 || i>=count) return false;
        int index=ui.page.offset+i;
        if (index>=rows.size()) return false;
        selected=index;
        Runnable action=rows.get(index).action;
        if (action!=null && rows.get(index).enabled) action.run();
        return true;
    }
    public void arrow(int direction) {
        if (ui.page==null || rows.isEmpty()) return;
        int index=Math.max(ui.page.offset,Math.min(ui.page.offset+count-1,selected));
        do { index+=direction; } while(index>=0 && index<rows.size() && rows.get(index).action==null);
        if (index<0 || index>=rows.size()) return;
        selected=index;
        if (index<ui.page.offset) ui.page.offset=index;
        if (index>=ui.page.offset+count) ui.page.offset=index-count+1;
    }
    public void enter() {
        if (ui.page==null) return;
        if (ui.page.submit!=null) { ui.page.submit.accept(ui.page.text); return; }
        if (old==ui.page && oldVersion==ui.version && selected>=0 && selected<rows.size()
                && rows.get(selected).enabled && rows.get(selected).action!=null)
            rows.get(selected).action.run();
    }
}
