"""Shield simulée (Android TV 11) : le vrai Frank, un vrai disque virtuel. Rien ne sort du simulateur."""
import subprocess as sp, time, json, os, re, hashlib, threading, random, sys, traceback, zipfile, io
import http.server, socketserver
import xml.etree.ElementTree as ET
OUT='resultats'; os.makedirs(OUT,exist_ok=True)
P='com.nuvio.tv'; D=f'/data/data/{P}'; RES=[]
LOG=open(f'{OUT}/journal.txt','w')
def say(s): print(s,flush=True); LOG.write(s+'\n'); LOG.flush()
def ok(n,b,x=''):
    RES.append((n,bool(b))); say(('OK  ' if b else 'KO  ')+n+('' if b else f'  -> {x}'))
def info(s): say('INFO '+s)
def adb(*a,t=120,raw=False):
    try: r=sp.run(['adb',*a],capture_output=True,timeout=t)
    except sp.TimeoutExpired: return b'' if raw else ''
    return r.stdout if raw else (r.stdout+r.stderr).decode(errors='replace').strip()
def sh(c,t=120): return adb('shell',c,t=t)
priv=lambda p:p.startswith('/data/data/')
def ra(c): return "run-as "+P+" sh -c '"+c+"'"
def cat(p): return adb('exec-out',ra(f'cat "{p}"')+' 2>/dev/null' if priv(p) else f'cat "{p}" 2>/dev/null',raw=True)
def push(data,dest):
    open('/tmp/p','wb').write(data if isinstance(data,bytes) else data.encode())
    if not priv(dest) and not dest.startswith('/storage/'): return adb('push','/tmp/p',dest)
    adb('push','/tmp/p','/data/local/tmp/p'); return sh('cat /data/local/tmp/p | '+ra(f'mkdir -p "{os.path.dirname(dest)}"; cat > "{dest}"'))
EMU=None
def boot(wipe=False):
    global EMU
    a=[os.environ['ANDROID_HOME']+'/emulator/emulator','-avd','shield','-no-window','-gpu','swiftshader_indirect','-no-snapshot','-no-audio','-no-boot-anim','-memory','3072','-partition-size','4096']+(['-wipe-data'] if wipe else [])
    EMU=sp.Popen(a,stdout=open(f'{OUT}/emulateur.txt','a'),stderr=sp.STDOUT); time.sleep(20)
    if EMU.poll() is not None: raise SystemExit('émulateur arrêté : '+open(f'{OUT}/emulateur.txt').read()[-1500:])
    ready()
def ready():
    adb('wait-for-device',t=300)
    for _ in range(80):
        if sh('getprop sys.boot_completed')=='1': break
        time.sleep(3)
    info('adb : '+adb('devices').replace('\n',' ')); time.sleep(8)
def usb():
    """Chemin du disque virtuel, tel que Frank le voit et tel que root le voit."""
    for _ in range(30):
        m=re.search(r'public:\S+ mounted (\S+)',sh('sm list-volumes'))
        if m: return m.group(1)
        time.sleep(2)
def usbfiles(): return f'/storage/{U}/Android/data/{P}/files/666TVF'
def raw(p): return p
def ls(p): return [x for x in sh(ra(f'ls -A "{p}"')+' 2>/dev/null' if priv(p) else f'ls -A "{p}" 2>/dev/null').splitlines() if x and 'No such' not in x]
def start(w=25,perm=True):
    if perm: sh(f'appops set {P} SYSTEM_ALERT_WINDOW allow; pm grant {P} android.permission.READ_EXTERNAL_STORAGE')
    sh(f'am start -n {P}/.MainActivity'); time.sleep(w)
def stop(): sh(f'am force-stop {P}'); time.sleep(2)
def pid(): return sh(f'pidof {P}').split(' ')[0]
def shot(n):
    f=f'{OUT}/{n}.png'; open(f,'wb').write(adb('exec-out','screencap -p',raw=True))
    try:
        from PIL import Image; import base64; im=Image.open(f).convert('RGB'); im.thumbnail((800,450)); im.save('/tmp/s.jpg',quality=45); print(f'IMAGE {n} '+base64.b64encode(open('/tmp/s.jpg','rb').read()).decode(),flush=True)
    except Exception as e: info(f'image {n} : {e}')
def ui():
    for _ in range(4):
        sh('rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml',t=60); x=cat('/sdcard/u.xml')
        try: return ET.fromstring(x)
        except Exception: time.sleep(3)
def texts():
    u=ui(); out=[]
    def walk(n,f):
        f=f or n.get('focused')=='true'
        if n.get('text'): out.append((n.get('text'),'true' if f else 'false'))
        for c in n: walk(c,f)
    if u is not None: walk(u,False)
    return out
