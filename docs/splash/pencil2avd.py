"""
Convierte la animación Lottie del lápiz (docs/splash/pencil_animation.json) en un Animated
Vector Drawable para Android (app/src/main/res/drawable/splash_lapiz.xml). Va arriba del gato en
el splash (ui/SplashOverlay.kt): el lápiz escribe una línea y el gato lo sigue con los ojos.

Uso (desde la raíz del proyecto):
    python docs/splash/pencil2avd.py docs/splash/pencil_animation.json app/src/main/res/drawable/splash_lapiz.xml

INICIO_MS retrasa la animación para que coincida con el gato: el lápiz recorre la hoja de
izquierda a derecha justo cuando el gato mueve los ojos de izquierda a derecha (frame 35 del
gato = (35 − 11) / 25 s ≈ 960 ms desde que empieza a subir).

Hecho a la medida de ESTE Lottie: una capa "pen" con formas rellenas, que se mueve por una
trayectoria curva, y una capa con un trazo que se dibuja con "trim paths". Los "merge paths" se
ignoran: todas las formas de un grupo se rellenan juntas con la regla nonzero.
"""
import json
import sys

INICIO_MS = 960

src, out = sys.argv[1], sys.argv[2]
d = json.load(open(src, encoding='utf-8'))
FR = d['fr']
W, H = d['w'], d['h']


def fmt(x): return ('%.2f' % x).rstrip('0').rstrip('.')
def ms(f): return f * 1000.0 / FR
def static(v): return v['k']


def path_of(sh, dx=0.0, dy=0.0):
    k = sh['ks']['k']
    v, i, o, c = k['v'], k['i'], k['o'], k.get('c', True)
    n = len(v)
    s = 'M%s,%s' % (fmt(v[0][0] + dx), fmt(v[0][1] + dy))
    for a in (range(n) if c else range(n - 1)):
        b = (a + 1) % n
        s += ' C%s,%s %s,%s %s,%s' % (fmt(v[a][0] + o[a][0] + dx), fmt(v[a][1] + o[a][1] + dy),
                                      fmt(v[b][0] + i[b][0] + dx), fmt(v[b][1] + i[b][1] + dy),
                                      fmt(v[b][0] + dx), fmt(v[b][1] + dy))
    return s + (' Z' if c else '')


def color(c):
    return '#%02X%02X%02X' % tuple(round(x * 255) for x in c[:3])


def group_paths(items):
    """Trazados de un grupo (incluidos subgrupos, con su desplazamiento), unidos en uno solo."""
    parts = []
    for it in items:
        if it['ty'] == 'sh':
            parts.append(path_of(it))
        elif it['ty'] == 'gr':
            tp = next(x for x in it['it'] if x['ty'] == 'tr')['p']['k']
            parts += [path_of(x, tp[0], tp[1]) for x in it['it'] if x['ty'] == 'sh']
    return parts


def interp(kf):
    o, i = kf.get('o', {'x': .167, 'y': .167}), kf.get('i', {'x': .833, 'y': .833})
    g = lambda v: v[0] if isinstance(v, list) else v
    return ('<aapt:attr name="android:interpolator"><pathInterpolator android:controlX1="%s" android:controlY1="%s" '
            'android:controlX2="%s" android:controlY2="%s" /></aapt:attr>'
            % (fmt(g(o['x'])), fmt(g(o['y'])), fmt(g(i['x'])), fmt(g(i['y']))))


pen = next(l for l in d['layers'] if l['nm'].startswith('pen'))
line = next(l for l in d['layers'] if l is not pen)

xml = [
    '<?xml version="1.0" encoding="utf-8"?>',
    '<!-- Lápiz del splash (arriba del gato). GENERADO desde docs/splash/pencil_animation.json con',
    '     docs/splash/pencil2avd.py. No editar a mano: cambia el .json y vuelve a convertir. -->',
    '<animated-vector xmlns:android="http://schemas.android.com/apk/res/android"',
    '    xmlns:aapt="http://schemas.android.com/aapt">',
    '    <aapt:attr name="android:drawable">',
    '        <vector android:width="%sdp" android:height="%sdp" android:viewportWidth="%s" android:viewportHeight="%s">'
    % (fmt(W / 2), fmt(H / 2), fmt(W), fmt(H)),
]

