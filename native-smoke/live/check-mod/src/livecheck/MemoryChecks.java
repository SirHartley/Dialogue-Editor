package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.MultilineTextField;
import dialogueeditor.editor.PendingEdits;

import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

// the Memory tab: scopes, filter, table, Set and Unset, and that a change made there survives Back
public final class MemoryChecks {

    private static final int PAD = 20000;

    private MemoryChecks() {
    }

    private static Object tab() {
        return Tools.toolTab(Tools.MEMORY);
    }

    private static void pick(String scope) {
        De.call(tab(), "pick", MethodType.methodType(void.class, String.class), scope);
        Tools.rebuild();
    }

    private static void select(String key) {
        De.call(tab(), "select", MethodType.methodType(void.class, String.class, MemoryAPI.class), key, De.local());
        Tools.rebuild();
    }

    private static MultilineTextField value() {
        return Tools.field(tab(), "value");
    }

    private static void filter(String s) {
        Tools.type(Tools.field(tab(), "filter"), s);
        Tools.rebuild();
    }

    private static String set(String typed) {
        Tools.type(value(), typed);
        String r = De.press("Set");
        Tools.rebuild();
        return r;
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
            Tools.tab(Tools.MEMORY);
            c.frames(3);
        });
        steps.add(c -> {
            String all = Tools.text();
            c.note("memory view: " + all.replace('\n', '|'));
            c.eq(De.get(tab(), "scope", String.class), "local", "Memory opens on local");
            c.expect(all.contains("$de_a") && all.contains("Expires"), "local table lists the key step A wrote");
            c.note("tabs not whole: " + Tools.cutTabs());
            c.expect(Tools.cutTabs().isEmpty(), "600 px: all 5 tab labels read whole");
            c.shot("memory-600");
        });
        steps.add(c -> {
            select("$de_a");
            c.frames(3);
        });
        steps.add(c -> {
            String all = Tools.text();
            c.note("strip for $de_a: " + all.replace('\n', '|'));
            c.expect(all.contains("$local.de_a"), "strip names $local.de_a");
            Object before = De.local().get("$de_a");
            c.note("$de_a before: " + before + " (" + (before == null ? "null" : before.getClass().getSimpleName()) + "), expire " + De.local().getExpire("$de_a"));
            c.eq(set("changed"), null, "Set can be pressed");
            c.eq(De.local().get("$de_a"), "changed", "Set stores the typed text");
            c.note("status: " + De.status());
            c.expect(De.status().startsWith("Set $local.de_a."), "status says what was set");
            c.shot("memory-set");
        });
        steps.add(c -> {
            MemoryAPI local = De.local();
            local.set("$de_bool", true);
            local.set("$de_exp", "x", 5f);
            local.set("$de_num", 3f);
            Tools.rebuild();
            select("$de_bool");
            set("abc");
            c.note("Boolean abc: " + De.status());
            c.eq(De.status(), "A Boolean is true or false.", "a Boolean refuses abc with a status line");
            c.eq(local.get("$de_bool"), Boolean.TRUE, "the refused value is not stored");
            set("false");
            c.eq(local.get("$de_bool"), Boolean.FALSE, "Set keeps the Boolean type");
            select("$de_num");
            set("4.5");
            c.eq(local.get("$de_num"), 4.5f, "Set keeps the Float type");
            select("$de_exp");
            c.note("strip for $de_exp: " + Tools.text().replace('\n', '|'));
            c.expect(Tools.text().contains("expires in 5 days"), "strip shows the expiry");
            set("y");
            c.eq(local.getString("$de_exp"), "y", "Set changes the value");
            c.near(local.getExpire("$de_exp"), 5f, 0.01f, "Set keeps the expiry");
            c.frames(3);
        });
        steps.add(c -> {
            Tools.type(value(), "z");
            Tools.enter(value());
            Tools.rebuild();
            c.eq(De.local().getString("$de_exp"), "z", "enter in the value field sets");
            filter("$de_new");
            String all = Tools.text();
            c.note("filter $de_new: " + all.replace('\n', '|'));
            c.expect(all.contains("not set"), "a full $name that is not set gets a not set row");
            select("$de_new");
            set("hello");
            c.eq(De.local().get("$de_new"), "hello", "Set stores text for a new key");
            filter("");
            select("$de_exp");
            c.eq(De.press("Unset"), null, "Unset can be pressed");
            Tools.rebuild();
            c.expect(!De.local().contains("$de_exp"), "Unset removes the key");
            c.frames(3);
        });
        steps.add(c -> {
            c.note("status before back: " + De.status());
            De.back();
            c.note("status after back: " + De.status());
            c.frames(5);
        });
        steps.add(c -> {
            MemoryAPI local = De.local();
            c.expect(De.shownText().contains("Fixture opening text.") && !De.shownText().contains("Fixture text A."), "back returns to the opening");
            c.eq(local.get("$de_a"), "changed", "a key the step wrote and Set changed keeps the hand value after Back");
            c.eq(local.get("$de_new"), "hello", "a key Set made keeps its value after Back");
            c.expect(!local.contains("$de_exp"), "a key Unset stays unset after Back");
            De.click("Go to A", "de_a");
            c.frames(5);
        });
        steps.add(c -> {
            c.eq(De.local().get("$de_a"), "true", "step A writes the key again");
            Tools.tab(Tools.MEMORY);
            select("$de_a");
            c.eq(De.press("Unset"), null, "Unset on a key the step wrote");
            Tools.rebuild();
            De.back();
            c.note("status after the second back: " + De.status());
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(!De.local().contains("$de_a"), "a key the step wrote and Unset removed stays unset after Back");
            De.click("Go to A", "de_a");
            c.frames(5);
        });
        steps.add(c -> {
            Tools.tab(Tools.MEMORY);
            select("$de_a");
            set("token value");
            De.view(false);
            int text = De.find("Fixture text A");
            if (text >= 0) De.select(text);
            Object tokens = De.get(De.panel(), "tokens", De.editorClass("Tokens"));
            List<?> matches = (List<?>) De.call(tokens, "match", MethodType.methodType(List.class, String.class), "de_a");
            String found = null;
            for (Object m : matches) {
                Object t = De.call(m, "token", MethodType.methodType(De.editorClass("Tokens$Token")));
                if ("$de_a".equals(De.call(t, "name", MethodType.methodType(String.class)))) found = (String) De.call(t, "value", MethodType.methodType(String.class));
            }
            c.eq(found, "token value", "the token list shows the value set in the Memory tab");
        });
        steps.add(c -> {
            Tools.tab(Tools.MEMORY);
            pick("global");
            MemoryAPI global = Global.getSector().getMemoryWithoutUpdate();
            for (int i = 0; i < PAD; i++) global.set("$de_pad_" + i, "value " + i, 30f);
            filter("");
            double empty = Tools.rebuildMs();
            String all = Tools.text();
            c.expect(all.contains("more, filter to see them"), "global with 20k keys shows 100 rows and the rest as a count");
            String typed = "";
            double worst = 0, sum = 0;
            for (char ch : "de_pad_1999".toCharArray()) {
                typed += ch;
                Tools.type(Tools.field(tab(), "filter"), typed);
                double ms = Tools.rebuildMs();
                worst = Math.max(worst, ms);
                sum += ms;
            }
            c.note("memory tab at " + global.getKeys().size() + " global keys: build " + String.format("%.1f", empty) + " ms unfiltered, filter keystroke avg "
                    + String.format("%.1f", sum / 11) + " ms, worst " + String.format("%.1f", worst) + " ms");
            c.expect(worst < 100.0, "a filter keystroke at 20k global keys stays under 100 ms (" + String.format("%.1f", worst) + " ms)");
            c.frames(2);
        });
        steps.add(c -> c.shot("memory-global"));
        steps.add(c -> {
            MemoryAPI global = Global.getSector().getMemoryWithoutUpdate();
            for (int i = 0; i < PAD; i++) global.unset("$de_pad_" + i);
            pick("local");
            filter("");
            c.frames(60);
        });
        steps.add(c -> c.shot("tooltip-memory"));
        steps.add(c -> {
            Tools.tab(Tools.FIND);
            c.frames(10);
        });
        steps.add(c -> c.shot("tooltip-after-tab"));
        steps.add(c -> {
            Tools.tab(Tools.MEMORY);
            c.frames(60);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(10);
        });
        steps.add(c -> c.shot("tooltip-after-ctrl-e"));
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            MemoryAPI global = Global.getSector().getMemoryWithoutUpdate();
            for (int i = 0; i < PAD; i++) global.unset("$de_pad_" + i);
            PositionAPIHolder.narrow();
            Tools.tab(Tools.MEMORY);
            pick("local");
            c.frames(3);
        });
        steps.add(c -> {
            c.note("360 px tabs not whole: " + Tools.cutTabs());
            c.expect(Tools.cutTabs().isEmpty(), "360 px: all 5 tab labels read whole");
            c.shot("memory-360");
        });
        steps.add(c -> {
            Tools.tab(Tools.MEMORY);
            c.frames(60);
        });
        steps.add(c -> {
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(20);
        });
        steps.add(c -> {
            c.expect(De.dialog() == null, "the dialog is closed with the editor on the Memory tab");
            c.shot("tooltip-after-dialog");
        });
        return steps;
    }
}
