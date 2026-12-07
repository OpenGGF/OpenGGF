import sys, zipfile
tmpl, inp, out = sys.argv[1:4]
zin = zipfile.ZipFile(tmpl)
log = zin.read('Input Log.txt').decode()
lines = log.splitlines()
head = [l for l in lines if not l.startswith('|') and l != '[/Input]']
p2 = '........'
rows = [l.strip() for l in open(inp) if l.strip()]
body = [f'|{r}|{p2}|' for r in rows]
new = '\n'.join(head + body + ['[/Input]']) + '\n'
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as zo:
    for item in zin.infolist():
        data = new.encode() if item.filename == 'Input Log.txt' else zin.read(item.filename)
        zo.writestr(item, data)
