"""Compose a repair reference: prefix rows from a current-engine track of the composite movie, then
an old-engine track's rows from OLD_START relabelled to start at NEW_START. Scoring target only."""
import sys, gzip, hashlib
prefix_track, old_track, new_start, old_start, movie, out = sys.argv[1:7]
new_start, old_start = int(new_start), int(old_start)
sha = hashlib.sha256(open(movie, 'rb').read()).hexdigest()
def rows(p):
    with gzip.open(p, 'rt') as h:
        lines = h.read().splitlines()
    return lines[0], lines[1], lines[2:]
h1, cols, pre = rows(prefix_track)
_, cols2, old = rows(old_track)
assert cols == cols2
parts = h1.split()
parts[parts.index('movie') + 1] = movie.rsplit('/', 1)[-1]
parts[parts.index('sha256') + 1] = sha
parts[parts.index('engine') + 1] = 'composite'
out_rows = [r for r in pre if int(r.split(',')[0]) < new_start]
assert len(out_rows) == new_start, (len(out_rows), new_start)
n = new_start
for r in old:
    f = r.split(',')
    if int(f[0]) < old_start: continue
    f[0] = str(n); n += 1
    out_rows.append(','.join(f))
with gzip.open(out, 'wt') as h:
    h.write(' '.join(parts) + '\n' + cols + '\n' + '\n'.join(out_rows) + '\n')
print(n, 'rows', file=sys.stderr)
