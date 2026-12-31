"""APK de test seulement : retire la copie des dates (j$) qui masque celle de l'appli."""
import sys,zipfile,struct
def only_j(b):
    n,o=struct.unpack_from('<II',b,96); t=struct.unpack_from('<I',b,68)[0]; s=struct.unpack_from('<I',b,60)[0]; r=[]
    for i in range(n):
        ti=struct.unpack_from('<I',b,o+32*i)[0]; si=struct.unpack_from('<I',b,t+4*ti)[0]; p=struct.unpack_from('<I',b,s+4*si)[0]
        while b[p]&0x80: p+=1
        p+=1; r.append(b[p:b.index(0,p)].decode('utf8','replace'))
    k=sum(x.startswith('Lj$/') for x in r); return k,len(r)
i,out=sys.argv[1:]; z=zipfile.ZipFile(i); w=zipfile.ZipFile(out,'w'); dex=sorted((n for n in z.namelist() if n.startswith('classes') and n.endswith('.dex')),key=lambda n:int(n[7:-4] or 1)); keep=[]
for n in dex:
    k,t=only_j(z.read(n)); print(n,k,'classes j$ sur',t); 
    if k<t*0.9: keep.append(n)
for e in z.infolist():
    if e.filename in dex or e.filename.startswith('META-INF/') : continue
    w.writestr(e,z.read(e),compress_type=e.compress_type)
for i,n in enumerate(keep): w.writestr('classes'+('' if i==0 else str(i+1))+'.dex',z.read(n),compress_type=zipfile.ZIP_DEFLATED)
w.close()
