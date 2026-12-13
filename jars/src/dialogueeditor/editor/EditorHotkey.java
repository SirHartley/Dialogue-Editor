package dialogueeditor.editor;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.listeners.CampaignInputListener;
import com.fs.starfarer.api.input.InputEventAPI;
import org.lwjgl.input.Keyboard;

import java.util.List;

// campaign input listeners still run while an interaction dialog is open
public class EditorHotkey implements CampaignInputListener {

    // ListenerUtil sorts by subtracting priorities, so no value near the int limits
    private static final int PRIORITY = 1_000_000;

    private boolean typing;

    @Override
    public int getListenerInputPriority() {
        return PRIORITY;
    }

    @Override
    public void processCampaignInputPreCore(List<InputEventAPI> events) {
        typing = MultilineTextField.takeFocusShown();
        for (InputEventAPI event : events) {
            if (event.isConsumed() || !event.isKeyDownEvent() || event.isRepeat()) continue;
            if (event.getEventValue() != Keyboard.KEY_E || !event.isCtrlDown() || event.isAltDown()) continue;
            InteractionDialogAPI dialog = Global.getSector().getCampaignUI().getCurrentInteractionDialog();
            if (dialog == null) continue;
            event.consume();
            EditorPanel.toggle(dialog);
        }
        hideKeys(events);
    }

    @Override
    public void processCampaignInputPreFleetControl(List<InputEventAPI> events) {
        hideKeys(events);
    }

    @Override
    public void processCampaignInputPostCore(List<InputEventAPI> events) {
    }

    // the engine hands listeners a copy of its event list, so the ui still gets the keys for the field
    private void hideKeys(List<InputEventAPI> events) {
        if (typing) events.removeIf(InputEventAPI::isKeyboardEvent);
    }
}
