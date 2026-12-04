package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import dialogueeditor.editor.EditorPanel;

import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

// the button row at the panel width this screen gives and at the 360 px minimum
public final class WidthChecks {

    private static final String[] BUTTONS = {"Apply", "Save", "Back", "Refresh", "Close"};

    private WidthChecks() {
    }

    private static void row(Ctx c, String where) {
        PositionAPI root = De.root().getPosition();
        c.note(where + ": screen " + Global.getSettings().getScreenWidth() + "x" + Global.getSettings().getScreenHeight()
                + ", panel " + root.getWidth() + "x" + root.getHeight() + " at " + root.getX() + "," + root.getY());
        float lastRight = -1f;
        for (String name : BUTTONS) {
            ButtonAPI button = De.button(name.substring(0, 3));
            c.expect(button != null, where + ": " + name + " button is there");
            if (button == null) continue;
            PositionAPI p = button.getPosition();
            c.note(where + ": " + name + " shows '" + button.getText() + "' at x " + p.getX() + " w " + p.getWidth() + " (window " + De.where(p) + ")");
            c.expect(p.getX() >= root.getX() - 0.5f && p.getX() + p.getWidth() <= root.getX() + root.getWidth() + 0.5f, where + ": " + name + " is inside the panel");
            c.expect(p.getX() >= lastRight, where + ": " + name + " does not overlap the button left of it");
            c.expect(!String.valueOf(button.getText()).endsWith("..."), where + ": " + name + " label is not cut off");
            lastRight = p.getX() + p.getWidth();
        }
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            // a text entry, so the colour presets (one is "Bad") are not on screen
            int text = De.find("Fixture text A");
            c.expect(text >= 0, "step A text is listed");
            if (text >= 0) De.select(text);
            c.frames(3);
        });
        steps.add(c -> {
            row(c, "screen width");
            c.shot("buttons-screen");
        });
        steps.add(c -> {
            PositionAPI root = De.root().getPosition();
            root.setSize(360f, root.getHeight());
            De.call(De.panel(), "rebuild", MethodType.methodType(void.class));
            c.frames(5);
        });
        steps.add(c -> {
            c.near(De.root().getPosition().getWidth(), 360f, 0.5f, "panel is 360 px wide");
            c.frames(5);
        });
        steps.add(c -> {
            row(c, "360 px");
            c.shot("buttons-360");
        });
        steps.add(c -> {
            int option = De.find("Go to B");
            c.expect(option >= 0, "Go to B option is listed");
            if (option >= 0) De.select(option);
            c.frames(3);
        });
        steps.add(c -> {
            for (String preset : new String[]{"Default", "Highlight", "Good", "Bad", "Gray", "Story"}) {
                ButtonAPI b = Ui.button(De.root(), preset);
                c.expect(b != null, "360 px: colour preset " + preset + " shows its full label");
                if (b != null) c.note("360 px: preset " + preset + " at " + De.where(b.getPosition()) + " w " + b.getPosition().getWidth());
            }
            c.shot("presets-360");
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(5);
        });
        return steps;
    }
}
