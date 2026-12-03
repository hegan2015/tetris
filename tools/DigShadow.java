package game;

/**
 * 设计依据探针：对比「相邻行洞列错开」与「洞列可重复」两种残局铺法的可解性。
 *
 * <p>为什么不直接用 {@link Board}：{@code seedGarbage} 硬编码了"相邻行洞列不重复"，
 * 而 {@code set} 会把 garbage 置 false（Board.java:160），造不出"同列洞"的对照盘。
 * 故这里用一份只读语义一致的影子棋盘（10×20，boolean 占用 + boolean 垃圾），
 * 只求通关率，不碰生产代码。
 *
 * <p>求解策略统一：从最上行垃圾开始，逐行用竖直 I 填洞（I 是唯一残渣只占单列的块，
 * 已由 DigDebug2 证实其余块会横跨两列）。这是理想上界——真实游戏混入其他块只会更难。
 */
public final class DigShadow {

    private static final int COLS = 10;
    private static final int ROWS = 20;
    private static final int LEGACY_ROWS = 8;

    public static void main(String[] args) {
        System.out.println("策略=理想全竖直I，每次只填当前最上行洞");
        System.out.println("[模型自检] 8 行洞全在同一列 —— 正确模型必须是 100%（两枚竖 I 各清 4 行）：");
        System.out.printf("  全同列 8 行: 通关 %d / 100%n%n", runBatch(LEGACY_ROWS, MODE_SAME));
        System.out.println("[正式对照]");
        System.out.printf("  现设计（相邻行洞列不同，8行）: 通关 %d / 100%n",
                runBatch(LEGACY_ROWS, MODE_AVOID));
        System.out.printf("  允许同列（洞列可重复，8行）: 通关 %d / 100%n",
                runBatch(LEGACY_ROWS, MODE_RANDOM));
        System.out.println();
        for (int rows = new int[]{2, 3, 4, 5, 6}[0]; rows <= 6; rows++) {
            System.out.printf("  现设计 %d 行: 通关 %d / 100%n", rows, runBatch(rows, MODE_AVOID));
        }
    }

    /** 洞列模式：AVOID=相邻行不同（现设计）／RANDOM=可重复／SAME=全同列（模型自检用）。 */
    private static final int MODE_AVOID = 0;
    private static final int MODE_RANDOM = 1;
    private static final int MODE_SAME = 2;

    private static int runBatch(int rows, int holeMode) {
        int ok = 0;
        for (int seed = 0; seed < 100; seed++) {
            if (solve(rows, holeMode, seed)) ok++;
        }
        return ok;
    }

    private static boolean solve(int rows, int holeMode, int seed) {
        boolean[][] occ = new boolean[ROWS][COLS];
        boolean[][] gar = new boolean[ROWS][COLS];
        java.util.Random r = new java.util.Random(seed * 7919L + 13);
        int lastHole = -1;
        for (int i = 0; i < rows; i++) {
            int y = ROWS - 1 - i;
            int hole;
            if (holeMode == MODE_SAME) {
                hole = 0;                                  // 全同列，模型自检
            } else {
                hole = r.nextInt(COLS);
                if (holeMode == MODE_AVOID && hole == lastHole) hole = (hole + 1) % COLS;
            }
            lastHole = hole;
            for (int x = 0; x < COLS; x++) {
                if (x == hole) continue;
                occ[y][x] = true;
                gar[y][x] = true;
            }
        }
        for (int step = 0; step < 200; step++) {
            int top = topGarbageRow(gar);
            if (top < 0) return true;
            int hole = -1;
            for (int x = 0; x < COLS; x++) {
                if (!occ[top][x]) { hole = x; break; }
            }
            if (hole < 0) return false;
            int bottom = dropVerticalI(occ, hole);
            if (bottom < 0) return false;
            // 竖直 I 占 (hole, bottom-3 .. bottom)
            for (int k = 0; k < 4; k++) occ[bottom - k][hole] = true;
            clearLines(occ, gar);
            // 若 I 没覆盖最上垃圾行（比如从旁列落空），本轮无进展，判失败以免死循环
            int top2 = topGarbageRow(gar);
            if (top2 >= 0 && top2 == top && gar[top][hole]) {
                // top 行仍在且该列有垃圾：说明这枚 I 没落到 top 就停了，无法继续
                return false;
            }
        }
        return garbageRows(gar) == 0;
    }

    /**
     * 竖直 I 在列 hole 自由下落后的最低格行号；放不下返回 -1。
     *
     * <p>只做真实重力模拟，<b>不</b>要求它覆盖某一行：同列多洞时 I 会一路落到最底、
     * 一次填满 4 行并清掉，这是正确行为。早前版本强制「必须盖住最上行洞」，
     * 会把这种情况误判成失败，导致自检（全同列应 100%）都过不了。
     */
    private static int dropVerticalI(boolean[][] occ, int hole) {
        int bottom = -1;   // 底格初始在棋盘上方
        while (bottom + 1 <= ROWS - 1) {
            int nb = bottom + 1;
            boolean ok = true;
            for (int k = 0; k < 4; k++) {
                int yy = nb - k;
                if (yy >= 0 && occ[yy][hole]) { ok = false; break; }
            }
            if (!ok) break;
            bottom = nb;
        }
        if (bottom < 3) return -1;   // 四格放不进去（顶死）
        return bottom;
    }

    private static void clearLines(boolean[][] occ, boolean[][] gar) {
        int write = ROWS - 1;
        boolean[][] newOcc = new boolean[ROWS][COLS];
        boolean[][] newGar = new boolean[ROWS][COLS];
        for (int read = ROWS - 1; read >= 0; read--) {
            boolean full = true;
            for (int x = 0; x < COLS; x++) {
                if (!occ[read][x]) { full = false; break; }
            }
            if (full) continue;
            System.arraycopy(occ[read], 0, newOcc[write], 0, COLS);
            System.arraycopy(gar[read], 0, newGar[write], 0, COLS);
            write--;
        }
        for (int y = 0; y < ROWS; y++) {
            System.arraycopy(newOcc[y], 0, occ[y], 0, COLS);
            System.arraycopy(newGar[y], 0, gar[y], 0, COLS);
        }
    }

    private static int topGarbageRow(boolean[][] gar) {
        for (int y = 0; y < ROWS; y++) {
            for (int x = 0; x < COLS; x++) {
                if (gar[y][x]) return y;
            }
        }
        return -1;
    }

    private static int garbageRows(boolean[][] gar) {
        int n = 0;
        for (int y = 0; y < ROWS; y++) {
            for (int x = 0; x < COLS; x++) {
                if (gar[y][x]) { n++; break; }
            }
        }
        return n;
    }
}
