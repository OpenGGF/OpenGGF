"""Build controller-only survey cases. Keep only the three execution clocks for recording-backed inputs."""
from pathlib import Path
from zipfile import ZipFile
from functools import lru_cache
import gzip
import struct
import hashlib
import json
import os
out=Path(os.environ['TMPDIR'])
t=Path('src/test/resources/traces')
r=Path('src/test/resources/routes/s3k')
art=Path(os.environ['COOP_ART'])

@lru_cache(None)
def bk(f):
    with ZipFile(f) as z:
        lines=z.read('Input Log.txt').decode('utf-8-sig').splitlines()
    fields=next(line for line in lines if line.startswith("LogKey:")).split("#P1 ",1)[1].split("#",1)[0].rstrip("|").split("|")
    keys=[key.removeprefix("P1 ") for key in fields]
    bits={"Up":1,"Down":2,"Left":4,"Right":8,"A":64,"B":16,"C":32}
    if not bits.keys() <= set(keys):
        raise ValueError(f'Unexpected P1 mapping in {f}')
    layout=[bits.get(k,0) for k in keys]
    # Both authoring and BizHawk formats end with P1|P2|. No host or Start commands.
    rows=[line.split('|')[-3] for line in lines if line.startswith('|')]
    if any(len(x) != len(keys) for x in rows):
        raise ValueError(f'Malformed pad row in {f}')
    return bytes(sum(layout[i] for i,x in enumerate(row) if x!='.') for row in rows)

def clocks(folder, start, size):
    # Never retain or pass gameplay state to the replay. The v5 counter fields
    # alone classify held iterations. Neutral and load rows keep their indices.
    path = folder / "physics.csv.gz"
    stream = gzip.open(path, "rt") if path.exists() else (folder / "physics.csv").open()
    rows = bytearray()
    with stream:
        columns = stream.readline().strip().split(",")
        indices = [columns.index(k) for k in ("vblank_counter", "gameplay_frame_counter", "lag_counter")]
        for i, line in enumerate(stream):
            if i < start:
                continue
            if i >= start + size:
                break
            fields = line.split(",", max(indices) + 1)
            rows.extend(struct.pack(">iii", *(int(fields[k], 16) for k in indices)))
    if len(rows) != size * 12:
        raise ValueError(f"Incomplete timing span in {folder}")
    return rows


def rec(g,stem,start=0,stop=None):
    root=t/g/stem
    meta=json.loads((root/'metadata.json').read_text())
    f=meta.get('source_bk2')
    movie=root/f if f else next(root.glob('*.bk2'))
    if not movie.exists():movie=t/g/'_movies'/f
    a=meta['bk2_frame_offset']
    b=a+meta['trace_frame_count']
    raw = bk(movie)[a:b][start:stop]
    return raw, stem + (f'+{start}' if start else ''), clocks(root, start, len(raw))

def route(name,start=0):
    return bk(r/(name+'-320.bk2'))[start:],name+(f'+{start}' if start else '')

def pads(name,start=0,stop=None):
    data=[]
    for l in (art/'inputs'/(name+'.pads')).read_text().splitlines():
        s=l.split('#')[0].split()
        if s:data.extend([int(s[1],16)]*int(s[0]))
    return bytes(data[start:stop]),name+f'.pads+{start}'

def script(name):
    data=[]
    for l in (r/(name+'-320.script')).read_text().splitlines():
        s=l.split('#')[0].split()
        if s:data.extend([sum({'U':1,'D':2,'L':4,'R':8,'A':64,'B':16,'C':32,'-':0}[x] for x in s[1].split('+'))]*int(s[0]))
    return bytes(data),name
cases=[]

def add(g,z,a,id,src,hero='sonic',kind='recorded'):
    raw,source,*timing=src
    if g=="s2" and id.startswith("cnz"):id="casino"+id[-1]
    if not raw or id in {c[0] for c in cases}:
        raise ValueError(f'Empty or duplicate input for {id}')
    (out/(id+'.pad')).write_bytes(raw)
    if timing:
        (out / (id + '.clock')).write_bytes(timing[0])
    cases.append((id,g,z,a,hero,kind,source,len(raw),'clock' if timing else 'route'))
