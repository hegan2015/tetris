package audio;

import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

/**
 * 把磁盘上的音频文件解码成可直接送声卡的 PCM 样本。
 *
 * <p>音频格式是 MP3。JDK 自带的 {@code javax.sound} 只认 WAV/AU/AIF，
 * 因此运行期必须有 {@code mp3spi} + {@code jlayer} + {@code tritonus-share}
 * 三个 jar 在 classpath 上（见 {@code run.sh}）。缺了也不会崩：
 * {@link #decode} 捕获所有异常并返回空数组，游戏静音继续。
 *
 * <p>本类<b>不打开任何音频设备</b>，只做"文件 → short[]"，
 * 所以可以无头单测（文件是否存在、样本数、峰值、裁剪边界）。
 */
public final class AudioLoader {

    /** 设备与素材统一的采样率。 */
    public static final int SAMPLE_RATE = 44100;

    /** 素材根目录名，相对 {@code tetris.home}。 */
    private static final String SFX_DIR = "assets/audio/sfx";
    private static final String BGM_DIR = "assets/audio";

    /** 淡出时长：裁剪点前的最后一段，避免突然截断产生爆音。 */
    private static final int FADE_MILLIS = 25;

    private static final Map<Sfx, short[]> CACHE = new EnumMap<>(Sfx.class);

    /** 只读的探测结果，供自测与设置面板显示"素材是否可用"。 */
    private static volatile Boolean sfxAvailable;

    private AudioLoader() {}

    /** 项目根目录：优先系统属性 {@code tetris.home}，否则当前目录。 */
    public static File home() {
        String h = System.getProperty("tetris.home");
        return new File(h == null || h.isBlank() ? "." : h);
    }

    /** 音效素材目录。 */
    public static File sfxDir() {
        return new File(home(), SFX_DIR);
    }

    /** 背景音乐目录。 */
    public static File bgmDir() {
        return new File(home(), BGM_DIR);
    }

    /**
     * 取一个音效的 PCM 样本（单声道 16-bit 44.1kHz）。
     *
     * <p>已按 {@link Sfx#gain()} 做过响度平衡，但<b>未</b>乘主音量——
     * 主音量在写声卡时逐块施加，这样拖音量滑块不需要重新解码。
     *
     * <p>素材缺失或解码失败时返回空数组（长度为 0），调用方应当静默跳过。
     */
    public static short[] load(Sfx sfx) {
        short[] cached = CACHE.get(sfx);
        if (cached != null) return cached;

        short[] result = decode(sfx);
        CACHE.put(sfx, result);
        return result;
    }

    private static short[] decode(Sfx sfx) {
        File f = new File(sfxDir(), sfx.file() + ".mp3");
        if (!f.isFile()) {
            f = new File(sfxDir(), sfx.file() + ".wav");
        }
        if (!f.isFile()) return new short[0];

        short[] mono = decodeToMono(f);
        if (mono.length == 0) return new short[0];

        // 素材普遍带前导静音（clear_4.mp3 静音长达 893ms）。若直接从 0 开始裁剪，
        // 裁剪窗口会整个落在静音里，结果是"消四行没有任何声音"——比裁短更糟。
        // 所以先把起点挪到第一个有声样本，再按 maxMillis 截取。
        int start = firstAudible(mono);
        int maxFrames = SAMPLE_RATE * sfx.maxMillis() / 1000;
        int len = Math.min(mono.length - start, maxFrames);

        double gain = sfx.gain();
        int fadeFrames = Math.min(len, SAMPLE_RATE * FADE_MILLIS / 1000);
        int fadeStart = len - fadeFrames;

        short[] out = new short[len];
        for (int i = 0; i < len; i++) {
            double v = mono[start + i] * gain;
            if (i >= fadeStart && fadeFrames > 0) {
                // 线性淡出到 0，避免截断处的阶跃（听感上是"咔"）
                double k = (double) (len - i) / fadeFrames;
                v *= Math.max(0.0, Math.min(1.0, k));
            }
            out[i] = clamp(v);
        }
        return out;
    }

    /**
     * 找到第一个"算得上是有声音"的样本下标。
     *
     * <p>阈值取峰值的 2%（下限 200，约 -44dBFS）：既能跳过数字静音，
     * 也能容忍素材开头的极低电平底噪。整段都没有可闻内容时返回 0，
     * 保持原样交给上游判定"这个音效没声音"。
     */
    private static int firstAudible(short[] mono) {
        int peak = 0;
        for (short v : mono) peak = Math.max(peak, Math.abs(v));
        int threshold = Math.max(200, (int) (peak * 0.02));
        for (int i = 0; i < mono.length; i++) {
            if (Math.abs(mono[i]) >= threshold) return i;
        }
        return 0;
    }

