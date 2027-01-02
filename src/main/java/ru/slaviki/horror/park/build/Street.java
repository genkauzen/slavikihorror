package ru.slaviki.horror.park.build;

/** Улица посёлка в его координатах: прямой отрезок. wide - сколько блоков в ширину, paved - асфальт, иначе укатанный снег с грунтом */
public record Street(int x1, int z1, int x2, int z2, int wide, boolean paved) {
}
