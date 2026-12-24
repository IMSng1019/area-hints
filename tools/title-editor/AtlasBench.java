package areahint.font;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.util.*;

public class AtlasBench {
    static final com.sun.management.ThreadMXBean ALLOC = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    static final long THREAD = Thread.currentThread().getId();
    static final TitleFont FONT = new TitleFont(new Font(Font.DIALOG,Font.PLAIN,1));
    static final BufferedImage[] ORIGINALS = new BufferedImage[6];
    static final String[] TEXT = "ABCDEFGHIJKLMNOPQRSTUVWX".split("");
    static final BufferedImage TILE = new BufferedImage(32,16,BufferedImage.TYPE_INT_ARGB);
    static {
        for (int i=0;i<6;i++) ORIGINALS[i] = new BufferedImage(512,512,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<16;y++) for (int x=0;x<32;x++) TILE.setRGB(x,y,0xff000000 | ((x*7)<<16) | y*13);
    }
    final TitleSprites sprites = new TitleSprites(path -> null);
    final TitleFont.Page[] pages = new TitleFont.Page[TitleFont.SLOTS];
    static volatile int visible;
    int fallback;
    int revisions() {
        int count=0;
        for (TitleFont.Page page: pages) if(page!=null) count+=page.revision();
        return count;
    }
    void sample(int frame,int copies,boolean moving) {
        sprites.begin(ORIGINALS.length);
        for(BufferedImage image: ORIGINALS) {
            var g=sprites.image(image,1f);
            if(g == null) throw new AssertionError("missing full image");
            pages[g.page.slot]=g.page;
        }
        int count=0;
        for(int copy=0;copy<copies;copy++) for(int k=0;k<TEXT.length;k++) {
            var g=sprites.clip(TILE,FONT,TEXT[k],k*20-(moving ? frame : 0),0);
            if (g==null) {fallback++; continue;}
            pages[g.page.slot]=g.page;
            count += g.width;
        }
        visible=count;
    }
    void run(int copies, boolean moving) {
        int warm=500, samples=500;
        for(int i=0;i<warm;i++) sample(i,copies,moving);
        fallback=0;
        long[] ns=new long[samples];
        int before=revisions();
        long alloc=ALLOC.getThreadAllocatedBytes(THREAD);
        for(int i=0;i<samples;i++) {
            long at=System.nanoTime();
            sample(i+warm,copies,moving);
            ns[i]=System.nanoTime()-at;
        }
        long bytes=ALLOC.getThreadAllocatedBytes(THREAD)-alloc;
        Arrays.sort(ns);
        System.out.printf(Locale.ROOT,"instances=%d moving=%s warm=%d samples=%d p50Ms=%.5f p95Ms=%.5f allocBytesPerFrame=%.1f rewriteRectsPerFrame=%.1f fallbackCellsPerFrame=%.1f atlasPages=%d%n",copies*TEXT.length,moving,warm,samples,ns[samples/2]/1e6,ns[samples*95/100]/1e6,bytes/(double)samples,(revisions()-before)/(double)samples,fallback/(double)samples,Arrays.stream(pages).filter(Objects::nonNull).count());
    }
    public static void main(String[] args) {
        System.out.printf("java=%s font=%s%n", System.getProperty("java.version"),FONT.name());
        new AtlasBench().run(8,true);
        new AtlasBench().run(8,false);
        new AtlasBench().run(128,true);
        new AtlasBench().run(128,false);
    }
}