    /**
     * 把一个音频文件完整解码成单声道 16-bit 44.1kHz 样本。
     *
     * @return 空数组表示文件不存在或无法解码
     */
    public static short[] decodeToMono(File f) {
        AudioInputStream src = null;
        AudioInputStream pcm = null;
        try {
            src = AudioSystem.getAudioInputStream(f);
            AudioFormat base = src.getFormat();

            // 先转成 PCM_SIGNED 16-bit，但保留原声道数（自动声道下混不完全可靠）
            AudioFormat pcmFmt = new AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED,
                    base.getSampleRate(), 16, base.getChannels(),
                    base.getChannels() * 2, base.getSampleRate(), false);
            pcm = AudioSystem.getAudioInputStream(pcmFmt, src);

            byte[] all = pcm.readAllBytes();
            int channels = Math.max(1, pcmFmt.getChannels());
            int frames = all.length / (2 * channels);

            short[] mono = new short[frames];
            for (int i = 0; i < frames; i++) {
                int sum = 0;
                for (int c = 0; c < channels; c++) {
                    int idx = (i * channels + c) * 2;
                    sum += (short) ((all[idx] & 0xFF) | (all[idx + 1] << 8));
                }
                mono[i] = (short) (sum / channels);
            }

            // 采样率不等于目标时做一次线性重采样
            if (Math.abs(pcmFmt.getSampleRate() - SAMPLE_RATE) > 1.0) {
                mono = resample(mono, pcmFmt.getSampleRate(), SAMPLE_RATE);
            }
            return mono;
        } catch (Exception e) {
            // 文件损坏、缺解码 jar、格式不支持——都走静音降级
            return new short[0];
        } finally {
            close(pcm);
            close(src);
        }
    }

    /** 简单的线性插值重采样。素材几乎都是 44.1kHz，这条路径很少走。 */
    private static short[] resample(short[] in, double from, double to) {
        if (in.length == 0) return in;
        int outLen = (int) Math.round(in.length * to / from);
        short[] out = new short[outLen];
        double step = from / to;
        for (int i = 0; i < outLen; i++) {
            double pos = i * step;
            int i0 = (int) pos;
            int i1 = Math.min(i0 + 1, in.length - 1);
            double t = pos - i0;
            if (i0 >= in.length) {
                out[i] = 0;
            } else {
                out[i] = (short) Math.round(in[i0] * (1 - t) + in[i1] * t);
            }
        }
        return out;
    }

    private static void close(AudioInputStream s) {
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
                // 关闭失败无影响
            }
        }
    }

    private static short clamp(double v) {
        if (v > Short.MAX_VALUE) return Short.MAX_VALUE;
        if (v < Short.MIN_VALUE) return Short.MIN_VALUE;
        return (short) Math.round(v);
    }

    /**
     * 音效目录里到底有没有至少一个可用文件。
     *
     * <p>用于设置面板提示与自测：素材没下载时，游戏应当静音而不是报错。
     */
    public static boolean sfxAvailable() {
        Boolean v = sfxAvailable;
        if (v != null && v) return true;
        File dir = sfxDir();
        boolean ok = dir.isDirectory() && dir.listFiles() != null
                && dir.listFiles((d, n) -> n.endsWith(".mp3") || n.endsWith(".wav")).length > 0;
        sfxAvailable = ok;
        return ok;
    }

    /** 清空缓存（自测用；正常流程不需要）。 */
    public static void clearCache() {
        CACHE.clear();
        sfxAvailable = null;
        bgmCache.clear();
        bgmWarned.clear();
    }

    // ------------------------------------------------------------ 背景音乐

    /** 默认曲目 id。素材文件名是 {@code korobeiniki.mp3}。 */
    public static final String DEFAULT_TRACK = "korobeiniki";

    /** 曲目 id → 解码后的整段 PCM。与音效缓存分开，因为体积大得多。 */
    private static final Map<String, short[]> bgmCache = new java.util.HashMap<>();

    /** 已经警告过"这个曲目没素材"的 id，避免每次换曲都刷一遍日志。 */
    private static final java.util.Set<String> bgmWarned = new java.util.HashSet<>();

    /**
     * 解码一首背景音乐（不裁剪，整段返回）。
     *
     * @param trackId 曲目 id，对应 {@code assets/audio/<id>.mp3}
     * @return 该曲目的整段 PCM；id 不可用时降级为默认曲目的 PCM。
     *         仅当默认曲目本身也缺失时才返回空数组（此时游戏静音继续）。
     */
    public static short[] loadMusic(String trackId) {
        if (trackId == null || trackId.isBlank()) trackId = DEFAULT_TRACK;
        short[] cached = bgmCache.get(trackId);
        if (cached != null) return cached;

        File f = new File(bgmDir(), trackId + ".mp3");
        short[] pcm;
        if (f.isFile()) {
            pcm = decodeToMono(f);
        } else {
            File wav = new File(bgmDir(), trackId + ".wav");
            pcm = wav.isFile() ? decodeToMono(wav) : new short[0];
        }
        if (pcm.length == 0) {
            // 未知 id（老存档里的已下架曲目、手改配置文件）不应变成"整局没音乐"，
            // 静默降级到默认曲目，玩家至少还有得听。
            if (bgmWarned.add(trackId)) {
                System.err.println("[audio] 曲目不可用，降级到默认曲目: " + f.getPath());
            }
            if (!DEFAULT_TRACK.equals(trackId)) {
                pcm = loadMusic(DEFAULT_TRACK);
            }
        }
        bgmCache.put(trackId, pcm);
        return pcm;
    }

    /** 背景音乐目录里存在哪些 .mp3，供设置面板列出可选曲目。 */
    public static String[] listMusicTracks() {
        File dir = bgmDir();
        String[] names = dir.isDirectory()
                ? dir.list((d, n) -> n.toLowerCase().endsWith(".mp3"))
                : null;
        if (names == null || names.length == 0) return new String[]{DEFAULT_TRACK};
        for (int i = 0; i < names.length; i++) {
            names[i] = names[i].substring(0, names[i].length() - 4);
        }
        java.util.Arrays.sort(names);
        return names;
    }
}
