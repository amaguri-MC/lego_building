package amaguri.lego.world;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: 「部品を回す」キーで回した回数（0〜3。90°×回数）。 */
public record RotatePayload(int turns) implements CustomPacketPayload {
	public static final Type<RotatePayload> TYPE = new Type<>(LegoItems.id("rotate"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RotatePayload> CODEC = StreamCodec.of(
			(b, p) -> b.writeVarInt(p.turns & 3), b -> new RotatePayload(b.readVarInt() & 3));

	@Override
	public Type<RotatePayload> type() {
		return TYPE;
	}
}
