#!/usr/bin/env python3
"""Gera as texturas reduzidas do build "Otimizado" (app/src/opt/assets/mod/...).

Le os assets normais (app/src/main/assets/mod) e grava SO o que muda: PNGs menores + scales.json.
O flavor "opt" do Gradle sobrescreve os arquivos de mesmo nome do main, entao o jogo carrega
texturas ~50% menores (menos memoria de GPU = menos travada). O XML continua o mesmo: as
coordenadas do atlas sao sempre no tamanho original e o fator fica em scales.json.

Uso: python3 tools/make_opt_assets.py
"""
import json, os, shutil
from fractions import Fraction
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src")
MAIN = os.path.join(ROOT, "main", "assets", "mod")
OPT = os.path.join(ROOT, "opt", "assets", "mod")

# (prefixo do caminho em minusculas) -> fator extra
RULES = [
    ("images/sonicstages/", 0.5),
    ("images/javier mundo/", 0.5),
    ("images/characters/boyfriend.png", 0.7),
    ("images/characters/sonicassets.png", 0.7),
    ("images/characters/javier.png", 0.7),
    ("images/characters/javier quieto.png", 0.7),
    ("images/javiergrito.png", 0.7),
]

def extra(rel):
    for pre, f in RULES:
        if rel.lower().startswith(pre):
            return f
    return None

def main():
    if os.path.isdir(os.path.join(ROOT, "opt")):
        shutil.rmtree(os.path.join(ROOT, "opt"))
    scales = json.load(open(os.path.join(MAIN, "scales.json")))
    index = open(os.path.join(MAIN, "index.txt"), encoding="utf-8").read().split("\n")
    out_scales = dict(scales)
    n = 0
    for rel in index:
        rel = rel.strip()
        f = extra(rel) if rel.lower().endswith(".png") else None
        if not f:
            continue
        im = Image.open(os.path.join(MAIN, rel)).convert("RGBA")
        fr = Fraction(f).limit_denominator(20)
        # completa com transparente ate a largura/altura serem multiplos do denominador,
        # assim a reducao e exata e o fator vale igual nos dois eixos
        w, h = im.size
        pw, ph = -(-w // fr.denominator) * fr.denominator, -(-h // fr.denominator) * fr.denominator
        if (pw, ph) != (w, h):
            canvas = Image.new("RGBA", (pw, ph), (0, 0, 0, 0)); canvas.paste(im, (0, 0)); im = canvas
        nw, nh = pw * fr.numerator // fr.denominator, ph * fr.numerator // fr.denominator
        im = im.resize((nw, nh), Image.LANCZOS)
        dst = os.path.join(OPT, rel); os.makedirs(os.path.dirname(dst), exist_ok=True)
        im.save(dst, optimize=True)
        key = rel.lower()
        out_scales[key] = round(scales.get(key, 1.0) * float(fr), 6)
        n += 1
        print(f"{rel}: {w}x{h} -> {nw}x{nh} (k={out_scales[key]})")
    os.makedirs(OPT, exist_ok=True)
    json.dump(out_scales, open(os.path.join(OPT, "scales.json"), "w"), indent=1)
    print(n, "texturas reduzidas")

if __name__ == "__main__":
    main()
