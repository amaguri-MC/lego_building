package amaguri.lego.world;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 崩れた部品の「飛び散る塊」。サーバーが初速を決めてクライアントへ送り、両方で同じ動きを計算する
 * （クライアントは描画、サーバーはアイテムを出す場所に使う）。
 */
public final class Debris {
	private Debris() {}

	/** 塊が飛んでいる時間（tick）。これが過ぎるとアイテムに戻る。 */
	public static final int LIFE = 30;
	/** 1 回の崩れで出す塊の最大数。 */
	public static final int MAX_CHIPS = 80;
	/** 塊の大きさ（部品の実寸に掛ける）。 */
	public static final float SCALE = 0.6f;
	static final double GRAVITY = 0.06;
	static final double DRAG = 0.98;

	/** 1 個の塊。type は PieceType の番号、color は LegoColor の番号。(ax,ay,az) は回転軸、spin は 1 tick あたりの回転角。 */
	public record Chip(int type, int color, int rot, float x, float y, float z,
			float vx, float vy, float vz, float ax, float ay, float az, float spin) {}

	/** S2C: 崩れた（飛び散る塊の一覧）。 */
	public record Payload(List<Chip> chips) implements CustomPacketPayload {
		public static final Type<Payload> TYPE = new Type<>(LegoItems.id("debris"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.of(Payload::write, Payload::read);

		private static void write(RegistryFriendlyByteBuf b, Payload p) {
			b.writeVarInt(p.chips.size());
			for (Chip c : p.chips) {
				b.writeByte(c.type);
				b.writeByte(c.color);
				b.writeByte(c.rot);
				b.writeFloat(c.x);
				b.writeFloat(c.y);
				b.writeFloat(c.z);
				b.writeFloat(c.vx);
				b.writeFloat(c.vy);
				b.writeFloat(c.vz);
				b.writeFloat(c.ax);
				b.writeFloat(c.ay);
				b.writeFloat(c.az);
				b.writeFloat(c.spin);
			}
		}

		private static Payload read(RegistryFriendlyByteBuf b) {
			int n = Math.min(b.readVarInt(), 4096);
			List<Chip> list = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				list.add(new Chip(b.readByte(), b.readByte(), b.readByte(), b.readFloat(), b.readFloat(), b.readFloat(),
						b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat()));
			}
			return new Payload(list);
		}

		@Override
		public Type<Payload> type() {
			return TYPE;
		}
	}

	/** 動いている塊の状態。 */
	public static final class Sim {
		public double x, y, z, vx, vy, vz;
		public float angle, spin;
		public final double halfH;
		public int bounces;
		public boolean resting;

		public Sim(Chip c, double halfH) {
			x = c.x();
			y = c.y();
			z = c.z();
			vx = c.vx();
			vy = c.vy();
			vz = c.vz();
			spin = c.spin();
			this.halfH = halfH;
		}

		/** 1 tick 進める。地面に当たって跳ねたら true。 */
		public boolean step(BlockGetter level, int minY) {
			if (resting) return false;
			double prevBottom = y - halfH;
			vy -= GRAVITY;
			vx *= DRAG;
			vy *= DRAG;
			vz *= DRAG;
			x += vx;
			y += vy;
			z += vz;
			angle += spin;
			if (y < minY - 16) {
				resting = true;
				return false;
			}
			double bottom = y - halfH;
			if (vy >= 0) return false;
			// 前の底から今の底までに通ったブロックを上から順に見る（速く落ちても突き抜けない）
			int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			for (int by = (int) Math.floor(prevBottom); by >= (int) Math.floor(bottom); by--) {
				m.set(bx, by, bz);
				BlockState s = level.getBlockState(m);
				VoxelShape shape = s.getCollisionShape(level, m);
				if (shape.isEmpty()) continue;
				double top = by + shape.max(Direction.Axis.Y);
				if (bottom < top && prevBottom >= top - 0.5) {
					y = top + halfH;
					vy = -vy * 0.3;
					vx *= 0.55;
					vz *= 0.55;
					spin *= 0.5f;
					bounces++;
					if (Math.abs(vy) < 0.04) {
						vy = 0;
						vx = 0;
						vz = 0;
						spin = 0;
						resting = true;
					}
					return true;
				}
			}
			return false;
		}
	}

	/** 塊の高さの半分（当たり判定用）。 */
	public static double halfHeight(Chip c) {
		amaguri.lego.core.PieceType t = LegoItems.typeByIndex(c.type());
		double h = t == null ? 1.0 / 3 : t.h() / 3.0;
		return h * SCALE / 2 + 0.05;
	}
}
