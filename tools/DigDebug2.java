package game;

/** 诊断：每种方块是否存在「覆盖顶行洞列」的落点。 */
public final class DigDebug2 {
    public static void main(String[] args) {
        for (PieceType t : PieceType.values()) {
            int total = 0;
            for (int seed = 0; seed < 10; seed++) {
                Board b = new Board();
                b.seedGarbage(8, new java.util.Random(seed * 7919L + 13));
                int topRow = -1, holeCol = -1;
                for (int y = 0; y < Board.ROWS; y++) {
                    boolean any = false;
                    for (int x = 0; x < Board.COLS; x++) {
                        if (b.isGarbage(x, y)) { any = true; break; }
                    }
                    if (any) { topRow = y; break; }
                }
                for (int x = 0; x < Board.COLS; x++) {
                    if (!b.isOccupied(x, topRow)) { holeCol = x; break; }
                }
                if (hasCover(b, t, holeCol, topRow)) total++;
            }
            System.out.println(t + " 可覆盖种子数=" + total + "/10");
        }
    }

    private static boolean hasCover(Board b, PieceType t, int hx, int hy) {
        for (int rot = 0; rot < 4; rot++) {
            for (int x = -4; x < Board.COLS + 4; x++) {
                for (int y = -Board.HIDDEN; y < Board.ROWS; y++) {
                    Piece p = new Piece(t, rot, x, y);
                    if (!legal(b, p)) continue;
                    Piece landed = drop(b, p);
                    for (int[] c : landed.cells()) {
                        if (c[0] == hx && c[1] == hy) return true;
                    }
                }
            }
        }
        return false;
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