def key(k,w=2): sh(f'input keyevent {k}'); time.sleep(w)
def prefs(n='666tv_outils'):
    x=cat(f'{D}/shared_prefs/{n}.xml'); d={}
    try:
        for e in ET.fromstring(x): d[e.get('name')]=e.get('value') if e.get('value') is not None else (e.text or '')
    except Exception: pass
    return d
def setlong(kv,n='666tv_outils'):
    d=prefs(n); p=f'{D}/shared_prefs/{n}.xml'; x=cat(p).decode(errors='replace') or "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>"
    if '<map />' in x: x=x.replace('<map />','<map>\n</map>')
    for k,v in kv.items():
        x=re.sub(rf'\s*<long name="{k}"[^>]*/>','',x); x=x.replace('</map>',f'    <long name="{k}" value="{v}" />\n</map>')
    push(x,p)
now=lambda:int(float(sh('date +%s'))*1000)
def older(h,keys=('last_backup','bk_try','bk_disque_ok','bk_born')):
    d=prefs(); setlong({k:int(d[k])-h*3600000 for k in keys if d.get(k,'0').lstrip('-').isdigit() and int(d.get(k,'0'))>0})
DL=lambda:[x for x in ls('/sdcard/Download') if x.startswith('666tv')]
APP=lambda:[x for x in ls(f'/sdcard/Android/data/{P}/files') if x.endswith('.zip')]
SAV=lambda:ls(raw(usbfiles()+'/Sauvegardes'))
def debranche():
    global VOL
    VOL=re.search(r'(public:\S+) mounted',sh('sm list-volumes')).group(1); sh(f'sm unmount {VOL}'); time.sleep(4); info('disque débranché')
def rebranche():
    global U
    sh(f'sm mount {VOL}'); time.sleep(4); U=usb(); info(f'disque rebranché : {SAV()}')
def formate():
    global U
    stop(); sh(f"sm partition {re.findall(r'disk:'+chr(92)+'S+',sh('sm list-disks'))[0]} public"); time.sleep(5); U=usb()
def usine(perm=True):
    """Réinitialisation d’usine : tout est effacé sur la Shield, le disque débranché reste intact."""
    stop(); debranche(); sh(f'pm clear {P}'); rebranche()
def places(n): info(f'{n} | disque={SAV()} | Téléchargements={DL()} | appli={APP()}')
def mark():
    """De « vrais réglages » : 60 fichiers + une marque reconnaissable."""
    x='x'*400; q=chr(34); b=chr(92)
    lines=''.join('echo '+q+f'<map><string name={b}{q}r{b}{q}>reglage {i} {x}</string></map>'+q+f' > essai_{i}.xml'+chr(10) for i in range(60))
    push(lines,D+'/shared_prefs/m.sh'); sh(ra(f'cd {D}/shared_prefs; sh m.sh; rm m.sh')); ok('réglages d’essai posés',marked(),cat(f'{D}/shared_prefs/essai_7.xml')[:80])
def marked(): return 'reglage 7' in cat(f'{D}/shared_prefs/essai_7.xml').decode(errors='replace')
def install(n):
    r=adb('install','-r','-d',f'{n}.apk',t=300); info(f'installation {n} : {r.splitlines()[-1] if r else "?"}'); sh(f'pm grant {P} android.permission.READ_EXTERNAL_STORAGE'); return 'Success' in r
def etat(): return {k:v for k,v in prefs().items() if k.startswith('bk_etat')}
def crash(n):
    c=sh('logcat -d -b crash'); open(f'{OUT}/plantages-{n}.txt','w').write(c); return f'Process: {P}' in c
def logs(n): open(f'{OUT}/logcat-{n}.txt','w').write(sh('logcat -d -v time',t=60)); 
def dialog(): return [t for t,_ in texts() if 'trouvée' in t and 'Sauvegarde' in t]
def passer():
    """Écran de connexion → « Continuer sans compte »."""
    for _ in range(8):
        t=texts()
        if not any('without account' in a for a,_ in t): return
        if any('without account' in a and f=='true' for a,f in t): key('DPAD_CENTER',12); return
        key('DPAD_DOWN' if not any(f=='true' for a,f in t) or any(a=='Terms' and f=='true' for a,f in t) else 'DPAD_RIGHT',1)
def waitdialog(s=110):
    e=time.time()+s
    while time.time()<e:
        d=dialog()
        if d: return d[0]
        time.sleep(4)
# --- petit serveur de films (sur la machine de l'essai) ---
FILMS={'A':random.Random(1).randbytes(60_000_000),'B':random.Random(2).randbytes(45_000_000),'C':random.Random(3).randbytes(200_000_000)}; RATE=[3_000_000]; HITS=[]
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(self,*a): pass
    def do_GET(self):
        d=FILMS.get(self.path.strip('/').split('.')[0])
        if d is None: self.send_error(404); return
        r=re.match(r'bytes=(\d+)-',self.headers.get('Range','')); s=int(r.group(1)) if r else 0; HITS.append((self.path,s))
        if s>=len(d):
            self.send_response(416); self.send_header('Content-Range',f'bytes */{len(d)}'); self.send_header('Content-Length','0'); self.end_headers(); return
        self.send_response(206 if r else 200); self.send_header('Content-Length',str(len(d)-s))
        if r: self.send_header('Content-Range',f'bytes {s}-{len(d)-1}/{len(d)}')
        self.end_headers()
        try:
            while s<len(d): self.wfile.write(d[s:s+65536]); s+=65536; time.sleep(65536/RATE[0])
        except Exception: pass
