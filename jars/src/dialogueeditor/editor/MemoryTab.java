package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import dialogueeditor.tracking.ConversationHistory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// the keys of one memory of the dialog's memory map, with value and expiry; the strip sets or unsets the selected key
final class MemoryTab extends ToolTab {

    private static final String[] ORDER = {MemKeys.LOCAL, MemKeys.ENTITY, MemKeys.MARKET, MemKeys.FACTION, MemKeys.GLOBAL, MemKeys.PLAYER};
    // global memory holds thousands of keys in a long game
    private static final int SHOWN = 100;
    private static final float TOGGLE_H = 22f;
    private static final float MIN_FILTER_W = 120f;
    private static final float EXPIRES_W = 70f;

    private final List<MultilineTextField> focus = new ArrayList<>();
    private final MultilineTextField filter = new MultilineTextField("", focus);
    private MultilineTextField value;
    private String scope = MemKeys.LOCAL;
    private String key;

    MemoryTab(EditorPanel editor) {
        super(editor);
        filter.oneLine(null);
        filter.hint("Filter keys");
        filter.onEdit(() -> {
            toTop();
            editor.redraw();
        });
    }

    @Override
    void build(CustomPanelAPI p, float x, float y, float w, float bottom) {
        Map<String, MemoryAPI> map = LiveRules.memory(editor.dialog());
        if (map == null || map.isEmpty()) {
            Ui.line(p, x, y, w, EditorPanel.LINE_H, "This dialog has no rules memory", Ui.gray());
            return;
        }
        List<String> scopes = scopes(map);
        if (!scopes.contains(scope)) pick(scopes.get(0));
        MemoryAPI memory = map.get(scope);

        // scope toggles flow into rows, the filter takes the rest of the last row when enough is left
        float tx = x;
        for (String name : scopes) {
            float tw = Ui.buttonWidth(name);
            if (tx > x && tx + tw > x + w) {
                tx = x;
                y += FIELD_H + 4f;
            }
            Ui.toggle(p, tx, y + (float) Math.floor((FIELD_H - TOGGLE_H) / 2f), tw, TOGGLE_H, name, name.equals(scope), () -> {
                pick(name);
                editor.redraw();
            });
            tx += tw + 4f;
        }
        float filterX = tx + 4f;
        if (x + w - filterX < MIN_FILTER_W) {
            filterX = x;
            y += FIELD_H + 4f;
        }
        CustomPanelAPI filterBox = p.createCustomPanel(x + w - filterX, FIELD_H, filter);
        p.addComponent(filterBox).inTL(filterX, y);
        Ui.tooltip(p, filterBox, 320f, TooltipMakerAPI.TooltipLocation.BELOW,
                "Shows the keys that hold the typed text.", "A full $name that is not set gets a row of its own, to set it.");
        y += FIELD_H + 6f;

        float rowW = w - 10f;
        float expiresX = rowW - EditorPanel.PAD - EXPIRES_W;
        float keyW = (float) Math.floor((expiresX - 3f * EditorPanel.PAD) * 0.5f);
        float valueX = EditorPanel.PAD + keyW + EditorPanel.PAD;
        float valueW = expiresX - EditorPanel.PAD - valueX;
        Ui.head(p, x, y, rowW, new Object[]{"Key", EditorPanel.PAD, keyW, Alignment.LMID}, new Object[]{"Value", valueX, valueW, Alignment.LMID},
                new Object[]{"Expires", expiresX, EXPIRES_W, Alignment.RMID});
        y += Ui.HEADING_H + EditorPanel.ROW_GAP;

        String typed = filter.getText().trim();
        String wanted = (typed.startsWith("$") ? typed.substring(1) : typed).toLowerCase(Locale.ROOT);
        List<String> keys = new ArrayList<>();
        for (String name : memory.getKeys()) {
            if (wanted.isEmpty() || name.toLowerCase(Locale.ROOT).contains(wanted)) keys.add(name);
        }
        keys.sort(String.CASE_INSENSITIVE_ORDER);
        boolean fresh = typed.length() > 1 && typed.startsWith("$") && typed.indexOf(' ') < 0 && !memory.contains(typed);
        if (key != null && !memory.contains(key) && !(fresh && key.equals(typed))) select(null, memory);

        float h = listHeight(bottom - y - (key == null ? 0f : EditorPanel.ENTRY_H + EditorPanel.GAP), EditorPanel.TABLE_ROW_H);
        CustomPanelAPI holder = Ui.painted(p, x, y, w, h, null);
        list(holder, w, h);
        if (fresh) {
            CustomPanelAPI row = row(holder, rowW, EditorPanel.TABLE_ROW_H, typed.equals(key), () -> select(typed, memory));
            Ui.text(row, EditorPanel.PAD, 0f, keyW, EditorPanel.TABLE_ROW_H, typed, Ui.INS15, Ui.text(), Alignment.LMID);
            Ui.text(row, valueX, 0f, valueW, EditorPanel.TABLE_ROW_H, "not set", Ui.INS15, Ui.gray(), Alignment.LMID);
            add(row);
        }
        for (String name : keys.subList(0, Math.min(SHOWN, keys.size()))) {
            Object held = memory.get(name);
            float expire = memory.getExpire(name);
            CustomPanelAPI row = row(holder, rowW, EditorPanel.TABLE_ROW_H, name.equals(key), () -> select(name, memory));
            Ui.text(row, EditorPanel.PAD, 0f, keyW, EditorPanel.TABLE_ROW_H, name, Ui.INS15, Ui.text(), Alignment.LMID);
            Ui.text(row, valueX, 0f, valueW, EditorPanel.TABLE_ROW_H, prints(held) ? held.toString() : shown(held) + ", does not print", Ui.INS15,
                    prints(held) ? Misc.getHighlightColor() : Ui.gray(), Alignment.LMID);
            Ui.text(row, expiresX, 0f, EXPIRES_W, EditorPanel.TABLE_ROW_H, expire < 0f ? "never" : days(expire), Ui.INS15, Ui.gray(), Alignment.RMID);
            add(row);
        }
        if (keys.size() > SHOWN) add(note(holder, rowW, "and " + (keys.size() - SHOWN) + " more, filter to see them"));
        else if (keys.isEmpty() && !fresh) add(note(holder, rowW, wanted.isEmpty() ? "No keys in this memory" : "No key holds this text"));
        show(holder);
        if (key != null) strip(p, x, bottom - EditorPanel.ENTRY_H, w, memory);
    }

