package ui;

import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import audio.SoundPlayer;
import game.GameMode;

public class RealDispatchProbe {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Settings s = new Settings();
            GamePanel p = new GamePanel(s, new SoundPlayer());
            JFrame f = new JFrame("probe");
            f.getContentPane().add(p, java.awt.BorderLayout.CENTER);
            f.setSize(820, 760);
            f.setVisible(true);
            System.out.println("after visible: phase=" + p.game().phase() + " mode=" + p.mode());
            System.out.println("focusOwner=" + KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner());
            System.out.println("panel.isFocusOwner=" + p.isFocusOwner());
            // synthetic dispatch through the real path: dispatch to focus owner (or panel)
            java.awt.Component target = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (target == null) target = p;
            long now = System.currentTimeMillis();
            target.dispatchEvent(new KeyEvent(target, KeyEvent.KEY_PRESSED, now, 0, KeyEvent.VK_2, '2'));
            System.out.println("after dispatch VK_2 to " + target.getClass().getSimpleName() + ": panel.mode=" + p.mode() + " game.mode=" + p.game().mode());
            f.dispose();
        });
        System.exit(0);
    }
}
