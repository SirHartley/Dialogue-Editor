package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.RuleBasedInteractionDialogPluginImpl;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.MultilineTextField;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.RulesCsv;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// drives the dialogue editor's private overlay the way its buttons do, through method handles (reflection is gated)
public final class De {

    static final String CHECK_MOD = "live_checks";

    private De() {
    }

    static InteractionDialogAPI dialog() {
        return Global.getSector().getCampaignUI().getCurrentInteractionDialog();
    }

    static SectorEntityToken fixtureTarget() {
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            if (market.getPrimaryEntity() != null && market.getContainingLocation() == Global.getSector().getPlayerFleet().getContainingLocation()) {
                return market.getPrimaryEntity();
            }
        }
        return Global.getSector().getEconomy().getMarketsCopy().get(0).getPrimaryEntity();
    }

    // the fixture target's memory outlives the dialog, so keys earlier groups wrote are cleared first
    static boolean openFixture() {
        MemoryAPI memory = fixtureTarget().getMemoryWithoutUpdate();
        for (String key : new String[]{"$de_a", "$de_b", "$de_r", "$de_tr_all1", "$de_new", "$de_bool", "$de_exp", "$de_num"}) memory.unset(key);
        return Global.getSector().getCampaignUI().showInteractionDialog(new RuleBasedInteractionDialogPluginImpl("DETestOpen"), fixtureTarget());
    }

    static void click(String text, String id) {
        dialog().getPlugin().optionSelected(text, id);
    }

    static MemoryAPI local() {
        return dialog().getPlugin().getMemoryMap().get(MemKeys.LOCAL);
    }

    static String shownText() {
        return Ui.text(dialog().getTextPanel());
    }

    static Object panel() {
        try {
            MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(EditorPanel.class, MethodHandles.lookup());
            return lookup.findStaticGetter(EditorPanel.class, "open", EditorPanel.class).invoke();
        } catch (Throwable t) {
            throw new IllegalStateException("can't read EditorPanel.open", t);
        }
    }

    static Object get(Object target, String field, Class<?> type) {
        try {
            return MethodHandles.privateLookupIn(target.getClass(), MethodHandles.lookup()).findGetter(target.getClass(), field, type).invoke(target);
        } catch (Throwable t) {
            throw new IllegalStateException("can't read " + field, t);
        }
    }

    static Object staticGet(Class<?> owner, String field, Class<?> type) {
        try {
            return MethodHandles.privateLookupIn(owner, MethodHandles.lookup()).findStaticGetter(owner, field, type).invoke();
        } catch (Throwable t) {
            throw new IllegalStateException("can't read " + field, t);
        }
    }

    static void set(Object target, String field, Class<?> type, Object value) {
        try {
            MethodHandles.privateLookupIn(target.getClass(), MethodHandles.lookup()).findSetter(target.getClass(), field, type).invoke(target, value);
        } catch (Throwable t) {
            throw new IllegalStateException("can't set " + field, t);
        }
    }

    static Object call(Object target, String method, MethodType type, Object... args) {
        try {
            MethodHandle handle = MethodHandles.privateLookupIn(target.getClass(), MethodHandles.lookup()).findVirtual(target.getClass(), method, type);
            List<Object> all = new ArrayList<>();
            all.add(target);
            Collections.addAll(all, args);
            return handle.invokeWithArguments(all);
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException("can't call " + method, t);
        }
    }

    static List<?> entries() {
        return (List<?>) get(panel(), "entries", List.class);
    }

    // "kind | preview | read only reason or null" per row of the editor's list
    static List<String> rows() {
        List<String> out = new ArrayList<>();
        for (Object entry : entries()) {
            out.add(call(entry, "kind", MethodType.methodType(String.class)) + " | " + call(entry, "preview", MethodType.methodType(String.class))
                    + " | " + call(entry, "readOnly", MethodType.methodType(String.class)));
        }
        return out;
    }

    // the entry strip's second line: mod, file and line, or why it can't be edited
    static String state(int index) {
        return (String) call(entries().get(index), "state", MethodType.methodType(String.class));
    }

    static String ruleId(int index) {
        return (String) get(entries().get(index), "ruleId", String.class);
    }

    static int find(String part) {
        List<String> rows = rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).contains(part)) return i;
        }
        return -1;
    }

    static String status() {
        return (String) get(panel(), "status", String.class);
    }

    static void select(int index) {
        call(panel(), "select", MethodType.methodType(void.class, int.class), index);
        call(panel(), "rebuild", MethodType.methodType(void.class));
    }

    // what typing into the field and pressing Apply does
    static void applyText(String text) {
        Object panel = panel();
        @SuppressWarnings("unchecked")
        List<MultilineTextField> group = (List<MultilineTextField>) get(panel, "focusGroup", List.class);
        set(panel, "field", MultilineTextField.class, new MultilineTextField(text, group));
        call(panel, "apply", MethodType.methodType(void.class));
    }

    // apply changes the live rule for the rest of the game, so a group that applies puts the fixture text back
    static void resetText(String ruleId, String text) {
        com.fs.starfarer.api.campaign.rules.RuleAPI rule = dialogueeditor.tracking.DialogueTracker.rule(ruleId);
        if (rule != null && rule.getText() != null && !rule.getText().isEmpty()) rule.getText().set(0, text);
    }

    static void save() {
        call(panel(), "save", MethodType.methodType(void.class));
    }

    static void back() {
        call(panel(), "back", MethodType.methodType(void.class));
    }

    static UIPanelAPI root() {
        return (UIPanelAPI) get(panel(), "root", com.fs.starfarer.api.ui.CustomPanelAPI.class);
    }

    // keepOnTop re-adds the editor when the dialog adds a child after it
    static boolean onTop() {
        Object dialog = dialog();
        Object panel = panel();
        if (dialog == null || panel == null) return false;
        try {
            List<?> children = (List<?>) MethodHandles.privateLookupIn(dialog.getClass(), MethodHandles.lookup())
                    .findVirtual(dialog.getClass(), "getChildrenCopy", MethodType.methodType(List.class)).invoke(dialog);
            return !children.isEmpty() && children.get(children.size() - 1) == root();
        } catch (Throwable t) {
            throw new IllegalStateException("can't read the dialog's children", t);
        }
    }

    // what a click on the editor's button does: its data is the Runnable the panel runs
    static String press(String text) {
        ButtonAPI b = button(text);
        if (b == null) return "no button " + text;
        if (!b.isEnabled()) return "button " + text + " is grey";
        if (!(b.getCustomData() instanceof Runnable action)) return "button " + text + " has no action";
        action.run();
        return null;
    }

    static Class<?> editorClass(String name) {
        try {
            return MethodHandles.privateLookupIn(EditorPanel.class, MethodHandles.lookup()).findClass("dialogueeditor.editor." + name);
        } catch (Throwable t) {
            throw new IllegalStateException("can't find " + name, t);
        }
    }

    static boolean warningShowing() {
        Class<?> w = editorClass("VanillaWarning");
        try {
            return (Boolean) MethodHandles.privateLookupIn(w, MethodHandles.lookup()).findStatic(w, "showing", MethodType.methodType(boolean.class)).invoke();
        } catch (Throwable t) {
            throw new IllegalStateException("can't read VanillaWarning.showing", t);
        }
    }

    static void showWarning() {
        Class<?> w = editorClass("VanillaWarning");
        try {
            MethodHandles.privateLookupIn(w, MethodHandles.lookup()).findStatic(w, "show", MethodType.methodType(void.class, InteractionDialogAPI.class)).invoke(dialog());
        } catch (Throwable t) {
            throw new IllegalStateException("can't show the vanilla warning", t);
        }
    }

    // ModLocks is package private; null stands for the game's own files
    static Object locks(String method, MethodType type, Object... args) {
        Class<?> locks = editorClass("ModLocks");
        try {
            return MethodHandles.privateLookupIn(locks, MethodHandles.lookup()).findStatic(locks, method, type).invokeWithArguments(args);
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException("can't call ModLocks." + method, t);
        }
    }

    static boolean locked(String modId) {
        return (Boolean) locks("locked", MethodType.methodType(boolean.class, String.class), modId);
    }

    static void lock(String modId, boolean on) {
        if (locked(modId) != on) locks("toggle", MethodType.methodType(void.class, String.class), modId);
    }

    static void target(String modId) {
        locks("target", MethodType.methodType(void.class, String.class), modId);
    }

    static boolean warned() {
        return (Boolean) locks("warned", MethodType.methodType(boolean.class));
    }

    // a fresh install for the locks file: no locks, no target, warning not shown
    static void resetLocks() {
        try {
            if (Global.getSettings().fileExistsInCommon("dialogueeditor_locks.json")) Global.getSettings().deleteTextFileFromCommon("dialogueeditor_locks.json");
            Class<?> locks = editorClass("ModLocks");
            MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(locks, MethodHandles.lookup());
            lookup.findStaticSetter(locks, "locked", java.util.Set.class).invoke((Object) null);
            lookup.findStaticSetter(locks, "target", String.class).invoke((Object) null);
            lookup.findStaticSetter(locks, "warned", boolean.class).invoke(false);
        } catch (Throwable t) {
            throw new IllegalStateException("can't reset the locks", t);
        }
    }

    // default locks with the warning marked shown, so the popup stays out of groups that don't test it
    static void quiet() {
        resetLocks();
        locks("setWarned", MethodType.methodType(void.class));
    }

    // the Edit / Tools toggles are area checkboxes without text, so their action is called directly
    static void view(boolean tools) {
        call(panel(), "view", MethodType.methodType(void.class, boolean.class, boolean.class), tools, false);
    }

    // after a lock or target change, the way the Mods tab refreshes
    static void refresh() {
        call(panel(), "refresh", MethodType.methodType(void.class));
        call(panel(), "rebuild", MethodType.methodType(void.class));
    }

    // any text under the dialog, popups included when the game adds them there
    static String dialogText() {
        return Ui.text(dialog());
    }

    static List<ButtonAPI> buttons(Object node) {
        List<ButtonAPI> out = new ArrayList<>();
        if (node instanceof ButtonAPI b) out.add(b);
        try {
            List<?> children = (List<?>) MethodHandles.privateLookupIn(node.getClass(), MethodHandles.lookup())
                    .findVirtual(node.getClass(), "getChildrenCopy", MethodType.methodType(List.class)).invoke(node);
            for (Object child : children) out.addAll(buttons(child));
        } catch (Throwable ignored) {
        }
        return out;
    }

    // pairs of visible buttons in the editor whose boxes overlap, as "a / b"
    static List<String> overlaps() {
        List<ButtonAPI> all = buttons(root());
        List<String> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            for (int j = i + 1; j < all.size(); j++) {
                PositionAPI a = all.get(i).getPosition(), b = all.get(j).getPosition();
                // area checkboxes (list rows, toggles) have no text and are clipped by their scroller
                if (a.getWidth() <= 0 || b.getWidth() <= 0 || all.get(i).getText() == null || all.get(j).getText() == null) continue;
                if (a.getX() < b.getX() + b.getWidth() - 0.5f && b.getX() < a.getX() + a.getWidth() - 0.5f
                        && a.getY() < b.getY() + b.getHeight() - 0.5f && b.getY() < a.getY() + a.getHeight() - 0.5f) {
                    out.add(all.get(i).getText() + " / " + all.get(j).getText());
                }
            }
        }
        return out;
    }

    static ButtonAPI button(String startsWith) {
        return Ui.button(root(), startsWith);
    }

    // centre in gamectl's window pixels: y counted from the top
    static String where(PositionAPI pos) {
        float scale = Global.getSettings().getScreenScaleMult();
        float h = Global.getSettings().getScreenHeight();
        return Math.round((pos.getX() + pos.getWidth() / 2f) * scale) + " " + Math.round((h - pos.getY() - pos.getHeight() / 2f) * scale);
    }

    static RuleFiles.RuleFile fixtureFile() {
        String path = Global.getSettings().getModManager().getModSpec(CHECK_MOD).getPath();
        for (RuleFiles.RuleFile file : RuleFiles.files()) {
            if (file.path().toAbsolutePath().normalize().startsWith(java.nio.file.Paths.get(path).toAbsolutePath().normalize())) return file;
        }
        return null;
    }

    static RulesCsv fixtureCsv() throws java.io.IOException {
        return RulesCsv.parse(RuleFiles.read(fixtureFile().path()));
    }

    static String cell(RulesCsv csv, String row, String column) {
        RulesCsv.Row r = csv.row(row);
        return r == null ? null : r.value(csv.column(column));
    }
}
