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
def accueil():
    if dialog(): key('BACK',3)
    passer()
    for _ in range(6):
        t=texts()
        if any('Nuvio experience' in a for a,_ in t) or any(f=='true' and a in ('Continue','Next','Skip','OK','Get started','Done') for a,f in t): key('DPAD_CENTER',8)
        else: break
def s_memoire():
    info('=== 10. Mémoire 666'); M=lambda:cat(usbfiles()+'/666tv_memoire.json').decode(errors='replace')
    for n in ('reference-2.0.183','lot1'):
        formate(); sh(f'pm uninstall {P}'); install(n); start(12); stop(); push('<map><string name="'+GK+'">{&quot;ESSAI&quot;:{&quot;fr&quot;:9,&quot;other&quot;:0,&quot;sf&quot;:3,&quot;sn&quot;:0}}</string></map>',f'{D}/shared_prefs/666tv_groups.xml')
        start(25); accueil(); r=waitfor(lambda:'ESSAI' in M(),300,5); info(f'{n} : mémoire apprise copiée sur le disque : {r}')
        if not r: ok(n+' : essai mémoire possible',False); stop(); continue
        usine(); m0=M(); info('après réinitialisation : '+('mémoire toujours sur le disque' if 'ESSAI' in m0 else 'perdue')); start(25); accueil(); waitfor(lambda:M()!=m0,300,3); time.sleep(5); m1=M(); info(f'{n} : copie après passage de l’installation neuve : {m1[:260]}')
        if n=='lot1':
            ok('l’installation neuve a écrit sa copie',m1!=m0); ok('la mémoire apprise est toujours dans la copie du disque','ESSAI' in m1,m1[:200]); a=cat(usbfiles()+'/666tv_memoire.ancienne.json').decode(errors='replace'); ok('l’ancienne copie est aussi à l’abri','ESSAI' in a,a[:200])
            g=cat(f'{D}/shared_prefs/666tv_groups.xml').decode(errors='replace'); ok('la Shield neuve a repris ce que Frank avait appris','ESSAI' in g,g[:200])
        else: ok('témoin : la 2.0.183 écrase bien la mémoire','ESSAI' not in m1,m1[:200])
        stop()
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
    info('=== 7. Reprise, même lien'); HITS.clear(); p=record('Film un','C'); b=waitfor(lambda:fsize(p+'.part')>75_000_000,120); ok('enregistrement en route',b,(index(),sh('logcat -d -s Record666')[-600:])); 
    if not b: return
    sh(f'am force-stop {P}'); time.sleep(3); s=fsize(p+'.part'); info(f'Frank tué net à {s}'); 
    if not pid(): start(3)
    waitfor(lambda:fsize(p+'.part')>s+6_000_000,60); info(f'demandes : {HITS}'); ok('reprend au dernier point sûr (32 Mo perdus au plus)',len(HITS)>1 and s-34_000_000<=HITS[1][1]<=s and HITS[1][1]>=32*1024*1024,(s,HITS))
    info('redémarrage de la Shield'); adb('reboot'); time.sleep(20); ready(); U=usb(); s=fsize(p+'.part'); info(f'après redémarrage : {s}, disque {U}, Frank ouvert seul : {bool(pid())}'); n=len(HITS)
    if not pid(): start(3)
    ok('enregistrement fini après le redémarrage',done(p,240),(index(),fsize(p+'.part'))); ok('fichier identique à l’original',fsha(p)==sha(FILMS['C'])); info(f'demandes : {HITS}'); stop()
    info('=== 9 bis. Mise à jour pendant un enregistrement de la 2.0.183'); formate(); sh(f'pm uninstall {P}'); install('reference-2.0.183'); start(12); stop(); HITS.clear(); p=record('En cours','A'); waitfor(lambda:fsize(p+'.part')>25_000_000,90); stop(); info(f'morceau de la 2.0.183 : {fsize(p+".part")}'); install('lot1'); start(5); ok('repris par la nouvelle version et fini',done(p,150),index()); ok('identique',fsha(p)==sha(FILMS['A'])); info(f'demandes : {HITS}'); stop()
    info('=== 9. Morceau d’un ancien lien'); p=record('Film trois','A'); waitfor(lambda:fsize(p+'.part')>12_000_000,60); stop(); info(f'morceau de l’ancien lien : {fsize(p+".part")}'); HITS.clear(); setindex([rec('tt77','Film trois','B','QUEUED')|{'fromZero':True}]); start(3); ok('fini',done(p)); ok('exactement le second fichier',fsha(p)==sha(FILMS['B']),fsize(p)); info(f'demandes : {HITS}'); stop()

def coupe():
    global U
    EMU.kill(); EMU.wait(); sp.run(['pkill','-9','-f','qemu-system']); time.sleep(5); adb('kill-server'); adb('start-server'); boot(); U=usb(); stop()
def etat1(): return (index() or [{}])[0]
def courant(v,cas):
    sh(f'pm uninstall {P}'); install(v); start(12); stop(); lot=v=='lot1'
    def dis(n,b,x=''): (ok if lot else (lambda n,b,x='':info(('bon : ' if b else 'MAUVAIS : ')+n)))(n,b,x)
    for n,t in cas:
        formate(); info(f'=== 8.{n} {v} : coupure '+(f'après environ {t} s' if t>0 else f'{-t} s après la fin')); HITS.clear(); p=record(f'Coupure {n}','C')
        if t>0: waitfor(lambda:fsize(p+'.part')>1_000_000,60,1); time.sleep(t)
        else: waitfor(lambda:fsize(p)>0,240,0.2); time.sleep(-t)
        info(f'courant coupé : morceau={fsize(p+".part")} fini={fsize(p)}'); coupe()
        e=etat1(); a,b=fsize(p+'.part'),fsize(p); s1=e.get('safeBytes'); info(f'au retour : morceau={a}, fini={b}, statut={e.get("status")}, confirmé={s1}')
        part=cat(p+'.part') if a>0 else b''; bad=next((i for i in range(0,len(part),4096) if part[i:i+4096]!=FILMS['C'][i:i+4096]),None); info(f'{v} : fin de morceau '+('saine' if bad is None else f'ABÎMÉE à partir de {bad} sur {len(part)}'))
        if lot and a>0 and s1 and s1>0: ok(f'{v} {n} : tout ce qui est « confirmé » est bon',part[:s1]==FILMS['C'][:s1],(bad,s1,len(part)))
        HITS.clear(); start(20); end=time.time()+260
        while time.time()<end:
            st=etat1().get('status')
            if st=='DONE': break
            if st=='FAILED': info('  marqué : '+str(etat1().get('error'))); break
            time.sleep(2)
        st=etat1().get('status'); same=fsha(p)==sha(FILMS['C'])
        dis(f'{v} {n} : « terminé » seulement si le fichier est identique',st!='DONE' or same,(etat1(),fsize(p))); dis(f'{v} {n} : mené au bout, identique',st=='DONE' and same,(etat1(),fsize(p))); info(f'demandes après la coupure : {HITS}'); stop()
