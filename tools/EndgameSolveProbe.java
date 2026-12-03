package game;

/**
 * 残局可解性取证（纯棋盘模拟，不经过输入层）。
 *
 * <p>动机：{@code tools/EndgameProbe} 只证明「垃圾摆出来了、按垃圾色画」，
 * 没证明这局残局<b>清得完</b>。若洞位互相卡死，玩家面对的是根本过不去的关卡。
 *
 * <p>为什么绕开 {@code GameState}：方块旋转有 SRS 踢墙，走 {@code rotateCW()}
 * 时朝向/列位可能被修正，探针会落错列，测出来的是探针的 bug 而不是关卡的性质。
 * 这里直接在 {@link Board} 上枚举落点，只问一件事：<b>足够笨的贪心能不能清完</b>。
 * 贪心过得去 → 对人类有余量。
 *
 * <p>评估用副本占位，真实 {@code place}/{@code clearLines} 只作用于本局，
 * 这样垃圾标记（{@code garbage[]}）由 Board 自己维护，探针不重造那套逻辑。
 */
public final class EndgameSolveProbe {

    public static void main(String[] args) {
        int seeds = 5;
        int solved = 0;
        long totalPieces = 0;
        int worst = 0;

        int stage = args.length > 0 ? Integer.parseInt(args[0]) : 0;
        System.out.printf("残局第 %d 关：%d 行 / %d 空格%n", stage + 1,
                GameMode.endgameRows(stage), GameMode.endgameHoles(stage));

        for (int s = 0; s < seeds; s++) {
            R r = solveOne(s, stage);
            System.out.printf("种子 %d：%s  用块 %2d  剩余垃圾行 %d%n",
                    s, r.won ? "通关" : "未通关", r.pieces, r.garbageLeft);
            if (r.won) {
                solved++;
                totalPieces += r.pieces;
                worst = Math.max(worst, r.pieces);
            }
        }
        System.out.println("---");
        System.out.printf("通关 %d / %d，平均用块 %.1f，最多 %d%n",
                solved, seeds, solved == 0 ? 0.0 : (double) totalPieces / solved, worst);
    }

    private record R(boolean won, int pieces, int garbageLeft) {}

    /** 单局：固定算法、固定块序，结果只由残局种子决定，可复现。 */
    private static R solveOne(int seed, int stage) {
        Board b = new Board();
        java.util.Random garbageRnd = new java.util.Random(seed * 7919L + 13);
        b.seedGarbage(GameMode.endgameHolesPerRow(stage), garbageRnd);

        boolean verbose = seed == 0;
        PieceType[] seq = pseudoSequence(seed);
        int pieces = 0;
        // 8 行残局正常 40 块内清完，给到 200 足够；提前失败说明卡死
        for (PieceType t : seq) {
            Place best = pickBest(b, t);
            if (best == null) break;
            if (verbose && pieces < 8) {
                StringBuilder cs = new StringBuilder();
                for (int[] c : best.piece.cells()) cs.append("(").append(c[0]).append(",").append(c[1]).append(")");
                System.out.printf("  步%d %s rot=%d 落点%s%n", pieces + 1, t, best.piece.rot, cs);
            }
            b.place(best.piece);
            int cleared = b.clearLines();
            pieces++;
            if (verbose && pieces <= 8) {
                System.out.printf("     → 消 %d 行，垃圾行 %d%n", cleared, b.garbageRows());
            }
            if (b.garbageRows() == 0) {
                return new R(true, pieces, 0);
            }
            if (b.highestOccupiedRow() < 2) break;   // 顶到生成区，视为失败
        }
        return new R(false, pieces, b.garbageRows());
    }

    /** 固定的伪随机块序（7-bag 风格，但不依赖生产的随机器，保证可复现）。 */
    private static PieceType[] pseudoSequence(int seed) {
        PieceType[] all = PieceType.values();
        PieceType[] out = new PieceType[200];
        java.util.Random rnd = new java.util.Random(seed * 104729L + 7);
        int i = 0;
        while (i < out.length) {
            java.util.List<PieceType> bag = new java.util.ArrayList<>(java.util.List.of(all));
            java.util.Collections.shuffle(bag, rnd);
            for (PieceType t : bag) {
                if (i >= out.length) break;
                out[i++] = t;
            }
        }
        return out;
    }

    private record Place(Piece piece, double score) {}

