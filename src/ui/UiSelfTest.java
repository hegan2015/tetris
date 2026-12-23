package ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.KeyStroke;

import audio.SoundPlayer;
import audio.AudioLoader;
import audio.Sfx;
import game.Board;
import game.GameMode;
import game.GameState;
import game.Piece;
import game.PieceType;
import game.Scoring;

/**
 * UI 层无头自测：持久化容错 + 版面几何 + 区域渲染。
 *
 * <p>内核的规则正确性由 {@code game.SelfTest} 覆盖；这里只负责"UI 真的把状态
 * 画到了该画的位置"，以及"存档坏了也不崩"。两类断言都不需要显示器。
 */
public final class UiSelfTest {

    private static int failed;
    private static int passed;

    public static void main(String[] args) throws Exception {
        testSettingsPersistence();
        testSettingsCorruption();
        testDefaultAudioSwitches();
        testKeyRemapPersistence();
        testHighScore();
        testLayoutGeometry();
        testRegionRendering();
        testOverlayRendering();
        testClearFlash();
        testKeyBindings();
        testModeKeys();
        testKeyBehaviors();
        testAudioAssets();
        testAudioDeterminism();
        testMusicAsset();
        testLockSfxSelection();
        testWinSound();
        testAppIcon();
        testStartupWaitsForPlayer();

        System.out.println();
        System.out.println("==================================================");
        System.out.printf("通过 %d / %d%n", passed, passed + failed);
        if (failed > 0) {
            System.out.println("失败 " + failed + " 项");
            System.exit(1);
        }
        System.out.println("全部通过");
        // 布局测试会 start() 游戏循环，循环线程非守护线程会让 JVM 挂住，
        // 显式退出并给出结论码。
        System.exit(0);
    }

    private static void check(String desc, boolean cond) {
        if (cond) {
            passed++;
        } else {
            failed++;
            System.out.println("  ✗ " + desc);
        }
    }

    // ------------------------------------------------------------ 持久化

    /**
     * 设置写入后能原样读回。用临时目录隔离，避免污染项目根目录的存档。
     */
    private static void testSettingsPersistence() throws Exception {
        Path tmp = Files.createTempDirectory("tetris-settings-");
        String oldHome = System.getProperty("tetris.home");
        System.setProperty("tetris.home", tmp.toString());
        try {
            Settings s1 = new Settings();
            s1.dasMs = 120;
            s1.arrMs = 0;
            s1.lockDelayMs = 250;
            s1.ghost = false;
            s1.sound = false;
            s1.volume = 35;
            s1.save();

            Settings s2 = new Settings();
            s2.load();
            check("das 应读回 120（实际 " + s2.dasMs + "）", s2.dasMs == 120);
            check("arr 应读回 0（实际 " + s2.arrMs + "）", s2.arrMs == 0);
            check("lockDelay 应读回 250", s2.lockDelayMs == 250);
            check("ghost 应读回 false", !s2.ghost);
            check("sound 应读回 false", !s2.sound);
            check("volume 应读回 35", s2.volume == 35);

            // 原子写不应留下 .tmp
            check("不应残留 .tmp 文件",
                    !Files.exists(tmp.resolve(".settings.tmp")));
        } finally {
            restoreHome(oldHome);
            deleteDir(tmp);
        }
    }

    /**
     * 键位重映射：改键后写盘、读回、冲突检测都要对。
     *
     * <p>单独一个用例，是因为键位是"玩家改了没生效"最容易出问题的地方——
     * 尤其存盘一串 List 的编解码，出错了界面看不出异常、只有键按了没反应。
     */
    private static void testKeyRemapPersistence() throws Exception {
        Path tmp = Files.createTempDirectory("tetris-keys-");
        String oldHome = System.getProperty("tetris.home");
        System.setProperty("tetris.home", tmp.toString());
        try {
            Settings s1 = new Settings();
            // 出厂值：左移带两键
            check("左移出厂应含 LEFT", s1.keys(KeyBindings.Action.LEFT).contains("LEFT"));
            check("左移出厂应含 A", s1.keys(KeyBindings.Action.LEFT).contains("A"));

            // 选 NUMPAD9 而不是 NUMPAD4：NUMPAD4 现在是「模式·残局」的出厂键，
            // 用它做改键用例会天然撞上出厂键位的冲突检测。
            s1.setPrimaryKey(KeyBindings.Action.LEFT, "NUMPAD9");
            s1.save();

            Settings s2 = new Settings();
            s2.load();
            java.util.List<String> left = s2.keys(KeyBindings.Action.LEFT);
            check("改键后应只剩 NUMPAD9（实际 " + left + "）",
                    left.size() == 1 && left.get(0).equals("NUMPAD9"));

            // 未被改动的动作仍应是出厂键位
            check("右移应保持出厂 RIGHT",
                    s2.keys(KeyBindings.Action.RIGHT).contains("RIGHT"));

            // 冲突检测：NUMPAD9 已被 LEFT 占用
            check("应能检出 NUMPAD9 被 LEFT 占用",
                    s2.actionUsing("NUMPAD9", KeyBindings.Action.RIGHT)
                            == KeyBindings.Action.LEFT);
            check("排除自身后不应报冲突",
                    s2.actionUsing("NUMPAD9", KeyBindings.Action.LEFT) == null);

            // 模式键现在也是可重绑动作（默认 1/2/3/4 + 小键盘）
            check("模式·残局出厂应含 4", s2.keys(KeyBindings.Action.MODE_ENDGAME).contains("4"));
            s2.setPrimaryKey(KeyBindings.Action.MODE_ENDGAME, "F3");
            check("模式键应可重绑",
                    s2.keys(KeyBindings.Action.MODE_ENDGAME).equals(java.util.List.of("F3")));

            // 恢复默认
            s2.resetKeys();
            check("resetKeys 后左移应重新含 A",
                    s2.keys(KeyBindings.Action.LEFT).contains("A"));
            check("resetKeys 后模式键应恢复 4",
                    s2.keys(KeyBindings.Action.MODE_ENDGAME).contains("4"));
        } finally {
            restoreHome(oldHome);
            deleteDir(tmp);
        }
    }

