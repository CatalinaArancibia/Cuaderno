# Proyecto "Cuaderno" — instrucciones para Claude Code

## Contexto
Proyecto nuevo de Android Studio (Empty Activity, Kotlin, Jetpack Compose, Kotlin DSL, minSdk 26, package cl.catalina.cuaderno). Quiero construir "Cuaderno": una app personal de notas a mano para mi tablet TCL TAB A1 Plus con el lápiz TCL T-Pen 2 original, al estilo de GoodNotes, FreeNotes o Kilonotes, sin anuncios ni rastreo. Soy estudiante de Ingeniería en Informática: sé programar, pero soy nueva en Android, así que explícame brevemente qué hace cada archivo que crees o modifiques.

## Stack
- Kotlin + Jetpack Compose (Material 3), arquitectura MVVM (ViewModel + StateFlow), Room para persistencia, kotlinx.serialization donde sirva.
- Motor de dibujo: evalúa primero Jetpack Ink (androidx.ink) junto con el renderizado de baja latencia de androidx.graphics. Si no está lo bastante estable o no cubre lo que necesito, usa un motor propio sobre Canvas con caché en Bitmap. Antes de empezar, explícame en 3–4 líneas qué elegiste y por qué.
- ML Kit Digital Ink Recognition (on-device) para reconocer escritura en español.
- android.graphics.pdf.PdfRenderer para mostrar PDFs y PdfDocument para exportarlos.
- No agregues otras librerías de terceros sin preguntarme.

## Modelo de datos
Categoría (ej. "Semestre 7", "Personal") → Cuaderno (nombre, portada, tipo de hoja por defecto, PDF de origen opcional) → Página (tipo de hoja o página de PDF de fondo, orden, marcador opcional) → Elementos:
- Trazo: herramienta, color, grosor base, puntos (x, y, presión, tiempo, inclinación si está disponible)
- Línea divisoria: inicio, fin, estilo, color, grosor
- Figura: tipo, geometría, color, grosor
- Bloque de texto: texto, fuente, tamaño, color, posición, rotación (viene de convertir la escritura o del teclado)
- Imagen: archivo interno, posición, tamaño, rotación
  Además, un índice de búsqueda con el texto reconocido por página.

## Funciones

### 1. Biblioteca de cuadernos
- Sección de cuadernos agrupados por categorías plegables (ej. semestres). Crear, renombrar, reordenar y eliminar categorías.
- Crear, renombrar, mover entre categorías, duplicar y eliminar cuadernos (con confirmación).
- Portadas: un set prediseñado (colores lisos y patrones dibujados con código) y opción de usar una imagen propia con el Photo Picker de Android (sin pedir permisos de almacenamiento). La imagen se copia al almacenamiento interno.
- Vista en grilla con la portada y el nombre; búsqueda por nombre de cuaderno.
- Botón "Importar PDF" que crea un cuaderno nuevo a partir de un PDF (ver punto 10).

### 2. Hojas
- Tipos: blanca, rayada, punteada y cuadriculada; colores de papel blanco, crema y oscuro.
- Tipo de hoja por defecto en cada cuaderno, con la posibilidad de cambiarlo por página.
- Tamaño A4 vertical. Agregar, duplicar y eliminar páginas.

### 3. Herramientas de escritura (cada una con su propio color y grosor recordados)
- Bolígrafo: grosor casi constante, con una leve variación por presión.
- Pluma (fuente): grosor según la presión y según la dirección del trazo, simulando una punta biselada con un ángulo configurable.
- Lápiz: textura granulada; la opacidad y el grosor varían con la presión.
- Marcador / destacador: semitransparente, punta plana, y se dibuja DEBAJO de la tinta y del texto para no taparlos.
- Paleta de colores por herramienta (8–10 predefinidos), un selector de color personalizado y 5 colores favoritos fijables.
- Slider de grosor con vista previa del trazo.
- Suavizado opcional y ligero del trazo, ajustable en ajustes (0 = desactivado).

### 4. Borrador
- Borrador de trazo completo con cursor circular visible: todo elemento que toque el círculo se elimina entero. El tamaño del círculo es ajustable.
- Borrador con lazo: dibujo un contorno libre y se eliminan los elementos que quedan dentro.
- Si el T-Pen 2 tiene botón lateral, mantenerlo presionado activa el borrador temporalmente (detecta BUTTON_STYLUS_PRIMARY / TOOL_TYPE_ERASER).

### 5. Deshacer / rehacer
- Historial por página, de al menos 100 pasos, que cubra TODAS las acciones: trazos, borrados, movimientos, cambios de color o tamaño, conversiones a texto, imágenes, figuras y pegados.
- Botones en la barra; además, toque rápido con dos dedos (sin arrastrar) para deshacer y toque rápido con tres dedos para rehacer. Estos toques no deben interferir con el zoom y el desplazamiento de dos dedos.

### 6. Líneas divisorias y figuras
- Herramienta "línea": arrastro y se dibuja una línea recta, con ajuste automático a horizontal/vertical cerca de 0°/90°. Estilos: continua, punteada y discontinua; color y grosor configurables.
- Figuras perfectas: si dibujo a mano un círculo, elipse, rectángulo, triángulo, línea o flecha y mantengo el lápiz quieto 0,5 s al final, se reemplaza por la figura limpia. Se puede activar o desactivar.

### 7. Lazo de selección (editar, no solo borrar)
- Selecciono elementos con un lazo libre y aparece un menú: mover, cambiar tamaño (manteniendo la proporción), rotar, cambiar color, copiar, cortar, pegar, duplicar, eliminar y "Convertir a texto".
- El portapapeles interno debe funcionar también entre páginas y entre cuadernos.

