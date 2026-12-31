package ru.drist.cam.api;

import net.minecraft.world.entity.player.Player;

/**
 * @param player      свой игрок
 * @param partialTick доля тика для плавности
 * @param seconds     сколько прошло с прошлого кадра, на паузе 0
 * @param firstPerson вид от первого лица
 */
public record CameraFrame(Player player, float partialTick, float seconds, boolean firstPerson) {
}