def s_courant_a(): courant('lot1',((1,35),(2,45),(3,55),(4,40)))
def s_courant_b(): courant('lot1',((5,25),(6,50),(7,48),(8,30)))
def s_courant_fin(): courant('lot1',((11,-0.0),(12,-0.5),(13,-2),(14,-6)))
def s_courant_ref(): courant('reference-2.0.183',((21,45),(22,55),(23,-0.0),(24,-2)))
def disque():
    """Empreinte de tous les fichiers du disque, dossiers compris."""
    o=sh(f'find /storage/{U} -type f -exec sha256sum {{}} + 2>/dev/null',t=300); d={}
    for l in o.splitlines():
        m=re.match(r'([0-9a-f]{64})  (.*)$',l)
        if m: d[m.group(2).replace(f'/storage/{U}/','')]=m.group(1)
    return d
def s_maj():
    global U
    info('=== 12. Mise à jour 2.0.185 -> lot 3 avec des films et des sauvegardes existants'); formate(); sh(f'pm uninstall {P}'); sh('rm -f /sdcard/Download/666tv*'); install('reference-2.0.183'); start(15); accueil(); stop(); mark()
    F=usbfiles(); R=random.Random(9); K=f'Android/data/{P}/files/666TVF/'; RATE[0]=12_000_000
    def depose(data,dest):
        """Écrit directement sur le disque (adb), et le dit si ça rate."""
        open('/tmp/p','wb').write(data if isinstance(data,bytes) else data.encode()); sh(f'mkdir -p "{os.path.dirname(dest)}"'); o=adb('push','/tmp/p',dest)
        if fsha(dest)!=sha(open('/tmp/p','rb').read()): info(f'dépôt raté {dest} : {o[-200:]}'); return False
        return True
    noms=('Jamais vu (2020).mkv','Garde.mkv','Vu il y a 2 h.mkv','Élite S01E05.mkv','Autre format.mp4','Pas dans la liste (1999).mkv')
    for i,n in enumerate(noms): FILMS[f'm{i}']=R.randbytes((4+i)*1_000_000+R.randint(1,9999))
    def r(i,n,film='A',**k): x=rec(i,n.rsplit('.',1)[0],film,k.pop('status','DONE')); x['path']=f'{F}/{n}'; x.update(k); return x
    setindex([r(f'tt{10+i}',n,f'm{i}',status='QUEUED') for i,n in enumerate(noms)]); start(5); ok('6 films enregistrés par la vraie 2.0.185',waitfor(lambda:all(x['status']=='DONE' for x in (index() or [{'status':''}])),240),index()); stop()
    RATE[0]=2_000_000; setindex([r('tt16','Rate.mkv','C',status='QUEUED')]); start(5); waitfor(lambda:fsize(f'{F}/Rate.mkv.part')>9_000_000,60); stop(); RATE[0]=12_000_000
    ok('films identiques à l’original avant la mise à jour',all(fsha(f'{F}/{n}')==sha(FILMS[f'm{i}']) for i,n in enumerate(noms)))
    depose(R.randbytes(900_000),f'/storage/{U}/Mes photos/vacances.jpg'); depose(R.randbytes(2_000_000),f'/storage/{U}/Film perso.mkv')
    t=now(); setindex([r('tt10',noms[0]),r('tt11',noms[1],keep=True),r('tt12',noms[2],watchedAt=t-2*3600000),r('tt13_s1e5',noms[3],season=1,episode=5,contentType='series'),r('tt14',noms[4],total=123456789),r('tt16','Rate.mkv',status='FAILED',error='Lien expiré')])
    setlong({'last_backup':now()-30*3600000}); start(40); stop(); places('sauvegardes faites par la 2.0.185')
    S=f'{F}/Sauvegardes'; n183='_frank666'.encode(); z=cat(f'{S}/{SAV()[0]}'); ok('vraie sauvegarde de la 2.0.184 sur le disque (datée, avec sa fiche)',b'essai_7' in z and n183 in z and '-2027' in SAV()[0],SAV()); dl0=DL(); dlsha=fsha('/sdcard/Download/'+dl0[0]) if dl0 else ''
    a=disque(); info(f'{len(a)} fichiers sur le disque'); [info('  '+k) for k in sorted(a)]; ok('tous les fichiers d’essai sont là',len([k for k in a if k.endswith(('.mkv','.mp4','.part','.jpg','.txt'))])==9,sorted(a)); L=lambda:sorted((x['id'],x['contentName'],x['status'],x['keep'],x.get('watchedAt',0)) for x in (index() or [])); n0=L(); ok('départ : 7 fiches, l’oublié déjà retrouvé par la 2.0.184',len(n0)==7,n0)
    suivi=('666tv_memoire','enregistrements666')
    def compare(quand):
        b=disque(); perdu=[k for k in a if k not in b]; change=[k for k in a if k in b and a[k]!=b[k] and not any(x in k for x in suivi)]; neuf=[k for k in b if k not in a]
        ok(f'{quand} : aucun fichier disparu',not perdu,perdu); ok(f'{quand} : aucun film, aucune sauvegarde ni aucun autre fichier modifié',not change,change); info(f'{quand} : ajoutés : {neuf}')
    ok('mise à jour installée par-dessus',install('lot1')); compare('juste après l’installation')
    start(90); accueil(); ok('pas de fenêtre de restauration',not dialog()); ok('réglages toujours là',marked()); compare('première ouverture'); l=index() or []; info(str([(x['contentName'],x['status'],x['keep']) for x in l])); ok('les 7 fiches identiques après la mise à jour (titre, état, « Garder », « Vu »)',L()==n0,(n0,L())); info('à vérifier : '+str([(x['contentName'],x['doubt']) for x in l if x.get('doubt')]))
    ok('aucun film passé en « incomplet »',sum(x['status']=='DONE' for x in l)==6,l); stop()
    older(30); start(60); places('sauvegarde du jour, nouvelle version'); ok('3 copies vérifiées',sum(v.startswith('OK|') for v in etat().values())==3,etat()); compare('après la sauvegarde du jour'); ok('l’ancienne copie de Téléchargements est intacte',dl0 and dl0[0] in DL() and fsha('/sdcard/Download/'+dl0[0])==dlsha,DL()); stop()
    adb('reboot'); time.sleep(20); ready(); U=usb(); start(20); accueil(); info('Frank reste ouvert 12 min'); time.sleep(720); ok('Frank toujours ouvert',pid()); compare('après redémarrage et 12 min'); ok('liste inchangée',L()==n0,(n0,L())); stop()
    for j in range(8): older(25); start(40); stop()
    places('8 jours plus tard'); b=disque(); ok('8 sauvegardes plus tard : tous les films et fichiers identiques',all(b.get(k)==v for k,v in a.items() if 'Sauvegardes' not in k and not any(x in k for x in suivi))); info('7 versions au plus : '+str(len([x for x in SAV() if 'generic' in x])))
    info('=== 13. Restaurer après réinitialisation, avec la nouvelle version'); H=lambda:{k:v for k,v in disque().items() if 'Sauvegardes' in k}; usine(); h0=H(); ok('7 sauvegardes sur le disque',len(h0)==7,h0); ok('réglages bien vides avant',not marked()); start(5); ok('la dernière sauvegarde est proposée',waitdialog())
    for k in ('DPAD_RIGHT','DPAD_LEFT','DPAD_UP'):
        if any(x.lower()=='restaurer' and f=='true' for x,f in texts()): break
        key(k)
    key('DPAD_CENTER',25); ok('les réglages reviennent',marked()); h=H(); parti=[k for k in h0 if k not in h]; neuf=[k for k in h if k not in h0]; info(f'après la restauration : partis {parti} · nouveaux {neuf}'); ok('sauvegardes après la restauration : aucune modifiée ; la plus ancienne ne part que si une nouvelle est écrite',all(h[k]==v for k,v in h0.items() if k in h) and (parti==[] or (parti==[sorted(h0)[0]] and len(neuf)==1 and len(h)==7)),(parti,neuf)); b=disque(); ok('aucun film touché par la restauration',all(b.get(k)==v for k,v in a.items() if 'Sauvegardes' not in k and not any(x in k for x in suivi))); stop()

