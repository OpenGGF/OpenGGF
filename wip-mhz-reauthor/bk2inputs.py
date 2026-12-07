import sys, zipfile
z = zipfile.ZipFile(sys.argv[1]); log = z.read('Input Log.txt').decode()
rows = [l.split('|')[1] for l in log.splitlines() if l.startswith('|')]
open(sys.argv[2], 'w').write('\n'.join(rows) + '\n')
print(len(rows), file=sys.stderr)
