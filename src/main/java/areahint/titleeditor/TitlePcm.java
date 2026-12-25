package areahint.titleeditor;

import areahint.titleeditor.TitleAudio.Clip;
import areahint.titleeditor.TitleProject.Style;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.locks.LockSupport;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

/** 客户端每帧提交一次播放快照。所有游戏采样和本地音频在同一条输出线上按播放头混音。 */
public final class TitlePcm implements AutoCloseable {
    private static final int BYTE_LIMIT = 128 * 1024 * 1024;
    private static final int RATE = 48000, BLOCK_MS = 5, BLOCK = RATE * BLOCK_MS / 1000;
    private static final AudioFormat OUTPUT = new AudioFormat(RATE, 16, 2, true, false);
    private static volatile long retryAt;
    private static boolean prepared;
    private final TitleMedia media;
    private Map<Object, Voice> active = new IdentityHashMap<>(), pending = new IdentityHashMap<>();
    private final Map<String, TitleSamplesPcm> sources = new HashMap<>();
    private long now;
    private int bytes;
    private boolean seek;
    private Worker worker;

    public TitlePcm(TitleMedia media) { this.media = media; }

    // 首次查看音频素材或装载含音轨的工程时异步枚举设备；此时不开启或占用输出线。
    public static synchronized void warmUp() {
        if (prepared) return;
        prepared = true;
        Thread probe = new Thread(TitlePcm::outputAvailable, "Areas Hint audio devices");
        probe.setDaemon(true);
        probe.start();
    }