def s_retour():
    """Après la restauration : quels fichiers de sauvegarde bougent, et quand ? Version publiée puis version d'essai."""
    global U
    for app in ('reference-2.0.183','lot1'):
        info(f'=== 17. Restauration, {app}'); formate(); sh(f'pm uninstall {P}'); sh('rm -f /sdcard/Download/666tv*'); install(app); start(15); accueil(); stop(); mark()
        for j in range(8): older(25); start(40); stop()
        H=lambda:{k.split('/')[-1]:v for k,v in disque().items() if 'Sauvegardes' in k}
        usine(); h0=H(); info(f'avant : {sorted(h0)}'); ok(f'{app} : 7 sauvegardes',len(h0)==7); start(5); ok(f'{app} : proposée',waitdialog())
        for k in ('DPAD_RIGHT','DPAD_LEFT','DPAD_UP'):
            if any(x.lower()=='restaurer' and f=='true' for x,f in texts()): break
            key(k)
        key('DPAD_CENTER',6)
        for t in range(12):
            h=H(); info(f'+{6+t*10} s : {len(h)} fichiers · disparus {[k for k in h0 if k not in h]} · modifiés {[k for k in h0 if k in h and h[k]!=h0[k]]} · nouveaux {[k for k in h if k not in h0]}'); time.sleep(8)
        h=H(); gone=[k for k in h0 if k not in h]; new=[k for k in h if k not in h0]
        ok(f'{app} : aucune sauvegarde modifiée',all(h[k]==h0[k] for k in h0 if k in h)); ok(f'{app} : seule la plus ancienne part, et seulement si une nouvelle est là',gone==[] or (gone==[sorted(h0)[0]] and len(new)==1 and len(h)==7),(gone,new))
        ok(f'{app} : 3 copies vérifiées',sum(v.startswith('OK|') for v in etat().values())==3,etat()); stop()

def s_compat():
    global U
    def choisir():
        for k in ('DPAD_RIGHT','DPAD_LEFT','DPAD_UP'):
            if any(x.lower()=='restaurer' and f=='true' for x,f in texts()): break
            key(k)
        p0=pid(); key('DPAD_CENTER',25); ok('Frank a redémarré',pid()!=p0)
    info('=== 14. En bas : seule une sauvegarde de la 2.0.183 existe, sur le disque'); formate(); sh(f'pm uninstall {P}'); sh('rm -f /sdcard/Download/666tv*'); install('reference-2.0.183'); start(15); accueil(); stop(); mark(); setlong({'last_backup':now()-30*3600000}); start(40); stop()
    S=f'{usbfiles()}/Sauvegardes/frank-generic_x86.zip'; z=cat(S); h=fsha(S); ok('sauvegarde de la 2.0.183, ancien format',b'essai_7' in z and b'_frank666' not in z); install('lot1'); usine(); sh('rm -f /sdcard/Download/666tv*'); places('avant'); ok('une seule sauvegarde, l’ancienne',SAV()==['frank-generic_x86.zip'] and not DL()); ok('réglages vides avant',not marked())
    start(5); ok('reconnue et proposée',waitdialog()); choisir(); ok('réglages de la 2.0.183 remis',marked()); ok('le fichier de sauvegarde est intact',fsha(S)==h); ok('Frank rouvert sans fenêtre',pid() and not dialog()); stop()
    info('=== 15. En haut : pas de disque, sauvegarde de la 2.0.183 dans Téléchargements et dans l’appli'); sh(f'pm uninstall {P}'); sh('rm -f /sdcard/Download/666tv*'); debranche(); install('reference-2.0.183'); start(15); accueil(); stop(); mark(); setlong({'last_backup':now()-30*3600000}); start(40); stop(); d=DL(); info(f'Téléchargements={d}'); ok('sauvegarde de la 2.0.183 sans disque',d==['666tv-sauvegarde.zip']); h=fsha('/sdcard/Download/666tv-sauvegarde.zip'); ok('mise à jour installée',install('lot1')); start(40); ok('réglages là, aucune fenêtre',marked() and not dialog()); stop(); ok('ancienne sauvegarde intacte après la mise à jour',fsha('/sdcard/Download/666tv-sauvegarde.zip')==h)
    # réglages perdus : on efface la marque et on dit à Frank que l’installation est neuve, pour qu’il propose la restauration
    sh(ra(f'rm -f {D}/shared_prefs/essai_*.xml')); x=cat(f'{D}/shared_prefs/666tv_outils.xml').decode(); x=re.sub(r'\s*<string name="bk_line">[^<]*</string>','',x); x=x.replace('</map>','    <string name="bk_line">neuve001</string>\n</map>'); push(x,f'{D}/shared_prefs/666tv_outils.xml'); setlong({'bk_born':now()}); ok('réglages vides avant',not marked())
    start(5); ok('reconnue et proposée sans disque',waitdialog(140),texts()[:8]); choisir(); ok('réglages de la 2.0.183 remis, sans disque',marked()); ok('ancienne sauvegarde toujours intacte',fsha('/sdcard/Download/666tv-sauvegarde.zip')==h); stop()

