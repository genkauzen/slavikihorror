package ru.slaviki.horror.home;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.night.Cold;

/** Чай: мелочь, на которой ловится чужой. Вас он греет, а чужой его не пьёт, только держит. */
public final class Tea {
	public static final Item MUG = item("mug", new Mug(new Item.Properties().stacksTo(1)));
	public static final Item TEA = item("tea", new Hot(new Item.Properties().stacksTo(1).craftRemainder(MUG)));
	public static final net.minecraft.world.level.block.Block MUGS = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "mugs"),
			new MugsBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().instabreak().noOcclusion().sound(net.minecraft.world.level.block.SoundType.LANTERN)
					.pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));
	private Tea() {
	}

	private static Item item(String name, Item item) {
		return Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, name), item);
	}

	static void init() {
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(tab -> {
			tab.accept(MUG);
			tab.accept(TEA);
		});
		// протянуть кружку другу. Берут одинаково и друг, и он: разница в том, что будет дальше
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			ItemStack held = player.getItemInHand(hand);
			if (hit != null || player.isSpectator() || !held.is(TEA) || !(entity instanceof Player || entity instanceof Intruder body && body.mimic() != null)) {
				return InteractionResult.PASS;
			}
			if (!level.isClientSide) {
				give((LivingEntity) entity, held.copyWithCount(1));
				held.shrink(1);
				level.playSound(null, entity.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, .4f, .8f);
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		});
	}

	/** В руку, если она пустая. Занята - игроку в сумку, а он освобождает руку сам */
	static void give(LivingEntity who, ItemStack tea) {
		if (who instanceof ServerPlayer friend && !friend.getMainHandItem().isEmpty()) {
			if (!friend.getInventory().add(tea)) {
				friend.drop(tea, false);
			}
			return;
		}
		who.setItemInHand(InteractionHand.MAIN_HAND, tea);
	}

	/** Костёр или топящаяся печь. К печи - присев: иначе откроется она сама */
	private static boolean hot(net.minecraft.world.level.block.state.BlockState state) {
		return CampfireBlock.isLitCampfire(state) || state.getBlock() instanceof net.minecraft.world.level.block.AbstractFurnaceBlock && state.getValue(net.minecraft.world.level.block.AbstractFurnaceBlock.LIT);
	}

	private static InteractionResult stand(UseOnContext context, boolean full) {
		if (!MugsBlock.put(context.getLevel(), context.getClickedPos(), context.getClickedFace(), full)) {
			return InteractionResult.PASS;
		}
		context.getItemInHand().consume(1, context.getPlayer());
		return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
	}

	/** Пустая кружка: набрать снега и поднести к костру или печи */
	private static final class Mug extends Item {
		Mug(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult useOn(UseOnContext context) {
			Level level = context.getLevel();
			BlockPos pos = context.getClickedPos();
			if (!hot(level.getBlockState(pos)) || context.getPlayer() == null) {
				return stand(context, false);
			}
			if (!level.isClientSide) {
				Player player = context.getPlayer();
				player.setItemInHand(context.getHand(), ItemUtils.createFilledResult(context.getItemInHand(), player, new ItemStack(TEA)));
				level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, .7f, .8f);
				level.playSound(null, pos, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 1, 1.2f);
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
	}

	private static final class Hot extends Item {
		Hot(Properties properties) {
			super(properties);
		}

		/** Присядь и поставь: иначе просто пьёшь */
		@Override
		public InteractionResult useOn(UseOnContext context) {
			return context.getPlayer() != null && context.getPlayer().isShiftKeyDown() ? stand(context, true) : InteractionResult.PASS;
		}

		@Override
		public int getUseDuration(ItemStack stack, LivingEntity who) {
			return 40;
		}

		@Override
		public UseAnim getUseAnimation(ItemStack stack) {
			return UseAnim.DRINK;
		}

		@Override
		public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
			return ItemUtils.startUsingInstantly(level, player, hand);
		}

		@Override
		public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity who) {
			if (who instanceof ServerPlayer player) {
				Cold.warm(player);
				player.getFoodData().eat(2, .4f);
			}
			return who instanceof Player player && player.getAbilities().instabuild ? stack : new ItemStack(MUG);
		}
	}
}
