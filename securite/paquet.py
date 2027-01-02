#!/usr/bin/env python3
"""
Contrôle du paquet exact (lot 4) : les fichiers mêmes qui seront installés sur les Shield, avec leur vraie signature.

  paquet.py fiche <version> <code> <dossier> <dossier de la version officielle>   : lecture des fichiers
  paquet.py essai <abi> <version> <code> <nouveau.apk> <officiel.apk>             : mise à jour sur un Android 11 simulé

Répond oui (sortie 0) ou non (sortie 1). Aucune option pour forcer.
"""
import glob, hashlib, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import controle as C

P, ABIS = 'com.nuvio.tv', ('arm64-v8a', 'armeabi-v7a')
# Sans l'un de ces éléments, Frank n'est plus l'écran d'accueil, n'enregistre plus ou ne se rouvre plus.
PILIERS = ('android.intent.category.HOME', 'com.nuvio.tv.core.wake.Return666Service', 'com.nuvio.tv.core.wake.WakeBootReceiver', 'com.nuvio.tv.core.tools.Record666Service', 'com.nuvio.tv.MainActivity')


def run(*a, t=300):
    try: r = subprocess.run(a, capture_output=True, timeout=t)
    except subprocess.TimeoutExpired: return 124, ''
    return r.returncode, (r.stdout + r.stderr).decode(errors='replace').strip()


def outil(n): return sorted(glob.glob(os.path.join(os.environ['ANDROID_HOME'], 'build-tools', '*', n)))[-1]


def lire(apk):
    code, sig = run(outil('apksigner'), 'verify', '--print-certs', '--min-sdk-version', '24', apk)
    b = run(outil('aapt2'), 'dump', 'badging', apk)[1]; x = run(outil('aapt2'), 'dump', 'xmltree', '--file', 'AndroidManifest.xml', apk)[1]
    un = lambda r: (re.findall(r, b) or [''])[0]
    return dict(signe=code == 0, cles=sorted(set(re.findall(r'certificate SHA-256 digest: ([0-9a-f]{64})', sig))), paquet=un(r"package: name='([^']+)'"), version=un(r"versionName='([^']+)'"), code=int(un(r"versionCode='(\d+)'") or 0),
                abi=re.findall(r"'([^']+)'", un(r'(?m)^native-code: (.+)$')), essai='application-debuggable' in b, piliers=[p for p in PILIERS if p in x], droits=sorted(set(re.findall(r"uses-permission: name='([^']+)'", b))))


def juger(version, code, neufs, officiels):
    """Règle pure : ([raisons de bloquer], [lignes]). neufs / officiels = {abi: fiche}"""
    non, l = [], [f'## Paquet {version} (code {code})']
    for a in ABIS:
        n, o = neufs.get(a), officiels.get(a)
        if not n or not o: non.append(f'{a} : fichier {"à publier" if not n else "officiel"} absent'); continue
        if not n['signe'] or len(n['cles']) != 1: non.append(f'{a} : signature invalide')
        elif n['cles'] != o['cles']: non.append(f'{a} : pas la même clé que la version installée, les Shield le refuseraient')
        if n['paquet'] != P: non.append(f'{a} : mauvais nom d’appli ({n["paquet"]})')
        if (n['version'], n['code']) != (version, code): non.append(f'{a} : se dit {n["version"]} ({n["code"]})')
        if n['code'] <= o['code']: non.append(f'{a} : numéro {n["code"]} pas au-dessus du {o["code"]} installé')
        if n['abi'] != [a]: non.append(f'{a} : prévu pour {n["abi"]}')
        if n['essai']: non.append(f'{a} : version de diagnostic, pas une vraie version')
        for p in PILIERS:
            if p not in n['piliers']: non.append(f'{a} : il manque {p}')
        for t, s in (('nouvelles autorisations', set(n['droits']) - set(o['droits'])), ('autorisations retirées', set(o['droits']) - set(n['droits']))):
            if s: l.append(f'- ⚠ {a}, {t} : {", ".join(sorted(s))}')
    return non, l