### 8. Escritura a texto con fuentes bonitas (ML Kit Digital Ink Recognition) — FUNCIÓN CLAVE
- Al seleccionar trazos con el lazo y elegir "Convertir a texto", ML Kit reconoce la escritura en español y la reemplaza por un bloque de texto en la fuente elegida, conservando el color, la posición y un tamaño similar al de la letra original.
- Antes de reemplazar, muestra las 3 mejores alternativas de reconocimiento para que elija o corrija el texto.
- Modo "Embellecer al escribir" (interruptor en la barra): al levantar el lápiz y pasar 1,5 s sin escribir, convierte automáticamente lo último que escribí. Agrupa los trazos por línea según la posición y el tiempo.
- Todo se puede revertir con deshacer y los bloques de texto siguen siendo editables (tocar para editar con el teclado, cambiar la fuente, el tamaño y el color).
- Fuentes incluidas, de Google Fonts con licencia OFL: Caveat, Patrick Hand, Dancing Script, Indie Flower, Kalam, Shadows Into Light, Gochi Hand y Pacifico. Ponlas en res/font y deja documentado cómo agregar más .ttf.
- El modelo de español se descarga una sola vez, con aviso y barra de progreso. Después funciona sin internet. Usa el permiso INTERNET solo para esa descarga.

### 9. Búsqueda en mi escritura
- En segundo plano (WorkManager), reconoce con ML Kit los trazos de cada página y guarda el texto en un índice (Room FTS).
- Barra de búsqueda global que encuentra palabras en todos los cuadernos (escritura a mano, bloques de texto y texto de los PDF importados). Al tocar un resultado se abre la página con la zona resaltada.

### 10. Importar PDF y escribir encima
- Importar un PDF (guías, diapositivas) con el selector de documentos del sistema, sin permisos de almacenamiento. Se copia al almacenamiento interno.
- Cada página del PDF es el fondo de una página del cuaderno, renderizada con PdfRenderer en alta resolución según el zoom. Todas las herramientas funcionan encima.
- Se pueden insertar páginas en blanco entre las del PDF.
- Al exportar, las anotaciones se combinan con el PDF.

### 11. Imágenes y texto con teclado
- Insertar imágenes desde la galería (Photo Picker) o pegar desde el portapapeles; mover, cambiar el tamaño y rotar.
- Cuadro de texto escrito con teclado, con las mismas fuentes que la función 8.

### 12. Navegación: miniaturas y marcadores
- Vista de miniaturas de todas las páginas del cuaderno en una grilla: tocar para ir, arrastrar para reordenar, seleccionar varias para eliminar o duplicar.
- Marcadores / pestañas de colores con nombre (ej. "Unidad 2"), que aparecen como pestañas en el borde de la página y en una lista para saltar rápido.

### 13. Rechazo de palma (MUY IMPORTANTE)
- Mi lápiz es el TCL T-Pen 2 (activo). Por defecto solo TOOL_TYPE_STYLUS y TOOL_TYPE_ERASER dibujan o borran.
- TOOL_TYPE_FINGER nunca dibuja: con dos dedos hace zoom y desplazamiento.
- Ignora todos los toques de dedo mientras el lápiz esté en contacto o en hover (ACTION_HOVER_ENTER/EXIT), y durante 300 ms después de levantarlo.
- En ajustes, opción "permitir dibujar con el dedo" para usar la app sin lápiz.

### 14. Rendimiento
- Trazo fluido y de baja latencia: usa los puntos históricos de MotionEvent.
- Los elementos ya terminados se renderizan en caché. No recompongas toda la pantalla en cada movimiento.
- Debe funcionar bien con páginas de más de 1.000 trazos y con PDFs de más de 100 páginas (renderizado perezoso y caché de páginas).

### 15. Guardado, exportación y respaldo
- Guardado automático continuo en Room. Nunca debo perder lo escrito si cierro la app.
- Exportar una página a PNG y un cuaderno completo (o un rango de páginas) a PDF, guardados en Descargas/Cuaderno mediante MediaStore.
- Copia de seguridad completa (un .zip con la base de datos, las portadas, las imágenes y los PDFs) y restauración.

### 16. Funciones extra (inspiradas en Kilonotes, implementadas desde cero y 100% offline)
Referencia funcional solamente: NO uses ni descompiles código de otras apps. Todo se implementa desde cero. Nada de cuentas, nube, anuncios, IA online ni compras.
- Cinta adhesiva para estudiar: tiras de color que tapan contenido; tocar una tira la muestra/oculta. Botón "mostrar/ocultar todas" por página.
- Lupa / ventana de escritura ampliada: una franja ampliada en la parte inferior donde escribo en grande y se coloca en tamaño normal en la página; el recuadro avanza solo al acercarme al borde derecho y salta de línea.
- Regla en pantalla: se mueve y rota con dos dedos; los trazos del lápiz cerca de su borde se ajustan a una línea recta. Muestra los grados.
- Puntero láser: trazo brillante que se desvanece en 1–2 s y no se guarda (para presentar o explicar).
- Grabación de audio sincronizada: grabar audio mientras escribo (archivo local) y, al reproducir, resaltar los trazos que hice en cada momento; tocar un trazo salta a ese momento del audio. Permiso RECORD_AUDIO pedido solo al usar la función.
- Esquema del cuaderno (índice): títulos jerárquicos (hasta 3 niveles) enlazados a páginas, en un panel lateral. Se puede crear un título desde una selección con lazo (usando el texto reconocido).
- Hipervínculos: seleccionar elementos con lazo y enlazarlos a otra página del cuaderno o a una URL.
- Stickers propios: guardar una selección del lazo como sticker reutilizable, o importar PNG; biblioteca de stickers con favoritos.
- Plantillas propias: guardar cualquier página como plantilla; agregar los tipos de hoja pentagrama, Cornell y planificador semanal.
- Carpetas multinivel: subcarpetas dentro de las categorías.
- Dirección de páginas configurable por cuaderno: desplazamiento vertical continuo o pasar páginas en horizontal.
- Relleno de figuras: las figuras perfectas pueden tener relleno de color con opacidad ajustable.
- Extraer texto de imágenes y PDFs escaneados con ML Kit Text Recognition (modelo latino incluido en la app, sin descarga), para copiar el texto y para incluirlo en la búsqueda global.

