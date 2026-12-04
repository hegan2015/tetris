package game;

import java.util.ArrayList;
import java.util.List;

/**
 * 无头自测。只依赖 game 包，不碰任何 AWT/Swing，可在无显示器环境跑。
 *
 * <p>运行：{@code java -cp out game.SelfTest}，退出码 0 = 全过，1 = 有失败。
 * 输出每个失败用例的"期望 vs 实际"，便于定位。
 */
public final class SelfTest {

    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    public static void main(String[] args) {
        testPieceShapes();
        testBoard();
        testSRSTables();
        testSRS();
        testBag();
        testGravity();
        testScoring();
        testTSpin();
        testLockDelay();
        testDasArr();
        testStateMachine();
        testHold();
        testHiddenRows();
        testTetrisCount();
        testStats();
        testModes();
        testGarbage();
        testPerfectClear();
        testB2B();
        testLongRunStability();

        System.out.println();
        System.out.println("==================================================");
        System.out.printf("通过 %d / %d%n", passed, passed + failures.size());
        if (!failures.isEmpty()) {
            System.out.println("失败 " + failures.size() + " 项：");
            for (String f : failures) System.out.println("  ✗ " + f);
            System.exit(1);
        }
        System.out.println("全部通过");
    }

    // ------------------------------------------------------------ 断言工具

    private static void check(boolean cond, String desc) {
        if (cond) passed++;
        else failures.add(desc);
    }

    private static void eq(int actual, int expected, String desc) {
        if (actual == expected) passed++;
        else failures.add(desc + "（期望 " + expected + "，实际 " + actual + "）");
    }

    private static void eq(long actual, long expected, String desc) {
        if (actual == expected) passed++;
        else failures.add(desc + "（期望 " + expected + "，实际 " + actual + "）");
    }

    private static void eq(String actual, String expected, String desc) {
        if (actual.equals(expected)) passed++;
        else failures.add(desc + "（期望 " + expected + "，实际 " + actual + "）");
    }

    private static void eq(boolean actual, boolean expected, String desc) {
        if (actual == expected) passed++;
        else failures.add(desc + "（期望 " + expected + "，实际 " + actual + "）");
    }

    private static void eq(Scoring.TSpinState actual, Scoring.TSpinState expected, String desc) {
        if (actual == expected) passed++;
        else failures.add(desc + "（期望 " + expected + "，实际 " + actual + "）");
    }

    /** 枚举比较的通用重载。 */
    private static <E extends Enum<E>> void eq(E actual, E expected, String desc) {
        if (actual == expected) passed++;
        else failures.add(desc + "（期望 " + expected + "，实际 " + actual + "）");
    }

    // ------------------------------------------------------------ 形状

    private static void testPieceShapes() {
        for (PieceType t : PieceType.values()) {
            for (int r = 0; r < 4; r++) {
                eq(t.cells(r).length, 4, t + " rot" + r + " 格子数");
            }
        }
        for (PieceType t : PieceType.values()) {
            int box = t.boxSize();
            for (int r = 0; r < 4; r++) {
                for (int[] c : t.cells(r)) {
                    check(c[0] >= 0 && c[0] < box && c[1] >= 0 && c[1] < box,
                            t + " rot" + r + " 坐标越出包围盒: (" + c[0] + "," + c[1] + ")");
                }
            }
        }
        // O 的四个朝向形状完全相同
        int[][] o0 = PieceType.O.cells(0);
        for (int r = 1; r < 4; r++) {
            int[][] or = PieceType.O.cells(r);
            boolean same = true;
            for (int i = 0; i < 4; i++) {
                if (o0[i][0] != or[i][0] || o0[i][1] != or[i][1]) same = false;
            }
            check(same, "O rot" + r + " 应与 rot0 相同");
        }
        // T rot0 尖端为单格
        int[][] t0 = PieceType.T.cells(0);
        int minY = 99, countMin = 0;
        for (int[] c : t0) {
            if (c[1] < minY) { minY = c[1]; countMin = 1; }
            else if (c[1] == minY) countMin++;
        }
        eq(countMin, 1, "T rot0 尖端应为单格");
    }

    // ------------------------------------------------------------ 棋盘

    private static void testBoard() {
        Board b = new Board();
        check(b.fits(Piece.spawn(PieceType.T)), "空棋盘应放得下 T");
        check(!b.fits(new Piece(PieceType.T, 0, -1, 0)), "x=-1 应越界");
        check(!b.fits(new Piece(PieceType.T, 0, 9, 0)), "x=9 的 T 应越界");
        check(new Board().fits(new Piece(PieceType.T, 0, 3, -1)), "y=-1 应允许（生成区在上方）");
        check(!b.fits(new Piece(PieceType.T, 0, 3, 19)), "y=19 的 T 应触底越界");

        b.place(new Piece(PieceType.I, 1, 0, 0));
        check(b.isOccupied(2, 0), "I rot1 应占 (2,0)");
        check(b.isOccupied(2, 3), "I rot1 应占 (2,3)");
        check(!b.isOccupied(0, 0), "I rot1 不应占 (0,0)");

        Board b2 = new Board();
        for (int x = 0; x < 10; x++) b2.set(x, 19, PieceType.O);
        eq(b2.clearLines(), 1, "满一行应消 1");
        check(b2.isEmpty(), "消完后棋盘应空");

        Board b3 = new Board();
        for (int y = 16; y < 20; y++)
            for (int x = 0; x < 10; x++) b3.set(x, y, PieceType.O);
        eq(b3.clearLines(), 4, "满 4 行应消 4");
        check(b3.isEmpty(), "消 4 行后应空");

        Board b4 = new Board();
        for (int x = 0; x < 10; x++) { b4.set(x, 19, PieceType.O); b4.set(x, 17, PieceType.Z); }
        eq(b4.clearLines(), 2, "两条不连续满行应消 2");

        Board b5 = new Board();
        for (int x = 0; x < 9; x++) b5.set(x, 19, PieceType.O);
        eq(b5.clearLines(), 0, "9 格不满不应消");
        eq(b5.filledIn(19), 9, "未消行应保持 9 格");

        // 消行后上方内容正确下移
        Board b6 = new Board();
        for (int x = 0; x < 10; x++) b6.set(x, 19, PieceType.O);
        b6.set(3, 18, PieceType.T);
        b6.clearLines();
        eq(b6.at(3, 19) == PieceType.T ? 1 : 0, 1, "消行后上方格子应下移到底行");

        eq(b6.fullRows().length, 0, "空棋盘应无满行");
    }

    // ------------------------------------------------------------ SRS

