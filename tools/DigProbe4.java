package game;

/**
 * 残局可解性：按「只能从最上行往下逐行剥」的正确结构来解。
 *
 * <p>为什么换策略：{@link DigProbe3} 的兜底是「丢在堆高最低处」，而最低处常常就是
 * 顶层洞的正上方——一丢就把唯一的可达洞埋掉，此后全盘无解。0/30 是探针缺陷，
 * 不能作为「设计不可通关」的证据。
 *
 * <p>本探针改成：能填顶层洞就填（该整行清掉）；填不了（如 O 块）就丢在
 * <b>不压在顶层洞那一列上方</b>的位置，保住唯一通道。
 */
public final class DigProbe4 {

    private static final int SEEDS = 30;
    private static final int MAX_PIECES = 400;

    public static void main(String[] args) {
        int solved = 0;
        int sumPieces = 0;
        int sumDumps = 0;
        for (int seed = 0; seed < SEEDS; seed++) {
            int[] r = solve(seed);
            if (r[0] == 1) { solved++; sumPieces += r[1]; sumDumps += r[3]; }
            System.out.printf("种子%2d: %s 用块%3d 弃块%3d 余垃圾%2d%n",
                    seed, r[0] == 1 ? "通关" : "未通", r[1], r[3], r[2]);
        }
        System.out.printf("%n通关 %d / %d，平均用块 %.1f，平均弃块 %.1f%n",
                solved, SEEDS, solved == 0 ? 0.0 : (double) sumPieces / solved,
                solved == 0 ? 0.0 : (double) sumDumps / solved);
    }

    private static int[] solve(int seed) {
        Board b = new Board();
        b.seedGarbage(8, new java.util.Random(seed * 7919L + 13));
        PieceType[] seq = seq(seed);
        int used = 0;
        int dumps = 0;
        for (PieceType t : seq) {
            if (used >= MAX_PIECES) break;
            int topRow = topGarbageRow(b);
            Piece landed = null;
            int holeCol = -1;
            if (topRow >= 0) {
                holeCol = -1;
                for (int x = 0; x < Board.COLS; x++) {
                    if (!b.isOccupied(x, topRow)) { holeCol = x; break; }
                }
                landed = bestCovering(b, t, holeCol, topRow);
            }
            if (landed == null) {
                landed = safeDump(b, t, holeCol, topRow);
                dumps++;
            }
            if (landed == null) { used++; continue; }
            b.place(landed);
            b.clearLines();
            used++;
            if (b.garbageRows() == 0) return new int[]{1, used, 0, dumps};
            if (b.highestOccupiedRow() < 3) break;
        }
        return new int[]{0, used, b.garbageRows(), dumps};
    }

    private static int topGarbageRow(Board b) {
        for (int y = 0; y < Board.ROWS; y++) {
            for (int x = 0; x < Board.COLS; x++) {
                if (b.isGarbage(x, y)) return y;
            }
        }
        return -1;
    }

    private static Piece bestCovering(Board b, PieceType t, int hx, int hy) {
        Piece best = null;
        int bestScore = Integer.MAX_VALUE;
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
                    int score = topAfter(b, landed);
                    if (score < bestScore) { bestScore = score; best = landed; }
                }
            }
        }
        return best;
    }

    /** 弃块：禁止落在顶层洞那一列的上方，保住唯一通道；其余按堆高最低。 */
    private static Piece safeDump(Board b, PieceType t, int holeCol, int holeRow) {
        Piece safeBest = null;
        int safeScore = Integer.MAX_VALUE;
        Piece buryBest = null;
        int buryScore = Integer.MAX_VALUE;
        for (int rot = 0; rot < 4; rot++) {
            for (int x = -4; x < Board.COLS + 4; x++) {
                for (int y = -Board.HIDDEN; y < Board.ROWS; y++) {
                    Piece p = new Piece(t, rot, x, y);
                    if (!legal(b, p)) continue;
                    Piece landed = drop(b, p);
                    int score = topAfter(b, landed);
                    boolean buries = false;
                    if (holeCol >= 0) {
                        for (int[] c : landed.cells()) {
                            if (c[0] == holeCol && c[1] < holeRow) { buries = true; break; }
                        }
                    }
                    if (buries) {
                        if (score < buryScore) { buryScore = score; buryBest = landed; }
                    } else if (score < safeScore) {
                        safeScore = score; safeBest = landed;
                    }
                }
            }
        }
        return safeBest != null ? safeBest : buryBest;
    }

    /** 落子并消行后的堆顶行号（越小越高），用作「尽量别抬高」的评分。 */
    private static int topAfter(Board b, Piece landed) {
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
        return top;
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