def s_douteux():
    info('=== 16. Lot 2 : fichiers louches, après mise à jour depuis la version publiée'); formate(); sh(f'pm uninstall {P}'); install('reference-2.0.183'); start(15); accueil(); stop(); F=usbfiles(); RATE[0]=40_000_000; GO=4*1024**3
    import struct
    bx=lambda t,n: struct.pack('>I',n)+t+bytes(n-8)
    FILMS['clip']=bx(b'ftyp',32)+bx(b'moov',2000)+bx(b'mdat',3_000_000); FILMS['rar']=b'Rar!\x1a\x07\x01\x00'+random.Random(5).randbytes(4_000_000); FILMS['vrai']=random.Random(6).randbytes(170_000_000)
    setindex([rec('tt21','Vieux clip','clip','QUEUED'),rec('tt22','Vrai film','vrai','QUEUED')]); start(5); ok('enregistrés par la version publiée (le clip passe « terminé »)',waitfor(lambda:all(x['status']=='DONE' for x in (index() or [{'status':''}])),200),index()); stop(); a=disque()
    install('lot1'); start(40); D=lambda:{x['contentName']:(x['status'],x.get('doubt')) for x in (index() or [])}; waitfor(lambda:(D().get('Vieux clip') or (0,0))[1],60); info(str(D())); ok('mise à jour : l’ancien clip est signalé, le vrai film non',D().get('Vieux clip')==('DONE','tout petit fichier (2 Mo)') and D().get('Vrai film')==('DONE',None),D()); b=disque(); ok('aucun fichier touché',all(b.get(k)==v for k,v in a.items() if 'mkv' in k),[k for k in a if b.get(k)!=a[k]]); stop()
    l=index(); setindex(l+[rec('tt23','Nouveau clip','clip','QUEUED')|{'announced':GO,'safeBytes':0},rec('tt24','Archive','rar','QUEUED')|{'announced':4_000_008,'safeBytes':0}]); start(5); waitfor(lambda:(D().get('Nouveau clip') or (0,0))[0]=='DONE' and (D().get('Archive') or (0,0))[0]=='FAILED',240); info(str(D())); ok('nouveau clip : gardé, à vérifier',D().get('Nouveau clip')==('DONE','2 Mo au lieu de 4,0 Go') and fsha(F+'/Nouveau clip.mkv')==sha(FILMS['clip']),D()); ok('archive : jamais « terminé »',D().get('Archive')[0]!='DONE',D())
    l=index(); [x.update(watchedAt=1) for x in l if 'clip' in x['contentName']]; stop(); setindex(l); start(30); accueil(); time.sleep(330); ok('louches regardés depuis longtemps : toujours pas effacés',all(x in D() for x in ('Vieux clip','Nouveau clip')) and fsize(F+'/Vieux clip.mkv')>0 and fsize(F+'/Nouveau clip.mkv')>0,D()); stop()
    sh(f'am start -n {P}/.MainActivity -a android.intent.action.VIEW -d android-app://androidx.navigation/records_666'); time.sleep(30); shot('16-enregistrements'); t=[x for x,_ in texts()]; info(str(t)[:900]); info('écran : '+('« à vérifier » affiché' if any('à vérifier' in x for x in t) else 'page non atteinte par ce chemin')); stop()

def reglages():
    """Tous les réglages de Frank : chaque clé des fichiers shared_prefs, et chaque nom de réglage des fichiers datastore."""
    d={}
    for f in ls(f'{D}/shared_prefs'):
        if not f.endswith('.xml'): continue
        try:
            for e in ET.fromstring(cat(f'{D}/shared_prefs/{f}')): d[f'{f}:{e.get("name")}']=e.get('value') if e.get('value') is not None else ''.join(e.itertext())
        except Exception as x: d[f'{f}:ILLISIBLE']=str(x)
    for f in ls(f'{D}/files/datastore'):
        b=cat(f'{D}/files/datastore/{f}')
        for m in re.findall(rb'[a-z][a-z0-9_]{4,60}',b): d[f'{f}:{m.decode()}']='présent'
    return d