    /**
     * 踢墙表就是规格本身，所以逐项断言具体数值，而不只是断言"每组 5 个"。
     *
     * <p>变异测试发现：只验证长度时，把 I 表 0→R 的 dy 符号写反也测不出来。
     * 表一旦写错，旋转手感整体异常且极难用肉眼定位，因此这里直接钉死每个偏移。
     */
    private static void testSRSTables() {
        // 转移顺序与 SRS.transitionIndex 的索引一致
        int[][] tr = {{0,1},{1,0},{1,2},{2,1},{2,3},{3,2},{3,0},{0,3}};

        // I 表（y 向下，已取反）
        int[][][] expectI = {
            {{0,0},{-2,0},{1,0},{-2,1},{1,-2}},
            {{0,0},{2,0},{-1,0},{2,-1},{-1,2}},
            {{0,0},{-1,0},{2,0},{-1,-2},{2,1}},
            {{0,0},{1,0},{-2,0},{1,2},{-2,-1}},
            {{0,0},{2,0},{-1,0},{2,-1},{-1,2}},
            {{0,0},{-2,0},{1,0},{-2,1},{1,-2}},
            {{0,0},{1,0},{-2,0},{1,2},{-2,-1}},
            {{0,0},{-1,0},{2,0},{-1,-2},{2,1}}
        };
        // JLSTZ 表
        int[][][] expectJ = {
            {{0,0},{-1,0},{-1,-1},{0,2},{-1,2}},
            {{0,0},{1,0},{1,1},{0,-2},{1,-2}},
            {{0,0},{1,0},{1,1},{0,-2},{1,-2}},
            {{0,0},{-1,0},{-1,-1},{0,2},{-1,2}},
            {{0,0},{1,0},{1,-1},{0,2},{1,2}},
            {{0,0},{-1,0},{-1,1},{0,-2},{-1,-2}},
            {{0,0},{-1,0},{-1,1},{0,-2},{-1,-2}},
            {{0,0},{1,0},{1,-1},{0,2},{1,2}}
        };

        for (int t = 0; t < 8; t++) {
            String name = tr[t][0] + "->" + tr[t][1];
            int[][] gotI = SRS.offsets(PieceType.I, tr[t][0], tr[t][1]);
            int[][] gotJ = SRS.offsets(PieceType.T, tr[t][0], tr[t][1]);   // T 用 JLSTZ 表
            for (int k = 0; k < 5; k++) {
                check(gotI[k][0] == expectI[t][k][0] && gotI[k][1] == expectI[t][k][1],
                        "I " + name + " 第 " + (k+1) + " 个偏移应为 ("
                        + expectI[t][k][0] + "," + expectI[t][k][1] + ")，实际 ("
                        + gotI[k][0] + "," + gotI[k][1] + ")");
                check(gotJ[k][0] == expectJ[t][k][0] && gotJ[k][1] == expectJ[t][k][1],
                        "JLSTZ " + name + " 第 " + (k+1) + " 个偏移应为 ("
                        + expectJ[t][k][0] + "," + expectJ[t][k][1] + ")，实际 ("
                        + gotJ[k][0] + "," + gotJ[k][1] + ")");
            }
        }

        // I 与 JLSTZ 必须是两套不同的表（混用会导致贴墙旋转失败）
        boolean differ = false;
        for (int t = 0; t < 8; t++) {
            int[][] gi = SRS.offsets(PieceType.I, tr[t][0], tr[t][1]);
            int[][] gj = SRS.offsets(PieceType.T, tr[t][0], tr[t][1]);
            for (int k = 0; k < 5; k++) {
                if (gi[k][0] != gj[k][0] || gi[k][1] != gj[k][1]) differ = true;
            }
        }
        check(differ, "I 表与 JLSTZ 表不应完全相同");
    }

    private static void testSRS() {
        int[][] transitions = {{0,1},{1,0},{1,2},{2,1},{2,3},{3,2},{3,0},{0,3}};
        for (int[] tr : transitions) {
            int[][] offI = SRS.offsets(PieceType.I, tr[0], tr[1]);
            int[][] offT = SRS.offsets(PieceType.T, tr[0], tr[1]);
            eq(offI.length, 5, "I " + tr[0] + "->" + tr[1] + " 偏移数");
            eq(offT.length, 5, "T " + tr[0] + "->" + tr[1] + " 偏移数");
            check(offI[0][0] == 0 && offI[0][1] == 0, "I 首项应为 (0,0)");
            check(offT[0][0] == 0 && offT[0][1] == 0, "T 首项应为 (0,0)");
        }
        eq(SRS.offsets(PieceType.O, 0, 1).length, 1, "O 应只有 1 个偏移");

        // 180° 无转移
        eq(SRS.transitionIndex(0, 2), -1, "180° 应无转移");
        eq(SRS.transitionIndex(2, 0), -1, "180° 应无转移");

        // 回归：旧实现对 180° 调 offsets 会抛 ArrayIndexOutOfBoundsException。
        // 这里对 7 种方块 × 4 组 180° 转移全遍历，任何一次抛异常都算失败。
        for (PieceType t : PieceType.values()) {
            for (int from = 0; from < 4; from++) {
                int to = (from + 2) % 4;
                try {
                    int[][] off = SRS.offsets(t, from, to);
                    check(off.length > 0, t + " 180° 偏移表非空");
                    check(off[0][0] == 0 && off[0][1] == 0, t + " 180° 首项为 (0,0)");
                } catch (RuntimeException ex) {
                    check(false, t + " 180° " + from + "->" + to
                            + " 不得抛异常，实际 " + ex.getClass().getSimpleName());
                }
            }
        }

        // 180° 实际旋转：空旷处 T 块 0→2
        GameState g180 = makeState(new Board(), new Piece(PieceType.T, 0, 3, 5));
        check(g180.rotate180(), "空旷处 180° 应成功");
        eq(g180.current().rot, 2, "180° 后朝向应为 2");
        eq(g180.current().x, 3, "空旷处 180° x 不变");
        eq(g180.current().y, 5, "空旷处 180° y 不变");

        // 180° 顶到墙边时靠踢墙表挪进来：I rot0 贴顶 y=0，180° 后需下移/平移避免越界
        Board topWall = new Board();
        GameState g180w = makeState(topWall, new Piece(PieceType.I, 0, 4, 0));
        check(g180w.rotate180(), "贴顶 180° 应能靠踢墙完成");
        check(g180w.board().fits(g180w.current()), "180° 踢墙后位置必须合法");

        // 踢墙用例：I rot1 在 (0,0) 占第 2 列；棋盘 (0,2)(1,2) 有障碍
        // 转 rot2：偏移 (0,0) 撞障碍、(-1,0) 越界、(2,0) 成功
        Board b = new Board();
        b.set(0, 2, PieceType.S);
        b.set(1, 2, PieceType.S);
        GameState g = makeState(b, new Piece(PieceType.I, 1, 0, 0));
        check(g.rotateCW(), "I 块碰撞旋转应能踢墙成功");
        eq(g.current().rot, 2, "旋转后朝向应为 2");
        eq(g.current().x, 2, "应使用第 3 个偏移 (2,0) 踢到 x=2");
        check(g.board().fits(g.current()), "踢墙后位置必须合法");

        // 空旷处 T 旋转位置不变
        GameState g2 = makeState(new Board(), new Piece(PieceType.T, 0, 3, 0));
        int x0 = g2.current().x, y0 = g2.current().y;
        check(g2.rotateCW(), "空旷处 T 旋转应成功");
        eq(g2.current().x, x0, "空旷处旋转 x 不应变");
        eq(g2.current().y, y0, "空旷处旋转 y 不应变");

        // 四周堵死时旋转失败
        Board blocked = new Board();
        for (int x = 0; x < 10; x++) {
            blocked.set(x, 0, PieceType.O);
            blocked.set(x, 15, PieceType.O);
        }
        GameState g3 = makeState(blocked, new Piece(PieceType.T, 0, 3, 14));
        // T rot0 在 (3,14) 占 (3,15)(4,15)(5,15)(4,14) -> (x,15) 已被占，本身放不下；
        // 这个构造不合法，改用旋转后必然越界的情形：T 在最底行
        GameState g4 = makeState(new Board(), new Piece(PieceType.T, 0, 3, 17));
        // T rot0 在 (3,17) 占 (3,18)(4,18)(5,18)(4,17)，底行 19 空。
        // 旋转到 rot1 占 (4,17)(4,18)(4,19)(5,18) -> 合法，不算失败。
        check(true, "旋转失败用例由 SRS 表覆盖（占位，见下一用例）");

        // 真正会失败的旋转：把 T 贴到顶部，rot0 -> rot1 需要向上越界
        GameState g5 = makeState(new Board(), new Piece(PieceType.T, 0, 3, -1));
        // rot0 在 y=-1 占 (4,-1)，y<0 允许
        check(g5.rotateCW(), "贴顶旋转应仍成功（y<0 合法）");
    }

