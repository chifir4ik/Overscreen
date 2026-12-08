package dev.chifir4ik.overscreen.hud;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.chifir4ik.overscreen.compat.CameraPos;
import dev.chifir4ik.overscreen.compat.Keys;
import dev.chifir4ik.overscreen.config.Config;
import dev.chifir4ik.overscreen.play.CursorTexture;
import dev.chifir4ik.overscreen.play.SolidTexture;
import dev.chifir4ik.overscreen.play.VideoSurface;
import dev.chifir4ik.overscreen.share.Share;
import dev.chifir4ik.overscreen.ui.Theme;
import dev.chifir4ik.overscreen.web.BrowserSession;
import dev.chifir4ik.overscreen.web.WindowCaptureBackend;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import dev.chifir4ik.overscreen.compat.Tex;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;


/**
 * The video as a screen floating in the world.
 * <p>
 * Position (same idea as the world lyrics in Overtone): camera + forward * distance + right * side + up * height, where "forward"
 * is the heading of the screen. In FOLLOW mode the heading is your own look direction (smoothed) and the camera is the live one;
 * in PINNED mode both are frozen at the moment you pinned it. Either way distance / height / side apply LIVE.
 * <p>
 * Orientation: the screen turns towards you (follow) or keeps the pinned facing, then yaw / tilt / roll offsets are added.
 * Extras: visible through blocks, separate floating, soft / pixel edges and several frames.
 */
public final class WorldPlayer {
	private static final int LIGHT = 0xF000F0;        // full brightness whatever the world light is
	private static final float TURN_DEAD_ZONE = 30f;  // degrees you may look away before the screen glides to the new heading
	private static final double TELEPORT_SQ = 64 * 64;
	private static final float DEG = (float) (Math.PI / 180.0);

	// current position (world coordinates, centre of the screen) and heading
	private static double px, py, pz;
	private static float yaw, targetYaw;               // heading, degrees, Minecraft convention (0 = +Z)
	private static boolean placed;
	// pinned state: the reference frame is frozen when you pin
	private static boolean pinned;
	private static float pinFace;                      // radians, facing of the screen
	private static double pinCx, pinCy, pinCz;         // camera at the moment of pinning
	private static float pinYaw;                       // heading at the moment of pinning
	// animation
	private static float appear;                       // 0 = gone, 1 = fully shown
	private static long lastNs;
	private static Object lastPlayer;
	// geometry of the last drawn frame, used to aim at the screen with the cursor
	private static volatile long shownNs;
	private static double cx, cy, cz, cHw, cHh, camX, camY, camZ;
	private static double rX, rY, rZ, uX, uY, uZ, nX, nY, nZ;     // screen right / up / normal (full rotation incl. tilt and roll)
	private static boolean cFront;
	// camera exactly as it was when the last frame was drawn: the ray is cast from THIS, so it matches what is on screen
	private static double rYaw, rPitch, rFov = 70, rAspect = 16.0 / 9.0;
	private static boolean frozen;
	private static float lastFace, bobK = 1f;
	private static volatile long hoverNs;
	private static volatile double hoverU, hoverV;
	// crosshair clicking (no screen needed)
	private static boolean aimDown;
	private static double aimU, aimV, sentU = -1, sentV = -1;

	private WorldPlayer() { }

	// ------------------------------------------------------------------------------------------------ pin / follow

	/** Key / button: if it follows - fix it right here; if it is pinned - let it follow you again. */
	public static void togglePin() {
		Config c = Config.get();
		if (c.worldFollow) pinHere(); else { c.worldFollow = true; pinned = false; Config.save(); }
	}

	/** Keeps the screen where it is now. Distance / height / side / angles still work (relative to the pinned spot). */
	public static void pinHere() {
		Minecraft mc = Minecraft.getInstance();
		Config c = Config.get();
		if (mc.player != null) {
			Vec3 cam = camera(mc);
			if (!placed) snapToFront(mc, cam, c);
			pinCx = cam.x; pinCy = cam.y; pinCz = cam.z; pinYaw = yaw;
			Vec3 to = cam.subtract(px, py, pz);
			pinFace = (float) Math.atan2(to.x, to.z);
			pinned = true;
			appear = Math.min(appear, 0.35f);         // little "pop" when it is put down
		}
		c.worldFollow = false;
		c.worldEnabled = true;
		Config.save();
	}

