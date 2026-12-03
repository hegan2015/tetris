package game;

/** 诊断：残局第一块为何找不到「覆盖顶行洞列」的落点。 */
public final class DigDebug {
    public static void main(String[] args) {
        Board b = new Board();
        b.seedGarbage(8, new java.util.Random(0 * 7919L + 13));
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
        System.out.println("topRow=" + topRow + " holeCol=" + holeCol);

        PieceType t = PieceType.I;
        int coverCount = 0, legalCount = 0;
        for (int rot = 0; rot < 4; rot++) {
            for (int x = -4; x < Board.COLS + 4; x++) {
                for (int y = -Board.HIDDEN; y < Board.ROWS; y++) {
                    Piece p = new Piece(t, rot, x, y);
                    if (!legal(b, p)) continue;
                    legalCount++;
                    Piece landed = drop(b, p);
                    boolean covers = false;
                    for (int[] c : landed.cells()) {
                        if (c[0] == holeCol && c[1] == topRow) { covers = true; break; }
                    }
                    if (covers) {
                        coverCount++;
                        if (coverCount <= 3) {
                            System.out.println("  落点 rot=" + rot + " x=" + x + " y=" + y
                                    + " -> land(" + landed.x + "," + landed.y + ")");
                        }
                    }
                }
            }
        }
        System.out.println("legal 落点数=" + legalCount + " 覆盖洞列落点数=" + coverCount);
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
