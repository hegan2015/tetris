package ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import audio.SoundPlayer;
import game.GameMode;

public class AppShapeProbe {
    public static void main(String[] args) throws Exception {
        final GamePanel[] ph = new GamePanel[1];
        final JFrame[] fh = new JFrame[1];
        final JComboBox<GameMode>[] mh = new JComboBox[1];
        SwingUtilities.invokeAndWait(() -> {
            GamePanel p = new GamePanel(new Settings(), new SoundPlayer());
            ph[0] = p;
            JFrame f = new JFrame("俄罗斯方块");
            fh[0] = f;
            f.setLayout(new BorderLayout());
            JPanel bar = new JPanel(new BorderLayout());
            JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            left.add(new JLabel("俄罗斯方块"));
            JComboBox<GameMode> box = new JComboBox<>(GameMode.values());
            box.setSelectedItem(p.mode());
            box.setFocusable(false);
            box.addActionListener(e -> {
                Object sel = box.getSelectedItem();
                if (sel instanceof GameMode m) { p.setMode(m); p.repaint(); }
            });
            left.add(box);
            JButton b = new JButton("开始");
            b.setFocusable(false);
            left.add(b);
            bar.add(left, BorderLayout.WEST);
            f.add(bar, BorderLayout.NORTH);
            f.add(p, BorderLayout.CENTER);
            f.setSize(820, 800);
            f.setVisible(true);
            f.toFront();
            mh[0] = box;
        });
        Thread.sleep(800);
        KeyboardFocusManager kfm = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        SwingUtilities.invokeAndWait(() -> {
            System.out.println("focusOwner=" + kfm.getFocusOwner() + " class=" + (kfm.getFocusOwner() == null ? "null" : kfm.getFocusOwner().getClass().getName()));
            System.out.println("panel.isFocusOwner=" + ph[0].isFocusOwner() + " phase=" + ph[0].game().phase() + " mode=" + ph[0].mode());
        });
        // post through the real EventQueue / KeyboardFocusManager dispatch
        SwingUtilities.invokeAndWait(() -> {
            java.awt.Component owner = kfm.getFocusOwner();
            if (owner == null) owner = ph[0];
            long now = System.currentTimeMillis();
            Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(
                    new KeyEvent(owner, KeyEvent.KEY_PRESSED, now, 0, KeyEvent.VK_2, '2'));
        });
        Thread.sleep(500);
        SwingUtilities.invokeAndWait(() -> {
            System.out.println("after postEvent VK_2: panel.mode=" + ph[0].mode() + " box=" + mh[0].getSelectedItem());
            fh[0].dispose();
        });
        System.exit(0);
    }
}
