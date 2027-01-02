#!/usr/bin/env python3
"""
Contrôle avant publication de FrankenStream (lot 4, problème 12).

Il ne fait que dire oui (sortie 0) ou non (sortie 1). Il n'existe aucune option pour forcer un oui.
  controle.py retour            : refuse tout retour sous la 2.0.185
  controle.py relance           : refuse de rejouer des tests déjà refusés pour ce même envoi
  controle.py tests <dossier>   : compare chaque test à la liste attendue et aux défauts connus
"""
import glob, json, os, re, subprocess, sys
import xml.etree.ElementTree as ET

ICI = os.path.dirname(os.path.abspath(__file__))
# Le code publié sous le nom 2.0.185 : on ne descend jamais plus bas (fichiers « à vérifier » effacés par la 2.0.184).
PLANCHER, PLANCHER_NOM, CODE = '8fdd53302aa90d5340393df680affea21d604a4c', '2.0.185', 'app/src/main'


def dire(lignes):
    print('\n'.join(lignes), flush=True)
    if os.environ.get('GITHUB_STEP_SUMMARY'):
        with open(os.environ['GITHUB_STEP_SUMMARY'], 'a') as f: f.write('\n'.join(lignes) + '\n\n')


def verdict(non, lignes):
    dire(lignes + ['', '## ❌ PUBLICATION BLOQUÉE' if non else '## ✅ Contrôle réussi'] + [f'- {x}' for x in non])
    return 1 if non else 0


# ---------- les tests ----------

def lire(dossier):
    """{test: (état, message)} et les problèmes de lecture. État : ok, echec, ignore."""
    cas, soucis = {}, []
    fichiers = sorted(glob.glob(os.path.join(dossier, '*.xml')))
    if not fichiers: soucis.append('aucun résultat de test : les tests n’ont pas tourné')
    for p in fichiers:
        try: r = ET.parse(p).getroot()
        except Exception as e: soucis.append(f'résultat illisible : {os.path.basename(p)} ({e})'); continue
        vus = list(r.iter('testcase'))
        if int(r.get('tests', -1)) != len(vus): soucis.append(f'résultat incomplet : {os.path.basename(p)}')
        for c in vus:
            x = c.find('failure') if c.find('failure') is not None else c.find('error')
            etat = 'echec' if x is not None else 'ignore' if c.find('skipped') is not None else 'ok'
            nom = f"{c.get('classname')} | {c.get('name')}"
            if nom in cas and cas[nom][0] == 'echec': continue   # même nom deux fois : l'échec l'emporte
            cas[nom] = (etat, ' '.join((x.get('message') or x.text or '').split()) if x is not None else '')
        if int(r.get('failures', 0)) + int(r.get('errors', 0)) and not any(c.find('failure') is not None or c.find('error') is not None for c in vus):
            soucis.append(f'échec sans détail : {os.path.basename(p)}')
    return cas, soucis


def juger(cas, soucis, attendus, liste):
    """Règle pure : ([raisons de bloquer], [lignes du bilan])."""
    connus = {d['test']: d for d in liste['connus']}; repares = {d['test']: d for d in liste['repares']}
    prevus = {t: e for t, e in attendus}
    non, echecs = list(soucis), {t: m for t, (e, m) in cas.items() if e == 'echec'}
    acceptes, revenus, nouveaux = [], [], []
    for t, m in sorted(echecs.items()):
        d = connus.get(t)
        if d and m == d['message']: acceptes.append(f"{d['titre']} ({t.split(' | ')[0].split('.')[-1]}), accepté par {d['accepte']}")
        elif d: nouveaux.append(f'{t} → le défaut connu a changé de forme : {m[:160]}')
        elif t in repares: revenus.append(f"{repares[t]['titre']} → {m[:160]}")
        else: nouveaux.append(f'{t} → {m[:160]}')
    disparus = sorted(t for t in prevus if t not in cas)
    eteints = sorted(t for t, (e, _) in cas.items() if e == 'ignore' and prevus.get(t) != 'IGNORE')
    gueris = sorted(d['titre'] for t, d in connus.items() if cas.get(t, ('',))[0] == 'ok')
    ajoutes = sorted(t for t in cas if t not in prevus)
    if not prevus: non.append('la liste des tests attendus est vide')
    if nouveaux: non.append(f'{len(nouveaux)} nouvel échec' if len(nouveaux) == 1 else f'{len(nouveaux)} nouveaux échecs')
    if revenus: non.append('un défaut déjà réparé est revenu')
    if disparus: non.append(f'{len(disparus)} test(s) attendu(s) absent(s)')
    if eteints: non.append(f'{len(eteints)} test(s) désactivé(s)')
    if gueris: non.append('un défaut connu ne se produit plus : le retirer de la liste, sinon il pourrait revenir sans être vu')
    bloc = lambda titre, l: [f'### {titre} : {len(l)}'] + [f'- {x}' for x in l[:40]] + ([f'- … et {len(l) - 40} autres'] if len(l) > 40 else []) + ['']
    lignes = [f'## Tests de Frank : {len(cas)} lancés, {sum(e == "ok" for e, _ in cas.values())} réussis', '']
    lignes += bloc('⚠ Défauts connus et acceptés', acceptes) + bloc('❌ NOUVEAUX échecs', nouveaux) + bloc('❌ Défauts réparés qui reviennent', revenus)
    lignes += bloc('❌ Tests disparus', disparus) + bloc('❌ Tests désactivés', eteints) + bloc('❌ Défauts connus à retirer de la liste', gueris)
    if ajoutes: lignes += bloc('Tests ajoutés depuis la liste (contrôlés eux aussi)', ajoutes)
    return non, lignes


