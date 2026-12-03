package game;

/**
 * 10×20 的可见棋盘 + 上方 2 行隐藏缓冲。
 *
 * <p>纯网格，不知道当前方块、不知道计分。所有越界判断集中在这里，
 * 上层模块不应再自己算边界。
 *
 * <p><b>为什么要有隐藏行</b>：商业版方块在可见区<b>上方</b>生成，再落进来，
 * 玩家看不到"凭空出现一整块"。只在渲染层把方块画高一点是做不到的——
 * 如果方块锁定在可见区上方，{@link #place} 必须真的能把格子存下来。
 * 所以存储向上扩 2 行，坐标语义保持"y=0 是可见区最顶行"，隐藏区为 y=-1、-2。
 *
 * <p>对外坐标仍以可见区为准：{@link #at}/{@link #fits}/{@link #set} 接受
 * y ∈ [-HIDDEN, ROWS)，渲染层只画 y ∈ [0, ROWS)。
 */
public final class Board {

    /** 可见列数。 */
    public static final int COLS = 10;
    /** 可见行数。渲染与 HUD 使用此值定义"战场高度"。 */
    public static final int ROWS = 20;
    /** 可见区上方的隐藏缓冲行数（生成区）。 */
    public static final int HIDDEN = 2;
    /** 内部存储总行数。 */
    public static final int TOTAL_ROWS = ROWS + HIDDEN;

    /** 内部索引：把对外 y（可为负）映射到 [0, TOTAL_ROWS)。 */
    private static int index(int y) {
        return y + HIDDEN;
    }

    private final PieceType[] cells = new PieceType[COLS * TOTAL_ROWS];
    /**
     * 垃圾行标记：与 {@link #cells} 等长。垃圾行的格子仍然在 cells 里记一个占位类型
     * （以便沿用 fits/isFullRow 等"非 null 即占用"的逻辑），这里只额外记住
     * "这一格是垃圾而不是玩家拼出来的"，渲染层据此画灰色。
     *
     * <p>不复用 {@link PieceType} 来表达垃圾：加第 8 个枚举值会破坏 7-bag 的
     * {@code new PieceType[7]} 与形状表按 ordinal 索引的前提，代价远大于一张并行数组。
     */
    private final boolean[] garbage = new boolean[COLS * TOTAL_ROWS];

    public void reset() {
        java.util.Arrays.fill(cells, null);
        java.util.Arrays.fill(garbage, false);
    }

    /** 对外越界检查（不含占用）：y ∈ [-HIDDEN, ROWS)。 */
    public static boolean inBounds(int x, int y) {
        return x >= 0 && x < COLS && y >= -HIDDEN && y < ROWS;
    }

    public PieceType at(int x, int y) {
        if (!inBounds(x, y)) return null;
        return cells[index(y) * COLS + x];
    }

    public boolean isOccupied(int x, int y) {
        return at(x, y) != null;
    }

    /** 方块能否放在当前位置：所有格子都在 [-HIDDEN, ROWS) 内且未被占用。 */
    public boolean fits(Piece p) {
        for (int[] c : p.cells()) {
            int x = c[0], y = c[1];
            if (x < 0 || x >= COLS || y < -HIDDEN || y >= ROWS) return false;
            if (cells[index(y) * COLS + x] != null) return false;
        }
        return true;
    }

    public void place(Piece p) {
        for (int[] c : p.cells()) {
            int x = c[0], y = c[1];
            if (inBounds(x, y)) {
                int idx = index(y) * COLS + x;
                cells[idx] = p.type;
                garbage[idx] = false;   // 玩家拼出的格子永不是垃圾
            }
        }
    }

    /**
     * 消除所有满行，返回消除的行数。
     *
     * <p>用读写双指针原地压缩：每行只搬一次，不产生临时数组。
     * 在<b>内部行空间</b>（含隐藏行）上操作：隐藏行若被填满同样会被消掉，
     * 与商业版一致。
     */
    public int clearLines() {
        int write = TOTAL_ROWS - 1;
        int cleared = 0;
        for (int read = TOTAL_ROWS - 1; read >= 0; read--) {
            if (isFullRowInternal(read)) {
                cleared++;
                continue;   // 跳过满行 = 丢弃
            }
            if (read != write) {
                System.arraycopy(cells, read * COLS, cells, write * COLS, COLS);
                System.arraycopy(garbage, read * COLS, garbage, write * COLS, COLS);
            }
            write--;
        }
        // 顶部补空
        for (int y = write; y >= 0; y--) {
            java.util.Arrays.fill(cells, y * COLS, y * COLS + COLS, null);
            java.util.Arrays.fill(garbage, y * COLS, y * COLS + COLS, false);
        }
        return cleared;
    }

