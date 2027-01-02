"""Deux Shield simulées reliées entre elles : B (haut) envoie, A (bas, disque et enregistrements) reçoit. Rien ne sort de la machine d'essai."""
import subprocess as sp, time, json, os, re, hashlib, threading, random, sys, traceback, socket, http.server, socketserver
import xml.etree.ElementTree as ET
OUT='resultats'; os.makedirs(OUT,exist_ok=True); P='com.nuvio.tv'; D=f'/data/data/{P}'; RES=[]; G='com.google.android.tvlauncher'; SV=f'{P}/{P}.core.wake.Return666Service'
T0=time.time()
def say(s): print(f'{s}',flush=True)
def ok(n,b,x=''): RES.append((n,bool(b))); say(('OK  ' if b else 'KO  ')+n+('' if b else f'  -> {str(x)[:700]}'))
def info(s): say(f'INFO [{time.time()-T0:.0f} s] '+s)
def waitfor(f,s,every=3):
    e=time.time()+s
    while time.time()<e:
        try:
            if f(): return True
        except Exception: pass
        time.sleep(every)
    return False
MOI=[l.split()[3].split('/')[0] for l in sp.run(['ip','-o','-4','addr','show','scope','global'],capture_output=True,text=True).stdout.splitlines() if 'docker' not in l][0]
class Sh:
    def __init__(s,nom,port): s.nom,s.port,s.ser=nom,port,f'emulator-{port}'
    def adb(s,*a,t=120,raw=False):
        try: r=sp.run(['adb','-s',s.ser,*a],capture_output=True,timeout=t)
        except sp.TimeoutExpired: return b'' if raw else ''
        return r.stdout if raw else (r.stdout+r.stderr).decode(errors='replace').strip()
    def sh(s,c,t=120): return s.adb('shell',c,t=t)
    def ra(s,c): return f"run-as {P} sh -c '{c}'"
    def boot(s):
        sp.Popen([os.environ['ANDROID_HOME']+'/emulator/emulator','-avd',s.nom,'-port',str(s.port),'-no-window','-gpu','swiftshader_indirect','-no-snapshot','-no-audio','-no-boot-anim','-skip-adb-auth','-memory','2560','-partition-size','4096','-wipe-data'],stdout=open(f'{OUT}/{s.nom}.txt','a'),stderr=sp.STDOUT); time.sleep(15); s.ready()
    def ready(s):
        s.adb('wait-for-device',t=300); ok(f'{s.nom} démarrée',waitfor(lambda:s.sh('getprop sys.boot_completed')=='1',300)); time.sleep(8); s.sh('settings put global package_verifier_enable 0')
    def install(s,a): r=s.adb('install','-r',f'{a}.apk',t=400); info(f'{s.nom} : installation {a} : {r.splitlines()[-1][:120] if r else "?"}'); s.sh(f'pm grant {P} android.permission.READ_EXTERNAL_STORAGE; appops set {P} SYSTEM_ALERT_WINDOW allow'); return 'Success' in r
    def ver(s): return int((re.findall(r'versionCode=(\d+)',s.sh(f'dumpsys package {P}')) or ['0'])[0])
    def start(s,w=10): s.sh(f'am start -n {P}/.MainActivity'); time.sleep(w)
    def stop(s): s.sh(f'am force-stop {P}'); time.sleep(2)
    def cat(s,p): return s.adb('exec-out',(s.ra(f'cat "{p}"') if p.startswith('/data/data') else f'cat "{p}"')+' 2>/dev/null',raw=True)
    def push(s,t,p): open('/tmp/x','wb').write(t if isinstance(t,bytes) else t.encode()); s.adb('push','/tmp/x','/data/local/tmp/x'); s.sh('cat /data/local/tmp/x | '+s.ra(f'mkdir -p "{os.path.dirname(p)}"; cat > "{p}"'))
    def prefs(s,n):
        try: return {e.get('name'):e.get('value') if e.get('value') is not None else (e.text or '') for e in ET.fromstring(s.cat(f'{D}/shared_prefs/{n}.xml'))}
        except Exception: return {}
    def texts(s):
        s.sh('rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml',t=60)
        try: r=ET.fromstring(s.cat('/sdcard/u.xml'))
        except Exception: return []
        o=[]
        def w(n,f):
            f=f or n.get('focused')=='true'
            if n.get('text'): o.append((n.get('text'),f))
            for c in n: w(c,f)
        w(r,False); return o
    def key(s,k,w=2): s.sh(f'input keyevent {k}'); time.sleep(w)
    def accueil(s):
        for _ in range(8):
            t=s.texts()
            if not any('without account' in a for a,_ in t): break
            if any('without account' in a and f for a,f in t): s.key('DPAD_CENTER',12); break
            s.key('DPAD_DOWN' if not any(f for _,f in t) or any(a=='Terms' and f for a,f in t) else 'DPAD_RIGHT',1)
        for _ in range(6):
            t=s.texts()
            if any('Nuvio experience' in a for a,_ in t) or any(f and a in ('Continue','Next','Skip','OK','Get started','Done') for a,f in t): s.key('DPAD_CENTER',8)
            else: break
    def maison(s): return s.sh('cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME').splitlines()[-1]
    def devant(s): return (re.findall(r'(?:mResumedActivity|topResumedActivity)\S*\s+ActivityRecord\{\S+ \S+ (\S+)',s.sh('dumpsys activity activities')) or ['?'])[0]
