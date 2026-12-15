package ui;

import java.awt.KeyboardFocusManager;
import java.awt.Robot;
import java.awt.event.KeyEvent;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import audio.SoundPlayer;

public class KeyMatchProbe {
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
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            System.out.println("EVENT id=" + e.getID() + " keyCode=" + e.getKeyCode() + " keyChar=" + (int) e.getKeyChar() + " mods=" + e.getModifiersEx()
                    + " isShift=" + e.isShiftDown() + " when=" + e.getWhen());
            if (e.getID() == KeyEvent.KEY_PRESSED) {
                KeyStroke ks = KeyStroke.getKeyStrokeForEvent(e);
                System.out.println("  KeyStrokeForEvent=" + ks + " code=" + ks.getKeyCode() + " char=" + (int) ks.getKeyChar() + " mods=" + ks.getModifiers());
                javax.swing.InputMap im = holder[0].getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
                System.out.println("  im.get(ks)=" + im.get(ks));
                System.out.println("  im.get('pressed 2')=" + im.get(KeyStroke.getKeyStroke("pressed 2")));
                System.out.println("  equals? " + ks.equals(KeyStroke.getKeyStroke("pressed 2")));
            }
            return false;
        });
        Robot r = new Robot();
        r.setAutoDelay(80);
        r.keyPress(KeyEvent.VK_2);
        r.keyRelease(KeyEvent.VK_2);
        Thread.sleep(500);
        SwingUtilities.invokeAndWait(() -> {
            System.out.println("after robot '2': panel.mode=" + holder[0].mode());
            fh[0].dispose();
        });
        System.exit(0);
    }
}