    private boolean isFullRowInternal(int internalRow) {
        int base = internalRow * COLS;
        for (int x = 0; x < COLS; x++) {
            if (cells[base + x] == null) return false;
        }
        return true;
    }

    public boolean isEmpty() {
        for (PieceType c : cells) {
            if (c != null) return false;
        }
        return true;
    }

    /** 某行已填格子数，供 UI 动画与自测使用。越界返回 0。 */
    public int filledIn(int y) {
        if (!inBounds(0, y)) return 0;
        int base = index(y) * COLS;
        int n = 0;
        for (int x = 0; x < COLS; x++) {
            if (cells[base + x] != null) n++;
        }
        return n;
    }

    /**
     * 当前所有满行的对外行号，升序。
     *
     * <p>供 UI 在做消行动画前读取（clearLines 之后行号会失效）。
     * 可能包含负数（隐藏区内被填满的行）——UI 需要自行跳过这些行，
     * 因为它们在屏幕上不可见。
     */
    public int[] fullRows() {
        int[] tmp = new int[TOTAL_ROWS];
        int n = 0;
        for (int r = 0; r < TOTAL_ROWS; r++) {
            if (isFullRowInternal(r)) tmp[n++] = r - HIDDEN;
        }
        return java.util.Arrays.copyOf(tmp, n);
    }

    /** 自测用：直接放置一个格子，绕过方块放置流程。 */
    public void set(int x, int y, PieceType t) {
        if (inBounds(x, y)) {
            int idx = index(y) * COLS + x;
            cells[idx] = t;
            garbage[idx] = false;
        }
    }

    /** 某格是否为垃圾行留下的格子（渲染层据此画灰色）。越界返回 false。 */
    public boolean isGarbage(int x, int y) {
        if (!inBounds(x, y)) return false;
        return garbage[index(y) * COLS + x];
    }

    /**
     * 从底部推入一行垃圾行：整盘内容上移一格，底部变成一行带单个空洞的垃圾。
     *
     * <p>空洞列由调用方决定（通常取随机列，并避免与上一行同列形成"竖井"）。
     *
     * @return false 表示顶部（隐藏区最上行）原本有内容、上移会把它挤出棋盘，
     *         此时<b>不改变棋盘</b>，调用方应判负。真值表示推入成功。
     */
    public boolean riseGarbageLine(int holeCol) {
        if (!isRowEmptyInternal(0)) return false;   // 顶部会溢出，保持原样
        // 上移一格：内部行 r 的内容搬到 r-1（memmove 语义，源目标重叠也正确）
        int n = COLS * (TOTAL_ROWS - 1);
        System.arraycopy(cells, COLS, cells, 0, n);
        System.arraycopy(garbage, COLS, garbage, 0, n);

        int base = (TOTAL_ROWS - 1) * COLS;
        for (int x = 0; x < COLS; x++) {
            boolean hole = (x == holeCol);
            cells[base + x] = hole ? null : PieceType.O;   // O 仅作占位，渲染看 isGarbage
            garbage[base + x] = !hole;
        }
        return true;
    }

    private boolean isRowEmptyInternal(int internalRow) {
        int base = internalRow * COLS;
        for (int x = 0; x < COLS; x++) {
            if (cells[base + x] != null) return false;
        }
        return true;
    }

    /**
     * 在底部预置 {@code rows} 行垃圾，每行留<b>一个</b>洞。
     *
     * <p>等价于「每行洞数都为 1」的便捷重载，供旧调用方与探针使用。
     *
     * @param rows 预置行数；超过 {@link #ROWS} 时截断
     * @param rnd  随机源；自测传固定 seed 以复现
     */
    public void seedGarbage(int rows, java.util.Random rnd) {
        int n = Math.max(0, Math.min(rows, ROWS));
        int[] holes = new int[n];
        java.util.Arrays.fill(holes, 1);
        seedGarbage(holes, rnd);
    }