A,B=Sh('bas',5560),Sh('haut',5570)
# --- films ---
FILMS={f'f{i}':random.Random(i).randbytes(6_000_000+i) for i in range(3)}; FILMS['long']=random.Random(9).randbytes(150_000_000); RATE=[20_000_000]; HITS=[]
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(self,*a): pass
    def do_GET(self):
        d=FILMS.get(self.path.strip('/').split('.')[0])
        if d is None: self.send_error(404); return
        r=re.match(r'bytes=(\d+)-',self.headers.get('Range','')); s=int(r.group(1)) if r else 0; HITS.append((self.path,s))
        if s>=len(d): self.send_response(416); self.send_header('Content-Range',f'bytes */{len(d)}'); self.send_header('Content-Length','0'); self.end_headers(); return
        self.send_response(206 if r else 200); self.send_header('Content-Length',str(len(d)-s))
        if r: self.send_header('Content-Range',f'bytes {s}-{len(d)-1}/{len(d)}')
        self.end_headers()
        try:
            while s<len(d): self.wfile.write(d[s:s+65536]); s+=65536; time.sleep(65536/RATE[0])
        except Exception: pass
class S(socketserver.ThreadingMixIn,http.server.HTTPServer): daemon_threads=True
threading.Thread(target=S(('0.0.0.0',8777),H).serve_forever,daemon=True).start()
# --- le « réseau de la maison » : l'adresse de la machine d'essai mène à la Shield du bas ---
def relais(port,vers):
    l=socket.socket(); l.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1); l.bind((MOI,port)); l.listen(50)
    def un(c):
        try: d=socket.create_connection(('127.0.0.1',ADBP[0] if vers==25555 else vers),5)
        except Exception: c.close(); return
        def tuyau(x,y):
            try:
                while True:
                    b=x.recv(65536)
                    if not b: break
                    y.sendall(b)
            except Exception: pass
            for z in (x,y):
                try: z.shutdown(socket.SHUT_RDWR)
                except Exception: pass
        threading.Thread(target=tuyau,args=(c,d),daemon=True).start(); tuyau(d,c)
    def tourne():
        while True: c,_=l.accept(); threading.Thread(target=un,args=(c,),daemon=True).start()
    threading.Thread(target=tourne,daemon=True).start()
def repond(port):
    """Le débogage de la Shield du bas répond-il sur ce port ? (même poignée de main que Frank)"""
    import struct
    try:
        c=socket.create_connection(('127.0.0.1',port),5); c.settimeout(8); d=b'host::\0'; k=0x4e584e43
        c.sendall(struct.pack('<6I',k,0x01000000,4096,len(d),sum(d),k^0xffffffff)+d); r=c.recv(24); c.close(); return r[:4] in (b'CNXN',b'AUTH')
    except Exception: return False
ADBP=[25555]
def fils():
    A.adb('forward','tcp:28666','tcp:8666'); A.adb('forward','tcp:25555','tcp:5555')
    if not repond(25555): info('débogage : port direct muet, essai par tcpip'); A.adb('tcpip','5555'); time.sleep(6); A.adb('wait-for-device'); A.adb('forward','tcp:28666','tcp:8666'); A.adb('forward','tcp:25555','tcp:5555')
    ADBP[0]=next((p for p in (25555,A.port+1) if repond(p)),25555); ok('bas : débogage réseau joignable',repond(ADBP[0]),ADBP); info(f'débogage par {ADBP[0]}')
IDX=f'{D}/files/enregistrements666.json'
def index():
    try: return json.loads(A.cat(IDX))
    except Exception: return []
