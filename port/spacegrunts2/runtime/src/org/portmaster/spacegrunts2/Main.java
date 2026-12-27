// SPDX-License-Identifier: MIT
package org.portmaster.spacegrunts2;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.controllers.Controllers;
import com.badlogic.gdx.graphics.glutils.HdpiMode;
import com.orangepixel.controller.GameInput;
import com.orangepixel.spacegrunts2.Globals;
import com.orangepixel.spacegrunts2.desktop.Console;
import com.orangepixel.spacegrunts2.desktop.DesktopPreferences;
import com.orangepixel.spacegrunts2.desktop.RumbleController;
import com.orangepixel.spacegrunts2.desktop.Steam;
import com.orangepixel.spacegrunts2.myCanvas;
import com.orangepixel.utils.GUI;
import com.orangepixel.utils.Render;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Starts the unmodified game with handheld-friendly settings.
 *
 * The game derives every scale factor from Graphics.getWidth/getHeight. We report a
 * smaller "virtual" screen there so menus and text are enlarged, while
 * getBackBufferWidth/Height keep returning the real panel, which is what libGDX
 * uses for the viewport. No game code or asset is changed.
 */
public class Main extends myCanvas {
    private Graphics realGraphics;
    private Graphics graphics;
    private int virtualWidth, virtualHeight;
    private Controls keyboard;
    private long startTime, frames;

    /** Steam has no ARM64 client: keep the game's data tables, never load the natives. */
    static final class OfflineSocial extends Steam {
        @Override public void initSocial() { }
        @Override public void updateSocial() { }
        @Override public void disposeSocial() { }
        @Override public boolean isConnected() { return false; }
    }

    static final class Mode extends Graphics.DisplayMode {
        Mode(int w, int h, int hz, int bpp) { super(w, h, hz, bpp); }
    }

    public static void main(String[] args) throws Exception {
        launch(new Main());
    }

    static void launch(Main game) {
        Lwjgl3ApplicationConfiguration cfg = new Lwjgl3ApplicationConfiguration();
        cfg.setTitle("Space Grunts 2");
        cfg.setResizable(false);
        cfg.setWindowedMode(Integer.getInteger("sg2.width", 720), Integer.getInteger("sg2.height", 480));
        if (Boolean.getBoolean("sg2.fullscreen")) {
            cfg.setFullscreenMode(Lwjgl3ApplicationConfiguration.getDisplayMode());
        }
        cfg.setInitialVisible(!Boolean.getBoolean("sg2.hidden")); // for automated tests
        cfg.useVsync(false);
        cfg.setForegroundFPS(60);
        cfg.setIdleFPS(60);
        cfg.setHdpiMode(HdpiMode.Pixels);
        cfg.setAudioConfig(32, 1024, 9);
        cfg.setPreferencesConfig(System.getProperty("sg2.saves", "saves"), Files.FileType.Absolute);
        cfg.disableAudio(Boolean.getBoolean("sg2.noAudio"));

        Globals.BlockInternetAccess = true;
        mySocial = new OfflineSocial();
        myConsole = new Console();
        GameInput.myRumble = new RumbleController();
        myPreferences = new DesktopPreferences();
        argument_noController = Boolean.getBoolean("sg2.keyboard"); // gptokeyb2 sends keys instead
        new Lwjgl3Application(game, cfg);
    }

    @Override
    public void create() {
        realGraphics = Gdx.graphics;
        layout();
        final Application realApp = Gdx.app;
        graphics = proxy(Graphics.class, (p, m, a) -> {
            switch (m.getName()) {
                case "getWidth": return virtualWidth;
                case "getHeight": return virtualHeight;
                case "isFullscreen": return true;
                case "getDisplayMode": return mode();
                case "getDisplayModes": return new Graphics.DisplayMode[] { mode() };
                // The panel size is fixed; the in-game display options must not touch it.
                case "setFullscreenMode":
                case "setWindowedMode": return true;
                default: return call(realGraphics, m, a);
            }
        });
        Gdx.app = proxy(Application.class, (p, m, a) ->
            m.getName().equals("getGraphics") ? graphics : call(realApp, m, a));
        Gdx.graphics = graphics;
        System.out.println("Space Grunts 2 host: " + System.getProperty("os.arch") + ", panel "
            + realGraphics.getBackBufferWidth() + "x" + realGraphics.getBackBufferHeight()
            + ", virtual " + virtualWidth + "x" + virtualHeight
            + ", GL " + realGraphics.getGLVersion().getDebugVersionString().replace('\n', ' '));
        Controllers.preferredManager = PadManager.class.getName();
        super.create();

        // Any pointer event (Xwayland can send one on start) puts the menus in mouse mode,
        // where the pad has nothing highlighted. There is no mouse here: pass keys only.
        final InputProcessor keys = Gdx.input.getInputProcessor();
        Gdx.input.setInputProcessor(new InputAdapter() {
            @Override public boolean keyDown(int k) { return key(k, true); }
            @Override public boolean keyUp(int k) { return key(k, false); }
            @Override public boolean keyTyped(char c) { return keys.keyTyped(c); }
            private boolean key(int k, boolean down) {
                int b = button(k);
                if (b < 0) return down ? keys.keyDown(k) : keys.keyUp(k);
                keyboard.button(b, down);
                return true;
            }
        });
        final int[] pressed = new int[Controls.COUNT]; // the key may differ by screen, so release the same one
        keyboard = new Controls((b, down) -> {
            if (down) pressed[b] = key(b);
            if (pressed[b] < 0) return;
            if (down) keys.keyDown(pressed[b]); else keys.keyUp(pressed[b]);
        });
        startTime = System.nanoTime();
    }

