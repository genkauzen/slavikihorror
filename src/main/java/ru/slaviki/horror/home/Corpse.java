package ru.slaviki.horror.home;

import ru.slaviki.horror.wear.Wear;
import ru.slaviki.horror.wear.WearInit;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Тело на земле: вещи и опыт внутри. Слоты 0..40 - те же номера, что в инвентаре игрока. */
public class Corpse extends Entity {
	/** Шестой ряд - одежда (wear.Wear), с номера 45. Тела из старых сохранений читаются с прежними номерами */
	public static final int SLOTS = 54, CLOTHES = 45;
	public static final int LIFE = 24000 * 10;
	private static final EntityDataAccessor<CompoundTag> PROFILE = SynchedEntityData.defineId(Corpse.class, EntityDataSerializers.COMPOUND_TAG);
	private static final EntityDataAccessor<Integer> POSE = SynchedEntityData.defineId(Corpse.class, EntityDataSerializers.INT);
	/** Где каждый в последний раз стоял на земле: туда ляжет тело упавшего в пустоту */
	private static final Map<UUID, GlobalPos> FOOTING = new HashMap<>();

	public final SimpleContainer items = new SimpleContainer(SLOTS) {
		@Override
		public boolean stillValid(Player player) {
			return isAlive() && player.distanceToSqr(Corpse.this) < 8 * 8;
		}
	};
	private UUID owner;
	private int experience;
	private long born;
	private boolean carriedByIntruder;

	public Corpse(EntityType<? extends Corpse> type, Level level) {
		super(type, level);
		blocksBuilding = false;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(PROFILE, new CompoundTag()).define(POSE, 0);
	}

	public UUID owner() {
		return owner;
	}

	public int experience() {
		return experience;
	}

	public int poseSeed() {
		return entityData.get(POSE);
	}

	static void footing(ServerPlayer player) {
		FOOTING.put(player.getUUID(), GlobalPos.of(player.level().dimension(), player.blockPosition()));
	}

	static void forget() {
		FOOTING.clear();
	}

	/** null - профиль ещё не пришёл */
	public ResolvableProfile profile() {
		return ResolvableProfile.CODEC.parse(NbtOps.INSTANCE, entityData.get(PROFILE)).result().orElse(null);
	}

	/** Где человек последний раз стоял на земле; null - неизвестно */
	public static GlobalPos stoodAt(ServerPlayer player) {
		return FOOTING.get(player.getUUID());
	}

	@Override
	public boolean startRiding(Entity vehicle, boolean force) {
		if (vehicle instanceof ru.slaviki.horror.intruder.Intruder) {
			return false;
		}
		return super.startRiding(vehicle, force);
	}

	public void markCarried() {
		carriedByIntruder = true;
	}

	@Override
	public void stopRiding() {
		Entity vehicle = getVehicle();
		super.stopRiding();
		if (!level().isClientSide && (carriedByIntruder || vehicle instanceof ru.slaviki.horror.intruder.Intruder)) {
			carriedByIntruder = false;
			DeathTrack.corpseDropped(this);
		}
	}

