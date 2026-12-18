"""Assemble un tutoriel (HTML) à partir de son module de contenu et des captures annotées, puis l'imprime en PDF.

Usage : python construire.py <module_contenu> [chemin_pdf]
Par défaut le PDF va dans frontend-web/public/tutoriels/<META['fichier']> : l'application le sert, et la page Aide
propose de le télécharger.

Le module de contenu définit :
  META        titre, sous-titre de couverture, compte utilisé, nom du fichier PDF
  SECTIONS    [{'id', 'titre', 'but', 'figures': [{'id', 'img', 'legende', 'marques', 'recadrage', 'etapes'}]}]
  CIRCUIT     (facultatif) page « circuit » : {'titre', 'resume', 'etapes': [(classe, qui, quoi)], 'apres'}
  NON_CAPTURE [(fonction, raison)] : annexe de ce qui n'a pas pu être capturé
  ETROITES    ids des figures affichées à 70 % de la largeur (fenêtres de saisie)
Dans les textes, [3] devient une pastille rouge numérotée qui renvoie au repère 3 de la capture.
"""
import importlib, os, re, sys
from PIL import Image
from playwright.sync_api import sync_playwright

ICI = os.path.dirname(os.path.abspath(__file__))
RACINE = os.path.abspath(os.path.join(ICI, '..', '..'))
sys.path.insert(0, ICI)

CSS = """
@page { size: A4; margin: 16mm 14mm 18mm 14mm; }
* { box-sizing: border-box; }
body { font-family: 'Inter', 'Noto Sans', 'DejaVu Sans', sans-serif; color: #1d2b24; font-size: 10.5pt; line-height: 1.45; margin: 0; }
h1, h2, h3 { color: #1b5e3b; margin: 0; }
.couv { height: 255mm; display: flex; flex-direction: column; justify-content: center; page-break-after: always;
        background: linear-gradient(160deg, #1f6b45 0%, #2e8b57 55%, #9fd3b5 100%); color: white; padding: 0 18mm; border-radius: 6mm; }
.couv .marque { font-size: 13pt; letter-spacing: .2em; opacity: .85; }
.couv h1 { color: white; font-size: 34pt; line-height: 1.1; margin: 8mm 0 6mm; }
.couv .sous { font-size: 14pt; opacity: .95; max-width: 140mm; }
.couv .pied { margin-top: 30mm; font-size: 10pt; opacity: .85; }
.sommaire { page-break-after: always; }
.sommaire h2 { font-size: 20pt; margin-bottom: 6mm; }
.sommaire ol { padding-left: 6mm; font-size: 12pt; }
.sommaire li { margin: 2.2mm 0; }
.sommaire a { color: #1d2b24; text-decoration: none; }
.lecture { margin-top: 10mm; background: #eef6f1; border-left: 4px solid #2e8b57; padding: 4mm 5mm; border-radius: 2mm; font-size: 10pt; }
section.s { page-break-before: always; }
section.s > h2 { font-size: 18pt; border-bottom: 2px solid #2e8b57; padding-bottom: 2mm; margin-bottom: 3mm; }
.but { background: #eef6f1; border-left: 4px solid #2e8b57; padding: 3mm 4mm; border-radius: 2mm; margin-bottom: 5mm; }
.but b { color: #1b5e3b; }
.fig { page-break-inside: avoid; margin: 0 0 7mm; }
.fig h3 { font-size: 12pt; margin: 0 0 2mm; }
.fig img { width: 100%; border: 1px solid #cfd8d3; border-radius: 2mm; display: block; }
.fig img.haute { width: auto; max-width: 100%; max-height: 165mm; margin: 0 auto; }
.fig img.etroite { width: 70%; margin: 0 auto; }
.fig ul { margin: 3mm 0 0; padding-left: 0; list-style: none; }
.fig li { margin: 1.4mm 0; }
.p { display: inline-block; min-width: 5.2mm; height: 5.2mm; line-height: 5.2mm; border-radius: 50%; background: #e53935; color: white;
     font-weight: 700; font-size: 8.5pt; text-align: center; margin-right: 1mm; vertical-align: 1px; }
.circuit { display: flex; flex-direction: column; margin-top: 4mm; }
.etape { display: flex; gap: 4mm; align-items: stretch; }
.etape .qui { width: 34mm; flex: none; background: #1f6b45; color: white; border-radius: 2mm; padding: 2.5mm; font-weight: 700; font-size: 10pt;
              display: flex; align-items: center; justify-content: center; text-align: center; }
.etape .quoi { flex: 1; border: 1px solid #b8d8c5; border-radius: 2mm; padding: 1.8mm 3mm; background: #fbfdfc; font-size: 9.4pt; line-height: 1.38; }
.etape .quoi b { color: #1b5e3b; }
.etape.alt .qui { background: #2b6cb0; }
.etape.fin .qui { background: #8a5a14; }
.bas { text-align: center; color: #2e8b57; font-size: 10pt; line-height: 1; margin: .3mm 0 .3mm 15mm; }
.tableau { page-break-inside: avoid; width: 100%; border-collapse: collapse; margin-top: 5mm; font-size: 9.5pt; }
.tableau th, .tableau td { border: 1px solid #cfd8d3; padding: 1.6mm 2.5mm; text-align: left; vertical-align: top; }
.tableau th { background: #eef6f1; color: #1b5e3b; }
.annexe li { margin: 2mm 0; }
.note { font-size: 9.5pt; color: #45594f; margin-top: 3mm; }
"""