    public static boolean outputAvailable() {
        if (retryAt != 0 && System.nanoTime() < retryAt) return false;
        try {
            return AudioSystem.isLineSupported(new DataLine.Info(SourceDataLine.class, OUTPUT));
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    public void begin() {
        now = System.nanoTime();
        bytes = 0;
        sources.clear();
        pending.clear();
        seek = false;
    }

    // 每条片段用独立实例标识，允许同一素材在同一帧出现在多条轨道或多个并行域名上。
    public boolean play(Object token, Style style, Clip clip, long elapsedMs, float gain, float speed) {
        if (speed <= 0 || gain <= 0 || clip.muted) return true;
        if (retryAt != 0 && now < retryAt) return false;
        Voice old = active.get(token);
        boolean unchanged = old != null && old.clip.sameAs(clip) && old.style.startMs == style.startMs
                && old.style.timing.sameAs(style.timing);
        TitleSamplesPcm data = sources.get(clip.id);
        // 已知超预算的采样等容量恢复后再读。同帧重复引用复用已提交数据，不受素材缓存淘汰影响。
        if (data == null) {
            if (!unchanged && media.knownBytes(clip.id) > BYTE_LIMIT - bytes) return true;
            data = unchanged ? old.data : media.samples(clip.id);
            if (data == null) return false;
            if (data.bytes() > BYTE_LIMIT - bytes) return true;
            bytes += data.bytes();
            sources.put(clip.id, data);
        }
        unchanged = unchanged && old.data == data;
        boolean running = unchanged && speed == old.speed && elapsedMs >= old.elapsed
                && Math.abs(old.position(now) - elapsedMs) < 20 * speed;
        if (old != null && !running) seek = true;
        Voice next = running && gain == old.gain ? old : new Voice(data, style, clip, gain, speed,
                running ? old.elapsed : elapsedMs, running ? old.origin : now, unchanged ? old : null);
        pending.put(token, next);
        return true;
    }

    public void end() {
        if (pending.isEmpty()) {
            close();
            return;
        }
        // 工程或播放项整体替换时清空旧缓冲区；正常分割可由预排片段连续衔接。
        if (!active.isEmpty() && !seek) {
            seek = true;
            for (Object token : pending.keySet()) {
                if (active.containsKey(token)) { seek = false; break; }
            }
        }
        Map<Object, Voice> previous = active;
        active = pending;
        pending = previous;
        pending.clear();
        if (worker == null || !worker.isAlive()) {
            worker = new Worker();
            worker.voices = active.values().toArray(new Voice[0]);
            worker.start();
        } else {
            worker.voices = active.values().toArray(new Voice[0]);
            if (seek) worker.resync++;
        }
    }

    @Override public void close() {
        active.clear();
        pending.clear();
        sources.clear();
        if (worker == null) return;
        worker.cancel = true;
        worker.interrupt();
        worker = null;
    }

    // 工作线程不接触可变的草稿与图层，只有剪辑参数改变时才复制关键帧。
    private static final class Voice {
        final TitleSamplesPcm data;
        final Style style;
        final Clip clip;
        final float gain, speed;
        final long elapsed, origin;

        Voice(TitleSamplesPcm data, Style style, Clip clip, float gain, float speed, long elapsed, long origin, Voice reuse) {
            this.data = data;
            this.style = reuse == null ? new Style() : reuse.style;
            if (reuse == null) {
                this.style.timing = style.timing;
                this.style.startMs = style.startMs;
            }
            this.clip = reuse == null ? clip.copy() : reuse.clip;
            this.gain = gain;
            this.speed = speed;
            this.elapsed = elapsed;
            this.origin = origin;
        }

        double position(long ns) { return elapsed + (ns - origin) / 1_000_000.0 * speed; }
    }

    // 以源时间定位重叠窗，音高和速率可以分开编辑，不随帧率或前一次播放位置累积误差。
    static void mix(TitleSamplesPcm data, Style style, Clip clip, double ms, float gain, float speed, float[] stereo) {
        double rate = clip.speed(style);
        double scale = data.rate / 1000.0;
        long start = clip.time.start(style), end = clip.time.end(style), last = Long.MIN_VALUE;
        double from = clip.time.headMs * rate, to = from + (end - start) * rate;
        double first = Math.ceil(from * scale - 1e-7), finalFrame = Math.ceil(to * scale - 1e-7) - 1;
        if (first > finalFrame) return;
        float volume = 0;
        for (int i = 0; i < stereo.length; i += 2) {
            double time = ms + i * (500.0 * speed / RATE);
            if (time >= end) break;
            if (time < start) continue;
            long at = (long) time;
            if (last != at) {
                last = at;
                volume = gain * clip.gain(style, at);
            }
            if (volume <= 0) continue;
            double local = time - start + clip.time.headMs;
            double source = local * rate, a = source, b = source;
            float blend = 0;
            if (Math.abs(clip.pitch - rate) > .00001) {
                double step = 24, phase = local % step;
                a += phase * (clip.pitch - rate);
                b += (phase - step) * (clip.pitch - rate);
                // 修剪边缘不读取被裁掉的素材；极短片段用原位置补齐。
                if (a < from || a >= to) a = b;
                if (b < from || b >= to) b = a;
                if (a < from || a >= to) a = b = source;
                float t = (float) (phase / step);
                blend = t * t * (3 - 2 * t);
            }
            // 线性插值也不能穿过切点读取相邻片段的第一个采样。
            a = Math.max(first, Math.min(finalFrame, a * scale));
            b = Math.max(first, Math.min(finalFrame, b * scale));
            for (int channel = 0; channel < 2; channel++) {
                float value = data.sample(a, channel);
                if (blend != 0) value += (data.sample(b, channel) - value) * blend;
                stereo[i + channel] += value * volume;
            }
        }
    }

    private static final class Worker extends Thread {
        volatile Voice[] voices;
        volatile boolean cancel;
        volatile int resync;

        Worker() {
            super("Areas Hint PCM");
            setDaemon(true);
        }

        @Override public void run() {
            try (SourceDataLine line = AudioSystem.getSourceDataLine(OUTPUT)) {
                line.open(OUTPUT, BLOCK * 4 * 4);
                if (cancel) return;
                line.start();
                retryAt = 0;
                pump(line);
                line.stop();
                line.flush();
            } catch (LineUnavailableException | RuntimeException | LinkageError unavailable) {
                // 没有系统输出设备时短暂退避，避免每帧重复打开失败的线路。
                if (!cancel) retryAt = System.nanoTime() + 2_000_000_000L;
            }
        }

        private void pump(SourceDataLine line) {
            float[] stereo = new float[BLOCK * 2];
            byte[] pcm = new byte[BLOCK * 4];
            long cursor = 0, idleSince = 0, lastWrite = System.nanoTime();
            int generation = resync;
            while (!cancel) {
                if (generation != resync) {
                    generation = resync;
                    line.flush();
                    cursor = idleSince = 0;
                    lastWrite = System.nanoTime();
                }
                // 部分设备播放队尾时会短暂将可写空间报告为零，仍须及时退出。
                if (idleSince != 0 && System.nanoTime() - idleSince >= 50_000_000L) return;
                int room = line.available(), queued = Math.max(0, line.getBufferSize() - room);
                // 设备可能忽略请求的缓冲区大小，主动将待播量控制在 20 毫秒内。
                if (room < pcm.length || queued > pcm.length * 3) {
                    if (System.nanoTime() - lastWrite > 250_000_000L) return;
                    LockSupport.parkNanos(1_000_000);
                    continue;
                }
                long outputTime = System.nanoTime() + queued * 1_000_000_000L / (RATE * 4);
                if (cursor == 0 || Math.abs(outputTime - cursor) > 15_000_000L) cursor = outputTime;
                Arrays.fill(stereo, 0);
                boolean playing = false;
                for (Voice voice : voices) {
                    double ms = voice.position(cursor);
                    if (ms >= voice.clip.time.end(voice.style)) continue;
                    playing = true;
                    mix(voice.data, voice.style, voice.clip, ms, voice.gain, voice.speed, stereo);
                }
                if (!playing) {
                    // 末尾交给系统自然播放，设备报告的队列长度可能不会精确归零。
                    if (idleSince == 0) idleSince = System.nanoTime();
                    if (queued == 0) return;
                    LockSupport.parkNanos(1_000_000);
                    continue;
                }
                idleSince = 0;
                for (int i = 0; i < stereo.length; i++) {
                    int value = Math.max(-32768, Math.min(32767, Math.round(stereo[i])));
                    pcm[i * 2] = (byte) value;
                    pcm[i * 2 + 1] = (byte) (value >> 8);
                }
                if (!cancel && generation == resync) {
                    int written = line.write(pcm, 0, pcm.length);
                    if (written <= 0) return;
                    lastWrite = System.nanoTime();
                    cursor += written * 1_000_000_000L / (RATE * 4);
                }
            }
        }
    }
}
