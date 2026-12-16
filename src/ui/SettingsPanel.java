package ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;

/**
 * 设置对话框。用 FlatLaf 控件（若加载失败退回系统 Look&amp;Feel，布局不变）。
 *
 * <p>控件直接改 {@link Settings} 并即时生效，关闭时落盘。不做"取消"语义：
 * 这些是手感参数，玩家调完就想立刻试，撤销反而多余。
 */
public final class SettingsPanel extends JDialog {

    private final Settings settings;
    private final Runnable onChanged;

    public SettingsPanel(Frame owner, Settings settings, Runnable onChanged) {
        super(owner, "设置", true);
        this.settings = settings;
        this.onChanged = onChanged;

        setLayout(new BorderLayout());
        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(BorderFactory.createEmptyBorder(Theme.px(18), Theme.px(20), Theme.px(12), Theme.px(20)));

        // ---- 手感 ----
        form.add(sectionTitle("手感"));

        LabeledSlider das = new LabeledSlider("DAS 延迟", "按住方向键后开始连发的等待",
                settings.dasMs, 50, 300, " ms");
        das.onChange(v -> {
            settings.dasMs = v;
            onChanged.run();
        });
        form.add(das);

        LabeledSlider arr = new LabeledSlider("ARR 间隔", "连发时每格间隔，0 = 瞬移到墙",
                settings.arrMs, 0, 100, " ms");
        arr.onChange(v -> {
            settings.arrMs = v;
            onChanged.run();
        });
        form.add(arr);

        form.add(Box.createVerticalStrut(Theme.px(10)));
        form.add(fieldLabel("锁定延迟"));
        Integer[] lockOptions = {0, 250, 500, 1000};
        JComboBox<Integer> lockCombo = new JComboBox<>(lockOptions);
        lockCombo.setSelectedItem(settings.lockDelayMs);
        lockCombo.setMaximumSize(new Dimension(Theme.px(160), Theme.px(30)));
        lockCombo.addActionListener(e -> {
            if (lockCombo.getSelectedItem() instanceof Integer ms) {
                settings.lockDelayMs = ms;
                onChanged.run();
            }
        });
        JPanel lockRow = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.px(6), 0));
        lockRow.setOpaque(false);
        lockRow.add(lockCombo);
        JLabel lockHint = new JLabel("ms（越大越宽容）");
        lockHint.setFont(Theme.plain(11));
        lockRow.add(lockHint);
        form.add(lockRow);

        // ---- 显示 ----
        form.add(Box.createVerticalStrut(Theme.px(16)));
        form.add(sectionTitle("显示"));
        form.add(checkBox("显示 Ghost（落点预览）", settings.ghost, v -> {
            settings.ghost = v;
            onChanged.run();
        }));

        // ---- 挑战 ----
        form.add(Box.createVerticalStrut(Theme.px(16)));
        form.add(sectionTitle("挑战（可选）"));
        form.add(checkBox("垃圾行上升：按间隔从底部推入障碍行", settings.garbage, v -> {
            settings.garbage = v;
            onChanged.run();
        }));
        JPanel garbageRow = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.px(6), 0));
        garbageRow.setOpaque(false);
        JLabel garbageHint = new JLabel("每");
        garbageHint.setFont(Theme.plain(11));
        garbageRow.add(garbageHint);
        Integer[] garbageOptions = {10, 20, 30, 60};
        JComboBox<Integer> garbageCombo = new JComboBox<>(garbageOptions);
        garbageCombo.setSelectedItem(Math.max(10, Math.round(settings.garbageIntervalMs / 1000f)));
        garbageCombo.setMaximumSize(new Dimension(Theme.px(90), Theme.px(30)));
        garbageCombo.addActionListener(e -> {
            if (garbageCombo.getSelectedItem() instanceof Integer sec) {
                settings.garbageIntervalMs = sec * 1000;
                onChanged.run();
            }
        });
        garbageRow.add(garbageCombo);
        JLabel garbageUnit = new JLabel("秒升起一行");
        garbageUnit.setFont(Theme.plain(11));
        garbageRow.add(garbageUnit);
        form.add(garbageRow);

        // ---- 声音 ----
        form.add(Box.createVerticalStrut(Theme.px(16)));
        form.add(sectionTitle("声音"));
        form.add(checkBox("启用音效（也可游戏中按 M）", settings.sound, v -> {
            settings.sound = v;
            onChanged.run();
        }));

        LabeledSlider vol = new LabeledSlider("音量", "音效与背景音乐共用的总音量",
                settings.volume, 0, 100, "%");
        vol.onChange(v -> {
            settings.volume = v;
            onChanged.run();
        });
        form.add(vol);

        form.add(Box.createVerticalStrut(Theme.px(10)));
        form.add(checkBox("启用背景音乐", settings.music, v -> {
            settings.music = v;
            onChanged.run();
        }));

        // 曲目下拉框：候选取 assets/audio 下实际存在的 mp3，值就是文件名（去扩展名）。
        // 存 id 而不是序号——序号会随素材增删而错位，玩家存档里的「第 3 首」
        // 某天变成另一首，这种 bug 极难被发现。
        form.add(fieldLabel("曲目"));
        JComboBox<String> trackCombo =
                new JComboBox<>(audio.AudioLoader.listMusicTracks());
        trackCombo.setSelectedItem(settings.musicTrackOrDefault());
        trackCombo.setMaximumSize(new Dimension(Theme.px(280), Theme.px(30)));
        trackCombo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                                                          int index, boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                if (value instanceof String id) {
                    setText(trackLabel(id));
                }
                setFont(Theme.plain(12));
                return this;
            }
        });
        trackCombo.addActionListener(e -> {
            if (trackCombo.getSelectedItem() instanceof String id) {
                settings.musicTrack = id;
                onChanged.run();
            }
        });
        JPanel trackRow = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.px(6), 0));
        trackRow.setOpaque(false);
        trackRow.add(trackCombo);
        form.add(trackRow);
        form.add(hintLabel("换曲立即生效（对局中也可切换）"));

        // ---- 键位 ----
        form.add(Box.createVerticalStrut(Theme.px(16)));
        form.add(sectionTitle("键位（点按钮后按新键，Esc 取消）"));
        JPanel keysPanel = new JPanel();
        keysPanel.setLayout(new BoxLayout(keysPanel, BoxLayout.Y_AXIS));
        keysPanel.setOpaque(false);
        for (KeyBindings.Action a : KeyBindings.Action.values()) {
            JButton btn = new JButton(String.join(" / ", settings.keys(a)));
            btn.setFont(Theme.plain(12));
            btn.addActionListener(e -> captureKey(a, btn));
            JPanel row = new JPanel(new BorderLayout(8, 0));
            row.setOpaque(false);
            row.add(fieldLabel(a.label()), BorderLayout.WEST);
            row.add(btn, BorderLayout.CENTER);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.px(32)));
            keysPanel.add(row);
        }
        form.add(keysPanel);

        add(new JScrollPane(form), BorderLayout.CENTER);

        // ---- 底部 ----
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.px(10), Theme.px(10)));
        JButton reset = new JButton("恢复默认");
        reset.addActionListener(e -> {
            settings.resetToDefaults();
            settings.save();
            onChanged.run();
            dispose();
            new SettingsPanel(owner, settings, onChanged).setVisible(true);
        });
        JButton close = new JButton("关闭");
        close.addActionListener(e -> {
            settings.save();
            onChanged.run();
            dispose();
        });
        buttons.add(reset);
        buttons.add(close);
        add(buttons, BorderLayout.SOUTH);

        setSize(Theme.px(460), Theme.px(560));
        setLocationRelativeTo(owner);
    }

    /**
     * 弹一个小窗捕获玩家的下一个按键，作为该动作的新主键。
     *
     * <p>用独立小窗而不是让按钮直接 Listen：按钮会吃掉空格/回车，
     * 那两个正是最需要能重绑的键，必须在一个专门的捕获窗口里读原始按键。
     */
    private void captureKey(KeyBindings.Action action, JButton btn) {
        JDialog dlg = new JDialog(this, "改键 · " + action.label(), true);
        JLabel tip = new JLabel("请按下要绑定的键（Esc 取消）", SwingConstants.CENTER);
        tip.setFont(Theme.plain(13));
        tip.setBorder(BorderFactory.createEmptyBorder(Theme.px(28), Theme.px(24), Theme.px(28), Theme.px(24)));
        dlg.add(tip);
        dlg.setUndecorated(true);
        dlg.setSize(Theme.px(280), Theme.px(120));
        dlg.setLocationRelativeTo(this);

        dlg.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent ke) {
                if (ke.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    dlg.dispose();
                    return;
                }
                String key = strokeName(ke);
                if (key == null) return;
                KeyBindings.Action conflict = settings.actionUsing(key, action);
                if (conflict != null) {
                    tip.setText("该键已被「" + conflict.label() + "」占用，换一个");
                    return;
                }
                settings.setPrimaryKey(action, key);
                settings.save();
                btn.setText(key);
                onChanged.run();
                dlg.dispose();
            }
        });

        dlg.setVisible(true);
    }

    /** 把按键事件转成 KeyStroke 名称（如 "A" / "LEFT" / "SPACE"），与绑定端格式一致。 */
    private static String strokeName(KeyEvent ke) {
        if (ke.getKeyCode() == KeyEvent.VK_UNDEFINED) return null;
        String s = KeyStroke.getKeyStrokeForEvent(ke).toString();
        String p = "pressed ";
        return s.startsWith(p) ? s.substring(p.length()) : s;
    }

    private JLabel sectionTitle(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.bold(13));
        l.setBorder(BorderFactory.createEmptyBorder(0, 0, Theme.px(8), 0));
        return l;
    }

    /**
     * 曲目 id → 下拉框显示文案。
     *
     * <p>音频素材是外部 MP3，文件名没有中文名可用，所以只给默认曲目
     * 补一个可读的说明；其余曲目原样显示文件名，不做臆测性的命名。
     */
    private static String trackLabel(String id) {
        if (audio.AudioLoader.DEFAULT_TRACK.equals(id)) {
            return "korobeiniki（俄罗斯方块主题曲）";
        }
        return id;
    }

    private JLabel fieldLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.plain(12));
        return l;
    }

    /** 灰色小字提示，用于补充说明。 */
    private JLabel hintLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.plain(11));
        l.setForeground(Theme.TEXT_DIM);
        l.setBorder(BorderFactory.createEmptyBorder(Theme.px(2), Theme.px(2), 0, 0));
        return l;
    }

    private JCheckBox checkBox(String text, boolean selected, java.util.function.Consumer<Boolean> onChange) {
        JCheckBox cb = new JCheckBox(text, selected);
        cb.setFont(Theme.plain(12));
        cb.addActionListener(e -> onChange.accept(cb.isSelected()));
        return cb;
    }

    /** 带标题、说明与当前值的滑块。 */
    private static final class LabeledSlider extends JPanel {
        private final JSlider slider;
        private final JLabel valueLabel = new JLabel();
        private final String unit;

        LabeledSlider(String title, String hint, int value, int min, int max, String unit) {
            this.unit = unit;
            setOpaque(false);
            setLayout(new GridBagLayout());
            GridBagConstraints gc = new GridBagConstraints();
            gc.insets = new Insets(0, 0, Theme.px(2), 0);

            JLabel name = new JLabel(title);
            name.setFont(Theme.plain(12));
            JLabel help = new JLabel(hint);
            help.setFont(Theme.plain(10));
            help.setForeground(Theme.TEXT_DIM);
            valueLabel.setFont(Theme.bold(12));
            valueLabel.setHorizontalAlignment(SwingConstants.RIGHT);

            slider = new JSlider(min, max, value);
            slider.setOpaque(false);

            gc.gridx = 0; gc.gridy = 0; gc.weightx = 1; gc.fill = GridBagConstraints.HORIZONTAL;
            add(name, gc);
            gc.gridx = 1; gc.weightx = 0; gc.fill = GridBagConstraints.NONE;
            add(valueLabel, gc);

            gc.gridx = 0; gc.gridy = 1; gc.gridwidth = 2; gc.weightx = 1;
            gc.fill = GridBagConstraints.HORIZONTAL;
            add(slider, gc);

            gc.gridx = 0; gc.gridy = 2; gc.gridwidth = 2; gc.weightx = 1;
            add(help, gc);

            syncValue();
            slider.addChangeListener(e -> syncValue());
        }

        private void syncValue() {
            valueLabel.setText(slider.getValue() + unit);
        }

        void onChange(java.util.function.IntConsumer c) {
            slider.addChangeListener(e -> c.accept(slider.getValue()));
        }
    }
}
