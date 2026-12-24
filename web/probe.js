(()=>{ try{ const v=document.querySelector("#main video"), im=document.querySelector("#main img"), W=[];
 for(const e of document.querySelectorAll("main *,footer *,header *")){ const b=e.getBoundingClientRect(); if(b.width&&(b.right>innerWidth+1||b.left<-1)) W.push(e.tagName+"."+e.className); }
 const B=[], M=document.getElementById("menu"), on=M.classList.contains("on"), mr=document.getElementById("main").getBoundingClientRect();
 for(const e of document.querySelectorAll(on?"#menu button":"#main button,#main .mode,#score button,#menuBtn")){ const b=e.getBoundingClientRect(); if(b.width&&!e.disabled) B.push({t:e.textContent.trim().slice(0,40),x:b.x+b.width/2,y:b.y+b.height/2,under:!on&&e.closest("#main")&&b.bottom>mr.bottom+1?1:0}); }
 return JSON.stringify({btn:B,r:S.r,i:S.i,step:S.step,started:S.started,scores:S.scores.join(","),
  snd:player&&player.getAttribute("src")?player.currentTime:-1, sndErr:player&&player.error&&player.getAttribute("src")?player.error.code:0,
  vid:v?v.currentTime:-1, vidErr:v&&v.error?v.error.code:0, vw:v?v.videoWidth:0, vp:v?v.paused:true, fs:!!(v&&v.webkitDisplayingFullscreen),
  img:im?im.naturalWidth:0, timer:document.getElementById("qtimer").textContent, resume:!!document.getElementById("resume"),
  wide:W.slice(0,4).join(" "), foot:Math.round(document.getElementById("score").getBoundingClientRect().bottom), iw:innerWidth, ih:innerHeight}); }catch(e){ return JSON.stringify({err:String(e)}); } })()
