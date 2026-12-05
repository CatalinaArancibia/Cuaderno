"""
Convierte la animación Lottie del splash (docs/splash/splash_animado.json) en un Animated Vector
Drawable para Android (app/src/main/res/drawable/splash_animado.xml).

Uso (desde la raíz del proyecto):
    python docs/splash/lottie2avd.py docs/splash/splash_animado.json app/src/main/res/drawable/splash_animado.xml

Recorte: se conserva el encuadre del Lottie original. El gato sube desde abajo y el borde
inferior del lienzo (y = alto del Lottie) lo corta, así que solo se ve la cabeza. El vector
resultante abarca solo esa franja (la cabeza, con un pequeño margen) para que la app lo pegue al
borde inferior de la pantalla (ui/SplashOverlay.kt).

Tiempo: el tramo desde el frame 11 (cuando empieza a subir) hasta el final, a la velocidad
original del Lottie (DURACION_MS = None) o comprimido a DURACION_MS si se le da un valor.

Hecho a la medida de ESTA animación: capas de forma con trazados rellenos, un nulo que sube y
capas que se desplazan (posición con keyframes). Si cambias la animación por otra con máscaras,
trazos con borde, escalas o rotaciones animadas, no sirve tal cual.
"""
import json
import sys

DURACION_MS = None  # None = velocidad original (frames / fps)
MARGEN = 20.0  # en px del Lottie

src, out = sys.argv[1], sys.argv[2]
d = json.load(open(src, encoding='utf-8'))
W, H = d['w'], d['h']
L = {l['ind']: l for l in d['layers']}
NUL = 1
F0, F1 = L[NUL]['ks']['p']['k'][0]['t'], d['op']
if DURACION_MS is None:
    DURACION_MS = (F1 - F0) * 1000.0 / d['fr']
MS = DURACION_MS / (F1 - F0)


def ms(f): return max(0.0, (f - F0) * MS)
def fmt(x): return ('%.2f' % x).rstrip('0').rstrip('.')
def first(v): return v['k'][0]['s'] if v.get('a') else v['k']


def path_of(sh):
    k = sh['ks']['k']
    v, i, o, c = k['v'], k['i'], k['o'], k.get('c', True)
    n = len(v)
    s = 'M%s,%s' % (fmt(v[0][0]), fmt(v[0][1]))
    for a in (range(n) if c else range(n - 1)):
        b = (a + 1) % n
        s += ' C%s,%s %s,%s %s,%s' % (fmt(v[a][0] + o[a][0]), fmt(v[a][1] + o[a][1]),
                                      fmt(v[b][0] + i[b][0]), fmt(v[b][1] + i[b][1]),
                                      fmt(v[b][0]), fmt(v[b][1]))
    return s + (' Z' if c else '')


def color(fl):
    return '#FF%02X%02X%02X' % tuple(round(x * 255) for x in fl['c']['k'][:3])


# Transformación final del nulo (posición de llegada y escala).
nul_kf = L[NUL]['ks']['p']['k']
nx, ny = nul_kf[-1]['s'][0], nul_kf[-1]['s'][1]
start_y = nul_kf[0]['s'][1]
ns = first(L[NUL]['ks']['s'])[0] / 100.0

# Franja visible al final: puntos de los hijos (con todas las posiciones de los ojos) sobre el borde inferior.
xs, ys = [], []
for ind in (2, 3, 4):
    l = L[ind]
    a = first(l['ks']['a'])
    p = l['ks']['p']
    offs = [kf['s'][:2] for kf in p['k']] if p.get('a') else [p['k'][:2]]
    for gr in l['shapes']:
        tp = gr['it'][-1]['p']['k']
        for it in gr['it']:
            if it['ty'] != 'sh':
                continue
            k = it['ks']['k']
            for idx, v in enumerate(k['v']):
                for h in (k['i'][idx], k['o'][idx], [0, 0]):
                    for o in offs:
                        x = (v[0] + h[0] + tp[0] + o[0] - a[0]) * ns + nx
                        y = (v[1] + h[1] + tp[1] + o[1] - a[1]) * ns + ny
                        if y <= H:
                            xs.append(x)
                            ys.append(y)
x0, x1 = min(xs) - MARGEN, max(xs) + MARGEN
y0, y1 = min(ys) - MARGEN, H
vw, vh = x1 - x0, y1 - y0
rise = start_y - ny