    /**
     * 默认值契约：音效<b>开</b>、背景音乐也<b>开</b>。
     *
     * <p>为什么要把这条钉死：两个开关彼此独立（按 M 只静音音效、不碰音乐），若有人
     * 把某项悄悄改回默认关，另一项的断言不会变红，套件照样全绿——只有直接断言出厂
     * 初值才能发现。玩家随时可在设置面板关掉，偏好会落盘，下次启动仍按其选择。
     */
    private static void testDefaultAudioSwitches() throws Exception {
        Path tmp = Files.createTempDirectory("tetris-defaults-");
        String oldHome = System.getProperty("tetris.home");
        System.setProperty("tetris.home", tmp.toString());
        try {
            // 全新安装：没有 .settings 文件，全部取字段初值
            Settings s = new Settings();
            check("默认应有音效（sound=true）", s.sound);
            check("默认应有背景音乐（music=true）", s.music);
            check("默认音量应为 70（实际 " + s.volume + "）", s.volume == 70);

            // 重置为默认后，两者也必须回到"音效开、音乐开"
            s.sound = false;
            s.music = false;
            s.resetToDefaults();
            check("重置后应恢复音效开", s.sound);
            check("重置后应恢复背景音乐开", s.music);
        } finally {
            restoreHome(oldHome);
            deleteDir(tmp);
        }
    }

    /** 存档损坏时必须回退默认值，绝不抛异常。 */
    private static void testSettingsCorruption() throws Exception {
        Path tmp = Files.createTempDirectory("tetris-corrupt-");
        String oldHome = System.getProperty("tetris.home");
        System.setProperty("tetris.home", tmp.toString());
        try {
            Files.writeString(tmp.resolve(".settings"), "das=abc\narr=999999\nvolume=NaN\n",
                    StandardCharsets.UTF_8);
            Settings s = new Settings();
            s.load();   // 不应抛异常
            check("损坏的 das 应回退默认 167（实际 " + s.dasMs + "）", s.dasMs == 167);
            check("越界的 arr 应回退默认 33（实际 " + s.arrMs + "）", s.arrMs == 33);
            check("非法 volume 应回退默认 70（实际 " + s.volume + "）", s.volume == 70);

            // 完全无法解析的内容
            Files.writeString(tmp.resolve(".settings"), "@@@@\u0000乱码", StandardCharsets.UTF_8);
            Settings s2 = new Settings();
            s2.load();
            check("二进制垃圾也应回退默认", s2.dasMs == 167);

            // 曲目 id 指向不存在的素材（素材被删/手改配置）：必须回落默认曲目，
            // 否则设置面板的曲目下拉框没有任何一项被选中，显示为空白。
            Settings s3 = new Settings();
            s3.musicTrack = "no-such-track";
            check("未知曲目 id 应回落默认曲目（实际 " + s3.musicTrackOrDefault() + "）",
                    audio.AudioLoader.DEFAULT_TRACK.equals(s3.musicTrackOrDefault()));
            Settings s4 = new Settings();
            s4.musicTrack = "  ";
            check("空白曲目 id 应回落默认曲目（实际 " + s4.musicTrackOrDefault() + "）",
                    audio.AudioLoader.DEFAULT_TRACK.equals(s4.musicTrackOrDefault()));
        } finally {
            restoreHome(oldHome);
            deleteDir(tmp);
        }
    }

