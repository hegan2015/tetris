package game;

/**
 * 残局几何诊断：打印垃圾布局与逐步落点，定位「为什么垃圾行清不掉」。
 *
 * <p>只回答一个问题：每行垃圾只有一个洞，而相邻行洞列又被刻意错开，
 * 那么最底几行的洞是否<b>在几何上永远填不到</b>（被上一行垃圾盖住）。
 * 若是，残局开局就是死局，需要改 {@link Board#seedGarbage} 的洞位策略。
 */
public final class EndgameDiag {

    public static void main(String[] args) {
        Board b = new Board();
        b.seedGarbage(8, new java.util.Random(13));

        System.out.println("=== 开局垃圾布局（. 空 / # 垃圾 / O 洞）===");
        for (int y = 0; y < Board.ROWS; y++) {
            StringBuilder sb = new StringBuilder();
            for (int x = 0; x < Board.COLS; x++) {
                if (!Board.inBounds(x, y)) { sb.append('?'); continue; }
                if (b.isGarbage(x, y)) sb.append('#');
                else if (b.isOccupied(x, y)) sb.append('*');
                else sb.append('.');
            }
            System.out.printf("y=%2d %s%n", y, sb);
        }

        int[] holes = new int[Board.ROWS];
        java.util.Arrays.fill(holes, -1);

        System.out.println("\n=== 每行洞列与「上方是否被堵」===");
        for (int y = Board.ROWS - 1; y >= Board.ROWS - 8; y--) {
            int hole = -1;
            int filled = 0;
            for (int x = 0; x < Board.COLS; x++) {
                if (b.isGarbage(x, y)) filled++;
                else hole = x;
            }
            boolean blockedAbove = y - 1 >= 0 && b.isGarbage(hole, y - 1);
            System.out.printf("y=%2d 洞列=%2d 已填=%2d 上方(洞列 y-1)=%s%n",
                    y, hole, filled, blockedAbove ? "被垃圾堵住" : "空(可填)");
        }
    }

    private EndgameDiag() {}
}
