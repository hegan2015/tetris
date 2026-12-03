package game;

/**
 * 一个已定位的方块：类型 + 朝向 + 包围盒左上角坐标。
 *
 * <p>不可变。移动与旋转都返回新实例。这样做的代价是每次操作分配一个小对象
 * （JVM 的标量替换通常能消掉），换来的是：任何状态快照都天然安全，
 * Ghost 计算、自测构造、预览都不需要额外的拷贝逻辑。
 */
public final class Piece {

    public final PieceType type;
    public final int rot;   // 0..3
    public final int x;     // 包围盒左上角，棋盘列
    public final int y;     // 包围盒左上角，棋盘行（向下为正）

    public Piece(PieceType type, int rot, int x, int y) {
        this.type = type;
        this.rot = ((rot % 4) + 4) % 4;
        this.x = x;
        this.y = y;
    }

    /**
     * 出生位置：所有方块包围盒左上角放在第 3 列、第 -HIDDEN 行。
     *
     * <p>包围盒整体落在可见区上方（隐藏缓冲行）里，再靠重力落进来。
     * 这正是商业版的表现：玩家看不到方块"凭空出现在可见区顶部"，
     * 只会看到它从顶部边缘滑入。
     */
    public static Piece spawn(PieceType type) {
        return new Piece(type, 0, 3, -Board.HIDDEN);
    }

    /** 该方块在棋盘上占据的格子坐标，返回 {x, y} 数组。 */
    public int[][] cells() {
        int[][] shape = type.cells(rot);
        int[][] out = new int[4][2];
        for (int i = 0; i < 4; i++) {
            out[i][0] = x + shape[i][0];
            out[i][1] = y + shape[i][1];
        }
        return out;
    }

    public Piece moved(int dx, int dy) {
        return new Piece(type, rot, x + dx, y + dy);
    }

    public Piece rotated(int newRot) {
        return new Piece(type, newRot, x, y);
    }

    /** 是否完全位于可见区上方（用于 Lock Out 判定）。 */
    public boolean isAboveVisibleArea() {
        for (int[] cell : cells()) {
            if (cell[1] >= 0) return false;
        }
        return true;
    }

    @Override
    public String toString() {
        return type + "@(" + x + "," + y + ")rot" + rot;
    }
}
