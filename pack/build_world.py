#!/usr/bin/env python3
"""Какие биомы бывают в мире: пишет pack/config/biome_replacer.properties. Работает только на новые миры.
Идея подсмотрена у DREAD Reborn (мало биомов, все тёмные и холодные), раскладка своя."""
import pathlib
OUT = pathlib.Path(__file__).resolve().parent / 'config/biome_replacer.properties'
M, T = 'minecraft:', 'terralith:'
to = {
    # лесистое нагорье: плотный ельник из елей-шпилей, под ними темно и днём
    T + 'forested_highlands': [M + b for b in 'forest birch_forest taiga plains old_growth_pine_taiga old_growth_spruce_taiga jungle bamboo_jungle windswept_forest flower_forest cherry_grove'.split()]
        + [T + b for b in 'cloud_forest highlands temperate_highlands tropical_jungle jungle_mountains rocky_jungle amethyst_rainforest yosemite_lowlands lush_valley sakura_valley lavender_valley moonlight_valley'.split()],
    # сибирская тайга: сосны-зонты на голых стволах
    T + 'siberian_taiga': [M + b for b in 'savanna savanna_plateau windswept_savanna desert dark_forest'.split()]
        + [T + b for b in 'yellowstone caldera granite_cliffs basalt_cliffs desert_oasis red_oasis lush_desert ancient_sands ashen_savanna savanna_slopes fractured_savanna'.split()],
    T + 'siberian_grove': [T + b for b in 'birch_taiga cold_shrubland rocky_shrubland scarlet_mountains blooming_plateau'.split()],
    # щит: скалы и озёра среди сосен
    T + 'shield': [M + b for b in 'badlands eroded_badlands mushroom_fields old_growth_birch_forest sparse_jungle wooded_badlands'.split()]
        + [T + b for b in 'arid_highlands bryce_canyon desert_canyon desert_spires sandstone_valley white_mesa warped_mesa amethyst_canyon gravel_desert mirage_isles lavender_forest moonlight_grove sakura_grove blooming_valley savanna_badlands'.split()],
    # болота
    T + 'ice_marsh': [M + 'mangrove_swamp', T + 'orchid_swamp'],
    # прогалины: лес пореже, для вышек и лагерей. Гуще делает сам мод (story/build/Woods)
    T + 'valley_clearing': [M + b for b in 'sunflower_plains meadow'.split()] + [T + b for b in 'steppe brushland shrubland hot_shrubland'.split()],
    # зима
    T + 'snowy_maple_forest': [M + b for b in 'snowy_plains snowy_taiga ice_spikes'.split()] + [T + b for b in 'snowy_badlands snowy_cherry_grove'.split()],
    T + 'wintry_forest': [T + b for b in 'wintry_lowlands alpine_grove frozen_cliffs'.split()] + [M + 'snowy_slopes'],
    # скалы
    T + 'haze_mountain': [T + b for b in 'white_cliffs yosemite_cliffs emerald_peaks painted_mountains stony_spires windswept_spires alpine_highlands'.split()]
        + [M + b for b in 'windswept_hills windswept_gravelly_hills'.split()],
    M + 'ocean': [M + b for b in 'warm_ocean lukewarm_ocean'.split()], M + 'deep_ocean': [M + 'deep_lukewarm_ocean', T + 'deep_warm_ocean'],
    M + 'river': [T + 'warm_river'], M + 'dripstone_caves': [M + 'lush_caves', T + 'cave/underground_jungle'],
    'null': [T + b for b in 'skylands_autumn skylands_spring skylands_summer skylands_winter alpha_islands alpha_islands_winter'.split()],
}
sources = [b for v in to.values() for b in v]
assert len(sources) == len(set(sources)) and not set(sources) & set(to), 'биом указан дважды или сам заменён'
OUT.write_text('! Сделано pack/build_world.py, правь там\n' + ''.join(f'\n! -> {k}\n' + ''.join(f'{b} > {k}\n' for b in sorted(v)) for k, v in to.items()))
print(len(sources), 'замен, остаётся лесов:', len(to) - 5)
