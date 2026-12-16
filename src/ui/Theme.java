package ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.HashMap;
import java.util.Map;

import game.PieceType;

/**
 * 视觉的单一改动点：配色、字体、方块外观。
 *
 * <p>色盲友好策略：7 种方块除颜色外，叠加不同数量的内部小点。灰度打印或红绿色盲
 * 情况下，靠点数也能区分形状——但注意点数是"锦上添花"，形状本身仍是主要区分手段。
 */
public final class Theme {

    // ---- 配色（深色主题）----
    public static final Color BG          = new Color(0x12, 0x14, 0x1A);
    public static final Color PANEL       = new Color(0x1B, 0x1E, 0x26);
    public static final Color PANEL_LINE  = new Color(0x2A, 0x2F, 0x3A);
    public static final Color BOARD_BG    = new Color(0x0D, 0x0F, 0x14);
    public static final Color GRID        = new Color(0x1C, 0x21, 0x30);
    public static final Color TEXT        = new Color(0xE8, 0xEA, 0xF0);
    public static final Color TEXT_DIM    = new Color(0x8B, 0x93, 0xA7);
    public static final Color ACCENT      = new Color(0x4A, 0x9E, 0xFF);
    /** 垃圾行的灰色（刻意低饱和，与七种方块区分）。 */
    public static final Color GARBAGE     = new Color(0x5A, 0x60, 0x6E);
    public static final Color OVERLAY     = new Color(8, 10, 14, 184);

    private static final Map<PieceType, Color> COLORS = new HashMap<>();
    /** 每种方块的色盲标记点数。 */
    private static final Map<PieceType, Integer> PIPS = new HashMap<>();

    static {
        COLORS.put(PieceType.I, new Color(0x4E, 0xCD, 0xC4));
        COLORS.put(PieceType.O, new Color(0xFF, 0xD9, 0x3D));
        COLORS.put(PieceType.T, new Color(0xB3, 0x88, 0xFF));
        COLORS.put(PieceType.S, new Color(0x5D, 0xDC, 0x7A));
        COLORS.put(PieceType.Z, new Color(0xFF, 0x6B, 0x6B));
        COLORS.put(PieceType.J, new Color(0x4A, 0x9E, 0xFF));
        COLORS.put(PieceType.L, new Color(0xFF, 0xA9, 0x4D));

        PIPS.put(PieceType.I, 0);
        PIPS.put(PieceType.O, 1);
        PIPS.put(PieceType.T, 2);
        PIPS.put(PieceType.S, 3);
        PIPS.put(PieceType.Z, 3);
        PIPS.put(PieceType.J, 2);
        PIPS.put(PieceType.L, 2);
    }

    /**
     * 全局界面缩放系数。
     *
     * <p>整体面板、窗口、设置弹窗与 HTML 原型统一按此系数等比放大，
     * 需要调整整体尺寸时只改这一处。
     */
    public static final double SCALE = 1.5;

    /** 按全局缩放系数换算像素尺寸，四舍五入到整数像素。 */
    public static int px(double base) {
        return (int) Math.round(base * SCALE);
    }

    private Theme() {}

    public static Color color(PieceType t) {
        return COLORS.getOrDefault(t, TEXT);
    }

    public static int pips(PieceType t) {
        return PIPS.getOrDefault(t, 0);
    }

    // ---- 字体 ----
    private static final String FAMILY = pickFamily();

    /**
     * 选一个能显示中文的字体。Swing 默认 Dialog 在 macOS 上会退化成方框，
     * 所以按平台常见字体依次尝试。
     */
    private static String pickFamily() {
        String[] candidates = {
            "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei",
            "Noto Sans CJK SC", "Source Han Sans SC", "WenQuanYi Micro Hei",
            "Dialog"
        };
        java.util.Set<String> available = new java.util.HashSet<>(
                java.util.List.of(java.awt.GraphicsEnvironment
                        .getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for (String c : candidates) {
            if (available.contains(c)) return c;
        }
        return Font.SANS_SERIF;
    }

    /** 字号随 {@link #SCALE} 一起放大，保证文字与控件/面板同比例。 */
    public static Font font(int style, float size) {
        return new Font(FAMILY, style, (int) Math.round(size * SCALE));
    }

    public static Font bold(float size) { return font(Font.BOLD, size); }
    public static Font plain(float size) { return font(Font.PLAIN, size); }

    /** 统一开启抗锯齿。在每个 paintComponent 开头调用。 */
    public static void aa(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }

    /** 圆角矩形填充（Java2D 的 fillRoundRect 半径是固定的，这里手绘以便控制比例）。 */
    public static void roundRect(Graphics2D g, int x, int y, int w, int h, int r) {
        r = Math.max(1, Math.min(r, Math.min(w, h) / 2));
        g.fillRoundRect(x, y, w, h, r * 2, r * 2);
    }
}
