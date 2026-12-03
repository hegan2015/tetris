package game;

/**
 * 决定性判据：残局是否在「理想块序列」下可清完。
 *
 * <p>背景（前几个探针的结论）：每行只有一个洞，且相邻行洞列不同。洞只能从正上方
 * 用「单列下探」的块填。清掉一行后，该块除洞格外的残渣会下移一行，落在下一行垃圾之上。
 * 若残渣恰好落在下一行洞那一列，就把下一行的竖直通道焊死——这是残局卡死的假设根因。
 *
 * <p>竖直 I 的残渣只落在自己那一列（洞列），而下一行洞列不同，理论上永不焊死。
 * 所以「全 I 序列」应当能清完 8 行。若连全 I 都清不完，则几何本身有缺陷；
 * 若全 I 能清完，则问题是「普通随机块凑不出足够多可用的下探块」。
 */
public final class DigProbe5 {

    public static void main(String[] args) {
        int solved = 0;
        for (int seed = 0; seed < 20; seed++) {
            int[] r = solveAllI(seed);
            if (r[0] == 1) solved++;
            System.out.printf("种子%2d: %s 用块%2d 余垃圾%2d%n",
                    seed, r[0] == 1 ? "通关" : "未通", r[1], r[2]);
        }
        System.out.printf("%n全 I 序列通关 %d / 20%n", solved);
    }

    private static int[] solveAllI(int seed) {
        Board b = new Board();
        b.seedGarbage(8, new java.util.Random(seed * 7919L + 13));
        int used = 0;
        for (int n = 0; n < 200; n++) {
            int topRow = topGarbageRow(b);
            if (topRow < 0) return new int[]{1, used, 0};
            int holeCol = -1;
            for (int x = 0; x < Board.COLS; x++) {
                if (!b.isOccupied(x, topRow)) { holeCol = x; break; }
            }
            Piece landed = findVerticalI(b, holeCol, topRow);
            if (landed == null) break;
            b.place(landed);
            b.clearLines();
            used++;
            if (b.garbageRows() == 0) return new int[]{1, used, 0};
            if (b.highestOccupiedRow() < 2) break;
        }
        return new int[]{0, used, b.garbageRows()};
    }

    /** 找落点使某个 I 格正好落在 (hx,hy)。I 的竖直朝向是 rot=1/3（rot=0/2 为横）。 */
    private static Piece findVerticalI(Board b, int hx, int hy) {
        Piece found = null;
        for (int rot = 0; rot < 4; rot++) {
            for (int x = -4; x < Board.COLS + 4; x++) {
                for (int y = -Board.HIDDEN; y < Board.ROWS; y++) {
                    Piece p = new Piece(PieceType.I, rot, x, y);
                    if (!legal(b, p)) continue;
                    Piece landed = drop(b, p);
                    boolean covers = false;
                    for (int[] c : landed.cells()) {
                        if (c[0] == hx && c[1] == hy) { covers = true; break; }
                    }
                    if (!covers) continue;
                    boolean vertical = (rot == 1 || rot == 3);
                    if (vertical) return landed;          // 竖直优先，立即返回
                    if (found == null) found = landed;    // 横放兜底
                }
            }
        }
        return found;
    }

    private static int topGarbageRow(Board b) {
        for (int y = 0; y < Board.ROWS; y++) {
            for (int x = 0; x < Board.COLS; x++) {
                if (b.isGarbage(x, y)) return y;
            }
        }
        return -1;
    }

    private static boolean legal(Board b, Piece p) {
        for (int[] c : p.cells()) {
            int x = c[0], y = c[1];
            if (!Board.inBounds(x, y)) return false;
            if (b.isOccupied(x, y)) return false;
        }
        return true;
    }

    private static Piece drop(Board b, Piece p) {
        Piece cur = p;
        while (true) {
            Piece next = cur.moved(0, 1);
            if (!legal(b, next)) return cur;
            cur = next;
        }
    }
}
