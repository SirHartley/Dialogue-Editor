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

    static boolean openFixture() {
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
