package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.listeners.CampaignInputListener;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.MultilineTextField;
import org.apache.log4j.Logger;

import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

// PR 34: real keys typed into editor fields stay away from other campaign input listeners, real wheel over the
// advanced option lines reads the event before it consumes it
public final class KeysChecks {

    private static final Logger log = Global.getLogger(KeysChecks.class);
    private static final String OPENING = "Fixture opening text.";
    private static final int KEY_J = 36;

    private static Spy spy;
    private static String before;

    private KeysChecks() {
    }

    // another mod's listener at the default priority, like the dev shortcut that ate the j
    private static final class Spy implements CampaignInputListener {

        final List<String> seen = new ArrayList<>();
        int ateJ;

        public int getListenerInputPriority() {
            return 0;
        }

        public void processCampaignInputPreCore(List<InputEventAPI> events) {
            for (InputEventAPI e : events) {
                if (e.isConsumed() || !e.isKeyboardEvent()) continue;
                String what = ("key " + e.getEventValue()) + (e.isKeyDownEvent() ? " down" : e.isKeyUpEvent() ? " up" : " other");
                seen.add(what);
                log.info("DE_KEYSPY " + what);
                if (e.isKeyDownEvent() && e.getEventValue() == KEY_J) {
                    e.consume();
                    ateJ++;
                }
            }
        }

        public void processCampaignInputPreFleetControl(List<InputEventAPI> events) {
        }

        public void processCampaignInputPostCore(List<InputEventAPI> events) {
        }

        void reset() {
            seen.clear();
            ateJ = 0;
        }

        boolean sawJ() {
            return seen.contains("key " + KEY_J + " down");
        }
    }

    private static void focusEnd(MultilineTextField f) {
        De.call(f, "focus", MethodType.methodType(void.class));
        De.call(f, "moveTo", MethodType.methodType(void.class, int.class, boolean.class), f.getText().length(), false);
    }

    private static void setText(MultilineTextField f, String s) {
        De.call(f, "replace", MethodType.methodType(void.class, int.class, int.class, String.class, boolean.class), 0, f.getText().length(), s, false);
    }

    private static boolean atOpening() {
        return De.dialog() != null && De.shownText().contains(OPENING) && !De.shownText().contains("Fixture text A.")
                && !De.local().contains("$de_a");
    }

    private static String where(Object component) {
        if (component instanceof MultilineTextField f) return De.where((PositionAPI) De.get(f, "position", PositionAPI.class));
        return De.where(((UIComponentAPI) component).getPosition());
    }

    private static int optionTop() {
        return (Integer) De.get(AdvancedChecks.adv(), "optionTop", int.class);
    }

    // focus the field, then j a j with real key presses: the field takes them, the spy sees none, no option fires
    private static void typeJaj(List<Step> steps, String what, Supplier<MultilineTextField> field) {
        steps.add(c -> {
            MultilineTextField f = field.get();
            c.expect(f != null, what + ": field exists");
            if (f == null) return;
            before = f.getText();
            focusEnd(f);
            // the focus flag is set by the field's advance, one frame before the listener reads it
            c.frames(3);
        });
        steps.add(c -> {
            c.expect(field.get().isFocused(), what + ": field has the focus");
            spy.reset();
            c.key("J");
        });
        steps.add(c -> c.key("A"));
        steps.add(c -> c.key("J"));
        steps.add(c -> c.frames(4));
        steps.add(c -> {
            MultilineTextField f = field.get();
            c.note(what + ": field '" + f.getText() + "', spy saw " + spy.seen);
            // posted keys take shift and ctrl from the real keyboard of whoever sits at the pc (ctrl+j gives a newline), so count them
            if (!f.getText().equals(before + "jaj")) c.note(what + ": typed chars differ, someone held a modifier at the pc");
            c.expect(f.getText().startsWith(before) && f.getText().length() == before.length() + 3, what + ": real j a j land in the field");
            c.eq(spy.seen.size(), 0, what + ": other listener sees no keyboard event while typing");
            c.expect(atOpening(), what + ": no option fired, still at the opening");
            c.expect(De.panel() != null, what + ": editor still open");
        });
    }

