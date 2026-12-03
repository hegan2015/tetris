package game;

import java.util.ArrayDeque;

/**
 * 一局游戏的全部逻辑状态：当前方块、棋盘、预览、Hold、计分、计时、状态机。
 *
 * <p><b>纯逻辑</b>：不 import 任何 AWT/Swing。UI 每帧调用 {@link #tick(long)} 推进，
 * 再把状态读出来画。这样规则细节（锁定延迟、T-Spin、踢墙）全部可以无头断言。
 *
 * <p><b>时间单位</b>：所有计时都是毫秒，由调用方传入帧间隔 {@code dtMs}。
 * 这样逻辑与帧率解耦——UI 的 Timer 抖动不会改变游戏速度。
 */
public final class GameState {

    public enum Phase { READY, RUNNING, PAUSED, OVER }

    /** 可见预览数量。Guideline 建议 >= 5。 */
    public static final int PREVIEW_COUNT = 5;

    /** 锁定延迟内允许的重置次数上限。 */
    public static final int MAX_LOCK_RESETS = 15;

    private final Board board = new Board();
    private final BagRandomizer bag;
    private final Scoring scoring = new Scoring();
    private final ArrayDeque<PieceType> preview = new ArrayDeque<>();

    private Piece current;
    private PieceType hold;
    private boolean holdUsed;
    private Phase phase = Phase.READY;

    // ---- 计时 ----
    private long gravityAccumMs;
    private long lockTimerMs;
    private long softDropAccumMs;
    private int lockResets;
    private boolean lastActionWasRotate;

    // ---- 输入（DAS/ARR）----
    private boolean leftDown, rightDown, downDown;
    private int lastDir;
    private long dasTimerMs, arrTimerMs;
    private int dasMs = 167;
    private int arrMs = 33;

    // ---- 配置 ----
    private int lockDelayMs = 500;
    private boolean ghostEnabled = true;

    // ---- 供 UI 的一次性事件 ----
    private int lastClearedRows;
    private int[] lastClearedRowIndices = new int[0];
    private int lockCount;
    private boolean lastWasPerfectClear;
    private Scoring.TSpinState lastTSpin = Scoring.TSpinState.NONE;
    private Phase phaseBeforePause = Phase.READY;

    // ---- 统计（对齐商业版的数据面板：PPS、Tetris 率、T-Spin 数）----
    /** 本局实际游玩时长（只在 RUNNING 累加，暂停不计）。 */
    private long playTimeMs;
    /** 本局已锁定方块数。PPS = pieceCount / (playTimeMs/1000)。 */
    private int pieceCount;
    /** 本局消四行次数。 */
    private int tetrisCount;
    /** 本局 T-Spin（含 Mini）次数。 */
    private int tspinCount;

    // ---- 模式 ----
    /** 当前模式，默认马拉松。 */
    private GameMode mode = GameMode.MARATHON;
    /** 本局是否"达成目标"结束（Sprint 消满 / Ultra 到时），区别于顶死。 */
    private boolean won;
    /**
     * 残局当前关号（0 起）。只在 {@link GameMode#ENDGAME} 下有含义。
     *
     * <p>清完一关的垃圾不等于通关：还有下一关就把棋盘清空、按下一关行数重新播种；
     * 只有最后一关清空才置 {@link #won}。早前是固定单关（8 行），
     * 实测随机方块下 0/30 通关，故改为逐关递增。
     */
    private int endgameStage;

    /**
     * 残局是否处于「上一关已清、下一关未开」的过场停顿中。
     *
     * <p>为 true 时盘面是空的、{@link #current} 为 null，{@link #tick} 只走倒计时，
     * 不生成新块、不跑重力。倒计时结束才真正播种下一关。
     */
    private boolean endgameAdvancePending;
    /** 过场停顿剩余毫秒。仅 {@link #endgameAdvancePending} 为 true 时有意义。 */
    private long endgameTransitionMs;