    private static void testHighScore() throws Exception {
        Path tmp = Files.createTempDirectory("tetris-score-");
        String oldHome = System.getProperty("tetris.home");
        System.setProperty("tetris.home", tmp.toString());
        try {
            Settings s = new Settings();
            check("初始最高分应为 0", s.loadHighScore() == 0);
            check("首次保存 100 应返回新纪录", s.saveHighScoreIfBetter(100));
            check("最高分应读回 100", s.loadHighScore() == 100);
            check("更低分不应覆盖", !s.saveHighScoreIfBetter(50));
            check("最高分仍为 100", s.loadHighScore() == 100);
            check("更高分应更新", s.saveHighScoreIfBetter(150));
            check("最高分应为 150", s.loadHighScore() == 150);

            // 模式隔离：各模式的最高分互不覆盖
            check("冲刺初始最高分应为 0", s.loadHighScore(GameMode.SPRINT) == 0);
            check("冲刺保存 800 应返回新纪录",
                    s.saveHighScoreIfBetter(GameMode.SPRINT, 800));
            check("冲刺应读回 800", s.loadHighScore(GameMode.SPRINT) == 800);
            check("冲刺成绩不应影响马拉松",
                    s.loadHighScore(GameMode.MARATHON) == 150);

            // 损坏的 .highscores 文件：单行坏值被跳过，读不到就回退 0
            Files.writeString(tmp.resolve(".highscores"),
                    "MARATHON=not-a-number\n乱码\n", StandardCharsets.UTF_8);
            check("损坏的模式最高分应回退 0",
                    s.loadHighScore(GameMode.MARATHON) == 0);

            // 旧版本 .highscore 兼容：只作为马拉松的回退来源
            Files.delete(tmp.resolve(".highscores"));
            Files.writeString(tmp.resolve(".highscore"), "999\n", StandardCharsets.UTF_8);
            check("老 .highscore 应作为马拉松回退（999）",
                    s.loadHighScore(GameMode.MARATHON) == 999);
            check("老 .highscore 不应影响其它模式",
                    s.loadHighScore(GameMode.SPRINT) == 0);
            Files.writeString(tmp.resolve(".highscore"), "not-a-number", StandardCharsets.UTF_8);
            check("损坏的最高分应回退 0", s.loadHighScore() == 0);
        } finally {
            restoreHome(oldHome);
            deleteDir(tmp);
        }
    }

    // ------------------------------------------------------------ 版面几何

    /**
     * 棋盘必须等比：格子为正方形、20 行 10 列、且能完整容纳在面板内。
     * 布局算错会表现为方块被拉伸或底部被裁掉，这些断言能在无显示器时抓到。
     *
     * <p>直接读面板的布局度量，不做像素扫描：棋盘底色之间每隔一格就有网格线，
     * 按连续色块扫描量到的只是网格间隙，不是棋盘尺寸。
     */
    private static void testLayoutGeometry() {
        Settings settings = new Settings();
        GamePanel panel = new GamePanel(settings, new SoundPlayer());
        panel.setSize(Theme.px(820), Theme.px(760));
        // 必须进入 RUNNING：非运行态会整屏盖一层 OVERLAY（drawOverlayIfNeeded），
        // 底色探针会被压暗，测到的就不是棋盘本身的颜色了。
        panel.game().start();

        BufferedImage img = render(panel);
        check("渲染尺寸应为 " + Theme.px(820) + "x" + Theme.px(760),
                img.getWidth() == Theme.px(820) && img.getHeight() == Theme.px(760));

        int[] m = panel.layoutMetrics();
        int cell = m[0], bx = m[1], by = m[2], bw = m[3], bh = m[4];

        check("格子边长应为正（实际 " + cell + "）", cell > 0);
        check("棋盘宽应为 10 格（格 " + cell + "，宽 " + bw + "）", bw == cell * 10);
        check("棋盘高应为 20 格（格 " + cell + "，高 " + bh + "）", bh == cell * 20);
        check("棋盘不得超出面板（x=" + bx + " y=" + by + " w=" + bw + " h=" + bh + "）",
                bx >= 0 && by >= 0 && bx + bw <= Theme.px(820) && by + bh <= Theme.px(760));
        check("棋盘应尽量填满可用高度（高 " + bh + "，面板高 " + Theme.px(760) + "）", bh >= Theme.px(760) - Theme.px(80));

        // 棋盘横向居中：左右留白之差不超过 2px
        int leftGap = bx;
        int rightGap = Theme.px(820) - (bx + bw);
        check("棋盘应水平居中（左 " + leftGap + "，右 " + rightGap + "）",
                Math.abs(leftGap - rightGap) <= 2);

        // 棋盘左下角内部像素应是棋盘底色，说明绘制区域与度量一致
        int probeX = bx + cell / 2;
        int probeY = by + bh - cell / 2;
        int probeRgb = img.getRGB(probeX, probeY) & 0xFFFFFF;
        check("棋盘左下角应为棋盘底色（" + probeX + "," + probeY + " = 0x"
                        + String.format("%06X", probeRgb) + "）",
                isBoardBg(probeRgb));
    }