    // name and state left, value field with Set and the red Unset right; the second line runs under the field
    private void strip(CustomPanelAPI p, float x, float y, float w, MemoryAPI memory) {
        boolean present = memory.contains(key);
        Object held = present ? memory.get(key) : null;
        float expire = memory.getExpire(key);
        boolean text = text(held);

        CustomPanelAPI strip = Ui.strip(p, x, y, w, EditorPanel.ENTRY_H);
        float unsetX = w - EditorPanel.PAD - EditorPanel.SMALL_W;
        float setX = unsetX - 6f - EditorPanel.SET_W;
        float fieldW = w >= 480f ? 150f : 96f;
        float fieldX = setX - 6f - fieldW;
        Ui.line(strip, EditorPanel.PAD, 6f, fieldX - 2f * EditorPanel.PAD, EditorPanel.LINE_H, name(), Ui.text());
        String state = !present ? "not set, Set stores text as a rules script does"
                : !text ? shown(held) + " is not text or a number, it can only be unset"
                : (held == null ? "null" : held.getClass().getSimpleName()) + " · " + (expire < 0f ? "never expires" : expire == 0f ? "expires when the dialog closes" : "expires in " + days(expire));
        Ui.line(strip, EditorPanel.PAD, 30f, w - 2f * EditorPanel.PAD, EditorPanel.LINE_H, state, present && !text ? Ui.neg() : Ui.gray());
        if (text) strip.addComponent(strip.createCustomPanel(fieldW, FIELD_H, value)).inTL(fieldX, 2f);
        Ui.button(strip, setX, 4f, EditorPanel.SET_W, "Set", Ui.base(), Ui.dark(), text ? () -> set(memory) : null);
        Ui.button(strip, unsetX, 4f, EditorPanel.SMALL_W, "Unset", Ui.text(), Ui.fill(Ui.RED), present ? () -> unset(memory) : null);
    }

