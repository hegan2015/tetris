package ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

import javax.imageio.ImageIO;

import audio.SoundPlayer;
import game.Board;
import game.GameState;
import game.Piece;
import game.PieceType;

/**
 * 离屏渲染探针：把 GamePanel 画到 BufferedImage 并落成 PNG。
 *
 * <p>为什么需要它：无显示器/无屏幕录制权限时，这是唯一能验证"绘制真的产出了
 * 正确画面"的手段。它同时会做像素级断言（棋盘区域非空、7 种方块颜色各出现），
 * 让"画了但画错"也能被发现，而不是靠人眼看图。
 */
public final class RenderProbe {

    private static int failed;

    public static void main(String[] args) throws Exception {
        Settings settings = new Settings();
        settings.load();

        GamePanel panel = new GamePanel(settings, new SoundPlayer());
        // 固定尺寸，避免依赖窗口管理器
        panel.setSize(Theme.px(820), Theme.px(760));
        panel.doLayout();

        GameState g = panel.game();
        g.start();

        // 构造一个内容丰富的画面：堆几行方块 + 当前方块 + Ghost + 预览
        Board b = g.board();
        PieceType[] types = PieceType.values();
        for (int y = 16; y < 20; y++) {
            for (int x = 0; x < 10; x++) {
                if (y == 16 && x > 4) continue;   // 留个缺口
                b.set(x, y, types[(x + y) % types.length]);
            }
        }
        // 让第 19 行不满，避免立刻消行导致画面变化
        b.set(9, 19, null);

        BufferedImage img = new BufferedImage(Theme.px(820), Theme.px(760), BufferedImage.TYPE_INT_RGB);
        Graphics2D gr = img.createGraphics();
        panel.paint(gr);
        gr.dispose();

        File out = new File("docs/prototype/render-check.png");
        ImageIO.write(img, "png", out);
        System.out.println("已输出: " + out.getAbsolutePath());

        // ---- 像素级断言 ----
        checkNonBlank(img);
        checkAllPieceColorsPresent(img);
        checkBoardRegionHasContent(img);

        System.out.println(failed == 0 ? "渲染探针：通过" : "渲染探针：失败 " + failed + " 项");
        System.exit(failed == 0 ? 0 : 1);
    }

    private static void check(String desc, boolean cond) {
        if (!cond) {
            failed++;
            System.out.println("  ✗ " + desc);
        }
    }

    /** 画面不能是纯色——纯色意味着什么都没画出来。 */
    private static void checkNonBlank(BufferedImage img) {
        int distinct = countDistinctColors(img);
        check("画面颜色种类应 > 20（实际 " + distinct + "），否则可能没画出内容", distinct > 20);
    }

    /** 7 种方块颜色都应能在画面上找到（说明预览/棋盘确实用了各自的配色）。 */
    private static void checkAllPieceColorsPresent(BufferedImage img) {
        for (PieceType t : PieceType.values()) {
            java.awt.Color want = Theme.color(t);
            check("画面上应出现 " + t + " 的颜色 " + want,
                    containsApproxColor(img, want, 12));
        }
    }

    /** 棋盘区域内部必须有非背景色像素。 */
    private static void checkBoardRegionHasContent(BufferedImage img) {
        // 棋盘位于面板中心，采样中心附近一块区域
        int cx = img.getWidth() / 2;
        int cy = img.getHeight() / 2;
        int nonBg = 0;
        for (int y = cy - 60; y < cy + 60; y++) {
            for (int x = cx - 60; x < cx + 60; x++) {
                int rgb = img.getRGB(x, y) & 0xFFFFFF;
                if (rgb != 0x0D0F14 && rgb != 0x12141A) nonBg++;
            }
        }
        check("棋盘中心区域应有内容像素（实际 " + nonBg + "）", nonBg > 200);
    }

    private static int countDistinctColors(BufferedImage img) {
        java.util.HashSet<Integer> set = new java.util.HashSet<>();
        Random r = new Random(1);
        for (int i = 0; i < 20000; i++) {
            int x = r.nextInt(img.getWidth());
            int y = r.nextInt(img.getHeight());
            set.add(img.getRGB(x, y) & 0xFFFFFF);
        }
        return set.size();
    }

    private static boolean containsApproxColor(BufferedImage img, java.awt.Color want, int tol) {
        for (int y = 0; y < img.getHeight(); y += 2) {
            for (int x = 0; x < img.getWidth(); x += 2) {
                int rgb = img.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF, gg = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
                if (Math.abs(r - want.getRed()) <= tol
                        && Math.abs(gg - want.getGreen()) <= tol
                        && Math.abs(b - want.getBlue()) <= tol) {
                    return true;
                }
            }
        }
        return false;
    }
}
