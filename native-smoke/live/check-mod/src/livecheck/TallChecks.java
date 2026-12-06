package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.MultilineTextField;
import dialogueeditor.editor.PendingEdits;

import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

// PR 29: the editor grows up to 70 px above the text panel, the extra goes to the field
public final class TallChecks {

    private static float wide;

    private TallChecks() {
    }

    private static PositionAPI text() {
        return ((UIComponentAPI) De.dialog().getTextPanel()).getPosition();
    }

    private static float fieldH() {
        MultilineTextField f = TokenChecks.field();
        PositionAPI p = f == null ? null : (PositionAPI) De.get(f, "position", PositionAPI.class);
        return p == null ? -1f : p.getHeight();
    }

    private static List<?> children(Object node) {
        try {
            return (List<?>) java.lang.invoke.MethodHandles.privateLookupIn(node.getClass(), java.lang.invoke.MethodHandles.lookup()).findVirtual(node.getClass(), "getChildrenCopy", MethodType.methodType(List.class)).invoke(node);
        } catch (Throwable t) {
            return List.of();
        }
    }

    private static String rect(PositionAPI p) {
        return p.getX() + "," + p.getY() + " " + p.getWidth() + "x" + p.getHeight();
    }

    private static int listRows() {
        TooltipMakerAPI list = (TooltipMakerAPI) De.get(De.panel(), "listElement", TooltipMakerAPI.class);
        if (list == null || list.getExternalScroller() == null) return -1;
        return Math.round((list.getExternalScroller().getPosition().getHeight() + 2f) / 26f);
    }

    private static void ctrlH() {
        MultilineTextField f = TokenChecks.field();
        De.call(f, "focus", MethodType.methodType(void.class));
        De.call(f, "moveTo", MethodType.methodType(void.class, int.class, boolean.class), 10, false);
        List<com.fs.starfarer.api.input.InputEventAPI> events = new ArrayList<>();
        events.add(FakeEvent.key(35, 'h', true));
        f.processInput(events);
        Tools.rebuild();
    }

    private static void selectOpening() {
        De.select(JournalChecks.opening());
        Tools.rebuild();
    }