## Diseño
- Interfaz limpia, moderna y translúcida: "vidrio esmerilado" suave sobre papel cálido. Tema claro y oscuro. Optimizada para tablet en horizontal y vertical. Referencias (solo inspiración, todo se dibuja desde cero): docs/referencias/.
- SISTEMA DE DISEÑO en ui/theme (respetarlo en toda pantalla nueva):
  - Tokens.kt (valores exactos del diseño de Stitch, docs/referencias/editor.html; 1 px del HTML = 1 dp): `Palette` (todos los light-* del tailwind, tintas inkBlack/Blue/Red/Green/Yellow, `warmShadow(a)` = rgba(45,38,25,a), `inkLine(a)` = rgba(28,28,24,a)), `Cuaderno.colors` (paper, paperDot, glass, glassStrong, glassFallback, glassEdgeTop/Bottom, shadow, ink/inkMuted/inkFaint, primarySolid, accent, accentSoft, danger, desk, divider), `Radii` (sm 4, small 12, card 16, menu 20, dialog 28, bar 32, page 4), `Spacing` (xs 4, s 8, m 16, l 24, xl 32, xxl 48), `Sizes` (touch 44 = área táctil mínima, iconButton 40, icon 20, iconSmall 18, blur 28 / blurButton 22 / blurPopover 30, SATURATION 1,65), `Shadows` (`GlassShadow` = capas `ShadowLayer(y, blur, spread, alpha)` copiadas del CSS: bar, button, popover, page), `Motion` (stateChange 140 ms (0.2,0,0,1), surfaceEnter 240 ms (0.16,1,0.3,1), surfaceExit 160 ms (0.3,0,1,1), toolSlot 180 ms). NINGÚN color o tamaño fijo en las pantallas (salvo colores de tinta/papel del lienzo y materiales de los dibujos de instrumentos).
  - Claro: papel #F7F4EE, vidrio blanco al 60 %, borde de luz blanco 70 % arriba → 45 % abajo, sombras cálidas rgba(45,38,25,…). Oscuro: vidrio grafito translúcido sobre #1C1D21. La saturación 165 % solo se aplica en el vidrio del editor (GlassBackdrop): Haze 1.1.1 no la tiene y los diálogos usan el desenfoque del sistema.
  - Type.kt: `TypeScale` (tamaño/alto de línea/espaciado/peso del tailwind: displayLg 36/44, headlineLg 26/34, headlineMd 20/28, titleMd 15/22, bodyLg 15/22, bodyMd 13/18, labelLg 13/18, labelMd 12/16, labelSm 11/14, handwritingLg/Md). Inter (variable) para la interfaz; Playfair Display SOLO para títulos grandes (`TitleSerif`); Caveat (`HandwritingFamily`) para textos a mano de la interfaz. Números que cambian: `fontFeatureSettings = "tnum"`.
  - Íconos: SOLO Material Symbols Outlined grosor 300 (`SymbolIcon(Sym.x)`; fuente recortada res/font/symbols_outlined.ttf, ver docs/FUENTES.md para agregar íconos). No usar `Icons.*` de Material ni mezclar estilos.
  - Glass.kt: `Modifier.glass(shape, haze?, strong?, elevation: GlassShadow, blur)`, `Modifier.glassShadow(shape, GlassShadow)` (sombras CSS exactas con setShadowLayer, Android 9+), `GlassSurface`, `GlassIconButton` (círculo 40 dp, táctil 44), `GlassPillButton`, `PrimaryButton`, `GlassMenu`/`GlassMenuItem`, `CountBadge`, `Modifier.paperBackground(dots)` (punto cada 20 dp). GlassSlider.kt: slider fino del diseño (pista 5 dp, botón blanco 18 dp, táctil 44 dp); usarlo en vez del Slider de Material.
  - Desenfoque: Haze 1.1.1 SOLO en la biblioteca (Compose). En el editor el lienzo es una View nativa bajo Compose, así que Haze no lo ve: el desenfoque detrás de la repisa lo dibuja el propio lienzo (copia reducida y desenfocada de su caché, congelada mientras se escribe). Diálogos: desenfoque de ventana nativo (Android 12+). API < 31: vidrio más opaco sin desenfoque (`glassFallback`).
  - Rendimiento: nunca aplicar blur al lienzo mientras se dibuja.
