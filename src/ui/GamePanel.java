package ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;

import audio.SoundPlayer;
import audio.MusicPlayer;
import audio.Sfx;
import game.Board;
import game.GameMode;
import game.GameState;
import game.Piece;
import game.PieceType;
import game.Scoring;

/**
 * 棋盘与 HUD 的 Java2D 自绘面板，同时负责把键盘输入翻译成内核调用。
 *
 * <p>绘制是<b>只读</b>的：paintComponent 只读 GameState，绝不修改它。
 * 修改只发生在事件回调与 Timer 的 tick 里。这条纪律让"画面与逻辑不一致"这类
 * bug 无处藏身。
 */
public final class GamePanel extends JPanel {

    // ---- 布局常量（基准值 × Theme.SCALE，整体等比放大）----
    private static final int PAD = Theme.px(12);
    private static final int SIDEBAR_W = Theme.px(140);
    private static final int GAP = Theme.px(12);
    /** 顶部工具条由外壳的 Swing 组件提供，面板内部不再预留高度。 */
    private static final int TOPBAR_H = 0;
    private static final int HINT_H = Theme.px(32);
    private static final int MIN_CELL = Theme.px(12);

    /** 局部缩放助手：把所有基准像素值换算成当前界面尺寸。 */
    private static int s(int v) { return Theme.px(v); }

    /** 帧间隔：60fps。Timer 不保证精确，但重力按毫秒累加，抖动不影响游戏速度。 */
    private static final int FRAME_MS = 16;

    /** 单帧最大推进时间。系统休眠/拖窗口后 dt 可能是几秒，钳制防"瞬间落下几十格"。 */
    private static final long MAX_DT_MS = 100;

    private static final int CLEAR_ANIM_MS = 120;

    private final GameState game = new GameState();
    private final Settings settings;
    /** 当前选择的游戏模式（马拉松/冲刺/限时）。startGame 会把它传给内核。 */
    private GameMode mode = GameMode.MARATHON;
    private final SoundPlayer sound;
    /** 背景音乐。与音效分开一条线路，见 audio.MusicPlayer 的类注释。 */
    private final MusicPlayer music;

    private final Timer timer;
    private long lastTickMs;
    /** 上一次真正触发重绘时的视图签名；配合 paintSigValid 做脏检查。 */
    private long lastPaintSig;
    private boolean paintSigValid;

    // ---- 动画/事件检测 ----
    private int lastSeenLockCount;
    /**
     * 本次锁定由硬降触发。
     *
     * <p>硬降时 {@code GamePanel} 已经播过 HARD_DROP 撞击音，{@code detectEvents}
     * 随后又会看到 lockCount 变化再播一次 LOCK。两个低频音几乎同时叠在一起，
     * 结果是"嗡"成一团、反而比单个更闷。用这个一次性标记让 LOCK 让位。
     * 注意只抑制 LOCK：硬降若带消行，消行音必须照常播。
     */
    private boolean lockSfxConsumedByHardDrop;
    /**
     * 硬降键当前是否处于"按住未松"状态。
     *
     * <p>系统按键自动重复会持续产生 KEY_PRESSED，{@code pressed SPACE} 的绑定
     * 每重复一次就触发一次硬降，按住空格会连续把方块一块块砸下去。
     * 用这个标记把硬降锁成"按一下掉一个"，直到收到 released 才复位。
     */
    private boolean hardDropHeld;
    private int lastSeenLevel = 1;
    private int lastSeenScore;
    private int lastSeenLines;
    private int[] clearingRows = new int[0];
    private long clearAnimStartMs;
    private boolean clearAnimating;
    private long levelUpBannerStartMs;
    private int bannerLevel;

    // ---- 布局缓存（每次 resize 重算）----
    private int cell = Theme.px(30);
    private int boardX, boardY, boardW, boardH;

    /** 面板回调：游戏结束、需要重绘外壳等。 */
    public interface Listener {
        void onGameOver(int score, boolean newRecord);
        void onPhaseChanged();

        /** 模式被键盘切走时回调，外壳据此同步下拉框。默认空实现，老调用方无需改。 */
        default void onModeChanged(GameMode m) {}
    }

    private Listener listener;
    private boolean recordSaved;

    public GamePanel(Settings settings, SoundPlayer sound) {
        this(settings, sound, new MusicPlayer());
    }

