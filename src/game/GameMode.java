package game;

/**
 * 游戏模式。
 *
 * <p>商业版的核心内容量来自模式区分（Marathon / Sprint / Ultra），
 * 单一无限模式撑不起长期可玩性。这里用同一个内核 + 不同的结束条件实现：
 * 各模式共用编队、计分、重力，只在「开局局面」与「什么时候算结束」上分叉。
 */
public enum GameMode {

    /** 无尽模式：命耗尽 / 顶死才结束，比拼分数。 */
    MARATHON("马拉松", -1, -1, 0),

    /** 冲刺：消满 {@link #goalLines} 行即完成，比拼用时。 */
    SPRINT("冲刺 40 行", 40, -1, 0),

    /** 限时：在 {@link #timeLimitMs} 内比拼得分。 */
    ULTRA("限时 2 分钟", -1, 120_000L, 0),

    /**
     * 残局：开局就在底部摆好带洞垃圾，玩家从这堆残局里挖出来，
     * <b>把预置的垃圾全部消掉</b>即通关。具体每关铺几行、每行几个洞见
     * {@link #ENDGAME_STAGE_HOLES}。
     *
     * <p>与 Sprint 的区别不是目标数量，而是<b>起点</b>：Sprint 从空盘开始拼速度，
     * 残局从一手坏牌开始比收拾残局的能力。
     */
    ENDGAME("残局", -1, -1, 3);

    /**
     * 残局各关的预置模式，逐关加难。
     *
     * <p>数组下标 = 关号（0 起）；内层数组 = 从<b>最底一行</b>往上每行的洞数。
     * 内层长度就是这一关的垃圾行数，内层之和就是这一关的总空格数。
     *
     * <p><b>难度轴是实测通关率</b>，不是空格总数。空格数只是加压手段之一：
     * 只加行数不够——行数一样多、每行都只有 1 个洞时挖法完全一样，玩家感觉不到变难。
     * 真正提难的是「一行要填两个洞」：一根竖直 I 只能填一列，2 洞行必须用两块甚至拼形状。
     *
     * <p>但空格数<b>不能单独定难度</b>。实测（真实 Board + 贪心随机块，每配置 60 个种子）
     * 显示同一个空格数下难度最多差 38 个百分点：3 行 1,1,2（4 空格）61%、
     * 4 行 1,1,2,2（6 空格）23%、5 行 1,1,1,1,2（6 空格）30%。连「空格多的更难」都不成立。
     * （早前按「理想上界＝方块全是竖直 I」算的那张表系统性高估：首关 91% 而真实只有 60%。）
     *
     * <p>所以下表是<b>按实测通关率排出来的</b>，不是按公式推的。通关率是贪心 AI 的下界，
     * 人类玩家明显更强：
     * <pre>
     * 关  铺法（从底往上）      行  空格  真实通关率
     * 1   1,1,1                 3   3     60%
     * 2   1,1,1,1               4   4     51%
     * 3   1,1,1,1,1             5   5     35%
     * 4   1,1,1,1,2             5   6     30%
     * 5   1,1,2,2               4   6     23%
     * 6   1,1,1,1,1,1           6   6     21%
     * 7   1,1,1,1,1,1,1         7   7     18%
     * 8   1,1,1,1,2,2           6   8     11%
     * </pre>
     *
     * <p>两点必须知道，否则容易当成 bug：
     * <ul>
     *   <li><b>行数不是逐关递增</b>：第 5 关 4 行、第 8 关 6 行，都比前一关矮。它们靠
     *       「双洞行密度」变难——第 5 关 4 行里有 2 行是双洞（密度 50%，全部 8 关最高），
     *       玩家一眼就能看出「这堆矮但难缠」。若为让垃圾堆逐关变高而把第 5、8 关换成纯行数
     *       配置，末关会被推成 8 行全 1 洞（实测只有 6%），等于把自己送回劝退区。
     *   <li><b>空格数只是不减，不是严格递增</b>：第 4、5、6 关都是 6 空格。纯行数轴在
     *       6→7 行这一段塌陷了（21%→18%，几乎没区别），想插出更细的档必须动洞数，
     *       一动洞数行数就保不住单调。这是数据决定的，不是偷懒。
     * </ul>
     *
     * <p>选档判据：末关真实通关率不低于 10%（贪心下界），给人类留余量。末关 11% 过线；
     * 更狠的 6 行含 2 个双洞行只有 5%、8 行全 1 洞只有 6%，都不做关卡。
     *
     * <p>早前是固定 8 行单关，实测随机方块下 0/30 通关，形同劝退，故改为递进。
     */
    private static final int[][] ENDGAME_STAGE_HOLES = {
            {1, 1, 1},                 // 第 1 关：3 行各 1 洞，共 3 空格，实测 60%
            {1, 1, 1, 1},              // 第 2 关：4 行各 1 洞，共 4 空格，实测 51%
            {1, 1, 1, 1, 1},           // 第 3 关：5 行各 1 洞，共 5 空格，实测 35%
            {1, 1, 1, 1, 2},           // 第 4 关：5 行，末行 2 洞，共 6 空格，实测 30%
            {1, 1, 2, 2},              // 第 5 关：4 行含 2 个双洞行（密度最高），实测 23%
            {1, 1, 1, 1, 1, 1},        // 第 6 关：6 行各 1 洞，共 6 空格，实测 21%
            {1, 1, 1, 1, 1, 1, 1},     // 第 7 关：7 行各 1 洞，共 7 空格，实测 18%
            {1, 1, 1, 1, 2, 2},        // 第 8 关：6 行含 2 个双洞行，共 8 空格，实测 11%
    };

