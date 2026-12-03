package game;

/**
 * 残局真实可解性基线：能填顶行洞就填，填不了就把当前块丢在「最不碍事」的位置。
 *
 * <p>为什么要有 dump 分支：{@code O} 方块（2×2）永远塞不进 1 格宽的洞，
 * S/Z 的底行有两格、横向会撞到洞两侧的垃圾。这些块只能丢在旁处，
 * 残局因此是「块型依赖」的，不是纯几何可解性。
 */
public final class DigProbe3 {

    private static final int SEEDS = 30;
    private static final int MAX_PIECES = 400;

    public static void main(String[] args) {
        int solved = 0;
        int sumPieces = 0;
        StringBuilder detail = new StringBuilder();
        for (int seed = 0; seed < SEEDS; seed++) {
            int[] r = solve(seed);
            if (r[0] == 1) { solved++; sumPieces += r[1]; }
            detail.append(String.format("种子%2d: %s 用块%3d 余垃圾%2d%n",
                    seed, r[0] == 1 ? "通关" : "未通", r[1], r[2]));
        }
        System.out.print(detail);
        System.out.printf("%n通关 %d / %d，平均用块 %.1f%n",
                solved, SEEDS, solved == 0 ? 0.0 : (double) sumPieces / solved);
    }

    private static int[] solve(int seed) {
        Board b = new Board();
        b.seedGarbage(8, new java.util.Random(seed * 7919L + 13));
        PieceType[] seq = seq(seed);
        int used = 0;
        for (PieceType t : seq) {
            if (used >= MAX_PIECES) break;
            int topRow = -1, holeCol = -1;
            for (int y = 0; y < Board.ROWS; y++) {
                boolean any = false;
                for (int x = 0; x < Board.COLS; x++) {
                    if (b.isGarbage(x, y)) { any = true; break; }
                }
                if (any) { topRow = y; break; }
            }
            Piece landed = null;
            if (topRow >= 0) {
                for (int x = 0; x < Board.COLS; x++) {
                    if (!b.isOccupied(x, topRow)) { holeCol = x; break; }
                }
                landed = bestCovering(b, t, holeCol, topRow);
            }
            if (landed == null) landed = bestDump(b, t);
            if (landed == null) break;
            b.place(landed);
            b.clearLines();
            used++;
            if (b.garbageRows() == 0) return new int[]{1, used, 0};
            if (b.highestOccupiedRow() < 2) break;
        }
        return new int[]{0, used, b.garbageRows()};
    }

    /** 找能覆盖 (hx,hy) 的落点里堆高最低的。 */
    private static Piece bestCovering(Board b, PieceType t, int hx, int hy) {
        Piece best = null;
        int bestH = Integer.MAX_VALUE;
        for (int rot = 0; rot < 4; rot++) {
            for (int x = -4; x < Board.COLS + 4; x++) {
                for (int y = -Board.HIDDEN; y < Board.ROWS; y++) {
                    Piece p = new Piece(t, rot, x, y);
                    if (!legal(b, p)) continue;
                    Piece landed = drop(b, p);
                    boolean covers = false;
                    for (int[] c : landed.cells()) {
                        if (c[0] == hx && c[1] == hy) { covers = true; break; }
                    }
                    if (!covers) continue;
                    int h = heightAfter(b, landed);
                    if (h < bestH) { bestH = h; best = landed; }
                }
            }
        }
        return best;
    }

    /** 填不了洞时，丢在堆高最低的位置（尽量不挡后续挖洞）。 */
    private static Piece bestDump(Board b, PieceType t) {
        Piece best = null;
        int bestH = Integer.MAX_VALUE;
        for (int rot = 0; rot < 4; rot++) {
            for (int x = -4; x < Board.COLS + 4; x++) {
                for (int y = -Board.HIDDEN; y < Board.ROWS; y++) {
                    Piece p = new Piece(t, rot, x, y);
                    if (!legal(b, p)) continue;
                    Piece landed = drop(b, p);
                    int h = heightAfter(b, landed);
                    if (h < bestH) { bestH = h; best = landed; }
                }
            }
        }
        return best;
    }

    private static int heightAfter(Board b, Piece landed) {
        Board copy = new Board();
        for (int y = -Board.HIDDEN; y < Board.ROWS; y++) {
            for (int x = 0; x < Board.COLS; x++) {
                if (b.isOccupied(x, y)) copy.set(x, y, PieceType.O);
            }
        }
        copy.place(landed);
        copy.clearLines();
        int top = Board.ROWS;
        for (int y = -Board.HIDDEN; y < Board.ROWS; y++) {
            for (int x = 0; x < Board.COLS; x++) {
                if (copy.isOccupied(x, y)) { top = y; break; }
            }
            if (top != Board.ROWS) break;
        }
        return Board.ROWS - top;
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

    private static PieceType[] seq(int seed) {
        PieceType[] all = PieceType.values();
        PieceType[] out = new PieceType[MAX_PIECES];
        java.util.Random r = new java.util.Random(seed * 104729L + 7);
        for (int i = 0; i < out.length; i++) out[i] = all[r.nextInt(all.length)];
        return out;
    }
}
