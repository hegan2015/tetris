package ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 可重映射的操作与默认键位。
 *
 * <p>键名用 Swing {@code KeyStroke} 的字符串形式（{@code "LEFT"}、{@code "SPACE"}、
 * {@code "A"} 等），因为最终要喂给 {@code KeyStroke.getKeyStroke("pressed " + key)}。
 * 用字符串而不是 {@code KeyEvent.VK_*} 常量，是为了能原样写进 {@code .settings}
 * 文本文件——{@code KeyEvent.VK_LEFT} 是整数，存盘后不可读也不稳定。
 *
 * <p>每个动作默认带多个键（沿用改造前的手感，如左移同时支持 ← 与 A）。
 * 重映射时把该动作的键列表替换成新按下的单个键。
 */
public final class KeyBindings {

    /** 所有可重映射的操作。{@code label} 用于设置面板，{@code defaults} 是出厂键位。 */
    public enum Action {
        LEFT       ("左移",   "LEFT", "A"),
        RIGHT      ("右移",   "RIGHT", "D"),
        DOWN       ("软降",   "DOWN", "S"),
        ROTATE_CW  ("顺时针", "UP", "W", "X"),
        ROTATE_CCW ("逆时针", "Z"),
        ROTATE_180 ("180°",   "Q"),
        HARD_DROP  ("硬降",   "SPACE"),
        HOLD       ("暂存",   "C", "SHIFT"),
        PAUSE      ("暂停",   "ESCAPE", "P"),
        RESTART    ("重开",   "ENTER"),
        MUTE       ("静音",   "M"),
        MODE_MARATHON ("模式·马拉松", "1", "NUMPAD1"),
        MODE_SPRINT   ("模式·冲刺",   "2", "NUMPAD2"),
        MODE_ULTRA    ("模式·限时",   "3", "NUMPAD3"),
        MODE_ENDGAME  ("模式·残局",   "4", "NUMPAD4");

        private final String label;
        private final String[] defaults;

        Action(String label, String... defaults) {
            this.label = label;
            this.defaults = defaults;
        }

        public String label() { return label; }

        /** 出厂键位（不可变副本，避免调用方改到内部数组）。 */
        public List<String> defaultKeys() {
            List<String> out = new ArrayList<>(defaults.length);
            Collections.addAll(out, defaults);
            return out;
        }
    }

    private KeyBindings() {}

    /** 动作对应的设置文件键名，如 {@code key.LEFT}。 */
    public static String settingKey(Action a) {
        return "key." + a.name();
    }
}
