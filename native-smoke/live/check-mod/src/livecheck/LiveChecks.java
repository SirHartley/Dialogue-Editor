package livecheck;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import dialogueeditor.tracking.ConversationHistory;
import org.apache.log4j.Logger;

import java.util.ArrayList;
import java.util.List;

// leaves the fixture dialog open for real input (gamectl bcombo CTRL E, bclick); the monitor logs every change as DE_MON lines with click spots
public final class LiveChecks {

    private static final Logger log = Global.getLogger(LiveChecks.class);
    private static final String[] OPTIONS = {"Go to A", "Go to B", "Reinit", "Leave"};
    private static final String[] BUTTONS = {"Back", "Apply", "Save", "Close"};

    private LiveChecks() {
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            Global.getSector().addTransientScript(new Monitor());
            c.frames(20);
        });
        steps.add(c -> {
            c.expect(De.dialog() != null && De.panel() == null, "fixture dialog is open, editor closed, waiting for ctrl+e");
            c.hold();
        });
        return steps;
    }

    private static final class Monitor implements EveryFrameScript {

        private String last = "";

        @Override
        public boolean isDone() {
            return false;
        }

        @Override
        public boolean runWhilePaused() {
            return true;
        }

        @Override
        public void advance(float amount) {
            InteractionDialogAPI dialog = De.dialog();
            StringBuilder state = new StringBuilder();
            if (dialog == null) {
                state.append("no dialog");
            } else {
                state.append("options");
                for (String option : OPTIONS) {
                    ButtonAPI b = Ui.button(dialog.getOptionPanel(), option);
                    if (b != null) state.append(" [").append(option).append(" @ ").append(De.where(b.getPosition())).append(']');
                }
                state.append(" | back offers ").append(ConversationHistory.previous(dialog));
                Object panel = De.panel();
                if (panel == null) {
                    state.append(" | editor closed");
                } else {
                    state.append(" | editor at ").append(De.where(De.root().getPosition())).append(" size ")
                            .append(De.root().getPosition().getWidth()).append("x").append(De.root().getPosition().getHeight());
                    state.append(" | editor open, status '").append(De.status()).append("', rows ").append(De.rows());
                    for (String name : BUTTONS) {
                        ButtonAPI b = De.button(name.substring(0, 3));
                        if (b != null) state.append(" [").append(name).append(b.isEnabled() ? "" : " off").append(" @ ").append(De.where(b.getPosition())).append(']');
                    }
                }
            }
            String now = state.toString();
            if (!now.equals(last)) {
                last = now;
                log.info("DE_MON " + now);
            }
        }
    }
}
