"""Пишет файлы меню FancyMenu и экрана загрузки Drippy: python3 pack/build_menu.py
Картинки рисует blender/menu_art.py. Тексты и расположение меняются здесь."""
import os
import uuid

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "config")
IMG = "[source:local]/config/fancymenu/assets/%s.png"


def uid(name):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, "slavikhorror/" + name))


def ph(name, **values):
    """Подстановка FancyMenu. Вложенные подстановки пишутся как есть, без экранирования кавычек"""
    v = ",".join('"%s":"%s"' % kv for kv in values.items())
    return '{"placeholder":"%s"%s}' % (name, ',"values":{%s}' % v if v else "")


def block(kind, **props):
    lines = [kind + " {"]
    for k, v in props.items():
        v = str(v).lower() if isinstance(v, bool) else str(v)
        v = v.replace("\n", "%n%")
        lines.append("  %s = %s" % (k, v))
    return "\n".join(lines + ["}", ""])


def place(anchor, x, y, w, h):
    return dict(anchor_point=anchor, x=x, y=y, width=w, height=h, stay_on_screen=False)


def element(kind, name, where, **props):
    return block("element", element_type=kind, instance_identifier=uid(name), custom_element_layer_name=name, **where, **props)


def vanilla(ident, where=None, hidden=False, **props):
    where = where or dict(anchor_point="vanilla", x=0, y=0, width=0, height=0)
    return block("vanilla_button", element_type="vanilla_button", instance_identifier=ident, is_hidden=hidden, **where, **props)


def layout(name, screen, blocks, requirements=None):
    meta = dict(identifier=screen, render_custom_elements_behind_vanilla=True, last_edited_time=1766400000000, is_enabled=True,
                randommode=False, randomgroup=1, randomonlyfirsttime=False, layout_index=0)
    if requirements:
        cid = uid("req-container-" + name)
        inst_ids = []
        req_entries = []
        for idx, (ident, mode, value) in enumerate(requirements):
            rid = uid(f"req-{name}-{idx}-{ident}")
            inst_ids.append(rid)
            req_entries.append((f"[loading_requirement:{ident}][requirement_mode:{mode}][req_id:{rid}]", value))
        meta[f"[loading_requirement_container_meta:{cid}]"] = "[groups:][instances:" + ";".join(inst_ids) + ";]"
        for k, v in req_entries:
            meta[k] = v
    head = "type = fancymenu_layout\n\n" + block("layout-meta", **meta)
    path = os.path.join(ROOT, "fancymenu/customization", name + ".txt")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        f.write(head + "\n" + "\n".join(blocks))


def button(ident, y, w=150, x=28):
    return vanilla(ident, place("mid-left", x, y, w, 20), backgroundnormal=IMG % "button", backgroundhovered=IMG % "button_hover",
                   background_texture_inactive=IMG % "button", label_base_color="#B9AB9C", label_hover_color="#FFF3DC")


# ---------- главное меню (без Essential) ----------
layout("slavikhorror_title", "title_screen", [
    block("menu_background", background_type="image", instance_identifier=uid("forest"), show_background=True, image_path=IMG % "menu_background",
          parallax=True, parallax_intensity_x="0.02", parallax_intensity_y="0.012"),
    element("image", "logo", place("mid-left", 22, -106, 190, 77), source=IMG % "logo"),
    button("mc_titlescreen_singleplayer_button", -22),
    button("mc_titlescreen_multiplayer_button", 3),
    button("modmenu_titlescreen_mods_button", 28),
    button("mc_titlescreen_options_button", 53),
    button("mc_titlescreen_quit_button", 78),
    # язык и спецвозможности остаются в настройках
    vanilla("mc_titlescreen_language_button", hidden=True),
    vanilla("mc_titlescreen_accessibility_button", hidden=True),
    vanilla("minecraft_branding_widget", hidden=True),
    # строку прав Mojang FancyMenu скрывать не даёт (правила Minecraft): цвет приглушён в assets/minecraft/lang
    vanilla("title_screen_copyright_button"),
    vanilla("mc_titlescreen_realms_button", hidden=True),
    vanilla("minecraft_logo_widget", hidden=True),
    vanilla("minecraft_splash_widget", hidden=True),
    vanilla("minecraft_realms_notification_icons_widget", hidden=True),
], requirements=[("fancymenu_loading_requirement_is_mod_loaded", "if_not", "essential-container")])

# ---------- главное меню (с Essential: не трогаем правую панель друзей/хоста) ----------
layout("slavikhorror_title_essential", "title_screen", [
    block("menu_background", background_type="image", instance_identifier=uid("forest-ess"), show_background=True, image_path=IMG % "menu_background",
          parallax=True, parallax_intensity_x="0.02", parallax_intensity_y="0.012"),
    element("image", "logo-ess", place("mid-left", 20, -104, 176, 71), source=IMG % "logo"),
    button("mc_titlescreen_singleplayer_button", -22, w=142, x=24),
    button("mc_titlescreen_multiplayer_button", 3, w=142, x=24),
    button("modmenu_titlescreen_mods_button", 28, w=142, x=24),
    button("mc_titlescreen_options_button", 53, w=142, x=24),
    button("mc_titlescreen_quit_button", 78, w=142, x=24),
    # правая часть экрана полностью свободна под кнопки Essential (Friends / Host / Account)
    vanilla("minecraft_branding_widget", hidden=True),
    vanilla("title_screen_copyright_button"),
    vanilla("mc_titlescreen_realms_button", hidden=True),
    vanilla("minecraft_logo_widget", hidden=True),
    vanilla("minecraft_splash_widget", hidden=True),
    vanilla("minecraft_realms_notification_icons_widget", hidden=True),
], requirements=[("fancymenu_loading_requirement_is_mod_loaded", "if", "essential-container")])

# ---------- экран загрузки ----------
percent = ph("game_loading_progress")
FULL = dict(place("top-left", 0, 0, 100, 100), stretch_x=True, stretch_y=True)
layout("slavikhorror_loading", "de.keksuccino.drippyloadingscreen.customization.DrippyOverlayScreen", [
    block("menu_background", background_type="image", instance_identifier=uid("dark"), show_background=True, image_path=IMG % "loading_dark"),
    # фонарь разгорается вместе с процентами
    element("image", "lantern", FULL, source=IMG % "loading_lit",
            base_opacity=ph("calc", decimal="true", expression="(%s / 100) * (%s / 100)" % (percent, percent))),
    element("progress_bar", "line", place("bottom-centered", -110, -26, 220, 2), bar_color="#D9C9AE", background_color="#40362F",
            direction="right", value_mode="percentage", progress_source=percent, smooth_filling_animation=True),
    vanilla("mojang_logo", hidden=True),
    vanilla("progress_bar", hidden=True),
])

# экраны, где меню включено: в обычной игре классы называются class_442, в тестовой - TitleScreen
with open(os.path.join(ROOT, "fancymenu/customizablemenus.txt"), "w") as f:
    f.write("type = customizablemenus\n\n")
    for screen in ("net.minecraft.class_442", "net.minecraft.client.gui.screens.TitleScreen",
                   "de.keksuccino.drippyloadingscreen.customization.DrippyOverlayScreen"):
        f.write(screen + " {\n}\n\n")
print("ok")