def pastilles(t):
    return re.sub(r'\[(\d+)\]', r'<span class="p">\1</span>', t)


def html_tutoriel(c, dossier_ann):
    m = c.META
    h = [f'<!doctype html><html lang="fr"><head><meta charset="utf-8"><title>{m["titre_html"]}</title><style>{CSS}</style></head><body>']
    h.append(f'<div class="couv"><div class="marque">M-FINAPP · MBSC</div><h1>{m["titre_couv"]}</h1>'
             f'<div class="sous">{m["sous_titre"]}</div><div class="pied">{m["pied"]}</div></div>')
    circuit = getattr(c, 'CIRCUIT', None)
    h.append('<div class="sommaire"><h2>Sommaire</h2><ol>')
    for s in c.SECTIONS:
        h.append(f'<li><a href="#{s["id"]}">{s["titre"]}</a></li>')
    if circuit:
        h.append(f'<li><a href="#circuit">{circuit["titre"]}</a></li>')
    h.append('<li><a href="#annexe">Annexe : ce qui n\'a pas pu être capturé</a></li></ol>')
    h.append('<div class="lecture"><b>Comment lire ce guide.</b> Chaque capture porte des encadrés rouges numérotés. '
             'Les mêmes numéros, <span class="p">1</span><span class="p">2</span><span class="p">3</span>…, reviennent dans les étapes '
             f'sous la capture. {m["compte"]}</div></div>')
    etroites = getattr(c, 'ETROITES', set())
    for i, s in enumerate(c.SECTIONS, 1):
        h.append(f'<section class="s" id="{s["id"]}"><h2>{i}. {s["titre"]}</h2><div class="but"><b>À quoi ça sert.</b> {s["but"]}</div>')
        for f in s['figures']:
            img = os.path.join(dossier_ann, f['id'] + '.png')
            if not os.path.exists(img):
                print('  figure absente :', f['id'])
                continue
            # Une capture haute (plus haute que large × 0,7) est réduite pour tenir sur la page avec ses étapes.
            larg, haut = Image.open(img).size
            cls = ' class="etroite"' if f['id'] in etroites else ' class="haute"' if haut > 0.7 * larg else ''
            h.append(f'<div class="fig"><h3>{f["legende"]}</h3><img{cls} src="file://{img}"><ul>'
                     + ''.join(f'<li>{pastilles(e)}</li>' for e in f['etapes']) + '</ul></div>')
        for p in s.get('apres', []):
            h.append(f'<p>{pastilles(p)}</p>')
        h.append('</section>')
    if circuit:
        n = len(c.SECTIONS) + 1
        h.append(f'<section class="s" id="circuit"><h2>{n}. {circuit["titre"]}</h2>'
                 f'<div class="but"><b>En résumé.</b> {circuit["resume"]}</div><div class="circuit">')
        for k, (cls, qui, quoi) in enumerate(circuit['etapes']):
            if k:
                h.append('<div class="bas">▼</div>')
            h.append(f'<div class="etape {cls}"><div class="qui">{qui}</div><div class="quoi">{quoi}</div></div>')
        h.append('</div>' + circuit.get('apres', '') + '</section>')
    h.append('<section class="s annexe" id="annexe"><h2>Annexe : ce qui n\'a pas pu être capturé</h2>'
             '<div class="but">Les captures ont été prises sans rien enregistrer dans la base : les fenêtres de saisie ont été '
             'ouvertes puis refermées. Les fonctions suivantes sont décrites mais n\'ont pas de capture, ou n\'ont qu\'une capture vide.</div><ul>')
    for t, pq in c.NON_CAPTURE:
        h.append(f'<li><b>{t}</b> : {pq}</li>')
    h.append('</ul></section></body></html>')
    return '\n'.join(h)


def main():
    module = sys.argv[1]
    c = importlib.import_module(module)
    sortie = sys.argv[2] if len(sys.argv) > 2 else os.path.join(RACINE, 'frontend-web', 'public', 'tutoriels', c.META['fichier'])
    os.makedirs(os.path.dirname(sortie), exist_ok=True)
    html = os.path.join(ICI, module + '.html')
    open(html, 'w').write(html_tutoriel(c, os.path.join(ICI, 'annotees', module)))
    with sync_playwright() as p:
        nav = p.chromium.launch(channel=os.environ.get('MBSC_NAVIGATEUR', 'chrome'), headless=True)
        pg = nav.new_page()
        pg.goto('file://' + html)
        pg.wait_for_timeout(800)
        pg.pdf(path=sortie, format='A4', print_background=True, display_header_footer=True, header_template='<span></span>',
               footer_template='<div style="font-size:8px;color:#6b7d73;width:100%;padding:0 14mm;display:flex;justify-content:space-between">'
                               f'<span>M-FINAPP · {c.META["pied_page"]}</span><span><span class="pageNumber"></span> / <span class="totalPages"></span></span></div>',
               margin={'top': '16mm', 'bottom': '18mm', 'left': '14mm', 'right': '14mm'})
        nav.close()
    print('PDF :', sortie)


if __name__ == '__main__':
    main()