def s_recul():
    """Lot 4 : v185 -> v186 -> ancien code sous un numéro supérieur -> de nouveau la 2.0.186."""
    global U
    import struct
    vieux=sys.argv[2]; bx=lambda t,n: struct.pack('>I',n)+t+bytes(n-8)
    def maj(a): r=adb('install','-r',f'{a}.apk',t=300); info(f'installation {a} : {r.splitlines()[-1][:200] if r else "?"}'); return 'Success' in r
    def ver(): return ' '.join(re.findall(r'version(?:Name|Code)=\S+',sh(f'dumpsys package {P}'))[:2])
    info(f'=== 20. Retour arrière vers {vieux}'); formate(); sh(f'pm uninstall {P}'); sh('rm -f /sdcard/Download/666tv*'); maj('v185'); start(15); accueil(); stop(); mark(); F=usbfiles(); R=random.Random(20); RATE[0]=15_000_000
    noms=('Jamais vu.mkv','Garde.mkv','Vu il y a 2 h.mkv','Élite S01E05.mkv')
    for i,n in enumerate(noms): FILMS[f'm{i}']=R.randbytes((6+i)*1_000_000+R.randint(1,9999))
    FILMS['clip']=bx(b'ftyp',32)+bx(b'moov',2000)+bx(b'mdat',3_000_000)
    def r(i,n,film,**k): x=rec(i,n.rsplit('.',1)[0],film,k.pop('status','QUEUED')); x.update(k); return x
    setindex([r(f'tt{10+i}',n,f'm{i}') for i,n in enumerate(noms)]); start(5); ok('4 films enregistrés par la 2.0.185',waitfor(lambda:all(x['status']=='DONE' for x in (index() or [{'status':''}])),240),index()); stop()
    setlong({'last_backup':now()-30*3600000}); start(40); stop()
    ok('passage à la 2.0.186',maj('v186')); info(ver()); start(40); accueil(); stop()
    l=index(); setindex(l+[r('tt20','Clip louche.mkv','clip',announced=4*1024**3,safeBytes=0)]); start(5); ok('fichier louche enregistré et signalé par la 2.0.186',waitfor(lambda:any(x.get('doubt') for x in (index() or [])),120),index()); stop()
    RATE[0]=2_000_000; setindex(index()+[r('tt21','Coupé.mkv','B')]); start(5); ok('un enregistrement coupé en route',waitfor(lambda:fsize(f'{F}/Coupé.mkv.part')>12_000_000,60)); stop(); part=fsize(f'{F}/Coupé.mkv.part'); RATE[0]=15_000_000
    t=now(); l=index()
    for x in l:
        if x['id']=='tt11': x['keep']=True
        if x['id']=='tt12': x['watchedAt']=t-2*3600000
        if x['id']=='tt20': x['watchedAt']=t-60*3600000      # louche et regardé il y a 2 jours et demi
        if x['id']=='tt21': x['status']='PAUSED' if False else x['status']
    setindex(l)
    push('<map><set name="seen">'+''.join(f'<string>serie{i}|1|{i%20}</string>' for i in range(1500))+'</set></map>',f'{D}/shared_prefs/essai_vus.xml')
    for j in range(3): older(25); RATE[0]=1000; start(40); stop()
    places('état sous la 2.0.186'); L=lambda:{x['id']:(x['contentName'],x['status'],x['keep'],x.get('watchedAt',0)) for x in (index() or [])}
    a=disque(); g=reglages(); n0=L(); info(f'{len(a)} fichiers, {len(g)} réglages, {len(n0)} fiches : {n0}')
    films=lambda d:{k:v for k,v in d.items() if k.endswith(('.mkv',)) and 'Clip' not in k}; sauv=lambda d:{k:v for k,v in d.items() if 'Sauvegardes' in k}
    if vieux=='recul185':
        ok('témoin : Android refuse l’ancienne version avec son ancien numéro',not maj('v185')); info(ver()); ok('et rien n’a bougé',disque()==a and marked())
    ok('ancien code installé par-dessus, sous un numéro supérieur',maj(vieux)); info(ver())
    b=disque(); ok('juste après l’installation : disque identique',b==a,[k for k in a if b.get(k)!=a[k]]); ok('juste après l’installation : réglages identiques',reglages()==g)
    def compare(q):
        b=disque(); ok(f'{q} : films intacts',all(b.get(k)==v for k,v in films(a).items()),[k for k,v in films(a).items() if b.get(k)!=v]); sa,sb=sauv(a),sauv(b); ok(f'{q} : sauvegardes intactes',all(sb.get(k)==v for k,v in sa.items()),[k for k in sa if sb.get(k)!=sa[k]])
        h=reglages(); perdu=sorted(k for k in g if k not in h); change=sorted(k for k in g if k in h and h[k]!=g[k]); ok(f'{q} : réglages d’essai présents',marked()); info(f'{q} : réglages disparus {perdu[:25]} ({len(perdu)}) · changés {change[:25]} ({len(change)})'); m=L(); ok(f'{q} : toutes les fiches des vrais films',all(m.get(i)==n0[i] for i in ('tt10','tt11','tt12','tt13')),m); info(f'{q} : louche = {m.get("tt20")} · fichier {"présent" if fsize(F+"/Clip louche.mkv")>0 else "ABSENT"} · signalé {[x.get("doubt") for x in (index() or []) if x["id"]=="tt20"]}')
    start(90); ok('Frank s’ouvre, sans fenêtre de restauration',pid() and not dialog(),texts()[:6]); accueil(); compare('ancien code, 1re ouverture')
    time.sleep(330); ok('Frank toujours ouvert après 7 min',pid()); compare('ancien code, 7 min'); stop(); RATE[0]=15_000_000
    HITS.clear(); start(5); fini=waitfor(lambda:(L().get('tt21') or (0,0))[1]=='DONE',150); ok('l’enregistrement coupé se termine avec l’ancien code, sans repartir de zéro',fini and fsha(f'{F}/Coupé.mkv')==sha(FILMS['B']) and min([h[1] for h in HITS if '/B' in h[0]] or [0])>0,(L().get('tt21'),[h for h in HITS if '/B' in h[0]][:5],part)); stop()
    setindex(index()+[r('tt22','Nouveau.mkv','m0')]); start(5); ok('un nouveau film s’enregistre avec l’ancien code',waitfor(lambda:(L().get('tt22') or (0,0))[1]=='DONE',120) and fsha(f'{F}/Nouveau.mkv')==sha(FILMS['m0']),L()); stop()
    s0=len(SAV()); older(30); start(60); ok('sauvegarde du jour faite par l’ancien code, 3 copies vérifiées',sum(v.startswith('OK|') for v in etat().values())==3 and len(SAV())>=s0,(etat(),SAV())); compare('ancien code, après sa sauvegarde'); stop()
    adb('reboot'); time.sleep(20); ready(); U=usb(); start(40); accueil(); compare('ancien code, après redémarrage'); stop()
    shutil_s=sorted(SAV()); info(f'sauvegardes : {shutil_s}')
    ok('retour à la 2.0.186 sous un numéro encore supérieur',maj('avant186')); info(ver()); start(60); accueil(); compare('de nouveau la 2.0.186'); stop()
    ok('remise de l’ancien code, encore au-dessus',maj(vieux+'b')); stop(); usine(); ok('réglages vides',not marked()); start(5); ok('l’ancien code propose la sauvegarde',waitdialog())
    for k in ('DPAD_RIGHT','DPAD_LEFT','DPAD_UP'):
        if any(x.lower()=='restaurer' and f=='true' for x,f in texts()): break
        key(k)
    key('DPAD_CENTER',25); ok('une sauvegarde de la 2.0.186 se restaure avec l’ancien code',marked()); b=disque(); ok('films intacts après cette restauration',all(b.get(k)==v for k,v in films(a).items())); stop()

