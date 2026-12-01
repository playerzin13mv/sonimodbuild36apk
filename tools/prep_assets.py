#!/usr/bin/env python3
"""Prepara o mod original (Psych Engine) como assets do APK.

Uso: python3 tools/prep_assets.py <pasta_do_mod> <app/src/main/assets/mod>

- copia apenas o que o port nativo usa (jsons, imagens, fontes, sons, musicas)
- reduz imagens grandes (texturas > 4096 quebram o canvas acelerado do Android e
  atlases gigantes estouram memoria). O fator fica em scales.json e o engine
  compensa sozinho, entao nada muda visualmente.
- gera index.txt (lista de arquivos) para o engine achar arquivos sem diferenciar
  maiusculas/minusculas (ex.: 'characters/sonicAssets' -> SonicAssets.png).
"""
import json, os, shutil, sys
from PIL import Image

SKIP_DIRS = {"shaders", "scripts", "custom_events", "custom_notetypes", "music", "videos"}
SKIP_FILES = {"readme.txt", "sonicstages.zip", "javiergrito.png", "javiergrito.xml"}
# fator de reducao por regra: (largura*altura minimos) -> fator
def factor(w, h):
    if max(w, h) > 4096: return 0.5
    if w * h > 2_500_000: return 0.75   # fundos 1920x1080 etc.
    if w >= 1900 and h >= 1000: return 0.75
    return 1.0

def main(src, dst):
    if os.path.isdir(dst): shutil.rmtree(dst)
    scales, index = {}, []
    for root, dirs, files in os.walk(src):
        dirs[:] = [d for d in dirs if d.lower() not in SKIP_DIRS]
        for f in files:
            if f.lower() in SKIP_FILES: continue
            full = os.path.join(root, f)
            rel = os.path.relpath(full, src).replace(os.sep, "/")
            out = os.path.join(dst, rel); os.makedirs(os.path.dirname(out), exist_ok=True)
            if f.lower().endswith(".png"):
                im = Image.open(full); w, h = im.size; k = factor(w, h)
                if k < 1.0:
                    im = im.resize((round(w * k), round(h * k)), Image.LANCZOS)
                    scales[rel.lower()] = round(im.size[0] / w, 6)
                    im.save(out, optimize=True)
                else:
                    shutil.copyfile(full, out)
            else:
                shutil.copyfile(full, out)
            index.append(rel)
    json.dump(scales, open(os.path.join(dst, "scales.json"), "w"), indent=1)
    open(os.path.join(dst, "index.txt"), "w", encoding="utf-8").write("\n".join(sorted(index)))
    print(len(index), "arquivos;", len(scales), "imagens reduzidas")

if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
