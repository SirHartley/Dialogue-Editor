package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.ui.ScrollPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.PendingEdits;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

// lists keep their scroll offset over rebuilds and never scroll past their content, at 600 and 360 px; unfold and Find Open scroll to the row
public final class ScrollChecks {

    private static final String[] LISTS = {"entry", "trace", "mods", "memory", "find", "trigger"};
    private static final float PITCH = 26f;
    private static final int PAD = 20000;

    private static float target;
    private static boolean skip;

    private ScrollChecks() {
    }

    private static TooltipMakerAPI element(String list) {
        switch (list) {
            case "entry":
                return (TooltipMakerAPI) De.get(De.panel(), "listElement", TooltipMakerAPI.class);
            case "trace":
                return (TooltipMakerAPI) De.get(De.panel(), "traceElement", TooltipMakerAPI.class);
            case "mods":
                return (TooltipMakerAPI) De.get(De.panel(), "modsElement", TooltipMakerAPI.class);
            default:
                return toolList(tab(list));
        }
    }

    private static int tab(String list) {
        switch (list) {
            case "trace":
                return Tools.TRACE;
            case "mods":
                return Tools.MODS;
            case "memory":
                return Tools.MEMORY;
            case "find":
                return Tools.FIND;
            default:
                return Tools.TRIGGER;
        }
    }

    private static TooltipMakerAPI toolList(int i) {
        try {
            Class<?> owner = De.editorClass("ToolTab");
            return (TooltipMakerAPI) MethodHandles.privateLookupIn(owner, MethodHandles.lookup()).findGetter(owner, "list", TooltipMakerAPI.class).invoke(Tools.toolTab(i));
        } catch (Throwable t) {
            throw new IllegalStateException("can't read ToolTab.list", t);
        }
    }

    private static void show(String list) {
        switch (list) {
            case "entry":
                De.view(false);
                Tools.rebuild();
                break;
            case "memory":
                Tools.tab(Tools.MEMORY);
                De.call(Tools.toolTab(Tools.MEMORY), "pick", MethodType.methodType(void.class, String.class), "global");
                Tools.rebuild();
                break;
            case "find":
                Tools.tab(Tools.FIND);
                Tools.type(Tools.field(Tools.toolTab(Tools.FIND), "field"), "the");
                Tools.enter(Tools.field(Tools.toolTab(Tools.FIND), "field"));
                Tools.rebuild();
                break;
            default:
                Tools.tab(tab(list));
        }
    }

    // a select where the list has one, else a plain rebuild
    private static String poke(String list) {
        int row = (int) (target / PITCH) + 1;
        if (list.equals("entry")) {
            De.select(row);
            return "select row " + row;
        }
        if (list.equals("find")) {
            De.set(Tools.toolTab(Tools.FIND), "selected", int.class, 1);
            Tools.rebuild();
            return "select hit 1";
        }
        Tools.rebuild();
        return "rebuild";
    }

    private static float window(TooltipMakerAPI e) {
        return e.getExternalScroller().getPosition().getHeight();
    }

    private static float content(TooltipMakerAPI e) {
        return Math.max(e.getHeightSoFar(), e.getPosition().getHeight());
    }

    private static String size(TooltipMakerAPI e) {
        return "content " + e.getHeightSoFar() + " (element " + e.getPosition().getHeight() + "), window " + window(e) + ", offset " + e.getExternalScroller().getYOffset();
    }

    private static void probe(List<Step> steps, String list, String width) {
        steps.add(c -> {
            show(list);
            TooltipMakerAPI e = element(list);
            skip = e == null || e.getExternalScroller() == null;
            if (skip) {
                c.note(list + " at " + width + ": no scroll list shown");
                return;
            }
            float max = content(e) - window(e);
            skip = max < PITCH;
            if (skip) {
                c.note(list + " at " + width + ": not longer than its window, " + size(e));
                return;
            }
            target = Math.min(max, Math.max(PITCH, (float) Math.floor(max / 2f / PITCH) * PITCH));
            e.getExternalScroller().setYOffset(target);
            c.note(list + " at " + width + ": " + size(e) + ", then " + poke(list));
            c.frames(5);
        });
        steps.add(c -> {
            if (skip) return;
            TooltipMakerAPI e = element(list);
            float got = e.getExternalScroller().getYOffset();
            c.expect(Math.abs(got - target) < 1f, list + " at " + width + ": the offset is kept after a rebuild (want " + target + ", got " + got + ")");
            e.getExternalScroller().setYOffset(content(e) + 1000f);
            Tools.rebuild();
            c.frames(3);
        });
        steps.add(c -> {
            if (skip) return;
            TooltipMakerAPI e = element(list);
            float max = content(e) - window(e);
            float got = e.getExternalScroller().getYOffset();
            c.note(list + " at " + width + " past the end: " + size(e));
            c.expect(got <= max + 0.5f && got >= max - 0.5f, list + " at " + width + ": the offset stops at content minus window (max " + max + ", got " + got + ")");
        });
    }

