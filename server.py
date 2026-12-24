# Отдаёт квиз симулятору для Safari и записывает состояние страницы
import http.server,os,threading
P=open('web/probe.js',encoding='utf-8').read()
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def do_GET(s):
        n=s.path.split('?')[0].strip('/')
        if n not in('old.html','new.html','media.html'): s.send_response(404); s.send_header('Content-Length','0'); s.end_headers(); return
        b=open('web/'+n,encoding='utf-8').read()+'<script>(async()=>{for(;;){const c=new AbortController(),t=setTimeout(()=>c.abort(),4000);try{await fetch("/p",{method:"POST",signal:c.signal,body:'+('JSON.stringify(o)' if n=='media.html' else P.strip().rstrip(';'))+'})}catch(e){}clearTimeout(t);await new Promise(r=>setTimeout(r,400))}})()</script>'; b=b.encode()
        s.send_response(200); s.send_header('Content-Type','text/html; charset=utf-8'); s.send_header('Content-Length',str(len(b))); s.end_headers(); s.wfile.write(b)
    def do_POST(s):
        b=s.rfile.read(int(s.headers['Content-Length'])); t='/tmp/quiz_probe.%d'%threading.get_ident(); open(t,'wb').write(b)
        os.replace(t,'/tmp/quiz_probe.json'); s.send_response(204); s.end_headers()
    def log_message(s,*a): pass
http.server.ThreadingHTTPServer.request_queue_size=64
http.server.ThreadingHTTPServer(('127.0.0.1',8123),H).serve_forever()
