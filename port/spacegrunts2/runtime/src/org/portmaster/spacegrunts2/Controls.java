// SPDX-License-Identifier: MIT
package org.portmaster.spacegrunts2;

import com.badlogic.gdx.Gdx;
import com.orangepixel.spacegrunts2.World;
import com.orangepixel.spacegrunts2.ai.PlayerEntity;
import com.orangepixel.spacegrunts2.myCanvas;

/**
 * Sits between the real buttons and the game.
 *
 * The game polls held directions with no repeat delay, so a normal tap can walk several
 * tiles, and a tap made while a step is still animating is lost. Here every press is
 * exactly one step, holding starts to repeat after a short delay, and the newest
 * direction wins. It also remaps the buttons depending on the current screen.
 */
final class Controls {
    static final int A = 0, B = 1, X = 2, Y = 3, BACK = 4, GUIDE = 5, START = 6;
    static final int UP = 11, DOWN = 12, LEFT = 13, RIGHT = 14, COUNT = 15;

    /** Receives the resulting button events. */
    interface Output { void button(int button, boolean down); }

    /** Frames (1/60 s) a direction is held before it repeats, and between repeats. */
    private static final int HOLD_DELAY = Math.max(1, Integer.getInteger("sg2.holdDelay", 15));
    private static final int REPEAT = 8;
    /** A press that could not be carried out within this time is forgotten. */
    private static final int QUEUE_LIFE = 30;
    private static final float STICK_ON = 0.55f, STICK_OFF = 0.35f;

    private final Output out;
    private final boolean[] buttonHeld = new boolean[COUNT]; // physical, all buttons
    private final boolean[] ignored = new boolean[COUNT];    // held since the previous screen
    private final boolean[] want = new boolean[COUNT];       // state to report this frame
    private final boolean[] tapped = new boolean[COUNT];     // pressed since the last frame
    private final boolean[] sent = new boolean[COUNT];       // what the game currently sees
    private final int[] heldAs = new int[COUNT];             // physical -> reported button
    private float stickX, stickY;
    private int stickDir = -1;
    private final int[] dirs = new int[8];                   // held directions, newest last
    private int dirCount;

    private int state = -1;
    private int frame;
    private int queued = -1, queuedAt;       // direction waiting to become a step
    private int asserted = -1;               // direction being offered to the game
    private boolean canStep;                 // the game takes a step in this frame if it sees one
    private int nextRepeat;
    private boolean selectUsed;

    Controls(Output out) { this.out = out; }

    // ---- physical input -------------------------------------------------------------

    void button(int b, boolean down) {
        if (b < 0 || b >= COUNT || buttonHeld[b] == down) return;
        buttonHeld[b] = down;
        if (buttonHeld[BACK] && buttonHeld[START]) {
            System.out.println("Select + Start: quitting");
            Gdx.app.exit();
            return;
        }
        if (b >= UP) {
            direction(b, down);
        } else if (down) {
            if (b == BACK) selectUsed = false;
            if (b == START && buttonHeld[BACK]) selectUsed = true;
            press(b);
        } else {
            if (b == BACK && !ignored[b] && !selectUsed) tapSelect();
            release(b);
        }
    }

    void axis(int axis, float value) {
        if (axis == 0) stickX = value;
        else if (axis == 1) stickY = value;
        else return; // the right stick and the triggers do nothing useful in this game
        int dir = stickDirection();
        if (dir == stickDir) return;
        int old = stickDir;
        stickDir = dir;
        if (old >= 0) direction(old, false);
        if (dir >= 0) direction(dir, true);
    }

    /** One clean direction: a real threshold, the dominant axis, and hysteresis on both. */
    private int stickDirection() {
        float ax = Math.abs(stickX), ay = Math.abs(stickY);
        boolean wasX = stickDir == LEFT || stickDir == RIGHT, wasY = stickDir == UP || stickDir == DOWN;
        boolean useX = wasX ? ax * 1.25f >= ay : wasY ? ax > ay * 1.25f : ax >= ay;
        int dir = useX ? (stickX < 0 ? LEFT : RIGHT) : (stickY < 0 ? UP : DOWN);
        return (useX ? ax : ay) >= (dir == stickDir ? STICK_OFF : STICK_ON) ? dir : -1;
    }

    // ---- mapping --------------------------------------------------------------------

    private static boolean inGame() { return myCanvas.GameState == myCanvas.INGAME; }