    private static void escape(List<Step> steps, String what, Supplier<MultilineTextField> field) {
        steps.add(c -> {
            setText(field.get(), before);
            c.key("ESCAPE");
        });
        steps.add(c -> c.frames(2));
        steps.add(c -> {
            c.expect(!field.get().isFocused(), what + ": escape takes the focus");
            c.expect(De.dialog() != null && De.panel() != null, what + ": escape closes neither dialog nor editor");
        });
    }

    private static void wheelAt(List<Step> steps, String what, Supplier<Object> component, int notches) {
        steps.add(c -> {
            Object o = component.get();
            if (o == null) {
                c.note("wheel over " + what + ": nothing there");
                return;
            }
            String at = where(o);
            c.put("wheelAt", at);
            c.wheel(at, notches);
        });
        steps.add(c -> c.frames(3));
        steps.add(c -> {
            c.note("wheel " + notches + " over " + what + " at " + c.get("wheelAt"));
            c.expect(De.dialog() != null && De.panel() != null, "wheel " + notches + " over " + what + ": dialog and editor still open");
        });
    }

    // wheel up (+) moves the lines up one per notch, clamped to 0 .. lines - 3
    private static void optionWheel(List<Step> steps, int notches) {
        steps.add(c -> {
            String at = where(AdvancedChecks.option(optionTop() + 1, "id"));
            c.put("wheelAt", at);
            c.put("topBefore", optionTop());
            c.wheel(at, notches);
        });
        steps.add(c -> c.frames(3));
        steps.add(c -> {
            int most = Math.max(0, ((List<?>) De.get(AdvancedChecks.adv(), "options", List.class)).size() - 3);
            int from = (Integer) c.get("topBefore");
            int want = Math.max(0, Math.min(most, from - notches));
            c.note("option wheel " + notches + " at " + c.get("wheelAt") + ": optionTop " + from + " -> " + optionTop() + ", most " + most);
            c.eq(optionTop(), want, "option wheel " + notches + " from " + from + " gives optionTop " + want + " of most " + most);
            c.expect(De.dialog() != null && De.panel() != null, "option wheel " + notches + ": dialog and editor still open");
        });
    }