    /** 容忍抗锯齿造成的轻微色差。 */
    private static boolean isBoardBg(int rgb) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        return Math.abs(r - 0x0D) <= 3 && Math.abs(g - 0x0F) <= 3 && Math.abs(b - 0x14) <= 3;
    }

    // ------------------------------------------------------------ 区域渲染

    /** 侧栏（Hold / Next / 统计）区域必须有面板底色与内容，不能全空。 */
    private static void testRegionRendering() {
        Settings settings = new Settings();
        GamePanel panel = new GamePanel(settings, new SoundPlayer());
        panel.setSize(Theme.px(820), Theme.px(760));
        GameState g = panel.game();
        g.start();

        Board b = g.board();
        PieceType[] types = PieceType.values();
        for (int y = 17; y < 20; y++) {
            for (int x = 0; x < 10; x++) b.set(x, y, types[(x + y) % 7]);
        }
        b.set(9, 19, null);   // 防止立即消行

        BufferedImage img = render(panel);

        // 画面里应同时出现 7 种方块色（预览区把 7 种都可能展示，棋盘也堆了多种）
        int found = 0;
        for (PieceType t : PieceType.values()) {
            if (containsApproxColor(img, Theme.color(t), 10)) found++;
        }
        check("画面应包含全部 7 种方块颜色（实际 " + found + " 种）", found == 7);

        // 左侧栏区域应有非背景像素（编号或方块）
        check("左侧栏应有内容", regionHasContent(img, Theme.px(20), Theme.px(80), Theme.px(150), Theme.px(600)));
        // 右侧栏同理
        check("右侧栏应有内容",
                regionHasContent(img, img.getWidth() - Theme.px(170), Theme.px(80), Theme.px(150), Theme.px(400)));
    }

    /** READY 遮罩应覆盖画面，且比正常画面更暗。 */
    private static void testOverlayRendering() {
        Settings settings = new Settings();
        GamePanel panel = new GamePanel(settings, new SoundPlayer());
        panel.setSize(Theme.px(820), Theme.px(760));
        GameState g = panel.game();
        g.start();

        BufferedImage running = render(panel);
        g.pause();
        BufferedImage paused = render(panel);

        double bRunning = meanBrightness(running);
        double bPaused = meanBrightness(paused);
        check("暂停遮罩应使画面变暗（运行 " + String.format("%.1f", bRunning)
                + " → 暂停 " + String.format("%.1f", bPaused) + "）", bPaused < bRunning);
    }

    private static double meanBrightness(BufferedImage img) {
        long sum = 0;
        Random r = new Random(7);
        int n = 20000;
        for (int i = 0; i < n; i++) {
            int rgb = img.getRGB(r.nextInt(img.getWidth()), r.nextInt(img.getHeight()));
            sum += ((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF);
        }
        return sum / (double) n / 3.0;
    }

    private static boolean regionHasContent(BufferedImage img, int x0, int y0, int w, int h) {
        int nonBg = 0;
        for (int y = y0; y < Math.min(y0 + h, img.getHeight()); y++) {
            for (int x = x0; x < Math.min(x0 + w, img.getWidth()); x++) {
                int rgb = img.getRGB(x, y) & 0xFFFFFF;
                if (rgb != 0x12141A && rgb != 0x1B1E26 && rgb != 0x0D0F14) nonBg++;
            }
        }
        return nonBg > 100;
    }

    private static boolean containsApproxColor(BufferedImage img, java.awt.Color want, int tol) {
        for (int y = 0; y < img.getHeight(); y += 2) {
            for (int x = 0; x < img.getWidth(); x += 2) {
                int rgb = img.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
                if (Math.abs(r - want.getRed()) <= tol
                        && Math.abs(g - want.getGreen()) <= tol
                        && Math.abs(b - want.getBlue()) <= tol) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------ 消行闪光

    /**
     * 消行闪光：满行被逻辑删除的同一帧，原行位置要闪一下白。
     *
     * <p>没有这层反馈，玩家看到的是"方块凭空消失"，会怀疑自己看漏了一行。
     * 动画时长靠 System.currentTimeMillis() 判定，所以用"刚触发"和"早已过期"
     * 两个时刻各渲染一次来卡住边界，不依赖真实等待。
     */
    private static void testClearFlash() {
        GamePanel panel = new GamePanel(new Settings(), new SoundPlayer());
        panel.setSize(Theme.px(820), Theme.px(760));
        panel.game().start();

        int[] m = panel.layoutMetrics();
        int cell = m[0], boardX = m[1], boardY = m[2], boardW = m[3];
        int row = 18;

        BufferedImage idle = render(panel);
        double idleBand = bandBrightness(idle, boardX, boardY + row * cell, boardW, cell);

        // 动画刚触发：该行应明显变亮
        setField(panel, "clearingRows", new int[]{row});
        setField(panel, "clearAnimStartMs", System.currentTimeMillis());
        setField(panel, "clearAnimating", true);
        BufferedImage flashing = render(panel);
        double flashBand = bandBrightness(flashing, boardX, boardY + row * cell, boardW, cell);
        check("消行闪光应使该行变亮（" + String.format("%.1f", idleBand)
                + " → " + String.format("%.1f", flashBand) + "）", flashBand > idleBand + 20);

        // 只闪目标行，不能糊到相邻行
        int neighbor = 17;
        double neighborBand = bandBrightness(flashing,
                boardX, boardY + neighbor * cell, boardW, cell);
        double neighborIdle = bandBrightness(idle,
                boardX, boardY + neighbor * cell, boardW, cell);
        check("闪光不应溢出到相邻行（" + String.format("%.1f", neighborIdle)
                + " → " + String.format("%.1f", neighborBand) + "）",
                Math.abs(neighborBand - neighborIdle) < 12);

        // 超过 CLEAR_ANIM_MS 后应自行停止，画面回到常态
        setField(panel, "clearAnimStartMs", System.currentTimeMillis() - 1000);
        BufferedImage expired = render(panel);
        double expiredBand = bandBrightness(expired, boardX, boardY + row * cell, boardW, cell);
        check("闪光过期后画面应恢复（" + String.format("%.1f", flashBand)
                + " → " + String.format("%.1f", expiredBand) + "）",
                Math.abs(expiredBand - idleBand) < 12);
        check("过期后动画标志应被清除", !(Boolean) getField(panel, "clearAnimating"));
    }

    /** 矩形区域的平均亮度（0~255）。 */
    private static double bandBrightness(BufferedImage img, int x0, int y0, int w, int h) {
        long sum = 0;
        int n = 0;
        for (int y = Math.max(0, y0); y < Math.min(y0 + h, img.getHeight()); y++) {
            for (int x = Math.max(0, x0); x < Math.min(x0 + w, img.getWidth()); x++) {
                int rgb = img.getRGB(x, y);
                sum += ((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF);
                n++;
            }
        }
        return n == 0 ? 0 : sum / (double) n / 3.0;
    }

    /** 测试专用：动画状态是面板私有的，自测用反射直接摆出中间态。 */
    private static void setField(GamePanel panel, String name, Object value) {
        try {
            java.lang.reflect.Field f = GamePanel.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(panel, value);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("自测反射失败: " + name, e);
        }
    }

    private static Object getField(GamePanel panel, String name) {
        try {
            java.lang.reflect.Field f = GamePanel.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(panel);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("自测反射失败: " + name, e);
        }
    }

    // ------------------------------------------------------------ 交互

    /**
     * 文档承诺的键位，一个都不能少。
     *
     * <p>绑定缺失在实机上的表现就是"按了没反应"，且不会有任何报错——无头下断言
     * 绑定存在，是这类问题唯一便宜的发现方式。
     */
    private static final String[] KEY_STROKES = {
        "pressed LEFT", "released LEFT", "pressed RIGHT", "released RIGHT",
        "pressed DOWN", "released DOWN",
        "pressed A", "released A", "pressed D", "released D",
        "pressed S", "released S",
        "pressed UP", "pressed W", "pressed X", "pressed Z",
        "pressed SPACE", "pressed C", "pressed SHIFT",
        "pressed ESCAPE", "pressed P", "pressed ENTER", "pressed M",
        "pressed 1", "pressed 2", "pressed 3", "pressed 4",
        "pressed NUMPAD1", "pressed NUMPAD2", "pressed NUMPAD3", "pressed NUMPAD4",
    };

    private static void testKeyBindings() {
        GamePanel panel = new GamePanel(new Settings(), new SoundPlayer());
        for (String s : KEY_STROKES) {
            check("键位应已绑定: " + s, binding(panel, s) != null);
        }
    }

    /**
     * 数字键切换模式。
     *
     * <p>实机故障：玩家点一下棋盘就已开局（{@code installMouse} 在 READY 上点击即
     * {@code startGame()}），此后按 1/2/3/4 被静默忽略，表现为"数字键选不了模式"。
     * READY 下只切选择不自动开局；对局中按数字键要按新模式重开。
     */
    private static void testModeKeys() {
        GamePanel panel = new GamePanel(new Settings(), new SoundPlayer());
        panel.setSize(Theme.px(820), Theme.px(760));
        GameState g = panel.game();

        // READY：只切选择，不自动开局
        press(panel, "pressed 2");
        check("READY 下按 2 应切到冲刺", panel.mode() == GameMode.SPRINT
                && GameMode.labelOf(panel.mode()).equals("冲刺 40 行"));
        check("READY 下按 2 不应自动开局", g.phase() == GameState.Phase.READY);
        press(panel, "pressed 4");
        check("READY 下按 4 应切到残局", panel.mode() == GameMode.ENDGAME);
        check("READY 下按 4 仍不应自动开局", g.phase() == GameState.Phase.READY);

        // 开局（残局）后按 3：应切到限时并重开
        panel.startGame();
        check("开局后应进入残局", g.mode() == GameMode.ENDGAME
                && g.phase() == GameState.Phase.RUNNING);
        press(panel, "pressed 3");
        check("对局中按 3 应切到限时并重开",
                panel.mode() == GameMode.ULTRA && g.mode() == GameMode.ULTRA
                        && g.phase() == GameState.Phase.RUNNING);

        // 暂停中按 1：同样应切到马拉松并开始新局
        panel.togglePause();
        check("暂停后应处于 PAUSED", g.phase() == GameState.Phase.PAUSED);
        press(panel, "pressed 1");
        check("暂停中按 1 应切到马拉松并开始新局",
                panel.mode() == GameMode.MARATHON && g.mode() == GameMode.MARATHON
                        && g.phase() == GameState.Phase.RUNNING);

        // 小键盘数字与主键盘等价
        press(panel, "pressed NUMPAD4");
        check("小键盘 4 应切到残局并重开",
                panel.mode() == GameMode.ENDGAME && g.mode() == GameMode.ENDGAME
                        && g.phase() == GameState.Phase.RUNNING);
    }

    /** 按键行为：走与实机完全相同的 InputMap → ActionMap → action 链路。 */
    private static void testKeyBehaviors() {
        Settings settings = new Settings();
        GamePanel panel = new GamePanel(settings, new SoundPlayer());
        panel.setSize(Theme.px(820), Theme.px(760));
        GameState g = panel.game();
        g.start();

        // 左右各移动一格
        Piece p0 = g.current();
        press(panel, "pressed LEFT");
        check("按 ← 应左移一格（" + p0.x + " → " + g.current().x + "）",
                g.current().x == p0.x - 1);
        press(panel, "released LEFT");
        press(panel, "pressed RIGHT");
        check("按 → 应回到原列（" + (p0.x - 1) + " → " + g.current().x + "）",
                g.current().x == p0.x);
        press(panel, "released RIGHT");

        // 硬降：立即锁定，棋盘多出 4 格
        int filledBefore = countFilled(g.board());
        int locksBefore = g.lockCount();
        press(panel, "pressed SPACE");
        check("硬降后应锁定一次（" + locksBefore + " → " + g.lockCount() + "）",
                g.lockCount() == locksBefore + 1);
        check("硬降后棋盘应多 4 格（" + filledBefore + " → " + countFilled(g.board()) + "）",
                countFilled(g.board()) == filledBefore + 4);

        // 按住空格不放：系统自动重复会再发 pressed，必须被忽略（只掉一块）
        press(panel, "pressed SPACE");
        check("按住空格不放不应连续硬降（" + (locksBefore + 1) + " → " + g.lockCount() + "）",
                g.lockCount() == locksBefore + 1);
        // 松开后再按，应能再次硬降
        press(panel, "released SPACE");
        press(panel, "pressed SPACE");
        check("松开空格后再按应能再次硬降（" + (locksBefore + 1) + " → " + g.lockCount() + "）",
                g.lockCount() == locksBefore + 2);
        press(panel, "released SPACE");

        // 旋转：O 块四向同形，其余应改变朝向
        Piece r0 = g.current();
        press(panel, "pressed UP");
        check("按 ↑ 应旋转（O 块形状不变）",
                r0.type == PieceType.O || g.current().rot != r0.rot);

        // Hold：首次可用，方块入仓
        press(panel, "pressed C");
        check("按 C 应把方块存入 Hold", g.heldPiece() != null);

        // 暂停：一次停、再一次继续
        press(panel, "pressed P");
        check("按 P 应暂停", g.phase() == GameState.Phase.PAUSED);
        press(panel, "pressed P");
        check("再按 P 应继续", g.phase() == GameState.Phase.RUNNING);

        // 静音：M 只翻转"音效"开关，绝不能顺带改背景音乐
        boolean sound0 = settings.sound;
        boolean music0 = settings.music;
        press(panel, "pressed M");
        check("按 M 应翻转音效开关", settings.sound != sound0);
        check("按 M 不应改动背景音乐开关", settings.music == music0);

        // 再按一次（共两次，已回到原状态）：模拟"静音→恢复"，
        // 音乐仍必须岿然不动。这是早期 music = sound 硬绑写法留下的真实故障：
        // 玩家设成"音效开、音乐关"，按两次 M 之后背景音乐被意外打开。
        press(panel, "pressed M");
        check("静音后再按 M，背景音乐开关仍不变", settings.music == music0);
        check("按两次 M 后音效应回到原值", settings.sound == sound0);

        // Enter 在运行中不得打断当前局
        int locksNow = g.lockCount();
        press(panel, "pressed ENTER");
        check("运行中按 Enter 不应重开",
                g.phase() == GameState.Phase.RUNNING && g.lockCount() == locksNow);
    }

    private static Object binding(GamePanel panel, String stroke) {
        return panel.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .get(KeyStroke.getKeyStroke(stroke));
    }

    /** 与实机同一条链路：KeyStroke → action 名 → Action.actionPerformed。 */
    private static void press(GamePanel panel, String stroke) {
        Object name = binding(panel, stroke);
        if (name == null) throw new IllegalStateException("键位未绑定: " + stroke);
        Action a = panel.getActionMap().get(name);
        if (a == null) throw new IllegalStateException("动作缺失: " + stroke);
        a.actionPerformed(new ActionEvent(panel, ActionEvent.ACTION_PERFORMED, String.valueOf(name)));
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

    private static BufferedImage render(GamePanel panel) {
        BufferedImage img = new BufferedImage(panel.getWidth(), panel.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        panel.paint(g);
        g.dispose();
        return img;
    }

    // ------------------------------------------------------------ 音频素材

    /**
     * 音效素材自测。
     *
     * <p>这里<b>不再</b>断言波形形状——素材是外部下载的 MP3，形状由文件决定，
     * 不是我们能约束的。改为断言"契约"：14 种事件都有对应文件、都能解码、
     * 都非空、都不削波、都被裁剪到设定上限以内。
     *
     * <p>素材缺失时这些用例会失败，这是<b>有意</b>的：宁可测试红，也不要
     * 玩家在静默的游戏里找问题。
     */
    private static void testAudioAssets() {
        check("音效目录应可定位（" + AudioLoader.sfxDir() + "）",
                AudioLoader.sfxDir().isDirectory());
        check("音效素材应可用", AudioLoader.sfxAvailable());

        for (Sfx sfx : Sfx.values()) {
            File f = new File(AudioLoader.sfxDir(), sfx.file() + ".mp3");
            check("事件 " + sfx + " 应有素材文件 " + f.getName(), f.isFile());

            short[] pcm = AudioLoader.load(sfx);
            check("事件 " + sfx + " 应能解码出样本", pcm.length > 0);

            double sec = pcm.length / (double) AudioLoader.SAMPLE_RATE;
            double maxSec = sfx.maxMillis() / 1000.0;
            check("事件 " + sfx + " 时长应 ≤ " + sfx.maxMillis() + "ms（实际 "
                    + String.format("%.0f", sec * 1000) + "ms）", sec <= maxSec + 0.02);

            double peak = peakOf(pcm);
            check("事件 " + sfx + " 不应削波（峰值 " + String.format("%.3f", peak) + "）",
                    peak <= 1.0);
            check("事件 " + sfx + " 应可闻（峰值 " + String.format("%.3f", peak) + "）",
                    peak > 0.02);
        }
    }

    /** 同一事件两次加载必须给出完全相同的样本（缓存 + 解码确定性）。 */
    private static void testAudioDeterminism() {
        AudioLoader.clearCache();
        short[] a = AudioLoader.load(Sfx.CLEAR_4);
        short[] b = AudioLoader.load(Sfx.CLEAR_4);
        boolean same = a.length == b.length;
        for (int i = 0; same && i < a.length; i++) same = a[i] == b[i];
        check("同一音效两次加载应完全一致", same);
        check("缓存应返回同一对象实例", AudioLoader.load(Sfx.CLEAR_4) == b);
    }

    /** 背景音乐素材：能完整解码，长度合理。 */
    private static void testMusicAsset() {
        File f = new File(AudioLoader.bgmDir(), AudioLoader.DEFAULT_TRACK + ".mp3");
        check("背景音乐素材应存在 " + f.getName(), f.isFile());

        short[] pcm = AudioLoader.loadMusic(AudioLoader.DEFAULT_TRACK);
        check("背景音乐应能解码", pcm.length > 0);
        double sec = pcm.length / (double) AudioLoader.SAMPLE_RATE;
        check("背景音乐时长应 > 30s（实际 " + String.format("%.1f", sec) + "s）", sec > 30);
        check("背景音乐不应削波", peakOf(pcm) <= 1.0);

        // 未知曲目要降级到默认曲目，而不是抛异常或返回空
        short[] fallback = AudioLoader.loadMusic("no-such-track");
        check("未知曲目应降级到默认曲目", fallback.length == pcm.length);
    }

    private static double peakOf(short[] s) {
        int peak = 0;
        for (short v : s) peak = Math.max(peak, Math.abs(v));
        return peak / 32768.0;
    }

    /**
     * 落地音与硬降音必须是两个独立事件。
     *
     * <p>方框落地（LOCK）和硬降（HARD_DROP）在听感上最容易被做成同一个音，
     * 但它们的语义不同：硬降是玩家主动操作、落地是被动结果。这里断言二者
     * 指向不同素材文件，且 LOCK 更短、更轻——高频被动事件不该压过主动操作。
     */
    private static void testLockSfxSelection() {
        check("落地音与硬降音应是不同事件", Sfx.LOCK != Sfx.HARD_DROP);
        check("落地音与硬降音应指向不同素材（"
                        + Sfx.LOCK.file() + " / " + Sfx.HARD_DROP.file() + "）",
                !Sfx.LOCK.file().equals(Sfx.HARD_DROP.file()));

        File lockFile = new File(AudioLoader.sfxDir(), Sfx.LOCK.file() + ".mp3");
        File dropFile = new File(AudioLoader.sfxDir(), Sfx.HARD_DROP.file() + ".mp3");
        check("落地音应有素材文件 " + lockFile.getName(), lockFile.isFile());
        check("硬降音应有素材文件 " + dropFile.getName(), dropFile.isFile());

        check("落地音应比硬降音短（" + Sfx.LOCK.maxMillis() + "ms < "
                        + Sfx.HARD_DROP.maxMillis() + "ms）",
                Sfx.LOCK.maxMillis() < Sfx.HARD_DROP.maxMillis());
        check("落地音增益应低于硬降音（" + Sfx.LOCK.gain() + " < " + Sfx.HARD_DROP.gain() + "）",
                Sfx.LOCK.gain() < Sfx.HARD_DROP.gain());
    }

    /**
     * 胜利音与失败音必须严格区分。
     *
     * <p>达成目标（Sprint/Ultra 完成）播错成失败音，是玩家能立刻察觉的
     * 严重体验事故，所以这条单独拎出来测：两者 id 不同、素材文件不同。
     */
    private static void testWinSound() {
        check("胜利音与失败音应是不同事件", Sfx.WIN != Sfx.GAME_OVER);
        check("胜利音与失败音应指向不同素材（"
                        + Sfx.WIN.file() + " / " + Sfx.GAME_OVER.file() + "）",
                !Sfx.WIN.file().equals(Sfx.GAME_OVER.file()));

        File winFile = new File(AudioLoader.sfxDir(), Sfx.WIN.file() + ".mp3");
        File overFile = new File(AudioLoader.sfxDir(), Sfx.GAME_OVER.file() + ".mp3");
        check("胜利音应有素材文件 " + winFile.getName(), winFile.isFile());
        check("失败音应有素材文件 " + overFile.getName(), overFile.isFile());
    }


    // ------------------------------------------------------------ 应用图标

    /**
     * 图标自测：尺寸齐全、非全透明、且 T 块确实落在画布中心。
     *
     * <p>图标是纯 Java2D 绘制，画错了不会抛异常，只会"看起来是一块空板子"——
     * 这种错误靠人眼在启动时才发现的成本太高，这里用像素断言兜住。
     */
    private static void testAppIcon() {
        java.util.List<BufferedImage> all = AppIcon.createAll();
        check("图标应提供多个尺寸（实际 " + all.size() + " 个）", all.size() >= 4);

        boolean sizesOk = true;
        for (BufferedImage img : all) {
            if (img.getWidth() != img.getHeight() || img.getWidth() < 16) sizesOk = false;
        }
        check("每个图标应是正方形且不小于 16px", sizesOk);

        check("应包含 512px 大图（Dock 用）",
                all.stream().anyMatch(i -> i.getWidth() == 512));

        // 用 64px 做像素检查：太小的尺寸抗锯齿会糊，太大没必要
        BufferedImage img = AppIcon.render(64);

        // 1) 四角必须是透明的——圆角底板之外不该有像素
        check("左上角应透明（圆角外）", alphaAt(img, 0, 0) == 0);
        check("右下角应透明（圆角外）", alphaAt(img, 63, 63) == 0);

        // 2) T 块要落在画布中央：用"T 色系像素的包围盒中心"判断。
        //    不能取单个中心像素——(32,32) 恰好压在某一格的下边缘上，
        //    拿到的是抗锯齿的半覆盖色（实测 25% 覆盖），不代表布局错。
        Color expect = Theme.color(PieceType.T);
        int minX = 99, maxX = -1, minY = 99, maxY = -1;
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                if (near(img.getRGB(x, y), expect)) {
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        check("应能在图上找到 T 块像素", maxX >= 0);

        double cx = (minX + maxX) / 2.0;
        double cy = (minY + maxY) / 2.0;
        check("T 块水平居中（中心 x=" + String.format("%.1f", cx) + "，画布中心 32）",
                Math.abs(cx - 32) < 64 * 0.15);
        check("T 块垂直居中（中心 y=" + String.format("%.1f", cy) + "，画布中心 32）",
                Math.abs(cy - 32) < 64 * 0.15);

        // 3) 画布上确实存在 T 块色系的像素，且占比合理（不是画了个空白板）
        int colored = 0;
        for (int y = 0; y < 64; y += 2) {
            for (int x = 0; x < 64; x += 2) {
                if (near(img.getRGB(x, y), expect)) colored++;
            }
        }
        // 64px 下 T 块约覆盖画布的 1/8，抽样后期望落在 5%~35%
        double ratio = colored / (32.0 * 32.0);
        check("T 块像素占比应在 5%~35%（实际 " + String.format("%.1f%%", ratio * 100) + "）",
                ratio > 0.05 && ratio < 0.35);

        // 4) 四个尺寸都要能画出来不崩
        for (int size : new int[]{16, 32, 128, 512}) {
            check(size + "px 图标应能渲染", AppIcon.render(size) != null);
        }
    }

    private static int alphaAt(BufferedImage img, int x, int y) {
        return (img.getRGB(x, y) >>> 24);
    }

    /** 颜色是否落在同一色系（允许高光/暗边带来的明度浮动）。 */
    private static boolean near(int rgb, Color expect) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        return Math.abs(r - expect.getRed()) < 60
                && Math.abs(g - expect.getGreen()) < 60
                && Math.abs(b - expect.getBlue()) < 60;
    }

    // ------------------------------------------------------------ 启动等待玩家

    /**
     * 启动后应停在 READY，等玩家主动开始，不能自动放方块。
     *
     * <p>这条盯的是一个体验问题：程序一启动方块就开始下落，玩家还在找窗口，
     * 第一块往往还没看清就落地了。现在启动停在 READY 遮罩，Enter / 点击才开始。
     */
    private static void testStartupWaitsForPlayer() {
        Settings settings = new Settings();
        GamePanel panel = new GamePanel(settings, new SoundPlayer());
        panel.setSize(Theme.px(820), Theme.px(760));
        GameState g = panel.game();

        check("启动后应处于 READY（实际 " + g.phase() + "）",
                g.phase() == GameState.Phase.READY);
        check("启动后不应有正在下落的方块", g.current() == null);

        // 内核即使被 tick 推进，READY 下也不该自己开局
        g.tick(1000);
        check("READY 下 tick 不应自动开局（实际 " + g.phase() + "）",
                g.phase() == GameState.Phase.READY);

        // 玩家按 Enter 才开始
        press(panel, "pressed ENTER");
        check("按 Enter 后应进入 RUNNING（实际 " + g.phase() + "）",
                g.phase() == GameState.Phase.RUNNING);
        check("开局后应有当前方块", g.current() != null);
    }

    // ------------------------------------------------------------ 辅助

    /** 等值断言：用于枚举/可为 null 的返回值。 */
    private static void eq(Object actual, Object expected, String desc) {
        boolean ok = java.util.Objects.equals(actual, expected);
        check(desc + "（实际 " + actual + "，期望 " + expected + "）", ok);
    }

    private static void restoreHome(String old) {
        if (old == null) System.clearProperty("tetris.home");
        else System.setProperty("tetris.home", old);
    }

    private static void deleteDir(Path dir) {
        try (var stream = Files.list(dir)) {
            stream.forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) { }
            });
        } catch (IOException ignored) { }
        try { Files.deleteIfExists(dir); } catch (IOException ignored) { }
    }
}