    // the order of the board, then what else the dialog put in its map
    private static List<String> scopes(Map<String, MemoryAPI> map) {
        List<String> scopes = new ArrayList<>();
        for (String name : ORDER) {
            if (map.get(name) != null) scopes.add(name);
        }
        for (Map.Entry<String, MemoryAPI> entry : map.entrySet()) {
            if (entry.getValue() != null && !scopes.contains(entry.getKey())) scopes.add(entry.getKey());
        }
        return scopes;
    }

    private void pick(String name) {
        scope = name;
        key = null;
        value = null;
        toTop();
    }

    private void select(String name, MemoryAPI memory) {
        key = name;
        focus.remove(value);
        value = null;
        if (name != null) {
            Object held = memory.get(name);
            value = new MultilineTextField(held == null ? "" : held.toString(), focus);
            value.oneLine(() -> set(memory));
        }
        editor.redraw();
    }

    private String name() {
        return "$" + scope + "." + key.substring(1);
    }

    private void set(MemoryAPI memory) {
        Object now;
        try {
            now = parse(memory.contains(key) ? memory.get(key) : null, value.getText());
        } catch (IllegalArgumentException ex) {
            editor.status(ex.getMessage(), Ui.neg());
            return;
        }
        float expire = memory.getExpire(key);
        String changed = key;
        ConversationHistory.outside(memory, changed, () -> {
            if (expire < 0f) memory.set(changed, now);
            else memory.set(changed, now, expire);
        });
        done("Set " + name() + ".");
    }

    // keys that need this one go with it, as in the game
    private void unset(MemoryAPI memory) {
        String changed = key;
        ConversationHistory.outside(memory, changed, () -> memory.unset(changed));
        String message = "Unset " + name() + ".";
        select(null, memory);
        done(message);
    }

    private void done(String message) {
        boolean back = ConversationHistory.previous(editor.dialog()) != null;
        editor.memoryChanged();
        editor.status(message + (back ? " Back runs the step again with it." : ""), Misc.getPositiveHighlightColor());
    }

    // a rules script stores every value as the text it was written as; values set from Java keep their type
    private static Object parse(Object old, String typed) {
        String s = typed.trim();
        if (old instanceof Boolean) {
            if (s.equalsIgnoreCase("true")) return Boolean.TRUE;
            if (s.equalsIgnoreCase("false")) return Boolean.FALSE;
            throw new IllegalArgumentException("A Boolean is true or false.");
        }
        try {
            if (old instanceof Float) return Float.parseFloat(s);
            if (old instanceof Double) return Double.parseDouble(s);
            if (old instanceof Integer) return Integer.parseInt(s);
            if (old instanceof Long) return Long.parseLong(s);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(s + " is not a" + (old instanceof Integer || old instanceof Long ? " whole" : "") + " number.");
        }
        return s;
    }

    // Misc.replaceTokensFromMemory prints these four
    private static boolean prints(Object held) {
        return held instanceof String || held instanceof Boolean || held instanceof Float || held instanceof Integer;
    }

    private static boolean text(Object held) {
        return held == null || prints(held) || held instanceof Long || held instanceof Double;
    }

    private static String shown(Object held) {
        if (held == null) return "null";
        if (held instanceof Number) return held.toString();
        String type = held.getClass().getSimpleName();
        return type.isEmpty() ? "Object" : type;
    }

    private static String days(float expire) {
        String number = expire == Math.rint(expire) ? String.valueOf((int) expire) : Misc.getRoundedValueMaxOneAfterDecimal(expire);
        return number + (number.equals("1") ? " day" : " days");
    }
}