class S(socketserver.ThreadingMixIn,http.server.HTTPServer): daemon_threads=True
threading.Thread(target=S(('0.0.0.0',8777),H).serve_forever,daemon=True).start()
sha=lambda b:hashlib.sha256(b).hexdigest()
def rec(id,name,film,status,**k): return dict(id=id,title=name,contentName=name,contentId=id,contentType='movie',quality='1080p',url=f'http://10.0.2.2:8777/{film}.mkv',headers={},path=f'{usbfiles()}/{name}.mkv',total=-1,status=status,addedAt=1,usb=True,**k)
GK='groups_v1'
IDX=f'{D}/files/enregistrements666.json'
def setindex(l): push(l if isinstance(l,(str,bytes)) else json.dumps(l),IDX)
def index():
    try: return json.loads(cat(IDX))
    except Exception: return None
def fsize(p): 
    s=sh(f'stat -c %s "{raw(p)}" 2>/dev/null'); return int(s) if s.isdigit() else -1
def fsha(p): return sh(f'sha256sum "{raw(p)}" 2>/dev/null',t=200).split(' ')[0]
def waitfor(f,s,every=2):
    e=time.time()+s
    while time.time()<e:
        if f(): return True
        time.sleep(every)
    return False

def foc(): return ' | '.join(a for a,f in texts() if f=='true')
def s_ecran():
    info('=== 11. Écran Sauvegarde'); sh(f'pm uninstall {P}'); install('lot1'); start(12); stop(); setlong({'last_backup':now()-50*3600000}); start(25); stop(); older(26); start(25); accueil(); time.sleep(10); info('versions sur le disque : '+str(SAV()))
    LIVRE=lambda:any(a.strip().lower() in ('journal de bord','ordre du menu') or 'journal de bord' in a.lower() for a,_ in texts())
    stop(); r=sh(f'am start -n {P}/.MainActivity -a android.intent.action.VIEW -d android-app://androidx.navigation/tools_666'); time.sleep(30); vu=LIVRE(); info(f'lien direct : {vu} {[t for t,_ in texts()][:5]}'); shot('12-livre')
    if not vu:
        stop(); start(22)
        for y in (480,596,712,828,943,364,248):
            sh(f'input tap 95 {y}'); time.sleep(9); t=[a for a,_ in texts()]; info(f'menu {y} : {t[:6]}')
            if any('Livre des morts' in a for a in t): key('DPAD_CENTER',14); vu=LIVRE(); shot('12-livre'); break
            if not t or 'home catalogs' not in t[0]: stop(); start(22)
    ok('le livre (Outils 666) s’ouvre',vu)
    if not vu: return
    info('curseur : '+foc()); vu=False
    for _ in range(16):
        if foc().strip().lower().endswith('sauvegarde'): vu=True; break
        key('DPAD_DOWN',2)
    key('DPAD_CENTER',12); shot('13-sauvegarde'); t=[a for a,_ in texts()]; info(str(t)); ok('l’écran Sauvegarde affiche les 3 emplacements',sum('copie vérifiée' in a for x in t for a in x.split(chr(10)))==3,t)
    key('DPAD_RIGHT',2)
    for _ in range(9):
        if '31 décembre' in foc() or '30 décembre' in foc() or '29 décembre' in foc(): break
        key('DPAD_DOWN',2)
    shot('14-versions'); a=foc(); info('curseur : '+a); ok('les versions datées sont dans la liste','fichiers' in a,a)
    p0=pid(); key('DPAD_CENTER',5); b=foc(); info('après un appui : '+b); ok('un seul appui ne restaure rien, il faut confirmer','Encore OK' in b and pid()==p0,b); key('BACK',2); stop()
def prepare():
    global U
    boot(True); info('Android '+sh('getprop ro.build.version.release')+' · '+sh('getprop ro.product.model')+' · '+sh('getprop ro.product.device'))
    sh('settings put global package_verifier_enable 0'); sh('sm set-virtual-disk true'); time.sleep(6)
    d=re.findall(r'disk:\S+',sh('sm list-disks')); info(f'disque virtuel : {d}'); sh(f'sm partition {d[0]} public'); U=usb(); info(f'monté : {U}'); ok('disque USB virtuel monté',U)