xml = [
    '<?xml version="1.0" encoding="utf-8"?>',
    '<!-- Splash animado: la cabeza del gato asoma desde el borde inferior. GENERADO desde',
    '     docs/splash/splash_animado.json con docs/splash/lottie2avd.py (frames %d-%d en %d ms).' % (F0, F1, DURACION_MS),
    '     No editar a mano: cambia el .json y vuelve a convertir. Lo muestra ui/SplashOverlay.kt. -->',
    '<animated-vector xmlns:android="http://schemas.android.com/apk/res/android"',
    '    xmlns:aapt="http://schemas.android.com/aapt">',
    '    <aapt:attr name="android:drawable">',
    '        <vector android:width="%sdp" android:height="%sdp" android:viewportWidth="%s" android:viewportHeight="%s">'
    % (fmt(vw / 4), fmt(vh / 4), fmt(vw), fmt(vh)),
    '            <group android:translateX="%s" android:translateY="%s">' % (fmt(-x0), fmt(-y0)),
    '            <group android:name="sube" android:translateY="%s">' % fmt(rise),
    '            <group android:translateX="%s" android:translateY="%s" android:scaleX="%s" android:scaleY="%s">'
    % (fmt(nx), fmt(ny), fmt(ns), fmt(ns)),
]
targets = []
for ind in (4, 2, 3):  # cuerpo debajo, ojos encima (en Lottie la primera capa queda arriba)
    l = L[ind]
    a = first(l['ks']['a'])
    p = l['ks']['p']
    name = 'capa%d' % ind
    p0 = first(p)
    xml.append('                <group android:name="%s" android:translateX="%s" android:translateY="%s">'
               % (name, fmt(p0[0] - a[0]), fmt(p0[1] - a[1])))
    for gr in reversed(l['shapes']):
        tp = gr['it'][-1]['p']['k']
        sh = next(it for it in gr['it'] if it['ty'] == 'sh')
        fl = next(it for it in gr['it'] if it['ty'] == 'fl')
        rule = ' android:fillType="evenOdd"' if fl.get('r') == 2 else ''
        xml.append('                    <group android:translateX="%s" android:translateY="%s"><path android:fillColor="%s"%s android:pathData="%s" /></group>'
                   % (fmt(tp[0]), fmt(tp[1]), color(fl), rule, path_of(sh)))
    xml.append('                </group>')
    if p.get('a'):
        targets.append((name, a, p['k']))
xml += ['            </group>', '            </group>', '            </group>', '        </vector>', '    </aapt:attr>']


def interp(kf):
    o = kf.get('o', {'x': .167, 'y': .167})
    i = kf.get('i', {'x': .833, 'y': .833})
    g = lambda v: v[0] if isinstance(v, list) else v
    return ('<aapt:attr name="android:interpolator"><pathInterpolator android:controlX1="%s" android:controlY1="%s" '
            'android:controlX2="%s" android:controlY2="%s" /></aapt:attr>'
            % (fmt(g(o['x'])), fmt(g(o['y'])), fmt(g(i['x'])), fmt(g(i['y']))))


def animator(prop, v0, v1, k0, k1):
    t0, t1 = ms(k0['t']), ms(k1['t'])
    return ('        <objectAnimator android:propertyName="%s" android:valueFrom="%s" android:valueTo="%s" '
            'android:valueType="floatType" android:startOffset="%d" android:duration="%d">%s</objectAnimator>'
            % (prop, fmt(v0), fmt(v1), round(t0), max(1, round(t1 - t0)), interp(k0)))


for name, a, kfs in targets:
    xml.append('    <target android:name="%s"><aapt:attr name="android:animation"><set>' % name)
    for k0, k1 in zip(kfs, kfs[1:]):
        end = k0.get('e') or k1['s']
        for prop, idx in (('translateX', 0), ('translateY', 1)):
            v0, v1 = k0['s'][idx] - a[idx], end[idx] - a[idx]
            if abs(v0 - v1) > 1e-3:
                xml.append(animator(prop, v0, v1, k0, k1))
    xml.append('    </set></aapt:attr></target>')

xml += ['    <target android:name="sube"><aapt:attr name="android:animation"><set>',
        animator('translateY', rise, 0, nul_kf[0], nul_kf[1]),
        '    </set></aapt:attr></target>', '</animated-vector>']
open(out, 'w', encoding='utf-8').write('\n'.join(xml) + '\n')
print('franja %.0f x %.0f (x %.0f-%.0f, y %.0f-%.0f), subida %.0f, duracion %.0f ms' % (vw, vh, x0, x1, y0, y1, rise, DURACION_MS))
