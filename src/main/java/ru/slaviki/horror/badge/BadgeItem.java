package ru.slaviki.horror.badge;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import ru.slaviki.horror.intruder.Accusation;
import ru.slaviki.horror.intruder.Intruder;

/** Жетон: посмотреть на свой, подержать у чужого две секунды, присев - обвинить */
public final class BadgeItem extends Item {
	private static final int HOLD = 40;
	private static final double REACH = 3.6;
	/** На кого человек сейчас смотрит сквозь жетон */
	private static final Map<Player, Entity> AIMED = new WeakHashMap<>();

	BadgeItem(Properties properties) {
		super(properties);
	}

	private static boolean person(Entity entity) {
		return entity instanceof Player || entity instanceof Intruder body && body.mimic() != null;
	}

	@Override
	public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
		if (!person(target) || player.getCooldowns().isOnCooldown(this)) {
			return InteractionResult.PASS;
		}
		if (player.isShiftKeyDown()) {
			if (player instanceof ServerPlayer accuser) {
				Accusation.accuse(accuser, target);
				player.getCooldowns().addCooldown(this, 20);
			}
			return InteractionResult.sidedSuccess(player.level().isClientSide);
		}
		if (!player.level().isClientSide) {
			AIMED.put(player, target);
		}
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (player instanceof ServerPlayer viewer) {
			Badges.send(viewer, Badges.of(viewer.server).own(viewer));
		}
		player.getCooldowns().addCooldown(this, 20);
		return InteractionResultHolder.success(stack);
	}

	@Override
	public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
		if (user instanceof ServerPlayer player && !holds(player, AIMED.get(player))) {
			player.stopUsingItem();
		}
	}

	/** Человек всё ещё перед глазами и рядом: проверка требует постоять лицом к лицу */
	private static boolean holds(ServerPlayer player, Entity target) {
		if (target == null || target.isRemoved() || target.level() != player.level() || player.distanceTo(target) > REACH) {
			return false;
		}
		var to = target.position().add(0, target.getBbHeight() * .6, 0).subtract(player.getEyePosition());
		return to.lengthSqr() < 1 || to.normalize().dot(player.getLookAngle()) > .8;
	}

	@Override
	public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
		if (user instanceof ServerPlayer player && AIMED.remove(player) instanceof LivingEntity target && holds(player, target)) {
			Badges.send(player, Badges.of(player.server).check(player, target));
			level.playSound(null, target.getX(), target.getY() + 1.3, target.getZ(), SoundEvents.CHAIN_STEP, SoundSource.PLAYERS, .5f, 1.5f);
		}
		if (user instanceof Player player) {
			player.getCooldowns().addCooldown(this, 30);
		}
		return stack;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return HOLD;
	}

	@Override
	public UseAnim getUseAnimation(ItemStack stack) {
		return UseAnim.BLOCK;      // со стороны видно: протягивает жетон
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		for (String line : new String[]{ "look", "check", "accuse" }) {
			lines.add(Component.translatable("item.slavikihorror.badge." + line).withStyle(ChatFormatting.GRAY));
		}
	}
}
