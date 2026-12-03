package game;

/**
 * 计分、等级、连击与 Back-to-Back。
 *
 * <p>数值全部对齐 Tetris Guideline，表见 {@link #BASE}。所有分数在应用前都乘以
 * <b>本次消行前的等级</b>——先算分再升级，否则"升级瞬间消的那一行"会按新等级
 * 结算，与官方客户端不一致。
 */
public final class Scoring {

    /** T-Spin 三种判定结果。 */
    public enum TSpinState { NONE, MINI, FULL }

    /** 基础分表：索引 = 消行数 0..4。 */
    private static final int[] BASE          = {0, 100, 300, 500, 800};
    private static final int[] TSPIN_FULL    = {400, 800, 1200, 1600};
    private static final int[] TSPIN_MINI    = {100, 200, 400, 400};
    private static final int[] PERFECT_CLEAR = {0, 800, 1200, 1800, 2000};

    private int score;
    private int lines;
    private int level = 1;
    private int combo;          // 0 = 无连击，1 = 单次消行，2+ = 连击
    private boolean backToBack;

    // 最近一次消行的明细，供 UI 与自测读取
    private int lastGain;
    private int lastCleared;
    private TSpinState lastTSpin = TSpinState.NONE;
    private boolean lastPerfectClear;

    /** 一次计分的结果，纯数据。 */
    public static final class Result {
        public final int gained;
        public final int cleared;
        public final TSpinState tSpin;
        public final boolean perfectClear;
        public final int combo;
        public final boolean backToBack;
        public final int levelUsed;

        Result(int gained, int cleared, TSpinState tSpin, boolean perfectClear,
               int combo, boolean backToBack, int levelUsed) {
            this.gained = gained;
            this.cleared = cleared;
            this.tSpin = tSpin;
            this.perfectClear = perfectClear;
            this.combo = combo;
            this.backToBack = backToBack;
            this.levelUsed = levelUsed;
        }
    }

    public void reset() {
        score = 0;
        lines = 0;
        level = 1;
        combo = 0;
        backToBack = false;
        lastGain = 0;
        lastCleared = 0;
        lastTSpin = TSpinState.NONE;
        lastPerfectClear = false;
    }

    /**
     * 应用一次锁定后的结算。
     *
     * @param cleared 消除行数 0..4
     * @param tSpin   T-Spin 判定
     * @param boardEmptyAfter 消行后棋盘是否全空（Perfect Clear）
     */
    public Result apply(int cleared, TSpinState tSpin, boolean boardEmptyAfter) {
        cleared = Math.max(0, Math.min(4, cleared));
        int levelUsed = level;

        boolean isTSpinLineClear = tSpin != TSpinState.NONE && cleared > 0;
        boolean isHighValue = cleared == 4 || isTSpinLineClear;

        int base;
        if (tSpin == TSpinState.FULL) {
            base = TSPIN_FULL[cleared];
        } else if (tSpin == TSpinState.MINI) {
            base = TSPIN_MINI[cleared];
        } else {
            base = BASE[cleared];
        }

        // B2B：本次与上次都是高难度消除才加成。无消行的 T-Spin 不打断状态（见下）。
        boolean b2bApplied = isHighValue && backToBack;
        if (b2bApplied) base = base * 3 / 2;

        int gain = base * levelUsed;

        // Combo：连续消行才累计
        if (cleared > 0) {
            combo = (combo >= 1) ? combo + 1 : 1;
            if (combo >= 2) gain += 50 * (combo - 1) * levelUsed;
        } else {
            combo = 0;
        }

        boolean perfect = cleared > 0 && boardEmptyAfter;
        if (perfect) {
            gain += PERFECT_CLEAR[cleared] * levelUsed;
        }

        // B2B 状态更新：有消行时才更新；无消行保持原状态
        if (cleared > 0) {
            backToBack = isHighValue;
        }

        score += gain;
        lines += cleared;
        level = Gravity.levelForLines(lines);

        lastGain = gain;
        lastCleared = cleared;
        lastTSpin = tSpin;
        lastPerfectClear = perfect;

        return new Result(gain, cleared, tSpin, perfect, combo, b2bApplied, levelUsed);
    }

    /** 软降：每格 +1，不乘等级、不影响连击。 */
    public void addSoftDrop(int cells) {
        if (cells > 0) score += cells;
        lastGain = cells;
    }

    /** 硬降：每格 +2，不乘等级、不影响连击。 */
    public void addHardDrop(int cells) {
        if (cells > 0) score += cells * 2;
        lastGain = cells * 2;
    }

    public int score() { return score; }
    public int lines() { return lines; }
    public int level() { return level; }
    public int combo() { return combo; }
    public boolean backToBack() { return backToBack; }
    public int lastGain() { return lastGain; }
    public int lastCleared() { return lastCleared; }
    public TSpinState lastTSpin() { return lastTSpin; }
    public boolean lastPerfectClear() { return lastPerfectClear; }
}
