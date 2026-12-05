package livecheck;

import com.fs.starfarer.api.ui.PositionAPI;

final class PositionAPIHolder {

    private PositionAPIHolder() {
    }

    // the 360 px minimum panel width
    static void narrow() {
        PositionAPI root = De.root().getPosition();
        root.setSize(360f, root.getHeight());
    }
}
