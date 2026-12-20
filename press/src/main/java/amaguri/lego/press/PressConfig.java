package amaguri.lego.press;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;

/** 設定 config/legobuild/press.json（ブロック 1 個が何単位か）。 */
public final class PressConfig {
	private PressConfig() {}

	public static final int DEFAULT_UNITS = 24;
	public static final int MIN_UNITS = 1;
	public static final int MAX_UNITS = 1000;

	private static volatile int unitsPerBlock = DEFAULT_UNITS;

	public static int unitsPerBlock() {
		return unitsPerBlock;
	}

	/** テストや設定の読み込み用。範囲に丸める。 */
	public static void setUnitsPerBlock(int v) {
		unitsPerBlock = Math.max(MIN_UNITS, Math.min(MAX_UNITS, v));
	}

	public static void load() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("legobuild").resolve("press.json");
		try {
			if (!Files.exists(file)) {
				Files.createDirectories(file.getParent());
				Files.writeString(file, "{\n  \"unitsPerBlock\": " + DEFAULT_UNITS + "\n}\n", StandardCharsets.UTF_8);
				setUnitsPerBlock(DEFAULT_UNITS);
				return;
			}
			String text = Files.readString(file, StandardCharsets.UTF_8);
			Matcher m = Pattern.compile("\"unitsPerBlock\"\\s*:\\s*(-?\\d+)").matcher(text);
			if (m.find()) {
				long v = Long.parseLong(m.group(1));
				setUnitsPerBlock((int) Math.max(MIN_UNITS, Math.min(MAX_UNITS, v)));
			} else {
				setUnitsPerBlock(DEFAULT_UNITS);
			}
		} catch (IOException | NumberFormatException e) {
			setUnitsPerBlock(DEFAULT_UNITS);
		}
	}
}
