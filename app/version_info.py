# 새 index.html을 마지막으로 올린 것과 비교해 version.json을 씀: version_info.py <저장소> <새 버전>
import sys,json,re,hashlib,subprocess
R,V=sys.argv[1],int(sys.argv[2])
git=lambda f:subprocess.run(['git','-C',R,'show','HEAD:'+f],capture_output=True,check=True).stdout.decode()
new=open(R+'/index.html','rb').read()
def split(page):
    a=page.index('/*SHARED*/');b=page.index('/*ENDSHARED*/')
    return re.sub(r'/\*PAGE\*/\d+;','/*PAGE*/;',page[:a]+page[b:]),page[a:b]
old=json.loads(git('version.json'));oc,os_=split(git('index.html'));nc,ns=split(new.decode())
# 처음 한 번: 앱은 v197, 가게 정보는 v192에서 마지막으로 바뀜
app=V if oc!=nc else old.get('app',197)
shop=V if os_!=ns else old.get('shop',192)
open(R+'/version.json','w').write('{"v": %d, "sha256": "%s", "app": %d, "shop": %d}\n'%(V,hashlib.sha256(new).hexdigest(),app,shop))
