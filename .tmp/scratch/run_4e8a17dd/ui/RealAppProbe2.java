package ui;

import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import javax.swing.SwingUtilities;

public class RealAppProbe2 {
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
            System.out.println("READY: phase=" + p.game().phase() + " mode=" + p.mode());
            post(KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner(), p, KeyEvent.VK_2, '2');
        });
        Thread.sleep(300);
        SwingUtilities.invokeAndWait(() -> System.out.println("after READY VK_2: mode=" + p.mode() + " phase=" + p.game().phase()));
        SwingUtilities.invokeAndWait(() -> {
            p.startGame();
            System.out.println("started: phase=" + p.game().phase() + " game.mode=" + p.game().mode());
            post(KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner(), p, KeyEvent.VK_3, '3');
        });
        Thread.sleep(300);
        SwingUtilities.invokeAndWait(() -> System.out.println("after RUNNING VK_3: mode=" + p.mode() + " game.mode=" + p.game().mode() + " phase=" + p.game().phase()));
        SwingUtilities.invokeAndWait(() -> {
            p.togglePause();
            post(KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner(), p, KeyEvent.VK_NUMPAD4, '4');
        });
        Thread.sleep(300);
        SwingUtilities.invokeAndWait(() -> System.out.println("after PAUSED NUMPAD4: mode=" + p.mode() + " game.mode=" + p.game().mode() + " phase=" + p.game().phase()));
        System.exit(0);
    }

    static void post(java.awt.Component owner, GamePanel p, int code, char ch) {
        if (owner == null) owner = p;
        Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(
                new KeyEvent(owner, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, code, ch));
    }
}
