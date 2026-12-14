# 백업 파일에서 '남에게 전할 가게 정보'만 뽑아 index.html에 넣음
# 사용: python3 -I make_shared.py 새백업.json [예전백업.json ...]
import json,sys
F=['name','type','menu','menuDate','info','group']
def canon(v):
    if isinstance(v,dict): v={k:x for k,x in sorted(v.items()) if x not in ('',None,[])}
    return json.dumps(v,ensure_ascii=False,separators=(',',':'))
def load(p):
    b=json.load(open(p,encoding='utf-8')); assert b['app']=='tomato-dessert'; return b['data']
d=load(sys.argv[1]); gone=set(d.get('_removed',[]))|set(d.get('_purged',[]))
ids=[k for k in d if not k.startswith('_') and k not in gone]
added=[a for a in d.get('_added',[]) if a['id'] not in gone]
ids=list(dict.fromkeys(ids+[a['id'] for a in added]))
shops={}
for i in ids:
    x=d.get(i,{}); s={f:x[f] for f in F if x.get(f) is not None}
    shops[i]=s
old={}
for p in sys.argv[2:]:
    o=load(p)
    for i,s in shops.items():
        for f,v in s.items():
            w=o.get(i,{}).get(f)
            if w is not None and canon(w)!=canon(v):
                L=old.setdefault(i,{}).setdefault(f,[])
                if canon(w) not in L: L.append(canon(w))
memo={a['id']:d[a['id']]['memo'] for a in added if d.get(a['id'],{}).get('memo','').strip()}  # 메모는 새로 생기는 가게에만
out=json.dumps({'added':added,'shops':shops,'old':old,'memo':memo},ensure_ascii=False,separators=(',',':')).replace('<','\\u003c').replace('\u2028','\\u2028').replace('\u2029','\\u2029')
p='/home/claude/apk/assets/index.html'; h=open(p,encoding='utf-8').read()
a,b='/*SHARED*/','/*ENDSHARED*/'; i=h.index(a)+len(a); j=h.index(b)
open(p,'w',encoding='utf-8').write(h[:i]+out+h[j:])
print('가게',len(shops),'직접 등록',len(added),'담긴 칸',sorted({f for s in shops.values() for f in s}))
for i,m in memo.items(): print(' 메모:',shops[i].get('name') or next(a['q'] for a in added if a['id']==i),'|',m)