- Biblioteca (según docs/referencias/biblioteca.html): encabezado con "Mis cuadernos" (TitleSerif 36/44; 28/36 si el ancho es < 700 dp) y a la derecha las píldoras de vidrio "Importar PDF" y "Nueva categoría" (solo ícono si es angosto) y el círculo "más" (more_horiz). Debajo, el buscador `.glass-bar` de 44 dp (máx. 672 dp, `Sizes.searchMaxWidth`) que se fija arriba al desplazar. Categorías: chevron de 18 dp que gira −90° al plegar (140 ms), nombre tal como se escribió en title-md (un solo estilo), contador en pastilla surface-container-highest (`CountBadge`) y "más" sin vidrio, pegado al contador (no al borde derecho). Grilla: 5 columnas en horizontal y 3 en vertical, separación 24 dp, márgenes 32 dp. Tarjetas `.notebook-card`: proporción 210/297, esquinas 4 dp (lomo) y 16 dp, sombra triple `Shadows.notebook`; al presionar sube 4 dp con `Shadows.notebookPressed` (180 ms, `Motion.CARD`). Lomo de 14 dp (`Sizes.coverSpine`) con el degradado de 4 paradas y sombra interior. "Más" de vidrio de 28 dp (táctil 44). Nombre en title-md (2 líneas) y "Editado hoy / ayer / 3 dic" en label-sm. Portadas (NotebookCover.kt): todas con degradado a 145°; `Cover.designs` = morado con etiqueta (LABEL), salvia de lino con faja (LINEN), terracota con línea fina (LINE), azul marino con sticker de estrella (STAR) y 4 lisos (azul, burdeo, mostaza, grafito). Los patrones viejos (rayas, puntos, cuadros, ondas) siguen como "Clásicas" en el selector. Con imagen propia, la imagen llena la tapa y el lomo va encima. Las imágenes propias (files/covers/cover_*.jpg) quedan guardadas en la galería "Mis imágenes" del selector de portada: no se borran al cambiar la portada, al cancelar ni al eliminar el cuaderno (mantener presionada = quitar, solo si ningún cuaderno la usa; al duplicar, la copia comparte el archivo). Las portadas automáticas de PDF se llaman pdfcover_*.jpg y sí se borran cuando ningún cuaderno las usa. Botón flotante `GlassFab` (.glass-fab: vidrio 68 %, borde blanco 80 %, brillo blanco `Shadows.fab`, 48 dp). Fondo (⋮): con puntos (1 dp cada 20 dp, rgba(28,28,24,.085)), liso o imagen propia (Photo Picker; copia reducida a 2560 px en files/fondo/biblioteca.jpg; preferencia "fondoBiblioteca" en "interfaz"; velo color papel encima para que se lea; la imagen está dentro de la fuente de Haze para que se desenfoque bajo el vidrio). La imagen de fondo no va en la copia de seguridad.
- Editor, paso 2 (HECHO): `ToolShelf` (ui/canvas/ToolShelf.kt), una repisa de vidrio arriba al centro o vertical a la izquierda (⋮ → "Repisa a la izquierda/arriba"; preferencia "repisaIzquierda" en SharedPreferences "interfaz"). Contiene:
  - atrás, deshacer y rehacer;
  - los instrumentos dibujados con vectores en `ToolSprites.kt` (pluma, lápiz, bolígrafo, destacador, borrador, regla), basados en los SVG del diseño (viewBox 36 × 68, degradados, anillo/punta del color de la tinta, sombra que crece al elegirlo). Repisa de 64 dp; cada instrumento ocupa 48 dp; el elegido sube 10 dp y los demás bajan 10 dp (180 ms), con el borde esmerilado `.shelf-lip` de 12 dp abajo;
  - las 2 herramientas secundarias más recientes ("recientes"; se ocultan si el ancho es menor a 960 dp) y el botón "Herramientas", que abre una grilla de vidrio: lazo, texto, cinta, láser, figuras, línea, buscar en el cuaderno, imagen, embellecer y lupa;
  - los 5 favoritos de la herramienta activa en una fila (círculos de 24 dp a 8 dp, cada uno con área táctil de 44 dp superpuesta; elegido = anillo de 2 dp separado 2 dp) y el círculo arcoíris (selector personalizado);
  - el menú ⋮ de vidrio y el botón para ocultar.
  Tocar de nuevo la herramienta activa abre su panel de vidrio junto a ella (`AnchoredPanel`). Deslizar la repisa hacia arriba (o hacia la izquierda) la oculta y deja una píldora (`HiddenShelfPill`). Los paneles usan `GlassPanel`. Los favoritos son POR HERRAMIENTA: `ToolState.favoritesByKey`, con las claves InkTool.name, "line" y "tape", y respaldo en `baseFavorites`. Panel de la herramienta (`StyleOptionsPanel`, 288 dp): vista previa del trazo, Grosor (pt) y Opacidad (% , 20–100, guardada en el alfa del color; el destacador tiene alfa fijo y no la muestra), Favoritos con botón + (guarda el color actual en la casilla usada hace más tiempo; `ToolState.favoriteRecency`, prefs "favRecency.<clave>"; mantener presionado un favorito sigue fijándolo ahí). Toda selección de color usa `ColorChoices` (ui/canvas/ColorChoices.kt): la paleta propia (10 colores en la línea y la cinta, ninguna en las herramientas de tinta), los 8 pasteles de `ToolDefaults.pastelPalette` (rosado, rojo, naranja, amarillo, verde, celeste, azul, morado) y el círculo arcoíris, que abre debajo el selector de color personalizado. Está en el panel de cada herramienta, el menú Color del lazo, los textos, los marcadores y las portadas clásicas; la repisa mantiene su arcoíris propio. Bolígrafo y pluma con opacidad < 100 % se dibujan opacos en una capa y se aplican con saveLayerAlpha (sin oscurecer los solapes).
  Desenfoque del editor: `ink/GlassBackdrop.kt`. Compose registra las zonas de vidrio (`Modifier.glassRegion`, `LocalGlassRegions`) y el lienzo dibuja ahí una copia de su caché reducida a 1/8 y desenfocada (desenfoque de caja de 3 pasadas en el hilo "vidrio"). La copia se rehace 180 ms después de que todo quede quieto, y nunca con un trazo o gesto en curso ni con el lápiz en hover. El espacio de la repisa se pasa al Viewport con `DrawingView.setChromeInsets`; si hay zoom, no se reinicia.
