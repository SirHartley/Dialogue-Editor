package dialogueeditor;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;
import dialogueeditor.editor.EditorHotkey;
import dialogueeditor.tracking.ConversationHistory;
import dialogueeditor.tracking.DialogueTracker;

public class DialogueEditorModPlugin extends BaseModPlugin {

    // transient, so the mod can be added to or removed from a save
    @Override
    public void onGameLoad(boolean newGame) {
        DialogueTracker.clear();
        ConversationHistory.clear();
        if (!Global.getSector().getListenerManager().hasListenerOfClass(EditorHotkey.class)) {
            Global.getSector().getListenerManager().addListener(new EditorHotkey(), true);
        }
    }
}
