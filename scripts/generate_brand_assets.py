#!/usr/bin/env python3
"""Gera os arquivos da identidade visual do Sigilo a partir de uma única geometria.

A marca é o selo de jade: um disco de borda ondulada com uma fechadura, cercado por faixas de
guilhochê (o desenho de linhas entrelaçadas das cédulas). No app ela é desenhada em tempo real por
`app/.../ui/brand/Guilloche.kt` e `Seal.kt`. Este script repete a mesma matemática para produzir o
que precisa existir como arquivo:

  - o ícone do aplicativo: o fundo e a versão monocromática em vetor, e o desenho principal como
    imagem em cada densidade de tela (um vetor com milhares de pontos pesa para o Android abrir);
  - o ícone da tela de abertura, em vetor, nos temas claro e escuro;
  - o banner e o ícone usados no README.

Se a geometria mudar em Guilloche.kt ou Seal.kt, mude aqui também e rode de novo:

    python3 scripts/generate_brand_assets.py

Precisa do Pillow (`pip install pillow`) e das fontes que já estão em `app/src/main/res/font/`.
"""

from __future__ import annotations

import math
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
ASSETS = ROOT / "docs/assets"
FONTS = RES / "font"

TWO_PI = 2 * math.pi

# --- Paleta (a mesma de ui/theme/Color.kt) -------------------------------------------------------
DARK = {
    "background": "#0B0D0C",
    "surface": "#141816",
    "text": "#ECEFED",
    "muted": "#A7B0AB",
    "primary": "#7FDDB6",
    "seal": ("#B9F5DC", "#7FDDB6", "#3FA883"),
    "ink": "#06231A",
}
LIGHT = {
    "background": "#F5F6F4",
    "surface": "#FFFFFF",
    "text": "#111412",
    "muted": "#55605A",
    "primary": "#0E6B4E",
    "seal": ("#3FB389", "#16805E", "#0A5A41"),
    "ink": "#F5F6F4",
}
ICON_BACKGROUND = ("#17281F", "#060908")

# --- Geometria (a mesma de ui/brand/Guilloche.kt e Seal.kt) --------------------------------------
SEAL_SCALLOPS = 12
SEAL_SCALLOP_DEPTH = 0.052


def seal_outline(radius: float = 1.0, steps: int = 360) -> list[tuple[float, float]]:
    """Contorno do selo: círculo de borda ondulada, começando no topo, no sentido horário."""
    points = []
    for step in range(steps + 1):
        angle = TWO_PI * step / steps
        distance = radius * (1 + SEAL_SCALLOP_DEPTH * math.cos(SEAL_SCALLOPS * angle)) / (1 + SEAL_SCALLOP_DEPTH)
        points.append((distance * math.sin(angle), -distance * math.cos(angle)))
    return points


def band_strand(radius, amplitude, lobes, strands, strand, phase=0.0, harmonic=0.0, steps_per_lobe=20):
    """Um fio de uma faixa de guilhochê (veja GuillocheBand.strandPoints)."""
    steps = lobes * steps_per_lobe
    offset = phase + TWO_PI * strand / strands
    points = []
    for step in range(steps + 1):
        angle = TWO_PI * step / steps
        wave = math.cos(lobes * angle + offset) + harmonic * math.cos(2 * lobes * angle - offset)
        distance = radius + amplitude * wave
        points.append((distance * math.cos(angle), distance * math.sin(angle)))
    return points


def band(radius, amplitude, lobes, strands, phase=0.0, harmonic=0.0, steps_per_lobe=20):
    return [band_strand(radius, amplitude, lobes, strands, s, phase, harmonic, steps_per_lobe) for s in range(strands)]


# As duas faixas que cercam o selo no app (OUTER_RING e INNER_RING de Seal.kt).
OUTER_RING = dict(radius=0.90, amplitude=0.075, lobes=24, strands=6, harmonic=0.25)
INNER_RING = dict(radius=0.70, amplitude=0.085, lobes=16, strands=5, harmonic=0.35)
SEAL_SHARE_WITH_RINGS = 0.50


