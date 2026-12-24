(()=>{ if(window.__run) return JSON.stringify(window.__o||{}); if(typeof READY==="undefined"||!READY) return JSON.stringify({wait:1}); window.__run=1;
const o=window.__o={load:Math.round(performance.now()),iw:innerWidth,ih:innerHeight,steps:0,snd:0,vid:0,img:0,bad:[],done:0}; addEventListener("error",e=>o.bad.push("JS "+e.message));
(async()=>{ const z=t=>new Promise(r=>setTimeout(r,t)); S.mode="teams"; S.teams=["Первая","Вторая"]; S.scores=[3,5]; S.started=true; S.r=0; S.i=-1; S.step=0; start(); const t0=performance.now();
 while(S.r<ROUNDS.length){ const p=S.r+":"+S.i+":"+S.step, im=$main.querySelector("img.media"), v=$main.querySelector("video"), a=document.getElementById("pl")&&player&&player.getAttribute("src")?player:null; let ok=0;
  for(let k=0;k<200;k++){ if((!im||im.naturalWidth)&&(!v||(v.currentTime>.1&&v.videoWidth))&&(!a||a.currentTime>.1)){ok=1;break;} await z(100); }
  o.steps++; if(im)o.img++; if(v)o.vid++; if(a)o.snd++; o.pos=p; if(!ok) o.bad.push(p+" не играет rs"+(v||a||{}).readyState+" err"+((v||a||{}).error||{}).code);
  for(const e of document.querySelectorAll("main *,footer *,header *")){ const b=e.getBoundingClientRect(); if(b.width&&(b.right>innerWidth+1||b.left<-1)){ o.bad.push(p+" шире экрана "+e.tagName); break; } }
  if($score.getBoundingClientRect().bottom>innerHeight+1) o.bad.push(p+" счёт за экраном"); next(); await z(30); }
 o.sec=Math.round((performance.now()-t0)/1000); o.done=1; })().catch(e=>{o.bad.push("СБОЙ "+e);o.done=1;}); return JSON.stringify(o); })()
