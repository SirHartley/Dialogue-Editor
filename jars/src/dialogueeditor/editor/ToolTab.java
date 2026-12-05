package dialogueeditor.editor;

import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;

// one tab of the Tools view. the editor builds its panel again on every change, so a tab keeps its own state and asks for the next build with editor.redraw()
abstract class ToolTab {

    static final float FIELD_H = 28f;

    protected final EditorPanel editor;
    private TooltipMakerAPI list;
    private float offset;

    ToolTab(EditorPanel editor) {
        this.editor = editor;
    }

    // from y down to bottom, w wide
    abstract void build(CustomPanelAPI p, float x, float y, float w, float bottom);

    // an option click ran its rules, or the editor read the step again
    void stepChanged() {
    }

    // a key was set or unset by hand
    void memoryChanged() {
    }

    void advance(float amount) {
    }

    void keepScroll() {
        if (list != null && list.getExternalScroller() != null) offset = list.getExternalScroller().getYOffset();
        list = null;
    }

    void restoreScroll() {
        EditorPanel.restoreScroll(list, offset);
    }

    protected void toTop() {
        offset = 0f;
    }

    // whole rows only; the scroll element puts its first row 1 px down, so 2 px more keep the last row's border inside
    protected static float listHeight(float room, float rowH) {
        float pitch = rowH + EditorPanel.ROW_GAP;
        return Math.max(1, (int) Math.floor((room + EditorPanel.ROW_GAP - 2f) / pitch)) * pitch - EditorPanel.ROW_GAP + 2f;
    }

    // the scroll list of the tab, 10 px narrower inside for the scroll bar; rows go in with add
    protected TooltipMakerAPI list(CustomPanelAPI holder, float w, float h) {
        list = holder.createUIElement(w + Ui.INSET, h, true);
        return list;
    }

    protected void add(CustomPanelAPI row) {
        list.addCustom(row, list.getHeightSoFar() > 0f ? EditorPanel.ROW_GAP : 0f);
    }

    protected void show(CustomPanelAPI holder) {
        holder.addUIElement(list).inTL(-Ui.INSET, 0f);
    }

    protected CustomPanelAPI row(CustomPanelAPI holder, float w, float h, boolean selected, Runnable click) {
        CustomPanelAPI row = holder.createCustomPanel(w, h, new Ui.Canvas(null));
        TooltipMakerAPI area = row.createUIElement(w + Ui.INSET, h, false);
        ButtonAPI button = area.addAreaCheckbox("", click, Ui.base(), Ui.dark(), Ui.bright(), w, h, 0f);
        row.addUIElement(area).inTL(-Ui.INSET, 0f);
        button.setChecked(selected);
        return row;
    }

    protected CustomPanelAPI note(CustomPanelAPI holder, float w, String text) {
        CustomPanelAPI row = holder.createCustomPanel(w, EditorPanel.TABLE_ROW_H, new Ui.Canvas(null));
        Ui.text(row, EditorPanel.PAD, 0f, w - 2f * EditorPanel.PAD, EditorPanel.TABLE_ROW_H, text, Ui.INS15, Ui.gray(), Alignment.LMID);
        return row;
    }
}