    // ---- 垃圾行上升（可选的挑战机制）----
    /** 是否随游戏进行从底部推入垃圾行。默认关闭，不影响三种既有模式。 */
    private boolean garbageEnabled = false;
    /** 两次推入垃圾行的间隔（毫秒）。<=0 视为不推。 */
    private int garbageIntervalMs = 20_000;
    /** 距下次推入已累计的时间。 */
    private long garbageAccumMs;
    /** 上一行垃圾的洞所在列，用于避免连续同列形成竖井。 */
    private int lastGarbageHole = -1;
    /** 本局已推入的垃圾行数。 */
    private int garbageLinesRisen;
    /** 选洞列的随机源；自测可注入 seed 复现。 */
    private final java.util.Random garbageRnd = new java.util.Random();

    public GameState() {
        this(new BagRandomizer());
    }

    public GameState(BagRandomizer bag) {
        this.bag = bag;
        resetToReady();
    }

    // ================================================================ 状态机

    /** READY → RUNNING：清空局面并生成第一块（默认马拉松）。 */
    public void start() {
        start(mode);
    }

    /** 以指定模式开始新局。模式决定结束条件：马拉松无目标、冲刺 40 行、限时 2 分钟。 */
    public void start(GameMode m) {
        this.mode = m == null ? GameMode.MARATHON : m;
        this.won = false;
        board.reset();
        scoring.reset();
        preview.clear();
        hold = null;
        holdUsed = false;
        current = null;
        gravityAccumMs = 0;
        lockTimerMs = 0;
        lockResets = 0;
        softDropAccumMs = 0;
        lastActionWasRotate = false;
        lastClearedRows = 0;
        lastClearedRowIndices = new int[0];
        lockCount = 0;
        lastWasPerfectClear = false;
        lastTSpin = Scoring.TSpinState.NONE;
        playTimeMs = 0;
        pieceCount = 0;
        tetrisCount = 0;
        tspinCount = 0;
        garbageAccumMs = 0;
        lastGarbageHole = -1;
        garbageLinesRisen = 0;
        endgameStage = 0;
        endgameAdvancePending = false;
        endgameTransitionMs = 0;
        // 残局模式：开局就摆好预置堆叠。必须在 spawnNext 之前，
        // 否则第一个方块会按"空盘"算落点，视觉上先出现在空盘再被压上来。
        // 播种用「每行洞数」而不是「行数」：关数越大，洞越多（见 GameMode 关卡表）。
        if (this.mode.prefillRows > 0) {
            board.seedGarbage(GameMode.endgameHolesPerRow(endgameStage), garbageRnd);
        }
        ensurePreview();
        spawnNext();
        phase = Phase.RUNNING;
    }

    /** 回 READY，不开始新局。 */
    public void resetToReady() {
        board.reset();
        scoring.reset();
        preview.clear();
        hold = null;
        holdUsed = false;
        current = null;
        playTimeMs = 0;
        pieceCount = 0;
        tetrisCount = 0;
        tspinCount = 0;
        garbageAccumMs = 0;
        lastGarbageHole = -1;
        garbageLinesRisen = 0;
        endgameStage = 0;
        endgameAdvancePending = false;
        endgameTransitionMs = 0;
        phase = Phase.READY;
    }

    public void pause() {
        if (phase == Phase.RUNNING) {
            phaseBeforePause = phase;
            phase = Phase.PAUSED;
        }
    }

    public void resume() {
        if (phase == Phase.PAUSED) {
            phase = Phase.RUNNING;
            // 暂停期间的时间不计入重力/锁定：清空累加器，避免恢复时"跳帧"
            gravityAccumMs = 0;
            lockTimerMs = 0;
            softDropAccumMs = 0;
            dasTimerMs = 0;
            arrTimerMs = 0;
        }
    }

    /** 暂停/继续切换，UI 用。 */
    public void togglePause() {
        if (phase == Phase.RUNNING) pause();
        else if (phase == Phase.PAUSED) resume();
    }

    // ================================================================ 主推进