for z,key in enumerate('ghz mz syz lz slz sbz fz'.split()):
    for a in range(3 if z<6 else 1):
        id=key+str(a+1)
        add('s1',z,a,id,rec('s1',(id if z<6 else 'fz')+'_completerun'))
for z,key in enumerate('ehz cpz arz cnz htz mcz ooz mtz scz wfz dez'.split()):
    for a in range(2 if z<7 else 3 if z==7 else 1):
        id=key+str(a+1)
        src=rec("s2","ehz1_fullrun") if id=="ehz1" else pads("emerald-hill-2") if id=="ehz2" else rec('s2','dez_ending' if z==10 else key+(str(a+1) if a else ''))
        add('s2',z,a,id,src)
# Joined movies have no separate act-2 inlet. Use neutral gaps from the buttons alone as probes.
for z,key,s in [(0,'aiz',13345),(1,'hcz',10464),(2,'mgz',12139),(3,'cnz',13728),(4,'fbz',17200),(5,'icz',15243),(6,'lbz',22090),(7,'mhz',13167),(8,'soz',27031),(9,'lrz',22681)]:
    for a in range(2):
        id=key+str(a+1)
        routed={'aiz1':lambda:pads('angel-island-1'),'fbz1':lambda:route('fbz1-team-cold-released-fbz2'),
          'fbz2':lambda:route('fbz2-team-cold-soz1'),'mhz1':lambda:route('mhz1-sonic-fresh'),
          'mhz2':lambda:route('mhz2-sonic-from-start'),'lrz1':lambda:route('lrz1-sonic-tails-cold-miniboss-clear')}
        add('s3k',z,a,id,routed[id]() if id in routed else rec('s3k',key+'_completerun',s if a else 0,None if a else s+1000),
            kind='gap' if a and id not in routed else 'recorded')
add('s3k',22,0,'lrzBoss',rec('s3k','hpz22_completerun'))
add('s3k',22,1,'hpz',rec('s3k','hpz22_completerun',8936),kind='gap')
add('s3k',10,0,'ssz1',script('ssz1-sonic-solo-cold-complete'))
add('s3k',10,1,'ssz2',route('lrz-knuckles-cold-hpz-ssz2-ending',51731),'knuckles','gap')
add('s3k',11,0,'deathEgg1',route('dez1-sonic-solo-cold-complete'))
add('s3k',11,1,'deathEgg2',route('dez2-sonic-solo-incoming-clear'),kind='incoming')
add('s3k',23,0,'deathEggBoss',rec('s3k','dez_completerun'))
add('s3k',12,0,'ddz',route('ddz-super-fresh'),kind='gated')
native=Path(os.environ.get('CD_NATIVE',Path.home()/'Downloads/Sonic-CD/native'))
for z,key in enumerate('ppz ccz ttz qqz wwz ssz mmz'.split()):
    for n,a in enumerate([0,4,9],1):
        id=(key if z!=5 else 'speed')+str(n)
        stage='R'+str([1,3,4,5,6,7,8][z])+str(n)+('D' if n==3 else 'A')
        end={4:'defeat',5:'win'}.get(z,'fight')
        inlet='rehost-long/'+stage if n<3 else f'rehost-boss-{key}/{stage}-{end}'
        folder=native/inlet
        meta=json.loads((folder/'trace/metadata.json').read_text())
        movie=folder/'movie.bk2'
        if hashlib.sha256(movie.read_bytes()).hexdigest() != meta['source_bk2_sha256']:
            raise ValueError(f'Wrong source recording for {movie}')
        start=meta['bk2_frame_offset']
        raw=bk(movie)[start:start+meta['trace_frame_count']]
        if len(raw) != meta['trace_frame_count']:
            raise ValueError(f'Incomplete recording for {movie}')
        add('scd',z,a,id,(raw,inlet,clocks(folder/'trace',0,len(raw))))
with (out/'cases.tsv').open('w') as f:
    for row in cases:print(*row,sep='\t',file=f)
print(len(cases),'act starts',sum(x[7] for x in cases),'input rows')