    private static void spyGetsJ(List<Step> steps, String what) {
        steps.add(c -> {
            spy.reset();
            c.key("J");
        });
        steps.add(c -> c.frames(3));
        steps.add(c -> {
            c.note(what + ": spy saw " + spy.seen);
            c.expect(spy.sawJ(), what + ": other listener gets the j again");
        });
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            spy = new Spy();
            Global.getSector().getListenerManager().addListener(spy, true);
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(20);
        });
        spyGetsJ(steps, "dialog open, editor closed");
        steps.add(c -> {
            c.expect(atOpening(), "the spy's j fired nothing in the dialog");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.panel() != null, "editor opens");
            spy.reset();
        });
        spyGetsJ(steps, "editor open, no field focused");

        // check 2 and 3: the Edit field
        steps.add(c -> {
            De.select(De.find(OPENING));
            c.frames(3);
        });
        Supplier<MultilineTextField> edit = TokenChecks::field;
        typeJaj(steps, "Edit field", edit);
        steps.add(c -> c.shot("keys-edit-jaj"));
        steps.add(c -> {
            spy.reset();
            c.key("1");
        });
        steps.add(c -> c.frames(4));
        steps.add(c -> {
            c.eq(edit.get().getText().length(), before.length() + 4, "Edit field: a digit lands in the field");
            c.expect(atOpening(), "Edit field: the digit fires no option hotkey");
            c.eq(spy.seen.size(), 0, "Edit field: other listener sees no digit");
        });
        escape(steps, "Edit field", edit);
        steps.add(c -> {
            before = edit.get().getText();
            spy.reset();
            c.key("J");
        });
        steps.add(c -> c.frames(4));
        steps.add(c -> {
            c.note("after escape: spy saw " + spy.seen);
            c.expect(spy.sawJ(), "after escape: other listener sees the j");
            c.eq(edit.get().getText(), before, "after escape: field unchanged");
            c.expect(atOpening(), "after escape: no option fired");
        });

        // check 4: Advanced view, Conditions field
        steps.add(c -> {
            AdvancedChecks.advanced(true);
            c.frames(3);
        });
        steps.add(c -> {
            c.expect(AdvancedChecks.pick("de_open"), "de_open is listed in the Advanced view");
            c.frames(3);
        });
        Supplier<MultilineTextField> conditions = () -> AdvancedChecks.field("conditions");
        typeJaj(steps, "Advanced Conditions field", conditions);
        steps.add(c -> c.shot("keys-advanced-jaj"));
        escape(steps, "Advanced Conditions field", conditions);

        // check 5: real wheel over the option lines of de_open (7 options, 3 shown, most 4)
        steps.add(c -> {
            AdvancedChecks.pick("de_open");
            AdvancedChecks.showOption(0);
            c.frames(3);
        });
        steps.add(c -> {
            int size = ((List<?>) De.get(AdvancedChecks.adv(), "options", List.class)).size();
            c.note("de_open option lines: " + size + ", optionTop " + optionTop());
            c.expect(size >= 4, "de_open has 4 or more option lines");
            c.eq(optionTop(), 0, "option lines start at the top");
        });
        optionWheel(steps, -2);
        optionWheel(steps, -5);
        steps.add(c -> c.shot("keys-wheel-bottom"));
        optionWheel(steps, -3);
        optionWheel(steps, 1);
        optionWheel(steps, 6);
        optionWheel(steps, 2);
        optionWheel(steps, -1);
        wheelAt(steps, "Advanced Text field", () -> AdvancedChecks.field("text"), -3);
        wheelAt(steps, "Advanced Text field", () -> AdvancedChecks.field("text"), 3);
        wheelAt(steps, "Advanced Script field", () -> AdvancedChecks.field("script"), -3);
        wheelAt(steps, "Advanced row list", () -> (TooltipMakerAPI) De.get(AdvancedChecks.adv(), "list", TooltipMakerAPI.class), -4);
        wheelAt(steps, "Advanced row list", () -> (TooltipMakerAPI) De.get(AdvancedChecks.adv(), "list", TooltipMakerAPI.class), 4);
        wheelAt(steps, "editor root", De::root, -3);
        wheelAt(steps, "dialog text panel", () -> De.dialog().getTextPanel(), -3);
        wheelAt(steps, "dialog text panel", () -> De.dialog().getTextPanel(), 3);
        wheelAt(steps, "dialog option panel", () -> De.dialog().getOptionPanel(), -3);
        steps.add(c -> c.expect(atOpening(), "wheel fired no option"));
        steps.add(c -> {
            AdvancedChecks.advanced(false);
            De.select(De.find(OPENING));
            c.frames(3);
        });
        wheelAt(steps, "Edit field", () -> TokenChecks.field(), -3);
        wheelAt(steps, "editor root in the Edit view", De::root, 3);

        // check 4: Find tab field
        steps.add(c -> {
            Tools.tab(Tools.FIND);
            c.frames(3);
        });
        Supplier<MultilineTextField> find = () -> Tools.field(Tools.toolTab(Tools.FIND), "field");
        typeJaj(steps, "Find field", find);
        steps.add(c -> c.shot("keys-find-jaj"));
        escape(steps, "Find field", find);
        wheelAt(steps, "Find tab", De::root, -3);

        // check 6: close and reopen
        steps.add(c -> {
            De.view(false);
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> c.expect(De.panel() == null, "editor closes"));
        spyGetsJ(steps, "after close");
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.panel() != null, "editor opens again");
            De.view(false);
            De.select(De.find(OPENING));
            c.frames(3);
        });
        typeJaj(steps, "Edit field after reopen", edit);
        steps.add(c -> {
            setText(edit.get(), before);
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> c.expect(De.panel() == null, "editor closes again with the field focused"));
        spyGetsJ(steps, "after closing with a focused field");
        steps.add(c -> {
            Global.getSector().getListenerManager().removeListener(spy);
            InteractionDialogAPI dialog = De.dialog();
            if (dialog != null) dialog.dismiss();
            c.keepDialog(false);
            c.frames(3);
        });
        return steps;
    }
}