# --- Trazo que se va dibujando (debajo del lápiz).
lp = static(line['ks']['p'])
la = static(line['ks']['a'])
xml.append('            <group android:translateX="%s" android:translateY="%s">' % (fmt(lp[0] - la[0]), fmt(lp[1] - la[1])))
for gr in line['shapes']:
    if gr['ty'] != 'gr':
        continue
    st = next(x for x in gr['it'] if x['ty'] == 'st')
    tp = next(x for x in gr['it'] if x['ty'] == 'tr')['p']['k']
    caps = {1: 'butt', 2: 'round', 3: 'square'}
    joins = {1: 'miter', 2: 'round', 3: 'bevel'}
    xml.append('                <path android:name="linea" android:pathData="%s" android:strokeColor="%s" android:strokeAlpha="%s" '
               'android:strokeWidth="%s" android:strokeLineCap="%s" android:strokeLineJoin="%s" android:trimPathEnd="0" />'
               % (' '.join(group_paths(gr['it'])), color(static(st['c'])), fmt(static(st['o']) / 100),
                  fmt(static(st['w'])), caps.get(st.get('lc'), 'round'), joins.get(st.get('lj'), 'round')))
    if tp != [0, 0]:
        raise SystemExit('el grupo del trazo tiene desplazamiento: falta soportarlo')
xml.append('            </group>')
trim = next(x for x in line['shapes'] if x['ty'] == 'tm')['e']['k']

# --- Lápiz: traslación animada (trayectoria curva) · escala · ancla.
pa = static(pen['ks']['a'])
ps = static(pen['ks']['s'])
pk = pen['ks']['p']['k']
xml += ['            <group android:name="lapiz" android:translateX="%s" android:translateY="%s">' % (fmt(pk[0]['s'][0]), fmt(pk[0]['s'][1])),
        '            <group android:scaleX="%s" android:scaleY="%s">' % (fmt(ps[0] / 100), fmt(ps[1] / 100)),
        '            <group android:translateX="%s" android:translateY="%s">' % (fmt(-pa[0]), fmt(-pa[1]))]
for gr in reversed(pen['shapes']):  # en Lottie el primero queda arriba
    fl = next(x for x in gr['it'] if x['ty'] == 'fl')
    tp = next(x for x in gr['it'] if x['ty'] == 'tr')['p']['k']
    shapes = [x for x in gr['it'] if x['ty'] in ('sh', 'gr')]
    alpha = ' android:fillAlpha="%s"' % fmt(static(fl['o']) / 100) if static(fl['o']) < 100 else ''
    rule = ' android:fillType="evenOdd"' if fl.get('r') == 2 else ''
    xml.append('                <group android:translateX="%s" android:translateY="%s">' % (fmt(tp[0]), fmt(tp[1])))
    # Todas las formas del grupo en un solo trazado relleno (regla "nonzero"), como lo dibuja
    # Lottie. En este archivo los grupos con "merge paths" traen dos rectángulos iguales en
    # sentidos opuestos que se anulan, así que el resultado es la forma principal.
    xml.append('                    <path android:fillColor="%s"%s%s android:pathData="%s" />' % (color(static(fl['c'])), alpha, rule, ' '.join(group_paths(shapes))))
    xml.append('                </group>')
xml += ['            </group>', '            </group>', '            </group>', '        </vector>', '    </aapt:attr>']

# Trayectoria del lápiz: curvas de Bézier espaciales de Lottie (s + to, e + ti).
xml.append('    <target android:name="lapiz"><aapt:attr name="android:animation"><set>')
for k0, k1 in zip(pk, pk[1:]):
    s, e = k0['s'], k0.get('e') or k1['s']
    to, ti = k0.get('to', [0, 0]), k0.get('ti', [0, 0])
    p = 'M%s,%s C%s,%s %s,%s %s,%s' % (fmt(s[0]), fmt(s[1]), fmt(s[0] + to[0]), fmt(s[1] + to[1]),
                                     fmt(e[0] + ti[0]), fmt(e[1] + ti[1]), fmt(e[0]), fmt(e[1]))
    xml.append('        <objectAnimator android:propertyXName="translateX" android:propertyYName="translateY" '
               'android:pathData="%s" android:startOffset="%d" android:duration="%d">%s</objectAnimator>'
               % (p, round(INICIO_MS + ms(k0['t'])), round(ms(k1['t'] - k0['t'])), interp(k0)))
xml.append('    </set></aapt:attr></target>')
k0, k1 = trim[0], trim[1]
xml += ['    <target android:name="linea"><aapt:attr name="android:animation"><set>',
        '        <objectAnimator android:propertyName="trimPathEnd" android:valueFrom="%s" android:valueTo="%s" android:valueType="floatType" '
        'android:startOffset="%d" android:duration="%d">%s</objectAnimator>'
        % (fmt(k0['s'][0] / 100), fmt((k0.get('e') or k1['s'])[0] / 100), round(INICIO_MS + ms(k0['t'])), round(ms(k1['t'] - k0['t'])), interp(k0)),
        '    </set></aapt:attr></target>', '</animated-vector>']
open(out, 'w', encoding='utf-8').write('\n'.join(xml) + '\n')
print('lápiz: %d x %d, empieza a los %d ms y dura %d ms' % (W, H, INICIO_MS, ms(max(pk[-1]['t'], trim[-1]['t']))))