	/** Вместо разлёта вещей: кладёт тело. false - класть нечего. */
	public static boolean bury(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		// то, что на курсоре и в сетке крафта, ваниль выбросила бы на землю, хоть в лаву
		for (var menu : java.util.List.of(player.containerMenu, player.inventoryMenu)) {
			if (inventory.add(menu.getCarried())) {
				menu.setCarried(net.minecraft.world.item.ItemStack.EMPTY);
			}
			for (var slot : menu.slots) {
				if (slot.container instanceof net.minecraft.world.inventory.CraftingContainer && inventory.add(slot.getItem())) {
					slot.set(net.minecraft.world.item.ItemStack.EMPTY);
				}
			}
		}
		if (inventory.isEmpty() && Wear.items(player).stream().noneMatch(Corpse::corpseWear)) {
			return false;
		}
		Corpse corpse = HomeInit.CORPSE.create(player.level());
		for (int i = 0; i < Math.min(CLOTHES, inventory.getContainerSize()); i++) {
			corpse.items.setItem(i, inventory.getItem(i));
		}
		inventory.clearContent();
		corpse.owner = player.getUUID();
		corpse.born = player.level().getGameTime();
		corpse.experience = points(player.experienceLevel, player.experienceProgress);
		// опыт уехал в тело, шарики не нужны
		player.experienceLevel = 0;
		player.experienceProgress = 0;
		player.totalExperience = 0;
		ResolvableProfile.CODEC.encodeStart(NbtOps.INSTANCE, new ResolvableProfile(player.getGameProfile())).result()
				.ifPresent(tag -> corpse.entityData.set(PROFILE, (CompoundTag) tag));
		corpse.entityData.set(POSE, player.getRandom().nextInt(1 << 16));
		corpse.setCustomName(player.getName());

		Vec3 at = HomeHiding.front(player);
		if (at == null) {
			at = player.position();
		}
		corpse.moveTo(at.x, at.y, at.z, player.getYRot() + player.getRandom().nextInt(60) - 30, 0);
		if (at.y < player.level().getMinBuildHeight() + 1) {
			corpse.rescue();
		}
		boolean added = player.level().addFreshEntity(corpse);
		if (added) {
			DeathTrack.corpseBorn(player, corpse);
		}
		for (Wear place : Wear.values()) {
			ItemStack stack = place.get(player);
			if (!stack.isEmpty() && corpseWear(stack)) {
				place.set(player, ItemStack.EMPTY);
				if (!net.minecraft.world.item.enchantment.EnchantmentHelper.has(stack, net.minecraft.world.item.enchantment.EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) {
					if (added) {
						corpse.items.setItem(CLOTHES + place.ordinal(), stack);
					} else {
						corpse.spawnAtLocation(stack);
					}
				}
			}
		}
		return added;
	}

	private static boolean corpseWear(ItemStack stack) {
		Wear slot = Wear.slot(stack);
		return stack.is(WearInit.WARM) || slot == Wear.BACK || slot == Wear.BELT || slot == Wear.DEVICE;
	}

	/** Сколько очков опыта в этих уровнях, по формуле самой игры */
	public static int points(int level, float progress) {
		double base = level <= 16 ? level * level + 6 * level
				: level <= 31 ? 2.5 * level * level - 40.5 * level + 360 : 4.5 * level * level - 162.5 * level + 2220;
		int next = level >= 30 ? 112 + (level - 30) * 9 : level >= 15 ? 37 + (level - 15) * 5 : 7 + level * 2;
		return (int) (base + progress * next);
	}

	/** Из пустоты: на последнюю твёрдую землю хозяина, иначе на верх столба, иначе зависнуть над дном */
	private void rescue() {
		GlobalPos last = FOOTING.get(owner);
		Vec3 safe = last != null && last.dimension() == level().dimension() ? Vec3.atBottomCenterOf(last.pos()).add(0, .2, 0) : null;
		int floor = level().getMinBuildHeight();
		if (safe == null || safe.y < floor + 1) {
			int top = level().getHeight(Heightmap.Types.MOTION_BLOCKING, getBlockX(), getBlockZ());
			safe = new Vec3(getX(), Math.max(top, floor + 2), getZ());
			setNoGravity(top <= floor);
		}
		setPos(safe.x, safe.y, safe.z);
		setDeltaMovement(Vec3.ZERO);
		if (!level().isClientSide) {
			DeathTrack.corpseMoved(this, false);
		}
	}

	@Override
	protected double getDefaultGravity() {
		return .04;
	}

	@Override
	public void tick() {
		super.tick();
		boolean wet = level().getFluidState(blockPosition()).is(FluidTags.LAVA) || level().getFluidState(blockPosition()).is(FluidTags.WATER);
		if (wet) {
			// всплывает и лава, и вода: достать можно
			setDeltaMovement(getDeltaMovement().multiply(.5, 0, .5).add(0, .04, 0));
		} else {
			applyGravity();
		}
		move(MoverType.SELF, getDeltaMovement());
		setDeltaMovement(getDeltaMovement().scale(onGround() ? .5 : .95));
		if (!level().isClientSide) {
			if (getY() < level().getMinBuildHeight() + 1) {
				rescue();
			}
			if (level().getGameTime() - born > LIFE) {
				discard();
			}
		}
	}

	@Override
	protected void onBelowWorld() {
		rescue();
	}

	@Override
	public boolean isPickable() {
		return !isRemoved();
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand) {
		if (player.isSpectator() || hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer server) {
			if (experience > 0) {
				server.giveExperiencePoints(experience);
				experience = 0;
			}
			if (server.isShiftKeyDown()) {
				takeAll(server);
			} else {
				server.openMenu(new SimpleMenuProvider((id, inventory, who) -> new CorpseMenu(id, inventory, this),
						Component.translatable("container.slaviki_home.corpse", getCustomName())));
			}
		}
		return InteractionResult.sidedSuccess(level().isClientSide);
	}

	/** Каждую вещь на прежнее место (включая броню и HeadCam/Snowshoes), занятое - в любое свободное, пустое тело убирается */
	void takeAll(ServerPlayer player) {
		if (experience > 0) {
			player.giveExperiencePoints(experience);
			experience = 0;
		}
		int moved = 0;
		for (Wear place : Wear.values()) {
			int i = CLOTHES + place.ordinal();
			if (Wear.slot(items.getItem(i)) == place && place.get(player).isEmpty()) {
				place.set(player, items.removeItemNoUpdate(i));
				moved++;
			}
		}
		Inventory inventory = player.getInventory();
		boolean equippedArmor = false;
		// 1-й проход: точное возвращение на свои слоты (0..35, броня 36..39, левая рука 40)
		for (int i = 0; i < inventory.getContainerSize() && i < SLOTS; i++) {
			ItemStack stack = items.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			boolean armorSlot = i >= 36 && i < 40;
			if (inventory.getItem(i).isEmpty()) {
				if (!armorSlot) {
					inventory.setItem(i, stack.copy());
					items.setItem(i, ItemStack.EMPTY);
					moved++;
				} else {
					var eq = CorpseMenu.equipSlot(player, stack);
					if (eq != null && eq.isArmor() && eq.getIndex(36) == i) {
						inventory.setItem(i, stack.copy());
						items.setItem(i, ItemStack.EMPTY);
						moved++;
						equippedArmor = true;
					}
				}
			}
		}
		// 2-й проход: оставшаяся броня — в подходящий пустой слот брони; прочее — стак/любой свободный слот
		for (int i = 0; i < SLOTS; i++) {
			ItemStack stack = items.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			Wear wear = Wear.slot(stack);
			if (wear != null && wear.get(player).isEmpty()) {
				wear.set(player, stack.copy());
				items.setItem(i, ItemStack.EMPTY);
				moved++;
				continue;
			}
			var eq = CorpseMenu.equipSlot(player, stack);
			if (eq != null && eq.isArmor()) {
				int target = eq.getIndex(36);
				if (inventory.getItem(target).isEmpty()) {
					inventory.setItem(target, stack.copy());
					items.setItem(i, ItemStack.EMPTY);
					moved++;
					equippedArmor = true;
					continue;
				}
			}
			int before = stack.getCount();
			inventory.add(stack);
			if (stack.isEmpty()) {
				items.setItem(i, ItemStack.EMPTY);
				moved++;
			} else if (stack.getCount() < before) {
				moved++;
			}
		}
		int left = 0;
		for (int i = 0; i < SLOTS; i++) {
			if (!items.getItem(i).isEmpty()) {
				left++;
			}
		}
		items.setChanged();
		player.inventoryMenu.broadcastChanges();
		if (moved > 0) {
			player.playNotifySound(net.minecraft.sounds.SoundEvents.ITEM_PICKUP, net.minecraft.sounds.SoundSource.PLAYERS, .35f, 1.2f);
		}
		if (equippedArmor) {
			player.playNotifySound(net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_GENERIC.value(), net.minecraft.sounds.SoundSource.PLAYERS, .7f, 1f);
		}
		if (left == 0 && experience == 0) {
			player.displayClientMessage(Component.translatable("message.slaviki_home.corpse_taken_all"), true);
			DeathTrack.corpseLooted(this);
			discard();
		} else if (moved > 0) {
			player.displayClientMessage(Component.translatable("message.slaviki_home.corpse_partial", moved, left), true);
		} else {
			player.displayClientMessage(Component.translatable("message.slaviki_home.corpse_full", left), true);
		}
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		ContainerHelper.saveAllItems(tag, items.getItems(), registryAccess());
		if (owner != null) {
			tag.putUUID("Owner", owner);
		}
		tag.put("Profile", entityData.get(PROFILE));
		tag.putInt("BodyPose", poseSeed());
		tag.putInt("Experience", experience);
		tag.putLong("Born", born);
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		NonNullList<ItemStack> list = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
		ContainerHelper.loadAllItems(tag, list, registryAccess());
		for (int i = 0; i < SLOTS; i++) {
			items.setItem(i, list.get(i));
		}
		owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
		entityData.set(PROFILE, tag.getCompound("Profile"));
		entityData.set(POSE, tag.getInt("BodyPose"));
		experience = tag.getInt("Experience");
		born = tag.getLong("Born");
	}
}
