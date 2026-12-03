package game;

import java.util.Arrays;
import java.util.Random;

/**
 * 关卡阶梯探针：量「行数 + 每行洞数模式」组合的通关率，用于定残局关卡表。
 *
 * <p>需求：关数越大，空格越多、难度越高。空格通过"每行洞数"体现，所以关卡表
 * 不能只加行数，还得加洞数。但加洞的难度是断崖式的（4 行 1 洞 65% → 4 行 2 洞 10%），
 * 直接每关加洞会把后几关做成劝退关。故这里测「混合模式」：部分行 1 洞、部分行 2 洞，
 * 让难度能细粒度爬升。
 *
 * <p>模型与 {@link DigHoles} 一致：理想上界＝方块全是竖直 I，策略＝每次填最上行垃圾的洞。
 * 真实对局混入其他块只会更难，故表中数值是乐观上界，选关卡时当作相对难度排序用。
 */
public final class DigLadder {

    private static final int COLS = 10;
    private static final int ROWS = 20;
    private static final int TRIALS = 200;
    private static final int PIECE_BUDGET = 400;

    public static void main(String[] args) {
        System.out.println("理想全竖直 I，相邻行洞列不重复，" + TRIALS + " 次随机铺法");
        System.out.printf("%-34s%s%n", "行数·每行洞数(底→顶)", "通关率");
        for (int[] pat : CANDIDATES) {
            int ok = 0;
            for (int seed = 0; seed < TRIALS; seed++) {
                if (solve(pat, seed)) ok++;
            }
            System.out.printf("%-34s%6d%%%n", label(pat), ok * 100 / TRIALS);
        }
    }

    /** 候选铺法：数组下标 0 = 最底一行，值 = 该行洞数。 */
    private static final int[][] CANDIDATES = {
            {1, 1},
            {2, 1, 1, 1, 1},
            {1, 1, 1, 1, 2},
            {1, 1, 2, 1, 1},
            {1, 1, 1, 2, 1},
            {1, 1, 1, 1, 1, 2},
            {1, 1, 1, 1, 1, 1, 2},
            {2, 2},
            {1, 1, 1},
            {1, 1, 1, 1},
            {1, 1, 1, 1, 1},
            {1, 1, 1, 1, 1, 1},
            {1, 1, 1, 1, 1, 1, 1},
            {1, 1, 1, 1, 1, 1, 1, 1},
            {1, 1, 2},
            {1, 1, 1, 2},
            {1, 1, 1, 1, 2},
            {1, 1, 1, 1, 1, 2},
            {1, 1, 1, 1, 2, 2},
            {1, 1, 1, 2, 2},
            {1, 1, 2, 2},
            {1, 1, 1, 1, 2, 2},
            {1, 1, 2, 2, 2, 2},
            {2, 2, 2},
            {2, 2, 2, 2},
            {2, 2, 2, 2, 2},
            {3, 3, 3},
            {1, 2, 3},
            {1, 2, 2, 3},
    };

    private static String label(int[] pat) {
        StringBuilder sb = new StringBuilder();
        sb.append(pat.length).append(" 行 ");
        for (int i = 0; i < pat.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(pat[i]);
        }
        return sb.toString();
    }

    private static boolean solve(int[] pat, int seed) {
        Random rnd = new Random(seed * 7919L + Arrays.hashCode(pat));
        boolean[][] occ = new boolean[ROWS][COLS];
        boolean[][] gar = new boolean[ROWS][COLS];
        int[] prevHoles = new int[0];

        for (int i = 0; i < pat.length; i++) {
            int y = ROWS - 1 - i;
            int[] holes = pickHoles(rnd, pat[i], prevHoles);
            prevHoles = holes;
            for (int x = 0; x < COLS; x++) {
                occ[y][x] = true;
                gar[y][x] = true;
            }
            for (int h : holes) {
                occ[y][h] = false;
                gar[y][h] = false;
            }
        }

        int budget = PIECE_BUDGET;
        while (garbageRows(gar) > 0) {
            int top = topGarbageRow(gar);
            if (top < 0) break;
            boolean progressed = false;
            for (int x = 0; x < COLS; x++) {
                if (gar[top][x] || occ[top][x]) continue;
                if (dropVerticalI(occ, gar, x)) { progressed = true; break; }
            }
            if (!progressed) return false;
            clearFull(occ, gar);
            if (--budget <= 0) return false;
        }
        return garbageRows(gar) == 0;
    }

    private static int[] pickHoles(Random rnd, int k, int[] prev) {
        int[] pool = new int[COLS];
        for (int i = 0; i < COLS; i++) pool[i] = i;
        for (int i = COLS - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = pool[i];
            pool[i] = pool[j];
            pool[j] = t;
        }
        int[] out = new int[k];
        int n = 0;
        for (int c : pool) {
            if (n == k) break;
            boolean clash = false;
            for (int p : prev) {
                if (p == c) { clash = true; break; }
            }
            if (!clash) out[n++] = c;
        }
        for (int c = 0; n < k && c < COLS; c++) {
            boolean used = false;
            for (int i = 0; i < n; i++) {
                if (out[i] == c) { used = true; break; }
            }
            if (!used) out[n++] = c;
        }
        return out;
    }

    private static boolean dropVerticalI(boolean[][] occ, boolean[][] gar, int x) {
        int y = -4;
        while (y + 4 < ROWS && !occ[y + 4][x]) y++;
        if (y + 3 < 0) return false;
        for (int i = 0; i < 4; i++) {
            int yy = y + i;
            if (yy < 0) continue;
            if (occ[yy][x]) return false;
            occ[yy][x] = true;
            gar[yy][x] = false;
        }
        return true;
    }

    private static void clearFull(boolean[][] occ, boolean[][] gar) {
        for (int y = ROWS - 1; y >= 0; y--) {
            boolean full = true;
            for (int x = 0; x < COLS; x++) {
                if (!occ[y][x]) { full = false; break; }
            }
            if (!full) continue;
            for (int yy = y; yy > 0; yy--) {
                System.arraycopy(occ[yy - 1], 0, occ[yy], 0, COLS);
                System.arraycopy(gar[yy - 1], 0, gar[yy], 0, COLS);
            }
            Arrays.fill(occ[0], false);
            Arrays.fill(gar[0], false);
            y++;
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