E=lambda i:([x['status'] for x in index() if x['id']==i] or [''])[0]
def main():
    A.boot(); B.boot()
    A.sh('sm set-virtual-disk true'); time.sleep(6); A.sh(f"sm partition {re.findall(r'disk:'+chr(92)+'S+',A.sh('sm list-disks'))[0]} public"); time.sleep(5)
    U=[]; waitfor(lambda:U.extend(re.findall(r'public:\S+ mounted (\S+)',A.sh('sm list-volumes'))) or U,60); U=U[0]; F=f'/storage/{U}/Android/data/{P}/files/666TVF'; ok('disque branché en bas',U)
    def rec(i,n,f,**k): return dict(id=i,title=n,contentName=n,contentId=i,contentType='movie',quality='1080p',url=f'http://10.0.2.2:8777/{f}.mkv',headers={},path=f'{F}/{n}.mkv',total=-1,status='QUEUED',addedAt=1,usb=True,**k)
    def pose(l): A.sh(f'pm enable {G}'); time.sleep(3); A.stop(); time.sleep(2); A.push(json.dumps(l),IDX); A.sh(f'pm disable-user --user 0 {G}'); A.start(5); A.sh(f'settings put secure enabled_accessibility_services {SV}; settings put secure accessibility_enabled 1')   # Android l'éteint quand l'essai arrête Frank de force
    A.install('v186'); A.start(20); A.accueil(); A.sh(f'settings put secure enabled_accessibility_services {SV}; settings put secure accessibility_enabled 1')
    pose([rec(f'tt{i}',f'Pas vu {i}',f'f{i}') for i in range(3)]); ok('bas : trois films déjà là',waitfor(lambda:all(E(f'tt{i}')=='DONE' for i in range(3)),120),index())
    emp=lambda:{m[1]:m[0] for m in re.findall(r'([0-9a-f]{64})  (.*Pas vu.*mkv)$',A.sh(f'sha256sum {F}/*.mkv'),re.M)}; a=emp(); ok('bas : empreintes prises',len(a)==3,a); ok('bas : Frank est l’accueil (accueil Google éteint + « toujours revenir »)',A.maison().startswith(P+'/'),A.maison())
    fils(); relais(8666,28666); relais(5555,25555)
    import urllib.request
    v=lambda:urllib.request.urlopen(f'http://{MOI}:8666/version',timeout=10).read().decode(); ok('le bas répond sur le réseau de la maison',waitfor(lambda:'"code":9002' in v(),60)); info(v())
    say('--- 1. le haut passe à une version d’essai'); ok('haut : version d’essai installée',B.install('v6essai')); B.start(15); B.accueil(); B.stop()
    B.push(f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><string name="peer">666TV-bas|{MOI}|8666</string></map>',f'{D}/shared_prefs/666tv_lien.xml'); B.start(10)
    vu=waitfor(lambda:'pas encore officielle' in B.prefs('666tv_maj').get('last',''),240,10); ok('haut : voit l’autre Shield et retient la version d’essai',vu,(B.prefs('666tv_maj'),B.prefs('666tv_lien'))); info(str(B.prefs('666tv_maj').get('last'))); time.sleep(240); ok('après 4 min de plus : le bas est toujours en 2.0.186',A.ver()==9002,A.ver())
    say('--- 2. la version devient officielle, mais le bas enregistre'); RATE[0]=300_000; pose(index()+[rec('tt9','En cours','long')]); ok('bas : enregistrement en cours',waitfor(lambda:E('tt9')=='RUNNING' and HITS and 'long' in HITS[-1][0],60)); n=len(HITS)
    ok('haut : version officielle installée',B.install('v6off')); B.start(10); vu=waitfor(lambda:'enregistre' in B.prefs('666tv_maj').get('last',''),240,10); ok('haut : attend la fin de l’enregistrement',vu,B.prefs('666tv_maj')); info(str(B.prefs('666tv_maj').get('last')))
    time.sleep(60); ok('bas : rien installé, enregistrement jamais coupé',A.ver()==9002 and E('tt9')=='RUNNING' and len(HITS)==n,(A.ver(),E('tt9'),HITS[n:]))
    say('--- 3. l’enregistrement se termine'); RATE[0]=40_000_000; ok('bas : film entier',waitfor(lambda:E('tt9')=='DONE',200) and A.sh(f'sha256sum "{F}/En cours.mkv"').split(' ')[0]==hashlib.sha256(FILMS['long']).hexdigest() and len(HITS)==n,(E('tt9'),HITS[n:])); t=time.time()
    vu=waitfor(lambda:A.ver()==9011,600,10); ok('le haut envoie alors la version tout seul',vu,(A.ver(),B.prefs('666tv_maj'))); info(f'envoyée {time.time()-t:.0f} s après la fin ; {B.prefs("666tv_maj").get("last")}')
    time.sleep(60); A.ready(); fils(); ok('bas : Frank est revenu tout seul, et reste l’accueil',waitfor(lambda:A.devant().startswith(P+'/'),120) and A.maison().startswith(P+'/'),(A.devant(),A.maison())); ok('bas : films identiques, fiches gardées',emp()==a and {x['id'] for x in index()}>={'tt0','tt1','tt2','tt9'},(emp(),index()))
    ok('bas : service « toujours revenir » resté activé','Return666Service' in A.sh('settings get secure enabled_accessibility_services')); A.sh('am start -a android.settings.SETTINGS'); time.sleep(5); A.sh('input keyevent HOME'); ok('bas : bouton Accueil → Frank',waitfor(lambda:A.devant().startswith(P+'/'),25),A.devant())
    for x in (A,B): ok(f'{x.nom} : aucun plantage de Frank',f'Process: {P}' not in x.sh('logcat -d -b crash'))
try:
    try: main()
    except Exception: ok('essai interrompu',False,traceback.format_exc()[-900:])
finally:
    for x in (A,B): open(f'{OUT}/logcat-{x.nom}.txt','w').write(x.sh('logcat -d -v time',t=60))
    k=[n for n,b in RES if not b]; say(f'BILAN {len(RES)-len(k)}/{len(RES)} réussis'); [say('  échec : '+n) for n in k]; sp.run(['pkill','-9','-f','qemu-system'])
sys.exit(1 if k else 0)
