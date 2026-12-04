package dialogueeditor.tracking;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import dialogueeditor.editor.EditorPanel;
import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;

// 0.98.5a-RC9: the dialog is com.fs.starfarer.ui.newui.Oo0O; dismiss only flags it, dismissAsCancel calls dismiss
@Patch(target = @ClassMatch(subtype = InteractionDialogAPI.class))
public class DialogDismissPatch {

    @After(target = @MethodMatch(methodName = "dismiss", parameterCount = 0))
    public static void dismissed(AfterContext context) {
        ConversationHistory.dismissed(context.getSelf());
        EditorPanel.dialogClosed(context.getSelf());
    }
}
