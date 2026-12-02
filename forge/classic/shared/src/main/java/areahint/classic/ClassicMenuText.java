package areahint.classic;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 旧版控件只支持单行；长文本编辑器按实际字宽折行，保留换行、选区和 Unicode 码点。 */
public final class ClassicMenuText {
    private final ClassicMenuLayout.Paint paint;
    private final List<Integer> starts=new ArrayList<>(), ends=new ArrayList<>();
    private ClassicMenuFlow.Page page;
    private int anchor, cursor, first, lines, x, y, right, bottom, lastWidth;
    private String previous;
    private boolean follow;

    ClassicMenuText(ClassicMenuLayout.Paint paint) { this.paint=paint; }
    void draw(ClassicMenuFlow.Page page,int x,int y,int right,int bottom) {
        if (page!=this.page) {
            this.page=page; first=0; cursor=anchor=0; previous=null; follow=true;
        }
        this.x=x; this.y=y; this.right=right; this.bottom=bottom;
        int width=Math.max(8,right-x-12);
        if (!page.text.equals(previous) || lastWidth!=width) {
            starts.clear(); ends.clear();
            String text=page.text;
            int start=0;
            while (start<=text.length()) {
                int newline=text.indexOf('\n',start);
                int end=newline<0?text.length():newline;
                if (end==start) { starts.add(start); ends.add(end); }
                for (int i=start;i<end;) {
                    String part=paint.trim(text.substring(i,end),width);
                    int size=part.isEmpty()?Character.charCount(text.codePointAt(i)):part.length();
                    starts.add(i); i+=size; ends.add(i);
                }
                if (newline<0) break;
                start=end+1;
            }
            previous=text; lastWidth=width;
        }
        lines=Math.max(1,(bottom-y-8)/12);
        int line=lineAt(cursor);
        if (follow) { first=Math.max(line-lines+1,Math.min(first,line)); follow=false; }
        scroll(0);
        paint.box(x,y,right,bottom,0xff9a9388);
        paint.box(x+1,y+1,right-1,bottom-1,0xff282929);
        int from=Math.min(anchor,cursor), to=Math.max(anchor,cursor);
        for (int i=first;i<starts.size() && i<first+lines;i++) {
            int s=starts.get(i),e=ends.get(i),yy=y+5+(i-first)*12;
            if (to>s && from<e) {
                int a=x+5+paint.width(page.text.substring(s,Math.max(s,from)));
                int b=x+5+paint.width(page.text.substring(s,Math.min(e,to)));
                paint.box(a,yy-1,b,yy+10,0xff415b89);
            }
            paint.text(page.text.substring(s,e),x+5,yy,0xffeeeeee);
            if (line==i && (System.currentTimeMillis()/500L)%2L==0) {
                int cx=x+5+paint.width(page.text.substring(s,Math.min(cursor,e)));
                paint.box(cx,yy-1,cx+1,yy+9,0xffffffff);
            }
        }
    }
    void scroll(int amount) { first=Math.max(0,Math.min(Math.max(0,starts.size()-lines),first+amount)); }
    boolean hit(int mx,int my,boolean extend) {
        if (page==null || mx<x || mx>=right || my<y || my>=bottom || starts.isEmpty()) return false;
        int line=Math.min(starts.size()-1,first+Math.max(0,(my-y-5)/12));
        int i=starts.get(line);
        String row=page.text.substring(i,ends.get(line));
        move(i+paint.trim(row,Math.max(0,mx-x-5)).length(),extend);
        return true;
    }
    public void insert(String text) {
        if (page==null || text==null || text.isEmpty()) return;
        text=text.replace("\r\n","\n").replace('\r','\n').replaceAll("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f\\x7f]","");
        replace(text);
    }
    private void replace(String value) {
        int start=Math.min(cursor,anchor), end=Math.max(cursor,anchor);
        int length=Math.min(value.length(),page.limit-(page.text.length()-(end-start)));
        if (length<0) return;
        if (length<value.length() && length>0 && Character.isHighSurrogate(value.charAt(length-1))) length--;
        page.text=page.text.substring(0,start)+value.substring(0,length)+page.text.substring(end);
        move(start+length,false);
    }
    private int lineAt(int pos) {
        int idx=Collections.binarySearch(starts,pos);
        return idx>=0 ? idx : Math.max(0,-idx-2);
    }
    private void move(int pos,boolean extend) {
        cursor=Math.max(0,Math.min(page.text.length(),pos));
        if (!extend) anchor=cursor;
        follow=true;
    }
    /** 键码统一使用 GLFW 数值；LWJGL2 适配层复用绑定键转换表。 */
    public boolean key(int key,boolean ctrl,boolean shift,Supplier<String> paste,Consumer<String> copy) {
        if (page==null) return false;
        if (ctrl && key==65) { anchor=0; move(page.text.length(),true); return true; }
        if (ctrl && (key==67 || key==88)) {
            if (anchor!=cursor) {
                copy.accept(page.text.substring(Math.min(anchor,cursor),Math.max(anchor,cursor)));
                if (key==88) replace("");
            }
            return true;
        }
        if (ctrl && key==86) { insert(paste.get()); return true; }
        if (key==257 || key==335) { if (ctrl) page.submit.accept(page.text); else insert("\n"); return true; }
        if (key==259 || key==261 || key==263 || key==262) {
            boolean left=key==259 || key==263;
            if (key==259 || key==261) {
                if (cursor==anchor) anchor=adjacent(left);
                replace("");
            } else if (!shift && cursor!=anchor) move(left ? Math.min(cursor,anchor) : Math.max(cursor,anchor),false);
            else move(adjacent(left),shift);
            return true;
        }
        if ((key==265 || key==264 || key==268 || key==269) && previous!=null && previous.equals(page.text)) {
            int row=lineAt(cursor), col=cursor-starts.get(row);
            if (key==268) move(ctrl?0:starts.get(row),shift);
            else if (key==269) move(ctrl?page.text.length():ends.get(row),shift);
            else {
                row=Math.max(0,Math.min(starts.size()-1,row+(key==265?-1:1)));
                int pos=Math.min(ends.get(row),starts.get(row)+col);
                if (pos>0 && pos<page.text.length() && Character.isLowSurrogate(page.text.charAt(pos))) pos--;
                move(pos,shift);
            }
            return true;
        }
        return false;
    }
    private int adjacent(boolean left) {
        return left ? (cursor>0?page.text.offsetByCodePoints(cursor,-1):0)
                : (cursor<page.text.length()?page.text.offsetByCodePoints(cursor,1):cursor);
    }
}
