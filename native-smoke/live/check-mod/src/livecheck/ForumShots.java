package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.MultilineTextField;
import dialogueeditor.editor.PendingEdits;

import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

// screenshots for the forum thread on a vanilla market dialog; changes nothing on disk
public final class ForumShots {

    private ForumShots() {
    }

    private static int firstText() {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Text |") && De.state(i).startsWith("Vanilla")) return i;
        }
        return -1;
    }

    private static void ctrlH(int at) {
        MultilineTextField f = TokenChecks.field();
        De.call(f, "focus", MethodType.methodType(void.class));
        De.call(f, "moveTo", MethodType.methodType(void.class, int.class, boolean.class), at, false);
        List<com.fs.starfarer.api.input.InputEventAPI> events = new ArrayList<>();
        events.add(FakeEvent.key(35, 'h', true));
        f.processInput(events);
        Tools.rebuild();
    }

    private static int wordAt(String text) {
        int best = -1;
        String[] words = text.split("[^A-Za-z]+");
        for (String w : words) if (w.length() >= 6 && Character.isUpperCase(w.charAt(0))) return text.indexOf(w) + 1;
        for (String w : words) if (w.length() >= 6) return text.indexOf(w) + 1;
        return best;
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            c.keepDialog(true);
            MarketAPI m = WarningChecks.market();
            c.note("forum market: " + (m == null ? null : m.getName()) + ", screen " + Global.getSettings().getScreenWidth() + "x" + Global.getSettings().getScreenHeight() + ", scale " + Global.getSettings().getScreenScaleMult());
            c.expect(m != null && Global.getSector().getCampaignUI().showInteractionDialog(m.getPrimaryEntity()), "market dialog opens");
            c.frames(20);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            AdvancedChecks.advanced(false);
            c.frames(5);
        });
        steps.add(c -> {
            int t = firstText();
            c.note("forum text entry: " + (t >= 0 ? De.rows().get(t) : "none"));
            if (t >= 0) De.select(t);
            Tools.rebuild();
            c.frames(5);
        });
        steps.add(c -> c.shot("forum-edit"));
        steps.add(c -> {
            String text = TokenChecks.field().getText();
            int at = wordAt(text);
            if (at > 0) ctrlH(at);
            c.note("forum highlight at " + at + ": status '" + De.status() + "'");
            c.frames(5);
        });
        steps.add(c -> c.shot("forum-highlights"));
        steps.add(c -> {
            int t = firstText();
            if (t >= 0) De.select(t);
            AdvancedChecks.advanced(true);
            c.frames(5);
        });
        steps.add(c -> c.shot("forum-advanced"));
        steps.add(c -> {
            AdvancedChecks.advanced(false);
            Tools.tab(0);
            c.frames(5);
        });
        steps.add(c -> c.shot("forum-trace"));
        steps.add(c -> {
            Tools.tab(1);
            c.frames(5);
        });
        steps.add(c -> c.shot("forum-memory"));
        steps.add(c -> {
            Tools.tab(Tools.FIND);
            c.frames(3);
        });
        steps.add(c -> {
            Object tab = Tools.toolTab(Tools.FIND);
            Tools.type(Tools.field(tab, "field"), "Ludd");
            c.frames(40);
        });
        steps.add(c -> {
            Tools.rebuild();
            c.frames(5);
        });
        steps.add(c -> c.shot("forum-find"));
        steps.add(c -> {
            De.view(false);
            int t = firstText();
            if (t >= 0) De.select(t);
            MultilineTextField f = TokenChecks.field();
            String text = f.getText();
            Tools.type(f, text + " $");
            De.call(f, "focus", MethodType.methodType(void.class));
            List<com.fs.starfarer.api.input.InputEventAPI> events = new ArrayList<>();
            events.add(FakeEvent.key(57, ' ', true));
            f.processInput(events);
            c.frames(5);
        });
        steps.add(c -> c.shot("forum-tokens"));
        steps.add(c -> {
            PendingEdits.clear();
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(10);
        });
        return steps;
    }
}
