-- Hold My Items рисует предмет от первого лица положением "от третьего". Для наших приборов оно не годится:
-- планшет лежал бы ребром. Здесь положение от третьего лица снимается и ставится своё. Другие игроки видят предмет как раньше.
-- shown: положение из модели; mine: каким оно должно быть в своей руке. Повороты в градусах, сдвиги в шестнадцатых блока.
-- Таблицу пишет tools/items/art.py: руками не править.
local poses = {
    ["slaviki_radio:radio"] = { shown = { 90, 0, 0, 0.062, 1.0, -2.6, 0.41 }, mine = { -14, 208, 0, 0, 2.3, 0.6, 0.5 } },
    ["slaviki_gear:tablet"] = { shown = { 90, 0, 0, 0.0, 1.0, -1.652, 0.508 }, mine = { -18, 34, 0, 0, 2.2, 1, 0.52 } },
    ["slaviki_gear:tape"] = { shown = { 90, 0, 0, 0.0, 1.0, 0.065, 0.41 }, mine = { -18, 34, 0, 0, 2.4, 1, 0.5 } },
    ["slaviki_gear:headcam"] = { shown = { 90, 0, 0, -0.689, 0.742, -0.876, 0.344 }, mine = { -10, 215, 0, -2, 0.6, 0.6, 0.34 } },
    ["slaviki_gear:camera"] = { shown = { 90, 0, 0, -0.226, 0.811, -1.48, 0.377 }, mine = { 90, 0, 0, -1.9, 0.8, -2.3, 0.4 } },
    ["slaviki_gear:marker"] = { shown = { 90, 0, 0, 0.0, 1.0, 0.762, 0.492 }, mine = { 90, 0, 0, -0.3, 1.6, 0, 0.5 } },
    ["slaviki_gear:sensor"] = { shown = { 90, 0, 0, 0.0, 3.932, -1.883, 0.451 }, mine = { 90, 0, 0, -0.6, 2, -3.7, 0.45 } },
}

function update()
    local l = context.isLeft and -1 or 1
    for id, p in pairs(poses) do
        if item.isOf(id) then
            local a, b = p.mine, p.shown
            local s = a[7] / b[7]
            matrices.translate(a[4] / 16 * l, a[5] / 16, a[6] / 16)
            matrices.rotateX(a[1])
            matrices.rotateY(a[2] * l)
            matrices.rotateZ(a[3] * l)
            matrices.scale(s, s, s)
            matrices.rotateZ(-b[3] * l)
            matrices.rotateY(-b[2] * l)
            matrices.rotateX(-b[1])
            matrices.translate(-b[4] / 16 * l, -b[5] / 16, -b[6] / 16)
            return
        end
    end
end