def s_reference():
    info('=== 1. Témoin : la 2.0.183, données vidées'); install('reference-2.0.183'); start(20); stop(); mark(); setlong({'last_backup':now()-30*3600000}); start(35); places('après la sauvegarde du jour'); shot('01-accueil-2.0.183')
    n=SAV(); z=cat(raw(usbfiles())+'/Sauvegardes/'+n[0]) if n else b''; ok('témoin : la 2.0.183 sauvegarde bien sur le disque',b'essai_7' in z,n)
    stop(); info('pm clear : '+sh(f'pm clear {P}')); places('juste après « vider les données »'); start(40); places('après réouverture'); n=SAV(); z=cat(raw(usbfiles())+'/Sauvegardes/'+n[0]) if n else b''
    ok('témoin : le défaut est bien là (la bonne copie du disque a disparu)',b'essai_7' not in z,n); stop()

def s_neuve():
    info('=== 2. Lot 1 : mise à jour depuis la 2.0.183'); sh(f'pm uninstall {P}'); sh('rm -f /sdcard/Download/666tv*'); install('reference-2.0.183'); start(20); stop(); mark(); setlong({'last_backup':now()-30*3600000}); start(35); stop(); places('avant la mise à jour')
    ok('mise à jour installée par-dessus',install('lot1')); start(30); ok('pas de fenêtre « installation neuve » sur une Shield déjà réglée',not dialog()); shot('02-apres-mise-a-jour'); ok('les réglages sont toujours là',marked()); stop()
    older(30); start(40); places('sauvegarde du jour, lot 1'); e=etat(); info(str(e)); ok('les 3 emplacements sont vérifiés',len(e)==3 and all(v.startswith('OK|') for v in e.values()),e)
    ok('copie datée sur le disque, ancienne copie gardée',len(SAV())==2,SAV()); logs('2'); stop()
    global BON; BON=[x for x in SAV() if '-2' in x]
    info('=== 3. Réinitialisation d’usine : ce que le disque garde'); film=record('Film a moi','A'); info(f'film enregistré : {done(film)}'); stop(); debranche(); rebranche(); a=ls(usbfiles()); usine(); b=ls(usbfiles()); info(f'réinitialisation d’usine : disque avant={a} après={b}')
    info('=== 4. Lot 1 : réinitialisation d’usine (disque intact)'); before=SAV(); start(5); t=waitdialog(); shot('03-fenetre-restaurer'); tt=texts(); info(str(tt)); ok('la fenêtre propose la sauvegarde',t,tt)
    ok('le curseur est sur « Plus tard »',any(a.lower()=='plus tard' and f=='true' for a,f in tt),tt)
    ok('aucune copie écrite ni effacée',SAV()==before,SAV()); ok('aucune restauration lancée seule',not marked())
    key('DPAD_CENTER',4); ok('« Plus tard » ferme la fenêtre, rien ne change',t and not dialog() and not marked() and SAV()==before); shot('04-plus-tard'); stop()
    start(5); t=waitdialog(); ok('reproposée à l’ouverture suivante',t)
    for k in ('DPAD_RIGHT','DPAD_LEFT','DPAD_UP'):
        if any(a.lower()=='restaurer' and f=='true' for a,f in texts()): break
        key(k)
    info(f"curseur : {[a for a,f in texts() if f=='true']}"); p0=pid(); key('DPAD_CENTER',25); p1=pid(); info(f'processus {p0} -> {p1}'); shot('05-apres-restauration')
    ok('« Restaurer » remet les réglages',marked()); ok('Frank se rouvre tout seul après la restauration',p1 and p1!=p0,p1)
    if not p1 or p1==p0: stop(); start(20)
    ok('plus de fenêtre après la restauration',not dialog()); ok('même installation retrouvée',prefs().get('last_backup','0')!='0',prefs().get('last_backup')); logs('3'); stop()
    info('=== 4 bis. Permission pas encore donnée'); usine(); start(5,perm=False); t=waitdialog(110); shot('06-sans-permission'); ok('la fenêtre s’affiche aussi',t,texts()[:6]); stop()
    info('=== 4 ter. Neuve sans restaurer, 25 h plus tard'); usine(); before=SAV(); start(30); stop(); older(25); start(45); places('25 h après'); ok('les bonnes copies sont encore là, la nouvelle s’ajoute',before and all(b in SAV() for b in before) and len(SAV())==len(before)+1,(before,SAV())); stop()
    info('=== 5. « Vider les données » dans Android (disque branché)'); film=record('Film deux','A'); done(film); stop(); a=ls(usbfiles()); sh(f'pm clear {P}'); info(f'disque avant={a} après={ls(usbfiles())} | Téléchargements={DL()}'); d0=DL(); start(5); t=waitdialog(90); info(f'fenêtre : {t}'); ok('rien d’écrit ni d’effacé tant que l’installation est neuve',DL()==d0 and not SAV(),(DL(),SAV())); stop()
    info('=== 5 bis. Désinstallation (problème 10, hors lot)'); a=SAV(); sh(f'pm uninstall {P}'); info(f'disque avant={a} après={SAV()} | Téléchargements après={DL()}')

