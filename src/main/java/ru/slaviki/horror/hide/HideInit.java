package ru.slaviki.horror.hide;

import io.netty.buffer.ByteBuf;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.rail.RailInit;
import ru.slaviki.horror.rail.RailSeat;
import ru.slaviki.horror.ride.Vehicle;
import ru.slaviki.horror.track.Tracks;

public final class HideInit implements ModInitializer {
	public static final int LOCKER = 1, TABLE = 2, CRATE = 3, SNOW = 4, BUNK = 5, BAG = 6, CAB = 7;
	private static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("slaviki_hide", name); }
	private static final AttachmentType<Integer> POSE = AttachmentRegistry.create(id("pose"), b -> b.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	private static final AttachmentType<State> STATE = AttachmentRegistry.create(id("state"));

	public record Keys(int bits) implements CustomPacketPayload {
		public static final Type<Keys> TYPE = new Type<>(id("keys"));
		public static final StreamCodec<ByteBuf, Keys> CODEC = ByteBufCodecs.VAR_INT.map(Keys::new, Keys::bits);
		public Type<Keys> type() { return TYPE; }
	}

	private static final class State {
		int keys, breath, dig, clank;
		boolean gasp;
		float yaw;
		boolean free;
		BlockPos block;
		ServerLevel level;
		Vec3 anchor, front;
		Display.BlockDisplay mound;
	}

	private static void register(String name, int kind, Block material) {
		Block block = Registry.register(BuiltInRegistries.BLOCK, id(name), new CoverBlock(kind, material));
		var item = Registry.register(BuiltInRegistries.ITEM, id(name), new BlockItem(block, new Item.Properties()));
		net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(tab -> tab.accept(item));
	}

	public void onInitialize() {
		register("locker", LOCKER, Blocks.IRON_BLOCK);
		register("cloth_table", TABLE, Blocks.SPRUCE_PLANKS);
		register("crate", CRATE, Blocks.SPRUCE_PLANKS);
		PayloadTypeRegistry.playC2S().register(Keys.TYPE, Keys.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Keys.TYPE, (msg, ctx) -> {
			ServerPlayer p = ctx.player();
			if (msg.bits() == 4) { if (bare(p) && !exit(p)) ru.slaviki.horror.home.HomeHiding.leave(p); }
			else state(p).keys = msg.bits() & 3;
		});
		UseBlockCallback.EVENT.register((p, l, hand, hit) -> {
			if (inside(p)) {
				// вещью внутри пользуются, пустая рука вылезает; ставить блоки изнутри нельзя
				if (!bare(p)) return p.getItemInHand(hand).getItem() instanceof BlockItem ? InteractionResult.FAIL : InteractionResult.PASS;
				exit(p);
				return InteractionResult.SUCCESS;
			}
			if (p.isSpectator() || p.isPassenger() || hand != InteractionHand.MAIN_HAND || !p.isShiftKeyDown() || !p.getMainHandItem().isEmpty()) return InteractionResult.PASS;
			BlockPos pos = hit.getBlockPos();
			BlockState b = l.getBlockState(pos);
			int kind = kind(l, pos);
			if (kind == BUNK && Berth.edge(b, hit)) {
				// смотрит не на полку, а под неё: лезет под нижнюю
				pos = pos.below();
				kind = kind(l, pos);
			}
			// на саму полку ложатся через вагон: он сажает, а bunk() прячет
			if (kind == 0 || kind == BUNK) return InteractionResult.PASS;
			if (p instanceof ServerPlayer player) enter(player, pos, b, kind);
			return InteractionResult.SUCCESS;
		});
		UseEntityCallback.EVENT.register((p, l, h, e, hit) -> inside(p) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackBlockCallback.EVENT.register((p, l, h, pos, side) -> inside(p) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackEntityCallback.EVENT.register((p, l, h, e, hit) -> inside(p) ? InteractionResult.FAIL : InteractionResult.PASS);
		ServerTickEvents.END_SERVER_TICK.register(s -> s.getPlayerList().getPlayers().forEach(HideInit::tick));
		ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> s.execute(() -> leave(h.player, true)));
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> s.getPlayerList().getPlayers().forEach(p -> leave(p, true)));
		ServerLivingEntityEvents.AFTER_DEATH.register((e, src) -> { if (e instanceof ServerPlayer p) leave(p, false); });
	}

	private static State state(ServerPlayer p) { return p.getAttachedOrCreate(STATE, State::new); }
	public static int pose(Player p) { return p.getAttachedOrElse(POSE, 0); }
	private static boolean inside(Player p) { return pose(p) != 0 && pose(p) != CAB; }

	public static int kind(BlockState b) {
		if (b.getBlock() instanceof CoverBlock cover) return cover.kind;
		if (b.is(Blocks.SNOW) && b.getValue(SnowLayerBlock.LAYERS) >= 5) return SNOW;
		return 0;
	}

	/** То же, но вместе с местами вагона: полка, место под ней, стеллаж багажного */
	public static int kind(Level level, BlockPos pos) {
		BlockState b = level.getBlockState(pos);
		return b.is(RailInit.HULL) ? Berth.kind(level, pos, b) : kind(b);
	}

	/** Лёг на полку вагона с Shift: с головой под одеяло. Зовёт сам вагон, когда человек уже лежит */
	public static void bunk(ServerPlayer p, BlockPos pos, Vec3 front) {
		State s = state(p);
		if (Hiding.of(p) != null || s.dig > 0 || !(p.getVehicle() instanceof RailSeat seat) || !seat.lying() || Hiding.occupied(p.level(), pos)) return;
		s.block = pos.immutable();
		s.level = p.serverLevel();
		s.anchor = seat.position();
		s.front = front;
		s.free = false;
		s.yaw = p.getYRot();
		hide(p, s, BUNK);
	}

	/** Место в проходе вагона перед полкой или стеллажом; null - это не вагон */
	public static Vec3 front(Level level, BlockPos pos) { return Berth.front(level, pos); }

	/** Обе руки пустые: ПКМ значит «вылезти», а не «взять вещь» */
	public static boolean bare(Player p) { return p.getMainHandItem().isEmpty() && p.getOffhandItem().isEmpty(); }

	private static boolean exit(Player p) {
		if (!inside(p)) return false;
		if (p instanceof ServerPlayer player) leave(player, true);
		return true;
	}

	private static Vec3 free(ServerPlayer p, BlockPos pos, Direction face, boolean single) {
		for (Direction d : new Direction[]{face, face.getClockWise(), face.getCounterClockWise(), face.getOpposite()}) {
			BlockPos foot = pos.relative(d);
			double height = p.level().getBlockState(foot).getCollisionShape(p.level(), foot).isEmpty() ? 0 :
					p.level().getBlockState(foot).getCollisionShape(p.level(), foot).max(Direction.Axis.Y);
			Vec3 at = Vec3.atBottomCenterOf(foot).add(0, height, 0);
			if (height < 1 && (height > 0 || !p.level().getBlockState(foot.below()).getCollisionShape(p.level(), foot.below()).isEmpty())
					&& p.level().noCollision(p, Player.STANDING_DIMENSIONS.makeBoundingBox(at))) return at;
			if (single) break;
		}
		return null;
	}

	private static void enter(ServerPlayer p, BlockPos pos, BlockState b, int kind) {
		State s = state(p);
		if (Hiding.of(p) != null || s.dig > 0 || !pos.closerToCenterThan(p.position(), 3)) return;
		if (b.hasProperty(CoverBlock.TOP) && b.getValue(CoverBlock.TOP)) pos = pos.below();
		Direction face = b.getBlock() instanceof CoverBlock ? b.getValue(CoverBlock.FACING) : p.getDirection().getOpposite();
		ServerLevel level = p.serverLevel();
		if (Hiding.occupied(level, pos)) return;
		if (kind == LOCKER && !level.getBlockState(pos.above()).is(b.getBlock())) return;
		if (kind <= CRATE && level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty()) return;
		s.front = kind == BAG ? Berth.front(level, pos) : free(p, pos, face, kind == TABLE);
		if (s.front == null || kind == BAG && !level.noCollision(p, Player.STANDING_DIMENSIONS.makeBoundingBox(s.front))) return;
		s.block = pos.immutable();
		s.level = level;
		s.anchor = kind == BAG ? Berth.under(level, pos) : Vec3.atBottomCenterOf(pos);
		s.free = false;
		s.yaw = p.getYRot();
		if (kind == SNOW) {
			s.dig = 40;
			s.anchor = p.position();
		} else {
			hide(p, s, kind);
		}
	}

	private static void hide(ServerPlayer p, State s, int kind) {
		p.setAttached(POSE, kind);
		p.setSprinting(false);
		ru.slaviki.horror.crawl.Crawl.set(p, false);
		if (kind <= CRATE) p.setYRot(s.yaw = s.level.getBlockState(s.block).getValue(CoverBlock.FACING).toYRot());
		p.setPose(kind >= SNOW ? Pose.SWIMMING : kind == LOCKER ? Pose.STANDING : Pose.CROUCHING);
		p.refreshDimensions();
		if (kind != BUNK) place(p, s.anchor);
		Hiding.enter(p, new Hiding.Spot(s.block, s.front, kind == TABLE ? .8f : .48f, who -> leave(who, true)));
		Noise.make(s.level, s.anchor, p, kind == LOCKER ? 18 : 7);
	}

	private static void place(ServerPlayer p, Vec3 at) {
		p.setDeltaMovement(Vec3.ZERO);
		p.connection.teleport(at.x, at.y, at.z, p.getYRot(), p.getXRot());
	}

	private static void leave(ServerPlayer p, boolean move) {
		State s = p.getAttached(STATE);
		if (s == null) return;
		s.dig = 0;
		int kind = pose(p);
		if (kind == 0) return;
		p.removeAttached(POSE);
		Hiding.leave(p);
		if (s.mound != null) {
			s.mound.discard();
			s.mound = null;
		}
		p.refreshDimensions();
		if (kind == BUNK && p.getVehicle() instanceof RailSeat) {
			// высадит сам вагон: в проход или на середину купе
			p.stopRiding();
			if (move && p.level() == s.level) Noise.make(s.level, s.front, p, 6);
			return;
		}
		if (kind == CAB || kind == BUNK || !move || p.level() != s.level || p.position().distanceToSqr(s.anchor) > 4) return;
		Vec3 to = s.front;
		if (!s.level.noCollision(p, Player.STANDING_DIMENSIONS.makeBoundingBox(to))) {
			to = free(p, s.block, Direction.NORTH, false);
			if (to == null) {
				for (BlockPos near : BlockPos.withinManhattan(BlockPos.containing(s.front), 3, 2, 3)) {
					Vec3 at = Vec3.atBottomCenterOf(near);
					if (s.level.noCollision(p, Player.STANDING_DIMENSIONS.makeBoundingBox(at)) && !s.level.isEmptyBlock(near.below())) {
						to = at;
						break;
					}
				}
			}
			if (to == null) to = s.front;
		}
		place(p, to);
		Noise.make(s.level, to, p, 6);
	}

	private static void tick(ServerPlayer p) {
		State s = state(p);
		int kind = pose(p);
		if (!p.isAlive() || p.isSpectator() || p.isRemoved()) {
			leave(p, false);
			return;
		}
		if (s.dig > 0) {
			if (s.level != p.level() || p.position().distanceToSqr(s.anchor) > .36 || kind(s.level.getBlockState(s.block)) != SNOW
					|| Hiding.occupied(s.level, s.block) || p.isPassenger() || Hiding.of(p) != null) {
				s.dig = 0;
				return;
			}
			Vec3 at = Vec3.atBottomCenterOf(s.block).add(0, s.level.getBlockState(s.block).getValue(SnowLayerBlock.LAYERS) / 8., 0);
			if (s.dig % 5 == 0) s.level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 6, .3, .2, .3, .02);
			if (--s.dig == 0) {
				Tracks.of(s.level).lay(s.level, p.position(), at, Tracks.Shape.BOOT, .46);
				s.anchor = at.add(0, -.125, 0);
				s.mound = new Prop(s.level, Blocks.SNOW_BLOCK.defaultBlockState(), at.add(-.41, 0, -.41), .82f, .2f, .82f);
				hide(p, s, SNOW);
			}
		} else if (inside(p)) {
			if (p.level() != s.level || p.position().distanceToSqr(s.anchor) > 4
					|| (kind == BUNK ? !(p.getVehicle() instanceof RailSeat seat && seat.lying()) : p.isPassenger())) {
				leave(p, false);
				return;
			}
			if (!p.isShiftKeyDown()) s.free = true;
			if (s.free && p.isShiftKeyDown() || kind(s.level, s.block) != kind || Hiding.of(p) == null
					|| kind == LOCKER && !s.level.getBlockState(s.block.above()).is(s.level.getBlockState(s.block).getBlock())) {
				leave(p, true);
				return;
			}
			double drift = p.position().distanceToSqr(s.anchor);
			if (kind == LOCKER && p.tickCount >= s.clank && (drift > .002 || Math.abs(p.getYRot() - s.yaw) > 15)) {
				s.clank = p.tickCount + 16;
				s.yaw = p.getYRot();
				p.playSound(SoundEvents.IRON_TRAPDOOR_CLOSE, .7f, .8f);
				Noise.make(s.level, s.anchor, p, 22);
			}
			if (drift > .01 && kind != BUNK) place(p, s.anchor);
		} else if ((s.keys & 2) != 0 && p.getVehicle() instanceof Vehicle car && car.kind.cab()) {
			if (kind == CAB && Hiding.of(p) != null && !car.blockPosition().equals(Hiding.of(p).block())) {
				Hiding.enter(p, new Hiding.Spot(car.blockPosition(), car.position(), Hiding.of(p).muffle(), who -> leave(who, false)));
			} else if (kind == 0 && Hiding.of(p) == null) {
				p.setAttached(POSE, CAB);
				p.refreshDimensions();
				Hiding.enter(p, new Hiding.Spot(car.blockPosition(), car.position(), Ties.warm(car) ? .35f : .55f, who -> leave(who, false)));
			}
		} else if (kind == CAB) leave(p, false);

		if (Hiding.of(p) == null || (s.keys & 1) == 0) {
			s.breath = 0;
			if (Hiding.of(p) != null && p.tickCount % 80 == 0) Noise.make(p.serverLevel(), p.position(), p, 4);
		} else if (s.breath < 160 && ++s.breath == 160) {
			for (ServerPlayer other : p.serverLevel().players()) {
				if (other.distanceToSqr(p) <= 36) other.playNotifySound(SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, .65f, .85f);
			}
			s.gasp = true;
			Noise.make(p.serverLevel(), p.position(), p, 6);
			s.gasp = false;
		}
	}

	public static boolean gasping(Player p) {
		State s = p.getAttached(STATE);
		return s != null && s.gasp;
	}

	public static boolean holding(Player p) {
		State s = p.getAttached(STATE);
		return s != null && s.breath > 0 && s.breath < 160;
	}
}
