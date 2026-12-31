import AppKit
// Обложка из арта главного меню (рендер Blender, не игровой кадр) и логотипа сборки.
let root = "../../pack/config/fancymenu/assets/"
func load(_ p: String) -> CGImage {
    let s = CGImageSourceCreateWithURL(URL(fileURLWithPath: p) as CFURL, nil)!
    return CGImageSourceCreateImageAtIndex(s, 0, nil)!
}
let art = load(root + "menu_background.png"), logo = load(root + "logo.png")
let lamp = NSColor(srgbRed: 1.0, green: 0.74, blue: 0.45, alpha: 1)

/// crop — в пикселях арта, отсчёт сверху; всё остальное — в пикселях результата, отсчёт снизу.
func render(_ out: String, _ w: Int, _ h: Int, _ crop: CGRect, _ draw: (CGContext) -> Void) {
    let c = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0,
                      space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
    c.interpolationQuality = .high
    c.draw(art.cropping(to: crop)!, in: CGRect(x: 0, y: 0, width: w, height: h))
    // мягкий подъём теней, чтобы миниатюра не была чёрным квадратом
    c.setBlendMode(.screen); c.setAlpha(0.28)
    c.draw(art.cropping(to: crop)!, in: CGRect(x: 0, y: 0, width: w, height: h))
    c.setBlendMode(.normal); c.setAlpha(1)
    NSGraphicsContext.current = NSGraphicsContext(cgContext: c, flipped: false)
    draw(c)
    let d = CGImageDestinationCreateWithURL(URL(fileURLWithPath: out) as CFURL, "public.png" as CFString, 1, nil)!
    CGImageDestinationAddImage(d, c.makeImage()!, nil); CGImageDestinationFinalize(d)
}
func shade(_ c: CGContext, _ w: Int, _ h: Int) {
    let g = CGGradient(colorsSpace: CGColorSpace(name: CGColorSpace.sRGB)!,
        colors: [NSColor.black.withAlphaComponent(0.85).cgColor, NSColor.black.withAlphaComponent(0).cgColor] as CFArray, locations: [0, 1])!
    c.drawLinearGradient(g, start: .zero, end: CGPoint(x: 0, y: h), options: [])
}
func text(_ s: String, _ size: CGFloat, _ kern: CGFloat, _ color: NSColor, centerX: CGFloat, y: CGFloat) {
    let sh = NSShadow(); sh.shadowColor = .black; sh.shadowBlurRadius = size * 0.25
    let a = NSAttributedString(string: s, attributes: [.font: NSFont(name: "DINCondensed-Bold", size: size)!,
        .foregroundColor: color, .kern: kern, .shadow: sh])
    a.draw(at: CGPoint(x: centerX - (a.size().width - kern) / 2, y: y))
}
func mark(_ c: CGContext, centerX: CGFloat, y: CGFloat, width: CGFloat) {
    let h = width * CGFloat(logo.height) / CGFloat(logo.width)
    c.draw(logo, in: CGRect(x: centerX - width / 2, y: y, width: width, height: h))
}

render("banner_1920x640.png", 1920, 640, CGRect(x: 0, y: 220, width: 1920, height: 640)) { c in
    shade(c, 1920, 420)
    mark(c, centerX: 560, y: 225, width: 700)
    text("THE  LAST  SHIFT", 92, 14, lamp, centerX: 560, y: 105)
    text("A CO-OP WINTER HORROR  ·  FABRIC 1.21.1", 34, 6, NSColor(white: 0.72, alpha: 1), centerX: 560, y: 62)
}
render("avatar_400.png", 400, 400, CGRect(x: 1060, y: 385, width: 390, height: 390)) { c in
    // ещё один подъём теней: на маленькой иконке Intruder иначе не виден
    c.setBlendMode(.screen); c.setAlpha(0.55)
    c.draw(art.cropping(to: CGRect(x: 1060, y: 385, width: 390, height: 390))!, in: CGRect(x: 0, y: 0, width: 400, height: 400))
    c.setBlendMode(.normal); c.setAlpha(1)
    shade(c, 400, 170)
    mark(c, centerX: 200, y: 46, width: 250)
    text("LAST SHIFT", 40, 7, lamp, centerX: 200, y: 8)
}

// Иконки трёх модов для их страниц CurseForge
func icon(_ out: String, _ crop: CGRect, _ big: String, _ small: String) {
    render(out, 400, 400, crop) { c in
        c.setBlendMode(.screen); c.setAlpha(0.5)
        c.draw(art.cropping(to: crop)!, in: CGRect(x: 0, y: 0, width: 400, height: 400))
        c.setBlendMode(.normal); c.setAlpha(1)
        shade(c, 400, 300)
        text(big, 84, 6, NSColor(white: 0.92, alpha: 1), centerX: 200, y: 70)
        text(small, 46, 8, lamp, centerX: 200, y: 26)
    }
}
icon("mod_slavikihorror.png", CGRect(x: 1060, y: 385, width: 390, height: 390), "INTRUDER", "SLAVIK HORROR")
icon("mod_drist_cam.png", CGRect(x: 1230, y: 420, width: 340, height: 340), "DRIST CAM", "LIVE CAMERA")
icon("mod_drist_cam_api.png", CGRect(x: 1230, y: 420, width: 340, height: 340), "DRIST CAM", "A P I")
