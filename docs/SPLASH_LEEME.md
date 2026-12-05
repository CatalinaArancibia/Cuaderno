# Splash (pantalla de bienvenida)

Al abrir la app se ve un fondo blanco y la cabeza del gato que asoma desde el borde inferior de
la pantalla, mira a un lado y al otro, y la pantalla se funde con la biblioteca (1,5 s; tocar la
salta). Solo al abrir la app en frío (no al volver desde otra app).

## Cómo está hecho

- El splash del sistema (Android 12+) solo permite un ícono chico en el centro de la pantalla,
  así que se deja **en blanco y sin ícono** (`res/values-v31/themes.xml`,
  `res/values-night-v31/themes.xml`, `res/drawable/splash_vacio.xml`).
- Apenas la app dibuja su primer cuadro, `ui/SplashOverlay.kt` pone encima una capa blanca con
  la animación pegada abajo al centro (ancho = 68 % del lado corto de la pantalla).
- La animación es un **Animated Vector Drawable**: `res/drawable/splash_animado.xml`. Se
  **genera** desde el Lottie `docs/splash/splash_animado.json`; no se edita a mano.
- Color de fondo: `splash_fondo` en `res/values/colors.xml` (blanco).

## Cambiar la animación

1. Pon el nuevo `.json` de Lottie en `docs/splash/` (NUNCA en `res/drawable`: ahí rompe la
   compilación; Android no acepta Lottie, GIF ni video como recurso de dibujo).
2. Conviértelo (desde la raíz del proyecto):

   ```
   python docs/splash/lottie2avd.py docs/splash/splash_animado.json app/src/main/res/drawable/splash_animado.xml
   ```

   El script conserva el encuadre del Lottie: lo que queda bajo el borde inferior del lienzo no
   se ve (por eso el gato muestra solo la cabeza) y recorta la franja visible.
3. Duración: `DURACION_MS` en el script y `PLAY_MS` en `ui/SplashOverlay.kt` (deben coincidir).
   Tamaño: `WIDTH_FRACTION` en `ui/SplashOverlay.kt`.
4. Compila, instala y **cierra la app del todo** antes de abrirla.

El script está hecho para animaciones simples (formas rellenas que se desplazan, un nulo que
sube). Si la nueva usa máscaras, bordes, rotaciones o escalas animadas, pídele a Claude que lo
adapte.

## Limitaciones

- En Android 8 a 11 primero se ve un instante el color de fondo de la ventana y luego el gato.
- En tema oscuro el fondo también es blanco (así se pidió).
