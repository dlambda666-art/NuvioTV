#!/usr/bin/env python3
"""
Prépare un retour arrière de FrankenStream (lot 4, problème 13).

  preparer_retour.py 2.0.185 | 2.0.186

Crée ICI, sur cet ordinateur, une branche « retour-<version>-<numéro du commit> ». Rien n'est envoyé, rien n'est publié.
  - tout le code revient exactement à la version demandée ;
  - la publication et ses contrôles (.github, securite) restent ceux d'aujourd'hui ;
  - c'est un nouveau commit posé au-dessus de l'actuel : l'historique n'est jamais effacé (pas d'envoi forcé).
Publié ensuite avec l'accord de David, il passe par les mêmes contrôles que toute version et reçoit un numéro supérieur.
"""
import os, subprocess, sys, tempfile
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import controle as C


def git(*a, env=None, **k):
    r = subprocess.run(['git', *a], capture_output=True, text=True, env={**os.environ, **(env or {})}, **k)
    if r.returncode: sys.exit(f'ARRÊT : git {a[0]} : {r.stderr.strip()[:400]}')
    return r.stdout.strip()


def preparer(version):
    possibles = C.retours()
    if version not in possibles: sys.exit(f'ARRÊT : {version} n’est pas une version de retour autorisée ({", ".join(sorted(possibles))})')
    os.chdir(git('rev-parse', '--show-toplevel'))
    if git('status', '--porcelain', '--untracked-files=no'): sys.exit('ARRÊT : des fichiers sont modifiés ici, rien n’est préparé')
    ici, but = git('rev-parse', 'HEAD'), possibles[version]
    with tempfile.TemporaryDirectory() as d:
        e = {'GIT_INDEX_FILE': os.path.join(d, 'index')}
        git('read-tree', but['commit'], env=e)
        for garde in C.GARDES:
            git('rm', '-r', '-q', '--cached', '--ignore-unmatch', '--', garde, env=e)
            git('read-tree', f'--prefix={garde}/', f'{ici}:{garde}', env=e)
        git('apply', '--cached', os.path.join(C.ICI, 'retours', version, 'tests.patch'), env=e)
        arbre = git('write-tree', env=e)
    nouveau = git('commit-tree', arbre, '-p', ici, '-m', f'Retour arrière : code de la {version}, sous un nouveau numéro')
    trouve = C.version_de_retour(nouveau)
    if trouve != version: sys.exit(f'ARRÊT : le code préparé n’est pas exactement celui de la {version}')
    nom = f'retour-{version}-{nouveau[:9]}'
    git('branch', nom, nouveau)
    print(f'Prêt : branche locale {nom}\nCode : exactement celui de la {version}\nRien n’a été envoyé ni publié.')
    return nouveau


if __name__ == '__main__':
    if len(sys.argv) != 2: print(__doc__); sys.exit(2)
    preparer(sys.argv[1])
