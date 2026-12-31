package ru.slaviki.horror.story.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;

/** Пожарная вышка в мире одного вида, наша: чужие башни и дозоры обычного мира не строятся, руины Structory и башни Незера и Края остаются */
@Mixin(ChunkGenerator.class)
abstract class OnlyOurTowersMixin {
	@WrapMethod(method = "tryGenerateStructure")
	private boolean slaviki$onlyOurs(StructureSet.StructureSelectionEntry entry, StructureManager structures, RegistryAccess registries, RandomState random,
			StructureTemplateManager templates, long seed, ChunkAccess chunk, ChunkPos pos, SectionPos section, Operation<Boolean> original) {
		return !slaviki$foreign(entry.structure().getRegisteredName()) && original.call(entry, structures, registries, random, templates, seed, chunk, pos, section);
	}

	private static boolean slaviki$foreign(String name) {
		return name.equals("structory:firetower") || name.startsWith("structory_towers:") && !name.contains("/")
				|| name.startsWith("terralith:mage_") || name.equals("terralith:spire") || name.equals("minecraft:pillager_outpost");
	}
}
