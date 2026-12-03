package game;

/**
 * 残局「逐行挖」可解性取证。
 *
 * <p>{@link EndgameSolveProbe} 用的是通用贪心（偏好消含垃圾的满行），它常去填
 * 下面的洞而把堆叠推高，失败并不等于关卡无解。本探针只验证一件事：
 * <b>按人类直觉「每次只挖最上面那行」能否清完</b>。
 *
 * <p>为什么这策略是正解：洞 {@code (h,y)} 能落进去，前提是 {@code (h,y-1)} 为空。
 * 相邻行洞列错开时该格是垃圾，所以除最顶行外每行洞都被封住——于是唯一通路
 * 就是先消最顶行，让下面整体下落一行，下一行的洞才暴露。如此逐行。
 */
public final class EndgameDigProbe {

    private static final int SEEDS = 10;

    public static void main(String[] args) {
        int solved = 0;
        int sumPieces = 0;
        int sumMaxHeight = 0;
        for (int seed = 0; seed < SEEDS; seed++) {
            Result r = digOne(seed);
            if (r.won) {
                solved++;
                sumPieces += r.pieces;
            }
            sumMaxHeight += r.maxHeight;
            System.out.printf("种子 %2d：%s  用块 %3d  峰值堆高 %2d  剩余垃圾行 %d%n",
                    seed, r.won ? "通关" : "未通关", r.pieces, r.maxHeight, r.garbageRows);
        }
        System.out.println("---");
        System.out.printf("逐行挖通关 %d / %d，平均用块 %.1f，平均峰值堆高 %.1f%n",
                solved, SEEDS,
                solved == 0 ? 0.0 : (double) sumPieces / solved,
                (double) sumMaxHeight / SEEDS);
    }

    private static Result digOne(int seed) {
        Board b = new Board();
        java.util.Random rnd = new java.util.Random(seed * 7919L + 13);
        b.seedGarbage(GameMode.ENDGAME.prefillRows, rnd);

        PieceType[] seq = pseudoSequence(seed);
        int pieces = 0;
        int maxHeight = 0;

        for (PieceType t : seq) {
            // 当前最上面那行垃圾的对外 y 与洞列
            int topRow = -1;
            int holeCol = -1;
            for (int y = 0; y < Board.ROWS; y++) {
                boolean anyGarbage = false;
                for (int x = 0; x < Board.COLS; x++) {
                    if (b.isGarbage(x, y)) { anyGarbage = true; break; }
                }
                if (anyGarbage) { topRow = y; break; }
            }
            if (topRow < 0) return new Result(true, pieces, maxHeight, 0);
            for (int x = 0; x < Board.COLS; x++) {
                if (!b.isOccupied(x, topRow)) { holeCol = x; break; }
            }

            Place best = pickToFill(b, t, topRow, holeCol);
            if (best == null) break;
            b.place(best.piece);
            b.clearLines();
            pieces++;
            maxHeight = Math.max(maxHeight, stackHeight(b));
            if (b.garbageRows() == 0) return new Result(true, pieces, maxHeight, 0);
            if (b.highestOccupiedRow() < 2) break;
        }
        return new Result(false, pieces, maxHeight, b.garbageRows());
    }

    /** 只接受「覆盖顶行洞列」的落点；同等条件下选使堆高最低的那个。 */
    private static Place pickToFill(Board b, PieceType t, int targetY, int targetX) {
        Place best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int rot = 0; rot < 4; rot++) {
            Piece base = Piece.spawn(t).rotated(rot);
            for (int x = -4; x < Board.COLS + 4; x++) {
                for (int y = -Board.HIDDEN; y < Board.ROWS; y++) {
                    Piece p = new Piece(t, rot, x, y);
                    if (!legal(b, p)) continue;
                    Piece landed = drop(b, p);
                    if (landed == null) continue;
                    boolean covers = false;
                    for (int[] c : landed.cells()) {
                        if (c[0] == targetX && c[1] == targetY) { covers = true; break; }
                    }
                    if (!covers) continue;
                    double sc = -heightAfter(b, landed);
                    if (sc > bestScore) { bestScore = sc; best = new Place(landed); }
                }
            }
        }
        return best;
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

    private static int heightAfter(Board b, Piece landed) {
        Board copy = new Board();
        for (int y = -Board.HIDDEN; y < Board.ROWS; y++) {
            for (int x = 0; x < Board.COLS; x++) {
                if (b.isOccupied(x, y)) copy.set(x, y, b.isGarbage(x, y) ? PieceType.O : b.at(x, y));
            }
        }
        copy.place(landed);
        copy.clearLines();
        return stackHeight(copy);
    }

    private static int stackHeight(Board b) {
        for (int y = Board.ROWS - 1; y >= -Board.HIDDEN; y--) {
            for (int x = 0; x < Board.COLS; x++) {
                if (b.isOccupied(x, y)) return Board.ROWS - y;
            }
        }
        return 0;
    }

    private static PieceType[] pseudoSequence(int seed) {
        PieceType[] all = PieceType.values();
        PieceType[] out = new PieceType[300];
        java.util.Random r = new java.util.Random(seed * 104729L + 7);
        for (int i = 0; i < out.length; i++) out[i] = all[r.nextInt(all.length)];
        return out;
    }

    private record Place(Piece piece) { }

    private record Result(boolean won, int pieces, int maxHeight, int garbageRows) { }

    private EndgameDigProbe() { }
}