    /**
     * 推进一帧。
     *
     * @param dtMs 距上一帧的毫秒数。调用方应已钳制上限（如 100ms），
     *             防止系统休眠后一次性落下几十格。
     */
    public void tick(long dtMs) {
        if (phase != Phase.RUNNING) return;
        if (dtMs <= 0) return;

        // 残局过场：上一关已清、下一关未开。只走倒计时——不生成新块、不跑重力、
        // 也不计入用时（停顿不是玩家在玩）。倒计时归零才真正播种下一关。
        if (endgameAdvancePending) {
            endgameTransitionMs -= dtMs;
            if (endgameTransitionMs > 0) return;
            endgameTransitionMs = 0;
            endgameAdvancePending = false;
            board.reset();
            board.seedGarbage(GameMode.endgameHolesPerRow(endgameStage), garbageRnd);
            current = null;
            gravityAccumMs = 0;
            softDropAccumMs = 0;
            lockTimerMs = 0;
            spawnNext();
            return;
        }

        playTimeMs += dtMs;

        // Ultra：到时即结束，算"完成"而非顶死
        if (mode == GameMode.ULTRA && mode.timeLimitMs > 0 && playTimeMs >= mode.timeLimitMs) {
            playTimeMs = mode.timeLimitMs;
            phase = Phase.OVER;
            won = true;
            current = null;
            return;
        }

        pollHorizontal(dtMs);

        if (current == null) return;

        // 垃圾行上升：按固定间隔从底部推入带洞的整行，逼玩家持续消行。
        // 放在重力处理之前：推入会抬高当前方块一格，先处理完再走重力，避免同帧二次位移。
        if (garbageEnabled && garbageIntervalMs > 0) {
            garbageAccumMs += dtMs;
            while (garbageAccumMs >= garbageIntervalMs) {
                garbageAccumMs -= garbageIntervalMs;
                if (!pushGarbageLine()) break;   // 已判负，停止继续推
            }
        }
        if (current == null) return;

        // 软降优先于重力
        if (downDown) {
            softDropAccumMs += dtMs;
            long step = Gravity.softDropIntervalMs(scoring.level());
            while (softDropAccumMs >= step) {
                softDropAccumMs -= step;
                if (!tryStepDown(true)) break;
            }
        }

        // 重力
        if (!downDown) {
            gravityAccumMs += dtMs;
            long interval = Gravity.intervalMs(scoring.level());
            while (gravityAccumMs >= interval) {
                gravityAccumMs -= interval;
                if (!tryStepDown(false)) {
                    // 落不动就停：清空余量，避免下一个方块生成时瞬间连落
                    gravityAccumMs = 0;
                    break;
                }
            }
        }

        // 锁定延迟
        if (current != null) {
            if (isGrounded()) {
                lockTimerMs += dtMs;
                if (lockTimerMs >= lockDelayMs) {
                    lockPiece();
                }
            } else {
                lockTimerMs = 0;
            }
        }
    }

    /** 水平输入：DAS 到达后按 ARR 连发。 */
    private void pollHorizontal(long dtMs) {
        int dir = leftDown && rightDown ? lastDir
                : leftDown ? -1
                : rightDown ? 1 : 0;
        if (dir == 0) {
            dasTimerMs = 0;
            arrTimerMs = 0;
            return;
        }
        dasTimerMs += dtMs;
        if (dasTimerMs < dasMs) return;

        arrTimerMs += dasTimerMs - dasMs;
        dasTimerMs = dasMs;   // 封顶，避免累加无限增长

        // ARR=0 时也至少走 1 格，并限制单帧 10 格，防止死循环
        long arr = Math.max(1, arrMs);
        int moved = 0;
        while (arrTimerMs >= arr && moved < 10) {
            if (!move(dir)) break;
            arrTimerMs -= arr;
            moved++;
        }
    }

    // ================================================================ 操作

    public boolean moveLeft()  { return move(-1); }
    public boolean moveRight() { return move(1); }

