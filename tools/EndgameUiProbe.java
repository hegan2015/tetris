package ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

import javax.imageio.ImageIO;

import audio.SoundPlayer;
import game.GameMode;
import game.GameState;

/**
 * 残局 UI 离屏探针：验证「过关横幅」与「侧栏关卡卡片」真的画出来了。
 *
 * <p>为什么需要：无屏幕录制权限时，这是唯一能验证绘制产出的手段。
 * 关键判据利用了一个事实——过场期间棋盘是空的，所以棋盘中心区域的
 * 任何亮色像素都只能来自横幅，不会与方块混淆。
 */
public final class EndgameUiProbe {

    private static int failed;

    public static void main(String[] args) throws Exception {
        Settings settings = new Settings();
        settings.load();

        SoundPlayer sound = new SoundPlayer();
        GamePanel panel = new GamePanel(settings, sound);
        panel.setSize(Theme.px(820), Theme.px(760));
        panel.doLayout();

        GameState g = panel.game();
        g.start(GameMode.ENDGAME);
        check(g.mode() == GameMode.ENDGAME, "应处于残局模式");

        // ---- 1) 侧栏：残局应有一张关卡卡片（把「等级」换掉）----
        BufferedImage running = render(panel);
        ImageIO.write(running, "png", new File("out/endgame-stage1.png"));
        int leftInk = inkIn(running, 0, Theme.px(150), Theme.px(40), Theme.px(700));
        check(leftInk > 400, "左栏应有内容（墨迹像素 " + leftInk + "）");

        // ---- 2) 触发过关过场 ----
        g.board().reset();
        g.hardDrop();
        check(g.endgameAdvancePending(), "清关后应进入过场");
        check(g.endgameStage() == 1, "过场应已指向第 2 关（关号 " + g.endgameStage() + "）");

        // 横幅是淡入淡出的：过场起点与终点的透明度都是 0，所以要在中段取样。
        g.tick(GameMode.ENDGAME_TRANSITION_MS / 2);
        check(g.endgameAdvancePending(), "过场中段应仍在过场里");

        BufferedImage transition = render(panel);
        ImageIO.write(transition, "png", new File("out/endgame-transition.png"));

        // ---- 3) 横幅：棋盘中心带应出现明显亮色（空盘+横幅）----
        int bannerInk = accentIn(transition);
        check(bannerInk > 300, "过场横幅应画出亮色像素（实际 " + bannerInk + "）");

        // 反证：把过场走完后再画，同一区域不应再有横幅
        g.tick(GameMode.ENDGAME_TRANSITION_MS);
        check(!g.endgameAdvancePending(), "倒计时结束后应退出过场");

        // ---- 4) 侧栏不溢出：底部留白带不应有卡片墨迹 ----
        int bottomInk = inkIn(transition, 0, Theme.px(160), Theme.px(700), Theme.px(760));
        check(bottomInk < 40, "侧栏卡片不应溢出到面板底部（底部墨迹 " + bottomInk + "）");
        BufferedImage after = render(panel);
        ImageIO.write(after, "png", new File("out/endgame-stage2.png"));
        int afterInk = accentIn(after);
        check(afterInk < bannerInk / 2,
                "横幅应消失（过场 " + bannerInk + " → 之后 " + afterInk + "）");

        // ---- 5) 第 2 关行数应比第 1 关多（行数递进在 UI 上取得到）----
        check(g.endgameRows() == GameMode.endgameRows(1), "第 2 关行数应为 "
                + GameMode.endgameRows(1) + "（实际 " + g.endgameRows() + "）");

        // ---- 6) 侧栏关卡卡片文案不得超出卡片内宽 ----
        // 卡片宽 140×SCALE、左右内边距各 12×SCALE，可用 (140-24)×SCALE。
        // 卡片文案带上了「行」和「洞」两个数字，
        // 比原来的「X 行」长，容易在窄侧栏里顶到边框，故逐关量最长的那个。
        java.awt.FontMetrics fm = panel.getFontMetrics(Theme.bold(11));
        int widest = 0;
        String widestTxt = "";
        for (int st = 0; st < GameMode.endgameStages(); st++) {
            String label = "关卡 · " + GameMode.endgameRows(st) + " 行 "
                    + GameMode.endgameHoles(st) + " 洞";
            int tw = fm.stringWidth(label);
            if (tw > widest) { widest = tw; widestTxt = label; }
        }
        int inner = Theme.px(140 - 24);
        check(widest <= inner, "关卡卡片文案应不超过卡片内宽 " + inner + "px（最宽 \""
                + widestTxt + "\" = " + widest + "px）");

        System.out.println(failed == 0 ? "\n残局 UI 探针全部通过" : "\n失败 " + failed + " 项");
        System.exit(failed == 0 ? 0 : 1);
    }

    private static BufferedImage render(GamePanel panel) {
        BufferedImage img = new BufferedImage(panel.getWidth(), panel.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = img.createGraphics();
        try {
            panel.paint(g2);
        } finally {
            g2.dispose();
        }
        return img;
    }

    /** 统计矩形区域内明显非底色的像素数（粗判"画了东西"）。 */
    private static int inkIn(BufferedImage img, int x0, int x1, int y0, int y1) {
        int n = 0;
        for (int y = y0; y < y1 && y < img.getHeight(); y++) {
            for (int x = x0; x < x1 && x < img.getWidth(); x++) {
                int rgb = img.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF, gg = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
                if (r + gg + b > 300) n++;
            }
        }
        return n;
    }

    /** 统计棋盘中心带里的亮色像素——空盘时只可能来自横幅。 */
    private static int accentIn(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        return inkIn(img, w / 2 - 200, w / 2 + 200, h / 2 - 60, h / 2 + 60);
    }

    private static void check(boolean ok, String msg) {
        if (ok) {
            System.out.println("  PASS  " + msg);
        } else {
            System.out.println("  FAIL  " + msg);
            failed++;
        }
    }
}
