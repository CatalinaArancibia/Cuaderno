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