    /** 枚举 4 朝向 × 全列，挑评分最高的落点。 */
    private static Place pickBest(Board b, PieceType type) {
        Place best = null;
        for (int rot = 0; rot < 4; rot++) {
            for (int x = -2; x <= Board.COLS; x++) {
                Piece p = new Piece(type, rot, x, 0);
                Piece landed = drop(b, p);
                if (landed == null) continue;
                double sc = evaluate(b, landed) + aimTopHole(b, landed);
                if (best == null || sc > best.score) {
                    best = new Place(landed, sc);
                }
            }
        }
        return best;
    }

    /** 垂直落到底；完全放不下返回 null。 */
    private static Piece drop(Board b, Piece p) {
        if (!b.fits(p)) return null;
        Piece it = p;
        while (true) {
            Piece next = it.moved(0, 1);
            if (!b.fits(next)) return it;
            it = next;
        }
    }

    /**
     * 评分：优先消掉<b>带垃圾</b>的行，其次少留洞、压低堆高。
     *
     * <p>「优先垃圾行」是关键：不加这条，贪心会把玩家自己拼的行消掉、垃圾纹丝不动
     * （实测 5 个种子 200 块后垃圾一行没少）。残局的唯一目标就是清垃圾。
     */
    private static double evaluate(Board b, Piece landed) {
        // 统一用**内部行号**（0..TOTAL_ROWS-1）计算，对外 y = 内部行 - HIDDEN。
        // 混用两者会整盘错位 2 行（隐藏区），评估就全是错的。
        boolean[][] occ = new boolean[Board.TOTAL_ROWS][Board.COLS];
        for (int inner = 0; inner < Board.TOTAL_ROWS; inner++) {
            for (int x = 0; x < Board.COLS; x++) {
                occ[inner][x] = b.isOccupied(x, inner - Board.HIDDEN);
            }
        }
        for (int[] c : landed.cells()) {
            int x = c[0], inner = c[1] + Board.HIDDEN;
            if (inner < 0 || inner >= Board.TOTAL_ROWS || x < 0 || x >= Board.COLS) {
                return Double.NEGATIVE_INFINITY;
            }
            if (occ[inner][x]) return Double.NEGATIVE_INFINITY;
            occ[inner][x] = true;
        }

        int fullRows = 0;
        int fullGarbageRows = 0;
        int holes = 0;
        int maxHeight = 0;
        for (int x = 0; x < Board.COLS; x++) {
            boolean seen = false;
            int height = 0;
            for (int inner = 0; inner < Board.TOTAL_ROWS; inner++) {
                if (occ[inner][x]) {
                    if (!seen) { seen = true; height = Board.TOTAL_ROWS - inner; }
                } else if (seen) {
                    holes++;
                }
            }
            maxHeight = Math.max(maxHeight, height);
        }
        for (int inner = 0; inner < Board.TOTAL_ROWS; inner++) {
            boolean full = true;
            for (int x = 0; x < Board.COLS; x++) {
                if (!occ[inner][x]) { full = false; break; }
            }
            if (!full) continue;
            fullRows++;
            // 这一满行里是否含垃圾格
            for (int x = 0; x < Board.COLS; x++) {
                if (b.isGarbage(x, inner - Board.HIDDEN)) { fullGarbageRows++; break; }
            }
        }

        return fullGarbageRows * 500.0 + fullRows * 100.0 - holes * 8.0 - maxHeight * 2.0;
    }

    /**
     * 决策性验证用：直接盯住「最上面那行垃圾的洞」，落点覆盖它就巨额加分。
     *
     * <p>这个策略对应人类玩家的正解直觉——最上行是唯一上方没被堵的洞，先把它填掉。
     * 若连它都清不完，说明残局在几何上无解，必须改 {@code seedGarbage}。
     */
    private static double aimTopHole(Board b, Piece landed) {
        int topRow = Integer.MAX_VALUE;
        for (int y = 0; y < Board.ROWS; y++) {
            for (int x = 0; x < Board.COLS; x++) {
                if (b.isGarbage(x, y)) { topRow = Math.min(topRow, y); break; }
            }
        }
        if (topRow == Integer.MAX_VALUE) return 0;
        int hole = -1;
        for (int x = 0; x < Board.COLS; x++) {
            if (!b.isGarbage(x, topRow)) { hole = x; break; }
        }
        if (hole < 0) return 0;
        for (int[] c : landed.cells()) {
            if (c[0] == hole && c[1] == topRow) return 10_000;
        }
        return 0;
    }

    private EndgameSolveProbe() {}
}
