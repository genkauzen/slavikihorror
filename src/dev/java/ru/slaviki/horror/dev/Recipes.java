package ru.slaviki.horror.dev;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;

/** Каждый наш рецепт в настоящей сборке: собирается ли он из любой подходящей вещи и не перебивает ли его чужой мод */
final class Recipes {
	private Recipes() {
	}

	static void check(MinecraftServer server) {
		server.execute(() -> {
			int recipes = 0, tries = 0, all = server.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).size();
			List<String> wrong = new ArrayList<>();
			for (RecipeHolder<CraftingRecipe> holder : server.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
				if (!holder.id().getNamespace().startsWith("slaviki")) {
					continue;
				}
				recipes++;
				List<Ingredient> parts = holder.value().getIngredients();
				int wide = holder.value() instanceof ShapedRecipe shaped ? shaped.getWidth() : 3;
				int high = holder.value() instanceof ShapedRecipe shaped ? shaped.getHeight() : 3;
				int kinds = parts.stream().mapToInt(part -> part.getItems().length).max().orElse(0);
				for (int kind = 0; kind < kinds; kind++) {
					List<ItemStack> grid = new ArrayList<>();
					for (int i = 0; i < wide * high; i++) {
						ItemStack[] fits = i < parts.size() ? parts.get(i).getItems() : new ItemStack[0];
						grid.add(fits.length == 0 ? ItemStack.EMPTY : fits[Math.min(kind, fits.length - 1)].copyWithCount(1));
					}
					tries++;
					CraftingInput input = CraftingInput.of(wide, high, grid);
					var got = server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, server.overworld()).orElse(null);
					ItemStack made = got == null ? ItemStack.EMPTY : got.value().assemble(input, server.registryAccess());
					if (!ItemStack.isSameItem(made, holder.value().getResultItem(server.registryAccess()))) {
						wrong.add(holder.id() + " из " + grid + ": " + (got == null ? "ничего" : got.id() + " -> " + made));
					}
				}
			}
			System.out.println("[Old] рецепты: наших " + recipes + ", всего в сборке " + all + ", проб " + tries + ", не вышло " + wrong.size());
			wrong.stream().limit(25).forEach(line -> System.out.println("[Old] рецепт ПЛОХО " + line));
		});
	}
}
