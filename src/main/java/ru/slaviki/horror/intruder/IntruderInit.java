package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.api.Threats;

public final class IntruderInit {
	/** Для блоков он всегда ростом 2: выше поднимается, только когда над головой свободно, см. Intruder.posture */
	public static final EntityType<Intruder> TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE,
			ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "intruder"),
			EntityType.Builder.of(Intruder::new, MobCategory.MISC).sized(.6f, 1.95f).clientTrackingRange(10).updateInterval(1)
					.fireImmune().noSave().noSummon().build("intruder"));

	public static final net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> DAMAGE = net.minecraft.resources.ResourceKey.create(
			net.minecraft.core.registries.Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "intruder"));

	private IntruderInit() {
	}

	public static void init() {
		FabricDefaultAttributeRegistry.register(TYPE, Intruder.attributes());
		IntruderSounds.init();
		Props.init();
		Grab.init();
		Flicker.init();
		Veils.init();
		Trial.init();
		Crossed.init();
		ru.slaviki.horror.fall.Down.init();
		Director.init();
		ru.slaviki.horror.night.Storm.init();
		Threats.register(TYPE, new Threats.Threat(30, true));
		Noise.listen(new Noise.Listener() {
			@Override
			public void heard(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, net.minecraft.world.entity.player.Player source, double loudness) {
				heard(level, at, source, loudness, Noise.Kind.OTHER);
			}

			@Override
			public void heard(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, net.minecraft.world.entity.player.Player source, double loudness, Noise.Kind kind) {
					if (source instanceof net.minecraft.server.level.ServerPlayer player && loudness >= Stage.LOUD) {
						Memory.of(level).person(player).loudAt = level.getGameTime();
					}
					Intruder body = Director.current() == null ? null : Director.current().body();
					if (body != null && body.level() == level) {
						body.senses().heard(at, source, loudness, kind);
					}
			}
		});
		if (!ru.slaviki.horror.Debug.ON) {
			return;
		}
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
			var root = Commands.literal("intruder").requires(source -> source.hasPermission(2))
					.executes(context -> {
						var player = context.getSource().getPlayerOrException();
						say(context.getSource(), Director.of(context.getSource().getServer()).report(player));
						return 1;
					})
					.then(Commands.literal("off").executes(context -> {
						Director.of(context.getSource().getServer()).dismiss();
						return 1;
					}));
			root.then(Commands.literal("cost").executes(context -> {
				say(context.getSource(), Budget.report());
				return 1;
			}));
			root.then(Commands.literal("uncanny").executes(context -> {
				var player = context.getSource().getPlayerOrException();
				boolean ok = UncannyCam.trigger(player, ru.slaviki.horror.gear.Watch.camera(player));
				say(context.getSource(), ok ? "uncanny запущен" : "не нашлось места для uncanny");
				return ok ? 1 : 0;
			}));
			var weather = Commands.literal("weather");
			for (ru.slaviki.horror.night.Weather.Kind kind : ru.slaviki.horror.night.Weather.Kind.values()) {
				weather.then(Commands.literal(kind.name().toLowerCase(java.util.Locale.ROOT)).executes(context -> {
					ru.slaviki.horror.night.Storm.show(context.getSource().getServer().overworld(), kind);
					return 1;
				}));
			}
			root.then(weather);
			for (String trick : Trick.ALL.stream().map(Trick::id).toList()) {
				root.then(Commands.literal(trick).executes(context -> {
					String problem = Director.of(context.getSource().getServer()).play(trick, context.getSource().getPlayerOrException(), true);
					say(context.getSource(), problem == null ? "идёт" : "не вышло: " + problem);
					return problem == null ? 1 : 0;
				}));
			}
			dispatcher.register(root);
		});
	}

	private static void say(CommandSourceStack source, String text) {
		source.sendSuccess(() -> Component.literal("[Intruder] " + text), false);
	}
}
