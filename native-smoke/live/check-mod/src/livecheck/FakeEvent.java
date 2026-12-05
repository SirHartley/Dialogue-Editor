package livecheck;

import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.input.InputEventClass;
import com.fs.starfarer.api.input.InputEventType;

// a key press or left click handed straight to a panel plugin's processInput; the engine's own queue can't be fed from a check
final class FakeEvent implements InputEventAPI {

    private final InputEventType type;
    private final int value;
    private final char ch;
    private final boolean ctrl;
    private boolean shift;
    private final int x;
    private final int y;
    private boolean consumed;

    private FakeEvent(InputEventType type, int value, char ch, boolean ctrl, int x, int y) {
        this.type = type;
        this.value = value;
        this.ch = ch;
        this.ctrl = ctrl;
        this.x = x;
        this.y = y;
    }

    static FakeEvent key(int code, char ch, boolean ctrl) {
        return new FakeEvent(InputEventType.KEY_DOWN, code, ch, ctrl, 0, 0);
    }

    static FakeEvent shiftKey(int code, char ch) {
        FakeEvent e = new FakeEvent(InputEventType.KEY_DOWN, code, ch, false, 0, 0);
        e.shift = true;
        return e;
    }

    static FakeEvent click(float x, float y) {
        return new FakeEvent(InputEventType.MOUSE_DOWN, 0, '\0', false, Math.round(x), Math.round(y));
    }

    public int getEventValue() { return value; }
    public int getX() { return x; }
    public int getY() { return y; }
    public int getDX() { return 0; }
    public int getDY() { return 0; }
    public InputEventClass getEventClass() { return isMouseEvent() ? InputEventClass.MOUSE_EVENT : InputEventClass.KEYBOARD_EVENT; }
    public void logEvent() { }
    public boolean isConsumed() { return consumed; }
    public void consume() { consumed = true; }
    public boolean isRepeat() { return false; }
    public InputEventType getEventType() { return type; }
    public boolean isMouseEvent() { return type == InputEventType.MOUSE_DOWN; }
    public boolean isKeyboardEvent() { return type == InputEventType.KEY_DOWN; }
    public boolean isKeyUpEvent() { return false; }
    public boolean isKeyDownEvent() { return type == InputEventType.KEY_DOWN; }
    public boolean isMouseUpEvent() { return false; }
    public boolean isMouseDownEvent() { return isMouseEvent(); }
    public boolean isLMBDownEvent() { return isMouseEvent(); }
    public boolean isLMBEvent() { return isMouseEvent(); }
    public boolean isRMBEvent() { return false; }
    public boolean isLMBUpEvent() { return false; }
    public boolean isRMBDownEvent() { return false; }
    public boolean isRMBUpEvent() { return false; }
    public boolean isMouseMoveEvent() { return false; }
    public boolean isMouseScrollEvent() { return false; }
    public char getEventChar() { return ch; }
    public boolean isAltDown() { return false; }
    public boolean isCtrlDown() { return ctrl; }
    public boolean isShiftDown() { return shift; }
    public boolean isUnmodified() { return !ctrl && !shift; }
    public boolean isDoubleClick() { return false; }
    public boolean isModifierKey() { return false; }
    public boolean isControlDownEvent(String control) { return false; }
    public boolean isControlUpEvent(String control) { return false; }
    public boolean isControlActivated(String control) { return false; }
}