    /**
     * 在底部按「每行洞数」预置垃圾，构成一局「残局」的初始局面。
     *
     * <p>洞数从<b>最底一行</b>往上依次取 {@code holesPerRow[0..n-1]}。一行留
     * {@code k} 个洞＝这一行要填 {@code k} 个格子才消得掉：一根竖直 I 只能填一列，
     * 所以要填 2 个洞的行必须动用两块甚至拼形状——这正是「关数越大、空格越多、越难」的来源。
     *
     * <p><b>为什么相邻行洞列必须错开</b>：若上下两行洞在同一列，一根竖直 I 就能同时喂到
     * 两行的洞，残局会退化成「一根 I 清一堆」。这里对同一行内的 k 个洞也取互不相同的列，
     * 并且整行洞列集合与上一行<b>完全不相交</b>，杜绝竖井。
     *
     * <p>只写底部可见行，不碰隐藏区，所以开局不会把生成区堵死。
     *
     * @param holesPerRow 从底行往上每行的洞数；超过 {@link #ROWS} 的部分截断
     * @param rnd         随机源；自测传固定 seed 以复现
     */
    public void seedGarbage(int[] holesPerRow, java.util.Random rnd) {
        if (holesPerRow == null) return;
        int n = Math.max(0, Math.min(holesPerRow.length, ROWS));
        int[] prevHoles = new int[0];
        for (int i = 0; i < n; i++) {
            int y = ROWS - 1 - i;              // 从底行往上铺
            int k = Math.max(0, Math.min(holesPerRow[i], COLS));
            int[] holes = pickHoles(rnd, k, prevHoles);
            prevHoles = holes;
            int base = index(y) * COLS;
            for (int x = 0; x < COLS; x++) {
                boolean isHole = contains(holes, x);
                cells[base + x] = isHole ? null : PieceType.O;  // O 仅作占位，渲染看 isGarbage
                garbage[base + x] = !isHole;
            }
        }
    }

    /**
     * 选一行里的 {@code k} 个洞列：桶内随机且互不相同，并尽量避开上一行的洞列。
     *
     * <p>可用列足够时（{@code COLS - prev.length >= k}）绝不与上一行重叠；列不够时
     * 才允许重叠（只在 k 很大时发生，生产关卡里 k ≤ 2，不会触发）。
     */
    private static int[] pickHoles(java.util.Random rnd, int k, int[] prev) {
        int[] out = new int[k];
        if (k == 0) return out;
        int[] pool = new int[COLS];
        int avail = 0;
        for (int x = 0; x < COLS; x++) {
            if (!contains(prev, x)) pool[avail++] = x;
        }
        if (avail < k) {                        // 可用列不够，退回全列
            for (int x = 0; x < COLS; x++) pool[x] = x;
            avail = COLS;
        }
        int filled = 0;
        while (filled < k && filled < avail) {
            int pick = rnd.nextInt(avail - filled) + filled;
            int t = pool[filled];
            pool[filled] = pool[pick];
            pool[pick] = t;
            out[filled] = pool[filled];
            filled++;
        }
        return out;
    }

    private static boolean contains(int[] arr, int v) {
        for (int a : arr) if (a == v) return true;
        return false;
    }

    /** 含垃圾格的行数（升序无关，只数行）。残局模式的通关判定与进度显示都用它。 */
    public int garbageRows() {
        int n = 0;
        for (int r = 0; r < TOTAL_ROWS; r++) {
            int base = r * COLS;
            for (int x = 0; x < COLS; x++) {
                if (garbage[base + x]) {
                    n++;
                    break;
                }
            }
        }
        return n;
    }

    /** 当前最高已占用行（对外 y 最小者）；棋盘全空返回 ROWS。可能在隐藏区（负数）。 */
    public int highestOccupiedRow() {
        for (int r = 0; r < TOTAL_ROWS; r++) {
            int base = r * COLS;
            for (int x = 0; x < COLS; x++) {
                if (cells[base + x] != null) return r - HIDDEN;
            }
        }
        return ROWS;
    }

    /** 内部存储容量，供自测断言"定长"（含隐藏行）。 */
    public int cellSlots() {
        return cells.length;
    }
}
