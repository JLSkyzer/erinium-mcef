(function installMcefNativeLayout(token){
  'use strict';
  if(window.__mcefNativeLayout)window.__mcefNativeLayout.dispose();
  const selector='[data-mcef-native],eri-slot,eri-item,eri-entity,eri-scene',keys=new WeakMap();
  const attrNames=['id','index','uuid','structure','rotate','data-mcef-key'];
  let nextKey=0,revision=0,ack=0,signature='',inflight=false,raf=0,disposed=false,lastMeasure=0,dirty=true;
  const overflow=v=>['hidden','clip','scroll','auto','overlay'].includes(v);
  function axisAligned(style){
    if(style.perspective!=='none'||(style.rotate&&style.rotate!=='none'&&style.rotate!=='0deg')||style.clipPath!=='none')return false;
    if(style.transform==='none')return true;
    try{const m=new DOMMatrixReadOnly(style.transform);return m.is2D&&Math.abs(m.b)<1e-8&&Math.abs(m.c)<1e-8&&m.a>0&&m.d>0;}catch{return false;}
  }
  function bounds(el){
    const r=el.getBoundingClientRect();if(!(r.width>0&&r.height>0))return null;
    let x=Math.max(0,r.left),y=Math.max(0,r.top),right=Math.min(innerWidth,r.right),bottom=Math.min(innerHeight,r.bottom);
    for(let n=el;n;n=n.parentElement){
      const s=getComputedStyle(n);
      if(s.display==='none'||s.visibility!=='visible'||Number(s.opacity)===0||!axisAligned(s))return null;
      if(n===el||n===document.documentElement||n===document.body)continue; // Root/body geometry represents the viewport, not a nested scrolling box.
      const ox=overflow(s.overflowX),oy=overflow(s.overflowY);if(!ox&&!oy)continue;
      const p=n.getBoundingClientRect(),sx=n.offsetWidth?p.width/n.offsetWidth:1,sy=n.offsetHeight?p.height/n.offsetHeight:1;
      const l=p.left+n.clientLeft*sx,t=p.top+n.clientTop*sy;
      if(ox){x=Math.max(x,l);right=Math.min(right,l+n.clientWidth*sx);}
      if(oy){y=Math.max(y,t);bottom=Math.min(bottom,t+n.clientHeight*sy);}
    }
    if(right<=x||bottom<=y)return null;
    return {bounds:[r.x,r.y,r.width,r.height],clip:[x,y,right-x,bottom-y]};
  }
  function measure(){
    const elements=[];let seen=0,truncated=false;
    for(const el of document.querySelectorAll(selector)){
      if(++seen>512||elements.length===96){truncated=true;break;}
      const geometry=bounds(el);if(!geometry)continue;
      if(!keys.has(el))keys.set(el,'native-'+(++nextKey));
      const attributes={};for(const k of attrNames)if(el.hasAttribute(k))attributes[k]=el.getAttribute(k).slice(0,256);
      elements.push({key:keys.get(el),kind:(el.getAttribute('data-mcef-native')||el.localName).slice(0,48),layer:el.dataset.mcefLayer==='front'?'FRONT':'BEHIND',...geometry,interactive:el.dataset.mcefInteractive==='true',attributes});
    }
    const data={viewportWidth:innerWidth,viewportHeight:innerHeight,elements,truncated};while(JSON.stringify(data).length>55000&&elements.length){elements.pop();data.truncated=true;}return data;
  }
  function query(data,success,failure){
    if(typeof window.cefQuery!=='function'){failure();return;}
    try{window.cefQuery({request:'mcef.native-layout:'+JSON.stringify({token,...data}),persistent:false,onSuccess:success,onFailure:failure});}catch{failure();}
  }
  // One snapshot in flight. Comparing complete geometry coalesces scroll, resize, animation and DOM changes.
  function mark(){dirty=true;}
  const mutations=new MutationObserver(mark);mutations.observe(document.documentElement,{subtree:true,childList:true,attributes:true,characterData:true});window.addEventListener("scroll",mark,true);window.addEventListener("resize",mark);const resize=new ResizeObserver(mark);resize.observe(document.documentElement);
  function tick(now){
    if(disposed)return;
    if(!inflight&&now-lastMeasure>=33&&(dirty||now-lastMeasure>=250||document.getAnimations().some(a=>a.playState==="running"))){lastMeasure=now;dirty=false;
      const data=measure(),serialized=JSON.stringify(data);
      if(serialized!==signature){
        const seq=++revision;signature=serialized;inflight=true;
        query({type:'layout',revision:seq,...data},()=>{ack=seq;inflight=false;},()=>{signature='';inflight=false;dirty=true;});
      }
    }
    raf=requestAnimationFrame(tick);
  }
  function down(event){
    const el=event.target instanceof Element?event.target.closest(selector):null;
    if(!el||el.dataset.mcefInteractive!=='true'||el.dataset.mcefLayer==='front'||!keys.has(el)||!ack||inflight||event.button<0||event.button>2)return;
    // Do not dispatch using a hit map that has changed since Java accepted it.
    if(JSON.stringify(measure())!==signature)return;
    const p=bounds(el);if(!p)return;const [x,y,w,h]=p.clip;
    if(event.clientX<x||event.clientY<y||event.clientX>=x+w||event.clientY>=y+h)return;
    query({type:'press',revision:ack,key:keys.get(el),x:event.clientX,y:event.clientY,button:event.button},()=>{},()=>{});
  }
  document.addEventListener('pointerdown',down,true);
  window.__mcefNativeLayout={refresh(){signature="";dirty=true;},dispose(){disposed=true;cancelAnimationFrame(raf);document.removeEventListener('pointerdown',down,true);window.removeEventListener("scroll",mark,true);window.removeEventListener("resize",mark);resize.disconnect();mutations.disconnect();}};
  raf=requestAnimationFrame(tick);
})(__MCEF_NATIVE_TOKEN__);
