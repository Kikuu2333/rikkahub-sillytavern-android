import copy, hashlib, struct, sys, zipfile
from pathlib import Path

def digest(path):
    with open(path, 'rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()

src = sys.argv[1]
assert digest(src) == '8705b1555f25b045c2b2826cc8297e83e13cef0922874908f89e29ba225cc083'
a = zipfile.ZipFile(src)
names = a.namelist()
assert len(names) == len(set(names)) == 2431
name = 'AndroidManifest.xml'
m = bytearray(a.read(name))
def get(fmt, pos):
    return struct.unpack_from('<'+fmt, m, pos)
assert get('HHI', 0) == (3, 8, len(m))
p = 8
for kind in (1, 0x180, 0x100):
    t,h,n = get('HHI',p)
    assert t == kind and h <= n and p+n <= len(m)
    if kind == 0x180:
        ids = get(str((n-h)//4)+'I', p+h)
    p += n
t,h,n = get('HHI',p)
assert t == 0x102 and h == 16
base = p+h
start,size,count = get('HHH',base+8)
assert size == 20 and base+start+count*size <= p+n
hits = []
for i in range(count):
    pos = base+start+i*size
    ns,key,raw,sz,res,typ,value = get('IIIHBBI',pos)
    if key < len(ids) and ids[key] == 0x0101021b:
        assert ns != 0xffffffff and (raw,sz,res,typ,value)==(0xffffffff,8,0,16,256)
        hits.append(pos+16)
offset, = hits
struct.pack_into('<I',m,offset,259)
assert sum(x!=y for x,y in zip(m,a.read(name))) == 1
print('Manifest versionCode 256 -> 259 at byte',offset)
if sys.argv[2] == 'prepare':
    with zipfile.ZipFile('unsigned.apk','w') as out:
        for item in a.infolist():
            entry = copy.copy(item)
            entry.extra = b''  # regenerate alignment via zipalign
            out.writestr(entry, m if item.filename==name else a.read(item))
else:
    b = zipfile.ZipFile(sys.argv[2])
    assert sorted(b.namelist()) == sorted(names)
    for f in names:
        assert b.getinfo(f).compress_type == a.getinfo(f).compress_type
        assert b.read(f) == (m if f==name else a.read(f)), f
    print('All 2430 other entries identical, including DEX, ELF, ST, web and Python. CRC OK.')
    print(digest(sys.argv[2]),sys.argv[2],Path(sys.argv[2]).stat().st_size)
