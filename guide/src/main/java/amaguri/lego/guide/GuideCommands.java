package amaguri.lego.guide;

import amaguri.lego.core.Blueprint;
import amaguri.lego.core.Piece;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** /lego（誰でも使える）。 */
public final class GuideCommands {
	private GuideCommands() {}

	static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("lego")
				.then(Commands.literal("list").executes(GuideCommands::list))
				.then(Commands.literal("site").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).then(Commands.argument("id", StringArgumentType.word())
						.suggests((c, b) -> SharedSuggestionProvider.suggest(Blueprints.all().keySet(), b))
						.executes(GuideCommands::site)))
				.then(Commands.literal("rotate").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(GuideCommands::rotate))
				.then(Commands.literal("confirm").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(GuideCommands::confirm))
				.then(Commands.literal("cancel").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(GuideCommands::cancel))
				.then(Commands.literal("remove").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(GuideCommands::remove))
				.then(Commands.literal("progress").executes(GuideCommands::progress))
				.then(Commands.literal("materials").executes(GuideCommands::materials))
				.then(Commands.literal("mode").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.executes(GuideCommands::showMode)
						.then(Commands.literal("arrow")
								.executes(GuideCommands::showMode)
								.then(Commands.literal("on").executes(c -> arrow(c, true)))
								.then(Commands.literal("off").executes(c -> arrow(c, false))))));
	}

	private static void ok(CommandContext<CommandSourceStack> c, Component m) {
		c.getSource().sendSuccess(() -> m, false);
	}

	private static int list(CommandContext<CommandSourceStack> c) {
		Map<String, Blueprint> all = Blueprints.all();
		ok(c, Component.translatable("legobuild.guide.list.header", all.size()));
		for (Blueprint b : all.values()) {
			ok(c, Component.translatable("legobuild.guide.list.entry", b.id(), b.name(), b.pieces().size(), b.sizeX(), b.sizeZ(),
					String.format("%.0f", b.sizeY3() / 3.0)));
		}
		return all.size();
	}

	private static int site(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		String id = StringArgumentType.getString(c, "id");
		Blueprint bp = Blueprints.get(id);
		if (bp == null) {
			c.getSource().sendFailure(Component.translatable("legobuild.guide.unknown", id));
			return 0;
		}
		Sites.Candidate cand = Sites.makeCandidate(p, bp);
		SiteGeom g = cand.geom();
		ok(c, Component.translatable("legobuild.guide.site.shown", bp.name(), g.fx(), g.fz(), g.y0()));
		return 1;
	}

	private static int rotate(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		Sites.Candidate cand = Sites.rotateCandidate(p);
		if (cand == null) {
			c.getSource().sendFailure(Component.translatable("legobuild.guide.no_candidate"));
			return 0;
		}
		ok(c, Component.translatable("legobuild.guide.rotate.done", cand.geom().facing() * 90, cand.geom().y0()));
		return 1;
	}

	private static int confirm(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		Sites.Candidate cand = Sites.candidate(p);
		if (cand == null) {
			c.getSource().sendFailure(Component.translatable("legobuild.guide.no_candidate"));
			return 0;
		}
		ServerLevel level = p.level();
		if (!level.dimension().equals(cand.dim())) {
			c.getSource().sendFailure(Component.translatable("legobuild.guide.no_candidate"));
			return 0;
		}
		Site cur = Sites.site(level);
		if (cur != null) {
			c.getSource().sendFailure(Component.translatable("legobuild.guide.confirm.busy", cur.bp.name()));
			return 0;
		}
		Blueprint bp = Blueprints.get(cand.bpId());
		if (bp == null) {
			c.getSource().sendFailure(Component.translatable("legobuild.guide.unknown", cand.bpId()));
			return 0;
		}
		Sites.start(level, bp, cand.geom());
		Sites.cancelCandidate(p);
		ok(c, Component.translatable("legobuild.guide.confirm.start", bp.name()));
		return 1;
	}

	private static int cancel(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		boolean had = Sites.candidate(p) != null;
		Sites.cancelCandidate(p);
		if (!had) {
			c.getSource().sendFailure(Component.translatable("legobuild.guide.no_candidate"));
			return 0;
		}
		ok(c, Component.translatable("legobuild.guide.cancel"));
		return 1;
	}

	private static int remove(CommandContext<CommandSourceStack> c) {
		if (!Sites.remove(c.getSource().getLevel())) {
			c.getSource().sendFailure(Component.translatable("legobuild.guide.no_site"));
			return 0;
		}
		ok(c, Component.translatable("legobuild.guide.remove.done"));
		return 1;
	}

	private static int progress(CommandContext<CommandSourceStack> c) {
		Site s = Sites.site(c.getSource().getLevel());
		if (s == null) {
			c.getSource().sendFailure(Component.translatable("legobuild.guide.no_site"));
			return 0;
		}
		if (s.phase == Site.PHASE_FLATTEN) {
			ok(c, Component.translatable("legobuild.guide.progress.flatten", s.bp.name(), s.flattenPercent));
			return 1;
		}
		int pct = s.total() == 0 ? 100 : s.doneCount() * 100 / s.total();
		ok(c, Component.translatable("legobuild.guide.progress", s.bp.name(), s.doneCount(), s.total(), pct));
		if (s.next() >= s.total()) {
			ok(c, Component.translatable("legobuild.guide.progress.complete"));
		} else {
			Piece n = s.pieces.get(s.next());
			int layer = n.y3() - s.geom.oy3() + 1;
			ok(c, Component.translatable("legobuild.guide.progress.next", s.next() + 1, Names.type(n.type()), Names.color(n.color()),
					layer, Math.max(1, s.bp.sizeY3()), s.leftInLayer()));
		}
		return s.doneCount();
	}

	private static int showMode(CommandContext<CommandSourceStack> c) {
		Site s = Sites.site(c.getSource().getLevel());
		if (s == null) {
			c.getSource().sendFailure(Component.translatable("legobuild.guide.no_site"));
			return 0;
		}
		ok(c, Component.translatable("legobuild.guide.mode.show", Component.translatable(s.arrow ? "legobuild.guide.arrow.on" : "legobuild.guide.arrow.off")));
		return s.arrow ? 1 : 0;
	}

	private static int arrow(CommandContext<CommandSourceStack> c, boolean on) {
		if (!Sites.setArrow(c.getSource().getLevel(), on)) {
			c.getSource().sendFailure(Component.translatable("legobuild.guide.no_site"));
			return 0;
		}
		c.getSource().sendSuccess(() -> Component.translatable("legobuild.guide.mode.arrow_set",
				Component.translatable(on ? "legobuild.guide.arrow.on" : "legobuild.guide.arrow.off")), true);
		return 1;
	}

	private static int materials(CommandContext<CommandSourceStack> c) {
		Site s = Sites.site(c.getSource().getLevel());
		if (s == null) {
			c.getSource().sendFailure(Component.translatable("legobuild.guide.no_site"));
			return 0;
		}
		List<Component> lines = Sites.materials(s);
		ok(c, Component.translatable("legobuild.guide.materials.header", s.total() - s.doneCount(), lines.size()));
		for (Component l : lines) ok(c, l);
		return lines.size();
	}
}