def s_recul5():
    """N° 13 : 2.0.186 -> future version (lot 5) -> ancien code sous un numéro supérieur -> future version. Frank est l'écran d'accueil."""
    global U
    import struct
    vieux=sys.argv[2]; bx=lambda t,n: struct.pack('>I',n)+t+bytes(n-8)
    def maj(a): r=adb('install','-r',f'{a}.apk',t=300); info(f'installation {a} : {r.splitlines()[-1][:200] if r else "?"}'); return 'Success' in r
    def ver(): return ' '.join(re.findall(r'version(?:Name|Code)=\S+',sh(f'dumpsys package {P}'))[:2])
    MAISON=lambda:sh('cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME').splitlines()[-1]
    DEVANT=lambda:sh('dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"')
    def maison(q): m=MAISON(); ok(f'{q} : Frank est toujours l’écran d’accueil',m.startswith(P+'/'),m)
    def bouton(q):
        sh('am start -a android.settings.SETTINGS'); time.sleep(5); avant=DEVANT(); key('HOME',8); d=DEVANT(); ok(f'{q} : le bouton Accueil ouvre Frank',P+'/' in d,(avant,d))
    info(f'=== 21. Retour arrière depuis la future version vers {vieux}'); formate(); sh(f'pm uninstall {P}'); sh('rm -f /sdcard/Download/666tv*'); info('accueil d’origine : '+MAISON()); maj('v186'); start(15); accueil()
    info('accueil choisi : '+sh(f'cmd package set-home-activity {P}/.MainActivity')); time.sleep(3); maison('2.0.186'); stop(); mark(); F=usbfiles(); R=random.Random(21); RATE[0]=15_000_000
    noms=('Jamais vu.mkv','Garde.mkv','Vu il y a 2 h.mkv','Élite S01E05.mkv')
    for i,n in enumerate(noms): FILMS[f'm{i}']=R.randbytes((6+i)*1_000_000+R.randint(1,9999))
    FILMS['clip']=bx(b'ftyp',32)+bx(b'moov',2000)+bx(b'mdat',3_000_000); FILMS['vieux']=R.randbytes(5_000_000)
    def r(i,n,film,**k): x=rec(i,n.rsplit('.',1)[0],film,k.pop('status','QUEUED')); x.update(k); return x
    setindex([r(f'tt{10+i}',n,f'm{i}') for i,n in enumerate(noms)]+[r('tt20','Clip louche.mkv','clip',announced=4*1024**3,safeBytes=0),r('tt30','Ancien.mkv','vieux')]); start(5); ok('6 fichiers enregistrés par la 2.0.186',waitfor(lambda:all(x['status']=='DONE' for x in (index() or [{'status':''}])),240),index()); stop()
    setlong({'last_backup':now()-30*3600000}); start(40); stop()
    ok('passage à la future version',maj('v5')); info(ver()); maison('future version'); start(40); accueil(); bouton('future version'); stop()
    RATE[0]=2_000_000; setindex((index() or [])+[r('tt21','Coupé.mkv','B')]); start(5); ok('un enregistrement coupé en route',waitfor(lambda:fsize(f'{F}/Coupé.mkv.part')>12_000_000,60)); stop(); part=fsize(f'{F}/Coupé.mkv.part')
    t=now(); l=index()
    for x in l:
        if x['id']=='tt10': x['origin']='Jamais.vu.2026.TRUEFRENCH.1080p.mkv · Lumio666'
        if x['id']=='tt11': x['keep']=True
        if x['id']=='tt12': x['watchedAt']=t-2*3600000
        if x['id']=='tt13': x['nameDoubt']='le fichier s’appelle « autre nom »'; x['doubt']='le fichier s’appelle « autre nom »'; x['checked']=True; x['watchedAt']=t-60*3600000
        if x['id']=='tt20': x['watchedAt']=t-60*3600000
        # l'ancien fichier incomplet mis de côté par un nouvel essai automatique
        if x['id']=='tt30': x.update(id='tt30_averifier_1',status='FAILED',error='Fichier incomplet',auto=True,watchedAt=t-60*3600000)
    l.append(r('tt31','Film en échec.mkv','m0',status='FAILED',error='Lien expiré',auto=True,addedAt=t-3600000)); setindex(l)
    suivi=json.dumps([dict(id='tt31',name='Film en échec',first=t,next=t+36*3600000,tries=3,pannes=0,launched=False,ended='',bad=['x.mkv · Lumio666'],log=[dict(at=t,w='essai 3/28 : aucun lien trouvé')])],ensure_ascii=False)
    import xml.sax.saxutils as su
    x=cat(f'{D}/shared_prefs/666tv_auto_rec.xml').decode(errors='replace') or "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>"; x=x.replace('<map />','<map>\n</map>'); x=re.sub(r'\s*<string name="films_retry">.*?</string>','',x,flags=re.S); push(x.replace('</map>','    <string name="films_retry">'+su.escape(suivi,{'"':'&quot;'})+'</string>\n</map>'),f'{D}/shared_prefs/666tv_auto_rec.xml')
    SUIVI=lambda:prefs('666tv_auto_rec').get('films_retry','')
    for j in range(3): older(25); RATE[0]=1000; start(40); stop()
    places('état sous la future version'); L=lambda:{x['id']:(x['contentName'],x['status'],x['keep'],x.get('watchedAt',0)) for x in (index() or [])}
    a=disque(); g=reglages(); n0=L(); s0=SUIVI(); info(f'{len(a)} fichiers, {len(g)} réglages, {len(n0)} fiches : {n0}'); ok('suivi des nouveaux essais bien posé','essai 3/28' in s0,s0[:200])
    films=lambda d:{k:v for k,v in d.items() if k.endswith('.mkv')}; sauv=lambda d:{k:v for k,v in d.items() if 'Sauvegardes' in k}
    def compare(q):
        b=disque(); fa=films(a); sa,sb=sauv(a),sauv(b); ok(f'{q} : tous les films intacts, louches et ancien fichier incomplet compris ({len(fa)})',all(b.get(k)==v for k,v in fa.items()),[k for k,v in fa.items() if b.get(k)!=v]); ok(f'{q} : sauvegardes intactes ({len(sa)})',all(sb.get(k)==v for k,v in sa.items()),[k for k in sa if sb.get(k)!=sa[k]])
        h=reglages(); perdu=sorted(k for k in g if k not in h); change=sorted(k for k in g if k in h and h[k]!=g[k]); ok(f'{q} : réglages d’essai présents',marked()); info(f'{q} : réglages disparus {perdu[:25]} ({len(perdu)}) · changés {change[:25]} ({len(change)})'); m=L(); man=[i for i in n0 if i not in m]; ok(f'{q} : aucune fiche perdue',not man,(man,m)); ok(f'{q} : titres, « Garder » et « Vu » inchangés',all((m[i][0],m[i][2],m[i][3])==(n0[i][0],n0[i][2],n0[i][3]) for i in n0 if i in m),m); info(f'{q} : états changés {[(i,n0[i][1],m[i][1]) for i in n0 if i in m and m[i][1]!=n0[i][1]]} · à vérifier {[(x["id"],x["doubt"]) for x in (index() or []) if x.get("doubt")]} · suivi des essais {"gardé" if SUIVI()==s0 else "changé"}'); maison(q)
    ok('ancien code installé par-dessus, sous un numéro supérieur',maj(vieux)); info(ver()); b=disque(); ok('juste après l’installation : disque identique',b==a,[k for k in a if b.get(k)!=a[k]]); ok('juste après l’installation : réglages identiques',reglages()==g); maison('juste après l’installation')
    start(90); ok('Frank s’ouvre, sans fenêtre de restauration',pid() and not dialog(),texts()[:6]); accueil(); compare('ancien code, 1re ouverture'); bouton('ancien code')
    time.sleep(330); ok('Frank toujours ouvert après 7 min',pid()); compare('ancien code, 7 min'); stop(); RATE[0]=15_000_000
    HITS.clear(); start(5); fini=waitfor(lambda:(L().get('tt21') or (0,0))[1]=='DONE',150); ok('l’enregistrement coupé se termine avec l’ancien code, sans repartir de zéro',fini and fsha(f'{F}/Coupé.mkv')==sha(FILMS['B']) and min([h[1] for h in HITS if '/B' in h[0]] or [0])>0,(L().get('tt21'),[h for h in HITS if '/B' in h[0]][:5],part)); stop()
    adb('reboot'); time.sleep(20); ready(); U=usb(); time.sleep(45); info('devant après le redémarrage, sans rien toucher : '+DEVANT()); ok('après redémarrage, Frank s’ouvre tout seul',P+'/' in DEVANT(),DEVANT()); start(30); accueil(); compare('ancien code, après redémarrage'); stop()
    info('— une installation pendant un enregistrement'); FILMS['D']=R.randbytes(60_000_000); RATE[0]=1_500_000; setindex((index() or [])+[r('tt22','En cours.mkv','D')]); start(5); ok('enregistrement en cours',waitfor(lambda:fsize(f'{F}/En cours.mkv.part')>10_000_000,60)); ok('future version installée en plein enregistrement',maj('v5b')); info(ver()); RATE[0]=15_000_000; maison('installation en plein enregistrement'); time.sleep(20); info('devant, sans rien toucher : '+DEVANT()); start(10); ok('l’enregistrement interrompu par l’installation se termine, fichier exact',waitfor(lambda:(L().get('tt22') or (0,0))[1]=='DONE',150) and fsha(f'{F}/En cours.mkv')==sha(FILMS['D']),L().get('tt22')); accueil(); compare('de nouveau la future version'); stop()
    ok('remise de l’ancien code, encore au-dessus',maj(vieux+'b')); stop(); usine(); maison('réglages effacés'); ok('réglages vides',not marked()); start(5); ok('l’ancien code propose la sauvegarde',waitdialog())
    for k in ('DPAD_RIGHT','DPAD_LEFT','DPAD_UP'):
        if any(x.lower()=='restaurer' and f=='true' for x,f in texts()): break
        key(k)
    key('DPAD_CENTER',25); ok('une sauvegarde de la future version se restaure avec l’ancien code',marked()); b=disque(); ok('films intacts après cette restauration',all(b.get(k)==v for k,v in films(a).items())); maison('après restauration'); stop()

