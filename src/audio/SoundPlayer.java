package audio;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;

/**
 * 把 {@link AudioLoader} 解码出的 PCM 送到声卡。
 *
 * <p>几个刻意的设计：
 * <ul>
 *   <li><b>单线程 + 有界队列</b>：音效播放不能占用 EDT，否则高等级下落时会卡顿。
 *       队列只有 8 格且用 {@code offer}，满了直接丢弃——宁可少响一声也不能堆积。</li>
 *   <li><b>复用一条 SourceDataLine</b>：每次播放都 open/close 一条线会有几十毫秒
 *       延迟，还会在 Linux 上打出 ALSA 噪声。</li>
 *   <li><b>音量在写盘时施加</b>：样本缓存与音量解耦，拖音量滑块不会触发重新解码。</li>
 *   <li><b>没有声卡不崩</b>：CI、容器、纯 SSH 环境里 AudioSystem 会抛异常，
 *       这时降级为静音，游戏照常可玩。</li>
 * </ul>
 */
public final class SoundPlayer {

    private static final int SAMPLE_RATE = AudioLoader.SAMPLE_RATE;
    private static final AudioFormat FORMAT =
            new AudioFormat(SAMPLE_RATE, 16, 1, true, false);   // 有符号、小端

    private SourceDataLine line;
    private Thread worker;
    private final ArrayBlockingQueue<short[]> queue = new ArrayBlockingQueue<>(8);
    private volatile boolean running;
    private volatile boolean muted;
    private volatile int volume = 70;

    /** 按事件缓存解码后的样本（与音量无关），避免每次播放都读盘解码。 */
    private final Map<Sfx, short[]> cache = new EnumMap<>(Sfx.class);

    public SoundPlayer() {
        start();
    }

    private void start() {
        try {
            DataLine.Info info = new DataLine.Info(SourceDataLine.class, FORMAT);
            if (!AudioSystem.isLineSupported(info)) {
                return;   // 没有可用线路，静默降级
            }
            line = (SourceDataLine) AudioSystem.getLine(info);
            line.open(FORMAT, SAMPLE_RATE / 4);   // 250ms 缓冲
            line.start();
        } catch (Exception e) {
            // 无声卡 / 被占用 / 权限不足：全都当作"静音模式"
            line = null;
        }
        if (line == null) return;

        running = true;
        worker = new Thread(this::pump, "sfx-pump");
        worker.setDaemon(true);
        worker.start();
    }

    private void pump() {
        while (running) {
            try {
                short[] samples = queue.poll(200, TimeUnit.MILLISECONDS);
                if (samples == null) continue;
                byte[] bytes = toBytes(samples, volume);
                line.write(bytes, 0, bytes.length);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                // 播放失败（设备被拔掉等）：停止泵线程，避免刷屏
                return;
            }
        }
    }

    /** 播放一个事件。静音、无声卡、队列满时静默丢弃。 */
    public void play(Sfx sfx) {
        if (muted || line == null || !running) return;
        short[] samples = cache.computeIfAbsent(sfx, AudioLoader::load);
        if (samples.length == 0) return;
        queue.offer(samples);   // offer 不阻塞：满了就丢
    }

    /** 音量 0..100。只影响之后写入的样本，不清缓存。 */
    public void setVolume(int v) {
        volume = Math.max(0, Math.min(100, v));
    }

    public int volume() {
        return volume;
    }

    public void setMuted(boolean m) {
        muted = m;
    }

    public boolean muted() {
        return muted;
    }

    /** 是否真的能出声（用于 UI 提示"音效不可用"）。 */
    public boolean available() {
        return line != null;
    }

    /** 关闭播放器，释放声卡线路。 */
    public void shutdown() {
        running = false;
        if (worker != null) worker.interrupt();
        if (line != null) {
            try {
                line.drain();
                line.stop();
                line.close();
            } catch (Exception ignored) {
                // 关不掉也没关系，进程要退出了
            }
        }
    }

    private static byte[] toBytes(short[] samples, int volume) {
        double gain = Math.max(0, Math.min(100, volume)) / 100.0;
        byte[] out = new byte[samples.length * 2];
        for (int i = 0; i < samples.length; i++) {
            int s = (int) Math.round(samples[i] * gain);
            s = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, s));
            out[i * 2] = (byte) (s & 0xFF);
            out[i * 2 + 1] = (byte) ((s >> 8) & 0xFF);
        }
        return out;
    }
}
