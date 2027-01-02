package ru.slaviki.horror.ride;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import ru.slaviki.horror.api.Noise;

public final class Still extends BaseEntityBlock {
	private static final DirectionProperty FACE = BlockStateProperties.HORIZONTAL_FACING;
	private static final IntegerProperty PART = IntegerProperty.create("part", 0, 3);
	private static final BooleanProperty LIT = BlockStateProperties.LIT, CAN = BooleanProperty.create("can"),
			SHUT = BooleanProperty.create("shut");
	private static final MapCodec<Still> CODEC = simpleCodec(Still::new);
	public static final Still BLOCK = Registry.register(BuiltInRegistries.BLOCK, RideInit.id("still"),
			new Still(Properties.of().strength(3).noOcclusion().lightLevel(s -> s.getValue(LIT) ? 9 : 0)));
	static final BlockEntityType<Boiler> TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, RideInit.id("still"),
			FabricBlockEntityTypeBuilder.create(Boiler::new, BLOCK).build());

	static void init() {
		RideInit.ITEMS.put("still", new BlockItem(BLOCK, new Item.Properties()));
	}

	private Still(Properties props) {
		super(props);
		registerDefaultState(partState(Direction.SOUTH, 0));
	}

	public static BlockState part(Direction face, int part) { return BLOCK.partState(face, part); }

	private BlockState partState(Direction face, int part) {
		return defaultBlockState().setValue(FACE, face).setValue(PART, part).setValue(LIT, false).setValue(CAN, false).setValue(SHUT, false);
	}

	@Override protected MapCodec<Still> codec() { return CODEC; }
	@Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
	@Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACE, PART, LIT, CAN, SHUT); }
	@Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACE, r.rotate(s.getValue(FACE))); }

	private static BlockPos offset(BlockPos pos, Direction face, int part, int sign) {
		return pos.relative(face.getCounterClockWise(), sign * (part % 2)).above(sign * (part / 2));
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction face = ctx.getHorizontalDirection().getOpposite();
		for (int i = 1; i < 4; i++) {
			BlockPos at = offset(ctx.getClickedPos(), face, i, 1);
			if (!ctx.getLevel().isInWorldBounds(at) || !ctx.getLevel().getBlockState(at).canBeReplaced(ctx)
					|| !ctx.getLevel().isUnobstructed(part(face, i), at, net.minecraft.world.phys.shapes.CollisionContext.empty())) return null;
		}
		return part(face, 0);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity who, ItemStack item) {
		Direction face = state.getValue(FACE);
		for (int i = 1; i < 4; i++) level.setBlockAndUpdate(offset(pos, face, i, 1), part(face, i));
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
		if (!next.is(this) && !level.isClientSide) {
			var face = state.getValue(FACE);
			var root = offset(pos, face, state.getValue(PART), -1);
			if (level.getBlockEntity(pos) instanceof Boiler boiler && !boiler.can.isEmpty()) {
				Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, boiler.can);
				boiler.can = ItemStack.EMPTY;
			}
			for (int i = 0; i < 4; i++) {
				var at = offset(root, face, i, 1);
				var other = level.getBlockState(at);
				if (other.is(this) && other.getValue(FACE) == face && other.getValue(PART) == i) level.removeBlock(at, false);
			}
		}
		super.onRemove(state, level, pos, next, moved);
	}

	/** Клетка крана у аппарата, которому принадлежит pos; null - это не он или аппарат разобран */
	private static BlockPos tap(Level level, BlockPos pos) {
		var state = level.getBlockState(pos);
		if (!state.is(BLOCK)) return null;
		Direction face = state.getValue(FACE);
		BlockPos tap = offset(offset(pos, face, state.getValue(PART), -1), face, 1, 1);
		var side = level.getBlockState(tap);
		return side.is(BLOCK) && side.getValue(PART) == 1 && side.getValue(FACE) == face ? tap : null;
	}

	/** Закрыт ли кран */
	public static boolean shut(Level level, BlockPos pos) {
		BlockPos tap = tap(level, pos);
		return tap != null && level.getBlockState(tap).getValue(SHUT);
	}

	/** Закрыть или открыть кран. Закрытый копит бензин в баке аппарата: ничего не пропадает, но канистра пуста. true - повернулся */
	public static boolean turn(Level level, BlockPos pos, boolean shut) {
		BlockPos tap = tap(level, pos);
		if (tap == null || level.getBlockState(tap).getValue(SHUT) == shut) return false;
		level.setBlockAndUpdate(tap, level.getBlockState(tap).setValue(SHUT, shut));
		level.playSound(null, tap, RideInit.sound("handle"), SoundSource.BLOCKS, .7f, shut ? .8f : 1.1f);
		return true;
	}

	@Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return state.getValue(PART) == 0 ? new Boiler(pos, state) : null;
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide || !state.getValue(LIT) ? null : createTickerHelper(type, TYPE,
				(world, pos, s, boiler) -> boiler.tick((ServerLevel)world));
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player p, BlockHitResult hit) {
		if (!level.isClientSide && !p.isSpectator()
				&& level.getBlockEntity(offset(pos, s.getValue(FACE), s.getValue(PART), -1)) instanceof Boiler boiler)
			boiler.use(p, s.getValue(PART) == 1);
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	static final class Boiler extends BlockEntity {
		private int coal, charcoal, water, tank, elapsed, charge;
		private long embers, last;
		private ItemStack can = ItemStack.EMPTY;

		Boiler(BlockPos pos, BlockState state) { super(TYPE, pos, state); }

		private void update(boolean lit) {
			var state = getBlockState();
			if (state.getValue(LIT) != lit) level.setBlockAndUpdate(worldPosition, state.setValue(LIT, lit));
			var tap = offset(worldPosition, state.getValue(FACE), 1, 1);
			var side = level.getBlockState(tap);
			if (side.is(BLOCK) && side.getValue(CAN) == can.isEmpty()) level.setBlockAndUpdate(tap, side.setValue(CAN, !can.isEmpty()));
			setChanged();
		}

		private int fill(ItemStack stack, int supply) {
			if (stack.isEmpty()) return supply;
			int gas = Pumps.Canister.amount(stack), add = Math.min(200 - gas, supply);
			if (add > 0) CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> t.putInt("Gas", gas + add));
			return supply - add;
		}

		void use(Player p, boolean tap) {
			ItemStack hand = p.getMainHandItem();
			long now = level.getGameTime();
			boolean lit = getBlockState().getValue(LIT);
			if (shut() && (tap || hand.is(RideInit.ITEMS.get("canister")))) {
				if (tap) turn(level, worldPosition, false);
				p.displayClientMessage(Component.translatable(tap ? "ride.still_open" : "ride.still_shut"), true);
				return;
			}
			if (hand.is(Items.COAL) || hand.is(Items.CHARCOAL)) {
				int n = Math.min(hand.getCount(), 32 - coal - (charge >= 4 ? 1 : 0));
				coal += n;
				if (hand.is(Items.CHARCOAL)) charcoal += n;
				hand.consume(n, p);
			} else if (hand.is(Items.WATER_BUCKET) && water == 0) {
				water = 400;
				if (!p.hasInfiniteMaterials()) p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
				level.playSound(null, worldPosition, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, .8f, 1);
			} else if (hand.is(RideInit.ITEMS.get("canister"))) {
				int before = tank;
				tank = fill(hand, tank);
				if (tank < before) level.playSound(null, worldPosition, RideInit.sound("pump_flow"), SoundSource.BLOCKS, .8f, 1);
				if (tap && can.isEmpty() && Pumps.Canister.amount(hand) < 200) can = hand.split(1);
			} else if (hand.isEmpty() && tap && !can.isEmpty()) {
				p.getInventory().placeItemBackInInventory(can);
				can = ItemStack.EMPTY;
			} else if (!lit && ready() && (hand.is(Items.FLINT_AND_STEEL) || hand.isEmpty() && now < embers)) {
				if (!hand.isEmpty()) hand.hurtAndBreak(1, p, EquipmentSlot.MAINHAND);
				level.playSound(null, worldPosition, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS);
				last = now;
				lit = true;
			}
			update(lit);
			p.displayClientMessage(Component.translatable("ride.still", coal + (charge >= 4 ? 1 : 0), water > 0 ? "+" : "-", Pumps.litres(tank),
					can.isEmpty() ? "-" : Pumps.litres(Pumps.Canister.amount(can))), true);
		}

		private boolean ready() { return (coal > 0 || charge >= 4) && water > 0 && (tank < 400 || !shut() && !can.isEmpty() && Pumps.Canister.amount(can) < 200); }

		private boolean shut() { return level != null && Still.shut(level, worldPosition); }

		void tick(ServerLevel world) {
			long now = world.getGameTime();
			if (now % 40 == 0) {
				Noise.make(world, worldPosition.getCenter(), null, 40);
				world.playSound(null, worldPosition, SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, .65f, .65f);
			}
			if (now % 6 == 0) world.sendParticles(ParticleTypes.SMOKE, worldPosition.getX() + .5, worldPosition.getY() + 2,
					worldPosition.getZ() + .5, 2, .08, .04, .08, .025);
			int ticks = (int)Math.clamp(now - last, 0, 7200);
			last = now;
			advance(ticks);
			if (!ready()) {
				embers = now + 1200;
				update(false);
			}
			setChanged();
		}

		void advance(int ticks) {
			if (!getBlockState().getValue(LIT)) return;
			elapsed += ticks;
			boolean shut = shut();
			while (elapsed >= 18 && ready()) {
				elapsed -= 18;
				tank += shut ? 1 : fill(can, 1);
				water--;
				// В одной десятой литра четыре доли, остаток пойдёт в следующую закладку.
				if (charge < 4) {
					if (coal == charcoal) {
						charcoal--;
						charge += 25;
					} else charge += 50;
					coal--;
				}
				charge -= 4;
			}
			if (!ready()) elapsed = 0;
		}

		@Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider lookup) {
			super.saveAdditional(t, lookup);
			t.putInt("Coal", coal);
			t.putInt("Charcoal", charcoal);
			t.putInt("Water", water);
			t.putInt("Tank", tank);
			t.putInt("Elapsed", elapsed);
			t.putInt("Charge", charge);
			t.putLong("Embers", embers);
			t.putLong("Last", last);
			t.put("Can", can.saveOptional(lookup));
		}

		@Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider lookup) {
			super.loadAdditional(t, lookup);
			coal = t.getInt("Coal");
			charcoal = t.getInt("Charcoal");
			water = t.getInt("Water");
			tank = t.getInt("Tank");
			elapsed = t.getInt("Elapsed");
			charge = t.getInt("Charge");
			embers = t.getLong("Embers");
			last = t.getLong("Last");
			can = ItemStack.parseOptional(lookup, t.getCompound("Can"));
		}
	}
}
