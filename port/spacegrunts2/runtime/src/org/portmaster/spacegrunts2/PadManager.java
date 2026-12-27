// SPDX-License-Identifier: MIT
package org.portmaster.spacegrunts2;

import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.controllers.ControllerAdapter;
import com.badlogic.gdx.controllers.ControllerListener;
import com.badlogic.gdx.controllers.desktop.JamepadControllerManager;
import com.badlogic.gdx.utils.Array;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.IdentityHashMap;
import java.util.Map;

/** Hands the game wrapped controllers whose events went through {@link Controls}. */
public final class PadManager extends JamepadControllerManager {
    static PadManager instance;
    private final Map<Controller, Pad> pads = new IdentityHashMap<>();
    private final Array<Controller> wrapped = new Array<>();

    public PadManager() { instance = this; }

    /** The real controllers. */
    Array<Controller> real() { return controllers; }

    @Override
    public Array<Controller> getControllers() {
        wrapped.clear();
        for (Controller c : controllers) wrapped.add(pads.computeIfAbsent(c, Pad::new).proxy);
        return wrapped;
    }

    static void beginFrame() {
        if (instance != null) for (Pad p : instance.pads.values()) p.controls.beginFrame();
    }

    static void endFrame() {
        if (instance != null) for (Pad p : instance.pads.values()) p.controls.endFrame();
    }

    private static final class Pad extends ControllerAdapter implements Controls.Output {
        final Controller proxy;
        final Controls controls = new Controls(this);
        private final Array<ControllerListener> listeners = new Array<>();

        Pad(Controller real) {
            proxy = (Controller) Proxy.newProxyInstance(Pad.class.getClassLoader(),
                new Class<?>[] { Controller.class }, (p, m, a) -> {
                    switch (m.getName()) {
                        case "equals": return p == a[0];
                        case "addListener": listeners.add((ControllerListener) a[0]); return null;
                        case "removeListener": listeners.removeValue((ControllerListener) a[0], true); return null;
                        default:
                            try {
                                return m.invoke(real, a);
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                    }
                });
            real.addListener(this);
        }

        @Override public boolean buttonDown(Controller c, int b) { controls.button(b, true); return true; }
        @Override public boolean buttonUp(Controller c, int b) { controls.button(b, false); return true; }
        @Override public boolean axisMoved(Controller c, int axis, float v) { controls.axis(axis, v); return true; }

        @Override public void button(int b, boolean down) {
            for (ControllerListener l : listeners) {
                if (down) l.buttonDown(proxy, b); else l.buttonUp(proxy, b);
            }
        }
    }
}