    /** Keyboard mode (spacegrunts2.ini): which button a key stands for. */
    private static int button(int key) {
        switch (key) {
            case Input.Keys.X: return Controls.A;
            case Input.Keys.ESCAPE: return Controls.B;
            case Input.Keys.C: return Controls.X;
            case Input.Keys.TAB: return Controls.Y;
            case Input.Keys.BACKSPACE: return Controls.BACK;
            case Input.Keys.F1: return Controls.GUIDE;
            case Input.Keys.ENTER: return Controls.START;
            case Input.Keys.UP: return Controls.UP;
            case Input.Keys.DOWN: return Controls.DOWN;
            case Input.Keys.LEFT: return Controls.LEFT;
            case Input.Keys.RIGHT: return Controls.RIGHT;
            default: return -1;
        }
    }

    /** ... and the key the game expects for a button. Levels only listen to WASD, menus to the arrows. */
    private static int key(int button) {
        boolean level = GameState == INGAME;
        switch (button) {
            case Controls.A: return Input.Keys.X;
            case Controls.B: return GameState == INMAPVIEW ? Input.Keys.TAB : Input.Keys.ESCAPE;
            case Controls.Y: return Input.Keys.TAB;
            case Controls.UP: return level ? Input.Keys.W : Input.Keys.UP;
            case Controls.DOWN: return level ? Input.Keys.S : Input.Keys.DOWN;
            case Controls.LEFT: return level ? Input.Keys.A : Input.Keys.LEFT;
            case Controls.RIGHT: return level ? Input.Keys.D : Input.Keys.RIGHT;
            default: return -1;
        }
    }

    /** The pause menu only offers "Abort", so say how to leave the game. */
    private void drawQuitHint() {
        String text = "Select+Start: Quit game";
        Render.camera.setToOrtho(true, virtualWidth, virtualHeight);
        Render.camera.update();
        Render.batch.setProjectionMatrix(Render.camera.combined);
        GUI.setCentered(false);
        GUI.setRightAligned(false);
        GUI.renderText(text, 0, virtualWidth - GUI.calculateWidth(text, 0) - 8, virtualHeight - 14, virtualWidth, 0);
        if (Render.globalTexture != null) { // renderText leaves the batch open, like all of the game
            Render.batch.end();
            Render.globalTexture = null;
        }
    }

    @Override
    public void dispose() {
        System.out.printf("Average speed: %.1f of 60 fps%n", frames * 1e9 / (System.nanoTime() - startTime));
        super.dispose();
    }

    /** Picks the virtual height; the width always follows the real aspect ratio. */
    private void layout() {
        int w = realGraphics.getBackBufferWidth(), h = realGraphics.getBackBufferHeight();
        virtualHeight = virtualHeight(w, h, Integer.getInteger("sg2.uiHeight", 0));
        virtualWidth = Math.round(w * (float) virtualHeight / h);
    }

    static int virtualHeight(int w, int h, int requested) {
        if (requested > 0) return Math.max(320, Math.min(639, requested));
        // The menus are laid out for at least 320 lines and need about 427 columns.
        int uiScale = Math.max(1, h / 320);
        if (h >= 640 && w / uiScale >= 427) return h; // large panel: the game's own scaling is fine
        return Math.max(320, Math.min(639, Math.round(427f * h / w)));
    }

    private Graphics.DisplayMode mode() {
        return new Mode(virtualWidth, virtualHeight, 60, realGraphics.getDisplayMode().bitsPerPixel);
    }

    @Override
    public void resize(int width, int height) {
        if (graphics == null || width <= 0 || height <= 0) return; // e.g. minimised window
        layout();
        Gdx.graphics = graphics;
        super.resize(virtualWidth, virtualHeight);
    }

    @Override
    public void render() {
        Gdx.graphics = graphics; // the LWJGL3 backend resets this every frame
        PadManager.beginFrame();
        keyboard.beginFrame();
        super.render();
        PadManager.endFrame();
        keyboard.endFrame();
        if (GameState == INPAUSE) drawQuitHint();
        frames++;
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        // gdx-controllers keeps a map keyed on Gdx.app, so a proxy must be equal to itself.
        InvocationHandler h = (p, m, a) -> m.getName().equals("equals") ? p == a[0] : handler.invoke(p, m, a);
        return (T) Proxy.newProxyInstance(Main.class.getClassLoader(), new Class<?>[] { type }, h);
    }

    private static Object call(Object target, Method m, Object[] args) throws Throwable {
        try {
            return m.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
