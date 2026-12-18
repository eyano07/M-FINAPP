"""Planche contact pour relire d'un coup d'œil des captures : python planche.py <dossier> <sortie.png> [motif]"""
import glob, os, sys
from PIL import Image
dossier, sortie = sys.argv[1], sys.argv[2]
motif = sys.argv[3] if len(sys.argv) > 3 else '*.png'
fs = sorted(glob.glob(os.path.join(dossier, motif)))
W = 560
ims = [Image.open(f) for f in fs]
ims = [i.resize((W, int(i.height * W / i.width))) for i in ims]
rows = (len(ims) + 1) // 2
hs = [max(g.height for g in ims[r * 2:r * 2 + 2]) for r in range(rows)]
sh = Image.new('RGB', (W * 2 + 10, sum(hs) + 10 * rows), 'white')
y = 0
for r in range(rows):
    for c, g in enumerate(ims[r * 2:r * 2 + 2]):
        sh.paste(g, (c * (W + 10), y))
    y += hs[r] + 10
sh.save(sortie)
print(sortie, [os.path.basename(f) for f in fs])
