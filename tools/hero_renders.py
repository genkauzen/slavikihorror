"""Кинематографичные hero-рендеры обновлённого Intruder (1.2.0) для витрины showcase/1.2.0/.
Запуск: blender -b blender/intruder.blend --python tools/hero_renders.py
"""
import math, os
import bpy
from mathutils import Vector, Euler

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "showcase", "1.2.0")
os.makedirs(OUT, exist_ok=True)


def clear_lights_and_cams():
    for obj in list(bpy.data.objects):
        if obj.type in {"LIGHT", "CAMERA"}:
            bpy.data.objects.remove(obj, do_unlink=True)


def set_world(density=0.032):
    scene = bpy.context.scene
    world = scene.world or bpy.data.worlds.new("HorrorWorld")
    scene.world = world
    world.use_nodes = True
    nt = world.node_tree
    nt.nodes.clear()
    out = nt.nodes.new("ShaderNodeOutputWorld")
    bg = nt.nodes.new("ShaderNodeBackground")
    bg.inputs["Color"].default_value = (0.015, 0.022, 0.034, 1.0)
    bg.inputs["Strength"].default_value = 0.85
    nt.links.new(bg.outputs["Background"], out.inputs["Surface"])

    vol = nt.nodes.new("ShaderNodeVolumeScatter")
    vol.inputs["Color"].default_value = (0.20, 0.28, 0.40, 1.0)
    vol.inputs["Density"].default_value = density
    vol.inputs["Anisotropy"].default_value = 0.55
    nt.links.new(vol.outputs["Volume"], out.inputs["Volume"])


def add_light(name, kind, loc, target, energy, color, size=1.0, spot_deg=45):
    data = bpy.data.lights.new(name, type=kind)
    data.energy = energy
    data.color = color
    if kind == "AREA":
        data.size = size
    elif kind == "SPOT":
        data.spot_size = math.radians(spot_deg)
        data.spot_blend = 0.65
        data.shadow_soft_size = size
    obj = bpy.data.objects.new(name, data)
    bpy.context.collection.objects.link(obj)
    obj.location = Vector(loc)
    direction = Vector(target) - obj.location
    obj.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
    return obj


def add_cam(name, loc, target, lens=50, dof_dist=None, fstop=4.0):
    data = bpy.data.cameras.new(name)
    data.lens = lens
    data.clip_start = 0.05
    data.clip_end = 100.0
    if dof_dist is not None:
        data.dof.use_dof = True
        data.dof.focus_distance = dof_dist
        data.dof.aperture_fstop = fstop
    obj = bpy.data.objects.new(name, data)
    bpy.context.collection.objects.link(obj)
    obj.location = Vector(loc)
    direction = Vector(target) - obj.location
    obj.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
    return obj


def configure_render(w=1280, h=960, samples=64, exposure=0.55):
    scene = bpy.context.scene
    engines = [e.identifier for e in scene.render.bl_rna.properties["engine"].enum_items]
    scene.render.engine = "BLENDER_EEVEE" if "BLENDER_EEVEE" in engines else ("BLENDER_EEVEE_NEXT" if "BLENDER_EEVEE_NEXT" in engines else "CYCLES")
    if scene.render.engine == "CYCLES":
        scene.cycles.device = "CPU"
        scene.cycles.samples = samples
        scene.cycles.use_denoising = False
    else:
        if hasattr(scene.eevee, "taa_render_samples"):
            scene.eevee.taa_render_samples = max(48, samples)
        if hasattr(scene.eevee, "use_volumetric_shadows"):
            scene.eevee.use_volumetric_shadows = True
        if hasattr(scene.eevee, "volumetric_tile_size"):
            scene.eevee.volumetric_tile_size = "4"
    scene.render.resolution_x = w
    scene.render.resolution_y = h
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = "PNG"
    try:
        scene.view_settings.view_transform = "AgX"
        scene.view_settings.look = "AgX - Medium High Contrast"
    except Exception:
        pass
    scene.view_settings.exposure = exposure


def add_backdrop():
    mat = bpy.data.materials.new("PineBark")
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    if bsdf:
        bsdf.inputs["Base Color"].default_value = (0.010, 0.011, 0.015, 1.0)
        bsdf.inputs["Roughness"].default_value = 0.98
    trunks = [
        (-2.8, 4.8, 0.30), (-1.4, 6.8, 0.38), (1.8, 5.2, 0.32),
        (3.2, 6.6, 0.42), (0.1, 8.2, 0.35), (-3.9, 6.2, 0.45),
        (4.1, 4.6, 0.28), (-2.1, 3.8, 0.22),
    ]
    for i, (x, y, r) in enumerate(trunks):
        bpy.ops.mesh.primitive_cylinder_add(vertices=12, radius=r, depth=12.0, location=(x, y, 5.0))
        t = bpy.context.active_object
        t.name = f"BackdropTrunk_{i}"
        t.data.materials.append(mat)
    bpy.ops.mesh.primitive_plane_add(size=28.0, location=(0, 2.5, 0.0))
    floor = bpy.context.active_object
    fmat = bpy.data.materials.new("SnowFloor")
    fmat.use_nodes = True
    fbsdf = fmat.node_tree.nodes.get("Principled BSDF")
    if fbsdf:
        fbsdf.inputs["Base Color"].default_value = (0.12, 0.15, 0.21, 1.0)
        fbsdf.inputs["Roughness"].default_value = 0.88
    floor.data.materials.append(fmat)


