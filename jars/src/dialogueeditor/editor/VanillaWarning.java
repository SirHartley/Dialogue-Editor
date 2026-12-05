package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.BaseCustomDialogDelegate;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;

// the game's own popup over the open dialog, with one button
final class VanillaWarning extends BaseCustomDialogDelegate {

    static final float W = 500f;
    static final float H = 180f;

    private static boolean showing;

    // the popup is a child of the dialog like the editor, which must not move over it
    static boolean showing() {
        return showing;
    }

    static void show(InteractionDialogAPI dialog) {
        showing = true;
        try {
            dialog.showCustomDialog(W, H, new VanillaWarning());
        } catch (RuntimeException ex) {
            showing = false;
            throw ex;
        }
    }

    @Override
    public void customDialogConfirm() {
        showing = false;
    }

    // also called for escape
    @Override
    public void customDialogCancel() {
        showing = false;
    }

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
