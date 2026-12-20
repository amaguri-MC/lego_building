package amaguri.lego.world;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: 「部品を回す」キーで切り替えた向き（true = 90° 回す）。 */
public record RotatePayload(boolean toggle) implements CustomPacketPayload {
	public static final Type<RotatePayload> TYPE = new Type<>(LegoItems.id("rotate"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RotatePayload> CODEC = StreamCodec.of(
			(b, p) -> b.writeBoolean(p.toggle), b -> new RotatePayload(b.readBoolean()));

	@Override
	public Type<RotatePayload> type() {
		return TYPE;
	}
}