def s_liste():
    info('=== 6. Liste des enregistrements'); sh(f'pm uninstall {P}'); install('lot1'); start(15); stop()
    a=f'{usbfiles()}/Alien.mkv'; d=f'{usbfiles()}/Dune (2024).mkv'
    setindex([rec('tt1','Alien','B','QUEUED'),rec('tt2','Dune','B','QUEUED',year='2024')|{'path':d}]); start(5); ok('deux films enregistrés',waitfor(lambda:fsize(a)>0 and fsize(d)>0,150),index()); time.sleep(5); stop()
    c=cat(usbfiles()+'/enregistrements666.json').decode(errors='replace'); ok('copie de la liste à côté des films, sans aucun lien','tt1' in c and '10.0.2.2' not in c and 'http' not in c,c[:300])
    def vue(): return [(r['id'],r['contentName'],r['keep'],r['status']) for r in (index() or [])]
    setindex('[{"id":"tt1","ti'); sh(ra(f'rm -f {IDX}.avant')); start(40); l=index() or []; info(str(vue())); ok('liste abîmée : les deux fiches reviennent du disque, « Garder »',len(l)==2 and all(r['keep'] and r['status']=='DONE' for r in l),l); ok('l’original illisible est mis de côté',any('illisible' in x for x in ls(f'{D}/files')),ls(f'{D}/files')); stop()
    setindex('[{"cou'); start(40); info(str(vue())); ok('liste abîmée, version d’avant présente : liste complète',len(index() or [])==2); stop()
    usine(); start(45); info('après réinitialisation d’usine : '+str(vue())); ok('réinitialisation d’usine : les films reviennent dans la liste, « Garder »',len(index() or [])==2 and all(r['keep'] for r in index()),index()); ok('les deux films sont intacts sur le disque',fsha(a)==sha(FILMS['B']) and fsha(d)==sha(FILMS['B'])); shot('08-liste'); stop()
def record(name,film): p=f'{usbfiles()}/{name}.mkv'; setindex([rec('tt'+str(abs(hash(name))%9999),name,film,'QUEUED')]); start(3); return p
def done(p,s=150): return waitfor(lambda:fsize(p)>0 and (index() or [{}])[0].get('status')=='DONE',s)
def s_reprise():
    global U
    info('=== 7. Reprise, même lien'); HITS.clear(); p=record('Film un','A'); b=waitfor(lambda:fsize(p+'.part')>12_000_000,90); ok('enregistrement en route',b,(index(),sh('logcat -d -s Record666')[-600:])); 
    if not b: return
    sh(f'am force-stop {P}'); time.sleep(3); s=fsize(p+'.part'); info(f'Frank tué net à {s}'); 
    if not pid(): start(3)
    waitfor(lambda:fsize(p+'.part')>s+6_000_000,60); info(f'demandes : {HITS}'); ok('reprend où il en était',any(x[1]>1_000_000 for x in HITS),HITS)
    info('redémarrage de la Shield'); adb('reboot'); time.sleep(20); ready(); U=usb(); s=fsize(p+'.part'); info(f'après redémarrage : {s}, disque {U}, Frank ouvert seul : {bool(pid())}'); n=len(HITS)
    if not pid(): start(3)
    ok('enregistrement fini après le redémarrage',done(p),(index(),fsize(p+'.part'))); ok('fichier identique à l’original',fsha(p)==sha(FILMS['A'])); info(f'demandes : {HITS}'); stop()
    info('=== 9. Morceau d’un ancien lien'); p=record('Film trois','A'); waitfor(lambda:fsize(p+'.part')>12_000_000,60); stop(); info(f'morceau de l’ancien lien : {fsize(p+".part")}'); HITS.clear(); setindex([rec('tt77','Film trois','B','QUEUED')|{'fromZero':True}]); start(3); ok('fini',done(p)); ok('exactement le second fichier',fsha(p)==sha(FILMS['B']),fsize(p)); info(f'demandes : {HITS}'); stop()