    private void press(int b) {
        heldAs[b] = -1;
        ignored[b] = false;
        if (inGame()) {
            if (b == A || b == X) { interact(); return; }
            if (b == START || b == GUIDE) b = map(b, B);
            else if (b == BACK) return; // on release, so that Select + Start stays free
            else heldAs[b] = b;
        } else if (myCanvas.GameState == myCanvas.INPAUSE || myCanvas.GameState == myCanvas.INMAPVIEW) {
            if (b == BACK) return;
            if (b == START || b == GUIDE) b = map(b, B);
            else heldAs[b] = b;
        } else if (b == START && myCanvas.GameState == myCanvas.INMENU) {
            b = map(b, A);
        } else {
            heldAs[b] = b;
        }
        want[b] = tapped[b] = true;
    }

    private int map(int physical, int reported) { heldAs[physical] = reported; return reported; }

    private void release(int b) {
        int as = heldAs[b];
        heldAs[b] = -1;
        if (!ignored[b] && as >= 0) want[as] = false;
        ignored[b] = false;
    }

    private void tapSelect() {
        if (inGame()) tapped[Y] = true;                                         // open the map
        else if (myCanvas.GameState == myCanvas.INMAPVIEW) tapped[B] = true;    // and close it
    }

    /** A: use or attack whatever is in front. (The game itself makes A walk upwards.) */
    private void interact() {
        PlayerEntity p = myCanvas.myPlayer;
        if (p == null) return;
        int dir = p.myDirection == 0 ? UP : p.myDirection == 1 ? RIGHT : p.myDirection == 2 ? DOWN : LEFT;
        int tx = p.x + (dir == LEFT ? -16 : dir == RIGHT ? 16 : 0);
        int ty = p.y + (dir == UP ? -16 : dir == DOWN ? 16 : 0);
        if (World.isOccupied(tx + (p.w >> 1) >> 4, ty + p.h >> 4)) queue(dir);
    }

    // ---- directions -----------------------------------------------------------------

    private void direction(int dir, boolean down) {
        boolean other = stickDir == dir && buttonHeld[dir]; // held by both D-pad and stick
        if (down) {
            if (other) return;
            if (dirCount < dirs.length) dirs[dirCount++] = dir;
            tapped[dir] = true;
            if (inGame()) queue(dir);
        } else {
            if (buttonHeld[dir] || stickDir == dir) return;
            int n = 0;
            for (int i = 0; i < dirCount; i++) if (dirs[i] != dir) dirs[n++] = dirs[i];
            dirCount = n;
        }
    }

    private void queue(int dir) { queued = dir; queuedAt = frame; }

    private int heldDirection() { return dirCount == 0 ? -1 : dirs[dirCount - 1]; }

    // ---- per frame ------------------------------------------------------------------

    void beginFrame() {
        frame++;
        if (state != myCanvas.GameState) changeScreen();
        if (inGame()) chooseStep();
        else for (int d = UP; d <= RIGHT; d++) want[d] = heldDirection() == d;
        for (int b = 0; b < COUNT; b++) {
            boolean on = want[b] || tapped[b];
            tapped[b] = false;
            if (on != sent[b]) { sent[b] = on; out.button(b, on); }
        }
    }

    /** Whatever is held when a screen opens must be released before it counts there. */
    private void changeScreen() {
        state = myCanvas.GameState;
        for (int b = 0; b < COUNT; b++) {
            want[b] = tapped[b] = false;
            heldAs[b] = -1;
            ignored[b] = buttonHeld[b];
        }
        dirCount = 0;
        queued = asserted = -1;
    }

    private void chooseStep() {
        for (int d = UP; d <= RIGHT; d++) want[d] = tapped[d] = false;
        PlayerEntity p = myCanvas.myPlayer;
        if (p == null) return;
        if (queued >= 0 && frame - queuedAt > QUEUE_LIFE) queued = -1;
        int dir = queued;
        if (dir < 0 && frame >= nextRepeat) dir = heldDirection();
        // The game reads the flag now and walks in the next frame, so keep it up until then.
        canStep = asserted >= 0 && asserted == dir
            && World.GameStateTurn == 0 && p.turnDelay == 0 && p.skipTurn == 0;
        asserted = dir;
        if (dir >= 0) want[dir] = true;
    }

    /** The game sets a short delay whenever it acts on a direction. */
    void endFrame() {
        PlayerEntity p = myCanvas.myPlayer;
        if (!canStep || p == null || p.turnDelay == 0) return;
        canStep = false;
        nextRepeat = frame + (queued >= 0 ? HOLD_DELAY : REPEAT);
        queued = asserted = -1;
    }
}
