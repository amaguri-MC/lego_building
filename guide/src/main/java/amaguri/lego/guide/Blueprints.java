package amaguri.lego.guide;

import amaguri.lego.core.Blueprint;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.SimpleReloadListener;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 設計図の一覧。データパックの data/<ns>/blueprints/*.json（/reload で読み直し）と config/legobuild/blueprints/*.json。
 * 同じ id なら config の方が勝つ。
 */
public final class Blueprints {
	private Blueprints() {}

	private static final Logger LOG = LoggerFactory.getLogger("legobuild/guide");
	private static volatile Map<String, Blueprint> packs = Map.of();
	private static volatile Map<String, Blueprint> config = Map.of();
	/** テストなどがコードで足す設計図。 */
	private static final Map<String, Blueprint> extra = Collections.synchronizedMap(new LinkedHashMap<>());

	static void init() {
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(
				Identifier.fromNamespaceAndPath("legobuild", "blueprints"), new Listener());
	}

	public static Path configDir() {
		return FabricLoader.getInstance().getConfigDir().resolve("legobuild").resolve("blueprints");
	}

	/** id → 設計図（並びは id 順）。 */
	public static Map<String, Blueprint> all() {
		Map<String, Blueprint> m = new TreeMap<>(packs);
		m.putAll(config);
		synchronized (extra) {
			m.putAll(extra);
		}
		return m;
	}

	public static Blueprint get(String id) {
		Blueprint b = extra.get(id);
		if (b != null) return b;
		b = config.get(id);
		return b != null ? b : packs.get(id);
	}

	public static void register(Blueprint bp) {
		extra.put(bp.id(), bp);
	}

	/** config フォルダを読み直す。 */
	public static void reloadConfig() {
		Map<String, Blueprint> m = new TreeMap<>();
		Path dir = configDir();
		try {
			Files.createDirectories(dir);
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.json")) {
				for (Path p : ds) {
					try {
						Blueprint b = Blueprint.read(p);
						m.put(b.id(), b);
					} catch (Exception e) {
						LOG.warn("設計図を読めない: {}: {}", p, e.getMessage());
					}
				}
			}
		} catch (Exception e) {
			LOG.warn("config の設計図フォルダを読めない: {}", e.getMessage());
		}
		config = m;
	}

	private static final class Listener extends SimpleReloadListener<Map<String, Blueprint>> {
		@Override
		protected Map<String, Blueprint> prepare(PreparableReloadListener.SharedState state) {
			Map<String, Blueprint> m = new TreeMap<>();
			Map<Identifier, Resource> found = state.resourceManager().listResources("blueprints", id -> id.getPath().endsWith(".json"));
			for (Map.Entry<Identifier, Resource> e : found.entrySet()) {
				try (InputStream in = e.getValue().open()) {
					Blueprint b = Blueprint.read(in);
					m.put(b.id(), b);
				} catch (Exception ex) {
					LOG.warn("設計図を読めない: {}: {}", e.getKey(), ex.getMessage());
				}
			}
			return m;
		}

		@Override
		protected void apply(Map<String, Blueprint> m, PreparableReloadListener.SharedState state) {
			packs = m;
			reloadConfig();
			LOG.info("設計図を読み込んだ: データパック {} 件、config {} 件", m.size(), config.size());
		}
	}
}
