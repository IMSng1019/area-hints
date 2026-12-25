package areahint.titleeditor;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** 只读交错 16 位 PCM。素材库、波形和各播放实例共用采样，不长期占用文件或原生解码器。 */
final class TitleSamplesPcm {
    final int rate, channels, frames;
    final long duration;
    private final short[] samples;
    final Waveform waveform;

    private TitleSamplesPcm(int rate, int channels, short[] samples) {
        this.rate = rate;
        this.channels = channels;
        this.samples = samples;
        frames = samples.length / channels;
        duration = (frames * 1000L + rate - 1) / rate;
        waveform = new Waveform(this);
    }

    int bytes() { return samples.length * 2; }

    // 波形独立于 PCM 缓存。时间轴并排显示多份大文件时，淘汰采样不会使绘制端逐帧重解码。
    static final class Waveform {
        private static final int BLOCK = 32;
        private final char[] peaks, blocks;
        final int decodedBytes;

        Waveform(TitleSamplesPcm data) {
            decodedBytes = data.bytes();
            peaks = new char[(int) data.duration];
            blocks = new char[(peaks.length + BLOCK - 1) / BLOCK];
            for (int ms = 0; ms < peaks.length; ms++) {
                int start = (int) (ms * (long) data.rate / 1000);
                int end = Math.min(data.frames, (int) (((ms + 1L) * data.rate + 999) / 1000));
                int max = 0;
                for (int i = start * data.channels; i < end * data.channels; i++) {
                    max = Math.max(max, Math.abs((int) data.samples[i]));
                }
                peaks[ms] = (char) max;
                blocks[ms / BLOCK] = (char) Math.max(blocks[ms / BLOCK], max);
            }
        }

        long duration() { return peaks.length; }

        // 切点处精确到毫秒，完整的中间区段用粗略分块加速缩小时的绘制。
        float peak(long from, long to) {
            if (from >= peaks.length || to <= 0 || from >= to) return 0;
            int a = (int) Math.max(0, from), b = (int) Math.min(peaks.length, to), max = 0;
            while (a < b && a % BLOCK != 0) max = Math.max(max, peaks[a++]);
            for (; a + BLOCK <= b; a += BLOCK) max = Math.max(max, blocks[a / BLOCK]);
            while (a < b) max = Math.max(max, peaks[a++]);
            return max / 32768f;
        }
    }

    // 重采样时保留不足一帧的余量；单声道左右同值。
    float sample(double frame, int channel) {
        if (frame < 0 || frame >= frames) return 0;
        int i = (int) frame;
        int pos = i * channels + (channels == 1 ? 0 : channel);
        float a = samples[pos], b = i + 1 < frames ? samples[pos + channels] : a;
        return a + (float) (frame - i) * (b - a);
    }

    private static boolean valid(int rate, int channels) {
        return rate >= 8000 && rate <= 96000 && (channels == 1 || channels == 2);
    }

