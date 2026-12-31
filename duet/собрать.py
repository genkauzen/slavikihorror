import os,zipfile,sys,re
R=os.getcwd(); out='duet/slaviki_duet.zip'
top=['CLAUDE.md','README.md','build.gradle','settings.gradle','gradle.properties','gradlew','.gitignore','gradle','src','tz','tools','scenes','blender','libs','pack','drist-cam','drist-cam-api','sound/README.md','sound/sources.tsv','sound/recipes','sound/out']
top+=[f for f in os.listdir('.') if f.endswith('.sh')]+['sound/'+f for f in os.listdir('sound') if f.endswith('.py')]
skip=re.compile(r'(^|/)(\.DS_Store|__pycache__|\.gradle)(/|$)|^drist-cam(-api)?/(build|run)/|^blender/renders/|\.blend1$|^tz/agy-отчеты/|\.log$|^tz/промпт-gemini|не трогай')
import unicodedata
n=lambda s:unicodedata.normalize('NFC',s)
files={}
for t in top:
    if os.path.isfile(t): files[n(t)]=t
    for d,_,fs in os.walk(t):
        for f in fs:
            p=os.path.join(d,f)
            if not skip.search(n(p)): files[n(p)]=p
for d,_,fs in os.walk('duet/кадры'):
    for f in fs: files[n('кадры/'+f)]=os.path.join(d,f)
for f in ('ЗАДАНИЕ.md','ПРАВКИ.md','облако.sh'): files[f]='duet/'+f
for f in os.listdir('build/survey/mods'):
    if f.endswith('.jar'): files[n('облако-моды/'+f)]='build/survey/mods/'+f
if os.path.exists(out): os.remove(out)
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
    for k in sorted(files): z.write(files[k],k)
key=re.compile(rb'nvapi-[\w-]{10}|sk[-_][A-Za-z0-9_-]{20}|xi-api-key["\': ]+\w{20}|ghp_\w{20}|AIza[\w-]{30}|PRIVATE KEY|@gmail\.com')
bad=[k for k,p in files.items() if key.search(open(p,'rb').read())]
src=[n(os.path.join(d,f)) for d,_,fs in os.walk('src') for f in fs if f!='.DS_Store']
print('файлов',len(files),'МБ',round(os.path.getsize(out)/1e6,1),'java',sum(k.endswith('.java') and k.startswith('src/') for k in files))
print('исходники, которых нет в архиве:',[s for s in src if s not in files][:5]); print('подозрение на ключи:',bad)