def s_maison():
    """N° 13 : Frank écran d'accueil. « seul » : l'accueil Google est désactivé. « retour » : il reste, et le service de Frank ramène Frank."""
    mode=sys.argv[2]; G='com.google.android.tvlauncher'; SV=f'{P}/{P}.core.wake.Return666Service'
    def maj(a): r=adb('install','-r',f'{a}.apk',t=300); info(f'installation {a} : {r.splitlines()[-1][:200] if r else "?"}'); return 'Success' in r
    MAISON=lambda:sh('cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME').splitlines()[-1]
    def devant(): return (re.findall(r'(?:mResumedActivity|topResumedActivity)\S*\s+ActivityRecord\{\S+ \S+ (\S+)',sh('dumpsys activity activities')) or ['?'])[0]
    FR=lambda:devant().startswith(P+'/')
    SERVICE=lambda:SV in sh('settings get secure enabled_accessibility_services') or f'{P}/.core.wake.Return666Service' in sh('settings get secure enabled_accessibility_services')
    def controle(q,pause=75):
        t0=time.time(); r=waitfor(FR,pause,2); ok(f'{q} : Frank revient devant tout seul',r,devant()); info(f'{q} : en {time.time()-t0:.0f} s')
        if mode=='seul': ok(f'{q} : Frank est l’écran d’accueil d’Android',MAISON().startswith(P+'/'),MAISON())
        else: ok(f'{q} : le service « toujours revenir » est resté activé',SERVICE())
        time.sleep(12); sh('am start -a android.settings.SETTINGS'); time.sleep(5); a=devant(); sh('input keyevent HOME'); r=waitfor(FR,25,1); ok(f'{q} : réglages Android accessibles, et le bouton Accueil ramène à Frank',r and 'settings' in a,(a,devant()))
    info(f'=== 22. Frank écran d’accueil, mode « {mode} »'); sh(f'pm uninstall {P}'); maj('v186'); start(20); accueil()
    if mode=='seul': info(sh(f'pm disable-user --user 0 {G}'))
    else: sh(f'settings put secure enabled_accessibility_services {SV}; settings put secure accessibility_enabled 1')
    time.sleep(8); mark(); start(15); controle('2.0.186')
    for a,q in (('v5','mise à jour vers la future version'),('VIEUX','retour arrière'),('v5b','de nouveau la future version')):
        v=sys.argv[3] if a=='VIEUX' else a; start(10); ok(f'{q} : installée par-dessus Frank ouvert',maj(v)); info('juste après : '+devant()); controle(q); ok(f'{q} : réglages toujours là',marked())
    sh(f'logcat -b crash -c'); sh(f'am crash {P}'); info('plantage forcé'); controle('plantage forcé')
    sh(f'logcat -b crash -c'); adb('reboot'); time.sleep(20); ready(); controle('redémarrage',120); shot('maison-'+mode)
    r=adb('install','-r',f'v186.apk',t=300); ok('Android refuse un numéro plus petit : '+(re.findall(r'INSTALL_\w+',r) or ['?'])[0],'Success' not in r); controle('installation refusée')

def s_repete():
    """Répétition du protocole réel : un seul disque, toujours branché, avec des films pas encore vus ; on n'interrompt que des enregistrements d'essai."""
    global U
    vieux=sys.argv[2]; G='com.google.android.tvlauncher'
    def maj(a): r=adb('install','-r',f'{a}.apk',t=300); info(f'installation {a} : {r.splitlines()[-1][:200] if r else "?"}'); return 'Success' in r
    def pose(f):
        # Frank est l'accueil : Android le rouvre aussitôt fermé. L'accueil Google revient juste le temps de poser les fiches.
        sh(f'pm enable {G}'); time.sleep(3); stop(); time.sleep(3); setindex(f()); sh(f'pm disable-user --user 0 {G}'); start(5)
    info('=== 23. Répétition : mises à jour et interruptions avec les films présents'); formate(); sh(f'pm uninstall {P}'); sh('rm -f /sdcard/Download/666tv*'); maj('v186'); start(15); accueil(); stop(); mark(); F=usbfiles(); R=random.Random(23); RATE[0]=15_000_000
    noms=('Pas vu 1.mkv','Pas vu 2.mkv','Pas vu 3.mkv','Vu il y a 2 h.mkv','Louche.mkv','Incomplet.mkv')
    for i,n in enumerate(noms): FILMS[f'p{i}']=R.randbytes((5+i)*1_000_000+R.randint(1,9999))
    pose(lambda:[rec(f'tt{40+i}',n.rsplit('.',1)[0],f'p{i}','QUEUED') for i,n in enumerate(noms)]); ok('6 fichiers déjà sur le disque',waitfor(lambda:all(x['status']=='DONE' for x in (index() or [{'status':''}])),240),index())
    l=index()
    for x in l:
        x.pop('doubt',None); x['checked']=True
        if x['id']=='tt43': x['watchedAt']=now()-2*3600000
        if x['id']=='tt44': x['doubt']='0 Mo au lieu de 8,7 Go'
        if x['id']=='tt45': x.update(status='FAILED',error='Fichier incomplet',auto=True)
    pose(lambda:l); time.sleep(10); sh(f'pm enable {G}'); time.sleep(3); stop(); setlong({'last_backup':now()-30*3600000}); sh(f'pm disable-user --user 0 {G}'); start(50)
    L=lambda:{x['id']:(x['contentName'],x['status'],x.get('keep',False),x.get('watchedAt',0)) for x in (index() or [])}; E=lambda i:(L().get(i) or ('',''))[1]
    a=disque(); n0=L(); films={k:v for k,v in a.items() if k.endswith('.mkv')}; sauv={k:v for k,v in a.items() if 'Sauvegardes' in k}; info(f'{len(films)} films, {len(sauv)} sauvegarde(s), fiches : {n0}')
    def intact(q):
        b=disque(); m=L(); ok(f'{q} : les {len(films)} fichiers présents n’ont pas changé d’un octet',all(b.get(k)==v for k,v in films.items()),[k for k in films if b.get(k)!=films[k]]); ok(f'{q} : leurs fiches et les sauvegardes aussi',all(m.get(i)==n0[i] for i in n0) and all(b.get(k)==v for k,v in sauv.items()),(m,[k for k in sauv if b.get(k)!=sauv[k]])); ok(f'{q} : réglages et accueil',marked() and sh('cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME').splitlines()[-1].startswith(P+'/'))
    def essai(n,q,coupe,auto=True):
        """Lance un enregistrement d'essai, l'interrompt, et attend qu'il finisse. auto : sans rouvrir Frank à la main."""
        global U
        f=f'e{n}'; FILMS[f]=R.randbytes(75_000_000+n); RATE[0]=2_000_000; pose(lambda:[x for x in (index() or []) if not x['id'].startswith('tt9')]+[rec(f'tt9{n}',f'Essai {n}',f,'QUEUED')]); p=f'{F}/Essai {n}.mkv'
        ok(f'{q} : enregistrement d’essai en cours',waitfor(lambda:fsize(p+'.part')>48_000_000,90,1)); av=fsize(p+'.part'); HITS.clear(); coupe(); RATE[0]=15_000_000
        r=waitfor(lambda:E(f'tt9{n}')=='DONE',300,3); reprise=min([h[1] for h in HITS if f in h[0]] or [-1]); info(f'{q} : interrompu à {av//1000000} Mo, repris à {reprise//1000000 if reprise>0 else reprise} Mo, sans toucher à rien : {r}')
        if not r: start(20); r=waitfor(lambda:E(f'tt9{n}')=='DONE',200,3); info(f'{q} : après avoir rouvert Frank : {r}')
        ok(f'{q} : l’essai se termine, fichier exact',r and fsha(p)==sha(FILMS[f]),L().get(f'tt9{n}')); ok(f'{q} : reprise, au plus 35 Mo refaits',reprise>0 and av-reprise<45_000_000,(av,HITS[:6])); intact(q); o=sh(f'rm -f "{p}"')+sh(ra(f'rm -f "{p}"')); ok(f'{q} : essai retiré',fsize(p)<0,o); info('place : '+sh(f'df -h /storage/{U}').splitlines()[-1]); FILMS.pop(f)
    def internet():
        sh('svc wifi disable; svc data disable'); time.sleep(75); info('internet coupé 75 s : '+str(E('tt91'))); sh('svc wifi enable; svc data enable'); time.sleep(10)
    def tuer():
        a=pid(); sh(f'am force-stop {P}'); time.sleep(6); b=pid(); ok('Frank vraiment arrêté, puis rouvert par Android',a and b and a!=b,(a,b))
    def redem(): 
        global U
        adb('reboot'); time.sleep(20); ready(); U=usb()
    intact('avant'); essai(1,'internet coupé',internet); essai(2,'Frank fermé brutalement',tuer); essai(3,'redémarrage normal',redem)
    essai(4,'mise à jour pendant l’enregistrement',lambda:ok('mise à jour installée',maj('v5'))); essai(5,'retour arrière pendant l’enregistrement',lambda:ok('retour arrière installé',maj(vieux))); essai(6,'de nouveau la mise à jour',lambda:ok('installée',maj('v5b')))
    start(20); time.sleep(330); intact('après 6 min de repos')