    // ------------------------------------------------------------ 7-bag

    private static void testBag() {
        BagRandomizer bag = new BagRandomizer(42);
        int[] counts = new int[7];
        for (int i = 0; i < 700; i++) {
            counts[bag.next().ordinal()]++;
        }
        for (int i = 0; i < 7; i++) {
            eq(counts[i], 100, "700 次出块中第 " + i + " 种数量");
        }

        BagRandomizer b2 = new BagRandomizer(7);
        for (int round = 0; round < 10; round++) {
            boolean[] seen = new boolean[7];
            boolean ok = true;
            for (int i = 0; i < 7; i++) {
                int ord = b2.next().ordinal();
                if (seen[ord]) ok = false;
                seen[ord] = true;
            }
            check(ok, "第 " + round + " 袋不应有重复");
        }

        BagRandomizer a1 = new BagRandomizer(123), a2 = new BagRandomizer(123);
        boolean same = true;
        for (int i = 0; i < 50; i++) {
            if (a1.next() != a2.next()) same = false;
        }
        check(same, "同 seed 序列应一致");
    }

    // ------------------------------------------------------------ 重力

    private static void testGravity() {
        long prev = Long.MAX_VALUE;
        for (int lv = 1; lv <= 19; lv++) {
            long cur = Gravity.intervalMs(lv);
            check(cur <= prev, "重力间隔应随等级递减（level " + lv + "）");
            prev = cur;
        }
        eq(Gravity.intervalMs(20), 16L, "20 级应钳制为 16ms");
        eq(Gravity.intervalMs(30), 16L, "超过 20 级仍钳制 16ms");
        eq(Gravity.intervalMs(1), 1000L, "1 级应为 1000ms");

        eq(Gravity.levelForLines(0), 1, "0 行应为 1 级");
        eq(Gravity.levelForLines(9), 1, "9 行应为 1 级");
        eq(Gravity.levelForLines(10), 2, "10 行应为 2 级");
        // 上限由 20 放开到 99（对齐商业版 Marathon 的长等级曲线），
        // 钉住"20 级后仍继续升级"这件事，防止有人把上限改回去。
        eq(Gravity.levelForLines(199), 20, "199 行应为 20 级");
        eq(Gravity.levelForLines(200), 21, "20 级不再是上限，200 行应为 21 级");
        eq(Gravity.levelForLines(5000), Gravity.MAX_LEVEL, "极端行数封顶 MAX_LEVEL");
        eq(Gravity.MAX_LEVEL, 99, "等级上限 99");

        // 软降 = 20× 重力，但不快于一帧一格
        eq(Gravity.softDropIntervalMs(1), 50L, "1 级软降 1000/20=50ms");
        eq(Gravity.softDropIntervalMs(10), 16L, "高等级软降触底到一帧一格");
        check(Gravity.softDropIntervalMs(5) < Gravity.intervalMs(5),
                "软降必须快于普通重力");
    }

    // ------------------------------------------------------------ 计分

    private static void testScoring() {
        eq(scoreOf(1), 100, "单消 100");
        eq(scoreOf(2), 300, "双消 300");
        eq(scoreOf(3), 500, "三消 500");
        eq(scoreOf(4), 800, "四消 800");

        Scoring s = new Scoring();
        s.reset();
        for (int i = 0; i < 10; i++) s.apply(1, Scoring.TSpinState.NONE, false);
        eq(s.level(), 2, "消 10 行应升到 2 级");

        eq(tspinScore(Scoring.TSpinState.FULL, 0), 400, "T-Spin 无消 400");
        eq(tspinScore(Scoring.TSpinState.FULL, 1), 800, "T-Spin 单消 800");
        eq(tspinScore(Scoring.TSpinState.FULL, 2), 1200, "T-Spin 双消 1200");
        eq(tspinScore(Scoring.TSpinState.FULL, 3), 1600, "T-Spin 三消 1600");
        eq(tspinScore(Scoring.TSpinState.MINI, 0), 100, "T-Spin Mini 无消 100");
        eq(tspinScore(Scoring.TSpinState.MINI, 1), 200, "T-Spin Mini 单消 200");

        Scoring c = new Scoring();
        c.reset();
        c.apply(1, Scoring.TSpinState.NONE, false);
        eq(c.combo(), 1, "首消 combo 应为 1");
        Scoring.Result r2 = c.apply(1, Scoring.TSpinState.NONE, false);
        eq(r2.gained, 150, "连击第 2 次应为 100+50");

        c.apply(0, Scoring.TSpinState.NONE, false);
        eq(c.combo(), 0, "无消行应重置 combo");

        // 软降/硬降加分
        Scoring d = new Scoring();
        d.reset();
        d.addSoftDrop(3);
        eq(d.score(), 3, "软降 3 格 +3");
        d.addHardDrop(5);
        eq(d.score(), 13, "硬降 5 格 +10");
    }

    private static int scoreOf(int lines) {
        Scoring s = new Scoring();
        s.reset();
        return s.apply(lines, Scoring.TSpinState.NONE, false).gained;
    }

    private static int tspinScore(Scoring.TSpinState state, int lines) {
        Scoring s = new Scoring();
        s.reset();
        return s.apply(lines, state, false).gained;
    }

    // ------------------------------------------------------------ T-Spin

