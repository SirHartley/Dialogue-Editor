package dialogueeditor.editor;

import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.util.Misc;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.tracking.DialogueTracker;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// searches the cells of every loaded row for the typed text; Open shows a hit in the Edit view, also when it is not on screen
final class FindTab extends ToolTab {

    private static final int LIMIT = 100;
    private static final int MIN_CHARS = 2;
    // typing pauses this long before the files are read
    private static final float PAUSE = 0.3f;
    private static final float CARD_H = 46f;
    private static final float COUNT_W = 142f;
    private static final int LEAD = 20;

    private final List<MultilineTextField> focus = new ArrayList<>();
    private final MultilineTextField field = new MultilineTextField("", focus);
    private final List<RuleFiles.Found> hits = new ArrayList<>();
    private String searched = "";
    private boolean more;
    private int selected = -1;
    private float wait = -1f;

    FindTab(EditorPanel editor) {
        super(editor);
        field.oneLine(this::search);
        field.hint("Search the rules files");
        field.onEdit(() -> wait = PAUSE);
    }

    @Override
    void advance(float amount) {
        if (wait < 0f) return;
        wait -= amount;
        if (wait < 0f) search();
    }

    // rows that changed since the search show their old cells until the next one
    @Override
    void stepChanged() {
        if (!searched.isEmpty()) search();
    }

    @Override
    void build(CustomPanelAPI p, float x, float y, float w, float bottom) {
        float countW = Math.min(COUNT_W, (float) Math.floor(w * 0.4f));
        p.addComponent(p.createCustomPanel(w - countW - EditorPanel.PAD, FIELD_H, field)).inTL(x, y);
        Ui.text(p, x + w - countW, y, countW, FIELD_H, count(), Ui.INS15, Ui.gray(), Alignment.RMID);
        y += FIELD_H + 6f;

        RuleFiles.Found picked = selected >= 0 && selected < hits.size() ? hits.get(selected) : null;
        float rowW = w - 10f;
        float h = listHeight(bottom - y - (picked == null ? 0f : EditorPanel.ENTRY_H + EditorPanel.GAP), CARD_H);
        CustomPanelAPI holder = Ui.painted(p, x, y, w, h, null);
        list(holder, w, h);
        for (int i = 0; i < hits.size(); i++) {
            RuleFiles.Found hit = hits.get(i);
            int index = i;
            CustomPanelAPI row = row(holder, rowW, CARD_H, i == selected, () -> {
                selected = index;
                editor.redraw();
            });
            match(row, EditorPanel.PAD, 3f, rowW - 2f * EditorPanel.PAD, hit);
            Ui.text(row, EditorPanel.PAD, 23f, rowW - 2f * EditorPanel.PAD, EditorPanel.LINE_H, where(hit), Ui.INS15, Ui.gray(), Alignment.LMID);
            add(row);
        }
        if (hits.isEmpty()) add(note(holder, rowW, searched.length() < MIN_CHARS ? "Type two or more letters" : "No loaded row holds this text"));
        else if (more) add(note(holder, rowW, "More rows hold this text, type more to narrow it"));
        show(holder);
        if (picked == null) return;

        CustomPanelAPI strip = Ui.strip(p, x, bottom - EditorPanel.ENTRY_H, w, EditorPanel.ENTRY_H);
        Ui.line(strip, EditorPanel.PAD, 6f, w - 3f * EditorPanel.PAD - EditorPanel.SMALL_W, EditorPanel.LINE_H, picked.source().rowId(), Ui.text());
        Ui.line(strip, EditorPanel.PAD, 30f, w - 2f * EditorPanel.PAD, EditorPanel.LINE_H, Entry.where(picked.source()), Ui.gray());
        Ui.button(strip, w - EditorPanel.PAD - EditorPanel.SMALL_W, 4f, EditorPanel.SMALL_W, "Open", Ui.base(), Ui.dark(),
                () -> editor.open(DialogueTracker.rule(picked.source().rowId()), picked.source()));
    }

    // the line that holds the text, cut in front when the text sits far in, with the text in the highlight colour
    private void match(CustomPanelAPI row, float x, float y, float w, RuleFiles.Found hit) {
        int cut = hit.at() > 2 * LEAD ? hit.at() - LEAD : 0;
        String line = (cut > 0 ? "..." : "") + hit.line().substring(cut);
        int from = hit.at() - cut + (cut > 0 ? 3 : 0);
        LabelAPI label = Ui.text(row, x, y, w, EditorPanel.LINE_H, line, Ui.INS15, Ui.text(), Alignment.LMID);
        int shown = label.getText().endsWith("...") && !line.endsWith("...") ? label.getText().length() - 3 : label.getText().length();
        int to = Math.min(shown, from + searched.length());
        if (from >= to) return;
        label.setHighlightColor(Misc.getHighlightColor());
        // by index, last one included: setHighlight(String) only marks whole words
        label.setHighlight(from, to - 1);
    }

    private static String where(RuleFiles.Found hit) {
        String cell = hit.column().equals("text") ? "" : hit.column() + Entry.SEP;
        return hit.source().rowId() + Entry.SEP + cell + Entry.where(hit.source());
    }

    private String count() {
        if (hits.isEmpty()) return "";
        Set<RuleFiles.RuleFile> files = new HashSet<>();
        for (RuleFiles.Found hit : hits) files.add(hit.source().file());
        return hits.size() + (more ? "+" : "") + (hits.size() == 1 ? " row in " : " rows in ") + files.size() + (files.size() == 1 ? " file" : " files");
    }

    private void search() {
        wait = -1f;
        searched = field.getText().trim();
        hits.clear();
        more = false;
        selected = -1;
        toTop();
        editor.redraw();
        if (searched.length() < MIN_CHARS) return;
        try {
            // twice the rows shown: a candidate can hold the text in a cell that is not searched
            RuleFiles.Candidates candidates = RuleFiles.candidates(searched, 2 * LIMIT);
            List<RuleFiles.Wanted> wanted = new ArrayList<>();
            for (String id : candidates.ids()) wanted.add(new RuleFiles.Wanted(id, null, null));
            RuleFiles.Lookup lookup = RuleFiles.find(wanted);
            EditorPanel.pending(lookup);
            for (String id : candidates.ids()) {
                RuleFiles.Source source = lookup.source(id, null);
                RuleFiles.Found hit = source == null ? null : RuleFiles.held(source, searched);
                if (hit == null) continue;
                if (hits.size() == LIMIT) {
                    more = true;
                    break;
                }
                hits.add(hit);
            }
            more |= candidates.more();
        } catch (RuntimeException ex) {
            editor.failed("the search", ex);
        }
    }
}