    /** 残局总关数。 */
    public static int endgameStages() {
        return ENDGAME_STAGE_HOLES.length;
    }

    /**
     * 残局第 {@code stage} 关（0 起）的预置行数；越界时夹到合法范围，
     * 这样即使外部传入异常关号也不会返回 0 行（那会让残局变成空盘直接胜利）。
     */
    public static int endgameRows(int stage) {
        return holesOf(stage).length;
    }

    /**
     * 残局第 {@code stage} 关（0 起）每行的洞数，从最底一行往上；越界夹到合法范围。
     *
     * <p>返回副本，调用方改它不会污染关卡表（关卡表是全局常量，被污染会一路错到后续每一关）。
     */
    public static int[] endgameHolesPerRow(int stage) {
        return holesOf(stage).clone();
    }

    /** 残局第 {@code stage} 关（0 起）的总空格数——界面上「关数越大、空格越多」看的就是它。 */
    public static int endgameHoles(int stage) {
        int sum = 0;
        for (int k : holesOf(stage)) sum += k;
        return sum;
    }

    private static int[] holesOf(int stage) {
        int i = Math.max(0, Math.min(stage, ENDGAME_STAGE_HOLES.length - 1));
        return ENDGAME_STAGE_HOLES[i];
    }

    /**
     * 残局清完一关后，在开始下一关之前的停顿（毫秒）。
     *
     * <p>为什么需要：清空的下一帧若立刻播种下一关，棋盘会"闪一下"变成新的垃圾堆，
     * 玩家既看不出自己过关了，也来不及为下一关做心理准备。这段停顿让 UI 有机会
     * 打出「第 N 关 · X 行 Y 洞」的提示。停顿时长要短于人的不耐烦阈值，
     * 但长到足以读完一行字。
     */
    public static final long ENDGAME_TRANSITION_MS = 900;

    /** 中文名，用于界面显示。 */
    public final String label;
    /** 目标消行数；-1 表示该模式无此目标。 */
    public final int goalLines;
    /** 时限（毫秒）；-1 表示无时限。 */
    public final long timeLimitMs;
    /**
     * 是否预置开局垃圾以及首关行数；0 表示不预置。
     *
     * <p>残局只把它当作「要预置」的开关用（{@code > 0}），实际每关铺几行几洞以
     * {@link #ENDGAME_STAGE_HOLES} 为准——各关行数不同，一个 int 装不下。
     *
     * <p>只影响开局局面，与 {@code Settings.garbage} 那套「按时间推入垃圾」是两件事：
     * 前者是一次性的初始条件，后者是持续加压的挑战选项。
     */
    public final int prefillRows;

    GameMode(String label, int goalLines, long timeLimitMs, int prefillRows) {
        this.label = label;
        this.goalLines = goalLines;
        this.timeLimitMs = timeLimitMs;
        this.prefillRows = prefillRows;
    }

    /** 该模式是否有明确目标（达成即胜利，而非"顶死"）。 */
    public boolean hasGoal() {
        return goalLines > 0 || timeLimitMs > 0 || prefillRows > 0;
    }

    /** 供 UI 显示的简短目标描述。 */
    public static String goalOf(GameMode m) {
        if (m == null) return "无尽";
        return switch (m) {
            case SPRINT -> m.goalLines + " 行";
            case ULTRA -> (m.timeLimitMs / 60000) + " 分钟";
            case ENDGAME -> "闯 " + endgameStages() + " 关残局";
            default -> "无尽";
        };
    }

    public static String labelOf(GameMode m) {
        return m == null ? MARATHON.label : m.label;
    }
}
