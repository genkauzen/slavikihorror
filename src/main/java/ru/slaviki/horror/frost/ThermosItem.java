package ru.slaviki.horror.frost;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.network.chat.Component;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.home.Tea;

public final class ThermosItem extends Item {
	private static final String SIPS = "FrostSips";
	private static final int MAX_SIPS = 4;

	ThermosItem(Properties properties) {
		super(properties);
	}

	static void init() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			ItemStack stack = player.getItemInHand(hand);
			if (hit != null || player.isSpectator() || entity.isSpectator() || !stack.is(FrostInit.THERMOS)
					|| !(entity instanceof Player) || sips(stack) < 1) return InteractionResult.PASS;
			if (!level.isClientSide && player instanceof ServerPlayer server && entity instanceof ServerPlayer friend) {
				drink(server, friend, stack);
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		});
	}

	static int sips(ItemStack stack) {
		return Math.clamp(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt(SIPS), 0, MAX_SIPS);
	}

	static void sips(ItemStack stack, int value) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			if (value <= 0) tag.remove(SIPS);
			else tag.putInt(SIPS, Math.min(MAX_SIPS, value));
		});
	}

	static boolean sip(ItemStack stack) {
		int left = sips(stack);
		if (left < 1) return false;
		sips(stack, left - 1);
		return true;
	}

	private boolean fillFromTea(Player player, InteractionHand hand, ItemStack thermos) {
		InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		ItemStack tea = player.getItemInHand(other);
		if (!tea.is(Tea.TEA)) return false;
		if (!player.getAbilities().instabuild) player.setItemInHand(other, new ItemStack(Tea.MUG));
		sips(thermos, MAX_SIPS);
		return true;
	}

	private static boolean hot(Level level, BlockPos pos) {
		var state = level.getBlockState(pos);
		if (state.getBlock() instanceof CampfireBlock && CampfireBlock.isLitCampfire(state)) return true;
		if (state.is(FrostInit.STOVE) && state.getValue(Stove.LIT)) return true;
		if (state.getBlock() instanceof AbstractFurnaceBlock && state.getValue(AbstractFurnaceBlock.LIT)) return true;
		if (state.getBlock() instanceof MugsBlock && MugsBlock.hot(state) > 0) return true;
		if (state.is(Blocks.CAULDRON) || state.is(Blocks.WATER_CAULDRON)) {
			var under = level.getBlockState(pos.below());
			return under.getBlock() instanceof CampfireBlock && CampfireBlock.isLitCampfire(under)
					|| under.getBlock() instanceof BaseFireBlock
					|| under.is(Blocks.MAGMA_BLOCK) || under.is(Blocks.LAVA)
					|| under.getBlock() instanceof AbstractFurnaceBlock && under.getValue(AbstractFurnaceBlock.LIT)
					|| under.is(FrostInit.STOVE) && under.getValue(Stove.LIT);
		}
		return false;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		ItemStack stack = context.getItemInHand();
		if (sips(stack) >= MAX_SIPS || !hot(context.getLevel(), context.getClickedPos())) return InteractionResult.PASS;
		if (!context.getLevel().isClientSide) {
			sips(stack, MAX_SIPS);
			context.getLevel().playSound(null, context.getClickedPos(), SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, .7f, .8f);
			if (context.getPlayer() != null) {
				context.getPlayer().displayClientMessage(Component.translatable("item.slaviki_frost.thermos.filled"), true);
			}
		}
		return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		boolean canRefill = sips(stack) == 0 || player.isShiftKeyDown() && sips(stack) < MAX_SIPS;
		if (canRefill && player.getItemInHand(other).is(Tea.TEA)) {
			if (!level.isClientSide && fillFromTea(player, hand, stack)) {
				level.playSound(null, player.blockPosition(), SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, .7f, .8f);
				player.displayClientMessage(Component.translatable("item.slaviki_frost.thermos.filled"), true);
			}
			return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
		}
		return sips(stack) > 0 ? ItemUtils.startUsingInstantly(level, player, hand) : InteractionResultHolder.fail(stack);
	}

	@Override
	public boolean isBarVisible(ItemStack stack) { return sips(stack) > 0; }

	@Override
	public int getBarWidth(ItemStack stack) { return Math.round(sips(stack) * 13f / MAX_SIPS); }

	@Override
	public int getBarColor(ItemStack stack) { return 0xd87a38; }

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity entity) { return 32; }

	@Override
	public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.DRINK; }

	@Override
	public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
		if (entity instanceof ServerPlayer player && sips(stack) > 0) {
			warm(player);
			if (!player.getAbilities().instabuild) sip(stack);
			level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, .8f, .9f);
		}
		return stack;
	}

	public static boolean hotMeal(String id) {
		return id.contains("soup") || id.contains("stew") || id.contains("roast")
				|| id.equals("baked_potato") || id.startsWith("cooked_");
	}

	private static void warm(ServerPlayer player) {
		Warmth.drink(player);
		Frosts.relieve(player, .5f);
	}

	private static void drink(ServerPlayer from, ServerPlayer to, ItemStack stack) {
		warm(to);
		if (!from.getAbilities().instabuild) sip(stack);
		to.level().playSound(null, to.blockPosition(), SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, .8f, .9f);
		to.displayClientMessage(Component.translatable("item.slaviki_frost.thermos.shared", from.getDisplayName()), true);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, java.util.List<Component> tooltip, TooltipFlag flag) {
		super.appendHoverText(stack, context, tooltip, flag);
		tooltip.add(Component.translatable("item.slaviki_frost.thermos.sips", sips(stack)));
	}
}
