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

    private static final String[] BUTTONS = {"Back", "Apply", "Save", "Close"};

    private WidthChecks() {
    }

    private static void viewport(Ctx c, String where) {
        com.fs.starfarer.api.ui.TooltipMakerAPI list = (com.fs.starfarer.api.ui.TooltipMakerAPI) De.get(De.panel(), "listElement", com.fs.starfarer.api.ui.TooltipMakerAPI.class);
        if (list != null && list.getExternalScroller() != null) {
            float lh = list.getExternalScroller().getPosition().getHeight();
            int rows = Math.round((lh + 2f) / 26f);
            c.note(where + ": entry list viewport " + lh + " px high (" + rows + " rows), " + De.rows().size() + " entries");
            c.expect(Math.abs((lh + 2f) % 26f) < 0.5f, where + ": entry list viewport is whole rows plus 2 px (" + lh + ")");
            c.expect(rows >= 2, where + ": entry list shows at least 2 rows (" + rows + ")");
        }
    }

    private static void row(Ctx c, String where) {
        PositionAPI root = De.root().getPosition();
        c.note(where + ": screen " + Global.getSettings().getScreenWidth() + "x" + Global.getSettings().getScreenHeight()
                + ", panel " + root.getWidth() + "x" + root.getHeight() + " at " + root.getX() + "," + root.getY());
        viewport(c, where);
        List<PositionAPI> placed = new ArrayList<>();
        for (String name : BUTTONS) {
            ButtonAPI button = De.button(name.substring(0, 3));
            c.expect(button != null, where + ": " + name + " button is there");
            if (button == null) continue;
            PositionAPI p = button.getPosition();
            c.note(where + ": " + name + " shows '" + button.getText() + "' at x " + p.getX() + " w " + p.getWidth() + " (window " + De.where(p) + ")");
            c.expect(p.getX() >= root.getX() - 0.5f && p.getX() + p.getWidth() <= root.getX() + root.getWidth() + 0.5f, where + ": " + name + " is inside the panel");
            boolean overlaps = false;
            for (PositionAPI o : placed) {
                overlaps |= p.getX() < o.getX() + o.getWidth() && o.getX() < p.getX() + p.getWidth() && p.getY() < o.getY() + o.getHeight() && o.getY() < p.getY() + p.getHeight();
            }
            c.expect(!overlaps, where + ": " + name + " does not overlap another button");
            c.expect(p.getY() >= root.getY() - 0.5f && p.getY() + p.getHeight() <= root.getY() + root.getHeight() + 0.5f, where + ": " + name + " is inside the panel height");
            c.expect(!String.valueOf(button.getText()).endsWith("..."), where + ": " + name + " label is not cut off");
            placed.add(p);
        }
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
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
            int option = De.find("Go to B");
            if (option >= 0) De.select(option);
            c.frames(3);
        });
        steps.add(c -> {
            c.note("600 px option buttons overlapping: " + De.overlaps());
            c.expect(De.overlaps().isEmpty(), "600 px with an option selected: no buttons overlap");
            c.shot("option-600");
        });
        steps.add(c -> {
            int text = De.find("Fixture text A");
            if (text >= 0) De.select(text);
            c.frames(3);
        });
        steps.add(c -> {
            row(c, "screen width");
            String all = Ui.text(De.root());
            c.note("panel text: " + all.replace('\n', '|'));
            c.expect(all.contains("Step 2 after \"Go to A\""), "step strip names the step and the click");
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
            viewport(c, "360 px with an option");
            c.note("360 px option buttons overlapping: " + De.overlaps());
            c.expect(De.overlaps().isEmpty(), "360 px with an option selected: no buttons overlap");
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
