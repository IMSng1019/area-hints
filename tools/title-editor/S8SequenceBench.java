package areahint.titleeditor;

import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.*;
import java.util.function.IntConsumer;
import java.lang.reflect.Field;

import areahint.titleeditor.TitleProject.*;

// 确认共享逻辑的性能与申请量，不测显卡、字体光栅化、扬声器或帧率。
public final class S8SequenceBench {
  static final com.sun.management.ThreadMXBean ALLOC =
      (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
  static final long MAIN = Thread.currentThread().getId();
  static final TitleContext CONTEXT = TitleContext.create("w", "世界", "#FFAA22", "simple",
      new TitleContext.Node("沿海小径",1,null,null,"#FFFFCC",null,null), id->null);
  static volatile int result;
  static long allocated() { return ALLOC.getThreadAllocatedBytes(MAIN); }
  static void run(String label, int warm, int count, IntConsumer sample) {
    for(int i=0;i<warm;i++) sample.accept(i);
    long[] ns = new long[count];
    long start = allocated();
    for(int i=0;i<count;i++){
      long t=System.nanoTime();
      sample.accept(i);
      ns[i]=System.nanoTime()-t;
    }
    long bytes=allocated()-start;
    Arrays.sort(ns);
    System.out.printf(Locale.ROOT,"%s warm=%d samples=%d p50Us=%.3f p95Us=%.3f allocBytesPerOp=%.1f%n",
        label,warm,count,ns[count/2]/1000.,ns[count*95/100]/1000.,bytes/(double)count);
  }
  static void chain() {
    Style style=new Style();
    style.layers.clear();
    for(int i=0;i<128;i++) {
      Layer layer=new Layer(Source.CURRENT);
      if(i>0) {
        layer.format.anchor=TitleFormat.Anchor.LAYER;
        layer.format.relative=style.layers.get(i-1);
      }
      style.layers.add(layer);
    }
    run("previewChain128",1000,3000,i->{
      var f=TitleSequence.preview(style, CONTEXT, 500+(i%2000)).get(0);
      if(f.rows.size()!=128) throw new AssertionError(f.rows.size());
      result += f.rows.get(127).poses.size();
    });
  }
  static void audio() {
    TitleProject p=new TitleProject(TitleTiming.DEFAULT);
    p.mode=Mode.PARALLEL;
    p.limit=12;
    var style=p.styles.get(0);
    for(int t=0;t<32;t++) {
      var track=new TitleAudio.Track();
      style.audio.add(track);
      for(int c=0;c<128;c++) track.clips.add(new TitleAudio.Clip("test:silent", 60000));
    }
    int[] count={0,0};
    TitleSound session=new TitleSound(Path.of("."), (name,path)->null,(id,volume,pitch)->{
      count[0]++;
      return ()->count[1]++;
    });
    TitleSequence sequence=new TitleSequence();
    for(int j=0;j<12;j++) sequence.trigger(p,CONTEXT,Visit.FIRST,j);
    session.update(sequence,12,1);
    run("silentDispatch12x32x128",500,1500,i->session.update(sequence,13+i,1));
    if(count[0]!=64) throw new AssertionError("native-event callbacks " + count[0]);
    session.clear();
    if(count[1]!=64) throw new AssertionError("native-event stops " + count[1]);
    System.out.println("silentDispatchCallbacks="+count[0]+" stops="+count[1]);
  }
  static void frames() throws Exception {
    var media=new TitleMedia(Path.of("."),null);
    var art=new TitleArtwork(512,512);
    art.frames=24;
    art.frameMs=100;
    art.layers.add(new TitleArtwork.Plane());
    var special=new TitleArtwork.Plane();
    special.frame=1;
    art.layers.add(special);
    Field fp=TitleMedia.class.getDeclaredField("framePixels");
    fp.setAccessible(true);
    run("cold24x512",2,10,i->{
      media.clear();
      for(int j=0;j<24;j++) {
        BufferedImage image=art.frame(j*100L,media);
        result+=image.getWidth();
      }
    });
    System.out.println("cachedCompositeBytes="+fp.getLong(media)*4L);
    run("warm24x512",1000,3000,i->{
      for(int j=0;j<24;j++) result+=art.frame(j*100L,media).getWidth();
    });
    media.clear();
    System.out.println("clearedCompositeBytes="+fp.getLong(media)*4L);
  }
  public static void main(String[] args) throws Exception {
    System.out.println("revision="+args[0]+" java="+System.getProperty("java.version")+" jvm="+
        ManagementFactory.getRuntimeMXBean().getInputArguments());
    chain(); audio(); frames();
    System.out.println("checksum="+result);
  }
}