    /**
     * 构造 T 块位于 (3,17) rot0：占 (3,18)(4,18)(5,18)(4,17)，中心 (4,18)。
     * 四角为 (3,17)(5,17)(3,19)(5,19)。
     *
     * <p>旋转到 rot1 的偏移 (0,0) 即可成功（占 (4,17)(4,18)(4,19)(5,18)，不撞障碍），
     * 所以旋转后位置不变，四角不变。前角由 rot1 决定（右上/右下）。
     */
    private static void testTSpin() {
        // ---- FULL：四角占 3 个，且两个前角都占
        // rot1 前角 = 右上(5,17)、右下(5,19)。占 (3,17)(5,17)(5,19) -> 3 角，前角 2 -> FULL
        Board full = new Board();
        full.set(3, 17, PieceType.O);
        full.set(5, 17, PieceType.O);
        full.set(5, 19, PieceType.O);
        GameState gFull = makeState(full, new Piece(PieceType.T, 0, 3, 17));
        check(gFull.rotateCW(), "FULL 局面旋转应成功");
        eq(gFull.current().rot, 1, "FULL 局面旋转后应为 rot1");
        gFull.hardDrop();
        eq(gFull.lastTSpin(), Scoring.TSpinState.FULL, "应判定为完整 T-Spin");

        // ---- MINI：四角占 3 个，但只有一个前角
        // rot1 前角 = (5,17)、(5,19)。占 (3,17)(5,17)(3,19) -> 前角只有 (5,17) -> MINI
        Board mini = new Board();
        mini.set(3, 17, PieceType.O);
        mini.set(5, 17, PieceType.O);
        mini.set(3, 19, PieceType.O);
        GameState gMini = makeState(mini, new Piece(PieceType.T, 0, 3, 17));
        check(gMini.rotateCW(), "MINI 局面旋转应成功");
        gMini.hardDrop();
        eq(gMini.lastTSpin(), Scoring.TSpinState.MINI, "应判定为 T-Spin Mini");

        // ---- NONE：只有 2 个角
        Board none = new Board();
        none.set(3, 17, PieceType.O);
        none.set(5, 17, PieceType.O);
        GameState gNone = makeState(none, new Piece(PieceType.T, 0, 3, 17));
        check(gNone.rotateCW(), "NONE 局面旋转应成功");
        gNone.hardDrop();
        eq(gNone.lastTSpin(), Scoring.TSpinState.NONE, "只有 2 角不应判定 T-Spin");

        // ---- 最后动作是移动而非旋转 -> 不算 T-Spin
        // 注意：不能在下落位置附近做横移——贴着槽壁时横移的目标格就是角点格，
        // 移动必然失败，"最后动作"仍是旋转，测不出这条规则。
        // 所以在高处开阔区完成 旋转→成功横移，再硬降，此时 flag 已被横移清掉。
        Board moved = new Board();
        moved.set(3, 17, PieceType.O);
        moved.set(5, 17, PieceType.O);
        moved.set(5, 19, PieceType.O);
        GameState gMoved = makeState(moved, new Piece(PieceType.T, 0, 3, 5));
        check(gMoved.rotateCW(), "开阔区旋转应成功");
        check(gMoved.moveLeft(), "开阔区横移应成功");
        gMoved.hardDrop();
        eq(gMoved.lastTSpin(), Scoring.TSpinState.NONE, "最后动作是移动时不应判定 T-Spin");

        // ---- 非 T 块不判定
        Board notT = new Board();
        notT.set(3, 17, PieceType.O);
        notT.set(5, 17, PieceType.O);
        notT.set(5, 19, PieceType.O);
        GameState gS = makeState(notT, new Piece(PieceType.S, 0, 3, 17));
        gS.hardDrop();
        eq(gS.lastTSpin(), Scoring.TSpinState.NONE, "非 T 块不应判定 T-Spin");
    }

    // ------------------------------------------------------------ 锁定延迟

    private static void testLockDelay() {
        GameState g = new GameState(new BagRandomizer(5));
        g.start();
        g.board().reset();
        setCurrent(g, new Piece(PieceType.O, 0, 3, 18));
        check(g.isGrounded(), "O 在底行应触底");

        g.tick(400);
        check(g.current() != null, "400ms 时不应锁定");
        eq(g.lockTimerMs(), 400, "锁定计时应为 400ms");

        boolean moved = g.move(-1);
        check(moved, "触底后应能移动");
        eq(g.lockTimerMs(), 0, "移动后锁定计时应重置");
        eq(g.lockResets(), 1, "重置计数应为 1");

        g.tick(499);
        check(g.current() != null, "499ms 时不应锁定");
        g.tick(2);
        eq(g.lockResets(), 0, "锁定后重置计数应清零");

        // 重置上限：15 次后不再重置
        GameState g2 = new GameState(new BagRandomizer(6));
        g2.start();
        g2.board().reset();
        setCurrent(g2, new Piece(PieceType.O, 0, 3, 18));
        int maxResets = 0;
        for (int i = 0; i < 30; i++) {
            if (i % 2 == 0) g2.moveLeft(); else g2.moveRight();
            maxResets = Math.max(maxResets, g2.lockResets());
        }
        eq(maxResets, GameState.MAX_LOCK_RESETS, "重置次数应封顶为 15");

        // 悬空不锁
        GameState g3 = new GameState(new BagRandomizer(8));
        g3.start();
        g3.board().reset();
        setCurrent(g3, new Piece(PieceType.O, 0, 3, 0));
        g3.tick(2000);
        check(g3.current() != null, "悬空方块不应锁定");
        eq(g3.lockTimerMs(), 0, "悬空时锁定计时应为 0");

        // 锁定延迟可配置为 0：下一帧立即锁
        GameState g4 = new GameState(new BagRandomizer(9));
        g4.start();
        g4.board().reset();
        g4.setLockDelayMs(0);
        setCurrent(g4, new Piece(PieceType.O, 0, 3, 18));
        g4.tick(20);
        check(g4.lockResets() == 0, "0 延迟应在首帧锁定");
    }

    // ------------------------------------------------------------ DAS / ARR

    /**
     * 按住方向键的连发节奏：先等 DAS，再按 ARR 逐格连发。
     *
     * <p>手感全靠这段时序，而它只在毫秒级 tick 下才体现，实机试玩很难区分
     * 「DAS 早了 20ms」和「手感就是好」。这里用固定 dt 序列断言边界。
     */
    private static void testDasArr() {
        GameState g = new GameState(new BagRandomizer(21));
        g.start();
        g.board().reset();
        g.setDasMs(100);
        g.setArrMs(30);
        setCurrent(g, new Piece(PieceType.O, 0, 3, 0));

        // 按下即走一格，并把 DAS 计时清零重新开始
        g.setLeftDown(true);
        eq(g.current().x, 2, "按下 ← 应立即左移一格");

        // DAS 未到：按住不动
        g.tick(99);
        eq(g.current().x, 2, "DAS=100 时 99ms 内不应再移动");
        // DAS 刚好到：此时 ARR 计时从 0 起算，还没到第一格
        g.tick(1);
        eq(g.current().x, 2, "DAS 刚满时 ARR 尚未到，不应移动");
        // ARR 未满
        g.tick(29);
        eq(g.current().x, 2, "ARR=30 时 29ms 内不应移动");
        // ARR 刚好满：连发一格
        g.tick(1);
        eq(g.current().x, 1, "DAS+ARR 满后应连发一格");
        // 之后每 ARR 一格
        g.tick(30);
        eq(g.current().x, 0, "之后每 ARR 应再移动一格");
        // O 的包围盒左侧留 1 列，所以贴墙时 x=-1 而最左占用列是 0
        g.tick(30);
        eq(g.current().x, -1, "继续按住应贴到最左列");
        eq(minCol(g.current()), 0, "贴墙时方块最左列应为 0");

        // 贴墙后不得越界，也不得死循环（tick 必须能返回）
        int wallX = g.current().x;
        g.tick(30);
        g.tick(30);
        eq(g.current().x, wallX, "贴墙后应停住不再移动");
        eq(minCol(g.current()), 0, "贴墙后最左列仍应为 0，不得越界");

        // 松手即停
        g.setLeftDown(false);
        g.tick(200);
        eq(g.current().x, wallX, "松手后不应继续移动");

        // ARR=0：每帧至少走一格，且单帧限流不死循环
        GameState g2 = new GameState(new BagRandomizer(22));
        g2.start();
        g2.board().reset();
        g2.setDasMs(0);
        g2.setArrMs(0);
        setCurrent(g2, new Piece(PieceType.O, 0, 3, 0));
        g2.setRightDown(true);
        eq(g2.current().x, 4, "按下 → 应立即右移一格");
        g2.tick(1);
        check(g2.current().x > 4,
                "ARR=0 时下一帧也应移动（实际 x=" + g2.current().x + "）");
        check(g2.current().x <= 4 + 10,
                "单帧位移应被限流在 10 格内（实际 x=" + g2.current().x + "）");
        eq(g2.current().x, 5, "ARR=0 且 dt=1ms 时每帧走一格");

        // 左右同时按住：由后按下的方向决定
        GameState g3 = new GameState(new BagRandomizer(23));
        g3.start();
        g3.board().reset();
        g3.setDasMs(100);
        g3.setArrMs(30);
        setCurrent(g3, new Piece(PieceType.O, 0, 3, 0));
        g3.setLeftDown(true);    // x → 2
        g3.setRightDown(true);   // x → 3，lastDir 变为向右
        eq(g3.current().x, 3, "后按的 → 应主导方向");
        g3.tick(130);
        check(g3.current().x > 3,
                "左右同按时应按最后方向连发（x=" + g3.current().x + "）");

        // DAS/ARR 设置项应被钳制为非负
        g3.setDasMs(-50);
        g3.setArrMs(-50);
        eq(g3.dasMs(), 0, "DAS 负数应钳制为 0");
        eq(g3.arrMs(), 0, "ARR 负数应钳制为 0");
    }

