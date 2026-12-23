package ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import audio.SoundPlayer;
import audio.MusicPlayer;
import game.GameMode;
import game.GameState;

/**
 * 程序入口与外壳：窗口、Look&amp;Feel、装配各组件、退出时落盘。
 *
 * <p>这里没有游戏规则——它只负责"把东西连起来"和"保证关窗口时数据不丢"。
 */
public final class TetrisGame {

    private final Settings settings = new Settings();
    private final SoundPlayer sound = new SoundPlayer();
    private final MusicPlayer music = new MusicPlayer();
    private final JFrame frame = new JFrame("俄罗斯方块");

    private GamePanel panel;
    private JButton pauseButton;
    private JComboBox<GameMode> modeBox;
    private JLabel scoreLabel;
    private JLabel bestLabel;
    private JButton muteButton;

    /**
     * 最高分缓存。此前 refreshChrome 每 200ms 调一次 settings.loadHighScore()，
     * 等于空闲时也在持续读 .highscore 文件；改为启动/结算时更新缓存即可。
     */
    private int bestScore;
    /** 上次写进控件的文本：没变就不 setText，避免无谓的界面重绘。 */
    private String lastPauseText, lastScoreText, lastBestText, lastMuteText;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new TetrisGame().run());
    }

    private void run() {
        settings.load();
        bestScore = settings.loadHighScore();
        installLookAndFeel();

        panel = new GamePanel(settings, sound, music);
        if (Boolean.getBoolean("tetris.mute")) {
            // run.sh --mute：启动即静音，不写入玩家存档
            panel.setExternalMute(true);
        }
        panel.setListener(new GamePanel.Listener() {
            @Override
            public void onGameOver(int score, boolean newRecord) {
                bestScore = settings.loadHighScore();
                refreshChrome();
            }

            @Override
            public void onPhaseChanged() {
                refreshChrome();
            }

            @Override
            public void onModeChanged(GameMode m) {
                if (modeBox != null) modeBox.setSelectedItem(m);
                refreshChrome();
            }
        });

        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                shutdown();
            }
        });
        // 失焦自动暂停：切到别的应用时方块不该继续下落
        frame.addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowLostFocus(WindowEvent e) {
                if (panel != null) panel.pauseIfRunning();
                refreshChrome();
            }
        });

        frame.setLayout(new BorderLayout());
        frame.add(buildToolbar(), BorderLayout.NORTH);
        frame.add(panel, BorderLayout.CENTER);

        // 图标必须在 setVisible 之前设置；多尺寸一起给，macOS Dock 会挑最合适的一张
        frame.setIconImages(AppIcon.createAll());

        // 最小尺寸按"棋盘 20 行 × 每格 18px + 两侧栏 + 边距"估算，低于此不可玩
        frame.setMinimumSize(new Dimension(Theme.px(660), Theme.px(720)));
        frame.setSize(Theme.px(820), Theme.px(800));
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);

        // 不自动开局：停在 READY 遮罩上，由玩家按 Enter / 点击开始，
        // 免得启动瞬间方块就开始掉、玩家还在找窗口
        refreshChrome();

        // 分数只在对局中会变：非运行态（READY/PAUSED/OVER）不需要周期刷新，
        // 否则空闲时 5Hz 的定时器 + 文本重设一直在空转。
        javax.swing.Timer chromeTimer = new javax.swing.Timer(250, e -> {
            if (panel.game().phase() == GameState.Phase.RUNNING) refreshChrome();
        });
        chromeTimer.start();
    }

    /**
     * 顶部工具条。键位已覆盖全部功能，这里只是给鼠标用户的入口与状态显示。
     */
    private JPanel buildToolbar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Theme.PANEL);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.PANEL_LINE),
                BorderFactory.createEmptyBorder(
                        Theme.px(7), Theme.px(10), Theme.px(7), Theme.px(10))));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.px(8), 0));
        left.setOpaque(false);

        JLabel title = new JLabel("俄罗斯方块");
        title.setFont(Theme.bold(15));
        left.add(title);
        left.add(javax.swing.Box.createHorizontalStrut(Theme.px(6)));

        modeBox = new JComboBox<>(GameMode.values());
        modeBox.setSelectedItem(panel.mode());
        modeBox.setFont(Theme.plain(11));
        // 工具栏控件一律不抢键盘焦点：否则焦点停在下拉框/按钮上时，
        // SPACE 会被 JButton(WHEN_FOCUSED) / JComboBox 先吃掉，硬降失效。
        modeBox.setFocusable(false);
        modeBox.addActionListener(e -> {
            Object sel = modeBox.getSelectedItem();
            if (sel instanceof GameMode m) {
                panel.setMode(m);
                panel.repaint();
                refreshChrome();
            }
        });
        left.add(modeBox);

        pauseButton = new JButton("开始");
        pauseButton.setFont(Theme.plain(11));
        pauseButton.setFocusable(false);
        pauseButton.addActionListener(e -> {
            // READY/OVER 下这个按钮是"开始"，其余状态才是暂停/继续
            GameState.Phase p = panel.game().phase();
            if (p == GameState.Phase.READY || p == GameState.Phase.OVER) {
                panel.startGame();
            } else {
                panel.togglePause();
            }
            refreshChrome();
        });

        JButton restart = new JButton("重开");
        restart.setFont(Theme.plain(11));
        restart.setFocusable(false);
        restart.addActionListener(e -> {
            panel.startGame();
            refreshChrome();
        });

        JButton settingsButton = new JButton("设置");
        settingsButton.setFont(Theme.plain(11));
        settingsButton.setFocusable(false);
        settingsButton.addActionListener(e -> {
            new SettingsPanel(frame, settings, () -> {
                panel.applySettingsToGame();
                panel.repaint();
                refreshChrome();
            }).setVisible(true);
            // 对话框关闭后把焦点还给棋盘：否则焦点可能停在被点的按钮上，
            // 玩家接着按 SPACE 会变成"再次点击那个按钮"，而不是硬降。
            panel.requestFocusInWindow();
        });

        muteButton = new JButton();
        muteButton.setFont(Theme.plain(11));
        muteButton.setFocusable(false);
        muteButton.addActionListener(e -> {
            settings.sound = !settings.sound;
            settings.music = settings.sound;    // 与 M 键一致：一次静音全部
            sound.setMuted(!settings.sound);
            settings.save();
            panel.applySettingsToGame();
            refreshChrome();
        });

        left.add(pauseButton);
        left.add(restart);
        left.add(settingsButton);
        left.add(muteButton);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.px(12), 0));
        right.setOpaque(false);
        scoreLabel = new JLabel();
        scoreLabel.setFont(Theme.bold(14));
        bestLabel = new JLabel();
        bestLabel.setFont(Theme.plain(12));
        bestLabel.setForeground(Theme.TEXT_DIM);
        right.add(scoreLabel);
        right.add(bestLabel);

        bar.add(left, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    /** 把内核状态同步到顶部工具条。只在文本真的变了才写控件，减少无谓重绘。 */
    private void refreshChrome() {
        if (panel == null || pauseButton == null) return;
        GameState g = panel.game();
        String pause = switch (g.phase()) {
            case READY -> "开始";
            case PAUSED -> "继续";
            case OVER -> "重开";
            default -> "暂停";
        };
        String score = "分数 " + g.scoring().score();
        String best = "最高分 " + bestScore;
        String mute = settings.sound ? "♪ 开" : "♪ 关";
        if (!pause.equals(lastPauseText)) { pauseButton.setText(pause); lastPauseText = pause; }
        if (!score.equals(lastScoreText)) { scoreLabel.setText(score); lastScoreText = score; }
        if (!best.equals(lastBestText)) { bestLabel.setText(best); lastBestText = best; }
        if (!mute.equals(lastMuteText)) { muteButton.setText(mute); lastMuteText = mute; }
    }

    private void installLookAndFeel() {
        // FlatLaf 由 run.sh 下载到 lib/ 并放进 classpath。类不存在时直接跳过——
        // 绝不能因为主题库缺失导致游戏起不来。
        try {
            Class<?> laf = Class.forName("com.formdev.flatlaf.FlatDarkLaf");
            UIManager.setLookAndFeel(
                    (javax.swing.LookAndFeel) laf.getDeclaredConstructor().newInstance());
            UIManager.put("Component.arc", 8);
            UIManager.put("Button.arc", 8);
            UIManager.put("TextComponent.arc", 6);
        } catch (Throwable ignored) {
            // 退回系统默认 LAF，功能不受影响
        }
    }

    private void shutdown() {
        try {
            settings.save();
        } finally {
            sound.shutdown();
            music.shutdown();
            frame.dispose();
            System.exit(0);
        }
    }
}