def s_courant():
    global U
    for v in ('lot1','reference-2.0.183'):
        sh(f'pm uninstall {P}'); install(v); start(12); stop()
        for n,t in ((1,35),(2,45),(3,55),(4,40)) if v=='lot1' else ((1,35),(2,45),(3,55)):
            formate();             info(f'=== 8.{n} {v} : coupure de courant après environ {t} s'); HITS.clear(); p=record(f'Coupure {n}','C'); waitfor(lambda:fsize(p+'.part')>1_000_000,60,1); time.sleep(t); s=fsize(p+'.part'); info(f'courant coupé à {s}'); EMU.kill(); EMU.wait(); sp.run(['pkill','-9','-f','qemu-system']); time.sleep(5); adb('kill-server'); adb('start-server'); boot(); U=usb(); stop(); s2=fsize(p+'.part'); info(f'au retour : morceau={s2}, liste={[(r["contentName"],r["status"]) for r in (index() or [])]}')
            part=cat(p+'.part') if s2>0 else b''; bad=next((i for i in range(0,len(part),4096) if part[i:i+4096]!=FILMS['C'][i:i+4096]),None); info(f'{v} : morceau gardé '+('SAIN' if bad is None else f'ABÎMÉ à partir de {bad} sur {len(part)}'))
            ok(f'{v} {n} : la liste a survécu',index()); start(3); f=done(p,240); g=fsha(p)==sha(FILMS['C']); info(f'demandes : {HITS}')
            (ok if v=='lot1' else (lambda n,b,x='':info(('identique : ' if b else 'DIFFÉRENT : ')+n)))(f'{v} {n} : fini et identique après la coupure',f and g,(f,g,fsize(p))); stop(); sh(ra(f'rm -f "{p}" "{p}.part"'))

def accueil():
    if dialog(): key('BACK',3)
    passer()
    for _ in range(6):
        t=texts()
        if any('Nuvio experience' in a for a,_ in t) or any(f=='true' and a in ('Continue','Next','Skip','OK','Get started','Done') for a,f in t): key('DPAD_CENTER',8)
        else: break
def s_memoire():
    info('=== 10. Mémoire 666 (défaut voisin, observé seulement)'); M=lambda:cat(usbfiles()+'/666tv_memoire.json').decode(errors='replace')
    for n in ('reference-2.0.183','lot1'):
        sh(f'pm uninstall {P}'); install(n); start(12); stop(); push('<map><string name="'+GK+'">{&quot;ESSAI&quot;:{&quot;fr&quot;:9,&quot;other&quot;:0,&quot;sf&quot;:3,&quot;sn&quot;:0}}</string></map>',f'{D}/shared_prefs/666tv_groups.xml')
        start(25); accueil(); r=waitfor(lambda:'ESSAI' in M(),300,5); info(f'{n} : mémoire apprise copiée sur le disque : {r}'); shot('10-'+n); info(str([t for t,_ in texts()][:12]))
        if not r: stop(); continue
        usine(); info('après réinitialisation : '+('mémoire toujours sur le disque' if 'ESSAI' in M() else 'perdue')); start(25); accueil(); r=waitfor(lambda:'ESSAI' not in M(),300,5); info(f'{n} : copie de la mémoire '+('ÉCRASÉE : '+M()[:250] if r else 'intacte après 5 min')); stop()
def prepare():
    global U
    boot(True); info('Android '+sh('getprop ro.build.version.release')+' · '+sh('getprop ro.product.model')+' · '+sh('getprop ro.product.device'))
    sh('settings put global package_verifier_enable 0'); sh('sm set-virtual-disk true'); time.sleep(6)
    d=re.findall(r'disk:\S+',sh('sm list-disks')); info(f'disque virtuel : {d}'); sh(f'sm partition {d[0]} public'); U=usb(); info(f'monté : {U}'); ok('disque USB virtuel monté',U)

def s_reference():
    info('=== 1. Témoin : la 2.0.183, données vidées'); install('reference-2.0.183'); start(20); stop(); mark(); setlong({'last_backup':now()-30*3600000}); start(35); places('après la sauvegarde du jour'); shot('01-accueil-2.0.183')
    n=SAV(); z=cat(raw(usbfiles())+'/Sauvegardes/'+n[0]) if n else b''; ok('témoin : la 2.0.183 sauvegarde bien sur le disque',b'essai_7' in z,n)
    stop(); info('pm clear : '+sh(f'pm clear {P}')); places('juste après « vider les données »'); start(40); places('après réouverture'); n=SAV(); z=cat(raw(usbfiles())+'/Sauvegardes/'+n[0]) if n else b''
    ok('témoin : le défaut est bien là (la bonne copie du disque a disparu)',b'essai_7' not in z,n); stop()

