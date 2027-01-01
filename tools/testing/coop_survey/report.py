"""Summarise a button replay, preserving first differences and both negative controls."""
from pathlib import Path
import csv,sys,collections
root=Path(sys.argv[1])
data=list(csv.DictReader((root/'results.tsv').open(),delimiter='\t'))
cases=list(csv.reader((root/'cases.tsv').open(),delimiter='\t'))
runs={(r['id'],r['test']):r for r in data}
modes=list(dict.fromkeys(r['test'] for r in data))
assert len(runs)==len(data)
assert all((row[0],"solo") in runs for row in cases)
assert all((row[0],m) in runs for row in cases if runs[row[0],"solo"]["status"]=="cleared" for m in modes)
names=dict(zip('ghz mz syz lz slz sbz fz ehz cpz arz casino htz mcz ooz mtz scz wfz dez aiz hcz mgz cnz fbz icz lbz mhz soz lrz ssz deathEgg ppz ccz ttz qqz wwz speed mmz'.split(),'Green Hill,Marble,Spring Yard,Labyrinth,Star Light,Scrap Brain,Final,Emerald Hill,Chemical Plant,Aquatic Ruin,Casino Night,Hill Top,Mystic Cave,Oil Ocean,Metropolis,Sky Chase,Wing Fortress,Death Egg,Angel Island,Hydrocity,Marble Garden,Carnival Night,Flying Battery,IceCap,Launch Base,Mushroom Hill,Sandopolis,Lava Reef,Sky Sanctuary,Death Egg,Palmtree Panic,Collision Chaos,Tidal Tempest,Quartz Quadrant,Wacky Workbench,Stardust Speedway,Metallic Madness'.split(',')))
def title(id):
    return {'lrzBoss':'Lava Reef boss','hpz':'Hidden Palace','deathEggBoss':'Death Egg boss','ddz':'Doomsday'}.get(id,names.get(id[:-1],id)+' '+id[-1])
def reason(r):
    if r['status']=='crashed':return r['cause'].split(': ',1)[-1].split(';')[0].replace('Unmodelled S3K collision address ','collision ')
    if r['cause']=='life spent':
        return 'life at '+r['reset']
    if r['status']=='cleared':return 'exit'
    if r['away']!='0' and r['p1away']!='0' and min(int(r['away']),int(r['p1away']))>=120:return 'both away'
    if r['cause']=='tape' and int(r['p1away'])>=600:
        return ('P1 dead' if 'dead' in r['phase'] else 'P1 returning')+' since '+str(int(r['frame'])-int(r['p1away'])+1)
    if r['cause']=='tape' and int(r['away'])>=600:
        return 'P2 away since '+str(int(r['frame'])-int(r['away'])+1)
    return r['cause'].replace('stationary 1200','stationary').replace('mode ','')+' '+r['phase'].replace('script+hidden','hidden')
def cell(r):
    if r is None: return 'not proven'
    result=r['status']+' · '+reason(r)+' @'+r['frame']
    if r['diff']:result+=' / '+r['diff'].split(':')[0]+' '+r['diff'].split(':')[1]
    return result
print('# Solo-qualified campaign survey\n')
print('Tested',sys.argv[2]+'. [Detailed rows](results.tsv) · [Input index](cases.tsv)\n')
print('## Crashes, stalled returns and missing seats\n')
for r in data:
    if r['status'] in ('crashed','lost'):print('-',title(r['id']),r['test'],cell(r))
for r in data:
    away=[int(r[k]) for k in ('p1away','away','hidden')]
    if max(away)>=600 and r['status']!='cleared':print('-',title(r['id']),r['test'],'ended with',', '.join(label+' '+str(v)+' ticks' for v,label in zip(away,['P1 away','P2 away','P2 hidden outside return']) if v>=600))
for r in data:
    if r.get('fallback'):print('-',title(r['id']),r['test'],'recovery timeout',r['fallback'])
if any(r.get('ending') for r in data):
    print('\n## Ending follow-through with neutral controls\n')
    for r in data:
        if r.get('ending'):
            print('-',title(r['id']),r['test'],r['afterExit'],'further passes, last mode',r['ending'].split('>')[-1])
    print('\nThe limit is 18,000 passes after the exit. A handoff to the ending does not certify the credits or title return.')
print('\n## Reading the results\n')
for m in modes: print('-',m,', '.join(str(n)+' '+k for k,n in collections.Counter(r['status'] for r in data if r['test']==m).items()))
print("""
Only a solo exit admits co-op attempts. “Not proven” means no qualifying control, so this pass makes no co-op judgement. The second column counts VBlank-only rows actually serviced. A dash means the input is an engine route with no associated native clock recording. No clock was borrowed from another run.

Each row starts from a fresh act. Only P1 buttons are replayed. Copy follows six passes behind. Idle supplies no buttons. Optional seed uses 1750 and changes inputs every 17 passes. P2 uses Tails in S2 and S3&K except Emerald Hill 2, and a second Sonic elsewhere. A direct Doomsday start grants no emeralds, so an ineligible wing sits out the flight. SSZ2 starts with Knuckles. CD uses present and bad-future boss starts. A star marks a split estimated from a joined recording, an incoming route or a conditional start. These are probes, not verified inlet movies.

Cleared means a handoff or ending was observed. Blocked means this attempt did not show an exit. Tape means the recorded inputs and 800 extra neutral passes ran out. Cap cuts the longest attempts at 33,000. Stationary flags 1,200 passes within a small box despite movement inputs. A life spent ends the attempt after a short restart window. A changed mode stops sampling. No special stage gameplay is tested. A long return can reflect a scripted sequence or a lack of safe floor. Neither a stopped movie nor a first difference proves a co-op bug.

Numbers after @ count host passes. After / comes the first P1 position, speed or movement-state difference from solo, if observed before the control stopped. The detailed rows also give coordinates, first changes in rings and camera, boss and result flags, first damage, water, object and script time, and ridden object classes. A zero event means unobserved. Recovery timeouts give both the pass and the world tick. The last column lists selected exposures across attempts, not clearance of that mechanic.
""")
prev=''
for id,g,z,a,hero,kind,source,count,clock in cases:
    if g!=prev:
        print('\n## '+dict(s1='Sonic 1',s2='Sonic 2',s3k='Sonic 3 & Knuckles',scd='Sonic CD')[g]+'\n')
        print('| Act | Holds | '+' | '.join(modes)+' | Observed |')
        print('|---'*(3+len(modes))+'|')
        prev=g
    rows=[runs.get((id,m)) for m in modes]
    measured=[r for r in rows if r is not None]
    seen=[label for k,label in zip(['boss','wet','ride','script','results'],['boss','water','ride','control lock','results']) if any(int(r[k]) for r in measured)]
    if any('onveyor' in r['rides'] or 'Belt' in r['rides'] for r in measured):seen.append('belt')
    print('| '+title(id)+(' ★' if kind!='recorded' else '')+' | '+(rows[0]['holds'] if clock=='clock' else '–')+' | '+' | '.join(map(cell,rows))+' | '+', '.join(seen)+' |')
