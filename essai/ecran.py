"""Lance le test du vrai écran Sauvegarde, un essai à la fois, sur Android TV 11 simulé."""
import subprocess as sp, time, re, os, sys, glob, base64
os.makedirs('resultats',exist_ok=True); P='com.nuviodebug.com'; C='com.nuvio.tv.ui.screens.livetv.EcranSauvegarde666Test'; bad=[]
def adb(*a,t=300):
    try: r=sp.run(['adb',*a],capture_output=True,timeout=t); return (r.stdout+r.stderr).decode(errors='replace').strip()
    except sp.TimeoutExpired: return 'TEMPS DÉPASSÉ'
sh=lambda c,t=300:adb('shell',c,t=t)
sp.Popen([os.environ['ANDROID_HOME']+'/emulator/emulator','-avd','shield','-no-window','-gpu','swiftshader_indirect','-no-snapshot','-no-audio','-no-boot-anim','-memory','3072','-partition-size','4096'],stdout=open('resultats/emulateur.txt','w'),stderr=sp.STDOUT)
time.sleep(20); adb('wait-for-device')
for _ in range(80):
    if sh('getprop sys.boot_completed')=='1': break
    time.sleep(3)
time.sleep(10); print('INFO Android',sh('getprop ro.build.version.release'),sh('getprop ro.product.model'))
sh('sm set-virtual-disk true'); time.sleep(6); d=re.findall(r'disk:\S+',sh('sm list-disks'))[0]; sh(f'sm partition {d} public'); time.sleep(8); print('INFO',sh('sm list-volumes').replace('\n',' '))
sh('settings put global package_verifier_enable 0'); apks=sorted(glob.glob('*.apk')); print('INFO',apks)
for a in apks: print('INFO',a,adb('install','-r','-g',a).splitlines()[-1][:200])
runner=re.search(r'instrumentation:(\S+)',sh('pm list instrumentation | grep nuvio')).group(1); print('INFO',runner)
def one(m,die=False,extra=''):
    sh('logcat -c'); t=time.time(); o=sh(f'am instrument -w -r {extra} -e class {C}#{m} {runner}',t=600); log=sh('logcat -d -s ECRAN666:I AndroidRuntime:E'); open(f'resultats/{m}.txt','a').write(o+'\n----\n'+log)
    crash='FATAL EXCEPTION' in log
    good=('Process crashed' in o or 'shortMsg' in o) and not crash and 'aurait dû' not in o and 'AssertionError' not in o if die else 'OK (1 test)' in o and 'AssumptionViolated' not in o
    print(('OK  ' if good else 'KO  ')+m+f' ({int(time.time()-t)} s)',flush=True)
    for l in log.splitlines():
        if 'ECRAN666' in l: print('INFO    '+l.split('ECRAN666:',1)[-1].strip()[:300])
    if not good: bad.append(m); print('\n'.join('INFO    '+x[:500] for x in [y for y in o.splitlines() if 'STATUS: ' not in y or 'stack=' in y][:9])); print('INFO    '+log[-500:].replace('\n','\nINFO    '))
    return good
import threading
def photos():
    for i in range(16):
        time.sleep(7); open(f'resultats/p{i:02d}.png','wb').write(sp.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
t=threading.Thread(target=photos); t.start(); one('b_choisir_une_version_demande_une_confirmation'); t.join()
from PIL import Image
for i in range(16):
    try: im=Image.open(f'resultats/p{i:02d}.png').convert('RGB'); im.thumbnail((960,540)); im.save('/tmp/s.jpg',quality=45); print(f'IMAGE p{i:02d} '+base64.b64encode(open('/tmp/s.jpg','rb').read()).decode())
    except Exception as e: print(e)
from PIL import Image
for f in sh(f'ls /sdcard/Android/data/{P}/files/').split():
    if f.endswith('.png'):
        adb('pull',f'/sdcard/Android/data/{P}/files/{f}','resultats/'+f)
        try: im=Image.open('resultats/'+f).convert('RGB'); im.thumbnail((960,540)); im.save('/tmp/s.jpg',quality=50); print('IMAGE '+f[:-4]+' '+base64.b64encode(open('/tmp/s.jpg','rb').read()).decode())
        except Exception as e: print('INFO image',f,e)
n=12; print(f'BILAN {len(bad)} échec(s) : {bad}'); sp.run(['pkill','-9','-f','qemu-system']); sys.exit(1 if bad else 0)