def keyhole(seal_radius: float):
    """Fechadura em coordenadas relativas ao centro do selo (veja drawKeyhole)."""
    head_y = -seal_radius * 0.15
    head_radius = seal_radius * 0.215
    stem = [
        (-head_radius * 0.52, head_y + head_radius * 0.55),
        (head_radius * 0.52, head_y + head_radius * 0.55),
        (head_radius * 0.98, seal_radius * 0.40),
        (-head_radius * 0.98, seal_radius * 0.40),
    ]
    return head_y, head_radius, stem


# --- Vetores do Android ---------------------------------------------------------------------------
VECTOR_HEADER = """<?xml version="1.0" encoding="utf-8"?>
<!-- Gerado por scripts/generate_brand_assets.py. Não edite à mão: mude o script e rode de novo. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
"""

C = 54.0  # centro do ícone adaptativo (108 x 108)

# O ícone adaptativo só garante visível um círculo de 66 de diâmetro no centro. O desenho todo
# (selo e faixa) ocupa 60% da largura: cabe com folga, e também no círculo da tela de abertura.
ICON_MARK_SHARE = 0.60
# No tamanho de um ícone, uma faixa só e um selo maior leem melhor que as duas faixas do app.
ICON_RINGS = [dict(radius=0.90, amplitude=0.075, lobes=18, strands=3, harmonic=0.3)]
ICON_SEAL_SHARE = 0.72

DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}


def seal_arcs(cx: float, cy: float, radius: float) -> str:
    """O contorno do selo em 24 arcos de círculo (12 saliências e 12 reentrâncias).

    É uma aproximação do contorno senoidal de `seal_outline`, indistinguível no tamanho de um
    ícone, que cabe em poucos caracteres: o Android (e o lint) cobram caminhos vetoriais curtos.
    """
    depth = SEAL_SCALLOP_DEPTH
    half_step = math.pi / (2 * SEAL_SCALLOPS)  # meio dente: de um ponto de inflexão ao pico
    middle = radius / (1 + depth)  # raio dos pontos de inflexão
    chord = 2 * middle * math.sin(half_step)
    sagittas = (radius - middle * math.cos(half_step), middle * math.cos(half_step) - radius * (1 - depth) / (1 + depth))
    arc_radii = [(chord ** 2 / 4 + h ** 2) / (2 * h) for h in sagittas]

    def at(index: int) -> tuple[float, float]:
        angle = (2 * index - 1) * half_step  # sentido horário a partir do topo
        return cx + middle * math.sin(angle), cy - middle * math.cos(angle)

    start = at(0)
    out = f"M{start[0]:.1f},{start[1]:.1f}"
    for index in range(1, 2 * SEAL_SCALLOPS + 1):
        bump = index % 2 == 1
        x, y = at(index)
        r = arc_radii[0 if bump else 1]
        out += f"A{r:.1f},{r:.1f} 0,0 {1 if bump else 0},{x:.1f},{y:.1f}"
    return out + "z"


def circle_data(cx, cy, r) -> str:
    return f"M{cx - r:.1f},{cy:.1f}a{r:.1f},{r:.1f} 0,1 0,{2 * r:.1f} 0a{r:.1f},{r:.1f} 0,1 0,{-2 * r:.1f} 0z"


def write_vectors() -> None:
    background = VECTOR_HEADER + '    <path android:pathData="M0,0h108v108h-108z">\n'
    background += f"""        <aapt:attr name="android:fillColor">
            <gradient
                android:centerX="{C}"
                android:centerY="{C - 6}"
                android:gradientRadius="70"
                android:type="radial">
                <item android:color="{ICON_BACKGROUND[0]}" android:offset="0" />
                <item android:color="{ICON_BACKGROUND[1]}" android:offset="1" />
            </gradient>
        </aapt:attr>
    </path>
</vector>
"""
    (RES / "drawable/ic_launcher_background.xml").write_text(background, encoding="utf-8")

    # Monocromático: só a silhueta, com a fechadura vazada. O Android pinta com a cor do tema.
    radius = 108 * ICON_MARK_SHARE / 2 * 0.86
    head_y, head_radius, stem = keyhole(radius)
    stem_path = "M" + "L".join(f"{C + x:.1f},{C + y:.1f}" for x, y in stem) + "z"
    silhouette = seal_arcs(C, C, radius) + circle_data(C, C + head_y, head_radius) + stem_path
    mono = VECTOR_HEADER.replace('    xmlns:aapt="http://schemas.android.com/aapt"\n', "")
    mono += f'    <path\n        android:fillColor="#000000"\n        android:fillType="evenOdd"\n        android:pathData="{silhouette}" />\n</vector>\n'
    (RES / "drawable/ic_launcher_monochrome.xml").write_text(mono, encoding="utf-8")

    # Tela de abertura: o selo nas cores de cada tema, para emendar com o selo da tela seguinte. O
    # Android desenha este ícone bem maior que o do aplicativo (288 dp), e uma imagem ampliada
    # sairia borrada; em vetor, só com o selo (sem as faixas de guilhochê), fica nítido e leve.
    (RES / "drawable/ic_splash.xml").write_text(splash_vector(LIGHT), encoding="utf-8")
    night = RES / "drawable-night"
    night.mkdir(exist_ok=True)
    (night / "ic_splash.xml").write_text(splash_vector(DARK), encoding="utf-8")


