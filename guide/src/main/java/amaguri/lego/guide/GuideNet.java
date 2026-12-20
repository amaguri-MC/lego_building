package amaguri.lego.guide;

import amaguri.lego.core.LegoColor;
import amaguri.lego.core.Piece;
import amaguri.lego.core.PieceType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * ガイドの通信（すべてサーバー → クライアント）。
 * SitePayload: 建設地の全部（参加・次元の移動・建設地が変わったとき）。ProgressPayload: 以後の差分。
 * CandidatePayload: /lego site の候補（本人だけ）。
 */
public final class GuideNet {
	private GuideNet() {}

	private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String path) {
		return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("legobuild", path));
	}

	/** 部品を ints に詰める（種類の番号, 色の番号, x, y3, z, rot）。 */
	public static int[] pack(Collection<Piece> ps) {
		int[] a = new int[ps.size() * 6];
		int k = 0;
		for (Piece p : ps) {
			a[k++] = PieceType.all().indexOf(p.type());
			a[k++] = p.color().ordinal();
			a[k++] = p.x();
			a[k++] = p.y3();
			a[k++] = p.z();
			a[k++] = p.rot();
		}
		return a;
	}

	public static List<Piece> unpack(int[] a) {
		List<Piece> l = new ArrayList<>(a.length / 6);
		for (int k = 0, id = 0; k + 5 < a.length; k += 6, id++) {
			l.add(new Piece(id, PieceType.all().get(a[k]), LegoColor.values()[a[k + 1]], a[k + 2], a[k + 3], a[k + 4], a[k + 5]));
		}
		return l;
	}

	/** 建設地の全部。pieces は世界の座標（pack 形式）。phase: 0 整地中 / 1 ガイド。 */
	public record SitePayload(String dim, String bpId, String name, int sizeY3, int oy3, int minX, int minZ, int fx, int fz,
			int y0, int phase, int flatten, int buildMode, int[] pieces, long[] done, int[] foreign) implements CustomPacketPayload {
		public static final Type<SitePayload> TYPE = typeOf("guide_site");
		public static final StreamCodec<RegistryFriendlyByteBuf, SitePayload> CODEC = StreamCodec.of(
				(b, p) -> {
					b.writeUtf(p.dim); b.writeUtf(p.bpId); b.writeUtf(p.name);
					b.writeVarInt(p.sizeY3); b.writeVarInt(p.oy3); b.writeVarInt(p.minX); b.writeVarInt(p.minZ);
					b.writeVarInt(p.fx); b.writeVarInt(p.fz); b.writeVarInt(p.y0); b.writeVarInt(p.phase); b.writeVarInt(p.flatten);
					b.writeVarInt(p.buildMode);
					b.writeVarIntArray(p.pieces); b.writeLongArray(p.done); b.writeVarIntArray(p.foreign);
				},
				b -> new SitePayload(b.readUtf(), b.readUtf(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
						b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
						b.readVarIntArray(), b.readLongArray(), b.readVarIntArray()));
		@Override public Type<SitePayload> type() { return TYPE; }
	}

	/** 建設地が無い（消えた）。 */
	public record ClearPayload(String dim) implements CustomPacketPayload {
		public static final Type<ClearPayload> TYPE = typeOf("guide_clear");
		public static final StreamCodec<RegistryFriendlyByteBuf, ClearPayload> CODEC = StreamCodec.of(
				(b, p) -> b.writeUtf(p.dim), b -> new ClearPayload(b.readUtf()));
		@Override public Type<ClearPayload> type() { return TYPE; }
	}

	/** 差分。changes: 番号*2 + 済み(1/0)。hasForeign なら foreign で置き換える。 */
	public record ProgressPayload(String dim, int phase, int flatten, int[] changes, boolean hasForeign, int[] foreign)
			implements CustomPacketPayload {
		public static final Type<ProgressPayload> TYPE = typeOf("guide_progress");
		public static final StreamCodec<RegistryFriendlyByteBuf, ProgressPayload> CODEC = StreamCodec.of(
				(b, p) -> {
					b.writeUtf(p.dim); b.writeVarInt(p.phase); b.writeVarInt(p.flatten);
					b.writeVarIntArray(p.changes); b.writeBoolean(p.hasForeign); b.writeVarIntArray(p.foreign);
				},
				b -> new ProgressPayload(b.readUtf(), b.readVarInt(), b.readVarInt(), b.readVarIntArray(), b.readBoolean(), b.readVarIntArray()));
		@Override public Type<ProgressPayload> type() { return TYPE; }
	}

	/** /lego site の候補。show=false で消す。範囲は足あと（床・帯は SiteGeom の決まりで広げる）。 */
	public record CandidatePayload(boolean show, String dim, String name, int minX, int minZ, int fx, int fz, int y0, int facing,
			int[] pieces) implements CustomPacketPayload {
		public static final Type<CandidatePayload> TYPE = typeOf("guide_candidate");
		public static final StreamCodec<RegistryFriendlyByteBuf, CandidatePayload> CODEC = StreamCodec.of(
				(b, p) -> {
					b.writeBoolean(p.show); b.writeUtf(p.dim); b.writeUtf(p.name);
					b.writeVarInt(p.minX); b.writeVarInt(p.minZ); b.writeVarInt(p.fx); b.writeVarInt(p.fz);
					b.writeVarInt(p.y0); b.writeVarInt(p.facing); b.writeVarIntArray(p.pieces);
				},
				b -> new CandidatePayload(b.readBoolean(), b.readUtf(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
						b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarIntArray()));
		@Override public Type<CandidatePayload> type() { return TYPE; }
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(SitePayload.TYPE, SitePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ClearPayload.TYPE, ClearPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ProgressPayload.TYPE, ProgressPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CandidatePayload.TYPE, CandidatePayload.CODEC);
	}
}
