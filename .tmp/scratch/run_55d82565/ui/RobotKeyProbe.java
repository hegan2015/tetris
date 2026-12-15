package ui;

import java.awt.KeyboardFocusManager;
import java.awt.Robot;
import java.awt.event.KeyEvent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import audio.SoundPlayer;

public class RobotKeyProbe {
    public static void main(String[] args) throws Exception {
        final GamePanel[] holder = new GamePanel[1];
        final JFrame[] fh = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            GamePanel p = new GamePanel(new Settings(), new SoundPlayer());
            holder[0] = p;
            JFrame f = new JFrame("probe");
            fh[0] = f;
            f.getContentPane().add(p, java.awt.BorderLayout.CENTER);
            f.setSize(820, 760);
            f.setVisible(true);
            f.toFront();
        });
        Thread.sleep(1200);
        SwingUtilities.invokeAndWait(() -> {
            System.out.println("focusOwner=" + KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner());
            System.out.println("panel.isFocusOwner=" + holder[0].isFocusOwner() + " phase=" + holder[0].game().phase());
        });
        Robot r = new Robot();
        r.setAutoDelay(60);
        r.keyPress(KeyEvent.VK_2);
        r.keyRelease(KeyEvent.VK_2);
        Thread.sleep(300);
        SwingUtilities.invokeAndWait(() -> {
            System.out.println("after robot '2': panel.mode=" + holder[0].mode() + " phase=" + holder[0].game().phase());
            fh[0].dispose();
        });
        System.exit(0);
    }
}