def add_eye_glints():
    mat = bpy.data.materials.new("EyePin")
    mat.use_nodes = True
    nt = mat.node_tree
    nt.nodes.clear()
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    em = nt.nodes.new("ShaderNodeEmission")
    em.inputs["Color"].default_value = (0.98, 0.88, 0.66, 1.0)
    em.inputs["Strength"].default_value = 18.0
    nt.links.new(em.outputs["Emission"], out.inputs["Surface"])
    # маленькие булавочные зрачки чуть ближе к лицевой грани глазниц
    for i, sx in enumerate((-0.118, 0.118)):
        bpy.ops.mesh.primitive_uv_sphere_add(segments=8, ring_count=6, radius=0.013, location=(sx, -0.575, 3.24))
        g = bpy.context.active_object
        g.name = f"EyeGlint_{i}"
        g.data.materials.append(mat)


def head_center():
    h = bpy.data.objects.get("head")
    if not h:
        return Vector((0.0, -0.42, 3.12))
    pts = [h.matrix_world @ Vector(b) for b in h.bound_box]
    return sum(pts, Vector((0, 0, 0))) / 8.0


def main():
    # держим голову и челюсть в их точных позах из модели, чтобы не рвать шарнир
    clear_lights_and_cams()
    set_world(0.028)
    add_backdrop()
    add_eye_glints()
    hc = head_center()
    print("HEAD_CENTER:", tuple(round(v, 3) for v in hc))

    # --- 1. Portrait (3/4 dramatic horror portrait, crisp face & teeth & shoulders) ---
    configure_render(1280, 960, samples=64, exposure=0.65)
    add_light("KeyFront", "SPOT", (-1.1, -3.2, 3.85), hc, 190, (0.78, 0.87, 1.0), size=0.45, spot_deg=44)
    add_light("WarmLantern", "SPOT", (1.8, -2.3, 2.55), hc, 120, (1.0, 0.62, 0.32), size=0.55, spot_deg=50)
    add_light("BackRim", "AREA", (-0.3, 2.4, 4.5), hc, 260, (0.48, 0.68, 1.0), size=1.8)
    add_light("EyeFill", "AREA", (0.2, -2.2, 3.05), hc, 30, (0.85, 0.88, 0.96), size=1.2)
    cam = add_cam("CamPortrait", (0.88, -2.45, hc.z + 0.08), (hc.x, hc.y, hc.z - 0.14), lens=55, dof_dist=2.2, fstop=5.6)
    bpy.context.scene.camera = cam
    bpy.context.scene.render.filepath = os.path.join(OUT, "blender_intruder_portrait.png")
    bpy.ops.render.render(write_still=True)

    # --- 2. Scream/Terror close-up (dramatic low-angle red/blue clash, full head & teeth) ---
    clear_lights_and_cams()
    set_world(0.030)
    add_light("RedBelow", "SPOT", (0.15, -2.0, hc.z - 0.90), (hc.x, hc.y, hc.z - 0.14), 145, (1.0, 0.28, 0.20), size=0.40, spot_deg=56)
    add_light("ColdKey", "SPOT", (-1.35, -2.55, hc.z + 0.55), (hc.x, hc.y, hc.z - 0.08), 165, (0.72, 0.84, 1.0), size=0.36, spot_deg=48)
    add_light("BackRim2", "AREA", (0.8, 2.2, hc.z + 0.8), (hc.x, hc.y, hc.z - 0.05), 180, (0.45, 0.65, 0.98), size=1.4)
    add_light("TeethFill", "AREA", (0.0, -2.0, hc.z - 0.18), (hc.x, hc.y, hc.z - 0.18), 26, (0.98, 0.92, 0.86), size=0.9)
    cam2 = add_cam("CamScream", (-0.52, -2.35, hc.z - 0.20), (hc.x, hc.y, hc.z - 0.16), lens=46, dof_dist=1.95, fstop=6.3)
    bpy.context.scene.camera = cam2
    bpy.context.scene.render.filepath = os.path.join(OUT, "blender_intruder_scream.png")
    bpy.ops.render.render(write_still=True)

    # --- 3. Full towering forest silhouette (misty moonlight + warm flashlight front key) ---
    clear_lights_and_cams()
    set_world(0.024)
    configure_render(1080, 1440, samples=64, exposure=0.60)
    add_light("MoonBack", "AREA", (-1.8, 3.6, 5.2), (0.0, 0.0, 2.1), 240, (0.44, 0.66, 0.98), size=2.4)
    add_light("FlashlightFront", "SPOT", (1.8, -4.6, 2.2), (0.0, -0.35, 2.35), 210, (1.0, 0.76, 0.48), size=0.55, spot_deg=40)
    add_light("ColdFill", "AREA", (-2.6, -3.4, 3.8), (0.0, -0.2, 2.3), 85, (0.52, 0.66, 0.92), size=2.0)
    cam3 = add_cam("CamFull", (1.15, -5.6, 1.75), (0.0, -0.15, 1.92), lens=46, dof_dist=5.5, fstop=5.6)
    bpy.context.scene.camera = cam3
    bpy.context.scene.render.filepath = os.path.join(OUT, "blender_intruder_full.png")
    bpy.ops.render.render(write_still=True)
    print("HERO_RENDERS_OK")


main()
