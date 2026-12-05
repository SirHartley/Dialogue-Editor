package livecheck;

import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.rules.RuleFiles;

import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

// the Find tab: results after the pause or on Enter, the cell a hit sits in, the 100 cap on vanilla, Open
public final class FindChecks {

    private FindChecks() {
    }

    private static Object tab() {
        return Tools.toolTab(Tools.FIND);
    }

    private static List<?> hits() {
        return (List<?>) De.get(tab(), "hits", List.class);
    }

    private static List<String> found() {
        List<String> out = new ArrayList<>();
        for (Object h : hits()) {
            RuleFiles.Found f = (RuleFiles.Found) h;
            out.add(f.source().rowId() + "/" + f.column());
        }
        return out;
    }

    private static RuleFiles.Found hit(String id) {
        for (Object h : hits()) {
            if (((RuleFiles.Found) h).source().rowId().equals(id)) return (RuleFiles.Found) h;
        }
        return null;
    }

    private static int index(String id) {
        for (int i = 0; i < hits().size(); i++) {
            if (((RuleFiles.Found) hits().get(i)).source().rowId().equals(id)) return i;
        }
        return -1;
    }

    private static void search(String s) {
        Tools.type(Tools.field(tab(), "field"), s);
        Tools.enter(Tools.field(tab(), "field"));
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
            De.click("Go to A", "de_a");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            Tools.tab(Tools.FIND);
            c.frames(3);
        });
        steps.add(c -> {
            Tools.type(Tools.field(tab(), "field"), "Fixture text");
            c.eq(hits().size(), 0, "no search before the pause");
            c.frames(40);
        });
        steps.add(c -> {
            c.note("after the pause: " + found());
            c.expect(hit("de_b") != null, "results come after the pause");
            String all = Tools.text();
            c.note("find view: " + all.replace('\n', '|'));
            c.expect(all.contains("rows in"), "a count of rows and files shows");
            c.expect(all.contains("de_b \u00b7 ZZ Live Checks \u00b7 rules.csv \u00b7 line "), "the card names id, mod, file and line");
            c.shot("find-600");
        });
        steps.add(c -> {
            search("Fixture reinit");
            c.note("enter: " + found());
            c.expect(hit("de_reinit") != null, "enter searches at once");
            search("$de_c1 = true");
            c.note("script hit: " + found());
            c.eq(hit("de_c1") == null ? null : hit("de_c1").column(), "script", "a hit in the script names the cell");
            c.expect(Tools.text().contains("de_c1 · script · "), "the card shows the script cell");
            search("de_fixture score");
            c.eq(hit("de_comm_open") == null ? null : hit("de_comm_open").column(), "conditions", "a hit in the conditions names the cell");
            search("x");
            c.eq(hits().size(), 0, "one letter does not search");
        });
        steps.add(c -> {
            Tools.type(Tools.field(tab(), "field"), "the");
            long start = System.nanoTime();
            De.call(tab(), "search", MethodType.methodType(void.class));
            double ms = (System.nanoTime() - start) / 1e6;
            Tools.rebuild();
            String all = Tools.text();
            c.note("search 'the': " + hits().size() + " hits, more " + De.get(tab(), "more", boolean.class) + ", " + String.format("%.1f", ms) + " ms");
            c.eq(hits().size(), 100, "a common word stops at 100 rows");
            c.expect(all.contains("100+ rows in"), "the count says 100+");
            c.expect(ms < 2000.0, "a search for a common word stays under 2000 ms (" + String.format("%.1f", ms) + " ms)");
            Tools.type(Tools.field(tab(), "field"), "you");
            start = System.nanoTime();
            De.call(tab(), "search", MethodType.methodType(void.class));
            c.note("search 'you': " + hits().size() + " hits, " + String.format("%.1f", (System.nanoTime() - start) / 1e6) + " ms");
            c.frames(2);
        });
        steps.add(c -> c.shot("find-common"));
        steps.add(c -> {
            search("ou");
            c.note("search 'ou': " + hits().size() + " hits");
            c.frames(2);
        });
        steps.add(c -> c.shot("find-ou"));
        steps.add(c -> {
            search("Fixture text B");
            int i = index("de_b");
            c.expect(i >= 0, "de_b is found");
            De.set(tab(), "selected", int.class, i);
            Tools.rebuild();
            c.eq(De.press("Open"), null, "Open can be pressed on a row not on screen");
            int selected = (Integer) De.get(De.panel(), "selected", int.class);
            c.note("opened: " + (selected >= 0 ? De.rows().get(selected) + " / " + De.state(selected) : "none"));
            c.eq(De.get(De.panel(), "tools", boolean.class), false, "Open switches to Edit");
            c.eq(selected >= 0 ? De.ruleId(selected) : null, "de_b", "Open adds and selects an entry for de_b");
            if (selected >= 0 && "de_b".equals(De.ruleId(selected)) && De.rows().get(selected).startsWith("Text")) {
                De.applyText("Fixture text B smoke.");
                c.note("apply: " + De.status());
                c.eq(PendingEdits.size(), 1, "apply on the opened entry stages one edit");
                De.resetText("de_b", "Fixture text B.");
            }
            PendingEdits.clear();
            c.shot("find-open");
        });
        steps.add(c -> {
            int before = De.rows().size();
            int onScreen = De.find("Fixture text A");
            Tools.tab(Tools.FIND);
            search("Fixture text A");
            int i = index("de_a");
            De.set(tab(), "selected", int.class, i);
            Tools.rebuild();
            c.eq(De.press("Open"), null, "Open can be pressed on a row on screen");
            int selected = (Integer) De.get(De.panel(), "selected", int.class);
            c.eq(selected, onScreen, "Open selects the entry already on screen");
            c.eq(De.rows().size(), before, "no entry is added for a row on screen");
        });
        steps.add(c -> {
            PositionAPIHolder.narrow();
            Tools.tab(Tools.FIND);
            search("Fixture text");
            De.set(tab(), "selected", int.class, 0);
            Tools.rebuild();
            c.frames(3);
        });
        steps.add(c -> {
            c.note("360 px find: " + Tools.text().replace('\n', '|'));
            c.shot("find-360");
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