def s_faux():
    """02/01/2027 : une liste de lecture à la place du film ; fiches d'avant gardées ; origine écrite."""
    for app in ('reference-2.0.183','lot1'):
        info(f'=== 21. Adresse à la place du film, {app}'); formate(); sh(f'pm uninstall {P}'); install('reference-2.0.183'); start(15); accueil(); stop(); F=usbfiles(); RATE[0]=20_000_000; GO=1024**3
        FILMS['liste']=('#EXTM3U\n'+'#EXTINF:6.0,\nhttps://exemple.invalid/1.ts\n'*1490).encode(); FILMS['vrai2']=random.Random(21).randbytes(160_000_000)
        setindex([rec('tt30','Ancienne entree','liste','QUEUED')|{'announced':int(8.7*GO),'safeBytes':0}]); start(5); D=lambda:{x['contentName']:(x['status'],x.get('doubt'),x.get('error')) for x in (index() or [])}
        ok('témoin : la 2.0.186 dit « terminé, 0 Mo au lieu de 8,7 Go »',waitfor(lambda:D().get('Ancienne entree',('',))[0]=='DONE',90) and D()['Ancienne entree'][1]=='0 Mo au lieu de 8,7 Go',D()); stop(); h=fsha(F+'/Ancienne entree.mkv')
        if app!='lot1': continue
        ok('mise à jour installée',install('lot1')); start(40); ok('l’entrée actuelle est gardée telle quelle',D().get('Ancienne entree')==('DONE','0 Mo au lieu de 8,7 Go',None) and fsha(F+'/Ancienne entree.mkv')==h,D()); stop()
        l=index(); setindex(l+[rec('tt31','Nouvelle liste','liste','QUEUED')|{'announced':int(8.7*GO),'safeBytes':0},rec('tt32','Vrai film','vrai2','QUEUED')|{'origin':'Vrai.Film.2026.VFQ.1080p · Comet666','nameDoubt':'le fichier s’appelle « autre nom »'}]); start(5)
        waitfor(lambda:D().get('Nouvelle liste',('',))[0]=='FAILED' and D().get('Vrai film',('',))[0]=='DONE',400); info(str(D())); ok('une adresse n’est plus jamais « terminée »',D().get('Nouvelle liste',('',))[0]!='DONE',D()); ok('le vrai film est entier, signalé pour son nom',D().get('Vrai film',('',''))[:2]==('DONE','le fichier s’appelle « autre nom »') and fsha(F+'/Vrai film.mkv')==sha(FILMS['vrai2']),D())
        ok('nom d’origine gardé',[x.get('origin') for x in index() if x['id']=='tt32']==['Vrai.Film.2026.VFQ.1080p · Comet666']); ok('l’ancienne entrée n’a toujours pas bougé',D().get('Ancienne entree')==('DONE','0 Mo au lieu de 8,7 Go',None) and fsha(F+'/Ancienne entree.mkv')==h,D()); stop()
        ok('retour à la version publiée : tout est encore là',install('reference-2.0.183')); start(40); ok('fiches et fichiers intacts',{k:v[0] for k,v in D().items()}.items()>={'Ancienne entree':'DONE','Vrai film':'DONE'}.items() and fsha(F+'/Vrai film.mkv')==sha(FILMS['vrai2']),D()); stop()

try:
    prepare()
    for f in {'reglages':(s_reference,s_neuve),'films':(s_liste,s_reprise),'courant-a':(s_courant_a,),'courant-b':(s_courant_b,),'courant-fin':(s_courant_fin,),'courant-ref':(s_courant_ref,),'memoire':(s_memoire,),'maj':(s_maj,),'retour':(s_retour,),'compat':(s_compat,),'douteux':(s_douteux,),'recul':(s_recul,),'recul5':(s_recul5,),'maison':(s_maison,),'repete':(s_repete,),'faux':(s_faux,)}[sys.argv[1]]:
        try: f(); 
        except Exception: ok(f'{f.__name__} : essai interrompu',False,traceback.format_exc()[-900:])
        ok(f'aucun plantage de Frank ({f.__name__})',not crash(f.__name__))
finally:
    logs('fin'); k=[n for n,b in RES if not b]; say(f'BILAN {len(RES)-len(k)}/{len(RES)} réussis'); [say('  échec : '+n) for n in k]
    sp.run(['pkill','-9','-f','qemu-system'])
sys.exit(1 if k else 0)
