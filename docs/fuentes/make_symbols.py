import sys
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer
from fontTools import subset
src, cpfile, out, ktout = sys.argv[1:5]
names = list(dict.fromkeys(open(sys.argv[5]).read().split()))  # sin repetidos
cp = dict(l.split() for l in open(cpfile))
f = TTFont(src, lazy=False)
opts = subset.Options()
opts.layout_features = []
opts.notdef_outline = True
opts.name_IDs = ["*"]
sub = subset.Subsetter(opts)
sub.populate(unicodes=[int(cp[n], 16) for n in names])
sub.subset(f)
# Primero se recorta y después se fija el grosor ligero (se conserva el eje FILL).
f = instancer.instantiateVariableFont(f, {"wght": 300, "GRAD": 0, "opsz": 24})
f.save(out)
def camel(n):
    p = n.split('_'); return p[0] + ''.join(x.capitalize() for x in p[1:])
with open(ktout, 'w', encoding='utf-8') as k:
    k.write('''package cl.catalina.cuaderno.ui.theme

/**
 * Íconos de la interfaz: caracteres de la fuente Material Symbols Outlined (res/font/symbols_outlined.ttf,
 * licencia Apache 2.0), recortada a solo estos íconos, con grosor ligero (300) y el eje FILL
 * (0 = línea, 1 = relleno). Se dibujan con [SymbolIcon].
 *
 * GENERADO por docs/fuentes/make_symbols.py: para agregar un ícono, suma su nombre a
 * docs/fuentes/symbols.txt y vuelve a correr el script (ver docs/FUENTES.md).
 */
@Suppress("unused")
object Sym {
''')
    for n in names:
        k.write('    const val ' + camel(n) + ' = "' + chr(92) + 'u' + cp[n].upper() + '"' + chr(10))
    k.write('}\n')
print("ok", len(names))