def fiche(version, code, neuf, officiel):
    trouve = lambda d: {a: lire(f[0]) for a in ABIS for f in [glob.glob(os.path.join(d, f'*-{a}-release.apk'))] if len(f) == 1}
    non, l = juger(version, int(code), trouve(neuf), trouve(officiel))
    tous = sorted(glob.glob(os.path.join(neuf, '*.apk')))
    if len(tous) != len(ABIS): non.append(f'{len(tous)} fichiers au lieu de {len(ABIS)}')
    return C.verdict(non, l + [f'- {os.path.basename(f)} : {hashlib.sha256(open(f, "rb").read()).hexdigest()}' for f in tous])


# ---------- sur un Android simulé ----------

def adb(*a, t=300): return run('adb', *a, t=t)[1]
def sh(c, t=120): return adb('shell', c, t=t)


def jusqu_a(f, s, pause=3):
    fin = time.time() + s
    while time.time() < fin:
        if f(): return True
        time.sleep(pause)
    return False


def textes():
    sh('rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml')
    try: r = ET.fromstring(sh('cat /sdcard/u.xml'))
    except Exception: return []
    o = []
    def voir(n, f):
        f = f or n.get('focused') == 'true'
        if n.get('text'): o.append((n.get('text'), f))
        for c in n: voir(c, f)
    voir(r, False); return o


def touche(k, w=2): sh(f'input keyevent {k}'); time.sleep(w)


def connexion():
    """L'écran « se connecter » n'apparaît que si Frank a perdu ses réglages (ou à la toute première ouverture)."""
    return any('without account' in t.lower() or 'sans compte' in t.lower() for t, _ in textes())


def premiere_ouverture():
    for _ in range(12):
        t = textes()
        if not any('without account' in a.lower() or 'sans compte' in a.lower() for a, _ in t): break
        if any(('without account' in a.lower() or 'sans compte' in a.lower()) and f for a, f in t): touche('DPAD_CENTER', 12); break
        touche('DPAD_DOWN' if not any(f for _, f in t) else 'DPAD_RIGHT', 1)
    for _ in range(8):
        t = textes()
        if any('Nuvio experience' in a for a, _ in t) or any(f and a in ('Continue', 'Next', 'Skip', 'OK', 'Get started', 'Done', 'Continuer', 'Suivant', 'Terminer') for a, f in t): touche('DPAD_CENTER', 8)
        else: break


