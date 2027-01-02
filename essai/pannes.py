"""Lance le test du vrai écran Sauvegarde, un essai à la fois, sur Android TV 11 simulé."""
import subprocess as sp, time, re, os, sys, glob, base64
os.makedirs('resultats',exist_ok=True); P='com.nuviodebug.com'; C='com.nuvio.tv.core.tools.Panne666Test'; bad=[]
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
import threading, hashlib
go=[None]; seen=set()
def shots():
    from PIL import Image; import io
    while go[0]!='fin':
        m=go[0]
        if m:
            b=sp.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout
            try:
                im=Image.open(io.BytesIO(b)).convert('RGB'); im.thumbnail((960,540)); o=io.BytesIO(); im.save(o,'JPEG',quality=45); h=hashlib.md5(o.getvalue()).hexdigest()
                if h not in seen: seen.add(h); q=f'{m[0]}-{int(time.time())%100000}'; open(f'resultats/{q}.jpg','wb').write(o.getvalue()); print('IMAGE '+q+' '+base64.b64encode(o.getvalue()).decode(),flush=True)
            except Exception: pass
        time.sleep(3)
threading.Thread(target=shots,daemon=True).start()
print('INFO',adb('push','banc/essai/lumio666.js','/data/local/tmp/lumio666.js')[-120:]); adb('push','banc/essai/wastream666.js','/data/local/tmp/wastream666.js'); sh('chmod 644 /data/local/tmp/*.js')
for m in ('a_listes_vf_une_panne_ne_change_rien','b_listes_vf_cavalier_trop_lent','c_calendrier_pas_pu_verifier','d_enregistrement_auto_la_panne_ne_compte_pas','e_ecran_enregistrements_a_verifier','f_guetteur_films','g_guetteur_deux_cavaliers','h_guetteur_ple','i_vf_perimee_deux_fois_sept_jours','j_film_vf_des_jours_apres','k_episode_passage_du_dixieme_jour','l_serie_quotidienne_un_cri_un_enregistrement_par_episode','m_film_en_echec_retente_jusqu_au_bon_lien'):
    if m[0]=='e': go[0]=m
    one(m); go[0]=None
go[0]='fin'
print('INFO dossier photos',sh(f'ls -la /sdcard/Android/data/{P}/files/')[:400])
n=13; print(f'BILAN {len(bad)} échec(s) : {bad}'); sp.run(['pkill','-9','-f','qemu-system']); sys.exit(1 if bad else 0)