	/** True while the screen is being drawn (so it can be aimed at). */
	public static boolean isShown() { return System.nanoTime() - shownNs < 300_000_000L; }

	/** While true the screen does not glide to a new heading, bob or turn: much easier to aim at. */
	public static void setFrozen(boolean f) { frozen = f && Config.get().freezeOnAim; }

	/** Same, but always (used by the adjust screen, regardless of the aim setting). */
	public static void setFrozenForce(boolean f) { frozen = f; }

	public static boolean isPinned() { return !Config.get().worldFollow; }

	// ------------------------------------------------------------------------------------------------ aiming

	public static void setHover(double[] p) {
		if (p == null) return;
		hoverU = p[0]; hoverV = p[1]; hoverNs = System.nanoTime();
	}

	/** Where on the screen (0..1, 0..1 from the top-left of the picture) the cursor points, or null. */
	public static double[] pick(double mx, double my, double gw, double gh) {
		if (!isShown()) return null;
		return ray(mx / gw * 2 - 1, 1 - my / gh * 2);
	}

	public static double[] pickCenter() { return isShown() ? ray(0, 0) : null; }

	/** Ray / plane intersection against the screen's real plane (with tilt and roll). */
	private static double[] ray(double ndcX, double ndcY) {
		double th = Math.tan(Math.toRadians(rFov) / 2), aspect = rAspect;
		double yw = Math.toRadians(rYaw), pt = Math.toRadians(rPitch);
		double fx = -Math.sin(yw) * Math.cos(pt), fy = -Math.sin(pt), fz = Math.cos(yw) * Math.cos(pt);   // forward
		double rx = -Math.cos(yw), ry = 0, rz = -Math.sin(yw);                                            // right
		double ux = ry * fz - rz * fy, uy = rz * fx - rx * fz, uz = rx * fy - ry * fx;                    // up
		double dx = fx + rx * ndcX * th * aspect + ux * ndcY * th;
		double dy = fy + ry * ndcX * th * aspect + uy * ndcY * th;
		double dz = fz + rz * ndcX * th * aspect + uz * ndcY * th;
		double denom = dx * nX + dy * nY + dz * nZ;
		if (Math.abs(denom) < 1e-6) return null;
		double t = ((cx - camX) * nX + (cy - camY) * nY + (cz - camZ) * nZ) / denom;
		if (t <= 0) return null;
		double hx = camX + dx * t - cx, hy = camY + dy * t - cy, hz = camZ + dz * t - cz;
		double lx = hx * rX + hy * rY + hz * rZ;
		double ly = hx * uX + hy * uY + hz * uZ;
		if (Math.abs(lx) > cHw || Math.abs(ly) > cHh) return null;
		double u = cFront ? (lx / cHw + 1) / 2 : (1 - lx / cHw) / 2;
		return new double[] { u, (1 - ly / cHh) / 2 };
	}

	private static void crosshair(Minecraft mc) {
		BrowserSession s = BrowserSession.get();
		if (!Config.get().aimClicks) {                               // off: the crosshair never talks to the browser
			if (aimDown) { aimDown = false; s.mouse(2, aimU, aimV, 0); }
			return;
		}
		boolean active = mc.mouseHandler.isMouseGrabbed() && s.isOpen() && isShown();
		boolean down = active && Keys.CLICK_AIM.isDown();
		double[] p = (active && (down || aimDown)) ? pickCenter() : null;   // only looks while X is held: no hover, no stray events
		if (p != null) setHover(p);
		if (down && !aimDown && p != null) {
			aimDown = true; aimU = p[0]; aimV = p[1];
			s.mouse(1, p[0], p[1], 0);
		} else if (aimDown && down) {
			if (p != null && (Math.abs(p[0] - aimU) > 0.0005 || Math.abs(p[1] - aimV) > 0.0005)) { aimU = p[0]; aimV = p[1]; s.mouse(0, p[0], p[1], 0); }
		} else if (aimDown) {
			aimDown = false;
			s.mouse(2, aimU, aimV, 0);
		}
	}

