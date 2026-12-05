"""
Genera el ícono de la app (capas del ícono adaptativo, en vectores) a partir de los dibujos del
splash, que a su vez salen de los Lottie de docs/splash:
  - drawable/ic_gato_foreground.xml   la cabeza del gato asomando desde abajo (sin nariz/boca,
                                      como se ve en el splash) y el lápiz arriba, entre las orejas
  - drawable/ic_gato_monochrome.xml   silueta del gato para los íconos temáticos (Android 13+)

Uso (desde la raíz del proyecto, después de generar splash_animado.xml y splash_lapiz.xml):
    python docs/icono/gato2icon.py app/src/main/res/drawable

El ícono adaptativo mide 108 × 108 dp; el lanzador recorta una forma (círculo, cuadrado
redondeado…) de unos 72 dp en el centro, y lo esencial debe caber en el círculo de 66 dp.
"""
import re
import sys

out = sys.argv[1]
GATO_ANCHO = 64.0          # dp
GATO_ABAJO = 86.0          # borde inferior del gato: el lanzador muestra ~18–90 dp, así los ojos quedan enteros
LAPIZ_ALTO = 22.0          # dp
LAPIZ_CENTRO = (56.0, 32.0)
LAPIZ_GIRO = 0.0


def vector_body(path):
    s = open(path, encoding='utf-8').read()
    m = re.search(r'<vector[^>]*viewportWidth="([\d.]+)" android:viewportHeight="([\d.]+)">(.*)</vector>', s, re.S)
    return float(m.group(1)), float(m.group(2)), m.group(3)


def header(name):
    return ['<?xml version="1.0" encoding="utf-8"?>',
            '<!-- %s GENERADO con docs/icono/gato2icon.py desde los dibujos del splash. No editar a mano. -->' % name,
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
            '    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">']


def fmt(x): return ('%.3f' % x).rstrip('0').rstrip('.')


# --- Gato: la franja de la cabeza, con la subida ya terminada.
gw, gh, gato = vector_body(out + '/splash_animado.xml')
gato = re.sub(r'(android:name="sube" android:translateY=")[^"]+"', r'\g<1>0"', gato)
# Sin la nariz/boca (trazado gris): en el splash queda bajo el borde de la pantalla y no se ve.
gato = re.sub(r'<group[^>]*><path android:fillColor="#FF6D6D6D"[^>]*/></group>\s*', '', gato)
assert '6D6D6D' not in gato


def gato_en(ancho):
    s = ancho / gw
    gx, gy = (108 - ancho) / 2, GATO_ABAJO - gh * s
    return '    <group android:translateX="%s" android:translateY="%s" android:scaleX="%s" android:scaleY="%s">%s    </group>' % (
        fmt(gx), fmt(gy), fmt(s), fmt(s), gato), gy


gato_xml, gy = gato_en(GATO_ANCHO)

# --- Lápiz: solo el grupo "lapiz" (sin la línea), en su posición inicial.
lw, lh, lapiz = vector_body(out + '/splash_lapiz.xml')
i = lapiz.index('<group android:name="lapiz"')
lapiz = lapiz[i:]
lapiz = lapiz[:lapiz.rindex('</group>') + len('</group>')]
# Caja aproximada del lápiz en el lienzo del Lottie: se calcula con los puntos de sus trazados.
tx, ty = map(float, re.search(r'name="lapiz" android:translateX="([-\d.]+)" android:translateY="([-\d.]+)"', lapiz).groups())
sc = float(re.search(r'android:scaleX="([-\d.]+)"', lapiz).group(1))
ax, ay = map(float, re.search(r'<group android:scaleX[^>]*>\s*<group android:translateX="([-\d.]+)" android:translateY="([-\d.]+)"', lapiz).groups())
xs, ys = [], []
for gx2, gy2, body in re.findall(r'<group android:translateX="([-\d.]+)" android:translateY="([-\d.]+)">\s*(<path[^>]*/>)', lapiz):
    if 'fillAlpha="0.1"' in body:   # sombras suaves: no cuentan para la caja
        continue
    nums = list(map(float, re.findall(r'-?\d+(?:\.\d+)?', re.search(r'pathData="([^"]+)"', body).group(1))))
    for k in range(0, len(nums) - 1, 2):
        xs.append(tx + sc * (ax + float(gx2) + nums[k]))
        ys.append(ty + sc * (ay + float(gy2) + nums[k + 1]))
cx, cy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
ls = LAPIZ_ALTO / (max(ys) - min(ys))
lapiz_xml = ('    <group android:translateX="%s" android:translateY="%s" android:rotation="%s">\n'
             '    <group android:scaleX="%s" android:scaleY="%s" android:translateX="%s" android:translateY="%s">%s</group></group>') % (
    fmt(LAPIZ_CENTRO[0]), fmt(LAPIZ_CENTRO[1]), fmt(LAPIZ_GIRO), fmt(ls), fmt(ls), fmt(-cx * ls), fmt(-cy * ls), lapiz)

open(out + '/ic_gato_foreground.xml', 'w', encoding='utf-8').write('\n'.join(header('Ícono: cabeza del gato y lápiz.') + [gato_xml, lapiz_xml, '</vector>']) + '\n')
# Silueta: todo el gato en negro (el sistema la tiñe); los ojos no se distinguen en un solo color.
mono = re.sub(r'android:fillColor="#[0-9A-Fa-f]+"', 'android:fillColor="#FF000000"', gato_xml)
open(out + '/ic_gato_monochrome.xml', 'w', encoding='utf-8').write('\n'.join(header('Ícono temático: silueta del gato.') + [mono, '</vector>']) + '\n')
print('gato desde y=%.1f; lápiz %.0f dp de alto centrado en %s' % (gy, LAPIZ_ALTO, LAPIZ_CENTRO))
