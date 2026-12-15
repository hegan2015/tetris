package ui;

import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import javax.swing.SwingUtilities;

public class RealAppProbe {
    public static void main(String[] args) throws Exception {
        final Object[] app = new Object[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                Class<?> c = Class.forName("ui.TetrisGame");
                Object o = c.getDeclaredConstructor().newInstance();
                Method run = c.getDeclaredMethod("run");
                run.setAccessible(true);
                run.invoke(o);
                app[0] = o;
            } catch (Exception e) { throw new RuntimeException(e); }
        });
        Thread.sleep(800);
        Field pf = app[0].getClass().getDeclaredField("panel");
        pf.setAccessible(true);
        GamePanel p = (GamePanel) pf.get(app[0]);
        SwingUtilities.invokeAndWait(() -> {
            System.out.println("phase=" + p.game().phase() + " mode=" + p.mode());
            System.out.println("focusOwner=" + KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner());
            System.out.println("panel.isFocusOwner=" + p.isFocusOwner());
        });
        SwingUtilities.invokeAndWait(() -> {
            java.awt.Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (owner == null) owner = p;
            long now = System.currentTimeMillis();
            Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(
                    new KeyEvent(owner, KeyEvent.KEY_PRESSED, now, 0, KeyEvent.VK_2, '2'));
        });
        Thread.sleep(400);
        SwingUtilities.invokeAndWait(() -> {
            System.out.println("after postEvent VK_2: mode=" + p.mode());
            p.startGame();
            System.out.println("after start phase=" + p.game().phase());
            java.awt.Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (owner == null) owner = p;
            long now = System.currentTimeMillis();
            Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(
                    new KeyEvent(owner, KeyEvent.KEY_PRESSED, now, 0, KeyEvent.VK_3, '3'));
        });
        Thread.sleep(400);
        SwingUtilities.invokeAndWait(() -> {
            System.out.println("after running+postEvent VK_3: mode=" + p.mode());
        });
        System.exit(0);
    }
}