    private static void unfold(List<Step> steps, String width) {
        steps.add(c -> {
            De.view(false);
            Tools.rebuild();
            int t = VariantChecks.textRow();
            c.expect(t >= 0, "the variant text row is listed at " + width);
            if (t >= 0 && VariantChecks.variantRows().isEmpty()) VariantChecks.fold(t);
            c.frames(5);
        });
        steps.add(c -> {
            TooltipMakerAPI e = element("entry");
            int t = VariantChecks.textRow();
            int add = VariantChecks.addRow();
            ScrollPanelAPI s = e.getExternalScroller();
            float max = content(e) - window(e);
            float want = Math.min(Math.max(0f, max), t * PITCH);
            float got = s.getYOffset();
            c.note("unfold at " + width + ": text row " + t + ", add row " + add + ", " + size(e));
            c.expect(Math.abs(got - want) < 1f, "unfold at " + width + ": the scroller sits at the text row or the list's end (want " + want + ", got " + got + ")");
            boolean addVisible = add >= 0 && add * PITCH >= got - 1f && add * PITCH + PITCH - 4f <= got + window(e) + 1f;
            if (width.equals("600 px")) c.expect(addVisible, "unfold at 600 px: Add variant is visible");
            else c.note("unfold at " + width + ": Add variant visible " + addVisible);
            c.shot("scroll-unfold-" + width.replace(" ", ""));
        });
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            c.keepDialog(true);
            MemoryAPI global = Global.getSector().getMemoryWithoutUpdate();
            for (int i = 0; i < PAD; i++) global.set("$de_pad_" + i, "value " + i, 30f);
            c.expect(Global.getSector().getCampaignUI().showInteractionDialog(WarningChecks.market().getPrimaryEntity()), "market dialog opens");
            c.frames(20);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        for (String list : LISTS) probe(steps, list, "600 px");
        steps.add(c -> {
            Tools.tab(Tools.FIND);
            Tools.type(Tools.field(Tools.toolTab(Tools.FIND), "field"), "Fixture text B");
            Tools.enter(Tools.field(Tools.toolTab(Tools.FIND), "field"));
            Tools.rebuild();
            List<?> hits = (List<?>) De.get(Tools.toolTab(Tools.FIND), "hits", List.class);
            int at = -1;
            for (int i = 0; i < hits.size() && at < 0; i++) {
                if (((dialogueeditor.rules.RuleFiles.Found) hits.get(i)).source().rowId().equals("de_b")) at = i;
            }
            c.expect(at >= 0, "de_b is found from the market");
            De.set(Tools.toolTab(Tools.FIND), "selected", int.class, at);
            Tools.rebuild();
            c.eq(De.press("Open"), null, "Open on a row not on screen");
            c.frames(5);
        });
        steps.add(c -> {
            int selected = (Integer) De.get(De.panel(), "selected", int.class);
            TooltipMakerAPI e = element("entry");
            float max = content(e) - window(e);
            float want = Math.min(Math.max(0f, max), selected * PITCH);
            float got = e.getExternalScroller().getYOffset();
            c.note("find open: selected " + selected + " of " + De.rows().size() + " (" + (selected >= 0 ? De.ruleId(selected) : null) + "), " + size(e));
            c.expect(Math.abs(got - want) < 1f, "Find Open scrolls the entry list to the added entry (want " + want + ", got " + got + ")");
            c.expect(selected * PITCH >= got - 1f && selected * PITCH + PITCH - 4f <= got + window(e) + 1f, "the opened entry is in the window");
            c.shot("scroll-find-open");
        });
        steps.add(c -> {
            PositionAPIHolder.narrow();
            Tools.rebuild();
            c.frames(3);
        });
        for (String list : LISTS) probe(steps, list, "360 px");
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            if (De.dialog() != null) De.dialog().dismiss();
            MemoryAPI global = Global.getSector().getMemoryWithoutUpdate();
            for (int i = 0; i < PAD; i++) global.unset("$de_pad_" + i);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            De.click("Variants", "de_var");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        unfold(steps, "600 px");
        steps.add(c -> {
            int t = VariantChecks.textRow();
            if (t >= 0 && !VariantChecks.variantRows().isEmpty()) VariantChecks.fold(t);
            PositionAPIHolder.narrow();
            Tools.rebuild();
            c.frames(3);
        });
        unfold(steps, "360 px");
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(10);
        });
        return steps;
    }
}
