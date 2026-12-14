# 저장소의 공유 가게 정보를 작업본으로 가져옴
a,b='/*SHARED*/','/*ENDSHARED*/'
read=lambda p:open(p,encoding='utf-8').read()
r=read('/home/claude/tomato-app-shk0320/index.html');p='/home/claude/apk/assets/index.html';h=read(p)
new=r[r.index(a)+len(a):r.index(b)]
open(p,'w',encoding='utf-8').write(h[:h.index(a)+len(a)]+new+h[h.index(b):])