    /** 水平移动一格。成功则重置锁定计时（受上限约束）。 */
    public boolean move(int dir) {
        if (phase != Phase.RUNNING || current == null) return false;
        Piece test = current.moved(dir, 0);
        if (!board.fits(test)) return false;
        current = test;
        lastActionWasRotate = false;
        onSuccessfulMove();
        return true;
    }

    public boolean rotateCW()  { return rotate(true); }
    public boolean rotateCCW() { return rotate(false); }

    /**
     * 180° 旋转。
     *
     * <p>商业版普遍支持（堆顶救场的关键操作）。SRS 官方未定义 180° 踢墙表，
     * 这里用 {@link SRS#offsets} 里的简化表，见那边的说明。
     *
     * @return 是否成功。O 块恒为 true（形状不变，但仍算旋转动作）
     */
    public boolean rotate180() {
        if (phase != Phase.RUNNING || current == null) return false;
        if (current.type == PieceType.O) {
            lastActionWasRotate = true;
            return true;
        }
        int to = (current.rot + 2) % 4;
        return applyRotation(to);
    }

    /**
     * 按 SRS 旋转，依次尝试踢墙偏移。
     *
     * @return 是否成功。O 块旋转恒为 true（位置不变）。
     */
    public boolean rotate(boolean cw) {
        if (phase != Phase.RUNNING || current == null) return false;
        if (current.type == PieceType.O) {
            // O 的 4 个朝向形状相同，旋转不改变任何东西；但仍算"旋转动作"
            lastActionWasRotate = true;
            return true;
        }
        int to = (current.rot + (cw ? 1 : 3)) % 4;
        return applyRotation(to);
    }

    /** 把当前方块转到目标朝向，按 SRS 表依次试偏移；成功则重置锁定计时。 */
    private boolean applyRotation(int to) {
        int from = current.rot;
        int[][] offsets = SRS.offsets(current.type, from, to);
        for (int[] off : offsets) {
            Piece test = new Piece(current.type, to, current.x + off[0], current.y + off[1]);
            if (board.fits(test)) {
                current = test;
                lastActionWasRotate = true;
                onSuccessfulMove();
                return true;
            }
        }
        return false;
    }

    /** 软降一格：成功则 +1 分。 */
    public boolean softDropStep() {
        if (phase != Phase.RUNNING || current == null) return false;
        boolean ok = tryStepDown(true);
        return ok;
    }

    private boolean tryStepDown(boolean fromSoftDrop) {
        if (current == null) return false;
        Piece test = current.moved(0, 1);
        if (!board.fits(test)) return false;
        current = test;
        if (fromSoftDrop) scoring.addSoftDrop(1);
        // 注意：下落不重置锁定计时（只有横移/旋转才重置）
        return true;
    }

    /**
     * 硬降：落到底并立即锁定。
     *
     * @return 下落格数，UI 可用来做冲击效果。
     */
    public int hardDrop() {
        if (phase != Phase.RUNNING || current == null) return 0;
        int dist = 0;
        while (true) {
            Piece test = current.moved(0, 1);
            if (!board.fits(test)) break;
            current = test;
            dist++;
        }
        scoring.addHardDrop(dist);
        lockPiece();
        return dist;
    }

    /** Hold：每块限一次。 */
    public void hold() {
        if (phase != Phase.RUNNING || current == null || holdUsed) return;
        PieceType cur = current.type;
        if (hold == null) {
            hold = cur;
            spawnNext();
        } else {
            PieceType swapped = hold;
            hold = cur;
            current = Piece.spawn(swapped);
            if (!board.fits(current)) {
                // 交换后放不下 = Block Out
                current = null;
                phase = Phase.OVER;
                return;
            }
            lockTimerMs = 0;
            lockResets = 0;
            gravityAccumMs = 0;
        }
        holdUsed = true;
    }

    /** 移动/旋转成功后的公共处理：触底时重置锁定计时，受 15 次上限约束。 */
    private void onSuccessfulMove() {
        if (isGrounded() && lockResets < MAX_LOCK_RESETS) {
            lockTimerMs = 0;
            lockResets++;
        }
    }

