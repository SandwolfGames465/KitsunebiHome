import glob,re,json,sys,xml.dom.minidom as m
d=json.load(open('assets/remote_profiles.json'))
ids=set(b for v in d['iconSets'].values() for b,t in v['glyphs'].items() if t)
fails=0
for i in sorted(ids):
    f='res/drawable/ri_%s.xml'%i
    try: m.parse(f); t=open(f).read(); assert 'pathData' in t
    except Exception as e: print('FAIL',i,e); fails+=1
print('remote icons',len(ids),'fails',fails); sys.exit(fails>0)
