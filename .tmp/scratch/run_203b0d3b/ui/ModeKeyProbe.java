package ui;

import java.awt.event.ActionEvent;
import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.KeyStroke;

import audio.SoundPlayer;
import game.GameMode;
import game.GameState;

public class ModeKeyProbe {
    public static void main(String[] args) {
        Settings s = new Settings();
        GamePanel p = new GamePanel(s, new SoundPlayer(null));
        p.setSize(820, 760);
        System.out.println("phase=" + p.game().phase() + " mode=" + p.mode());
        for (String k : new String[]{"pressed 1", "pressed 2", "pressed 3", "pressed 4"}) {
            Object n = p.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(KeyStroke.getKeyStroke(k));
            System.out.println(k + " -> " + n + " stroke=" + KeyStroke.getKeyStroke(k));
        }
        press(p, "pressed 2");
        System.out.println("after 2: panel.mode=" + p.mode() + " game.mode=" + p.game().mode());
        p.startGame();
        press(p, "pressed 3");
        System.out.println("after start+3: panel.mode=" + p.mode() + " game.mode=" + p.game().mode() + " phase=" + p.game().phase());
        p.game().togglePause();
        press(p, "pressed 4");
        System.out.println("paused+4: panel.mode=" + p.mode());
        System.exit(0);
    }

    static void press(GamePanel p, String stroke) {
        Object name = p.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(KeyStroke.getKeyStroke(stroke));
        if (name == null) { System.out.println("NO BINDING " + stroke); return; }
        Action a = p.getActionMap().get(name);
        if (a == null) { System.out.println("NO ACTION " + name); return; }
        a.actionPerformed(new ActionEvent(p, ActionEvent.ACTION_PERFORMED, String.valueOf(name)));
    }
}
