"""Prend les captures d'un tutoriel : connexion avec un compte, puis chaque écran listé dans CAPTURES du module de contenu.

Usage : MBSC_MDP='…' python capturer.py <module_contenu> <identifiant> [nom_capture …]
  ex.   MBSC_MDP='…' python capturer.py contenu_da da_rk

Le mot de passe n'est lu que dans la variable d'environnement MBSC_MDP : il n'est jamais écrit sur disque.
Une seule tentative de connexion : en cas de refus, le script s'arrête (plusieurs échecs bloquent le compte 15 minutes).
Les captures (PNG) et la position des éléments visibles (.elems.json) vont dans captures/<module>/ (ignoré par git).
Aucune donnée n'est enregistrée : les fenêtres de saisie sont ouvertes puis refermées (Échap).

Une capture : {'nom': ..., 'url': ..., 'hauteur': 900, 'attente': 2500, 'actions': [...], 'texte': 0}
Actions : ('bouton', nom[, rang])   clic sur un bouton par son nom accessible
          ('onglet', nom)           clic sur un onglet
          ('texte', texte[, rang])  clic sur un élément contenant ce texte
          ('css', sélecteur[, rang])
          ('echap',) ('attendre', ms) ('haut',)
'texte': n affiche les n premiers caractères de la page (utile pour rédiger le contenu).
"""
import importlib, json, os, sys
from playwright.sync_api import sync_playwright

ICI = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, ICI)
URL = os.environ.get('MBSC_URL', 'http://localhost')

JS_ELEMS = """() => {
  const out = [];
  const sel = 'button, a.v-btn, .v-btn, .v-tab, .v-field, input, .v-chip, .v-list-item, th, .v-card-title, h1, h2, h3, .v-alert, '
            + '.dash .treso, .dash .tile, .v-checkbox';
  for (const e of document.querySelectorAll(sel)) {
    const r = e.getBoundingClientRect();
    if (r.width < 4 || r.height < 4 || r.bottom < 0 || r.top > innerHeight || r.right < 0 || r.left > innerWidth) continue;
    const st = getComputedStyle(e); if (st.visibility === 'hidden' || st.opacity === '0') continue;
    let t = (e.getAttribute('aria-label') || e.innerText || e.placeholder || '').trim().replace(/\\s+/g, ' ').slice(0, 60);
    if (!t) { const lab = e.querySelector('label'); t = lab ? lab.innerText.trim() : ''; }
    if (!t) { const ic = e.querySelector('.v-icon'); t = ic ? '[' + [...ic.classList].find(c => c.startsWith('mdi-')) + ']' : ''; }
    out.push({tag: e.tagName.toLowerCase(), cls: e.className.toString().split(' ').filter(c => c.startsWith('v-')).slice(0, 2).join(' '), t,
              b: [Math.round(r.x), Math.round(r.y), Math.round(r.width), Math.round(r.height)]});
  }
  return out;
}"""


def attendre(pg, ms):
    try:
        pg.wait_for_load_state('networkidle', timeout=15000)
    except Exception:
        pass
    pg.wait_for_timeout(ms)


def agir(pg, a):
    k = a[0]
    rang = a[2] if len(a) > 2 else 0
    if k == 'bouton':
        pg.get_by_role('button', name=a[1]).nth(rang).click()
    elif k == 'onglet':
        pg.get_by_role('tab', name=a[1]).first.click()
    elif k == 'texte':
        pg.get_by_text(a[1]).nth(rang).click()
    elif k == 'css':
        pg.locator(a[1]).nth(rang).click()
    elif k == 'echap':
        pg.keyboard.press('Escape')
    elif k == 'attendre':
        pg.wait_for_timeout(a[1])
        return
    elif k == 'haut':
        pg.evaluate('scrollTo(0, 0)')
    pg.wait_for_timeout(1000)


def connecter(pg, ident):
    pg.goto(URL + '/login')
    pg.wait_for_timeout(2500)
    pg.fill('#login-email', ident)
    pg.fill('#login-mdp', os.environ['MBSC_MDP'])
    pg.click('button[type=submit]')
    pg.wait_for_timeout(5000)
    if '/login' in pg.url or 'double' in pg.url or 'changer' in pg.url:
        raise SystemExit(f'Connexion refusée pour {ident} ({pg.url}) : arrêt, pour ne pas bloquer le compte.')
    print('Connecté :', ident, pg.evaluate("(JSON.parse(localStorage.getItem('mbsc_user') || '{}')).roles"))


def main():
    module, ident, seuls = sys.argv[1], sys.argv[2], set(sys.argv[3:])
    contenu = importlib.import_module(module)
    sortie = os.path.join(ICI, 'captures', module)
    os.makedirs(sortie, exist_ok=True)
    with sync_playwright() as p:
        nav = p.chromium.launch(channel=os.environ.get('MBSC_NAVIGATEUR', 'chrome'), headless=True)
        ctx = nav.new_context(viewport={'width': 1440, 'height': 900}, color_scheme='light', locale='fr-FR')
        pg = ctx.new_page()
        connecter(pg, ident)
        for c in contenu.CAPTURES:
            if seuls and c['nom'] not in seuls:
                continue
            pg.set_viewport_size({'width': 1440, 'height': c.get('hauteur', 900)})
            pg.goto(URL + c['url'])
            attendre(pg, c.get('attente', 3500))
            try:
                for a in c.get('actions', []):
                    agir(pg, a)
            except Exception as e:
                print('  ACTION IMPOSSIBLE', c['nom'], str(e).splitlines()[0])
            pg.screenshot(path=os.path.join(sortie, c['nom'] + '.png'))
            json.dump(pg.evaluate(JS_ELEMS), open(os.path.join(sortie, c['nom'] + '.elems.json'), 'w'), ensure_ascii=False)
            if c.get('texte'):
                print('=====', c['nom'], pg.url, '\n', pg.locator('main').inner_text()[:c['texte']].replace('\n', ' | '))
            elif os.environ.get('MBSC_DETAIL'):
                # Mode rédaction : texte de la page et éléments repérables (boutons, champs, onglets) avec leur position.
                print('=====', c['nom'], pg.url, '\n  TEXTE:', pg.locator('main').inner_text()[:900].replace('\n', ' | '))
                vus = set()
                for e in json.load(open(os.path.join(sortie, c['nom'] + '.elems.json'))):
                    k = (e['t'][:40], e['b'][1])
                    if e['b'][0] > 262 and e['b'][1] > 60 and e['t'] and e['tag'] != 'th' and k not in vus and e['t'] != 'Messagerie':
                        vus.add(k)
                        print('   ', e['tag'], '|', e['t'][:55], e['b'])
            else:
                print('ok', c['nom'])
            pg.keyboard.press('Escape')
            pg.wait_for_timeout(300)
        nav.close()


if __name__ == '__main__':
    main()
