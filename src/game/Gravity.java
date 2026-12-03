package game;

/**
 * 等级 → 重力间隔。
 *
 * <p>公式来自 Tetris Guideline：{@code (0.8 - (level-1)*0.007)^(level-1)} 秒/格。
 * 等级 15 之后间隔已小于 1 帧，公式值失去意义，因此钳制到一帧（16ms）——
 * 否则单帧内 while 循环要跑上千次，直接把 EDT 卡死。
 *
 * <p><b>等级上限</b>：早期版本封顶 20 级，导致 20 级之后消行不再加速、等级栏
 * 停滞不动，与商业版（Marathon 可到 100+ 级）差距明显。现在封顶 99 级：
 * 保留上限是为了让 {@code levelForLines} 有确定值可断言，同时 99 级时
 * 重力已远远触底到一帧，实际手感与"无上限"无异。
 */
public final class Gravity {

    /** 一帧 = 60fps 的 16.67ms，取 16ms 作为下限。 */
    public static final long MIN_INTERVAL_MS = 16;

    public static final int MAX_LEVEL = 99;

    /**
     * 软降相对普通重力的倍率。
     *
     * <p>Guideline 规定软降为 20× 重力。早期实现是固定 {@code min(重力间隔, 25ms)}，
     * 相当于各等级一律约 40 格/秒——level 1 偏快、level 5~12 明显偏慢，
     * 与商业版手感差异随等级拉大。改为 20× 后与 Guideline 一致。
     */
    public static final int SOFT_DROP_MULTIPLIER = 20;

    private Gravity() {}

    public static long intervalMs(int level) {
        int lv = clampLevel(level);
        double seconds = Math.pow(0.8 - (lv - 1) * 0.007, lv - 1);
        long ms = Math.round(seconds * 1000.0);
        return Math.max(MIN_INTERVAL_MS, ms);
    }

    /**
     * 软降每格的间隔：普通重力间隔 / 20，但不快于一帧一格。
     *
     * <p>下限取 {@link #MIN_INTERVAL_MS} 而不是 0：一帧内连落多格会让画面看起来
     * "瞬移"，且软降本身不需要那么快。20× 在 level 1 是 50ms/格，
     * 到 level 10 后触底为一帧一格，与商业版一致。
     */
    public static long softDropIntervalMs(int level) {
        long ms = intervalMs(level) / SOFT_DROP_MULTIPLIER;
        return Math.max(MIN_INTERVAL_MS, ms);
    }

    public static int clampLevel(int level) {
        return Math.max(1, Math.min(MAX_LEVEL, level));
    }

    /** 每消 10 行升 1 级，上限 {@link #MAX_LEVEL}。 */
    public static int levelForLines(int lines) {
        return Math.min(MAX_LEVEL, 1 + lines / 10);
    }
}
