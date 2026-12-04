package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.BaseCustomDialogDelegate;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;

// the game's own popup over the open dialog, with one button
final class VanillaWarning extends BaseCustomDialogDelegate {

    static final float W = 500f;
    static final float H = 180f;

    @Override
    public void createCustomDialog(CustomPanelAPI panel, CustomDialogCallback callback) {
        TooltipMakerAPI info = panel.createUIElement(W, H, false);
        info.setParaInsigniaLarge();
        info.addPara("You are trying to edit a vanilla dialogue rule. Changes you make will apply to the local installation only.", 0f);
        info.addPara("See the \"Mods\" tab under tools to lock out specific mods or vanilla from edits.", 10f);
        panel.addUIElement(info).inTL(0f, 0f);
    }

    @Override
    public boolean hasCancelButton() {
        return false;
    }

    @Override
    public String getConfirmText() {
        return "Ok";
    }
}
