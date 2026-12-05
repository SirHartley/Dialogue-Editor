package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.BaseCustomDialogDelegate;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;

// the game's own popup over the open dialog
final class Popup extends BaseCustomDialogDelegate {

    static final float W = 500f;
    static final float H = 180f;

    private static boolean showing;

    private final String[] paragraphs;
    private final String confirm;
    private final String cancel;
    private final Runnable onConfirm;
    private final Runnable onCancel;

    private Popup(String[] paragraphs, String confirm, String cancel, Runnable onConfirm, Runnable onCancel) {
        this.paragraphs = paragraphs;
        this.confirm = confirm;
        this.cancel = cancel;
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
    }

    // the popup is a child of the dialog like the editor, which must not move over it
    static boolean showing() {
        return showing;
    }

    static void warnVanilla(InteractionDialogAPI dialog) {
        show(dialog, new String[]{"You are trying to edit a vanilla dialogue rule. Changes you make will apply to the local installation only.",
                "See the \"Mods\" tab under tools to lock out specific mods or vanilla from edits."}, "Ok", null, null, null);
    }

    // cancel null shows one button; escape runs onCancel
    static void show(InteractionDialogAPI dialog, String[] paragraphs, String confirm, String cancel, Runnable onConfirm, Runnable onCancel) {
        showing = true;
        try {
            dialog.showCustomDialog(W, H, new Popup(paragraphs, confirm, cancel, onConfirm, onCancel));
        } catch (RuntimeException ex) {
            showing = false;
            throw ex;
        }
    }

    @Override
    public void customDialogConfirm() {
        showing = false;
        if (onConfirm != null) onConfirm.run();
    }

    @Override
    public void customDialogCancel() {
        showing = false;
        if (onCancel != null) onCancel.run();
    }

    @Override
    public void createCustomDialog(CustomPanelAPI panel, CustomDialogCallback callback) {
        TooltipMakerAPI info = panel.createUIElement(W, H, false);
        info.setParaInsigniaLarge();
        for (int i = 0; i < paragraphs.length; i++) info.addPara(paragraphs[i], i == 0 ? 0f : 10f);
        panel.addUIElement(info).inTL(0f, 0f);
    }

    @Override
    public boolean hasCancelButton() {
        return cancel != null;
    }

    @Override
    public String getConfirmText() {
        return confirm;
    }

    @Override
    public String getCancelText() {
        return cancel;
    }
}
