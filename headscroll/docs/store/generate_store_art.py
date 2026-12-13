"""Génère l'icône Play Store (512x512) et la bannière (1024x500) de HeadScroll."""
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

OUT = sys.argv[1]
VIOLET = (124, 92, 255)
PINK = (255, 92, 168)
CYAN = (61, 214, 255)
BG = (10, 10, 18)
WHITE = (255, 255, 255)
FONT = "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"
SS = 4  # supersampling


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def diagonal_gradient(w, h, stops):
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        for x in range(w):
            t = (x / w + y / h) / 2
            if t <= 0.5 or len(stops) == 2:
                c = lerp(stops[0], stops[1], min(t * (len(stops) - 1), 1))
            else:
                c = lerp(stops[1], stops[2], (t - 0.5) * 2)
            px[x, y] = c
    return img


def draw_glyph(d, cx, cy, s, color=WHITE, screen=None):
    """Téléphone arrondi + flèches haut/bas + point « visage » en haut. s = hauteur du téléphone."""
    w, h = s * 0.56, s
    x0, y0 = cx - w / 2, cy - h / 2
    stroke = s * 0.07
    d.rounded_rectangle([x0, y0, x0 + w, y0 + h], radius=s * 0.12, outline=color, width=int(stroke), fill=screen)
    # caméra frontale (le « regard »)
    r = s * 0.035
    d.ellipse([cx - r, y0 + s * 0.09 - r, cx + r, y0 + s * 0.09 + r], fill=color)
    # flèches
    aw, ah = s * 0.17, s * 0.12
    top, bot = cy - s * 0.24, cy + s * 0.30
    d.polygon([(cx, top), (cx + aw, top + ah), (cx - aw, top + ah)], fill=color)
    d.polygon([(cx, bot), (cx + aw, bot - ah), (cx - aw, bot - ah)], fill=color)
    bw = s * 0.055
    d.rounded_rectangle([cx - bw / 2, top + ah * 0.9, cx + bw / 2, bot - ah * 0.9], radius=bw / 2, fill=color)


def icon(size=512):
    S = size * SS
    img = diagonal_gradient(size, size, [VIOLET, PINK]).resize((S, S), Image.BICUBIC)
    # léger halo clair en haut à gauche
    glow = Image.new("L", (S, S), 0)
    ImageDraw.Draw(glow).ellipse([-S * 0.3, -S * 0.4, S * 0.7, S * 0.5], fill=70)
    glow = glow.filter(ImageFilter.GaussianBlur(S * 0.12))
    img = Image.composite(Image.new("RGB", (S, S), WHITE), img, glow)
    # ombre du pictogramme
    shadow = Image.new("L", (S, S), 0)
    draw_glyph(ImageDraw.Draw(shadow), S / 2, S / 2 + S * 0.02, S * 0.62, color=90)
    shadow = shadow.filter(ImageFilter.GaussianBlur(S * 0.025))
    img = Image.composite(Image.new("RGB", (S, S), (40, 20, 90)), img, shadow)
    draw_glyph(ImageDraw.Draw(img), S / 2, S / 2, S * 0.62)
    return img.resize((size, size), Image.LANCZOS)


def banner(w=1024, h=500):
    W, H = w * SS, h * SS
    img = Image.new("RGB", (W, H), BG)
    # halos de couleur
    for (cx, cy, r, col, a) in [(0.78, 0.45, 0.42, VIOLET, 150), (0.95, 0.1, 0.3, PINK, 110), (0.62, 1.0, 0.3, CYAN, 70)]:
        m = Image.new("L", (W, H), 0)
        ImageDraw.Draw(m).ellipse([(cx - r) * W, cy * H - r * W, (cx + r) * W, cy * H + r * W], fill=a)
        m = m.filter(ImageFilter.GaussianBlur(W * 0.08))
        img = Image.composite(Image.new("RGB", (W, H), col), img, m)
    d = ImageDraw.Draw(img)
    # téléphone stylisé à droite
    pcx, pcy, ps = W * 0.77, H * 0.5, H * 0.78
    pw = ps * 0.56
    screen = diagonal_gradient(int(pw), int(ps), [VIOLET, PINK, CYAN])
    mask = Image.new("L", (int(pw), int(ps)), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, pw - 1, ps - 1], radius=ps * 0.12, fill=255)
    img.paste(screen, (int(pcx - pw / 2), int(pcy - ps / 2)), mask)
    draw_glyph(ImageDraw.Draw(img), pcx, pcy, ps)
    # texte
    d = ImageDraw.Draw(img)
    title = ImageFont.truetype(FONT, int(H * 0.17))
    tag = ImageFont.truetype(FONT, int(H * 0.075))
    small = ImageFont.truetype(FONT, int(H * 0.05))
    x = W * 0.07
    d.text((x, H * 0.22), "HeadScroll", font=title, fill=WHITE)
    d.text((x, H * 0.47), "Vos vidéos,", font=tag, fill=WHITE)
    d.text((x, H * 0.57), "sans les mains.", font=tag, fill=(200, 190, 255))
    d.text((x, H * 0.75), "Un mouvement de tête · 100 % local", font=small, fill=(160, 158, 184))
    return img.resize((w, h), Image.LANCZOS)


icon().save(f"{OUT}/icon-512.png", optimize=True)
banner().save(f"{OUT}/feature-graphic-1024x500.png", optimize=True)
print("ok")
