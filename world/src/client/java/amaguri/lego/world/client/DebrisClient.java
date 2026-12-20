package amaguri.lego.world.client;

import amaguri.lego.core.LegoColor;
import amaguri.lego.core.PieceType;
import amaguri.lego.world.Debris;
import amaguri.lego.world.LegoItems;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.joml.Quaternionf;

/** 崩れた部品の塊を飛ばして描く（クライアントだけの見た目）。 */
public final class DebrisClient {
	private DebrisClient() {}

	/** 1 回の崩れで鳴らすカチャカチャ音の上限。 */
	private static final int MAX_SOUNDS = 18;

	static final class Active {
		final Debris.Chip chip;
		final Debris.Sim sim;
		final int sx, h, sz, argb;
		final Group group;
		double px, py, pz;
		float pangle;
		int age;

		Active(Debris.Chip c, Group g) {
			chip = c;
			group = g;
			sim = new Debris.Sim(c, Debris.halfHeight(c));
			PieceType t = LegoItems.typeByIndex(c.type());
			int w = t == null ? 1 : t.w(), d = t == null ? 1 : t.d();
			sx = c.rot() == 0 ? w : d;
			sz = c.rot() == 0 ? d : w;
			h = t == null ? 1 : t.h();
			LegoColor[] cs = LegoColor.values();
			argb = 0xFF000000 | (c.color() >= 0 && c.color() < cs.length ? cs[c.color()].rgb() : 0xFFFFFF);
			px = sim.x;
			py = sim.y;
			pz = sim.z;
		}
	}

	static final class Group {
		int sounds;
	}

	private static final List<Active> ACTIVE = new ArrayList<>();

	static void add(Debris.Payload p) {
		Group g = new Group();
		for (Debris.Chip c : p.chips()) ACTIVE.add(new Active(c, g));
	}

	/** 今飛んでいる塊の数（テスト用）。 */
	public static int activeCount() {
		return ACTIVE.size();
	}

	static void tick(ClientLevel level) {
		if (ACTIVE.isEmpty()) return;
		for (Iterator<Active> it = ACTIVE.iterator(); it.hasNext(); ) {
			Active a = it.next();
			a.px = a.sim.x;
			a.py = a.sim.y;
			a.pz = a.sim.z;
			a.pangle = a.sim.angle;
			boolean bounced = a.sim.step(level, level.getMinY());
			if (bounced && a.sim.bounces <= 2 && a.group.sounds < MAX_SOUNDS) {
				a.group.sounds++;
				float pitch = 1.3f + level.getRandom().nextFloat() * 0.7f;
				level.playLocalSound(a.sim.x, a.sim.y, a.sim.z,
						level.getRandom().nextBoolean() ? SoundEvents.BAMBOO_WOOD_BUTTON_CLICK_ON : SoundEvents.BAMBOO_WOOD_HIT,
						SoundSource.BLOCKS, 0.45f, pitch, false);
			}
			a.age++;
			if (a.age >= Debris.LIFE) {
				level.addParticle(ParticleTypes.POOF, a.sim.x, a.sim.y, a.sim.z, 0, 0.04, 0);
				it.remove();
			}
		}
	}

	static void clear() {
		ACTIVE.clear();
	}

	/** 描く塊を集める（描画スレッドで、提出する前に呼ぶ）。 */
	record Snap(float x, float y, float z, float ax, float ay, float az, float angle, int sx, int h, int sz, int argb) {}

	static List<Snap> snapshot(double camX, double camY, double camZ, float partial) {
		List<Snap> out = new ArrayList<>(ACTIVE.size());
		for (Active a : ACTIVE) {
			double x = a.px + (a.sim.x - a.px) * partial;
			double y = a.py + (a.sim.y - a.py) * partial;
			double z = a.pz + (a.sim.z - a.pz) * partial;
			float ang = a.pangle + (a.sim.angle - a.pangle) * partial;
			out.add(new Snap((float) (x - camX), (float) (y - camY), (float) (z - camZ),
					a.chip.ax(), a.chip.ay(), a.chip.az(), ang, a.sx, a.h, a.sz, a.argb));
		}
		return out;
	}

	static void emit(List<Snap> snap, com.mojang.blaze3d.vertex.PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer vc) {
		Quaternionf q = new Quaternionf();
		for (Snap s : snap) {
			q.identity().rotateAxis(s.angle(), s.ax(), s.ay(), s.az());
			BoxDraw.piece(vc, pose, s.x(), s.y(), s.z(), q, s.sx(), s.h(), s.sz(), Debris.SCALE, s.argb());
		}
	}

	static Minecraft mc() {
		return Minecraft.getInstance();
	}
}