def splash_vector(palette) -> str:
    """O selo, sozinho, dentro do círculo de 2/3 que a tela de abertura garante visível."""
    radius = 25.0
    seal = palette["seal"]
    ink = palette["ink"]
    outline = seal_arcs(C, C, radius)
    head_y, head_radius, stem = keyhole(radius)
    stem_path = "M" + "L".join(f"{C + x:.1f},{C + y:.1f}" for x, y in stem) + "z"
    light_x, light_y, light_r = C - radius * 0.38, C - radius * 0.46, radius * 0.95
    return VECTOR_HEADER + f"""    <path android:pathData="{outline}">
        <aapt:attr name="android:fillColor">
            <gradient
                android:endX="{C + radius}"
                android:endY="{C + radius}"
                android:startX="{C - radius}"
                android:startY="{C - radius}"
                android:type="linear">
                <item android:color="{seal[0]}" android:offset="0" />
                <item android:color="{seal[1]}" android:offset="0.5" />
                <item android:color="{seal[2]}" android:offset="1" />
            </gradient>
        </aapt:attr>
    </path>
    <group>
        <clip-path android:pathData="{outline}" />
        <path android:pathData="{circle_data(light_x, light_y, light_r)}">
            <aapt:attr name="android:fillColor">
                <gradient
                    android:centerX="{light_x:.1f}"
                    android:centerY="{light_y:.1f}"
                    android:gradientRadius="{light_r:.1f}"
                    android:type="radial">
                    <item android:color="#6BFFFFFF" android:offset="0" />
                    <item android:color="#00FFFFFF" android:offset="1" />
                </gradient>
            </aapt:attr>
        </path>
    </group>
    <path
        android:pathData="{seal_arcs(C, C, radius * 0.84)}"
        android:strokeAlpha="0.26"
        android:strokeColor="{ink}"
        android:strokeWidth="{radius * 0.028:.2f}" />
    <path
        android:fillColor="{ink}"
        android:pathData="{circle_data(C, C + head_y, head_radius)}" />
    <path
        android:fillColor="{ink}"
        android:pathData="{stem_path}"
        android:strokeColor="{ink}"
        android:strokeLineJoin="round"
        android:strokeWidth="{head_radius * 0.26:.2f}" />
</vector>
"""


