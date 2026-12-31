package ru.slaviki.tests;

import java.util.List;

import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;

/** Идут на настоящем выделенном сервере без окна: если мод на нём не живёт, кооп сломан. */
public class BaseTests implements FabricGameTest {
	@GameTest(template = EMPTY_STRUCTURE)
	public void modLivesOnDedicatedServer(GameTestHelper test) {
		test.assertTrue(FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER, "это не выделенный сервер");
		test.assertTrue(FabricLoader.getInstance().isModLoaded("slavikihorror"), "мод не загрузился");
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void featherMakesString(GameTestHelper test) {
		var level = test.getLevel();
		var grid = CraftingInput.of(1, 1, List.of(new ItemStack(Items.FEATHER)));
		var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level);
		test.assertTrue(recipe.isPresent(), "нет рецепта из пера");
		ItemStack result = recipe.get().value().assemble(grid, level.registryAccess());
		test.assertTrue(result.is(Items.STRING) && result.getCount() == 1, "получилось " + result);
		test.succeed();
	}

	/** Основа для кооп-тестов: два игрока в одном мире, один умирает, второй нет. */
	@SuppressWarnings("removal")
	@GameTest(template = EMPTY_STRUCTURE)
	public void twoPlayersAreIndependent(GameTestHelper test) {
		ServerPlayer first = test.makeMockServerPlayerInLevel();
		ServerPlayer second = test.makeMockServerPlayerInLevel();
		first.kill();
		test.assertTrue(first.isDeadOrDying(), "первый должен погибнуть");
		test.assertTrue(second.isAlive(), "второй не должен пострадать");
		test.getLevel().getServer().getPlayerList().remove(first);
		test.getLevel().getServer().getPlayerList().remove(second);
		test.succeed();
	}
}
