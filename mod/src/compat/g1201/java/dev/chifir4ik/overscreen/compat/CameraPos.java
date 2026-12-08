package dev.chifir4ik.overscreen.compat;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;

public final class CameraPos {
    private CameraPos() {}

    private static Method cameraMethod;
    private static boolean resolved;

    /** Позиция камеры главного вида; null, если найти не удалось. Имя метода менялось между версиями, поэтому ищем по типу. */
    public static Vec3 get() {
        GameRenderer renderer = Minecraft.getInstance().gameRenderer;
        if (renderer == null) return null;
        try {
            if (!resolved) {
                resolved = true;
                for (Method m : GameRenderer.class.getMethods()) {
                    if (m.getParameterCount() == 0 && Camera.class.isAssignableFrom(m.getReturnType())
                            && (m.getName().equals("getMainCamera") || m.getName().equals("mainCamera"))) {
                        cameraMethod = m;
                        break;
                    }
                }
                if (cameraMethod == null) {
                    for (Method m : GameRenderer.class.getMethods()) {
                        if (m.getParameterCount() == 0 && Camera.class.isAssignableFrom(m.getReturnType())) {
                            cameraMethod = m;
                            break;
                        }
                    }
                }
            }
            if (cameraMethod != null) return ((Camera) cameraMethod.invoke(renderer)).getPosition();
        } catch (Throwable ignored) {
        }
        return null;
    }

    // ------------------------------------------------------------------ partial tick and real field of view

    private static Method partialMethod, fovMethod;
    private static Object tracker;
    private static boolean partialResolved, fovResolved;

    /** How far we are between two game ticks right now (0..1), the same value the world renderer uses; 1 if it cannot be found. */
    public static float partial() {
        try {
            if (!partialResolved) {
                partialResolved = true;
                try {
                    Object dt = Minecraft.class.getMethod("getDeltaTracker").invoke(Minecraft.getInstance());
                    for (Method m : dt.getClass().getMethods()) {
                        if (m.getName().equals("getGameTimeDeltaPartialTick") && m.getParameterCount() == 1) {
                            m.setAccessible(true);
                            partialMethod = m;
                            tracker = dt;
                            break;
                        }
                    }
                } catch (Throwable ignored) {
                }
                if (partialMethod == null) {
                    try { partialMethod = Minecraft.class.getMethod("getPartialTick"); } catch (Throwable ignored) { }
                }
            }
            if (partialMethod != null) {
                float f = partialMethod.getParameterCount() == 0
                        ? ((Number) partialMethod.invoke(Minecraft.getInstance())).floatValue()
                        : ((Number) partialMethod.invoke(tracker, false)).floatValue();
                if (f >= 0f && f <= 1.001f) return f;
            }
        } catch (Throwable ignored) {
        }
        return 1f;
    }

    /**
     * Vertical field of view in degrees AS RENDERED: the slider value times sprint / speed / flying effects.
     * Aiming with the slider value alone drifts as soon as the player moves fast. Falls back to the slider if the game's own
     * method cannot be found (its name and signature change between versions).
     */
    public static double fov(float partial) {
        double base = Minecraft.getInstance().options.fov().get();
        GameRenderer renderer = Minecraft.getInstance().gameRenderer;
        try {
            if (!fovResolved) {
                fovResolved = true;
                for (Method m : GameRenderer.class.getDeclaredMethods()) {
                    Class<?>[] p = m.getParameterTypes();
                    if (m.getName().equals("getFov") && p.length == 3 && p[0] == Camera.class && p[1] == float.class && p[2] == boolean.class) {
                        m.setAccessible(true);
                        fovMethod = m;
                        break;
                    }
                }
            }
            if (fovMethod != null && renderer != null) {
                Camera cam = camera();
                if (cam != null) {
                    double v = ((Number) fovMethod.invoke(renderer, cam, partial, true)).doubleValue();
                    if (v >= 10 && v <= 170) return v;
                }
            }
        } catch (Throwable ignored) {
        }
        return base;
    }

    public static Camera camera() {
        GameRenderer renderer = Minecraft.getInstance().gameRenderer;
        if (renderer == null) return null;
        get();                                              // makes sure the method is resolved
        try { return cameraMethod == null ? null : (Camera) cameraMethod.invoke(renderer); } catch (Throwable t) { return null; }
    }
}
