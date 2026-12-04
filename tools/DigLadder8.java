package game;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * 8 关阶梯探针：枚举「行数 × 每行洞数」的所有铺法，按<b>总空格数</b>分组，
 * 对每组取通关率最高的那种铺法，用来检验「空格总数」能不能继续当 8 关的难度轴。
 *
 * <p>为什么要这个问题：4 关的难度轴是空格总数 3→4→5→6，严格递增。要扩到 8 关就得问
 * 「空格 7、8、9、10 还分得出高低吗」，以及「空格多一点是否一定更难」。若同组内最高
 * 通关率不随空格数单调下降，空格数就不是可靠难度轴，8 关得换轴。
 *
 * <p>模型与 {@link DigLadder} 完全一致：理想上界＝方块全是竖直 I，策略＝每次填最上行垃圾的洞。
 * 数值是乐观上界，只用于相对排序。
 */
public final class DigLadder8 {

    private static final int COLS = 10;
    private static final int ROWS = 20;
    private static final int TRIALS = 100;
    private static final int PIECE_BUDGET = 400;
    /** 枚举范围：行数与每行洞数上限。k > 5 时相邻行非重叠排不开（需 2k ≤ 10），会走兜底。 */
    private static final int MAX_ROWS = 7;
    private static final int MAX_HOLES_PER_ROW = 3;

    public static void main(String[] args) {
        // 按空格数聚合：key = 总空格数，value = 该组通关率最高的铺法及其比率
        int maxSpace = MAX_ROWS * MAX_HOLES_PER_ROW;
        int[] best = new int[maxSpace + 1];
        int[][] bestPat = new int[maxSpace + 1][];
        Arrays.fill(best, -1);

        List<int[]> pats = new ArrayList<>();
        enumerate(new int[MAX_ROWS], 0, pats);

        System.out.println("枚举铺法数 = " + pats.size() + "，每铺法 " + TRIALS + " 次随机铺法");
        for (int[] pat : pats) {
            int space = 0;
            for (int k : pat) space += k;
            if (space > maxSpace) continue;
            int ok = 0;
            for (int seed = 0; seed < TRIALS; seed++) {
                if (solve(pat, seed)) ok++;
            }
            int rate = ok * 100 / TRIALS;
            if (rate > best[space]) {
                best[space] = rate;
                bestPat[space] = pat.clone();
            }
        }

        System.out.printf("%-6s%-26s%s%n", "空格数", "该空格数下最易铺法", "通关率");
        for (int s = 0; s <= maxSpace; s++) {
            if (best[s] < 0) continue;
            System.out.printf("%-6d%-26s%6d%%%n", s, label(bestPat[s]), best[s]);
        }
    }

    /** 枚举所有「行数 2..MAX_ROWS、每行 1..MAX_HOLES_PER_ROW」的铺法。 */
    private static void enumerate(int[] buf, int pos, List<int[]> out) {
        if (pos >= 2) out.add(Arrays.copyOf(buf, pos));
        if (pos == MAX_ROWS) return;
        for (int k = 1; k <= MAX_HOLES_PER_ROW; k++) {
            buf[pos] = k;
            enumerate(buf, pos + 1, out);
        }
    }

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
        int outN = Math.min(k, COLS);
        int[] out = new int[outN];
        int n = 0;
        for (int c : pool) {
            if (n == outN) break;
            boolean clash = false;
            for (int p : prev) {
                if (p == c) { clash = true; break; }
            }
            if (!clash) out[n++] = c;
        }
        for (int c = 0; c < COLS && n < outN; c++) {
            boolean used = false;
            for (int i = 0; i < n; i++) {
                if (out[i] == c) { used = true; break; }
            }
            if (!used) out[n++] = c;
        }
        return out;
    }

    /**
     * 竖直 I 从顶自由下落：落到不能再落后，若所占 4 格全空则放下并返回 true。
     *
     * <p>必须是「真实下落」而不是「填满整列空位」——后者等于无限长 I，任何洞列都能填，
     * 通关率会假性地接近 100%（本人第一版就踩了这个坑）。
     */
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

    private static int garbageRows(boolean[][] gar) {
        int n = 0;
        for (boolean[] row : gar) {
            for (boolean c : row) {
                if (c) { n++; break; }
            }
        }
        return n;
    }

    private static int topGarbageRow(boolean[][] gar) {
        for (int y = 0; y < ROWS; y++) {
            for (int x = 0; x < COLS; x++) {
                if (gar[y][x]) return y;
            }
        }
        return -1;
    }

    private static void clearFull(boolean[][] occ, boolean[][] gar) {
        for (int y = ROWS - 1; y >= 0; y--) {
            boolean full = true;
            for (int x = 0; x < COLS; x++) {
                if (!occ[y][x]) { full = false; break; }
            }
            if (full) {
                for (int yy = y; yy > 0; yy--) {
                    System.arraycopy(occ[yy - 1], 0, occ[yy], 0, COLS);
                    System.arraycopy(gar[yy - 1], 0, gar[yy], 0, COLS);
                }
                Arrays.fill(occ[0], false);
                Arrays.fill(gar[0], false);
                y++;
            }
        }
    }
}
