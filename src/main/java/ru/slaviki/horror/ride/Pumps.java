package ru.slaviki.horror.ride;

import java.util.List;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class Pumps {
	private static final int CAPACITY = 600;
	public static final Block BLOCK = Registry.register(BuiltInRegistries.BLOCK, RideInit.id("pump"),
			new Pump(BlockBehaviour.Properties.of().strength(3).noOcclusion()));
	public static final BlockEntityType<Meter> TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, RideInit.id("pump"),
			FabricBlockEntityTypeBuilder.create(Meter::new, BLOCK).build());
	public static final AttachmentType<GlobalPos> NOZZLE = AttachmentRegistry.create(RideInit.id("nozzle"),
			b -> b.syncWith(GlobalPos.STREAM_CODEC, AttachmentSyncPredicate.all()));
	private static final AttachmentType<Long> LAST = AttachmentRegistry.create(RideInit.id("pour"));

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (var p : server.getPlayerList().getPlayers()) {
				GlobalPos pump = p.getAttached(NOZZLE);
				if (pump != null && (!p.isAlive() || p.isPassenger() || p.isSpectator() || !valid(p, pump))) {
					p.removeAttached(NOZZLE);
				}
			}
		});
	}

	private static boolean valid(Player p, GlobalPos pump) {
		return p.level().dimension().equals(pump.dimension()) && pump.pos().closerToCenterThan(p.position(), 8.001)
				&& p.level().getBlockState(pump.pos()).is(BLOCK);
	}

	public static boolean hasSupply(Player p) {
		return p.getMainHandItem().is(RideInit.ITEMS.get("canister")) || p.hasAttached(NOZZLE);
	}

	/** Прибавляет литры, возвращает новый остаток. */
	public static float fill(Level level, BlockPos pos, double litres) {
		if (level.isClientSide || !(level.getBlockEntity(pos) instanceof Meter meter)) return 0;
		meter.stock = Math.clamp(meter.stock + Math.round(Math.clamp(litres, 0, 60) * 10), 0, CAPACITY);
		meter.sync();
		return meter.stock / 10f;
	}

	public static float fill(Level level, BlockPos pos) {
		return fill(level, pos, 400);
	}

	public static String litres(int tenths) {
		return tenths / 10 + "." + tenths % 10;
	}

	static void pour(ServerPlayer p, int id) {
		ServerLevel level = p.serverLevel();
		long now = level.getGameTime(), last = p.getAttachedOrElse(LAST, -100L);
		if (now == last || p.isPassenger() || !hasSupply(p) || !(level.getEntity(id) instanceof Vehicle v)
				|| v.engine() || v.kind == Vehicles.Kind.SLED || !p.canInteractWithEntity(v, 0)) return;
		Vec3 eye = p.getEyePosition(), end = p.pick(p.entityInteractionRange(), 1, false).getLocation();
		Vec3 hit = v.getBoundingBox().clip(eye, end).orElse(null);
		if (hit == null || !v.atCap(hit.subtract(v.position()))) return;
		p.setAttached(LAST, now);
		GlobalPos pump = p.getAttached(NOZZLE);
		int amount;
		if (pump != null) {
			if (!valid(p, pump) || !(level.getBlockEntity(pump.pos()) instanceof Meter meter)) return;
			amount = Math.min(meter.stock, 3);
			meter.stock -= amount;
			meter.sold += amount;
			if (amount > 0) meter.sync();
		} else {
			ItemStack can = p.getMainHandItem();
			int left = Canister.amount(can);
			amount = Math.min(2, left);
			if (amount > 0) CustomData.update(DataComponents.CUSTOM_DATA, can, tag -> tag.putInt("Gas", left - amount));
		}
		if (amount == 0) {
			if (now % 10 == 0) p.displayClientMessage(Component.translatable("ride.dry"), true);
			return;
		}
		if (now - last > 2) v.play("cap", .85f, 1);
		if (now % 7 == 0) v.play("pump_flow", .6f, 1);
		if (v.fuel() + amount / 10f > Vehicle.TANK) {
			level.sendParticles(ParticleTypes.SQUID_INK, hit.x, v.getY() + .04, hit.z, 4, .2, .01, .2, 0);
		}
		v.setFuel(v.fuel() + amount / 10.);
		Vec3 hand = eye.add(0, -.33, 0).add(p.getLookAngle().scale(.42));
		for (int i = 1; i <= 4; i++) {
			Vec3 at = hand.lerp(hit, i * .2);
			level.sendParticles(ParticleTypes.DRIPPING_HONEY, at.x, at.y, at.z, 1, .01, .01, .01, 0);
		}
	}

	static final class Canister extends Item {
		Canister() {
			super(new Properties().stacksTo(1));
		}

		static int amount(ItemStack stack) {
			var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
			return tag.contains("Gas") ? Math.clamp(tag.getInt("Gas"), 0, 200) : 200;
		}

		@Override public boolean isBarVisible(ItemStack stack) { return true; }
		@Override public int getBarWidth(ItemStack stack) { return Math.round(amount(stack) * 13 / 200f); }
		@Override public int getBarColor(ItemStack stack) { return 0xe5aa42; }
		@Override public boolean allowComponentsUpdateAnimation(Player p, InteractionHand hand, ItemStack a, ItemStack b) { return false; }

		@Override
		public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
			lines.add(Component.translatable("ride.litres", litres(amount(stack)), 20));
		}
	}

	static final class Pump extends BaseEntityBlock {
		private static final MapCodec<Pump> CODEC = simpleCodec(Pump::new);

		Pump(Properties properties) {
			super(properties);
		}

		@Override protected MapCodec<Pump> codec() { return CODEC; }
		@Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Meter(pos, state); }
		@Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player p, BlockHitResult hit) {
			if (!level.isClientSide && !p.isSpectator() && level.getBlockEntity(pos) instanceof Meter meter) {
				ItemStack can = p.getMainHandItem();
				if (p.hasAttached(NOZZLE)) p.removeAttached(NOZZLE);
				else if (can.is(RideInit.ITEMS.get("canister")) && Canister.amount(can) < 200) {
					// пустую канистру наливаем прямо из колонки
					int amount = Math.min(meter.stock, 200 - Canister.amount(can)), full = Canister.amount(can) + amount;
					CustomData.update(DataComponents.CUSTOM_DATA, can, tag -> tag.putInt("Gas", full));
					meter.stock -= amount;
					meter.sold = amount;
					meter.sync();
					p.displayClientMessage(Component.translatable("ride.litres", litres(full), 20), true);
					level.playSound(null, pos, RideInit.sound("pump_flow"), SoundSource.BLOCKS, 1, 1);
					return InteractionResult.SUCCESS;
				} else {
					for (var other : level.players()) {
						if (GlobalPos.of(level.dimension(), pos).equals(other.getAttached(NOZZLE))) return InteractionResult.FAIL;
					}
					p.setAttached(NOZZLE, GlobalPos.of(level.dimension(), pos));
					meter.sold = 0;
					meter.sync();
				}
				p.displayClientMessage(Component.translatable("ride.litres", litres(meter.stock), 60), true);
				level.playSound(null, pos, RideInit.sound("pump_take"), SoundSource.BLOCKS, 1, 1);
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
	}

	public static final class Meter extends BlockEntity {
		private int stock = CAPACITY, sold;

		Meter(BlockPos pos, BlockState state) {
			super(TYPE, pos, state);
		}

		public String reading() { return litres(sold); }

		void sync() {
			setChanged();
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		}

		@Override
		protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
			super.saveAdditional(tag, lookup);
			tag.putInt("Stock", stock);
			tag.putBoolean("Capped", true);
			tag.putInt("Sold", sold);
		}

		@Override
		protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
			super.loadAdditional(tag, lookup);
			stock = tag.contains("Stock") ? tag.getInt("Stock") : CAPACITY;
			if (!tag.getBoolean("Capped")) {
				stock = Math.clamp(stock, 0, CAPACITY);
				setChanged();
			}
			sold = tag.getInt("Sold");
		}

		// запас уезжает вместе со снятой колонкой, иначе переставил - и снова полная
		@Override
		protected void collectImplicitComponents(DataComponentMap.Builder builder) {
			super.collectImplicitComponents(builder);
			var tag = new CompoundTag();
			tag.putInt("Stock", stock);
			tag.putBoolean("Capped", true);
			builder.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		}

		@Override
		protected void applyImplicitComponents(DataComponentInput input) {
			super.applyImplicitComponents(input);
			var tag = input.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
			if (tag.contains("Stock")) stock = Math.clamp(tag.getInt("Stock"), 0, CAPACITY);
		}

		@Override public CompoundTag getUpdateTag(HolderLookup.Provider lookup) { return saveWithoutMetadata(lookup); }
		@Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
	}
}