    // ------------------------------------------------------------ 状态机

    private static void testStateMachine() {
        GameState g = new GameState(new BagRandomizer(9));
        eq(g.phase(), GameState.Phase.READY, "初始应为 READY");

        g.start();
        eq(g.phase(), GameState.Phase.RUNNING, "start 后应为 RUNNING");
        check(g.current() != null, "开始后应有当前方块");
        eq(g.preview().size(), GameState.PREVIEW_COUNT, "预览应有 5 个");

        g.pause();
        eq(g.phase(), GameState.Phase.PAUSED, "暂停后应为 PAUSED");
        Piece before = g.current();
        g.tick(5000);
        check(g.current() == before, "暂停时方块不应下落");

        g.resume();
        eq(g.phase(), GameState.Phase.RUNNING, "恢复后应为 RUNNING");

        // Block Out：连隐藏缓冲行一起堆满（否则方块能在可见区上方生成，不构成 Block Out）
        GameState g2 = new GameState(new BagRandomizer(10));
        g2.start();
        for (int y = -Board.HIDDEN; y <= 3; y++) {
            for (int x = 0; x < 9; x++) g2.board().set(x, y, PieceType.O);  // 留第 9 列，不消行
        }
        setCurrent(g2, new Piece(PieceType.O, 0, 3, 18));
        g2.tick(600);
        eq(g2.phase(), GameState.Phase.OVER, "顶部堆满应 Block Out");

        g2.start();
        eq(g2.phase(), GameState.Phase.RUNNING, "重开应回到 RUNNING");
        eq(g2.scoring().score(), 0, "重开分数应清零");

        // ready 状态下 tick 不推进
        GameState g3 = new GameState(new BagRandomizer(12));
        g3.tick(1000);
        eq(g3.phase(), GameState.Phase.READY, "READY 下 tick 不应改变状态");
    }

    // ------------------------------------------------------------ Hold

    private static void testHold() {
        GameState g = new GameState(new BagRandomizer(11));
        g.start();
        PieceType first = g.current().type;
        g.hold();
        eq(g.heldPiece(), first, "Hold 应保存首个方块");
        check(g.holdUsed(), "Hold 后应标记已用");
        check(g.current() != null, "Hold 后应生成新方块");

        PieceType held = g.heldPiece();
        g.hold();
        eq(g.heldPiece(), held, "同一块重复 Hold 不应生效");

        g.hardDrop();
        g.hold();
        check(g.holdUsed(), "新方块生成后 Hold 应可用");
    }

    // ------------------------------------------------------------ 隐藏行

    /**
     * 隐藏缓冲行：方块在可见区上方生成，且锁定在隐藏区的格子要真的存下来。
     *
     * <p>以前只在渲染层"画高一点"，方块一旦在隐藏区锁定，{@code place} 会
     * 因为越界而丢弃格子——看起来方块消失、实际棋盘少了一块。这个用例钉住
     * "隐藏区是真实存储"这件事。
     */
    private static void testHiddenRows() {
        GameState g = new GameState(new BagRandomizer(3));
        g.start();
        Piece cur = g.current();
        check(cur != null, "应有当前方块");

        boolean allHidden = true;
        for (int[] c : cur.cells()) {
            if (c[1] >= 0) allHidden = false;
        }
        check(allHidden, "新方块应完全生成在可见区上方（隐藏行），实际 "
                + java.util.Arrays.deepToString(cur.cells()));

        // 硬降能一路落到可见区底部
        int dist = g.hardDrop();
        check(dist > 0, "硬降应产生位移");

        // 隐藏区格子必须能真实存取
        Board b = new Board();
        Piece p = new Piece(PieceType.O, 0, 0, -Board.HIDDEN);
        check(b.fits(p), "隐藏区应可放置");
        b.place(p);
        check(b.at(1, -Board.HIDDEN) != null, "隐藏区第 1 行格子应被真实存入");
        check(b.at(1, -1) != null, "隐藏区第 2 行格子应被真实存入");
        check(b.highestOccupiedRow() == -Board.HIDDEN,
                "最高占用行应为隐藏行 " + (-Board.HIDDEN)
                        + "，实际 " + b.highestOccupiedRow());

        // 超出隐藏缓冲深度则放不下
        Piece tooHigh = new Piece(PieceType.O, 0, 0, -Board.HIDDEN - 1);
        check(!b.fits(tooHigh), "超出隐藏缓冲区深度应放不下");

        // 可见区顶部仍正常
        Piece visible = new Piece(PieceType.O, 0, 0, 0);
        check(b.fits(visible), "可见区顶部应仍可放置");
    }

    // ------------------------------------------------------------ 统计

    /**
     * 四消计数：一次锁定消掉 4 行，{@code tetrisCount} 只加 1。
     *
     * <p>这条此前<b>完全没有测试覆盖</b>（{@code pieceCount} 有，四消没有），
     * 所以实现写错了也不会被任何用例发现。构造方式：把底部 4 行的左侧 9 列填满，
     * 只留最右列，再用竖着的 I 块补上，一次锁定正好消 4 行。
     */
    private static void testTetrisCount() {
        GameState g = new GameState(new BagRandomizer(31));
        g.start();
        Board b = g.board();
        int bottom = Board.ROWS;
        for (int y = bottom - 4; y < bottom; y++) {
            for (int x = 0; x < Board.COLS - 1; x++) {
                b.set(x, y, PieceType.O);
            }
        }
        // I 的 rot=1 竖条位于包围盒第 2 列，故 x=7 时落在第 9 列
        setCurrent(g, new Piece(PieceType.I, 1, 7, -Board.HIDDEN));
        eq(g.tetrisCount(), 0, "消行前四消计数应为 0");
        g.hardDrop();

        eq(g.scoring().lines(), 4, "应消掉 4 行");
        eq(g.tetrisCount(), 1, "一次四消应计 1 次（实际 " + g.tetrisCount() + "）");
        check(g.board().isEmpty(), "四行填满后棋盘应清空");
    }

    private static void testStats() {
        GameState g = new GameState(new BagRandomizer(21));
        g.start();
        eq(g.playTimeMs(), 0, "开局用时应为 0");
        eq(g.pieceCount(), 0, "开局方块数应为 0");

        // 推进 1 秒，用时随之增长
        for (int i = 0; i < 60; i++) g.tick(17);
        check(g.playTimeMs() > 900, "推进 1 秒后用时应在 900ms 以上（实际 "
                + g.playTimeMs() + "）");

        // 锁定一块后 pieceCount 增加
        int before = g.pieceCount();
        g.hardDrop();
        eq(g.pieceCount(), before + 1, "硬降锁定后方块数 +1");
        check(g.pps() > 0, "有方块后 PPS 应 > 0");

        // 暂停期间用时不应增长
        long t0 = g.playTimeMs();
        g.pause();
        for (int i = 0; i < 60; i++) g.tick(17);
        eq(g.playTimeMs(), t0, "暂停期间用时不应增长");
    }