- Editor, paso 3 (HECHO):
  - Navegación de páginas: píldora de vidrio de 44 dp "‹ n / total › | +" (`PageBar`, íconos de 18 dp con área de 44, cifras tabulares). Tocar el número abre las miniaturas. Se atenúa al 40 % mientras escribes (`EditorViewModel.writing`) y vuelve 0,9 s después.
  - Página: sombra triple de `.a4-page` (0 24 56 −14 / .13, 0 8 20 −4 / .06, 0 1 3 / .04, tono cálido; negra en oscuro) con BlurMaskFilter y esquinas de 4 dp (`PAGE_CORNER_DP`), dibujadas en la caché base. Mesa #F7F4EE con un punto de 1 dp cada 20 dp (oscuro #141518 con puntos blancos al 6 %). Líneas del papel blanco/crema rgba(28,28,24,.085) (rayada 0,85 pt, cuadrícula 0,7 pt), puntos .20.
  - Diálogos: `GlassDialog` (ui/theme/GlassDialog.kt) reemplaza a AlertDialog con los mismos parámetros. En Android 12+ desenfoca la ventana de atrás (FLAG_BLUR_BEHIND, si `isCrossWindowBlurEnabled`); si no, el vidrio es más opaco. `DialogButton` reemplaza a TextButton: en confirmButton es el botón principal oscuro, en dismissButton una píldora de vidrio y en cualquier otro lugar un botón de texto. Todo diálogo nuevo debe usar GlassDialog y DialogButton.
  - Ajustes en tarjetas de vidrio (Escritura, Figuras). Los avisos breves, el panel de audio, los botones de la lupa, el esquema y las miniaturas también usan vidrio. Ya no queda ningún `Icons.*` en la app.
  - Diagnóstico: volvió la medición de latencia del primer punto (`input/LatencyMeter.kt`: StylusInput anota el DOWN y DrawingView el primer onDraw que lo muestra). Solo mide con el lienzo visible.

## Reglas de trabajo
- Trabaja en FASES y DETENTE al terminar cada una para que yo compile y pruebe en la tablet. No avances hasta que te diga "siguiente fase".
    - Fase 1: configuración de Gradle y dependencias + lienzo básico con bolígrafo + pantalla de diagnóstico (accesible desde un botón) que muestre en vivo getToolType(), getPressure(), getTouchMajor(), getButtonState() y la inclinación de cada puntero, para confirmar cómo reporta mi T-Pen 2 + rechazo de palma.
    - Fase 2: las 4 herramientas de escritura, colores, favoritos, grosor y deshacer/rehacer.
    - Fase 3: borrador circular, borrador con lazo, botón lateral del lápiz, zoom y desplazamiento.
    - Fase 4: Room, biblioteca con categorías, cuadernos, portadas, varias páginas y guardado automático.
    - Fase 5: tipos de hoja, líneas divisorias y figuras perfectas.
    - Fase 6: lazo de selección (mover, tamaño, rotar, color, copiar, pegar).
    - Fase 7: ML Kit — convertir a texto, alternativas, modo "Embellecer al escribir" y fuentes.
    - Fase 8: búsqueda en la escritura (índice en segundo plano + búsqueda global).
    - Fase 9: importar PDF y escribir encima.
    - Fase 10: imágenes y cuadros de texto con teclado.
    - Fase 11: miniaturas, reordenar páginas y marcadores.
    - Fase 12: exportar PNG/PDF y copia de seguridad.
    - Fase 13: pulido (tema oscuro, barra ocultable, ícono de la app, rendimiento, pruebas finales).
    - Fase 14: cinta adhesiva, regla, puntero láser y relleno de figuras.
    - Fase 15: lupa / ventana de escritura ampliada y dirección de páginas.
    - Fase 16: esquema del cuaderno, hipervínculos, carpetas multinivel.
    - Fase 17: stickers y plantillas propias.
    - Fase 18: extracción de texto (OCR) de imágenes y PDFs.
    - Fase 19: grabación de audio sincronizada.
- Al final de cada fase, ejecuta ./gradlew assembleDebug y corrige todos los errores antes de entregármela.
- Después de cada fase, dame un resumen corto: qué cambió, qué debo probar en la tablet y cualquier decisión que debas consultarme.
- Si algo de lo pedido no es viable técnicamente o hay una mejor forma de hacerlo, dímelo antes de implementarlo.
- Mantén actualizada en este mismo archivo una sección "Estado" con las fases terminadas y las pendientes.