    /**
     * @param music 背景音乐播放器；传 null 表示本实例不播音乐（无头测试用）
     */
    public GamePanel(Settings settings, SoundPlayer sound, MusicPlayer music) {
        this.settings = settings;
        this.sound = sound;
        this.music = music;
        applySettingsToGame();
        setBackground(Theme.BG);
        setFocusable(true);
        setPreferredSize(new Dimension(Theme.px(760), Theme.px(720)));

        installKeyBindings();
        installMouse();

        timer = new Timer(FRAME_MS, e -> onFrame());
        timer.setCoalesce(true);
        timer.start();
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    public GameState game() {
        return game;
    }

    /** 把设置同步到内核（DAS/ARR/锁定延迟/Ghost），并按新键位重装输入绑定。 */
    public void applySettingsToGame() {
        game.setDasMs(settings.dasMs);
        game.setArrMs(settings.arrMs);
        game.setLockDelayMs(settings.lockDelayMs);
        game.setGhostEnabled(settings.ghost);
        game.setGarbageEnabled(settings.garbage);
        game.setGarbageIntervalMs(settings.garbageIntervalMs);
        sound.setVolume(settings.volume);
        sound.setMuted(!settings.sound || externalMute);
        applyMusicSettings();
        reinstallKeyBindings();
    }

    /** 把音乐相关设置同步到播放器（音量/静音/曲目/总开关）。 */
    private void applyMusicSettings() {
        if (music == null) return;
        music.setVolume(settings.volume);
        music.setMuted(!settings.music || externalMute);
        music.setTrack(settings.musicTrackOrDefault());
    }

    /**
     * run.sh --mute 的启动静音：只对本次会话生效力，不改写玩家存档里的开关。
     */
    private boolean externalMute;

    /** 强制静音（--mute）；与设置里的 sound/music 开关叠加生效。 */
    public void setExternalMute(boolean m) {
        externalMute = m;
        applySettingsToGame();
    }

    // ================================================================ 生命周期

    /** 切换模式；不自动重开，避免玩到一半被切走。 */
    public void setMode(GameMode m) {
        if (m != null) mode = m;
    }

    public GameMode mode() { return mode; }

    public void startGame() {
        game.start(mode);
        hardDropHeld = false;
        recordSaved = false;
        lastSeenLockCount = 0;
        lastSeenLevel = game.scoring().level();
        lastSeenScore = game.scoring().score();
        lastSeenLines = game.scoring().lines();
        clearAnimating = false;
        levelUpBannerStartMs = 0;
        lastTickMs = System.currentTimeMillis();
        requestFocusInWindow();
        startMusic();
        repaint();
        firePhaseChanged();
    }

    /**
     * 开始播放背景音乐。
     *
     * <p>没开音乐开关、或本环境没有声卡时，{@code play()} 自然不会出声——
     * 这里不额外判断 {@code settings.music}，因为静音状态已经同步给播放器了，
     * 两处各判一次反而容易在"设置里刚打开音乐"时漏掉。
     */
    private void startMusic() {
        if (music == null) return;
        applyMusicSettings();
        music.play();
    }

    /**
     * 窗口失去焦点时调用：对局中自动暂停，避免切到别的应用后还在跑。
     * 已经是 PAUSED/READY/OVER 时不动（不能用 togglePause，否则会反向恢复）。
     */
    public void pauseIfRunning() {
        if (game.phase() == GameState.Phase.RUNNING) togglePause();
    }

    public void togglePause() {
        game.togglePause();
        // 暂停恢复后重置时间基准，避免把暂停时长算进重力
        lastTickMs = System.currentTimeMillis();
        if (music != null) {
            // 暂停时音乐也该停：一直响着的背景音会让"暂停"这个状态失去意义
            if (game.phase() == GameState.Phase.PAUSED) music.pause();
            else if (game.phase() == GameState.Phase.RUNNING) music.play();
        }
        repaint();
        firePhaseChanged();
    }

    /** 对局结束后停掉音乐，避免结算界面还在放进行曲。 */
    private void stopMusic() {
        if (music != null) music.pause();
    }

    // ================================================================ 主循环

    private void onFrame() {
        long now = System.currentTimeMillis();
        long dt = now - lastTickMs;
        lastTickMs = now;
        if (dt > MAX_DT_MS) dt = MAX_DT_MS;

        if (game.phase() != GameState.Phase.RUNNING) {
            // 非对局态（READY / PAUSED / OVER）画面本身静止：只有短时动画
            // （消行闪光、升级横幅）还没播完时才需要补帧。此前这里无条件
            // 每 16ms 整屏重绘，启动停在 READY 遮罩上空闲就烧掉半个核。
            if (hasActiveAnimation(now)) repaint();
            return;
        }

        game.tick(dt);
        detectEvents(now);

        // 对局中也不是每帧画面都会变：重力每格间隔通常是几百毫秒到 1 秒，
        // 期间的 60 帧里大半是空帧。此前无条件 repaint() 让整屏抗锯齿绘制
        // 持续占用约 3/4 个核（实测 72%）。这里按「视图签名」做脏检查，
        // 状态没变就不重绘；动画活跃时强制逐帧。
        long sig = viewSignature();
        boolean animating = hasActiveAnimation(now);
        if (!paintSigValid || animating || sig != lastPaintSig) {
            paintSigValid = true;
            lastPaintSig = sig;
            repaint();
        }
    }

    /** 是否还有画在屏幕上的短时动画需要逐帧推进。 */
    private boolean hasActiveAnimation(long now) {
        if (clearAnimating && now - clearAnimStartMs < CLEAR_ANIM_MS) return true;
        if (levelUpBannerStartMs > 0 && now - levelUpBannerStartMs < 900) return true;
        // 残局过关横幅的淡入淡出由剩余过渡毫秒驱动，也在逐帧变化
        return game.endgameAdvancePending()
                && game.phase() == GameState.Phase.RUNNING;
    }

    /**
     * paintComponent 所依赖状态的紧凑签名，用来判断「画面是否可能变化」。
     *
     * <p>必须覆盖 paint 会读到的<b>每一个</b>可变来源：棋盘每格（含垃圾标记）、
     * 当前方块、Ghost、Hold、计分、预览、统计、残局进度、垃圾倒计时与动画标记。
     * 漏一项就会表现为「操作了但画面不更新」——比多画几帧严重得多。
     *
     * <p>成本：每帧 200 格扫描 + 几十次整数混合，远低于一次整屏 Java2D 重绘。
     */
    private long viewSignature() {
        long h = 1125899906842597L;
        Board b = game.board();
        for (int y = 0; y < Board.ROWS; y++) {
            for (int x = 0; x < Board.COLS; x++) {
                PieceType t = b.at(x, y);
                int code = t == null ? 0
                        : t.ordinal() + 1 + (b.isGarbage(x, y) ? 16 : 0);
                h = h * 31 + code;
            }
        }
        Piece cur = game.current();
        if (cur != null) {
            h = h * 31 + cur.type.ordinal();
            h = h * 31 + cur.rot;
            h = h * 31 + cur.x;
            h = h * 31 + cur.y;
        }
        h = h * 31 + (game.ghostEnabled() ? 1 : 0);
        h = h * 31 + game.ghostY();
        PieceType held = game.heldPiece();
        h = h * 31 + (held == null ? -1 : held.ordinal());
        h = h * 31 + (game.holdUsed() ? 1 : 0);

        Scoring s = game.scoring();
        h = h * 31 + s.score();
        h = h * 31 + s.lines();
        h = h * 31 + s.level();
        h = h * 31 + s.combo();
        h = h * 31 + (s.backToBack() ? 1 : 0);
        h = h * 31 + s.lastGain();

        for (PieceType p : game.preview()) {
            h = h * 31 + (p == null ? 0 : p.ordinal() + 1);
        }

        // 界面上的用时/PPS/倒计时只精确到 0.5s 或 1s：用粗粒度让签名别每帧抖动
        h = h * 31 + (int) (game.playTimeMs() / 500);
        h = h * 31 + game.pieceCount();
        h = h * 31 + game.tetrisCount();
        h = h * 31 + game.tspinCount();
        h = h * 31 + game.lockCount();

        h = h * 31 + game.mode().ordinal();
        h = h * 31 + game.endgameStage();
        h = h * 31 + (game.endgameAdvancePending() ? 1 : 0);
        h = h * 31 + game.endgameRows();
        h = h * 31 + game.endgameHoles();
        h = h * 31 + (int) (game.endgameTransitionMs() / 50);

        h = h * 31 + (game.garbageEnabled() ? 1 : 0);
        h = h * 31 + game.garbageLinesRisen();
        h = h * 31 + (int) ((game.msToNextGarbage() + 500) / 1000);
        return h;
    }

    /**
     * 从内核状态的变化反推"刚刚发生了什么"，用来触发音效与动画。
     *
     * <p>为什么不在核心里发事件：那会让内核依赖回调机制，增加测试负担。
     * 这里用"比对上一次快照"的方式，逻辑集中在一处，且内核保持纯函数式。
     */
    private void detectEvents(long now) {
        Scoring s = game.scoring();

        // 锁定事件
        if (game.lockCount() != lastSeenLockCount) {
            lastSeenLockCount = game.lockCount();
            // 一次性标记，先取走再清空：无论下面走消行还是普通锁定，都不能残留到下一次
            boolean fromHardDrop = lockSfxConsumedByHardDrop;
            lockSfxConsumedByHardDrop = false;
            int cleared = game.lastClearedRows();
            boolean tSpin = game.lastTSpin() != Scoring.TSpinState.NONE;
            if (cleared > 0) {
                clearingRows = game.lastClearedRowIndices();
                clearAnimStartMs = now;
                clearAnimating = true;
            }
            Sfx sfx = lockSfx(cleared, tSpin, fromHardDrop);
            if (sfx != null) sound.play(sfx);
        }

        // 升级
        if (s.level() > lastSeenLevel) {
            bannerLevel = s.level();
            levelUpBannerStartMs = now;
            sound.play(Sfx.LEVEL_UP);
        }
        lastSeenLevel = s.level();
        lastSeenScore = s.score();
        lastSeenLines = s.lines();

        // 结束
        if (game.phase() == GameState.Phase.OVER && !recordSaved) {
            recordSaved = true;
            // 达成目标（Sprint 消满 / Ultra 到点）是胜利，不能播和顶死一样的下行丧气音
            sound.play(game.won() ? Sfx.WIN : Sfx.GAME_OVER);
            stopMusic();
            boolean record = settings.saveHighScoreIfBetter(game.mode(), s.score());
            if (listener != null) listener.onGameOver(s.score(), record);
            firePhaseChanged();
        }
    }

    /**
     * 决定一次锁定该播哪个音效。返回 null 表示不播。
     *
     * <p>抽成静态纯函数是为了让这几条分支能被无头断言，而不必真的凑出一台声卡。
     * 之前 T-Spin <b>无消行</b>落进了"普通锁定"分支，导致 400 分的高难度操作
     * 和随手落地听起来一模一样——正是缺少这类可测覆盖才会漏掉。
     *
     * @param cleared      本次消除行数
     * @param tSpin        是否 T-Spin（含 MINI）
     * @param fromHardDrop 调用方是否已经播过硬降撞击音
     */
    static Sfx lockSfx(int cleared, boolean tSpin, boolean fromHardDrop) {
        if (cleared > 0) {
            if (tSpin) return Sfx.TSPIN;
            return switch (cleared) {
                case 1 -> Sfx.CLEAR_1;
                case 2 -> Sfx.CLEAR_2;
                case 3 -> Sfx.CLEAR_3;
                default -> Sfx.CLEAR_4;
            };
        }
        // T-Spin 无消行同样值 400 分，计分认了它，音效也必须认
        if (tSpin) return Sfx.TSPIN;
        // 硬降已播过撞击音，这里再播闷响只会糊成一片
        if (fromHardDrop) return null;
        return Sfx.LOCK;
    }

    // ================================================================ 输入

    /** 已绑定的 stroke 与 action 名，重装键位时用来精确撤销，避免误伤 Swing 自带的绑定。 */
    private final java.util.List<String> boundStrokes = new java.util.ArrayList<>();
    private final java.util.List<String> boundNames = new java.util.ArrayList<>();

    private void installKeyBindings() {
        reinstallKeyBindings();
    }

    /**
     * 按当前设置重装全部键位。
     *
     * <p>设置面板改了键之后必须重装，否则新键不生效；先精确移除上一次装的项，
     * 只动自己加的那些，不碰 Swing 的默认焦点遍历绑定。
     */
    void reinstallKeyBindings() {
        InputMap im = getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap am = getActionMap();
        for (String s : boundStrokes) im.remove(KeyStroke.getKeyStroke(s));
        for (String n : boundNames) am.remove(n);
        boundStrokes.clear();
        boundNames.clear();

        // 按住类：方向键常被 Swing 用作焦点遍历，这里全部消费掉
        bindPressRelease(im, am, KeyBindings.Action.LEFT, "left",
                () -> game.setLeftDown(true), () -> game.setLeftDown(false));
        bindPressRelease(im, am, KeyBindings.Action.RIGHT, "right",
                () -> game.setRightDown(true), () -> game.setRightDown(false));
        bindPressRelease(im, am, KeyBindings.Action.DOWN, "down",
                () -> game.setDownDown(true), () -> game.setDownDown(false));

        bindPress(im, am, KeyBindings.Action.ROTATE_CW,  "rotCW",  () -> doRotate(true));
        bindPress(im, am, KeyBindings.Action.ROTATE_CCW, "rotCCW", () -> doRotate(false));
        bindPress(im, am, KeyBindings.Action.ROTATE_180, "rot180", this::doRotate180);
        // 硬降按"按下/松开"成对绑定：按住不放只触发一次（见 hardDropHeld 注释）
        bindPressRelease(im, am, KeyBindings.Action.HARD_DROP, "hardDrop",
                this::onHardDropPressed, () -> hardDropHeld = false);
        bindPress(im, am, KeyBindings.Action.HOLD,       "hold",    this::doHold);

        bindPress(im, am, KeyBindings.Action.PAUSE, "pause", this::togglePause);

        bindPress(im, am, KeyBindings.Action.RESTART, "restart", () -> {
            // OVER / READY 时重开；RUNNING 时不打断玩家
            if (game.phase() != GameState.Phase.RUNNING) startGame();
        });

        bindPress(im, am, KeyBindings.Action.MUTE, "mute", () -> {
            // M 只静音"音效"，不碰背景音乐。
            //
            // 早期版本把两者硬绑在一起（music = sound），看似"一键全静"，实则有毒：
            // 玩家设好"音效开、音乐关"后，按 M 静音再按一次恢复，音乐会被顺带打开，
            // 违反玩家已经做出的选择。音乐是长期偏好，只能在设置面板里改；
            // M 是临时静音，管好音效即可（也符合多数游戏 M 键的惯例）。
            settings.sound = !settings.sound;
            sound.setMuted(!settings.sound);
            settings.save();
            if (listener != null) listener.onPhaseChanged();
            repaint();
        });

        // 模式切换：默认主键盘数字 + 小键盘数字（只绑主键盘时习惯右手小键盘的玩家按了没反应），
        // 现在与其它操作一样可在设置面板里重绑。
        bindPress(im, am, KeyBindings.Action.MODE_MARATHON, "modeMarathon",
                () -> selectMode(GameMode.MARATHON));
        bindPress(im, am, KeyBindings.Action.MODE_SPRINT, "modeSprint",
                () -> selectMode(GameMode.SPRINT));
        bindPress(im, am, KeyBindings.Action.MODE_ULTRA, "modeUltra",
                () -> selectMode(GameMode.ULTRA));
        bindPress(im, am, KeyBindings.Action.MODE_ENDGAME, "modeEndgame",
                () -> selectMode(GameMode.ENDGAME));
    }

    /**
     * 选模式。
     *
     * <p>READY / OVER 下只切选择、不自动开局（玩家还要看清目标再按 Enter）；
     * 对局中（RUNNING / PAUSED）按模式键是明确意图，直接按新模式重开——
     * 早前这里静默 return，玩家点过棋盘（一按即开局）后再按 1/2/3/4
     * 毫无反应，看起来就是"数字键选不了模式"。
     */
    private void selectMode(GameMode m) {
        setMode(m);
        if (listener != null) listener.onModeChanged(m);
        if (game.phase() == GameState.Phase.RUNNING
                || game.phase() == GameState.Phase.PAUSED) {
            startGame();
        }
        repaint();
    }

    /** 按住/松开成对绑定（移动、软降）。 */
    private void bindPressRelease(InputMap im, ActionMap am, KeyBindings.Action a, String name,
                                  Runnable onPress, Runnable onRelease) {
        for (String k : settings.keys(a)) {
            bind(im, am, "pressed " + k,  name + "Down_" + k, onPress);
            bind(im, am, "released " + k, name + "Up_" + k,   onRelease);
        }
    }

    /** 单次触发绑定（旋转、硬降、暂停等）。 */
    private void bindPress(InputMap im, ActionMap am, KeyBindings.Action a, String name, Runnable r) {
        for (String k : settings.keys(a)) {
            bind(im, am, "pressed " + k, name + "_" + k, r);
        }
    }

    private void bind(InputMap im, ActionMap am, String stroke, String name, Runnable action) {
        im.put(KeyStroke.getKeyStroke(stroke), name);
        boundStrokes.add(stroke);
        am.put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
        boundNames.add(name);
    }

    private void doRotate(boolean cw) {
        if (game.phase() != GameState.Phase.RUNNING) return;
        boolean ok = cw ? game.rotateCW() : game.rotateCCW();
        if (ok) sound.play(Sfx.ROTATE);
        repaint();
    }

    private void doRotate180() {
        if (game.phase() != GameState.Phase.RUNNING) return;
        if (game.rotate180()) sound.play(Sfx.ROTATE);
        repaint();
    }

    /** 硬降键按下：同一段按住周期里只响应第一次，自动重复的后续 pressed 全部忽略。 */
    private void onHardDropPressed() {
        if (hardDropHeld) return;
        hardDropHeld = true;
        doHardDrop();
    }

    private void doHardDrop() {
        if (game.phase() != GameState.Phase.RUNNING) return;
        int dist = game.hardDrop();
        if (dist > 0) {
            sound.play(Sfx.HARD_DROP);
            // 让 detectEvents 不要再为这次锁定补一个 LOCK 音
            lockSfxConsumedByHardDrop = true;
        }
        detectEvents(System.currentTimeMillis());
        repaint();
    }

    private void doHold() {
        if (game.phase() != GameState.Phase.RUNNING) return;
        game.hold();
        sound.play(Sfx.HOLD);
        repaint();
    }

    private void installMouse() {
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                // 点击遮罩区域：READY/OVER 开始新局，PAUSED 继续
                switch (game.phase()) {
                    case READY, OVER -> startGame();
                    case PAUSED -> togglePause();
                    default -> { }
                }
            }
        });
    }

    private void firePhaseChanged() {
        if (listener != null) listener.onPhaseChanged();
    }

    // ================================================================ 布局

    private void relayout() {
        int availW = getWidth() - 2 * PAD - 2 * SIDEBAR_W - 2 * GAP;
        int availH = getHeight() - TOPBAR_H - HINT_H - 2 * PAD;
        // 格子必须是整数边长，否则格子之间会出现 1px 的缝隙或重叠
        cell = Math.max(MIN_CELL, Math.min(availW / Board.COLS, availH / Board.ROWS));
        boardW = cell * Board.COLS;
        boardH = cell * Board.ROWS;
        boardX = (getWidth() - boardW) / 2;
        boardY = TOPBAR_H + Math.max(0, (availH - boardH) / 2);
    }

    @Override
    public void setBounds(int x, int y, int width, int height) {
        super.setBounds(x, y, width, height);
        relayout();
    }

    /**
     * 布局度量：{cell, boardX, boardY, boardW, boardH}。
     *
     * <p>包级可见，供 {@link UiSelfTest} 断言几何关系。用像素扫描反推棋盘尺寸会被
     * 网格线打断，测到的不是真实值——直接读度量才可靠。
     */
    int[] layoutMetrics() {
        relayout();
        return new int[]{cell, boardX, boardY, boardW, boardH};
    }

    // ================================================================ 绘制

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        try {
            Theme.aa(g);
            relayout();
            drawBoard(g);
            drawLeftSidebar(g);
            drawRightSidebar(g);
            drawLevelBanner(g);
            drawEndgameStageBanner(g);
            drawHintBar(g);
            drawOverlayIfNeeded(g);
        } finally {
            g.dispose();
        }
    }

    private void drawBoard(Graphics2D g) {
        // 棋盘底
        g.setColor(Theme.BOARD_BG);
        int inset = s(2);
        int radius = s(8);
        g.fillRoundRect(boardX - inset, boardY - inset, boardW + inset * 2, boardH + inset * 2, radius, radius);

        // 网格
        g.setColor(Theme.GRID);
        for (int x = 1; x < Board.COLS; x++) {
            int px = boardX + x * cell;
            g.drawLine(px, boardY, px, boardY + boardH);
        }
        for (int y = 1; y < Board.ROWS; y++) {
            int py = boardY + y * cell;
            g.drawLine(boardX, py, boardX + boardW, py);
        }

        // 已锁定格子
        Board b = game.board();
        for (int y = 0; y < Board.ROWS; y++) {
            for (int x = 0; x < Board.COLS; x++) {
                PieceType t = b.at(x, y);
                if (t != null) {
                    if (b.isGarbage(x, y)) {
                        drawGarbageCell(g, boardX + x * cell, boardY + y * cell, cell);
                    } else {
                        drawCell(g, boardX + x * cell, boardY + y * cell, cell, t, 1.0f);
                    }
                }
            }
        }

        // 消行闪光：行已经逻辑删除了，这里在原行位置闪一下白，
        // 让玩家感知"这一行没了"，而不是"方块凭空消失"
        if (clearAnimating) {
            long elapsed = System.currentTimeMillis() - clearAnimStartMs;
            if (elapsed >= CLEAR_ANIM_MS) {
                clearAnimating = false;
            } else {
                float k = 1f - (float) elapsed / CLEAR_ANIM_MS;
                g.setColor(new Color(1f, 1f, 1f, 0.75f * k));
                for (int row : clearingRows) {
                    // 隐藏区（row < 0）的行不会出现在屏幕上，跳过以免画到棋盘上方
                    if (row < 0 || row >= Board.ROWS) continue;
                    g.fillRect(boardX, boardY + row * cell, boardW, cell);
                }
            }
        }

        // Ghost + 当前方块
        Piece cur = game.current();
        if (cur != null && game.phase() == GameState.Phase.RUNNING) {
            if (game.ghostEnabled()) {
                Piece ghost = game.ghostPiece();
                if (ghost != null && ghost.y != cur.y) {
                    for (int[] c : ghost.cells()) {
                        if (c[1] >= 0 && c[1] < Board.ROWS) {
                            drawGhostCell(g, boardX + c[0] * cell, boardY + c[1] * cell, cell, cur.type);
                        }
                    }
                }
            }
            for (int[] c : cur.cells()) {
                if (c[1] >= 0 && c[1] < Board.ROWS) {
                    drawCell(g, boardX + c[0] * cell, boardY + c[1] * cell, cell, cur.type, 1.0f);
                }
            }
        }

        // 棋盘边框
        g.setColor(Theme.PANEL_LINE);
        g.drawRoundRect(boardX - inset, boardY - inset, boardW + inset * 2, boardH + inset * 2, radius, radius);
    }

    /** 画一个方块格：圆角块 + 顶部高光 + 底部暗边 + 色盲标记点。 */
    private void drawCell(Graphics2D g, int px, int py, int size, PieceType type, float alpha) {
        Color base = Theme.color(type);
        java.awt.Composite old = g.getComposite();
        if (alpha < 1f) {
            g.setComposite(java.awt.AlphaComposite.getInstance(
                    java.awt.AlphaComposite.SRC_OVER, alpha));
        }

        g.setColor(base);
        Theme.roundRect(g, px + 1, py + 1, size - 2, size - 2, Math.max(2, size / 8));

        int band = Math.max(2, Math.round(size * 0.16f));
        g.setColor(new Color(1f, 1f, 1f, 0.30f));
        Theme.roundRect(g, px + 2, py + 2, size - 4, band, Math.max(1, size / 10));
        g.setColor(new Color(0f, 0f, 0f, 0.22f));
        Theme.roundRect(g, px + 2, py + size - band - 2, size - 4, band, Math.max(1, size / 10));

        // 色盲标记点：形状之外的第二重区分
        int pips = Theme.pips(type);
        if (pips > 0 && size >= 14) {
            g.setColor(new Color(0f, 0f, 0f, 0.45f));
            int r = Math.max(1, Math.round(size * 0.055f));
            double ring = size * 0.18;
            double d = size / 2.0;
            for (int i = 0; i < pips; i++) {
                double ang = Math.PI * 2 * i / pips - Math.PI / 2;
                int cx = (int) Math.round(px + d + Math.cos(ang) * ring);
                int cy = (int) Math.round(py + d + Math.sin(ang) * ring);
                g.fillOval(cx - r, cy - r, r * 2, r * 2);
            }
        }
        g.setComposite(old);
    }

    /** 画一格垃圾：同样的立体块，但用低饱和灰色，与七种方块明确区分。 */
    private void drawGarbageCell(Graphics2D g, int px, int py, int size) {
        g.setColor(Theme.GARBAGE);
        Theme.roundRect(g, px + 1, py + 1, size - 2, size - 2, Math.max(2, size / 8));

        int band = Math.max(2, Math.round(size * 0.16f));
        g.setColor(new Color(1f, 1f, 1f, 0.14f));
        Theme.roundRect(g, px + 2, py + 2, size - 4, band, Math.max(1, size / 10));
        g.setColor(new Color(0f, 0f, 0f, 0.28f));
        Theme.roundRect(g, px + 2, py + size - band - 2, size - 4, band, Math.max(1, size / 10));
    }

    private void drawGhostCell(Graphics2D g, int px, int py, int size, PieceType type) {
        g.setColor(new Color(Theme.color(type).getRGB() | 0xFF000000));
        java.awt.Stroke old = g.getStroke();
        g.setStroke(new java.awt.BasicStroke(Math.max(1.5f, size / 14f)));
        g.setColor(withAlpha(Theme.color(type), 0.55f));
        int inset = Math.max(2, size / 8);
        ThemeG.fillRoundOutline(g, px + inset, py + inset,
                size - inset * 2, size - inset * 2, Math.max(2, size / 8));
        g.setStroke(old);
    }

    private static Color withAlpha(Color c, float a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.round(a * 255));
    }

    private void drawLeftSidebar(Graphics2D g) {
        int x = boardX - GAP - SIDEBAR_W;
        int y = boardY;
        int w = SIDEBAR_W;

        // Hold
        drawCard(g, x, y, w, s(92));
        g.setColor(Theme.TEXT_DIM);
        g.setFont(Theme.bold(11));
        g.drawString("HOLD", x + s(12), y + s(20));
        PieceType held = game.heldPiece();
        if (held != null) {
            drawMini(g, held, x + s(10), y + s(28), w - s(20), s(56), game.holdUsed() ? 0.35f : 1f);
        }

        y += s(104);
        // 残局里改动「等级」没意义：一共才几行垃圾，远到不了每 10 行 +1 的升级阈值，
        // 整局恒显示 1。换成「关卡 N/4」，这才是玩家在残局真正关心的进度。
        // 卡片同时标出本关「几行 · 几洞」：加洞比加行更难（一行两个洞一根 I 填不满），
        // 玩家得知道难度从哪来。
        if (game.mode() == GameMode.ENDGAME) {
            y = drawStatCard(g, x, y, w,
                    "关卡 · " + game.endgameRows() + " 行 " + game.endgameHoles() + " 洞",
                    (game.endgameStage() + 1) + " / " + GameMode.endgameStages());
        } else {
            y = drawStatCard(g, x, y, w, "等级", String.valueOf(game.scoring().level()));
        }
        y = drawStatCard(g, x, y, w, "消行", String.valueOf(game.scoring().lines()));
        y = drawStatCard(g, x, y, w, "分数", String.valueOf(game.scoring().score()));

        int combo = game.scoring().combo();
        if (combo >= 2) {
            drawStatCard(g, x, y, w, "连击", String.valueOf(combo));
        }
    }

    private void drawRightSidebar(Graphics2D g) {
        int x = boardX + boardW + GAP;
        int y = boardY;
        int w = SIDEBAR_W;

        drawCard(g, x, y, w, s(300));
        g.setColor(Theme.TEXT_DIM);
        g.setFont(Theme.bold(11));
        g.drawString("NEXT", x + s(12), y + s(20));

        List<PieceType> next = game.preview();
        int slotH = s(54);
        for (int i = 0; i < next.size(); i++) {
            float alpha = i == 0 ? 1f : Math.max(0.4f, 0.8f - i * 0.12f);
            drawMini(g, next.get(i), x + s(10), y + s(26) + i * slotH, w - s(20), slotH - s(4), alpha);
        }

        int by = y + s(312);
        // B2B 状态
        if (game.scoring().backToBack()) {
            drawCard(g, x, by, w, s(44));
            g.setColor(Theme.ACCENT);
            g.setFont(Theme.bold(12));
            g.drawString("B2B ×1.5", x + s(12), by + s(27));
            by += s(52);
        }
        // 最近一次消除
        Scoring sc = game.scoring();
        if (sc.lastGain() > 0) {
            drawCard(g, x, by, w, s(44));
            g.setColor(Theme.TEXT);
            g.setFont(Theme.bold(12));
            g.drawString("+" + sc.lastGain(), x + s(12), by + s(27));
            by += s(52);
        }

        // 统计面板：对齐商业版的数据区（PPS / 用时 / 四消率 / T-Spin）
        drawCard(g, x, by, w, s(96));
        g.setColor(Theme.TEXT_DIM);
        g.setFont(Theme.bold(11));
        g.drawString("统计", x + s(12), by + s(18));
        g.setColor(Theme.TEXT);
        g.drawString(String.format("PPS  %.2f", game.pps()), x + s(12), by + s(38));
        g.drawString("用时 " + fmtTime(game.playTimeMs()), x + s(12), by + s(56));
        g.drawString("四消 " + game.tetrisCount() + "  T " + game.tspinCount(),
                x + s(12), by + s(74));
        g.drawString("方块 " + game.pieceCount(), x + s(12), by + s(92));
        by += s(104);

        // 垃圾行倒计时（仅在开启挑战时出现）
        if (game.garbageEnabled() && game.garbageIntervalMs() > 0) {
            long ms = game.msToNextGarbage();
            drawCard(g, x, by, w, s(44));
            g.setColor(Theme.GARBAGE);
            g.setFont(Theme.bold(12));
            String cd = game.garbageLinesRisen() > 0
                    ? "垃圾 " + ((ms + 999) / 1000) + "s · 已升 " + game.garbageLinesRisen()
                    : "垃圾 " + ((ms + 999) / 1000) + "s";
            g.drawString(cd, x + s(12), by + s(27));
        }
    }

    /** 毫秒转 m:ss，用于统计面板的用时显示。 */
    private static String fmtTime(long ms) {
        long total = Math.max(0, ms) / 1000;
        return String.format("%d:%02d", total / 60, total % 60);
    }

    private int drawStatCard(Graphics2D g, int x, int y, int w, String label, String value) {
        drawCard(g, x, y, w, s(62));
        g.setColor(Theme.TEXT_DIM);
        g.setFont(Theme.bold(11));
        g.drawString(label, x + s(12), y + s(20));
        g.setColor(Theme.TEXT);
        g.setFont(Theme.bold(22));
        g.drawString(value, x + s(12), y + s(48));
        return y + s(70);
    }

    private void drawCard(Graphics2D g, int x, int y, int w, int h) {
        int r = s(10);
        g.setColor(Theme.PANEL);
        g.fillRoundRect(x, y, w, h, r, r);
        g.setColor(Theme.PANEL_LINE);
        g.drawRoundRect(x, y, w, h, r, r);
    }

    /** 把方块画进一个矩形区域，自动居中、等比缩放。 */
    private void drawMini(Graphics2D g, PieceType type, int ox, int oy, int w, int h, float alpha) {
        int[][] cells = type.cells(0);
        int minX = 9, maxX = -9, minY = 9, maxY = -9;
        for (int[] c : cells) {
            minX = Math.min(minX, c[0]); maxX = Math.max(maxX, c[0]);
            minY = Math.min(minY, c[1]); maxY = Math.max(maxY, c[1]);
        }
        int cw = maxX - minX + 1, ch = maxY - minY + 1;
        int size = Math.max(s(6), Math.min((w - s(8)) / cw, (h - s(8)) / ch));
        int sx = ox + (w - cw * size) / 2;
        int sy = oy + (h - ch * size) / 2;
        for (int[] c : cells) {
            drawCell(g, sx + (c[0] - minX) * size, sy + (c[1] - minY) * size, size, type, alpha);
        }
    }

    /** 升级横幅：在棋盘上方居中短暂显示。 */
    private void drawLevelBanner(Graphics2D g) {
        long elapsed = System.currentTimeMillis() - levelUpBannerStartMs;
        if (levelUpBannerStartMs <= 0 || elapsed >= 900) return;
        // 前 450ms 淡入，后 450ms 淡出
        float k = 1f - Math.abs(elapsed / 900f - 0.5f) * 2f;
        k = Math.max(0f, Math.min(1f, k));
        g.setFont(Theme.bold(26));
        String txt = "LEVEL " + bannerLevel;
        int tw = g.getFontMetrics().stringWidth(txt);
        int cx = boardX + boardW / 2;
        int cy = boardY + boardH / 2;
        g.setColor(new Color(0f, 0f, 0f, 0.55f * k));
        g.fillRoundRect(cx - tw / 2 - s(18), cy - s(30), tw + s(36), s(46), s(12), s(12));
        g.setColor(withAlpha(Theme.ACCENT, k));
        g.drawString(txt, cx - tw / 2, cy + s(2));
    }

    /**
     * 残局过关时的「第 N 关 · X 行」提示。
     *
     * <p>只在过场停顿期间出现：这时棋盘已空、下一关还没播种，如果不打提示，
     * 玩家只会看到盘面突然清空又突然被新垃圾填上，分不清是过关还是重开。
     * 淡入淡出与等级横幅一致，让两种提示看起来是同一套语言。
     */
    private void drawEndgameStageBanner(Graphics2D g) {
        if (!game.endgameAdvancePending()) return;

        long total = GameMode.ENDGAME_TRANSITION_MS;
        long elapsed = total - game.endgameTransitionMs();
        if (elapsed < 0) elapsed = 0;
        float k = 1f - Math.abs(elapsed / (float) total - 0.5f) * 2f;
        k = Math.max(0f, Math.min(1f, k));

        int stageNo = game.endgameStage() + 1;
        int rows = game.endgameRows();
        int holes = game.endgameHoles();
        String txt = "第 " + stageNo + " 关 · " + rows + " 行 " + holes + " 洞";

        g.setFont(Theme.bold(26));
        int tw = g.getFontMetrics().stringWidth(txt);
        int cx = boardX + boardW / 2;
        int cy = boardY + boardH / 2;
        g.setColor(new Color(0f, 0f, 0f, 0.62f * k));
        g.fillRoundRect(cx - tw / 2 - s(22), cy - s(34), tw + s(44), s(52), s(12), s(12));
        g.setColor(withAlpha(Theme.ACCENT, k));
        g.drawString(txt, cx - tw / 2, cy + s(2));
    }

    private void drawHintBar(Graphics2D g) {
        int y = getHeight() - HINT_H;
        g.setColor(Theme.PANEL);
        g.fillRect(0, y, getWidth(), HINT_H);
        g.setColor(Theme.PANEL_LINE);
        g.drawLine(0, y, getWidth(), y);

        String hint = "← → 移动    ↓ 软降    空格 硬降    ↑/X 顺时针    Z 逆时针    C 暂存    Esc 暂停";
        g.setColor(Theme.TEXT_DIM);
        g.setFont(Theme.plain(12));
        int w = g.getFontMetrics().stringWidth(hint);
        g.drawString(hint, (getWidth() - w) / 2, y + s(21));
    }

    private void drawOverlayIfNeeded(Graphics2D g) {
        GameState.Phase p = game.phase();
        if (p == GameState.Phase.RUNNING) return;

        g.setColor(Theme.OVERLAY);
        g.fillRect(0, 0, getWidth(), getHeight());

        String title, sub, action;
        switch (p) {
            case READY -> {
                title = "俄罗斯方块";
                sub = "模式：" + GameMode.labelOf(mode)
                        + "    目标：" + GameMode.goalOf(mode)
                        + (settings.garbage
                            ? "    垃圾行：" + (settings.garbageIntervalMs / 1000) + "秒/行"
                            : "");
                action = "按 Enter 或点击开始（1/2/3/4 切换模式）";
            }
            case PAUSED -> {
                title = "已暂停";
                sub = "逻辑与计时均已冻结";
                action = "Esc 继续    Enter 重开";
            }
            default -> {
                Scoring s = game.scoring();
                switch (game.mode()) {
                    case SPRINT -> {
                        title = game.won() ? "冲刺完成！" : "游戏结束";
                        sub = game.won()
                                ? "40 行用时 " + fmtTime(game.playTimeMs())
                                    + "    分数 " + s.score()
                                : "消行 " + s.lines() + " / 40    分数 " + s.score();
                    }
                    case ULTRA -> {
                        title = "时间到";
                        sub = "分数 " + s.score() + "    消行 " + s.lines()
                                + "    四消 " + game.tetrisCount();
                    }
                    case ENDGAME -> {
                        int stage = game.endgameStage() + 1;
                        int total = GameMode.endgameStages();
                        title = game.won() ? "残局攻破！" : "游戏结束";
                        sub = game.won()
                                ? "通关 " + total + " 关    用时 " + fmtTime(game.playTimeMs())
                                    + "    分数 " + s.score()
                                : "第 " + stage + "/" + total + " 关"
                                    + "（" + game.endgameRows() + " 行 " + game.endgameHoles() + " 洞）"
                                    + "    剩余 " + game.board().garbageRows() + " 行"
                                    + "    分数 " + s.score();
                    }
                    default -> {
                        title = "游戏结束";
                        sub = "分数 " + s.score() + "    等级 " + s.level()
                                + "    消行 " + s.lines();
                    }
                }
                action = "按 Enter 或点击重开";
            }
        }

        int cx = getWidth() / 2;
        int cy = getHeight() / 2;

        g.setFont(Theme.bold(34));
        g.setColor(Theme.TEXT);
        int tw = g.getFontMetrics().stringWidth(title);
        g.drawString(title, cx - tw / 2, cy - s(40));

        g.setFont(Theme.plain(14));
        g.setColor(Theme.TEXT_DIM);
        int sw = g.getFontMetrics().stringWidth(sub);
        g.drawString(sub, cx - sw / 2, cy - s(6));

        g.setFont(Theme.bold(14));
        g.setColor(Theme.ACCENT);
        int aw = g.getFontMetrics().stringWidth(action);
        g.drawString(action, cx - aw / 2, cy + s(42));

        if (p == GameState.Phase.OVER) {
            int best = settings.loadHighScore(game.mode());
            g.setFont(Theme.plain(13));
            g.setColor(Theme.TEXT_DIM);
            String bs = "最高分 " + best;
            int bsw = g.getFontMetrics().stringWidth(bs);
            g.drawString(bs, cx - bsw / 2, cy + s(74));
        }
    }

    /** 圆角描边的小工具（Graphics2D 只有 fillRoundRect，描边要自己拼）。 */
    private static final class ThemeG {
        static void fillRoundOutline(Graphics2D g, int x, int y, int w, int h, int r) {
            g.drawRoundRect(x, y, w, h, r * 2, r * 2);
        }
    }
}