    private static void selectOption() {
        De.select(JournalChecks.option("Go to A"));
        Tools.rebuild();
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            AdvancedChecks.advanced(false);
            c.frames(5);
        });
        steps.add(c -> {
            PositionAPI t = text();
            PositionAPI r = De.root().getPosition();
            wide = r.getWidth();
            float screenH = Global.getSettings().getScreenHeight();
            float grow = (r.getY() + r.getHeight()) - (t.getY() + t.getHeight());
            c.note("screen " + Global.getSettings().getScreenWidth() + "x" + screenH + ", text panel " + rect(t) + ", editor " + rect(r) + ", grow " + grow);
            c.expect(Math.abs(r.getY() - t.getY()) < 0.5f, "editor bottom is the text panel's bottom");
            c.expect(grow > -0.5f && grow < 70.5f, "editor grows 0 to 70 px above the text panel (" + grow + ")");
            c.expect(Math.abs(r.getHeight() - (Math.round(t.getHeight()) + grow)) < 0.5f, "editor height is text panel height plus grow");
            c.expect(r.getY() + r.getHeight() <= screenH - 10f + 0.5f, "editor top leaves 10 px to the screen top");
            if (screenH - (t.getY() + t.getHeight()) - 10f >= 70f) c.expect(Math.abs(grow - 70f) < 0.5f, "with room above, the editor grows the full 70 px");
            PositionAPI o = ((UIComponentAPI) De.dialog().getOptionPanel()).getPosition();
            boolean overlap = o.getX() < r.getX() + r.getWidth() && r.getX() < o.getX() + o.getWidth() && o.getY() < r.getY() + r.getHeight() - 0.5f && r.getY() < o.getY() + o.getHeight() - 0.5f;
            c.note("option panel " + rect(o));
            c.expect(!overlap, "the option panel is not covered by the editor");
            List<String> above = new ArrayList<>();
            for (Object child : children(De.dialog())) {
                if (!(child instanceof UIComponentAPI u) || child == De.root()) continue;
                PositionAPI p = u.getPosition();
                if (p.getWidth() <= 0 || p.getHeight() <= 0) continue;
                boolean inX = p.getX() < r.getX() + r.getWidth() && r.getX() < p.getX() + p.getWidth();
                boolean inY = p.getY() + p.getHeight() > t.getY() + t.getHeight() + 0.5f && p.getY() < r.getY() + r.getHeight();
                if (inX && inY) above.add(child.getClass().getSimpleName() + " " + rect(p) + (u.getOpacity() < 1f ? " opacity " + u.getOpacity() : ""));
            }
            c.note("dialog children in the editor's band above the text panel: " + above);
            selectOpening();
            c.frames(2);
        });
        steps.add(c -> {
            float h = fieldH();
            c.note("600 px text entry field " + h + " (text panel " + text().getHeight() + ")");
            if (Math.abs(text().getHeight() - 400f) < 0.5f && Math.abs(De.root().getPosition().getHeight() - 470f) < 0.5f) c.expect(Math.abs(h - 140f) < 0.5f, "600 px: text entry field is 140 px");
            c.eq(De.overlaps(), List.of(), "600 px text entry: no overlaps");
            c.note("600 px list rows " + listRows());
            c.expect(listRows() == 4, "600 px: the list keeps 4 rows");
        });
        steps.add(c -> c.shot("tall-text-600"));
        steps.add(c -> {
            selectOption();
            c.frames(2);
        });
        steps.add(c -> {
            float h = fieldH();
            c.note("600 px option entry field " + h);
            if (Math.abs(De.root().getPosition().getHeight() - 470f) < 0.5f) c.expect(Math.abs(h - 104f) < 0.5f, "600 px: option entry field is 104 px");
            c.eq(De.overlaps(), List.of(), "600 px option entry: no overlaps");
        });
        steps.add(c -> c.shot("tall-option-600"));
        steps.add(c -> {
            selectOpening();
            ctrlH();
            c.frames(2);
        });
        steps.add(c -> {
            float h = fieldH();
            c.note("600 px marked text field " + h + ", marks " + ((List<?>) De.call(TokenChecks.field(), "marks", MethodType.methodType(List.class))).size());
            if (Math.abs(De.root().getPosition().getHeight() - 470f) < 0.5f) c.expect(Math.abs(h - 104f) < 0.5f, "600 px: marked text field is 104 px");
            c.eq(De.overlaps(), List.of(), "600 px marked text: no overlaps");
        });
        steps.add(c -> c.shot("tall-marked-600"));
        steps.add(c -> {
            PositionAPIHolder.narrow();
            selectOpening();
            c.frames(2);
        });
        steps.add(c -> {
            c.note("360 px: list rows " + listRows() + ", text field " + fieldH());
            c.eq(listRows(), 4, "360 px: the list has 4 rows");
            if (Math.abs(De.root().getPosition().getHeight() - 470f) < 0.5f) c.expect(Math.abs(fieldH() - 140f) < 0.5f, "360 px: text entry field is 140 px");
            c.eq(De.overlaps(), List.of(), "360 px text entry: no overlaps");
        });
        steps.add(c -> c.shot("tall-text-360"));
        steps.add(c -> {
            selectOption();
            c.frames(2);
        });
        steps.add(c -> {
            c.note("360 px option field " + fieldH());
            if (Math.abs(De.root().getPosition().getHeight() - 470f) < 0.5f) c.expect(Math.abs(fieldH() - 40f) < 0.5f, "360 px: option entry field is 40 px");
            c.eq(De.overlaps(), List.of(), "360 px option entry: no overlaps");
        });
        steps.add(c -> c.shot("tall-option-360"));
        steps.add(c -> {
            PositionAPI r = De.root().getPosition();
            r.setSize(wide, r.getHeight());
            Tools.rebuild();
            c.frames(2);
        });
        for (int i = 0; i < 5; i++) {
            final int tab = i;
            steps.add(c -> {
                Tools.tab(tab);
                c.frames(3);
            });
            steps.add(c -> {
                c.note("tools tab " + tab + ": editor " + rect(De.root().getPosition()) + ", cut tabs " + Tools.cutTabs());
                c.eq(De.overlaps(), List.of(), "tools tab " + tab + ": no overlaps");
            });
            steps.add(c -> c.shot("tall-tools-" + tab));
        }
        steps.add(c -> {
            De.view(false);
            AdvancedChecks.advanced(true);
            c.frames(3);
        });
        steps.add(c -> {
            PositionAPI r = De.root().getPosition();
            c.note("advanced: editor " + rect(r) + ", text panel " + rect(text()));
            c.expect(Math.abs(r.getWidth() - 1110f) < 0.5f || text().getWidth() != 500f, "advanced is 1110 px wide");
            c.expect(Math.abs(r.getY() - text().getY()) < 0.5f, "advanced bottom is the text panel's bottom");
            c.eq(De.overlaps(), List.of(), "advanced: no overlaps");
        });
        steps.add(c -> c.shot("tall-advanced-1110"));
        steps.add(c -> {
            PendingEdits.clear();
            AdvancedChecks.advanced(false);
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            De.quiet();
            c.keepDialog(false);
            c.frames(10);
        });
        return steps;
    }
}
