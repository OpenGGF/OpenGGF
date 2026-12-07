"""Write a RouteTrackRecorder-format track from the native harness DATA rows (solo or pair)."""
import sys, gzip, hashlib
log, movie, out, entry_row, pair = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), sys.argv[5] == 'pair'
sha = hashlib.sha256(open(movie, 'rb').read()).hexdigest()
cols = "row,x,y,epoch,dead,xsub,ysub,xvel,yvel,gvel,air,roll,p2x,p2y,p2xsub,p2ysub,p2xvel,p2yvel,p2gvel,p2air,p2roll"
seen = {}
for line in open(log):
    if not line.startswith('DATA '): continue
    v = [int(x) for x in line[5:].split(',')]
    seen[v[0]] = v
lines = []
for r in sorted(seen):
    v = seen[r]
    def s(x): return x - 0x10000 if x & 0x8000 else x
    p = v[6:17]; q = v[17:28]
    one = [p[0], p[1]]
    st = [p[2], p[3], p[4], p[5], p[6], p[7], p[8]]
    row = [r, p[0], p[1], 1 if r >= entry_row else 0, 0] + st
    row += ([q[0], q[1], q[2], q[3], q[4], q[5], q[6], q[7], q[8]] if pair else [''] * 9)
    lines.append(','.join(map(str, row)))
with gzip.open(out, 'wt') as h:
    h.write(f"# engine native movie {movie.rsplit('/',1)[-1]} sha256 {sha} zone 7 width 320 roster x vint 0\n{cols}\n" + '\n'.join(lines) + '\n')