def attendus():
    with open(os.path.join(ICI, 'tests-attendus.txt'), encoding='utf-8') as f:
        l = [x.rstrip('\n') for x in f if x.strip() and not x.startswith('#')]
    return [(x[:-len(' | IGNORE')], 'IGNORE') if x.endswith(' | IGNORE') else (x, '') for x in l]


def tests(dossier):
    with open(os.path.join(ICI, 'defauts-connus.json'), encoding='utf-8') as f: liste = json.load(f)
    cas, soucis = lire(dossier)
    return verdict(*juger(cas, soucis, attendus(), liste))


# ---------- le retour arrière ----------

def git(*a, entree=None):
    r = subprocess.run(['git', *a], capture_output=True, text=True, input=entree)
    return r.returncode, r.stdout.strip()


def retour():
    non = []
    if git('rev-parse', '--is-shallow-repository')[1] != 'false': non.append('historique incomplet : impossible de vérifier la version')
    elif git('merge-base', '--is-ancestor', PLANCHER, 'HEAD')[0] != 0: non.append(f'ce code ne descend pas de la {PLANCHER_NOM}')
    else:
        ici = git('rev-parse', f'HEAD:{CODE}')[1]
        vieux = git('rev-list', f'{PLANCHER}^')[1].split()
        arbres = git('cat-file', '--batch-check=%(objectname)', entree=''.join(f'{h}:{CODE}\n' for h in vieux))[1].splitlines()
        meme = [h for h, a in zip(vieux, arbres) if a == ici]
        if not ici or len(arbres) != len(vieux) or not vieux: non.append('historique illisible : impossible de vérifier la version')
        elif meme: non.append(f'retour arrière sous la {PLANCHER_NOM} interdit : ce code est celui de « {git("log", "-1", "--format=%s", meme[0])[1][:90]} »')
    return verdict(non, [f'## Version : pas de retour sous la {PLANCHER_NOM}'])


# ---------- la relance ----------

ETAPE = 'Verdict'


def relance_refusee(passages):
    """Règle pure : passages = [(numéro, [étapes de tous les travaux])]. Des tests refusés ne se rejouent pas."""
    return [n for n, etapes in passages if any(e.get('name') == ETAPE and e.get('conclusion') == 'failure' for e in etapes)]


def relance():
    n, non, passages = int(os.environ['GITHUB_RUN_ATTEMPT']), [], []
    for i in range(1, n):
        r = subprocess.run(['gh', 'api', f"repos/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}/attempts/{i}/jobs?per_page=100"], capture_output=True, text=True)
        if r.returncode: non.append(f'passage {i} illisible : impossible de savoir s’il avait été refusé'); continue
        passages.append((i, [e for j in json.loads(r.stdout)['jobs'] for e in j.get('steps') or []]))
    for i in relance_refusee(passages): non.append(f'les tests ont déjà été refusés au passage {i} : il faut corriger le code, pas relancer')
    return verdict(non, [f'## Passage n° {n} de cet envoi'])


if __name__ == '__main__':
    a = sys.argv[1:]
    if a == ['retour']: sys.exit(retour())
    if a == ['relance']: sys.exit(relance())
    if len(a) == 2 and a[0] == 'tests': sys.exit(tests(a[1]))
    print(__doc__); sys.exit(2)
