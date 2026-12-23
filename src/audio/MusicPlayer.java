package audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;

/**
 * 背景音乐播放器：把 {@link AudioLoader} 解码出的 PCM 循环<b>流式写入</b>声卡。
 *
 * <p>和 {@link SoundPlayer}（音效）是两条独立线路，互不争抢。
 *
 * <h2>为什么不能一次性写整段</h2>
 * <p>整首曲子约 98 秒。若 {@code line.write(整段)}，按 ESC 后音乐还要响好几秒
 * 才停——非常难用。所以这里切成 {@value #CHUNK_SAMPLES} 样本一块（约 23ms）滚着写，
 * 停止请求最迟一块之后生效。
 *
 * <h2>循环</h2>
 * <p>播放位置 {@code pos} 走到末尾就回绕到 0，天然无缝：同一段 PCM 首尾相接，
 * 中间不插入任何静音。
 *
 * <h2>没有音频文件 / 没有声卡</h2>
 * <p>任何一种情况都静默降级为「没有音乐」，绝不影响游戏可玩性。
 */
public final class MusicPlayer {

    /** 与 AudioLoader 输出格式一致：单声道 16-bit 有符号小端。 */
    private static final AudioFormat FORMAT =
            new AudioFormat(AudioLoader.SAMPLE_RATE, 16, 1, true, false);

    /** 每次写入的样本数。23ms 一块：足够小以保证停止及时，足够大以免频繁系统调用。 */
    private static final int CHUNK_SAMPLES = 1024;

    private static final int LINE_BUFFER_SAMPLES = AudioLoader.SAMPLE_RATE / 4;

    private SourceDataLine line;
    private Thread worker;
    private volatile boolean running;

    /** 是否应该出声。与 {@link #muted} 分开：暂停和静音是两种不同意图。 */
    private volatile boolean playing;
    private volatile boolean muted;

    private volatile int volume = 60;

    /** 已解码的整曲 PCM；null 表示还没加载过（懒加载，没开音乐就不花钱）。 */
    private volatile short[] pcm;
    private volatile String trackId;

    public MusicPlayer() {
        start();
    }

    private void start() {
        try {
            DataLine.Info info = new DataLine.Info(SourceDataLine.class, FORMAT);
            if (!AudioSystem.isLineSupported(info)) {
                return;   // 没有可用线路，静默降级
            }
            line = (SourceDataLine) AudioSystem.getLine(info);
            line.open(FORMAT, LINE_BUFFER_SAMPLES);
            line.start();
        } catch (Exception e) {
            // 无声卡 / 被占用 / 权限不足：全都当作"没有音乐"
            line = null;
        }
        running = true;
        worker = new Thread(this::pump, "music-player");
        worker.setDaemon(true);
        worker.start();
    }

    /** 空闲等待用的监视器：暂停/静音/关曲时泵线程在 lock.wait() 上休眠，不再 20ms 轮询。 */
    private final Object lock = new Object();

    private void pump() {
        int pos = 0;
        while (running) {
            short[] cur;
            synchronized (lock) {
                while (running && (!playing || muted || pcm == null
                        || pcm.length == 0 || line == null)) {
                    pos = 0;          // 停下来就回到开头，下次从曲子起始播
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                cur = pcm;
            }
            if (!running || cur == null) continue;
            if (pos >= cur.length) pos = 0;   // 循环回绕

            int n = Math.min(CHUNK_SAMPLES, cur.length - pos);
            byte[] bytes = toBytes(cur, pos, n, volume);
            try {
                line.write(bytes, 0, bytes.length);
            } catch (Exception e) {
                // 设备被拔掉等：停止泵线程，避免刷屏
                return;
            }
            pos += n;
        }
    }

    /** 唤醒泵线程：播放状态/曲目/静音变化后调用，对应上面 wait() 的退出条件。 */
    private void wake() {
        synchronized (lock) {
            lock.notifyAll();
        }
    }

    /**
     * 设置曲目。
     *
     * <p>只记录 id，把解码推迟到真正要出声的时候（{@link #play()} 或正在播放时）。
     * 背景音乐默认开启，启动阶段也没必要为一首近百秒的曲子做解码，
     * 也不该因为"没开音乐"就在日志里报素材缺失。
     *
     * <p>正在播放时换曲则立即加载，保证"换曲立即生效"。
     */
    public void setTrack(String id) {
        if (id == null || id.equals(trackId)) return;
        trackId = id;
        pcm = playing ? AudioLoader.loadMusic(id) : null;
        if (line != null) line.flush();
        wake();
    }

    /** 开始/继续播放。未加载曲目时先加载默认曲。 */
    public void play() {
        if (pcm == null) {
            pcm = AudioLoader.loadMusic(
                    trackId != null ? trackId : AudioLoader.DEFAULT_TRACK);
        }
        playing = true;
        wake();
    }

    /** 暂停。保留播放位置由 pump 里的 pos=0 决定：下次从头开始（循环曲目，差别不大）。 */
    public void pause() {
        playing = false;
        wake();
        if (line != null) {
            try {
                line.flush();
            } catch (Exception ignored) {
                // 冲刷失败不影响逻辑
            }
        }
    }

    public boolean isPlaying() {
        return playing;
    }

    public void setVolume(int v) {
        volume = Math.max(0, Math.min(100, v));
    }

    public int volume() {
        return volume;
    }

    public void setMuted(boolean m) {
        muted = m;
        wake();
    }

    public boolean muted() {
        return muted;
    }

    /** 是否真的能出声（用于 UI 提示"音乐不可用"）。 */
    public boolean available() {
        return line != null;
    }

    /** 关闭播放器，释放声卡线路。 */
    public void shutdown() {
        playing = false;
        running = false;
        wake();
        if (worker != null) worker.interrupt();
        if (line != null) {
            try {
                line.flush();
                line.stop();
                line.close();
            } catch (Exception ignored) {
                // 进程要退出了，关不掉也没关系
            }
        }
    }

    /** 把 short[] 的一段按 volume 缩放并转成小端字节。 */
    private static byte[] toBytes(short[] src, int off, int len, int volume) {
        double gain = Math.max(0, Math.min(100, volume)) / 100.0;
        byte[] out = new byte[len * 2];
        for (int i = 0; i < len; i++) {
            int s = (int) Math.round(src[off + i] * gain);
            if (s > Short.MAX_VALUE) s = Short.MAX_VALUE;
            if (s < Short.MIN_VALUE) s = Short.MIN_VALUE;
            out[i * 2] = (byte) (s & 0xFF);
            out[i * 2 + 1] = (byte) ((s >> 8) & 0xFF);
        }
        return out;
    }
}