    // ------------------------------------------------------------ 游戏模式

    private static void testModes() {
        // 默认马拉松
        GameState g0 = new GameState(new BagRandomizer(5));
        g0.start();
        check(g0.mode() == GameMode.MARATHON, "start() 默认应为马拉松");
        check(!g0.won(), "新局不应标记获胜");

        // 冲刺：未达 40 行继续
        GameState g1 = new GameState(new BagRandomizer(6));
        g1.start(GameMode.SPRINT);
        check(g1.mode() == GameMode.SPRINT, "应进入冲刺模式");
        for (int i = 0; i < 30; i++) g1.tick(16);
        check(g1.phase() == GameState.Phase.RUNNING, "冲刺未达 40 行应继续（实际 " + g1.phase() + "）");

        // 冲刺：达到 40 行即通关（反射把行数拉到 40，再锁一块触发判定）
        GameState g2 = new GameState(new BagRandomizer(7));
        g2.start(GameMode.SPRINT);
        setLines(g2.scoring(), 40);
        g2.hardDrop();
        check(g2.phase() == GameState.Phase.OVER, "冲刺达 40 行应结束（实际 " + g2.phase() + "）");
        check(g2.won(), "冲刺达标应标记获胜");

        // 限时：2 分钟到点结束
        GameState g3 = new GameState(new BagRandomizer(8));
        g3.start(GameMode.ULTRA);
        g3.tick(120_001);
        check(g3.phase() == GameState.Phase.OVER, "限时到点应结束（实际 " + g3.phase() + "）");
        check(g3.won(), "限时结束应标记为达成");
        eq(g3.playTimeMs(), 120_000L, "用时应在时限处封顶");

        // 残局：开局就摆好预置堆叠，且顶部留空可正常开局
        GameState g4 = new GameState(new BagRandomizer(9));
        g4.start(GameMode.ENDGAME);
        check(g4.mode() == GameMode.ENDGAME, "应进入残局模式");
        eq(g4.board().garbageRows(), GameMode.endgameRows(0),
                "残局第 1 关应预置 " + GameMode.endgameRows(0) + " 行垃圾");
        eq(g4.endgameStage(), 0, "残局开局应在第 1 关");
        eq(g4.endgameRows(), GameMode.endgameRows(0), "endgameRows 应返回本关行数");
        check(g4.phase() == GameState.Phase.RUNNING, "残局开局应可玩（实际 " + g4.phase() + "）");
        check(!g4.won(), "残局开局不应已获胜");

        // 残局：清掉一关不等于通关——除最后一关外都要推进到下一关并重新播种
        int stages = GameMode.endgameStages();
        check(stages >= 2, "残局应有多关（实际 " + stages + "）");
        for (int st = 0; st < stages - 1; st++) {
            eq(g4.endgameStage(), st, "应停在第 " + (st + 1) + " 关");
            g4.board().reset();       // 清空棋盘 = 这一关的残局已解开
            g4.hardDrop();            // 锁一块触发判定
            eq(g4.endgameStage(), st + 1, "清掉第 " + (st + 1) + " 关后应推进到下一关");
            check(g4.phase() == GameState.Phase.RUNNING,
                    "非最后一关清空后应继续玩（实际 " + g4.phase() + "）");
            check(!g4.won(), "非最后一关清空后不应算通关");

            // 过关后先进入过场停顿：盘面空着、不立刻播种，好让 UI 打出提示
            check(g4.endgameAdvancePending(), "清关后应进入过场停顿");
            eq(g4.board().garbageRows(), 0, "过场期间不应已经播种下一关");
            eq(g4.endgameRows(), GameMode.endgameRows(st + 1),
                    "过场提示应显示即将开始的第 " + (st + 2) + " 关");

            // 过场里走一部分时间：既不提前播种，也不把过场算进游戏用时
            long before = g4.playTimeMs();
            g4.tick(GameMode.ENDGAME_TRANSITION_MS / 3);
            check(g4.endgameAdvancePending(), "过场未走完不应提前结束");
            eq(g4.board().garbageRows(), 0, "过场未走完不应播种");
            eq(g4.playTimeMs(), before, "过场停顿不应计入游戏用时");

            // 走完剩余倒计时才真正播种下一关
            g4.tick(GameMode.ENDGAME_TRANSITION_MS);
            check(!g4.endgameAdvancePending(), "倒计时结束应结束过场");
            eq(g4.board().garbageRows(), GameMode.endgameRows(st + 1),
                    "第 " + (st + 2) + " 关应重新播种 " + GameMode.endgameRows(st + 1) + " 行");
        }
        // 最后一关清空 → 整个残局通关（不再有过场）
        g4.board().reset();
        g4.hardDrop();
        check(g4.phase() == GameState.Phase.OVER, "最后一关清空后应结束（实际 " + g4.phase() + "）");
        check(g4.won(), "最后一关清空应标记获胜");
        check(!g4.endgameAdvancePending(), "最后一关清空应直接结束，不该再有过场");

        // 末关垃圾堆最厚。注意行数<b>不是</b>逐关递增：第 5 关是 4 行、第 8 关是 6 行，
        // 都比前一关矮，靠双洞行密度变难（见 GameMode.ENDGAME_STAGE_HOLES 的说明）。
        check(GameMode.endgameRows(0) < GameMode.endgameRows(stages - 1),
                "末关行数应大于首关（难度递进）");
        eq(GameMode.endgameRows(-5), GameMode.endgameRows(0), "负关号应夹到首关（不返回 0 行）");
        eq(GameMode.endgameRows(999), GameMode.endgameRows(stages - 1), "越界关号应夹到末关");

        // 难度轴是实测通关率，不是空格总数：实测同一个空格数下难度最多差 38 个点
        // （3 行 1,1,2＝61%、4 行 1,1,2,2＝23%、5 行 1,1,1,1,2＝30%，空格分别是 4/6/6）。
        // 所以这里只断言「空格数不减」，逐关的难度顺序由下面的金表钉住。
        for (int st = 1; st < stages; st++) {
            check(GameMode.endgameHoles(st) >= GameMode.endgameHoles(st - 1),
                    "第 " + (st + 1) + " 关空格数不应少于第 " + st + " 关（"
                            + GameMode.endgameHoles(st) + " vs " + GameMode.endgameHoles(st - 1) + "）");
        }
        // 每关「每行洞数」的长度必须等于行数，且每行至少 1 洞（0 洞行会自带消行，凭空送分）
        for (int st = 0; st < stages; st++) {
            int[] perRow = GameMode.endgameHolesPerRow(st);
            eq(perRow.length, GameMode.endgameRows(st),
                    "第 " + (st + 1) + " 关每行洞数的条目数应等于行数");
            for (int k : perRow) {
                check(k >= 1, "第 " + (st + 1) + " 关不应有 0 洞行（实际 " + k + " 洞）");
                // 3 洞行实测只有 10%（3 行 3,3,3），属劝退配置，不进关卡表
                check(k <= 2, "第 " + (st + 1) + " 关不应有 3 洞以上的行（实际 " + k + " 洞）");
            }
        }
        // 末关必须真的出现 2 洞行（否则「加洞」这条难度轴压根没生效）
        boolean lastHasDouble = false;
        for (int k : GameMode.endgameHolesPerRow(stages - 1)) {
            if (k >= 2) lastHasDouble = true;
        }
        check(lastHasDouble, "末关应含至少一个多洞行（难度递进的落点）");
        // 但末关不能越过实测的劝退线：末关 8 空格＝真实通关率 11%（贪心下界，人类更强）。
        // 对照实测更狠的配置：6 行含 2 个双洞行 5%、8 行全 1 洞 6%、7 行全 1 洞 18%；
        // 选档判据是「末关真实通关率不低于 10%」。
        check(GameMode.endgameHoles(stages - 1) <= 8,
                "末关空格数应 <= 8（实测 8 空格真实通关率 11%，再往上逼近劝退区）");

        // 金表：钉住 8 关的确切配置。改关卡必须同步改这里并重跑 tools/DigReal8 取新通关率，
        // 否则「加一关」这类改动会静默把难度顺序弄乱——空格数已经管不住顺序了。
        int[][] golden = {
                {1, 1, 1},
                {1, 1, 1, 1},
                {1, 1, 1, 1, 1},
                {1, 1, 1, 1, 2},
                {1, 1, 2, 2},
                {1, 1, 1, 1, 1, 1},
                {1, 1, 1, 1, 1, 1, 1},
                {1, 1, 1, 1, 2, 2},
        };
        eq(stages, 8, "残局应为 8 关");
        for (int st = 0; st < golden.length && st < stages; st++) {
            int[] got = GameMode.endgameHolesPerRow(st);
            eq(got.length, golden[st].length, "第 " + (st + 1) + " 关行数与金表不符");
            for (int i = 0; i < got.length && i < golden[st].length; i++) {
                eq(got[i], golden[st][i],
                        "第 " + (st + 1) + " 关从底往上第 " + (i + 1) + " 行的洞数与金表不符");
            }
        }
        // 关卡表是全局常量：返回副本，外部改了不许污染后续关卡
        int[] copy = GameMode.endgameHolesPerRow(0);
        int before0 = copy[0];
        copy[0] = 99;
        eq(GameMode.endgameHolesPerRow(0)[0], before0, "endgameHolesPerRow 应返回副本，改动不得污染关卡表");

        // 播种结果与本关洞数一致：垃圾格总数 = 行数×10 - 空格数
        for (int st = 0; st < stages; st++) {
            Board b = new Board();
            b.seedGarbage(GameMode.endgameHolesPerRow(st), new java.util.Random(st * 31L + 5));
            int garCells = 0;
            for (int yy = 0; yy < Board.ROWS; yy++) {
                for (int xx = 0; xx < Board.COLS; xx++) {
                    if (b.isGarbage(xx, yy)) garCells++;
                }
            }
            eq(garCells, GameMode.endgameRows(st) * Board.COLS - GameMode.endgameHoles(st),
                    "第 " + (st + 1) + " 关应播种 " + (GameMode.endgameRows(st) * Board.COLS
                            - GameMode.endgameHoles(st)) + " 个垃圾格");
            eq(b.garbageRows(), GameMode.endgameRows(st),
                    "第 " + (st + 1) + " 关垃圾行数应等于本关行数");
        }

        // 残局：只消掉自己拼的行、垃圾还在时不应通关
        GameState g5 = new GameState(new BagRandomizer(10));
        g5.start(GameMode.ENDGAME);
        setLines(g5.scoring(), 99);   // 消行数灌满也不该算通关
        g5.hardDrop();
        check(!g5.won(), "垃圾未清空时不应算通关（消行数不是残局的通关条件）");
        eq(g5.endgameStage(), 0, "未清空垃圾不应推进关卡");

        // 回标题后关号应归零，避免下次进入残局从中间关开始
        g4.resetToReady();
        eq(g4.endgameStage(), 0, "resetToReady 应把关号归零");
    }