    // ================================================================ 锁定与生成

    public boolean isGrounded() {
        if (current == null) return false;
        return !board.fits(current.moved(0, 1));
    }

    private void lockPiece() {
        if (current == null) return;

        // Lock Out：整个方块锁定在可见区之上
        if (current.isAboveVisibleArea()) {
            current = null;
            phase = Phase.OVER;
            return;
        }

        Scoring.TSpinState ts = evaluateTSpin();
        lastTSpin = ts;

        board.place(current);

        // 先记下满行行号——clearLines 之后行号就失效了，而 UI 的消行动画要用它
        lastClearedRowIndices = board.fullRows();
        int cleared = board.clearLines();
        lastClearedRows = cleared;
        lockCount++;
        pieceCount++;
        if (cleared == 4) tetrisCount++;
        if (ts != Scoring.TSpinState.NONE) tspinCount++;
        boolean perfect = cleared > 0 && board.isEmpty();
        lastWasPerfectClear = perfect;
        scoring.apply(cleared, ts, perfect);

        // Sprint：达到目标行数即通关，不再生成下一块
        if (mode == GameMode.SPRINT && scoring.lines() >= mode.goalLines) {
            current = null;
            phase = Phase.OVER;
            won = true;
            return;
        }

        // 残局：预置的垃圾被全部消掉即算"清掉一关"。用「还有没有垃圾行」判定而不是消行数，
        // 这样玩家消掉的自己拼的行不会被误算成"解决了残局"。
        if (mode == GameMode.ENDGAME && board.garbageRows() == 0) {
            current = null;
            // 还有下一关：先进过场停顿，倒计时结束才播种下一关（不清分数与用时）。
            // 关号在这里就前进，好让 UI 的过场提示显示的是"即将开始的第几关"。
            if (endgameStage + 1 < GameMode.endgameStages()) {
                endgameStage++;
                board.reset();
                endgameAdvancePending = true;
                endgameTransitionMs = GameMode.ENDGAME_TRANSITION_MS;
                return;
            }
            // 最后一关也清空 → 整个残局通关
            phase = Phase.OVER;
            won = true;
            return;
        }

        current = null;
        spawnNext();
    }

    private void spawnNext() {
        ensurePreview();
        PieceType type = preview.poll();
        ensurePreview();

        Piece p = Piece.spawn(type);
        if (!board.fits(p)) {
            current = null;
            phase = Phase.OVER;   // Block Out
            return;
        }
        current = p;
        lockTimerMs = 0;
        lockResets = 0;
        gravityAccumMs = 0;
        softDropAccumMs = 0;
        lastActionWasRotate = false;
        holdUsed = false;   // 新方块生成 = Hold 机会刷新。不在这里清会让新块无法 Hold
    }

    private void ensurePreview() {
        while (preview.size() < PREVIEW_COUNT + 1) {
            preview.addLast(bag.next());
        }
    }

    // ================================================================ 垃圾行

    /**
     * 推入一行垃圾：棋盘整体上移一格、底部补一行带洞的垃圾，当前方块同步上移一格。
     *
     * <p>洞列随机，且刻意避开上一行的洞列，防止连续多行同列形成一条"竖井"，
     * 那样玩家几乎无法自救。顶部溢出（推入会挤出隐藏区内容）或当前方块被顶出棋盘
     * 都判定为负。
     *
     * @return 是否成功推入；false 表示已判负。
     */
    private boolean pushGarbageLine() {
        int hole = garbageRnd.nextInt(Board.COLS);
        if (hole == lastGarbageHole) hole = (hole + 1) % Board.COLS;
        lastGarbageHole = hole;

        // 顶部隐藏区已被占用 → 再推就把内容挤出棋盘，判负（Board 保持原样）
        if (!board.riseGarbageLine(hole)) {
            current = null;
            phase = Phase.OVER;
            return false;
        }
        garbageLinesRisen++;

        // 只搬动被新堆叠顶到的方块：若方块不受影响就原地不动（避免方块尚在生成区时被强行顶出）。
        if (current != null) {
            if (!board.fits(current)) {
                Piece up = current.moved(0, -1);
                if (!board.fits(up)) {
                    current = null;
                    phase = Phase.OVER;
                    return false;
                }
                current = up;
            }
            lockTimerMs = 0;   // 局面变了，重新计时
        }
        return true;
    }