def essai(abi, version, code, neuf, officiel):
    non, l = [], [f'## Mise à jour réelle sur Android 11 simulé ({abi})']
    def ok(n, b, x=''):
        print(('OK  ' if b else 'KO  ') + n + ('' if b else f'  -> {str(x)[:500]}'), flush=True); l.append(f'- {"✅" if b else "❌"} {n}')
        if not b: non.append(n)
    devant = lambda: (re.findall(r'(?:mResumedActivity|topResumedActivity)\S*\s+ActivityRecord\{\S+ \S+ (\S+)', sh('dumpsys activity activities')) or ['?'])[0]
    frank = lambda: devant().startswith(P + '/')
    accueil = lambda: (sh('cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME').splitlines() or ['?'])[-1]
    infos = lambda k: (re.findall(k + r'=(.+)', sh(f'dumpsys package {P}')) or ['?'])[0].strip()
    plante = lambda: [x for x in sh('logcat -d -b crash').splitlines() if f'Process: {P}' in x or f'>>> {P}' in x]
    temoins = (f'/data/media/0/Android/data/{P}/files/666TVF/temoin.bin', f'/data/data/{P}/files/temoin.bin', f'/data/data/{P}/shared_prefs/temoin.xml', '/data/media/0/Download/temoin.bin')
    empreintes = lambda: sorted(re.findall(r'([0-9a-f]{64})  (.+)', sh('sha256sum ' + ' '.join(temoins))))
    def racine(): adb('root'); time.sleep(4); adb('wait-for-device')
    def reglages():
        """Chaque réglage enregistré par Frank : {fichier:nom}. Les valeurs qui bougent toutes seules (heures, journaux) ne sont pas comparées."""
        d = set()
        for f in sh(f'ls /data/data/{P}/shared_prefs').split():
            if not f.endswith('.xml'): continue
            try: d |= {f'{f}:{e.get("name")}' for e in ET.fromstring(sh(f'cat /data/data/{P}/shared_prefs/{f}'))}
            except ET.ParseError: d.add(f'{f}:ILLISIBLE')
        return d | {f'datastore:{f}' for f in sh(f'ls /data/data/{P}/files/datastore').split()}
    installer = lambda f: 'Success' in adb('install', '-r', '--abi', abi, f, t=600)
    sh('settings put global package_verifier_enable 0; svc power stayon true; input keyevent WAKEUP; wm dismiss-keyguard')
    ok('version officielle installée', installer(officiel)); sh(f'appops set {P} SYSTEM_ALERT_WINDOW allow; am start -n {P}/.MainActivity'); time.sleep(40)
    premiere_ouverture(); ok('version officielle ouverte', bool(sh(f'pidof {P}')), devant())
    racine(); uid = sh(f'stat -c %u /data/data/{P}')
    for d in temoins:
        with open('/tmp/temoin', 'wb') as f: f.write(b'<map><string name="temoin">garde</string></map>' if d.endswith('.xml') else os.urandom(3_000_000))
        adb('push', '/tmp/temoin', '/data/local/tmp/t'); sh(f'mkdir -p {os.path.dirname(d)}; cat /data/local/tmp/t > {d}'); sh(f'chown {uid}:{uid} {d}; restorecon {d}') if d.startswith('/data/data') else None
    ancien = accueil().split('/')[0]
    if ancien != P: sh(f'pm disable-user --user 0 {ancien}')
    time.sleep(5); ok('Frank est l’écran d’accueil', accueil().startswith(P + '/'), accueil()); avant, ne, regl = empreintes(), infos('firstInstallTime'), reglages(); ok('fichiers témoins posés (enregistrements, appli, réglages, Téléchargements)', len(avant) == 4, avant); print(f'INFO {len(regl)} réglages présents', flush=True); ok('réglages lisibles', len(regl) > 20 and not any('ILLISIBLE' in x for x in regl), sorted(regl)[:20]); ok('réglages déjà enregistrés', not connexion(), textes()[:6]); sh('logcat -b crash -c')
    ok('le paquet exact s’installe par-dessus', installer(neuf)); ok('bon numéro', infos('versionName') == version and infos('versionCode').split()[0] == str(code), (infos('versionName'), infos('versionCode')))
    ok('même appli, pas une réinstallation', infos('firstInstallTime') == ne); ok('Frank revient tout seul', jusqu_a(frank, 150), devant()); ok('il reste l’écran d’accueil', accueil().startswith(P + '/'), accueil())
    pid = sh(f'pidof {P}').split(); time.sleep(150); ok('ouvert sans redémarrer pendant 2 min 30', bool(pid) and pid[0] in sh(f'pidof {P}').split(), (pid, sh(f'pidof {P}'))); ok('réglages gardés (pas d’écran de connexion)', frank() and not connexion(), textes()[:6]); ok('fichiers intacts', empreintes() == avant, empreintes()); ok(f'les {len(regl)} réglages sont toujours là', regl <= reglages(), sorted(regl - reglages())); ok('aucun plantage', not plante(), plante())
    adb('reboot'); time.sleep(15); adb('wait-for-device'); jusqu_a(lambda: sh('getprop sys.boot_completed') == '1', 300); racine(); sh('wm dismiss-keyguard')
    ok('après redémarrage, Frank s’ouvre tout seul', jusqu_a(frank, 180), devant()); time.sleep(30); ok('réglages et fichiers toujours là', not connexion() and empreintes() == avant and regl <= reglages(), (textes()[:6], empreintes(), sorted(regl - reglages()))); ok('aucun plantage après redémarrage', not plante(), plante())
    return C.verdict(non, l)


if __name__ == '__main__':
    a = sys.argv[1:]
    if len(a) == 5 and a[0] == 'fiche': sys.exit(fiche(*a[1:]))
    if len(a) == 6 and a[0] == 'essai': sys.exit(essai(*a[1:]))
    print(__doc__); sys.exit(2)
