package ru.slaviki.horror.park.build;

import net.minecraft.world.level.block.Rotation;

/** Одна постройка посёлка: что и где относительно его середины. turn поворачивает чертёж, у которого вход смотрит на юг (+z). */
public record Lot(String kind, int dx, int dz, Rotation turn) {
}