def s_neuve():
    info('=== 2. Lot 1 : mise à jour depuis la 2.0.183'); sh(f'pm uninstall {P}'); sh('rm -f /sdcard/Download/666tv*'); install('reference-2.0.183'); start(20); stop(); mark(); setlong({'last_backup':now()-30*3600000}); start(35); stop(); places('avant la mise à jour')
    ok('mise à jour installée par-dessus',install('lot1')); start(30); ok('pas de fenêtre « installation neuve » sur une Shield déjà réglée',not dialog()); shot('02-apres-mise-a-jour'); ok('les réglages sont toujours là',marked()); stop()
    older(30); start(40); places('sauvegarde du jour, lot 1'); e=etat(); info(str(e)); ok('les 3 emplacements sont vérifiés',len(e)==3 and all(v.startswith('OK|') for v in e.values()),e)
    ok('copie datée sur le disque, ancienne copie gardée',len(SAV())==2,SAV()); logs('2'); stop()
    global BON; BON=[x for x in SAV() if '-2' in x]
    info('=== 3. Réinitialisation d’usine : ce que le disque garde'); film=record('Film a moi','A'); info(f'film enregistré : {done(film)}'); stop(); debranche(); rebranche(); a=ls(usbfiles()); usine(); b=ls(usbfiles()); info(f'réinitialisation d’usine : disque avant={a} après={b}')
    info('=== 4. Lot 1 : réinitialisation d’usine (disque intact)'); before=SAV(); start(5); t=waitdialog(); shot('03-fenetre-restaurer'); tt=texts(); info(str(tt)); ok('la fenêtre propose la sauvegarde',t,tt)
    ok('le curseur est sur « Plus tard »',any(a.lower()=='plus tard' and f=='true' for a,f in tt),tt)
    ok('aucune copie écrite ni effacée',SAV()==before,SAV()); ok('aucune restauration lancée seule',not marked())
    key('DPAD_CENTER',4); ok('« Plus tard » ferme la fenêtre, rien ne change',t and not dialog() and not marked() and SAV()==before); shot('04-plus-tard'); stop()
    start(5); t=waitdialog(); ok('reproposée à l’ouverture suivante',t)
    for k in ('DPAD_RIGHT','DPAD_LEFT','DPAD_UP'):
        if any(a.lower()=='restaurer' and f=='true' for a,f in texts()): break
        key(k)
    info(f"curseur : {[a for a,f in texts() if f=='true']}"); p0=pid(); key('DPAD_CENTER',25); p1=pid(); info(f'processus {p0} -> {p1}'); shot('05-apres-restauration')
    ok('« Restaurer » remet les réglages',marked()); ok('Frank se rouvre tout seul après la restauration',p1 and p1!=p0,p1)
    if not p1 or p1==p0: stop(); start(20)
    ok('plus de fenêtre après la restauration',not dialog()); ok('même installation retrouvée',prefs().get('last_backup','0')!='0',prefs().get('last_backup')); logs('3'); stop()
    info('=== 4 bis. Permission pas encore donnée'); usine(); start(5,perm=False); t=waitdialog(110); shot('06-sans-permission'); ok('la fenêtre s’affiche aussi',t,texts()[:6]); stop()
    info('=== 4 ter. Neuve sans restaurer, 25 h plus tard'); usine(); before=SAV(); start(30); stop(); older(25); start(45); places('25 h après'); ok('les bonnes copies sont encore là, la nouvelle s’ajoute',before and all(b in SAV() for b in before) and len(SAV())==len(before)+1,(before,SAV())); stop()
    info('=== 5. « Vider les données » dans Android (disque branché)'); film=record('Film deux','A'); done(film); stop(); a=ls(usbfiles()); sh(f'pm clear {P}'); info(f'disque avant={a} après={ls(usbfiles())} | Téléchargements={DL()}'); d0=DL(); start(5); t=waitdialog(90); info(f'fenêtre : {t}'); ok('rien d’écrit ni d’effacé tant que l’installation est neuve',DL()==d0 and not SAV(),(DL(),SAV())); stop()
    info('=== 5 bis. Désinstallation (problème 10, hors lot)'); a=SAV(); sh(f'pm uninstall {P}'); info(f'disque avant={a} après={SAV()} | Téléchargements après={DL()}')

def s_liste():
    info('=== 6. Liste des enregistrements'); sh(f'pm uninstall {P}'); install('lot1'); start(15); stop()
    a=f'{usbfiles()}/Alien.mkv'; d=f'{usbfiles()}/Dune (2024).mkv'
    setindex([rec('tt1','Alien','B','QUEUED'),rec('tt2','Dune','B','QUEUED',year='2024')|{'path':d}]); start(5); ok('deux films enregistrés',waitfor(lambda:fsize(a)>0 and fsize(d)>0,150),index()); time.sleep(5); stop()
    c=cat(usbfiles()+'/enregistrements666.json').decode(errors='replace'); ok('copie de la liste à côté des films, sans aucun lien','tt1' in c and '10.0.2.2' not in c and 'http' not in c,c[:300])
    def vue(): return [(r['id'],r['contentName'],r['keep'],r['status']) for r in (index() or [])]
    setindex('[{"id":"tt1","ti'); sh(ra(f'rm -f {IDX}.avant')); start(40); l=index() or []; info(str(vue())); ok('liste abîmée : les deux fiches reviennent du disque, « Garder »',len(l)==2 and all(r['keep'] and r['status']=='DONE' for r in l),l); ok('l’original illisible est mis de côté',any('illisible' in x for x in ls(f'{D}/files')),ls(f'{D}/files')); stop()
    setindex('[{"cou'); start(40); info(str(vue())); ok('liste abîmée, version d’avant présente : liste complète',len(index() or [])==2); stop()
    usine(); start(45); info('après réinitialisation d’usine : '+str(vue())); ok('réinitialisation d’usine : les films reviennent dans la liste, « Garder »',len(index() or [])==2 and all(r['keep'] for r in index()),index()); ok('les deux films sont intacts sur le disque',fsha(a)==sha(FILMS['B']) and fsha(d)==sha(FILMS['B'])); shot('08-liste'); stop()