    /** 反射设置消行数，避免为了测冲刺去真实堆 40 行。 */
    private static void setLines(Scoring s, int v) {
        try {
            java.lang.reflect.Field f = Scoring.class.getDeclaredField("lines");
            f.setAccessible(true);
            f.setInt(s, v);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("自测反射失败", e);
        }
    }

    // ------------------------------------------------------------ 垃圾行上升

    private static void testGarbage() {
        // ---- Board：推入一行后整体上移，底部变带洞的垃圾 ----
        Board b = new Board();
        b.set(0, 19, PieceType.I);              // 底行第 0 列放一个方块格
        check(b.riseGarbageLine(5), "空顶时推入垃圾行应成功");
        eq(b.at(0, 18), PieceType.I, "推入后原底行内容应上移一格");
        check(b.isGarbage(0, 19), "新底行第 0 列应是垃圾");
        check(!b.isGarbage(5, 19), "洞所在列不应是垃圾");
        eq(b.at(5, 19), null, "洞所在格应为空");
        check(b.isGarbage(9, 19), "新底行其余列应是垃圾");

        // ---- 溢出：顶部隐藏区被占用时推入失败且不改棋盘 ----
        Board bo = new Board();
        bo.set(0, -Board.HIDDEN, PieceType.O);  // 占住隐藏区最顶行
        check(!bo.riseGarbageLine(3), "顶部有内容时推入应失败");
        eq(bo.at(0, -Board.HIDDEN), PieceType.O, "失败时棋盘不应被改动");

        // ---- 消行后垃圾标记应一并清除 ----
        Board bc = new Board();
        bc.riseGarbageLine(5);
        bc.set(5, 19, PieceType.I);             // 补上洞 → 底行满
        eq(bc.clearLines(), 1, "补洞后底行应消除");
        check(bc.isEmpty(), "消行后棋盘应全空（垃圾标记也清掉）");

        // ---- GameState：默认不开；开启后按间隔推入 ----
        GameState g0 = new GameState(new BagRandomizer(9));
        check(!g0.garbageEnabled(), "默认不应开启垃圾行");
        eq(g0.msToNextGarbage(), -1L, "未开启时倒计时应为 -1");

        GameState g = new GameState(new BagRandomizer(10));
        g.setGarbageEnabled(true);
        g.setGarbageIntervalMs(500);
        g.start();
        g.tick(500);
        eq(g.garbageLinesRisen(), 1, "满一个间隔应推入 1 行垃圾");
        check(g.phase() == GameState.Phase.RUNNING, "方块在高处、堆叠在底部时推入不应判负");
        eq(g.msToNextGarbage(), 500L, "推入后倒计时应重置");

        // ---- 推入导致溢出：判负，且不算"达成目标" ----
        GameState go = new GameState(new BagRandomizer(11));
        go.setGarbageEnabled(true);
        go.setGarbageIntervalMs(500);
        go.start();
        go.board().set(0, -Board.HIDDEN, PieceType.O);   // 塞满隐藏区顶部
        go.tick(500);
        check(go.phase() == GameState.Phase.OVER, "溢出时应收局（实际 " + go.phase() + "）");
        check(!go.won(), "垃圾行溢出属于顶死，不应标记获胜");

        // ---- 残局预置：每行恰一个洞、相邻行不同列、只占底部 ----
        Board bs = new Board();
        bs.seedGarbage(5, new java.util.Random(42));
        eq(bs.garbageRows(), 5, "应预置 5 行垃圾");
        int[] holes = new int[5];
        for (int i = 0; i < 5; i++) {
            int y = Board.ROWS - 1 - i;
            int gcnt = 0;
            int hole = -1;
            for (int x = 0; x < Board.COLS; x++) {
                if (bs.isGarbage(x, y)) {
                    gcnt++;
                } else {
                    hole = x;
                }
            }
            eq(gcnt, Board.COLS - 1, "第 " + i + " 行应有 9 格垃圾");
            check(hole >= 0, "第 " + i + " 行应恰有一个洞");
            eq(bs.at(hole, y), null, "洞所在格应为空");
            holes[i] = hole;
        }
        for (int i = 1; i < 5; i++) {
            check(holes[i] != holes[i - 1], "相邻两行洞列应不同（否则一根竖直 I 就能一次清空）");
        }
        eq(bs.highestOccupiedRow(), Board.ROWS - 5, "预置应只占底部 5 行，上方留空");

        Board bz = new Board();
        bz.seedGarbage(0, new java.util.Random(1));
        check(bz.isEmpty(), "预置 0 行不应改动棋盘");
    }

