"""Sur la copie d'essai seulement : l'étiquette « allowBackup=false » du manifeste devient « debuggable=true ». Le code n'est pas touché."""
import sys, struct, zipfile
def patch(b):
    b=bytearray(b); u16=lambda o:struct.unpack_from('<H',b,o)[0]; u32=lambda o:struct.unpack_from('<I',b,o)[0]
    o=8; idx=None; done=False
    while o<len(b):
        t,h,s=u16(o),u16(o+2),u32(o+4)
        if t==0x0180:
            ids=[u32(o+h+4*i) for i in range((s-h)//4)]; idx=ids.index(0x01010280); struct.pack_into('<I',b,o+h+4*idx,0x0101000f)
        if t==0x0102:
            a=o+16+u16(o+16+8); n=u16(o+16+12); z=u16(o+16+10); att=[u32(a+i*z+4) for i in range(n)]
            if idx in att:
                k=att.index(idx); before=[ids[x] for x in att[:k] if x<len(ids)]; assert all(x<0x0101000f for x in before),[hex(x) for x in before]
                struct.pack_into('<I',b,a+k*z+16,0xffffffff); done=True
        o+=s
    assert done; return bytes(b)
i,out=sys.argv[1:]
with zipfile.ZipFile(i) as z, zipfile.ZipFile(out,'w') as w:
    for e in z.infolist():
        if e.filename.startswith('META-INF/') and e.filename.rsplit('.',1)[-1] in('SF','RSA','MF','EC'): continue
        d=z.read(e); w.writestr(zipfile.ZipInfo(e.filename,(2026,1,1,0,0,0)), patch(d) if e.filename=='AndroidManifest.xml' else d, compress_type=e.compress_type)
print('étiquette de diagnostic posée :',out)
