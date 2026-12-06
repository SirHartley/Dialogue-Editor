package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import dialogueeditor.rules.RowEdits;

import java.util.ArrayList;
import java.util.List;

// a variant of a text cell other than the one on screen, listed under its text entry; the last one adds a variant
final class VariantEntry extends Entry {

    static final String ADD = "Add variant";

    private final TextEntry shown;
    private final int index;
    private final int count;
    private final String raw;

    private VariantEntry(TextEntry shown, int index, int count, String raw) {
        super(shown.ruleId, shown.source);
        this.shown = shown;
        this.index = index;
        this.count = count;
        this.raw = raw;
    }

    // the variants of the file's cell without the shown one, then the add row when the row can be edited; none when the row is not in a file
    static List<VariantEntry> of(TextEntry shown) {
        List<VariantEntry> entries = new ArrayList<>();
        if (shown.source == null) return entries;
        List<RowEdits.Piece> variants = RowEdits.variants(shown.source.cell("text"));
        RuleAPI rule = shown.rule();
        int skip = rule != null && rule.getText().size() == variants.size() ? shown.variant() : -1;
        for (int i = 0; i < variants.size(); i++) {
            if (i != skip) entries.add(new VariantEntry(shown, i, variants.size(), variants.get(i).text()));
        }
        if (shown.readOnly() == null) entries.add(new VariantEntry(shown, variants.size(), variants.size(), ""));
        return entries;
    }

    TextEntry shown() {
        return shown;
    }

    int index() {
        return index;
    }

    boolean adds() {
        return index == count;
    }

    @Override
    RuleAPI rule() {
        return shown.rule();
    }

    @Override
    String kind() {
        return adds() ? "" : String.valueOf(index + 1);
    }

    @Override
    String preview() {
        return adds() ? ADD : raw;
    }

    @Override
    String text() {
        return raw;
    }

    @Override
    String apply(String text, InteractionDialogAPI dialog) {
        String value = trimEnd(text);
        if (("\n" + value + "\n").contains(RowEdits.VARIANT_SEPARATOR)) throw error("A line with only OR splits the text, edit one variant at a time");
        if (adds() && value.isEmpty()) throw error("Type the text of the new variant first");
        String number = "text variant " + (index + 1);
        RuleAPI rule = shown.rule();
        List<String> live = rule == null || rule.getText().size() != count ? null : rule.getText();
        if (adds()) stage(source, "text", cell -> RowEdits.addVariant(cell, count, value), number + " added", true, live != null && live());
        else stage(source, "text", cell -> RowEdits.replaceVariant(cell, index, raw, value), value.isEmpty() ? number + " removed" : number, true, live != null && live());

        if (live == null) return "The running game gets the text with Save";
        if (adds()) live.add(value);
        else if (value.isEmpty()) live.remove(index);
        else live.set(index, value);
        return null;
    }
}