    // ================================================================ T-Spin

    /**
     * T-Spin 判定（简化 3 角规则，见详细设计 §4.4）。
     *
     * <p>三个条件同时成立才算：类型是 T、最后动作是旋转、中心周围四角至少 3 个被占。
     * 前角（尖端两侧）两个都被占为 FULL，只有一个为 MINI。
     */
    private Scoring.TSpinState evaluateTSpin() {
        if (current == null || current.type != PieceType.T) return Scoring.TSpinState.NONE;
        if (!lastActionWasRotate) return Scoring.TSpinState.NONE;

        int cx = current.x + 1, cy = current.y + 1;
        boolean tl = blocked(cx - 1, cy - 1);
        boolean tr = blocked(cx + 1, cy - 1);
        boolean bl = blocked(cx - 1, cy + 1);
        boolean br = blocked(cx + 1, cy + 1);

        int corners = (tl ? 1 : 0) + (tr ? 1 : 0) + (bl ? 1 : 0) + (br ? 1 : 0);
        if (corners < 3) return Scoring.TSpinState.NONE;

        // 前角 = 尖端方向的两个对角
        boolean frontA, frontB;
        switch (current.rot) {
            case 0 -> { frontA = tl; frontB = tr; }   // 尖朝上
            case 1 -> { frontA = tr; frontB = br; }   // 尖朝右
            case 2 -> { frontA = bl; frontB = br; }   // 尖朝下
            default -> { frontA = tl; frontB = bl; }  // 尖朝左
        }
        return (frontA && frontB) ? Scoring.TSpinState.FULL : Scoring.TSpinState.MINI;
    }

    /** 墙/地面/已占用都算"阻挡"。y &lt; 0 视为墙。 */
    private boolean blocked(int x, int y) {
        if (x < 0 || x >= Board.COLS || y >= Board.ROWS) return true;
        if (y < 0) return true;
        return board.isOccupied(x, y);
    }

    // ================================================================ 输入设置

    public void setLeftDown(boolean down) {
        if (down && !leftDown) {
            leftDown = true;
            lastDir = -1;
            if (phase == Phase.RUNNING) {
                if (move(-1)) dasTimerMs = 0;
                else dasTimerMs = dasMs;   // 贴墙：立即进入连发节奏，避免松手再按的顿挫
            }
        } else if (!down) {
            leftDown = false;
        }
    }

    public void setRightDown(boolean down) {
        if (down && !rightDown) {
            rightDown = true;
            lastDir = 1;
            if (phase == Phase.RUNNING) {
                if (move(1)) dasTimerMs = 0;
                else dasTimerMs = dasMs;
            }
        } else if (!down) {
            rightDown = false;
        }
    }

    public void setDownDown(boolean down) {
        this.downDown = down;
        if (!down) softDropAccumMs = 0;
    }

    public void releaseAllInput() {
        leftDown = rightDown = downDown = false;
        dasTimerMs = arrTimerMs = 0;
    }

    // ================================================================ 查询

    public Phase phase() { return phase; }
    public Board board() { return board; }
    public Piece current() { return current; }
    public PieceType heldPiece() { return hold; }
    public boolean holdUsed() { return holdUsed; }
    public Scoring scoring() { return scoring; }
    public int lockResets() { return lockResets; }
    public long lockTimerMs() { return lockTimerMs; }

    // ---- 统计访问器（数据面板）----
    public long playTimeMs() { return playTimeMs; }
    public int pieceCount() { return pieceCount; }
    public int tetrisCount() { return tetrisCount; }
    public int tspinCount() { return tspinCount; }

