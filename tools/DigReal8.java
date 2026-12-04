package game;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 8 关候选阶梯的<b>真实对局</b>通关率探针。
 *
 * <p>为什么不能只用 {@link DigLadder8}：那是「方块全是竖直 I」的理想上界，真实对局会混入
 * S/Z/L 等方块，实际难度明显更高。选关卡必须看真实数据，否则会把关卡做成劝退关
 * （早前 8 行单关在理想模型里还有数字，真实对局 0/30 通关就是这么来的）。
 *
 * <p>复用 {@link EndgameSolveProbe} 的模型：真实 {@link Board} + 贪心策略（优先消带垃圾的行、
 * 盯最上行洞位），块序用固定伪随机 7-bag，同一配置同一批种子结果可复现。
 */
public final class DigReal8 {

    private static final int SEEDS = 60;

    /** 待测阶梯：数组下标 0 = 最底一行，值 = 该行洞数。 */
    private static final int[][] CANDIDATES = {
            // 最终 8 关阶梯（与 GameMode.ENDGAME_STAGE_HOLES 一一对应），复验注释里的通关率
            {1, 1, 1},
            {1, 1, 1, 1},
            {1, 1, 1, 1, 1},
            {1, 1, 1, 1, 2},
            {1, 1, 2, 2},
            {1, 1, 1, 1, 1, 1},
            {1, 1, 1, 1, 1, 1, 1},
            {1, 1, 1, 1, 2, 2},
    };

    public static void main(String[] args) {
        System.out.printf("真实 Board + 贪心，每配置 %d 个种子%n", SEEDS);
        System.out.printf("%-28s%-8s%s%n", "铺法(底→顶)", "行/空格", "真实通关率");
        for (int[] pat : CANDIDATES) {
            int space = 0;
            for (int k : pat) space += k;
            int ok = 0;
            for (int seed = 0; seed < SEEDS; seed++) {
                if (solveOne(seed, pat)) ok++;
            }
            System.out.printf("%-28s%-8s%3d%% (%d/%d)%n",
                    label(pat), pat.length + "/" + space, ok * 100 / SEEDS, ok, SEEDS);
        }
    }

    private static String label(int[] pat) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pat.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(pat[i]);
        }
        return sb.toString();
    }

    private static boolean solveOne(int seed, int[] pat) {
        Board b = new Board();
        b.seedGarbage(pat, new Random(seed * 7919L + 13));

        PieceType[] seq = pseudoSequence(seed);
        int pieces = 0;
        for (PieceType t : seq) {
            Place best = pickBest(b, t);
            if (best == null) return false;
            b.place(best.piece);
            b.clearLines();
            pieces++;
            if (b.garbageRows() == 0) return true;
            if (b.highestOccupiedRow() < 2) return false;   // 顶到生成区视为失败
            if (pieces >= 200) return false;
        }
        return b.garbageRows() == 0;
    }

    private static PieceType[] pseudoSequence(int seed) {
        PieceType[] all = PieceType.values();
        PieceType[] out = new PieceType[200];
        Random rnd = new Random(seed * 104729L + 7);
        int i = 0;
        while (i < out.length) {
            List<PieceType> bag = new ArrayList<>(List.of(all));
            java.util.Collections.shuffle(bag, rnd);
            for (PieceType t : bag) {
                if (i >= out.length) break;
                out[i++] = t;
            }
        }
        return out;
    }

    private record Place(Piece piece, double score) {}

    private static Place pickBest(Board b, PieceType type) {
        Place best = null;
        for (int rot = 0; rot < 4; rot++) {
            for (int x = -2; x <= Board.COLS; x++) {
                Piece p = new Piece(type, rot, x, 0);
                Piece landed = drop(b, p);
                if (landed == null) continue;
                double sc = evaluate(b, landed) + aimTopHole(b, landed);
                if (best == null || sc > best.score) best = new Place(landed, sc);
            }
        }
        return best;
    }

    private static Piece drop(Board b, Piece p) {
        if (!b.fits(p)) return null;
        Piece it = p;
        while (true) {
            Piece next = it.moved(0, 1);
            if (!b.fits(next)) return it;
            it = next;
        }
    }

    private static double evaluate(Board b, Piece landed) {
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
            for (int x = 0; x < Board.COLS; x++) {
                if (b.isGarbage(x, inner - Board.HIDDEN)) { fullGarbageRows++; break; }
            }
        }
        return fullGarbageRows * 500.0 + fullRows * 100.0 - holes * 8.0 - maxHeight * 2.0;
    }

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

    private DigReal8() {}
}
