# Fuentes de los bloques de texto

Las fuentes viven en `app/src/main/res/font/` y se registran en
`app/src/main/java/cl/catalina/cuaderno/ink/FontCatalog.kt`.
Todas son de [Google Fonts](https://fonts.google.com) con licencia **SIL Open Font License (OFL)**;
sus licencias están en `app/src/main/assets/licencias/` (la OFL exige incluirlas con la app).

| Clave (`key`) | Fuente | Archivo |
|---|---|---|
| caveat | Caveat | caveat.ttf |
| patrick_hand | Patrick Hand | patrick_hand.ttf |
| dancing_script | Dancing Script | dancing_script.ttf |
| indie_flower | Indie Flower | indie_flower.ttf |
| kalam | Kalam | kalam.ttf |
| shadows_into_light | Shadows Into Light | shadows_into_light.ttf |
| gochi_hand | Gochi Hand | gochi_hand.ttf |
| pacifico | Pacifico | pacifico.ttf |

## Agregar una fuente

1. Descarga el `.ttf` (de preferencia con licencia OFL, desde fonts.google.com o
   github.com/google/fonts) y su archivo `OFL.txt`.
2. Cópialo a `app/src/main/res/font/` con un nombre **en minúsculas, sin espacios ni guiones**,
   solo letras, números y `_` (regla de Android para recursos). Ej.: `amatic_sc.ttf`.
3. Copia la licencia a `app/src/main/assets/licencias/OFL-amaticsc.txt`.
4. Agrega una línea a la lista `fonts` de `FontCatalog.kt`:
   ```kotlin
   AppFont("amatic_sc", "Amatic SC", R.font.amatic_sc),
   ```
5. Compila. La fuente aparece sola en los selectores de "Convertir a texto" y "Editar texto".

**Importante:** la clave (`"amatic_sc"`) se guarda en la base de datos junto a cada bloque de texto.
No la cambies ni la borres después de usarla; si una clave desaparece, esos textos se muestran con Caveat.

## Fuentes de la interfaz (rediseño "vidrio")

Estas no aparecen en los selectores de texto: son de la interfaz y se usan desde `ui/theme/`.

| Archivo | Fuente | Uso | Licencia |
|---|---|---|---|
| `inter.ttf` | Inter (variable, todos los grosores) | toda la interfaz (`InterFamily`) | OFL (`assets/licencias/OFL-inter.txt`) |
| `playfair_display.ttf` | Playfair Display (variable) | solo títulos grandes (`SerifFamily`, `TitleSerif`) | OFL (`assets/licencias/OFL-playfairdisplay.txt`) |
| `symbols_outlined.ttf` | Material Symbols Outlined, recortada | íconos (`Sym` + `SymbolIcon`) | Apache 2.0 (`assets/licencias/APACHE-material-symbols.txt`) |

### Agregar un ícono

La fuente de íconos original pesa 15 MB, así que se guarda recortada (solo los íconos usados,
grosor 300 fijo, conserva el eje FILL de relleno). Para sumar uno:

1. Busca su nombre en fonts.google.com/icons (estilo Outlined), p. ej. `calendar_month`.
2. Agrégalo a `docs/fuentes/symbols.txt`.
3. Descarga la fuente completa y su lista de códigos (una sola vez):
   `MaterialSymbolsOutlined[FILL,GRAD,opsz,wght].ttf` y `.codepoints` desde
   github.com/google/material-design-icons/tree/master/variablefont.
4. Con Python y `pip install fonttools`, ejecuta desde la raíz del proyecto:
   ```
   python docs/fuentes/make_symbols.py RUTA/MaterialSymbolsOutlined[...].ttf RUTA/MaterialSymbolsOutlined[...].codepoints app/src/main/res/font/symbols_outlined.ttf app/src/main/java/cl/catalina/cuaderno/ui/theme/Sym.kt docs/fuentes/symbols.txt
   ```
   Esto regenera la fuente y `Sym.kt` (p. ej. `Sym.calendarMonth`).