# --- Imagens do README ----------------------------------------------------------------------------
def write_images() -> None:
    from PIL import Image, ImageDraw, ImageFilter, ImageFont

    scale = 3  # desenha maior e reduz, para as linhas finas saírem suaves

    def rgb(color: str, alpha: float = 1.0):
        color = color.lstrip("#")
        return tuple(int(color[i:i + 2], 16) for i in (0, 2, 4)) + (round(255 * alpha),)

    def fraunces(size, weight=560, optical=144, soft=30):
        font = ImageFont.truetype(str(FONTS / "fraunces.ttf"), size)
        values = []
        for axis in font.get_variation_axes():
            name = axis["name"].decode() if isinstance(axis["name"], bytes) else axis["name"]
            values.append({"Optical Size": optical, "Weight": weight, "Softness": soft, "Wonky": 0}.get(name, axis["default"]))
        font.set_variation_by_axes(values)
        return font

    def manrope(size, weight=500):
        font = ImageFont.truetype(str(FONTS / "manrope.ttf"), size)
        font.set_variation_by_axes([weight])
        return font

    def polyline(draw, points, cx, cy, radius, color, width):
        draw.line([(cx + x * radius, cy + y * radius) for x, y in points], fill=color, width=width, joint="curve")

    def draw_mark(image, cx, cy, size, palette, rings=((OUTER_RING, 0.46), (INNER_RING, 0.66)), seal_share=SEAL_SHARE_WITH_RINGS, line=0.0042):
        """O mesmo desenho de SealMark: faixas de guilhochê, sombra, selo em relevo e fechadura."""
        half = size / 2
        lines = Image.new("RGBA", image.size, (0, 0, 0, 0))
        pen = ImageDraw.Draw(lines)
        width = max(1, round(size * line))
        for spec, alpha in rings:
            for strand in band(**spec):
                polyline(pen, strand, cx, cy, half, rgb(palette["primary"], alpha), width)
        image.alpha_composite(lines)

        seal_radius = half * seal_share
        shadow = Image.new("RGBA", image.size, (0, 0, 0, 0))
        ImageDraw.Draw(shadow).ellipse(
            [cx - seal_radius, cy - seal_radius * 0.84, cx + seal_radius, cy + seal_radius * 1.16],
            fill=(0, 0, 0, 120 if palette is DARK else 60),
        )
        image.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(seal_radius * 0.22)))

        box = round(seal_radius * 2) + 4
        relief = Image.new("RGBA", (box, box))
        start, middle, end = (rgb(c) for c in palette["seal"])
        pixels = relief.load()
        for y in range(box):
            for x in range(box):
                t = (x + y) / (2 * (box - 1))
                a, b, u = (start, middle, t * 2) if t < 0.5 else (middle, end, (t - 0.5) * 2)
                pixels[x, y] = tuple(round(a[i] + (b[i] - a[i]) * u) for i in range(3)) + (255,)
        highlight = Image.new("RGBA", (box, box), (0, 0, 0, 0))
        light_r = seal_radius * 0.95
        lx, ly = box / 2 - seal_radius * 0.38, box / 2 - seal_radius * 0.46
        ImageDraw.Draw(highlight).ellipse([lx - light_r * 0.55, ly - light_r * 0.55, lx + light_r * 0.55, ly + light_r * 0.55], fill=(255, 255, 255, 110))
        relief.alpha_composite(highlight.filter(ImageFilter.GaussianBlur(light_r * 0.36)))
        mask = Image.new("L", (box, box), 0)
        ImageDraw.Draw(mask).polygon([(box / 2 + x * seal_radius, box / 2 + y * seal_radius) for x, y in seal_outline()], fill=255)
        image.paste(relief, (round(cx - box / 2), round(cy - box / 2)), mask)

        # O friso gravado é translúcido: vai numa camada própria, porque o Pillow, ao desenhar direto
        # na imagem, troca os pixels em vez de misturá-los.
        frieze = Image.new("RGBA", image.size, (0, 0, 0, 0))
        polyline(ImageDraw.Draw(frieze), seal_outline(), cx, cy, seal_radius * 0.84, rgb(palette["ink"], 0.26), max(1, round(seal_radius * 0.028)))
        image.alpha_composite(frieze)

        pen = ImageDraw.Draw(image)
        ink = rgb(palette["ink"])
        head_y, head_radius, stem = keyhole(seal_radius)
        pen.ellipse([cx - head_radius, cy + head_y - head_radius, cx + head_radius, cy + head_y + head_radius], fill=ink)
        polygon = [(cx + x, cy + y) for x, y in stem]
        pen.polygon(polygon, fill=ink)
        pen.line(polygon + polygon[:1], fill=ink, width=max(1, round(head_radius * 0.26)), joint="curve")

    def glow(image, cx, cy, radius, color, strength):
        layer = Image.new("RGBA", image.size, (0, 0, 0, 0))
        ImageDraw.Draw(layer).ellipse([cx - radius, cy - radius, cx + radius, cy + radius], fill=rgb(color, strength))
        image.alpha_composite(layer.filter(ImageFilter.GaussianBlur(radius * 0.5)))

    def watermark(image, cx, cy, reach, color, alpha):
        layer = Image.new("RGBA", image.size, (0, 0, 0, 0))
        pen = ImageDraw.Draw(layer)
        for spec in (
            dict(radius=0.90, amplitude=0.085, lobes=36, strands=8, harmonic=0.3),
            dict(radius=0.68, amplitude=0.095, lobes=24, strands=7, harmonic=0.4),
            dict(radius=0.44, amplitude=0.10, lobes=16, strands=6, harmonic=0.2),
            dict(radius=0.20, amplitude=0.09, lobes=9, strands=5),
        ):
            for strand in band(**spec):
                polyline(pen, strand, cx, cy, reach, rgb(color, alpha), scale)
        image.alpha_composite(layer)

    def banner(palette, name):
        width, height = 1280 * scale, 400 * scale
        image = Image.new("RGBA", (width, height), rgb(palette["background"]))
        glow(image, width * 0.22, height * 0.25, height * 0.9, palette["primary"], 0.16 if palette is DARK else 0.13)
        watermark(image, width * 0.99, height * 0.02, height * 1.15, palette["text"], 0.045)
        draw_mark(image, 250 * scale, 200 * scale, 300 * scale, palette)
        pen = ImageDraw.Draw(image)
        pen.text((460 * scale, 104 * scale), "Sigilo", font=fraunces(104 * scale), fill=rgb(palette["text"]))
        pen.text((466 * scale, 232 * scale), "Cofre de senhas para Android.", font=manrope(30 * scale, 600), fill=rgb(palette["text"]))
        pen.text(
            (466 * scale, 276 * scale),
            "Local, offline e com o histórico de cada senha.",
            font=manrope(24 * scale, 500),
            fill=rgb(palette["muted"]),
        )
        corners = Image.new("L", (width, height), 0)
        ImageDraw.Draw(corners).rounded_rectangle([0, 0, width - 1, height - 1], radius=28 * scale, fill=255)
        image.putalpha(corners)
        # WebP com perdas bem baixas: as linhas finas do guilhochê pesam quase 1 MB em PNG.
        image.resize((1280 * 2, 400 * 2), Image.LANCZOS).save(ASSETS / name, quality=92, method=6)

    icon_rings = tuple((spec, 0.66) for spec in ICON_RINGS)

    def icon_mark(canvas, palette, with_glow):
        """O desenho principal do ícone, sobre fundo transparente, num quadrado de [canvas] pixels."""
        image = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))
        if with_glow:
            glow(image, canvas / 2, canvas / 2, canvas * 0.30, palette["primary"], 0.22)
        draw_mark(image, canvas / 2, canvas / 2, canvas * ICON_MARK_SHARE, palette, icon_rings, ICON_SEAL_SHARE, line=0.0085)
        return image

    def app_icon():
        size = 512 * scale
        tile = Image.new("RGBA", (size, size), rgb(ICON_BACKGROUND[1]))
        glow(tile, size / 2, size * 0.44, size * 0.55, ICON_BACKGROUND[0], 1.0)
        tile.alpha_composite(icon_mark(size, DARK, with_glow=True).resize((size, size)))
        # No README o ícone aparece maior que no celular; o desenho ocupa mais do quadrado.
        zoom = tile.resize((round(size * 1.28),) * 2, Image.LANCZOS)
        offset = (zoom.width - size) // 2
        tile = zoom.crop((offset, offset, offset + size, offset + size))
        image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        mask = Image.new("L", (size, size), 0)
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, size - 1, size - 1], radius=size * 0.225, fill=255)
        image.paste(tile, (0, 0), mask)
        image.resize((512, 512), Image.LANCZOS).save(ASSETS / "icon.png", optimize=True)

    def android_icons():
        """Desenha uma vez bem grande e reduz para cada densidade, para as linhas finas saírem suaves."""
        master = 108 * 16
        sources = {("mipmap", "ic_launcher_foreground"): icon_mark(master, DARK, with_glow=True)}
        for (folder, name), image in sources.items():
            for density, factor in DENSITIES.items():
                target = RES / f"{folder}-{density}"
                target.mkdir(exist_ok=True)
                pixels = round(108 * factor)
                # WebP sem perdas: os mesmos pixels do PNG em cerca de metade do tamanho.
                image.resize((pixels, pixels), Image.LANCZOS).save(target / f"{name}.webp", lossless=True, quality=100, method=6)

    ASSETS.mkdir(parents=True, exist_ok=True)
    android_icons()
    banner(DARK, "banner-dark.webp")
    banner(LIGHT, "banner-light.webp")
    app_icon()


if __name__ == "__main__":
    write_vectors()
    write_images()
    print("Identidade gerada.")