    // WAV 仅接收明确的整数 PCM，先核验容器与块边界，再按实际数据长度分配采样。
    static TitleSamplesPcm wave(byte[] bytes) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 44 || in.getInt() != 0x46464952 || in.getInt() != bytes.length - 8
                || in.getInt() != 0x45564157) throw new IOException("WAV 文件头无效");
        int rate = 0, channels = 0, width = 0, start = 0, size = 0;
        while (in.hasRemaining()) {
            if (in.remaining() < 8) throw new IOException("WAV 块头截断");
            int kind = in.getInt(), length = in.getInt(), pos = in.position();
            if (length < 0 || length > in.remaining()) throw new IOException("WAV 块长度无效");
            if (kind == 0x20746d66) {
                if (rate != 0 || length < 16 || in.getShort() != 1) throw new IOException("仅支持 PCM WAV");
                channels = in.getShort();
                rate = in.getInt();
                int perSecond = in.getInt(), align = in.getShort(), bits = in.getShort();
                width = bits / 8;
                if (!valid(rate, channels) || bits % 8 != 0 || width < 1 || width > 4
                        || align != width * channels || perSecond != align * rate) throw new IOException("无效的采样格式");
            } else if (kind == 0x61746164) {
                if (start != 0) throw new IOException("重复的采样块");
                start = pos;
                size = length;
            }
            // RIFF 块按偶数字节对齐，部分写入器在文件末尾省略填充字节。
            in.position(Math.min(bytes.length, pos + length + (length & 1)));
        }
        if (rate == 0 || size == 0 || size % (channels * width) != 0 || size / (channels * width) > rate * 60) {
            throw new IOException("采样为空、截断或超过一分钟");
        }
        short[] data = new short[size / width];
        for (int i = 0; i < data.length; i++, start += width) {
            data[i] = width == 1 ? (short) (((bytes[start] & 255) - 128) << 8) : in.getShort(start + width - 2);
        }
        return new TitleSamplesPcm(rate, channels, data);
    }

    // 只解码当前游戏资源管理器提供的声音；没有 LWJGL 3 时回退至早期 Forge 已有的 JOrbis。
    static TitleSamplesPcm game(byte[] bytes) throws ReflectiveOperationException {
        if (bytes == null || bytes.length < 4 || bytes[0] != 'O' || bytes[1] != 'g' || bytes[2] != 'g' || bytes[3] != 'S') {
            return null;
        }
        try {
            return stb(bytes);
        } catch (ClassNotFoundException | NoSuchMethodException | LinkageError unavailable) {
            return jorbis(bytes);
        }
    }

    private static TitleSamplesPcm stb(byte[] bytes) throws ReflectiveOperationException {
        Class<?> api = Class.forName("org.lwjgl.stb.STBVorbis");
        Class<?> infoType = Class.forName("org.lwjgl.stb.STBVorbisInfo");
        Class<?> alloc = Class.forName("org.lwjgl.stb.STBVorbisAlloc");
        Method close = api.getMethod("stb_vorbis_close", long.class);
        ByteBuffer source = ByteBuffer.allocateDirect(bytes.length);
        source.put(bytes).flip();
        // STB 持有原生地址直到 close，Java 8 上用同步块让输入缓冲区在整个解码期间保持可达。
        synchronized (source) {
            long file = (long) api.getMethod("stb_vorbis_open_memory", ByteBuffer.class, int[].class, alloc)
                    .invoke(null, source, new int[1], null);
            if (file == 0) return null;
            try {
                Object info = infoType.getMethod("create").invoke(null);
                api.getMethod("stb_vorbis_get_info", long.class, infoType).invoke(null, file, info);
                int rate = (int) infoType.getMethod("sample_rate").invoke(info);
                int channels = (int) infoType.getMethod("channels").invoke(info);
                int length = (int) api.getMethod("stb_vorbis_stream_length_in_samples", long.class).invoke(null, file);
                if (!valid(rate, channels) || length <= 0 || length > rate * 60) return null;
                short[] data = new short[length * channels];
                int frames = (int) api.getMethod("stb_vorbis_get_samples_short_interleaved", long.class, int.class, short[].class)
                        .invoke(null, file, channels, data);
                if (frames <= 0 || frames > length) return null;
                return new TitleSamplesPcm(rate, channels, frames == length ? data : Arrays.copyOf(data, frames * channels));
            } finally {
                close.invoke(null, file);
            }
        }
    }

    private static TitleSamplesPcm jorbis(byte[] bytes) throws ReflectiveOperationException {
        Class<?> api = Class.forName("com.jcraft.jorbis.VorbisFile");
        // 0.0.17 的小端 read 会忽略各通道的首帧偏移，直接按解码器给出的偏移读取。
        Field state = api.getDeclaredField("vd");
        state.setAccessible(true);
        Method next = api.getDeclaredMethod("process_packet", int.class);
        next.setAccessible(true);
        Method output = state.getType().getMethod("synthesis_pcmout", float[][][].class, int[].class);
        Method consume = state.getType().getMethod("synthesis_read", int.class);
        Object file = api.getConstructor(InputStream.class, byte[].class, int.class)
                .newInstance(new ByteArrayInputStream(bytes), null, 0);
        try {
            Object info = api.getMethod("getInfo", int.class).invoke(file, -1);
            int channels = info.getClass().getField("channels").getInt(info);
            int rate = info.getClass().getField("rate").getInt(info);
            if (!valid(rate, channels)) return null;
            int max = rate * channels * 60, used = 0;
            short[] data = new short[8192];
            int[] offset = new int[channels];
            float[][][] pcm = new float[1][][];
            Object decoder = state.get(file);
            while ((int) next.invoke(file, 1) == 1) {
                int frames = (int) output.invoke(decoder, pcm, offset);
                if (frames <= 0) continue;
                int size = used + frames * channels;
                if (size > max) return null;
                if (size > data.length) data = Arrays.copyOf(data, Math.min(max, Math.max(size, data.length * 2)));
                for (int i = 0; i < frames; i++) {
                    for (int c = 0; c < channels; c++) {
                        int value = Math.round(32768f * pcm[0][c][offset[c] + i]);
                        data[used++] = (short) Math.max(-32768, Math.min(32767, value));
                    }
                }
                consume.invoke(decoder, frames);
            }
            // 流式解码的尾帧含填充，对齐末页记录的真实长度。
            ByteBuffer ogg = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = bytes.length - 27; i >= Math.max(0, bytes.length - 65536); i--) {
                if (ogg.getInt(i) != 0x5367674f || (bytes[i + 5] & 4) == 0) continue;
                long actual = ogg.getLong(i + 6);
                if (actual > 0 && actual < used / channels) used = (int) actual * channels;
                break;
            }
            return used == 0 ? null : new TitleSamplesPcm(rate, channels, Arrays.copyOf(data, used));
        } finally {
            api.getMethod("close").invoke(file);
        }
    }
}
