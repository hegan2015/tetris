package game;

import java.util.Arrays;
import java.util.Random;

/**
 * 设计依据探针：量「每行洞数 k」与「行数」组合对通关率的影响。
 *
 * <p>为什么必须实测：洞多一个，玩家要填的格子也多一个，直觉上更难；但洞多也意味着
 * 一行里有更多空位可伸手，理论上可能更容易。方向搞反了就会做出「关数越大越简单」的残局。
 *
 * <p>模型：理想上界＝方块全是竖直 I（残渣只占单列，已由 DigDebug2 证实其他块会横跨两列），
 * 策略＝每次填最上行垃圾的洞。真实对局混入其他块只会更难，故这里算的是乐观上界。
 *
 * <p>洞列约束沿用现设计：相邻两行的洞列不重复（防一根竖 I 串清多行）。
 */
public final class DigHoles {

    private static final int COLS = 10;
    private static final int ROWS = 20;
    private static final int TRIALS = 200;
    /** 竖直 I 的预算：远超任何可行解所需，用于兜底防死循环。 */
    private static final int PIECE_BUDGET = 400;

    public static void main(String[] args) {
        System.out.println("理想全竖直 I，相邻行洞列不重复，" + TRIALS + " 次随机铺法");
        System.out.printf("%-8s", "行数\\洞数");
        for (int k = 1; k <= 4; k++) {
            System.out.printf("%10d洞", k);
        }
        System.out.println();
        for (int rows = 2; rows <= 6; rows++) {
            System.out.printf("%-8d", rows);
            for (int k = 1; k <= 4; k++) {
                int ok = 0;
                for (int seed = 0; seed < TRIALS; seed++) {
                    if (solve(rows, k, seed)) ok++;
                }
                System.out.printf("%10d%%", ok * 100 / TRIALS);
            }
            System.out.println();
        }
    }

    private static boolean solve(int rows, int k, int seed) {
        Random rnd = new Random(seed * 7919L + rows * 131L + k);
        boolean[][] occ = new boolean[ROWS][COLS];
        boolean[][] gar = new boolean[ROWS][COLS];
        int[] prevHoles = new int[0];

        for (int i = 0; i < rows; i++) {
            int y = ROWS - 1 - i;
            int[] holes = pickHoles(rnd, k, prevHoles);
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
                if (gar[top][x] || occ[top][x]) continue;   // 只看最上行的洞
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
        // 列不够时（k 大、上一行占满）放宽约束补齐
        for (int c = 0; n < k && c < COLS; c++) {
            boolean used = false;
            for (int i = 0; i < n; i++) {
                if (out[i] == c) { used = true; break; }
            }
            if (!used) out[n++] = c;
        }
        return out;
    }

    /** 在列 x 投一枚竖直 I；落下合法则落位返回 true。 */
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
