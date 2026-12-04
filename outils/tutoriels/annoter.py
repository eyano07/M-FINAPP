"""Annote les captures d'un tutoriel : encadrés rouges numérotés et flèches, puis recadrage.

Usage : python annoter.py <module_contenu> [id_figure …]
Lit captures/<module>/ et écrit annotees/<module>/<id>.png.

Une marque : (numéro, cible, côté, distance)
  cible = ('texte exact ou début de texte', rang)  — cherché dans le .elems.json de la capture (hors en-têtes de tableau)
        ou [x, y, largeur, hauteur] en pixels de la capture
  côté  = g d h b hg hd bg bd (position de la pastille par rapport à l'encadré), distance en pixels.
"""
import importlib, json, math, os, sys
from PIL import Image, ImageDraw, ImageFont

ICI = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, ICI)
ROUGE = (229, 57, 53)
POLICES = ['/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', '/usr/share/fonts/TTF/DejaVuSans-Bold.ttf',
           '/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf', '/System/Library/Fonts/Supplemental/Arial Bold.ttf',
           'C:/Windows/Fonts/arialbd.ttf']
POLICE = next((p for p in POLICES if os.path.exists(p)), None)


def police(t):
    return ImageFont.truetype(POLICE, t) if POLICE else ImageFont.load_default()


def trouver(elems, texte, n=0):
    elems = [e for e in elems if e['tag'] != 'th']
    liste = [e for e in elems if e['t'] == texte] or [e for e in elems if e['t'].startswith(texte)]
    if len(liste) <= n:
        raise KeyError(f'élément introuvable : {texte!r} #{n}')
    return liste[n]['b']


def fleche(d, x1, y1, x2, y2, larg=5):
    d.line([(x1, y1), (x2, y2)], fill=ROUGE, width=larg)
    a = math.atan2(y2 - y1, x2 - x1)
    L = 18
    d.polygon([(x2, y2), (x2 - L * math.cos(a - 0.45), y2 - L * math.sin(a - 0.45)),
               (x2 - L * math.cos(a + 0.45), y2 - L * math.sin(a + 0.45))], fill=ROUGE)


def annoter(dossier_cap, dossier_ann, fig):
    img = Image.open(os.path.join(dossier_cap, fig['img'] + '.png')).convert('RGB')
    chemin_el = os.path.join(dossier_cap, fig['img'] + '.elems.json')
    elems = json.load(open(chemin_el)) if os.path.exists(chemin_el) else []
    W, H = img.size
    cadres = Image.new('RGBA', img.size, (0, 0, 0, 0))
    d_cadres = ImageDraw.Draw(cadres)
    calque = Image.new('RGBA', img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(calque)
    f = police(22)
    for m in fig.get('marques', []):
        num, ref, cote = m[0], m[1], m[2] if len(m) > 2 else 'g'
        dist = m[3] if len(m) > 3 else 70
        if isinstance(ref, list):
            x, y, w, h = ref
        else:
            try:
                x, y, w, h = trouver(elems, ref[0], ref[1] if len(ref) > 1 else 0)
            except KeyError as e:
                print('  ATTENTION', fig['id'], e)
                continue
        pad = 5
        x0, y0, x1, y1 = x - pad, y - pad, x + w + pad, y + h + pad
        # Encadré sur un calque à part : sans quoi un encadré dessiné après effacerait une pastille déjà posée.
        d_cadres.rounded_rectangle([x0 + 2, y0 + 2, x1 - 2, y1 - 2], radius=7, fill=ROUGE + (28,))
        d_cadres.rounded_rectangle([x0, y0, x1, y1], radius=8, outline=ROUGE + (255,), width=4)
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        pos = {
            'g': (x0 - dist, cy, x0 - 2, cy), 'd': (x1 + dist, cy, x1 + 2, cy),
            'h': (cx, y0 - dist, cx, y0 - 2), 'b': (cx, y1 + dist, cx, y1 + 2),
            'hg': (x0 - dist * .8, y0 - dist * .8, x0 + 4, y0 + 4), 'hd': (x1 + dist * .8, y0 - dist * .8, x1 - 4, y0 + 4),
            'bg': (x0 - dist * .8, y1 + dist * .8, x0 + 4, y1 - 4), 'bd': (x1 + dist * .8, y1 + dist * .8, x1 - 4, y1 - 4),
        }
        bx, by, ax, ay = pos[cote]
        r = 19
        bx, by = min(max(bx, r + 3), W - r - 3), min(max(by, r + 3), H - r - 3)
        a = math.atan2(ay - by, ax - bx)
        if math.hypot(ax - bx, ay - by) > r + 6:
            fleche(d, bx + r * math.cos(a), by + r * math.sin(a), ax, ay)
        d.ellipse([bx - r - 3, by - r - 3, bx + r + 3, by + r + 3], fill=(255, 255, 255, 255))
        d.ellipse([bx - r, by - r, bx + r, by + r], fill=ROUGE + (255,))
        t = str(num)
        tb = d.textbbox((0, 0), t, font=f)
        d.text((bx - (tb[2] - tb[0]) / 2 - tb[0], by - (tb[3] - tb[1]) / 2 - tb[1]), t, font=f, fill=(255, 255, 255, 255))
    img = Image.alpha_composite(Image.alpha_composite(img.convert('RGBA'), cadres), calque).convert('RGB')
    if fig.get('recadrage'):
        img = img.crop(fig['recadrage'])
    img.save(os.path.join(dossier_ann, fig['id'] + '.png'), optimize=True)


def main():
    module, seuls = sys.argv[1], set(sys.argv[2:])
    contenu = importlib.import_module(module)
    cap, ann = os.path.join(ICI, 'captures', module), os.path.join(ICI, 'annotees', module)
    os.makedirs(ann, exist_ok=True)
    for s in contenu.SECTIONS:
        for fig in s['figures']:
            if not seuls or fig['id'] in seuls:
                if not os.path.exists(os.path.join(cap, fig['img'] + '.png')):
                    print('  MANQUE la capture', fig['img'])
                    continue
                annoter(cap, ann, fig)
                print('ok', fig['id'])


if __name__ == '__main__':
    main()