	public static void aimScroll(int dir) {
		BrowserSession s = BrowserSession.get();
		if (!Config.get().aimClicks || !s.isOpen() || !isShown()) return;
		double[] p = pickCenter();
		if (p == null) return;
		hoverU = p[0]; hoverV = p[1];
		s.wheel(hoverU, hoverV, dir);
	}

	// ------------------------------------------------------------------------------------------------ placement

	private static Vec3 camera(Minecraft mc) {
		Vec3 cam = CameraPos.get();
		return cam != null ? cam : mc.player.getEyePosition();
	}

	/** Where the screen wants to be: reference camera + forward * distance + right * side + up * height. */
	private static void target(double refX, double refY, double refZ, float headingDeg, Config c, double[] out) {
		double r = Math.toRadians(headingDeg);
		double fx = -Math.sin(r), fz = Math.cos(r);       // forward
		double rx = -Math.cos(r), rz = -Math.sin(r);      // right
		out[0] = refX + fx * c.worldDistance + rx * c.worldSide;
		out[1] = refY + c.worldHeight;
		out[2] = refZ + fz * c.worldDistance + rz * c.worldSide;
	}

	private static final double[] TMP = new double[3];

	private static void snapToFront(Minecraft mc, Vec3 cam, Config c) {
		yaw = targetYaw = mc.player.getYRot();
		target(cam.x, cam.y, cam.z, yaw, c, TMP);
		px = TMP[0]; py = TMP[1]; pz = TMP[2];
		placed = true;
	}

	private static float wrap(float a) { a %= 360f; if (a > 180f) a -= 360f; if (a < -180f) a += 360f; return a; }
	private static float easeOutBack(float t) { float s = 1.70158f; t -= 1f; return 1f + (s + 1f) * t * t * t + s * t * t; }
	private static float smooth(float t) { t = Math.max(0f, Math.min(1f, t)); return t * t * (3f - 2f * t); }

	// ------------------------------------------------------------------------------------------------ render

	/** The "text" render type, or its see-through twin (no depth test: visible through blocks). */
	private static RenderType type(ResourceLocation tex, boolean see) {
		return see ? RenderType.textSeeThrough(tex) : RenderType.text(tex);
	}