## Estado
- Motor de dibujo: propio sobre Canvas con caché en Bitmap (androidx.ink 1.1 sigue en alpha y sus pinceles personalizados son experimentales). Coordenadas de página en puntos (A4 = 595 × 842).
- Fases terminadas: 1 (Gradle + lienzo con bolígrafo + diagnóstico + rechazo de palma), 2 (4 herramientas, colores, favoritos, grosor, suavizado, deshacer/rehacer con botones y toques de 2/3 dedos), 3 (borrador circular y con lazo, botón lateral, zoom y desplazamiento con dos dedos), 4 (Room, biblioteca con categorías, cuadernos, portadas, varias páginas, guardado automático), 5 (tipos y colores de hoja por cuaderno y por página, línea divisoria con estilos, figuras perfectas), 6 (lazo de selección: mover, tamaño, rotar, color, copiar, cortar, pegar, duplicar, eliminar), 7 (ML Kit: convertir a texto con 3 alternativas, Embellecer al escribir, bloques de texto editables, 8 fuentes OFL), 8 (búsqueda en la escritura: índice en segundo plano con WorkManager + FTS4, búsqueda global en la biblioteca, resaltado al abrir), 9 (importar PDF y escribir encima), 10 (imágenes y cuadros de texto con teclado), 11 a 19 (ver abajo). TODAS LAS FASES ESTÁN IMPLEMENTADAS. Las fases 10 a 19 se hicieron seguidas sin probar en la tablet (Catalina las prueba al final).
- Fase 11: PagesScreen (grilla de miniaturas: tocar = ir, mantener y arrastrar = reordenar, "Seleccionar" para duplicar/eliminar/"Mover a…", filtro "Solo marcadores"). Se abre tocando el nombre/número en la barra de páginas o desde ⋮. Thumbnails (hilo propio + LRU 24 MB, clave con updatedAt) usa PageRenderer (dibuja una página fuera de pantalla; los Path de los dibujantes son ThreadLocal para poder dibujar en segundo plano). Marcadores: columnas bookmarkName/bookmarkColor de pages; pestañas en el borde derecho (BookmarkTabs) y diálogo ⋮ → Marcador….
- Fase 12: Exporter (PNG a 3 px/pt; PDF con PdfDocument: hoja, tinta y texto en vectores, fondo de PDF como imagen a 2,5 px/pt porque PdfRenderer no permite copiar páginas vectoriales). DownloadsSaver: MediaStore Descargas/Cuaderno (Android 10+; en 8–9 carpeta de la app). BackupManager: .zip con cuaderno.db (tras wal_checkpoint TRUNCATE) + carpetas covers, images, pdfs, stickers, templates, audio. Restaurar = descomprimir y validar en files/restauracion (rechaza versiones de BD más nuevas) → reiniciar la app → CuadernoApplication.onCreate llama a applyPendingRestore ANTES de abrir la BD.
- Fase 13: tema propio claro/oscuro (tinta azul, papel crema, terracota; sin colores dinámicos), mesa del lienzo según el tema (R.color.mesa), barra ocultable (pantalla completa, oculta también las barras del sistema), ícono adaptativo nuevo (cuaderno terracota + lápiz). Se quitaron StrictMode y la medición de latencia (el registro de eventos del diagnóstico sigue; la latencia volvió en el paso 3 del rediseño).
- Fase 14: TapeElement (cinta, capa 2 = siempre encima; ElementRenderer.layerOf). Herramienta TAPE (arrastrar = tira recta; tocar = destapar/tapar), toque corto de un dedo sobre una cinta la destapa, ⋮ → mostrar/ocultar todas. Láser (ToolSelection.LASER, no se guarda, se desvanece en 1,5 s). Regla (botón en la barra; se mueve/gira con dos dedos que empiecen sobre ella; el trazo que empieza a < 14 dp de un borde largo se proyecta sobre ese borde; muestra los grados; se imanta a múltiplos de 15°). Relleno de figuras: ajuste + opacidad, y lazo → Relleno.
- Fase 15: lupa (botón en la barra): franja inferior ampliada del recuadro azul; escribir en el 20 % derecho avanza el recuadro; botones ◀ ▶ ↵ − + Cerrar; tocar la página con un dedo mueve el recuadro. Dirección de páginas por cuaderno (⋮): HORIZONTAL (deslizar al lado) o VERTICAL (deslizar hacia arriba). NO es desplazamiento continuo real (el lienzo dibuja una página): al deslizar se ve la miniatura de la página vecina pegada a la actual. Nuevos cuadernos: HORIZONTAL; la migración 3→4 pasa los existentes a HORIZONTAL (antes el valor por defecto era VERTICAL sin uso).
- Fase 16: esquema del cuaderno (tabla outline: título, nivel 1–3, página; panel lateral ⋮ → Esquema; lazo → "Título" usa el texto de los bloques o reconoce la escritura con ML Kit). Hipervínculos: LinkElement (capa 3 = solo en pantalla, no se exporta ni sale en miniaturas), lazo → "Enlace" a una página del cuaderno o a una URL (se abre con ACTION_VIEW, no necesita INTERNET); se siguen tocándolos con un dedo. Al duplicar un cuaderno el esquema se copia, pero los enlaces a páginas siguen apuntando al original (avisa "La página enlazada ya no existe"). Carpetas multinivel con categories.parentId (⋮ de la carpeta → Nueva subcarpeta; hasta 5 niveles; borrar una carpeta sube su contenido un nivel; los selectores muestran la ruta "A › B").
- Fase 17: stickers (lazo → "Sticker", o ⋮ → Stickers… → Importar PNG; biblioteca con ★ favoritos; mantener = eliminar) y plantillas (⋮ → Guardar página como plantilla… / Nueva página desde plantilla…). StickerTemplateStore guarda los elementos con ElementPack (mismo formato binario que la BD) en files/stickers y files/templates, y copia las imágenes a esas carpetas (así no las borra la limpieza de imágenes). Una plantilla hecha desde una página de PDF NO incluye el fondo del PDF. Tipos de hoja nuevos: MUSIC (pentagrama), CORNELL y WEEKLY (planificador semanal), en PaperRenderer.
- Fase 18: OCR con ML Kit Text Recognition 16.0.1 (modelo latino incluido en el APK, sin descarga). TextExtractor (caché LRU por archivo de imagen). Lazo sobre una imagen → "Extraer texto"; ⋮ → Extraer texto de la página (texto propio del PDF en Android 15+, si no OCR de la página renderizada a 2,5 px/pt, más las imágenes). Diálogo con texto editable, Copiar y Agregar a la página. IndexWorker agrega al índice el texto de las imágenes y de las páginas de PDF sin texto propio; la migración 3→4 pone indexedAt = 0 para reindexar todo una vez.
- Fase 19: audio sincronizado (⋮ → Grabación de audio). AudioController (MediaRecorder AAC .m4a en files/audio; MediaPlayer). Tabla recordings (startedAt, durationMs). Sincronía: el id de cada trazo es su hora de creación en µs, así que no hubo que cambiar el modelo; al reproducir, DrawingView.audioClock resalta (recuadro amarillo) los trazos hechos en los 1,5 s previos al momento que suena. Con el panel abierto, tocar un trazo con el dedo salta a ese momento (2 s antes). RECORD_AUDIO se pide solo al tocar "Grabar". Ojo: los elementos pegados o duplicados reciben un id nuevo, así que cuentan como hechos al pegarlos. Al iniciar la app se borran los audios sin grabación en la BD con más de 1 h.
- Base de datos: Room v5 (esquema en app/schemas; MIGRATION_1_2 agrega page_index y page_text_fts; MIGRATION_2_3 agrega width/height a pages, por defecto A4; MIGRATION_3_4 crea outline, stickers, templates y recordings con el SQL copiado de 4.json, pasa los cuadernos a HORIZONTAL y fuerza reindexar). MIGRATION_4_5 agrega pages.agendaDate (día epoch, null = sin fecha) y pages.agendaAccent (ARGB, 0 = sin acento). Todo cambio de tablas requiere subir la versión y escribir una Migration; nunca migración destructiva.
- Pendiente de confirmar: qué reporta el botón lateral del T-Pen 2 en el diagnóstico. Hoy el borrador temporal se activa con TOOL_TYPE_ERASER, BUTTON_STYLUS_PRIMARY/SECONDARY o BUTTON_SECONDARY.
- Modelo de elementos: PageElement (Stroke, ShapeElement, TextElement, ImageElement, TapeElement, LinkElement). Todo `when` sobre PageElement debe cubrirlos (ElementCodec, Geometry, ElementTransform, ElementRenderer). Las líneas divisorias son ShapeElement LINE con estilo; ShapeElement ya trae fillColor para la Fase 14.
- Selección: mover/tamaño/rotar se hacen directo sobre el recuadro (tiradores); el menú flotante tiene Color, Copiar, Cortar, Duplicar, Pegar y Eliminar. "Convertir a texto" se agrega en la Fase 7. El portapapeles interno (ElementClipboard) vive mientras la app está abierta.
- Texto: TextElement (texto, clave de fuente, tamaño, color, x, y, rotación alrededor de la esquina superior izquierda). FontCatalog: 24 fuentes incluidas en res/font (grupos Manuscritas, Caligráficas, Simples; licencias OFL/Apache en assets/licencias) + fuentes importadas en files/fonts ("Mis fuentes", clave "user:archivo", van en la copia de seguridad). Selector (`FontChooser`): cada fuente escrita con su letra, favoritas con estrella primero (prefs "fuentes"). CÓMO AGREGAR FUENTES: (1) en el código: revisar con fontTools que tenga á é í ó ú ü ñ Ñ ¿ ¡, copiar el .ttf a res/font (minúsculas, sin guiones), la licencia a assets/licencias y sumar una línea `AppFont(clave, nombre, R.font.x, grupo)` a `FontCatalog.builtIn`; (2) desde la tablet: Ajustes → Fuentes → Importar fuente (.ttf/.otf). Detalle en docs/FUENTES.md. Nunca cambiar una clave ya usada.
- ML Kit Digital Ink 19.0.0, modelo ES, descarga única (barra indeterminada: ML Kit no informa porcentaje). Telemetría de ML Kit desactivada quitando el backend CCT de datatransport en el manifest (si alguna vez falla el reconocimiento, revisar eso primero).
- Búsqueda: IndexWorker (WorkManager, único "indice-busqueda", política KEEP) reindexa páginas con updatedAt > indexedAt; se agenda al iniciar la app, al dejar una página, al cerrar el cuaderno y al descargar el modelo. FTS guarda texto normalizado (sin tildes, minúsculas); consultas por prefijo. También indexa el texto de las páginas de PDF (Android 15+).
- Entrada (corrección posterior a la Fase 8): el lienzo (DrawingView) es una View nativa DEBAJO de la capa de Compose (MainActivity), así Android reparte cada puntero sin pasar por los gestos de Compose. Rechazo de palma confirmado en la tablet. Dedos ignorados 500 ms tras levantar el lápiz (el spec dice 300; se dejó 500 tras probar).
- Rechazo de palma, segunda corrección (2026-12-03, tras reportar: la palma mueve/hace zoom, el trazo se corta o retrasa, los dedos dejan de responder): DrawingView.palmIds marca cada contacto de dedo como palma DURANTE TODA SU VIDA si estuvo en pantalla con el lápiz tocando/cerca/recién levantado o si es del tamaño de una palma (PALM_MAJOR_MM). Los contactos palma no cuentan para pellizco, deslizamiento, toques de un dedo ni toques de 2/3 dedos (MultiFingerTapDetector ahora sigue solo los dedos no palma y termina cuando se levantan ellos, no el último puntero). El zoom espera PINCH_DELAY_MS = 90 ms antes de empezar. Al bajar el lápiz se suelta también la regla (antes, la palma arrastrándola dejaba el lápiz sin dibujar). Un ACTION_CANCEL con el lápiz escribiendo conserva el trazo. HOVER_STALE_MS bajó de 2 s a 1 s. Pendiente de probar en la tablet. Si el trazo sigue retrasándose con la palma apoyada, revisar primero la retención de la palma del controlador Himax (ver más abajo), que es externa a la app.
- Latencia medida en la tablet (antes de la Fase 13): 8–24 ms del DOWN al primer dibujo. La medición y StrictMode se quitaron en la Fase 13.
- Demora de ~2 s con la palma apoyada (se resolvió sola el 2026-12-03, sin cambios en la tablet ni en la app; causa exacta desconocida, sospecha: reinicio del servicio com.tct.smart.stylus). NO era de la app. Con "Ubicación del puntero" se ve que el controlador táctil (Himax, dispositivo "himax-stylus", que entrega dedo y lápiz) retiene la palma unos segundos en todas las apps salvo OneNote y TCL Notas (com.tcl.ai.note.hd). El filtro de palma de Android está desactivado (dumpsys input: mEnablePalmRejection 0). Revisado con adb sin root (ajustes, getprop, /system /vendor etc, dumpsys, logcat al cambiar de app): no hay lista ni ajuste modificable. Al cambiar de app solo cambian current_focus_package_name_tag y tcl_color_display_top_app_package. El mecanismo está en código cerrado de TCL (system_server o HAL táctil). Nodos /proc/android_touch/* inaccesibles (SELinux). Única pista sin probar: ambas apps rápidas podrían dibujar en SurfaceView o front-buffer (TCL Notas usa SurfaceView).
- PDF (Fase 9): el PDF se copia a files/pdfs/ (NotebookEntity.sourcePdf); cada página guarda pdfPageIndex y su tamaño en puntos (las páginas de PDF conservan su tamaño y orientación; las hojas insertadas son A4). PdfRenderService (hilo único "pdf-render") renderiza la página completa a la escala de "ajustar" (caché LRU de 48 MB + pre-renderizado de la siguiente) y, con zoom, solo la parte visible en alta resolución. PdfDocumentReader lee tamaños, la portada (primera página) y el texto (PdfRenderer.Page.getTextContents, solo Android 15+) para el índice. Al duplicar un cuaderno la copia comparte el PDF; el archivo se borra cuando ningún cuaderno lo usa. Combinar anotaciones con el PDF al exportar queda para la Fase 12.
- Pasar página deslizando un dedo (agregado después de la Fase 9, pendiente de prueba): solo con un único toque, sin zoom, con el lápiz lejos (rechazo de palma) y toque menor a 20 mm (PALM_MAJOR_MM); la hoja sigue al dedo, pasa con 30 % del ancho o un gesto rápido, y "resiste" en la primera/última página. Desactivado si está "dibujar con el dedo". En la Fase 15 (dirección de páginas) se adapta al desplazamiento vertical.
- Vuelta de hoja (2026-12-03): en dirección HORIZONTAL, al deslizar el dedo la hoja se dobla como papel (DrawingView.drawPageCurl: la esquina sigue al dedo, el doblez es la mediatriz entre la esquina y el dedo, el reverso se refleja con sombra y sombreado curvo, y se desvanece al terminar). Hacia atrás, la hoja anterior vuelve desde la izquierda. Las flechas de la barra de páginas usan la misma animación (DrawingView.turnPage, 420 ms; soltar el dedo termina en 300 ms con desaceleración); si la miniatura vecina no está cargada o hay zoom, se cambia directo (flechas) o se desliza como antes (dedo). En VERTICAL se mantiene el deslizamiento plano.
- Imágenes (Fase 10): ImageElement (archivo en files/images/, x, y, ancho, alto, rotación alrededor de la esquina superior izquierda; va en la capa de abajo, bajo la tinta). Se copian reducidas a 2048 px (PNG si tienen transparencia, si no JPEG). ImageCache las decodifica en segundo plano (recuadro gris mientras tanto). Se insertan con el Photo Picker o "Pegar imagen del portapapeles" (menú ⋮), quedan seleccionadas para mover/tamaño/rotar; tocar una imagen con el lazo la selecciona. El borrador circular NO borra imágenes (sí el de lazo). Al iniciar la app se borran los archivos de imagen sin uso con más de 1 h.
- Texto con teclado (Fase 10): herramienta "T" (ToolSelection.TEXT): tocar un lugar vacío abre "Nuevo texto" (teclado, fuente, tamaño 18 pt, color de la tinta actual); tocar un texto existente lo edita.
- Fuente de la escritura convertida: Ajustes → tarjeta "Fuente de la escritura convertida" (FontChooser) fija ToolState.textFont, que usan Embellecer al escribir, el valor inicial de Convertir a texto y los textos nuevos (EditorViewModel.setTextFont).
- Pendientes: prueba en la tablet de las fases 10 a 19 (Catalina avisa lo que falle).
- Agenda de estilo japonés (diseño propio, después del rediseño): tipos de hoja DAILY, DAILY_HOURS, AGENDA_WEEK, MONTHLY y YEARLY (ink/AgendaPaper.kt; `PaperSpec.date`/`accent` salen de la página). Diaria: cuadrícula de 3,7 mm, fecha grande en Inter, línea "Frase del día", columna de horas 6–24 (variante DAILY_HOURS, se cambia con el selector de hoja). Semana: lun–mié a la izquierda; jue, vie, sáb | dom y notas a la derecha. Mes: casillas de lunes a domingo, feriados en color suave con su nombre. Índice anual: 12 columnas × 31 renglones. Feriados de Chile calculados en el teléfono para cualquier año (ink/ChileHolidays.kt: fijos, Semana Santa, traslados a lunes de la Ley 19.668, solsticio, Iglesias Evangélicas y puentes de Fiestas Patrias; NO incluye regionales ni elecciones). Nuevo cuaderno → Agenda (AgendaGenerator): año, mes de inicio (12 meses), secciones, columna de horas, color por mes (`AgendaLayout.monthAccents`) y papel; marcador automático en la primera página de cada mes. Navegación con un toque de dedo (EditorViewModel.agendaTap, sin elementos guardados): día del mes/año/semana → su diaria, mes del índice → su mensual, "‹ Mes" arriba a la derecha → su mes. La geometría está en `AgendaLayout` y la comparten el dibujo y los toques. "Aplicar a todas" en la hoja del cuaderno NO borra el tipo de las páginas con fecha.
- Ícono de la app: docs/referencias/icono.png sobre fondo #F7F4EE (@color/icono_fondo). Capas en mipmap-*/ic_launcher_foreground.png (dibujo a 64 de 108 dp, dentro de la zona segura) e ic_launcher_monochrome.png (silueta para íconos temáticos), más ic_launcher.png / ic_launcher_round.png clásicos y app/src/main/ic_launcher-playstore.png (512 px). Se generaron con un script de PowerShell + System.Drawing; si cambia el dibujo, regenerar todos los tamaños.
- Rediseño visual (vidrio): pasos 1, 2 y 3 HECHOS, más el "Ajuste estético según Stitch" (tokens exactos, íconos Outlined, instrumentos nuevos, panel con opacidad y favorito +, página y mesa, píldora de páginas). Pendiente: probar en la tablet y comparar la latencia con los 8–24 ms de antes.
