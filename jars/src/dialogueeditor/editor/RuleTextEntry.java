package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RuleFiles;

import java.util.ArrayList;
import java.util.List;

// a text variant of a row that is not on screen, opened from the Tools view
final class RuleTextEntry extends Entry {

    private final RuleAPI rule;
    private final int index;
    private final int count;
    private String raw;

    private RuleTextEntry(String ruleId, RuleAPI rule, RuleFiles.Source source, int index, int count, String raw) {
        super(ruleId, source);
        this.rule = rule;
        this.index = index;
        this.count = count;
        this.raw = raw;
    }

    // one entry per variant of the row's text cell, none for a row without text; rule is null for a row no rule in memory came from
    static List<Entry> of(RuleAPI rule, RuleFiles.Source source) {
        List<Entry> entries = new ArrayList<>();
        if (source.cell("text").trim().isEmpty()) return entries;
        List<RowEdits.Piece> variants = RowEdits.variants(source.cell("text"));
        for (int i = 0; i < variants.size(); i++) {
            entries.add(new RuleTextEntry(source.rowId(), rule, source, i, variants.size(), variants.get(i).text()));
        }
        return entries;
    }

    @Override
    RuleAPI rule() {
        return rule;
    }

    @Override
    String kind() {
        return count > 1 ? "Text " + (index + 1) + "/" + count : "Text";
    }

    @Override
    String preview() {
        return raw;
    }

    @Override
    String text() {
        return raw;
    }

    @Override
    String apply(String text, InteractionDialogAPI dialog) {
        String value = trimEnd(text);
        if (("\n" + value + "\n").contains(RowEdits.VARIANT_SEPARATOR)) throw error("A line with only OR splits the text, edit one variant at a time");
        if (value.isEmpty() && count > 1) throw error("An empty text removes the variant, do that in the file");
        String old = raw;
        List<String> live = rule == null || rule.getText().size() != count ? null : rule.getText();
        stage(source, "text", cell -> RowEdits.replaceVariant(cell, index, old, value), count > 1 ? "text variant " + (index + 1) : "text", true, live != null && live());
        raw = value;
        if (live == null) return "The running game gets the text with Save";
        live.set(index, value);
        return null;
    }
}