	/** Called every frame from the level renderer. */
	public static void render(PoseStack pose, MultiBufferSource out) {
		long now = System.nanoTime();
		if (now - lastNs < 500_000L) return;                                // the event may fire twice per frame
		float dt = lastNs == 0 ? 0.016f : Math.min(0.1f, (now - lastNs) / 1e9f);
		lastNs = now;

		Minecraft mc = Minecraft.getInstance();
		Config c = Config.get();
		BrowserSession s = BrowserSession.get();
		if (mc.player == null || pose == null || out == null) { placed = false; appear = 0; lastPlayer = null; return; }

		boolean want = (c.worldEnabled && s.isOpen()) || Share.get().viewing();
		if (!c.animations) appear = want ? 1f : 0f;
		else appear += (want ? 1f : -1.4f) * dt / 0.7f;                     // fly-in 0.7 s, fly-out a bit faster
		appear = Math.max(0f, Math.min(1f, appear));
		if (appear <= 0f) { if (c.worldFollow) placed = false; return; }

		VideoSurface src;
		if (Share.get().viewing()) {
			src = Share.get().surface();                       // чужой экран из «демки» вместо локального захвата
		} else {
			WindowCaptureBackend win = s.backend();
			if (win == null) return;
			win.touch();
			src = win.surface();
		}

		Vec3 cam = camera(mc);
		float partial = CameraPos.partial();
		rYaw = mc.player.getViewYRot(partial); rPitch = mc.player.getViewXRot(partial);
		rFov = CameraPos.fov(partial);
		rAspect = (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
		boolean newWorld = mc.player != lastPlayer || (placed && c.worldFollow && cam.distanceToSqr(px, py, pz) > TELEPORT_SQ);
		lastPlayer = mc.player;
		if (newWorld) { placed = false; pinned = false; }

		// ---- where is the screen (the sliders are applied here, every frame, in both modes)
		float face;
		if (!placed) snapToFront(mc, cam, c);
		if (c.worldFollow) {
			pinned = false;
			if (!frozen) {
				float camYaw = mc.player.getYRot();
				if (Math.abs(wrap(camYaw - targetYaw)) > TURN_DEAD_ZONE) targetYaw = camYaw;     // you turned away: glide to the new heading
				yaw += wrap(targetYaw - yaw) * (1f - (float) Math.exp(-dt * 4.0));
			}
			target(cam.x, cam.y, cam.z, yaw, c, TMP);
			double k = 1.0 - Math.exp(-dt * 6.0);
			px += (TMP[0] - px) * k; py += (TMP[1] - py) * k; pz += (TMP[2] - pz) * k;
			if (frozen) {
				face = lastFace;
			} else {
				Vec3 to = cam.subtract(px, py, pz);
				face = (float) Math.atan2(to.x, to.z);                                          // always turned towards you
				lastFace = face;
			}
		} else {
			if (!pinned) {                                                                   // loaded in "pinned" mode: pin at the spot in front of you
				pinCx = cam.x; pinCy = cam.y; pinCz = cam.z; pinYaw = yaw;
				Vec3 to = cam.subtract(px, py, pz);
				pinFace = (float) Math.atan2(to.x, to.z);
				pinned = true;
			}
			target(pinCx, pinCy, pinCz, pinYaw, c, TMP);
			double k = 1.0 - Math.exp(-dt * 12.0);
			px += (TMP[0] - px) * k; py += (TMP[1] - py) * k; pz += (TMP[2] - pz) * k;
			face = pinFace;
			lastFace = face;
		}

		// ---- fly-in animation (fly up + grow + fade)
		float a = c.animations ? appear : 1f;
		float grow = c.animations ? 0.45f + 0.55f * easeOutBack(a) : 1f;
		float rise = c.animations ? (1f - a) * -1.8f : 0f;

		// ---- floating: its own switch, independent of the fly-in
		bobK += ((frozen ? 0f : 1f) - bobK) * (1f - (float) Math.exp(-dt * 8.0));
		float fa = c.worldFloat ? c.floatAmp / 100f * bobK : 0f;
		double tt = now / 1.0e9 * (c.floatSpeed / 100.0);
		float bob = (float) Math.sin(tt * 1.3) * (c.worldFollow ? 0.10f : 0.05f) * fa;
		float swayYaw = (float) Math.sin(tt * 0.7) * 0.02f * fa;

		float alpha = Math.min(1f, a * 1.6f) * c.worldOpacity / 100f;

		Tex tex = src.worldTexture();
		if (tex == null) return;                                                             // no frame yet
		float aspect = src.aspect();
		float hw = c.worldSize / 2f * grow, hh = hw / aspect;

		// ---- orientation: facing + yaw offset, then tilt, then roll
		float totalYaw = face + c.worldYaw * DEG + swayYaw;
		float tilt = c.worldTilt * DEG, roll = c.worldRoll * DEG;
		Matrix4f rot = new Matrix4f().rotationY(totalYaw).rotateX(-tilt).rotateZ(roll);
		Matrix3f m3 = new Matrix3f().rotationY(totalYaw).rotateX(-tilt).rotateZ(roll);
		Vector3f vr = m3.transform(new Vector3f(1, 0, 0)), vu = m3.transform(new Vector3f(0, 1, 0)), vn = m3.transform(new Vector3f(0, 0, 1));

		double ox = px, oy = py + rise + bob, oz = pz;
		boolean front = (cam.x - ox) * vn.x + (cam.y - oy) * vn.y + (cam.z - oz) * vn.z >= 0;

		shownNs = now;
		cx = ox; cy = oy; cz = oz; cHw = hw; cHh = hh; cFront = front;
		rX = vr.x; rY = vr.y; rZ = vr.z; uX = vu.x; uY = vu.y; uZ = vu.z; nX = vn.x; nY = vn.y; nZ = vn.z;
		camX = cam.x; camY = cam.y; camZ = cam.z;

		final boolean see = c.worldSeeThrough;
		final int edge = c.worldEdge, frame = c.worldFrame;
		final float fhw = hw, fhh = hh, fAlpha = alpha, fAspect = aspect;
		final float soft = c.edgeSoft / 100f;
		final double tNow = now / 1.0e9;
		final boolean rainbow = c.frameRainbow;
		final int accent = Theme.accent();

		pose.pushPose();
		pose.translate((float) (ox - cam.x), (float) (oy - cam.y), (float) (oz - cam.z));
		pose.mulPose(rot.getNormalizedRotation(new org.joml.Quaternionf()));

		// ---- the picture. Pass 1 (optional): a faint ghost with no depth test, so you still see it behind blocks.
		// Pass 2: the real picture, depth-tested like everything else, so water, clouds and glass blend with it correctly.
		PoseStack.Pose p = pose.last();
		if (see) {
			final float ghost = fAlpha * c.seeThroughAlpha / 100f;
			picture(out.getBuffer(type(tex.id(), true)), p, front, fhw, fhh, fAspect, ghost, edge, soft);
		}
		picture(out.getBuffer(type(tex.id(), false)), p, front, fhw, fhh, fAspect, fAlpha, edge, soft);

		// ---- frame
		if (frame > 0) {
			final float t = Math.max(0.01f, fhw * 2f * c.frameWidth * 0.004f);
			frame(out.getBuffer(type(SolidTexture.get().id(), false)), p, front, frame, fhw, fhh, t, fAlpha, accent, rainbow, tNow);
		}

		// ---- the cursor ring: where a click would land right now
		if (c.worldCursor && now - hoverNs < 200_000_000L) {
			Tex ct = CursorTexture.get();
			final float lx = (float) ((front ? (hoverU * 2 - 1) : (1 - hoverU * 2)) * hw);
			final float ly = (float) ((1 - hoverV * 2) * hh);
			final float rr = Math.max(0.06f, hw * 0.024f);
			final int cc = argb(alpha, 0xFFFFFF);
			VertexConsumer cvc = out.getBuffer(type(ct.id(), false));
			{
				// the ring has its own 0..1 texture, so it is drawn with its own uv (not the picture's mapping)
				float z = front ? 0.03f : -0.03f;
				if (front) {
					cvc.vertex(p.pose(), lx - rr, ly - rr, z).color((cc >> 16) & 255, (cc >> 8) & 255, cc & 255, (cc >>> 24) & 255).uv(0f, 1f).uv2(LIGHT).endVertex();
					cvc.vertex(p.pose(), lx + rr, ly - rr, z).color((cc >> 16) & 255, (cc >> 8) & 255, cc & 255, (cc >>> 24) & 255).uv(1f, 1f).uv2(LIGHT).endVertex();
					cvc.vertex(p.pose(), lx + rr, ly + rr, z).color((cc >> 16) & 255, (cc >> 8) & 255, cc & 255, (cc >>> 24) & 255).uv(1f, 0f).uv2(LIGHT).endVertex();
					cvc.vertex(p.pose(), lx - rr, ly + rr, z).color((cc >> 16) & 255, (cc >> 8) & 255, cc & 255, (cc >>> 24) & 255).uv(0f, 0f).uv2(LIGHT).endVertex();
				} else {
					cvc.vertex(p.pose(), lx + rr, ly - rr, z).color((cc >> 16) & 255, (cc >> 8) & 255, cc & 255, (cc >>> 24) & 255).uv(0f, 1f).uv2(LIGHT).endVertex();
					cvc.vertex(p.pose(), lx - rr, ly - rr, z).color((cc >> 16) & 255, (cc >> 8) & 255, cc & 255, (cc >>> 24) & 255).uv(1f, 1f).uv2(LIGHT).endVertex();
					cvc.vertex(p.pose(), lx - rr, ly + rr, z).color((cc >> 16) & 255, (cc >> 8) & 255, cc & 255, (cc >>> 24) & 255).uv(1f, 0f).uv2(LIGHT).endVertex();
					cvc.vertex(p.pose(), lx + rr, ly + rr, z).color((cc >> 16) & 255, (cc >> 8) & 255, cc & 255, (cc >>> 24) & 255).uv(0f, 0f).uv2(LIGHT).endVertex();
				}
			}
		}
		pose.popPose();
		if (!Share.get().viewing()) crosshair(mc);   // чужой экран: прицел не управляет им
	}

	// ------------------------------------------------------------------------------------------------ geometry helpers

	private static int argb(float alpha, int rgb) { return (Math.max(0, Math.min(255, (int) (alpha * 255))) << 24) | (rgb & 0xFFFFFF); }

	/**
	 * One rectangle x0..x1 / y0..y1 (local screen coordinates) at depth z, with a colour per corner: (x0,y0), (x1,y0), (x1,y1), (x0,y1).
	 * The picture's uv comes from the position on the screen, so partial rectangles (grid cells) sample the right part of the frame.
	 * Seen from behind the winding is reversed and the picture is mirrored, so it still reads left-to-right.
	 */
	private static void quad(VertexConsumer vc, PoseStack.Pose p, boolean front, float hw, float hh,
	                         float x0, float y0, float x1, float y1, float z, int c00, int c10, int c11, int c01) {
		if (front) {
			vert(vc, p, x0, y0, z, hw, hh, true, c00);
			vert(vc, p, x1, y0, z, hw, hh, true, c10);
			vert(vc, p, x1, y1, z, hw, hh, true, c11);
			vert(vc, p, x0, y1, z, hw, hh, true, c01);
		} else {
			vert(vc, p, x1, y0, z, hw, hh, false, c10);
			vert(vc, p, x0, y0, z, hw, hh, false, c00);
			vert(vc, p, x0, y1, z, hw, hh, false, c01);
			vert(vc, p, x1, y1, z, hw, hh, false, c11);
		}
	}

	private static void vert(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float hw, float hh, boolean front, int col) {
		float u = (x / hw + 1f) / 2f, v = (1f - y / hh) / 2f;
		if (!front) u = 1f - u;
		vc.vertex(p.pose(), x, y, z).color((col >> 16) & 255, (col >> 8) & 255, col & 255, (col >>> 24) & 255).uv(u, v).uv2(LIGHT).endVertex();
	}

	/** Flat colour quad (frames). Uses the white texture, uv is irrelevant. */
	private static void flat(VertexConsumer vc, PoseStack.Pose p, boolean front, float x0, float y0, float x1, float y1, int col) {
		if (front) {
			vc.vertex(p.pose(), x0, y0, 0f).color((col >> 16) & 255, (col >> 8) & 255, col & 255, (col >>> 24) & 255).uv(0f, 0f).uv2(LIGHT).endVertex();
			vc.vertex(p.pose(), x1, y0, 0f).color((col >> 16) & 255, (col >> 8) & 255, col & 255, (col >>> 24) & 255).uv(1f, 0f).uv2(LIGHT).endVertex();
			vc.vertex(p.pose(), x1, y1, 0f).color((col >> 16) & 255, (col >> 8) & 255, col & 255, (col >>> 24) & 255).uv(1f, 1f).uv2(LIGHT).endVertex();
			vc.vertex(p.pose(), x0, y1, 0f).color((col >> 16) & 255, (col >> 8) & 255, col & 255, (col >>> 24) & 255).uv(0f, 1f).uv2(LIGHT).endVertex();
		} else {
			vc.vertex(p.pose(), x1, y0, 0f).color((col >> 16) & 255, (col >> 8) & 255, col & 255, (col >>> 24) & 255).uv(0f, 0f).uv2(LIGHT).endVertex();
			vc.vertex(p.pose(), x0, y0, 0f).color((col >> 16) & 255, (col >> 8) & 255, col & 255, (col >>> 24) & 255).uv(1f, 0f).uv2(LIGHT).endVertex();
			vc.vertex(p.pose(), x0, y1, 0f).color((col >> 16) & 255, (col >> 8) & 255, col & 255, (col >>> 24) & 255).uv(1f, 1f).uv2(LIGHT).endVertex();
			vc.vertex(p.pose(), x1, y1, 0f).color((col >> 16) & 255, (col >> 8) & 255, col & 255, (col >>> 24) & 255).uv(0f, 1f).uv2(LIGHT).endVertex();
		}
	}

	private static void ring(VertexConsumer vc, PoseStack.Pose p, boolean front, float hw, float hh, float t, float gap, int col) {
		float x0 = -hw - gap - t, x1 = hw + gap + t, y0 = -hh - gap - t, y1 = hh + gap + t;
		flat(vc, p, front, x0, y0, x1, y0 + t, col);
		flat(vc, p, front, x0, y1 - t, x1, y1, col);
		flat(vc, p, front, x0, y0 + t, x0 + t, y1 - t, col);
		flat(vc, p, front, x1 - t, y0 + t, x1, y1 - t, col);
	}

	private static int hsv(float h, float s, float v) {
		h = h - (float) Math.floor(h);
		int i = (int) (h * 6f); float f = h * 6f - i, q = v * (1 - s * f), t2 = v * (1 - s * (1 - f)), pp = v * (1 - s);
		float r, g, b;
		switch (i % 6) {
			case 0 -> { r = v; g = t2; b = pp; }
			case 1 -> { r = q; g = v; b = pp; }
			case 2 -> { r = pp; g = v; b = t2; }
			case 3 -> { r = pp; g = q; b = v; }
			case 4 -> { r = t2; g = pp; b = v; }
			default -> { r = v; g = pp; b = q; }
		}
		return ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
	}

	private static int darker(int rgb, float k) {
		return ((int) ((rgb >> 16 & 0xFF) * k) << 16) | ((int) ((rgb >> 8 & 0xFF) * k) << 8) | (int) ((rgb & 0xFF) * k);
	}

	private static float smoothstep(float x) { x = Math.max(0f, Math.min(1f, x)); return x * x * (3f - 2f * x); }

	private static void picture(VertexConsumer vc, PoseStack.Pose p, boolean front, float hw, float hh, float aspect, float alpha, int edge, float soft) {
		if (alpha <= 0.003f) return;
		if (edge == 1) smoothEdge(vc, p, front, hw, hh, alpha, soft);
		else if (edge == 2) pixelEdge(vc, p, front, hw, hh, aspect, alpha, soft);
		else { int col = argb(alpha, 0xFFFFFF); quad(vc, p, front, hw, hh, -hw, -hh, hw, hh, 0f, col, col, col, col); }
	}

	/** "Smooth fade": 5 x 5 patches, alpha rises smoothly from the border to the full picture. */
	private static void smoothEdge(VertexConsumer vc, PoseStack.Pose p, boolean front, float hw, float hh, float alpha, float soft) {
		float fv = Math.min(0.45f, Math.max(0.02f, soft * 0.5f));            // fade width as a part of the height
		float fu = Math.min(0.45f, fv * hh / hw);                            // the same width in blocks along x
		float[] bu = { 0f, fu * 0.4f, fu, 1f - fu, 1f - fu * 0.4f, 1f }, bv = { 0f, fv * 0.4f, fv, 1f - fv, 1f - fv * 0.4f, 1f };
		float[] au = new float[6], av = new float[6];
		for (int i = 0; i < 6; i++) { au[i] = smoothstep(Math.min(bu[i], 1f - bu[i]) / fu); av[i] = smoothstep(Math.min(bv[i], 1f - bv[i]) / fv); }
		for (int j = 0; j < 5; j++) for (int i = 0; i < 5; i++) {
			int c00 = argb(alpha * au[i] * av[j], 0xFFFFFF), c10 = argb(alpha * au[i + 1] * av[j], 0xFFFFFF);
			int c11 = argb(alpha * au[i + 1] * av[j + 1], 0xFFFFFF), c01 = argb(alpha * au[i] * av[j + 1], 0xFFFFFF);
			quad(vc, p, front, hw, hh, (bu[i] * 2 - 1) * hw, (bv[j] * 2 - 1) * hh, (bu[i + 1] * 2 - 1) * hw, (bv[j + 1] * 2 - 1) * hh, 0f, c00, c10, c11, c01);
		}
	}

	private static final int[][] BAYER = { { 0, 8, 2, 10 }, { 12, 4, 14, 6 }, { 3, 11, 1, 9 }, { 15, 7, 13, 5 } };

	/** "Pixel fade": the middle is ONE quad; only the border ring is cut into chunky cells that drop out in a dither pattern. */
	private static void pixelEdge(VertexConsumer vc, PoseStack.Pose p, boolean front, float hw, float hh, float aspect, float alpha, float soft) {
		int cols = 32, rows = Math.max(6, Math.round(cols / aspect));
		int ring = Math.max(2, Math.min(Math.min(cols, rows) / 2 - 1, Math.round(soft * cols * 0.5f) + 1));
		int col = argb(alpha, 0xFFFFFF);
		float cw = hw * 2f / cols, ch = hh * 2f / rows;
		quad(vc, p, front, hw, hh, -hw + ring * cw, -hh + ring * ch, hw - ring * cw, hh - ring * ch, 0f, col, col, col, col);
		for (int j = 0; j < rows; j++) {
			for (int i = 0; i < cols; i++) {
				int d = Math.min(Math.min(i, cols - 1 - i), Math.min(j, rows - 1 - j));
				if (d >= ring) { i = cols - 1 - ring; continue; }              // jump over the middle of this row
				if ((BAYER[j & 3][i & 3] + 0.5f) / 16f >= (d + 0.5f) / ring) continue;
				quad(vc, p, front, hw, hh, -hw + i * cw, -hh + j * ch, -hw + (i + 1) * cw, -hh + (j + 1) * ch, 0f, col, col, col, col);
			}
		}
	}

	/** Frames: 1 solid, 2 neon glow, 3 pixel blocks, 4 double line. Drawn just outside the picture. */
	private static void frame(VertexConsumer vc, PoseStack.Pose p, boolean front, int style, float hw, float hh, float t,
	                          float alpha, int accent, boolean rainbow, double time) {
		int base = accent & 0xFFFFFF;
		if (rainbow) base = hsv((float) (time * 0.15), 0.75f, 1f);
		switch (style) {
			case 1 -> ring(vc, p, front, hw, hh, t, 0f, argb(alpha, base));
			case 2 -> {
				float pulse = 0.85f + 0.15f * (float) Math.sin(time * 2.5);
				float core = t * 0.45f;                                                // glow rings start where the white line ends: nothing overlaps, so nothing flickers
				for (int i = 4; i >= 1; i--) ring(vc, p, front, hw, hh, t * 0.9f, core + t * (i - 1) * 0.9f, argb(alpha * 0.16f * (5 - i) * pulse, base));
				ring(vc, p, front, hw, hh, core, 0f, argb(alpha, 0xFFFFFF));
			}
			case 3 -> {
				float s = t * 1.3f;
				int nx = Math.max(2, Math.round(hw * 2f / s)), ny = Math.max(2, Math.round(hh * 2f / s));
				float sx = hw * 2f / nx, sy = hh * 2f / ny;
				int idx = 0;
				for (int i = -1; i <= nx; i++, idx++) {                                   // top and bottom rows, corners stepped
					if (i == -1 || i == nx) continue;
					float x0 = -hw + i * sx;
					int c = argb(alpha, rainbow ? hsv((float) (time * 0.15 + idx * 0.03), 0.75f, 1f) : ((i & 1) == 0 ? base : darker(base, 0.6f)));
					flat(vc, p, front, x0, hh, x0 + sx, hh + sy, c);
					flat(vc, p, front, x0, -hh - sy, x0 + sx, -hh, c);
					if (i % 3 == 1) {
						int st = argb(alpha * 0.8f, darker(base, 0.6f));
						flat(vc, p, front, x0, hh + sy, x0 + sx, hh + 2 * sy, st);
						flat(vc, p, front, x0, -hh - 2 * sy, x0 + sx, -hh - sy, st);
					}
				}
				for (int j = 0; j < ny; j++, idx++) {                                      // left and right columns
					float y0 = -hh + j * sy;
					int c = argb(alpha, rainbow ? hsv((float) (time * 0.15 + idx * 0.03), 0.75f, 1f) : ((j & 1) == 0 ? darker(base, 0.6f) : base));
					flat(vc, p, front, -hw - sx, y0, -hw, y0 + sy, c);
					flat(vc, p, front, hw, y0, hw + sx, y0 + sy, c);
					if (j % 3 == 1) {
						int st = argb(alpha * 0.8f, darker(base, 0.6f));
						flat(vc, p, front, -hw - 2 * sx, y0, -hw - sx, y0 + sy, st);
						flat(vc, p, front, hw + sx, y0, hw + 2 * sx, y0 + sy, st);
					}
				}
			}
			case 4 -> {
				ring(vc, p, front, hw, hh, t * 0.5f, 0f, argb(alpha, base));
				ring(vc, p, front, hw, hh, t * 0.5f, t * 1.2f, argb(alpha * 0.75f, base));
			}
			default -> { }
		}
	}
}