    // ---- 模式 ----
    public GameMode mode() { return mode; }
    /** 是否"达成目标"结束（冲刺通关/限时结束），而非顶部堆满。 */
    public boolean won() { return won; }
    /** 残局当前关号（0 起）。其他模式恒为 0。 */
    public int endgameStage() { return endgameStage; }
    /** 残局当前关的预置行数；非残局模式返回 0。供 UI 显示进度。 */
    public int endgameRows() {
        return mode == GameMode.ENDGAME ? GameMode.endgameRows(endgameStage) : 0;
    }
    /** 残局当前关的总空格数；非残局模式返回 0。关数越大此值越大，是难度的直接体现。 */
    public int endgameHoles() {
        return mode == GameMode.ENDGAME ? GameMode.endgameHoles(endgameStage) : 0;
    }
    /** 残局是否处于过关后的过场停顿中。UI 用它决定是否打出"下一关"提示。 */
    public boolean endgameAdvancePending() { return endgameAdvancePending; }
    /** 过场停顿剩余毫秒；未在过场中返回 0。 */
    public long endgameTransitionMs() { return endgameTransitionMs; }

    // ---- 垃圾行 ----
    public void setGarbageEnabled(boolean on) { this.garbageEnabled = on; }
    public boolean garbageEnabled() { return garbageEnabled; }
    public void setGarbageIntervalMs(int ms) { this.garbageIntervalMs = Math.max(0, ms); }
    public int garbageIntervalMs() { return garbageIntervalMs; }
    /** 本局已推入的垃圾行数。 */
    public int garbageLinesRisen() { return garbageLinesRisen; }
    /** 距下一行垃圾还剩的毫秒数；未启用返回 -1。供 UI 显示倒计时。 */
    public long msToNextGarbage() {
        if (!garbageEnabled || garbageIntervalMs <= 0) return -1;
        long left = garbageIntervalMs - garbageAccumMs;
        return Math.max(0, left);
    }

    /** 每秒落块数（PPS）。前 0.5 秒内样本太小，返回 0 避免显示夸张数字。 */
    public double pps() {
        if (playTimeMs < 500) return 0;
        return pieceCount / (playTimeMs / 1000.0);
    }
    public int lastClearedRows() { return lastClearedRows; }
    /** 最近一次锁定消除的行号（消行前的行号）。供 UI 做消行动画。 */
    public int[] lastClearedRowIndices() { return lastClearedRowIndices; }
    /** 累计锁定次数。UI 用它检测"刚刚锁定了一块"，以触发音效与动画。 */
    public int lockCount() { return lockCount; }
    public boolean lastWasPerfectClear() { return lastWasPerfectClear; }
    public Scoring.TSpinState lastTSpin() { return lastTSpin; }

    /** 预览队列的只读快照（最多 5 个）。 */
    public java.util.List<PieceType> preview() {
        java.util.List<PieceType> out = new java.util.ArrayList<>(PREVIEW_COUNT);
        int i = 0;
        for (PieceType t : preview) {
            if (i++ >= PREVIEW_COUNT) break;
            out.add(t);
        }
        return out;
    }

    /** Ghost 落点 y（当前方块若直落到底的位置）。 */
    public int ghostY() {
        if (current == null) return 0;
        int y = current.y;
        while (board.fits(new Piece(current.type, current.rot, current.x, y + 1))) {
            y++;
        }
        return y;
    }

    public Piece ghostPiece() {
        if (current == null) return null;
        return new Piece(current.type, current.rot, current.x, ghostY());
    }

    // ---- 配置 ----
    public void setDasMs(int ms)  { this.dasMs = Math.max(0, ms); }
    public void setArrMs(int ms)  { this.arrMs = Math.max(0, ms); }
    public int dasMs() { return dasMs; }
    public int arrMs() { return arrMs; }

    public void setLockDelayMs(int ms) { this.lockDelayMs = Math.max(0, ms); }
    public int lockDelayMs() { return lockDelayMs; }

    public void setGhostEnabled(boolean on) { this.ghostEnabled = on; }
    public boolean ghostEnabled() { return ghostEnabled; }
}
