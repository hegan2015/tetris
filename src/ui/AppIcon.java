package ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import game.PieceType;

/**
 * 程序化生成的应用图标：深色圆角板上放一枚 T 块。
 *
 * <p><b>为什么不放一张 png</b>：项目里没有任何图片资源，二进制资源还要跟着
 * 分辨率走（16px 任务栏和 512px Dock 需要不同尺寸，硬缩放大图会糊）。用 Java2D
 * 现画，每个尺寸都是原生清晰，且配色、块样式直接取自 {@link Theme} 与
 * {@link PieceType#cells(int)}——图标永远和游戏里的方块长得一样，改了配色不会
 * 出现"图标还是老颜色"的不一致。
 *
 * <p>选 T 块而不是七种都画：16px 下细节会被抹平，单一形状才立得住；T 块本身也是
 * 本作计分体系（T-Spin）里最有辨识度的形状。
 */
public final class AppIcon {

    /**
     * 提供的尺寸。macOS Dock 会挑最接近实际显示像素的一张，
     * 缺了小尺寸会导致 Dock 缩小时发虚。
     */
    private static final int[] SIZES = {16, 24, 32, 48, 64, 128, 256, 512};

    private AppIcon() {}

    /** 全部尺寸，供 {@code JFrame#setIconImages} 使用。 */
    public static List<BufferedImage> createAll() {
        List<BufferedImage> list = new ArrayList<>(SIZES.length);
        for (int size : SIZES) list.add(render(size));
        return list;
    }

    /** 画一张指定边长的图标。{@code size} 建议取 {@link #SIZES} 中的值。 */
    public static BufferedImage render(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        float s = size;

        // ---- 底板：与棋盘同色的圆角方块 ----
        float pad = s * 0.06f;
        float arc = s * 0.22f;
        RoundRectangle2D plate = new RoundRectangle2D.Float(
                pad, pad, s - 2 * pad, s - 2 * pad, arc, arc);
        g.setColor(Theme.BOARD_BG);
        g.fill(plate);
        g.setColor(Theme.PANEL_LINE);
        g.setStroke(new BasicStroke(Math.max(1f, s * 0.018f)));
        g.draw(plate);

        // ---- T 块：形状直接取自 SRS 表，不另抄一份坐标 ----
        int[][] cells = PieceType.T.cells(0);
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (int[] c : cells) {
            minX = Math.min(minX, c[0]);
            maxX = Math.max(maxX, c[0]);
            minY = Math.min(minY, c[1]);
            maxY = Math.max(maxY, c[1]);
        }
        int cols = maxX - minX + 1;
        int rows = maxY - minY + 1;

        // 留边后按较紧的一维定格宽，保证整块完整落在底板内
        float area = s - 2 * pad;
        float inset = area * 0.11f;
        float cell = Math.min((area - 2 * inset) / cols, (area - 2 * inset) / rows);
        float gw = cell * cols;
        float gh = cell * rows;
        float ox = (s - gw) / 2f;
        float oy = (s - gh) / 2f;

        Color base = Theme.color(PieceType.T);
        for (int[] c : cells) {
            drawBlock(g, ox + (c[0] - minX) * cell, oy + (c[1] - minY) * cell, cell, base);
        }

        g.dispose();
        return img;
    }

    /** 单格：圆角块 + 顶部高光 + 底部暗边，与 {@code GamePanel.drawCell} 同一套观感。 */
    private static void drawBlock(Graphics2D g, float x, float y, float size, Color base) {
        float gap = Math.max(size * 0.05f, 0.5f);
        float arc = Math.max(size * 0.24f, 1f);
        float inner = size - 2 * gap;
        if (inner <= 0) return;

        g.setColor(base);
        g.fill(new RoundRectangle2D.Float(x + gap, y + gap, inner, inner, arc, arc));

        float band = Math.max(size * 0.20f, 0.7f);
        float bx = x + gap * 2;
        float bw = Math.max(inner - 2 * gap, 0.5f);
        g.setColor(new Color(1f, 1f, 1f, 0.32f));
        g.fill(new RoundRectangle2D.Float(bx, y + gap * 2, bw, band, arc * 0.7f, arc * 0.7f));
        g.setColor(new Color(0f, 0f, 0f, 0.26f));
        g.fill(new RoundRectangle2D.Float(
                bx, y + size - gap * 2 - band, bw, band, arc * 0.7f, arc * 0.7f));
    }
}
