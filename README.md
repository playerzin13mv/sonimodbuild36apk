# sonimodbuild36apk

Port **nativo Android** (Java + Canvas, sem Haxe/HaxeFlixel) do mod `sonimodbuild36`
(Psych Engine, Sonic.exe, música `song342`).

## Gerar o APK
**Opção A – GitHub Actions (sem instalar nada):** suba esta pasta num repositório;
o workflow `.github/workflows/build.yml` compila e publica `sonimodbuild36apk-debug.apk`
em *Actions → Artifacts*.

**Opção B – Android Studio:** `File > Open` nesta pasta → *Build > Build APK(s)*.
Ou, com JDK 17 + Android SDK 34 + Gradle 8.7: `gradle assembleDebug`
(saída: `app/build/outputs/apk/<variante>/debug/SonicMod-*.apk`).

## 4 APKs
O build gera 4 APKs (podem ficar instalados juntos, cada um tem seu applicationId):

| Arquivo | Idioma | Desempenho |
|---|---|---|
| `SonicMod-Portugues.apk` | Português | normal |
| `SonicMod-Portugues-Otimizado.apk` | Português | otimizado |
| `SonicMod-Ingles.apk` | Inglês | normal |
| `SonicMod-Ingles-Otimizado.apk` | Inglês | otimizado |

O **otimizado** usa texturas menores (`app/src/opt/assets`, geradas por `tools/make_opt_assets.py`
a partir dos assets normais) e desenha numa superfície de até 720p (o Android estica pra tela).
Rode `python3 tools/make_opt_assets.py` sempre que mudar uma imagem de stage/personagem/jumpscare.
Todos têm a opção **Mostrar FPS** no menu.

## Assets base do FNF (não vieram no zip do mod)
O mod referencia arquivos que ficam no Psych Engine, não no mod. Sem eles o jogo roda
com placeholders desenhados por código (setas coloridas, BF/GF como silhuetas).
Para ficar igual ao original, coloque na pasta do mod (`sonimodbuild36/images/...`):

- ~~`characters/BOYFRIEND.png` + `.xml`~~ (já incluído: montado a partir dos GIFs do BF)
- `characters/GF_assets.png` + `.xml`
- `NOTE_assets.png` + `.xml`  (setas e notas)
- ~~`icons/bf.png`~~ (já incluído), `icons/gf.png`

e rode de novo:

    python3 tools/prep_assets.py <pasta_sonimodbuild36> app/src/main/assets/mod

(precisa de Pillow). O script também reduz texturas gigantes (ex.: atlas 8192x4096
do Sonic) para não estourar memória/limite de textura no celular.

## O que foi portado
Chart `psych_v1`, atlases Sparrow, personagens/animações/offsets, stages JSON (camadas,
scroll factor), câmera + zoom, notas e sustains, julgamentos, vida, score, pausa,
game over, intro "SonicZone" (SonicZone.lua), scroll 2x do oponente ([P.E] lua),
eventos: Set GF Speed, Add Camera Zoom, Change Character, Change Stage JSON,
Play Animation, Screen Shake, sonicSpook (jumpscare + scrimer.ogg),
glitch/freeze do beat 127 (events.lua).

## Diferenças / suposições
- Lua e HScript **não** são interpretados; a lógica foi reescrita em Java.
- `fadefx` e `UI b gon` são eventos customizados cujo script não veio no zip:
  implementados por suposição (fade para preto / esconder a HUD).
- Ao fim da música o original chama `os.exit()`; aqui mostra a tela de resultado.
- Controles: 4 colunas da tela inteira (multitoque). Downscroll no menu.
- Fora do escopo: menus do Psych, opções do `settings.json`, conquistas, créditos,
  shaders, `javiergrito` (não referenciado pelo chart).