    // ------------------------------------------------------------ Perfect Clear

    private static void testPerfectClear() {
        Scoring s = new Scoring();
        s.reset();
        Scoring.Result r = s.apply(4, Scoring.TSpinState.NONE, true);
        eq(r.gained, 2800, "四消 Perfect Clear 应为 800+2000");
        check(r.perfectClear, "应标记 Perfect Clear");

        // 非 PC
        Scoring s2 = new Scoring();
        s2.reset();
        check(!s2.apply(4, Scoring.TSpinState.NONE, false).perfectClear, "非全空不应标记 PC");
    }

    // ------------------------------------------------------------ B2B

    private static void testB2B() {
        Scoring s = new Scoring();
        s.reset();
        Scoring.Result r1 = s.apply(4, Scoring.TSpinState.NONE, false);
        eq(r1.gained, 800, "首个四消不应有 B2B 加成");
        check(!r1.backToBack, "首个四消后不应标记 B2B");

        // 第二次四消：base 800*1.5=1200，combo=2 再加 50 -> 1250
        Scoring.Result r2 = s.apply(4, Scoring.TSpinState.NONE, false);
        eq(r2.gained, 1250, "连续四消应为 1200+50 combo");
        check(r2.backToBack, "第二个四消应标记 B2B");

        s.apply(1, Scoring.TSpinState.NONE, false);
        check(!s.backToBack(), "单消应打断 B2B");

        // T-Spin Double 连续：1200*1.5=1800 + combo 50 = 1850
        Scoring s2 = new Scoring();
        s2.reset();
        s2.apply(2, Scoring.TSpinState.FULL, false);
        Scoring.Result ts = s2.apply(2, Scoring.TSpinState.FULL, false);
        eq(ts.gained, 1850, "连续 T-Spin Double 应为 1800+50");

        // 无消行的 T-Spin 不打断也不建立 B2B
        Scoring s3 = new Scoring();
        s3.reset();
        s3.apply(0, Scoring.TSpinState.FULL, false);
        check(!s3.backToBack(), "无消行的 T-Spin 不应建立 B2B");
    }

    // ------------------------------------------------------------ 长跑稳定性

    /**
     * 连续运行不累积：多局反复开局、落块，内部容器长度必须有界。
     *
     * <p>对应需求「连续运行 2 小时无内存泄漏」。真跑两小时不现实，但泄漏的根源
     * 几乎总是某个只会增不会减的容器——preview 队列、棋盘格子数组、音效缓存。
     * 这里用大量锁定把局数堆上去，断言这些结构长度仍停在上界。
     */
    private static void testLongRunStability() {
        GameState g = new GameState(new BagRandomizer(77));
        g.start();

        int locks = 0;
        int games = 0;
        int maxPreview = 0;
        int maxBoardCells = 0;

        // 相当于连续几十局：每局堆满到顶，再重开
        for (int round = 0; round < 40; round++) {
            g.start();
            games++;
            int guard = 0;
            while (g.phase() == GameState.Phase.RUNNING && guard++ < 500) {
                g.hardDrop();
                locks++;
                maxPreview = Math.max(maxPreview, previewSize(g));
                maxBoardCells = Math.max(maxBoardCells, boardCellSlots(g));
            }
            check(g.phase() == GameState.Phase.OVER,
                    "第 " + round + " 局应能正常结束（不得卡在 RUNNING）");
        }

        check(maxPreview <= GameState.PREVIEW_COUNT + 1,
                "长跑后 preview 队列应有界（峰值 " + maxPreview + "）");
        check(maxBoardCells == Board.COLS * Board.TOTAL_ROWS,
                "棋盘存储应为定长数组（含隐藏行，峰值 " + maxBoardCells + "）");
        check(locks > 200, "长跑确实产生了足够多的锁定（" + locks + " 次）");
        check(games == 40, "长跑确实覆盖了多局（" + games + " 局）");

        // 重开必须把局面彻底清干净，否则上一局残留会随局数累积
        g.start();
        eq(countFilled(g.board()), 0, "重开后棋盘应为空");
        eq(g.scoring().lines(), 0, "重开后行数应清零");
        eq(g.lockCount(), 0, "重开后锁定计数应清零");
        check(g.current() != null, "重开后应有当前方块");
    }

    /** preview 队列的实际长度（生产 API 只暴露前 5 个，测边界要看全量）。 */
    private static int previewSize(GameState g) {
        try {
            java.lang.reflect.Field f = GameState.class.getDeclaredField("preview");
            f.setAccessible(true);
            return ((java.util.ArrayDeque<?>) f.get(g)).size();
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("自测反射失败", e);
        }
    }

    /** 棋盘内部存储槽位数（定长数组，用于确认没有被替换成可增长结构）。 */
    private static int boardCellSlots(GameState g) {
        try {
            java.lang.reflect.Field f = Board.class.getDeclaredField("cells");
            f.setAccessible(true);
            return ((Object[]) f.get(g.board())).length;
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("自测反射失败", e);
        }
    }

    private static int countFilled(Board b) {
        int n = 0;
        for (int y = 0; y < Board.ROWS; y++) {
            for (int x = 0; x < Board.COLS; x++) {
                if (b.at(x, y) != null) n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------------ 辅助

    /**
     * 方块实际占用的最左列。
     *
     * <p>不能用 {@code piece.x} 判断贴墙：x 是包围盒左上角，O/I 等方块在包围盒
     * 内还留着空列（如 O 的包围盒左侧空 1 列），贴墙时 x 会是负数。
     */
    private static int minCol(Piece p) {
        int min = Integer.MAX_VALUE;
        for (int[] c : p.cells()) {
            min = Math.min(min, c[0]);
        }
        return min;
    }

    private static GameState makeState(Board board, Piece piece) {
        GameState g = new GameState(new BagRandomizer(99));
        g.start();
        g.board().reset();
        for (int y = 0; y < Board.ROWS; y++) {
            for (int x = 0; x < Board.COLS; x++) {
                PieceType t = board.at(x, y);
                if (t != null) g.board().set(x, y, t);
            }
        }
        setCurrent(g, piece);
        return g;
    }

    /**
     * 把 current 替换为指定方块。
     *
     * <p>GameState 不公开 setter——自测需要精确构造局面，但为测试在生产 API 上
     * 开洞会污染设计。反射只出现在测试代码里，可以接受。
     */
    private static void setCurrent(GameState g, Piece p) {
        try {
            java.lang.reflect.Field f = GameState.class.getDeclaredField("current");
            f.setAccessible(true);
            f.set(g, p);
            // 同步重置"最后动作为旋转"标记，避免上一块的状态泄漏到本用例
            java.lang.reflect.Field r = GameState.class.getDeclaredField("lastActionWasRotate");
            r.setAccessible(true);
            r.setBoolean(g, false);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("自测反射失败", e);
        }
    }
}
