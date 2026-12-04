# Fuentes de los bloques de texto

Hay dos tipos de fuentes para los bloques de texto ("Convertir a texto", cuadros de texto):

- **Incluidas en la app:** viven en `app/src/main/res/font/` y se registran en la lista `builtIn`
  de `app/src/main/java/cl/catalina/cuaderno/ink/FontCatalog.kt`. Son de
  [Google Fonts](https://fonts.google.com) con licencia **SIL OFL** o **Apache 2.0**; sus licencias
  están en `app/src/main/assets/licencias/` (hay que incluirlas con la app).
- **Importadas por la usuaria:** Ajustes → Fuentes → Importar fuente. Se copian a `files/fonts/`,
  van en el grupo "Mis fuentes" y en la copia de seguridad.

El selector muestra cada fuente escrita con su propia letra, agrupada en Favoritas (la estrella),
Manuscritas, Caligráficas, Simples y Mis fuentes. Las favoritas se guardan en
SharedPreferences "fuentes" (clave "favoritas").

Todas tienen los caracteres del español (á é í ó ú ü ñ Ñ ¿ ¡); se revisó con fontTools.
Se descartó **Nanum Pen Script**, que no tiene ninguno.

| Clave (`key`) | Fuente | Archivo | Grupo | Licencia |
|---|---|---|---|---|
| caveat | Caveat | caveat.ttf | Manuscritas | OFL |
| indie_flower | Indie Flower | indie_flower.ttf | Manuscritas | OFL |
| kalam | Kalam | kalam.ttf | Manuscritas | OFL |
| shadows_into_light | Shadows Into Light | shadows_into_light.ttf | Manuscritas | OFL |
| gochi_hand | Gochi Hand | gochi_hand.ttf | Manuscritas | OFL |
| handlee | Handlee | handlee.ttf | Manuscritas | OFL |
| architects_daughter | Architects Daughter | architects_daughter.ttf | Manuscritas | OFL |
| gloria_hallelujah | Gloria Hallelujah | gloria_hallelujah.ttf | Manuscritas | OFL |
| reenie_beanie | Reenie Beanie | reenie_beanie.ttf | Manuscritas | OFL |
| covered_by_your_grace | Covered By Your Grace | covered_by_your_grace.ttf | Manuscritas | OFL |
| mynerve | Mynerve | mynerve.ttf | Manuscritas | OFL |
| dancing_script | Dancing Script | dancing_script.ttf | Caligráficas | OFL |
| pacifico | Pacifico | pacifico.ttf | Caligráficas | OFL |
| satisfy | Satisfy | satisfy.ttf | Caligráficas | Apache 2.0 |
| sacramento | Sacramento | sacramento.ttf | Caligráficas | OFL |
| great_vibes | Great Vibes | great_vibes.ttf | Caligráficas | OFL |
| homemade_apple | Homemade Apple | homemade_apple.ttf | Caligráficas | Apache 2.0 |
| patrick_hand | Patrick Hand | patrick_hand.ttf | Simples | OFL |
| patrick_hand_sc | Patrick Hand SC | patrick_handsc_regular.ttf | Simples | OFL |
| delius | Delius | delius.ttf | Simples | OFL |
| coming_soon | Coming Soon | comingsoon_regular.ttf | Simples | Apache 2.0 |
| pangolin | Pangolin | pangolin_regular.ttf | Simples | OFL |
| schoolbell | Schoolbell | schoolbell.ttf | Simples | Apache 2.0 |
| amatic_sc | Amatic SC | amatic_sc.ttf | Simples | OFL |

## Agregar una fuente a la app (forma 1: en el código)

1. Descarga el `.ttf` (OFL o Apache 2.0, desde fonts.google.com o github.com/google/fonts) y su
   licencia (`OFL.txt` o `LICENSE.txt`).
2. Comprueba que tenga los caracteres del español. Con Python y fontTools:
   ```
   python -c "from fontTools.ttLib import TTFont; cm=TTFont('ARCHIVO.ttf').getBestCmap(); print([c for c in 'áéíóúüñÑ¿¡' if ord(c) not in cm])"
   ```
   Si la lista no está vacía, la fuente no sirve para español.
3. Cópiala a `app/src/main/res/font/` con un nombre **en minúsculas, sin espacios ni guiones**,
   solo letras, números y `_` (regla de Android para recursos). Ej.: `amatic_sc.ttf`.
4. Copia la licencia a `app/src/main/assets/licencias/` (`OFL-nombre.txt` o `APACHE-nombre.txt`).
5. Agrega una línea a la lista `builtIn` de `FontCatalog.kt`, con su grupo:
   ```kotlin
   AppFont("amatic_sc", "Amatic SC", R.font.amatic_sc, S),   // H = Manuscritas, C = Caligráficas, S = Simples
   ```
6. Compila. La fuente aparece sola en el selector.

**Importante:** la clave (`"amatic_sc"`) se guarda en la base de datos junto a cada bloque de texto.
No la cambies ni la borres después de usarla; si una clave desaparece, esos textos se muestran con Caveat.

## Agregar una fuente desde la tablet (forma 2: sin compilar)

Ajustes (⋮ del editor → Ajustes) → tarjeta **Fuentes** → **Importar fuente** → elegir un `.ttf`
u `.otf` con el selector de documentos del sistema (no pide permisos). La app la copia a
`files/fonts/`, comprueba que Android pueda cargarla y la agrega a "Mis fuentes" con la clave
`user:<archivo>`. Desde la misma tarjeta se puede eliminar (los textos que la usaban pasan a Caveat).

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