def record(name,film): p=f'{usbfiles()}/{name}.mkv'; setindex([rec('tt'+str(abs(hash(name))%9999),name,film,'QUEUED')]); start(3); return p
def done(p,s=150): return waitfor(lambda:fsize(p)>0 and (index() or [{}])[0].get('status')=='DONE',s)
def s_reprise():
    global U
    info('=== 7. Reprise, même lien'); HITS.clear(); p=record('Film un','A'); b=waitfor(lambda:fsize(p+'.part')>12_000_000,90); ok('enregistrement en route',b,(index(),sh('logcat -d -s Record666')[-600:])); 
    if not b: return
    sh(f'am force-stop {P}'); time.sleep(3); s=fsize(p+'.part'); info(f'Frank tué net à {s}'); 
    if not pid(): start(3)
    waitfor(lambda:fsize(p+'.part')>s+6_000_000,60); info(f'demandes : {HITS}'); ok('reprend où il en était',any(x[1]>1_000_000 for x in HITS),HITS)
    info('redémarrage de la Shield'); adb('reboot'); time.sleep(20); ready(); U=usb(); s=fsize(p+'.part'); info(f'après redémarrage : {s}, disque {U}, Frank ouvert seul : {bool(pid())}'); n=len(HITS)
    if not pid(): start(3)
    ok('enregistrement fini après le redémarrage',done(p),(index(),fsize(p+'.part'))); ok('fichier identique à l’original',fsha(p)==sha(FILMS['A'])); info(f'demandes : {HITS}'); stop()
    info('=== 9. Morceau d’un ancien lien'); p=record('Film trois','A'); waitfor(lambda:fsize(p+'.part')>12_000_000,60); stop(); info(f'morceau de l’ancien lien : {fsize(p+".part")}'); HITS.clear(); setindex([rec('tt77','Film trois','B','QUEUED')|{'fromZero':True}]); start(3); ok('fini',done(p)); ok('exactement le second fichier',fsha(p)==sha(FILMS['B']),fsize(p)); info(f'demandes : {HITS}'); stop()

def s_courant():
    global U
    for v in ('lot1','reference-2.0.183'):
        sh(f'pm uninstall {P}'); install(v); start(12); stop()
        for n,t in ((1,35),(2,45),(3,55),(4,40)) if v=='lot1' else ((1,35),(2,45),(3,55)):
            formate();             info(f'=== 8.{n} {v} : coupure de courant après environ {t} s'); HITS.clear(); p=record(f'Coupure {n}','C'); waitfor(lambda:fsize(p+'.part')>1_000_000,60,1); time.sleep(t); s=fsize(p+'.part'); info(f'courant coupé à {s}'); EMU.kill(); EMU.wait(); sp.run(['pkill','-9','-f','qemu-system']); time.sleep(5); adb('kill-server'); adb('start-server'); boot(); U=usb(); stop(); s2=fsize(p+'.part'); info(f'au retour : morceau={s2}, liste={[(r["contentName"],r["status"]) for r in (index() or [])]}')
            part=cat(p+'.part') if s2>0 else b''; bad=next((i for i in range(0,len(part),4096) if part[i:i+4096]!=FILMS['C'][i:i+4096]),None); info(f'{v} : morceau gardé '+('SAIN' if bad is None else f'ABÎMÉ à partir de {bad} sur {len(part)}'))
            ok(f'{v} {n} : la liste a survécu',index()); start(3); f=done(p,240); g=fsha(p)==sha(FILMS['C']); info(f'demandes : {HITS}')
            (ok if v=='lot1' else (lambda n,b,x='':info(('identique : ' if b else 'DIFFÉRENT : ')+n)))(f'{v} {n} : fini et identique après la coupure',f and g,(f,g,fsize(p))); stop(); sh(ra(f'rm -f "{p}" "{p}.part"'))

try:
    prepare()
    for f in {'reglages':(s_reference,s_neuve),'films':(s_liste,s_reprise,s_courant),'memoire':(s_ecran,)}[sys.argv[1]]:
        try: f(); 
        except Exception: ok(f'{f.__name__} : essai interrompu',False,traceback.format_exc()[-900:])
        ok(f'aucun plantage de Frank ({f.__name__})',not crash(f.__name__))
finally:
    logs('fin'); k=[n for n,b in RES if not b]; say(f'BILAN {len(RES)-len(k)}/{len(RES)} réussis'); [say('  échec : '+n) for n in k]
    sp.run(['pkill','-9','-f','qemu-system'])
sys.exit(1 if k else 0)
