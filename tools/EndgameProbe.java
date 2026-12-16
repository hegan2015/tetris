package ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

import audio.SoundPlayer;
import game.GameMode;

/**
 * 残局模式开局取证：离屏渲染一帧，并统计灰色垃圾像素。
 *
 * <p>无显示器时用来确认「残局真的摆出来了、而且按垃圾色画」，
 * 避免只靠 Board 断言而漏掉渲染层没接上的情况。
 */
public final class EndgameProbe {

    public static void main(String[] args) throws Exception {
        Settings settings = new Settings();
        settings.load();

        GamePanel panel = new GamePanel(settings, new SoundPlayer());
        panel.setSize(Theme.px(820), Theme.px(760));
        panel.doLayout();
        panel.setMode(GameMode.ENDGAME);
        panel.startGame();

        int rows = panel.game().board().garbageRows();
        System.out.println("模式=" + panel.game().mode() + " 垃圾行=" + rows);

        BufferedImage img = new BufferedImage(Theme.px(820), Theme.px(760), BufferedImage.TYPE_INT_RGB);
        Graphics2D gr = img.createGraphics();
        panel.paint(gr);
        gr.dispose();

        int garbageRgb = Theme.GARBAGE.getRGB() & 0xFFFFFF;
        int hit = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if ((img.getRGB(x, y) & 0xFFFFFF) == garbageRgb) hit++;
            }
        }
        System.out.println("垃圾色像素=" + hit);

        File out = new File("docs/prototype/endgame-open.png");
        ImageIO.write(img, "png", out);
        System.out.println("已输出: " + out.getAbsolutePath());
        // 声卡/EDT 都是非守护线程，不显式退出会一直挂着
        System.exit(0);
    }
}
