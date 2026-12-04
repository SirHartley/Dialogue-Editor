package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;

import java.util.ArrayList;
import java.util.List;

// time per option click, which snapshots every memory of the conversation including global, before and after a late save's worth of global keys
public final class PerfChecks {

    private static final int CLICKS = 40;
    private static final int PAD = 20000;

    private PerfChecks() {
    }

    // de_a then de_reinit, which lands on the opening again
    private static double clickMs() {
        long start = System.nanoTime();
        for (int i = 0; i < CLICKS / 2; i++) {
            De.click("Go to A", "de_a");
            De.click("Reinit", "de_reinit");
        }
        return (System.nanoTime() - start) / 1e6 / CLICKS;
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
            MemoryAPI global = Global.getSector().getMemoryWithoutUpdate();
            int keys = global.getKeys().size();
            clickMs();
            double base = clickMs();
            c.note("per click with " + keys + " global keys: " + String.format("%.2f", base) + " ms");
            for (int i = 0; i < PAD; i++) global.set("$de_pad_" + i, "value " + i, 30f);
            clickMs();
            double padded = clickMs();
            c.note("per click with " + global.getKeys().size() + " global keys: " + String.format("%.2f", padded) + " ms");
            // vanilla token replacement grows with global keys too (about 130 ms here at 20k), so this only catches a per click copy of memory
            c.expect(padded < 400.0, "a click with " + PAD + " extra global keys stays under 400 ms (" + String.format("%.2f", padded) + " ms)");
            for (int i = 0; i < PAD; i++) global.unset("$de_pad_" + i);
            De.click("Go to A", "de_a");
            dialogueeditor.editor.EditorPanel.toggle(De.dialog());
            long start = System.nanoTime();
            for (int i = 0; i < 10; i++) De.call(De.panel(), "reload", java.lang.invoke.MethodType.methodType(void.class));
            double reload = (System.nanoTime() - start) / 1e6 / 10;
            c.note("editor reload after a click (reads every enabled mod's rules files): " + String.format("%.2f", reload) + " ms, " + De.rows().size() + " rows");
            c.expect(reload < 50.0, "editor reload after a click stays under 50 ms (" + String.format("%.2f", reload) + " ms)");
            dialogueeditor.editor.EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(5);
        });
        return steps;
    }
}
