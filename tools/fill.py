# Полный квиз для проверки: тестовые отрывки, дополненные до настоящего размера
import re,base64
m={k:open(f'tools/m/a.{k}','rb').read() for k in('jpg','mp3','mp4')}
def f(x):
    k=x[1].rsplit('.',1)[1]; b=m[k]; p=max(8,int(x[2])-len(b)); b+=p.to_bytes(4,'big')+b'free'+bytes(p-8) if k=='mp4' else bytes(p)
    return f'<script type="text/plain" id="{x[1]}">{base64.b64encode(b).decode()}</script>'
s=re.sub(r'<script type="text/plain" id="([^"]+)">@@(\d+)@@</script>',f,open('tools/full.tpl.html',encoding='utf-8').read()); open('web/full.html','w',encoding='utf-8').write(s); print(len(s))
