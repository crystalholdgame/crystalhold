/* Crystalhold – level 1 is a guided lesson ("coach").
   A pointing hand and a short speech bubble walk the player through: build a tower, what every tower is for,
   build a second tower, upgrade, start a wave, move the hero, use a hero power. The game waits for the player
   (no monsters come before "Start wave"), so there is no time pressure. Runs every time level 1 is played;
   after the first time it first asks if the player wants the lesson again. Skip is always available. */
(function(){
var C={on:false,s:0,t0:0,plot:null,plot2:null,lastS:-1,wait:0,card:false};
var FULL=['plot','archer','towers','plot2','cannon','upgSel','upgBtn','wave','hero','skill','done'];
var MINI=['mPlot','mPick','mWave','mDone'];
var SQ=['sqPick','sqRoad','sqWave'];
var STEPS=FULL;
function el(id){return document.getElementById(id);}
function layer(){var l=el('coach');if(!l){l=document.createElement('div');l.id='coach';
  l.innerHTML='<div class="c-hand" hidden></div><div class="c-ring" hidden></div><div class="c-bub" hidden><div class="c-txt"></div><div class="c-btns"></div></div>';
  (el('stage')||document.body).appendChild(l);}return l;}
function stageRect(){var s=el('stage');return s?s.getBoundingClientRect():{left:0,top:0,width:innerWidth,height:innerHeight};}
/* screen position (stage pixels) of a world point or of a DOM element */
function wpt(x,y){try{var p=proj(x,.35,y);return [p[0],p[1]];}catch(e){return null;}}
function dpt(q){var e=typeof q==='string'?document.querySelector(q):q;if(!e||e.offsetParent===null)return null;var r=e.getBoundingClientRect(),s=stageRect();if(!r.width)return null;return [r.left-s.left+r.width/2,r.top-s.top+r.height/2,r.width,r.height];}
function farPlot(){if(!G||!G.plots)return null;var best=null,bv=-1;G.plots.forEach(function(p){if(G.tmap[p.r*COLS+p.c])return;var q=plotXY(p.c,p.r),d=1e9;try{(G.paths||[G.path]).forEach(function(P){d=Math.min(d,pathDist(q.x,q.y,P.P));});}catch(e){d=0;}if(d>bv&&d<3.2){bv=d;best=p;}});return best||freePlot();}
function freePlot(avoid){if(!G||!G.plots)return null;var best=null,bd=1e9,mid=null;try{var P=G.path;mid=pos0(P,P.total*.42);}catch(e){}
  G.plots.forEach(function(p){if(G.tmap[p.r*COLS+p.c])return;if(avoid&&avoid.c===p.c&&avoid.r===p.r)return;var q=plotXY(p.c,p.r);var d=mid?Math.hypot(q.x-mid.x,q.y-mid.y):0;if(avoid){var a=plotXY(avoid.c,avoid.r);if(Math.hypot(q.x-a.x,q.y-a.y)<1.6)d+=3;}if(d<bd){bd=d;best=p;}});return best;}
/* a road spot that is really on screen (portrait zooms in, so a fixed fraction of the path can be off-screen) */
function roadPt(){try{var P=G.path,s=stageRect(),best=null,bd=1e9;for(var f=.06;f<=.94;f+=.03){var m=pos0(P,P.total*f),q=wpt(m.x,m.y);if(!q)continue;if(q[0]<s.width*.14||q[0]>s.width*.86||q[1]<s.height*.24||q[1]>s.height*.66)continue;var d=Math.abs(q[0]-s.width/2)+Math.abs(q[1]-s.height*.45);if(d<bd){bd=d;best=q;}}return best;}catch(e){return null;}}
function say(html,btns){var l=layer(),b=l.querySelector('.c-bub');b.querySelector('.c-txt').innerHTML=html;var bx=b.querySelector('.c-btns');bx.innerHTML='';
  (btns||[]).forEach(function(x){var k=document.createElement('button');k.textContent=x[0];if(x[2])k.className='pri';k.onclick=function(ev){ev.stopPropagation();x[1]();};bx.appendChild(k);});
  if(!btns||!btns.some(function(x){return x[3];})){var sk=document.createElement('button');sk.className='skip';sk.textContent=t('cSkip');sk.onclick=function(ev){ev.stopPropagation();stop(false);};bx.appendChild(sk);}
  b.hidden=false;}
function point(p){var l=layer(),h=l.querySelector('.c-hand'),r=l.querySelector('.c-ring'),b=l.querySelector('.c-bub');
  if(!p){h.hidden=true;r.hidden=true;b.classList.remove('low');return;}
  var s=stageRect(),down=p[1]>s.height*.55;h.textContent=down?'👇':'👆';h.hidden=false;r.hidden=false;
  h.style.left=p[0]+'px';h.style.top=(down?p[1]-(p[3]?p[3]/2:14)-6:p[1]+(p[3]?p[3]/2:14)+6)+'px';h.classList.toggle('down',down);
  r.style.left=p[0]+'px';r.style.top=p[1]+'px';
  /* keep the bubble away from what it points at */
  b.classList.toggle('low',p[1]<s.height*.42);}
function go(i){C.s=i;C.t0=performance.now();C.lastS=-1;}
function stop(done){C.on=false;C.card=false;var l=el('coach');if(l)l.remove();
  if(G&&G.paused&&C.paused){G.paused=false;C.paused=false;}
  if(done){if(C.lv===0)S.tutDone=1;else{S.tutL=S.tutL||{};S.tutL[C.lv]=1;}}if(C.lv===9)S.sqTut=0;try{save();}catch(e){}}
var LESSON={1:'frost',2:'lightning',3:'ballista',4:'mortar'};
window.coachStart=function(){if(!G||G.demo||(G.L>5&&G.L!==9))return;var L=G.L;S.tutL=S.tutL||{};
  /* level 10: the squad lesson runs once, only right after the player bought the Elite Squad in the guided shop visit */
  if(L===9&&(!S.sqTut||S.tutL[9]||!(S.inv&&S.inv.squad>0)))return;
  if(L===0){S.seenTut=true;S.seenTw=S.seenTw||{};TORDER.forEach(function(k){S.seenTw[k]=1;});}
  try{save();}catch(e){}try{showHint(null);}catch(e){}
  C.on=true;C.skillUsed=false;C.plot=null;C.plot2=null;C.paused=false;C.lv=L;C.tw=LESSON[L]||null;layer();
  STEPS=L===0?FULL:L===5?['mix']:L===9?SQ:MINI;go(0);
  var seen=L===0?S.tutDone:S.tutL[L];
  if(seen&&L!==5){C.wait=1;say('<b>🎓 '+t('cTitle')+'</b>'+t(L===0?'cAgain':'cAgainL'),[[t('cYes'),function(){C.wait=0;go(0);},1,1],[t('cNo'),function(){stop(false);},0,1]]);point(null);}
  else if(seen&&L===5){stop(false);}
  else C.wait=0;};
window.coachActive=function(){return C.on;};
document.addEventListener('click',function(ev){if(C.on&&ev.target&&ev.target.closest&&ev.target.closest('#skills .skill'))C.skillUsed=true;},true);
function towersCard(){C.card=true;point(null);var rows=TORDER.map(function(k){var D=TOWERS[k],tc=(window.TCOL&&TCOL[k])||['#888',''];
    return '<div class="c-tw"><img src="'+(TICON[k+'1']||'')+'" alt=""><div><b style="color:'+tc[0]+'">'+tc[1]+' '+tx(D.name)+'</b><span>'+tx(D.desc)+'</span></div></div>';}).join('');
  say('<b>'+t('cTowersT')+'</b><div class="c-tws">'+rows+'</div>',[[t('cOk'),function(){C.card=false;go(STEPS.indexOf('plot2'));},1]]);}
function tick(){document.body.classList.toggle('coaching',C.on);if(!C.on)return;if(!G||G.demo||G.L!==C.lv||G.over){if(!G||G.L!==C.lv||G.demo)stop(false);return;}
  if(C.wait||C.card)return;
  var st=STEPS[C.s],now=performance.now(),p=null,txt=null;
  switch(st){
    case 'plot':if(G.towers.length>=1){go(2);return;}if(G.buildCell){go(1);return;}C.plot=C.plot||freePlot();if(C.plot){var q=plotXY(C.plot.c,C.plot.r);p=wpt(q.x,q.y);}txt=t('cPlot');break;
    case 'archer':if(G.towers.length>=1){go(2);return;}if(!G.buildCell){go(0);return;}p=dpt('#ring .ring-b[data-type="archer"]');txt=t('cArcher');break;
    case 'towers':towersCard();return;
    case 'plot2':if(G.towers.length>=2){go(STEPS.indexOf('upgSel'));return;}if(G.buildCell){go(STEPS.indexOf('cannon'));return;}C.plot2=C.plot2||freePlot(G.towers[0]&&{c:G.towers[0].c,r:G.towers[0].r});if(C.plot2){var q2=plotXY(C.plot2.c,C.plot2.r);p=wpt(q2.x,q2.y);}txt=t('cCannon');break;
    case 'cannon':if(G.towers.length>=2){go(STEPS.indexOf('upgSel'));return;}if(!G.buildCell){go(STEPS.indexOf('plot2'));return;}p=dpt('#ring .ring-b[data-type="cannon"]');txt=t('cCannonPick');break;
    case 'upgSel':if(G.towers.some(function(w){return w.lvl>0;})){go(STEPS.indexOf('wave'));return;}if(G.selected){go(STEPS.indexOf('upgBtn'));return;}var w0=G.towers[0];if(w0)p=wpt(w0.x,w0.y);txt=t('cUpg');break;
    case 'upgBtn':if(G.towers.some(function(w){return w.lvl>0;})){closeSheets();go(STEPS.indexOf('wave'));return;}if(!G.selected){go(STEPS.indexOf('upgSel'));return;}p=dpt('#ring .ring-b.up');txt=t('cUpgBtn');break;
    case 'wave':if(G.wave>=1){go(STEPS.indexOf('hero'));return;}p=dpt('#waveBtn');txt=t('cWave');break;
    case 'hero':{var h=G.hero;if(C.lastS!==C.s){C.hx=h.rx;C.hy=h.ry;}if((h.rx!==C.hx||h.ry!==C.hy)||now-C.t0>12000){go(STEPS.indexOf('skill'));return;}
      try{var P=G.path,m=pos0(P,P.total*.3);p=wpt(m.x,m.y);}catch(e){}txt=t('cHero');break;}
    case 'skill':{var used=C.skillUsed;var rd=document.querySelector('#skills .skill.ready');if(used||now-C.t0>15000){go(STEPS.indexOf('done'));return;}if(!rd){if(now-C.t0>4000){go(STEPS.indexOf('done'));return;}}p=rd?dpt(rd):null;txt=t('cSkill');break;}
    case 'mPlot':{var k=C.tw;if(G.towers.some(function(w){return w.type===k;})){go(2);return;}if(G.buildCell){go(1);return;}
      C.plot=C.plot&&!G.tmap[C.plot.r*COLS+C.plot.c]?C.plot:(k==='mortar'?farPlot():freePlot());if(C.plot){var qm=plotXY(C.plot.c,C.plot.r);p=wpt(qm.x,qm.y);}
      txt='<b>🎓 '+t('cNewT')+'</b>'+t('cW_'+k)+' '+t('cTapSpot');break;}
    case 'mPick':{var k2=C.tw;if(G.towers.some(function(w){return w.type===k2;})){go(2);return;}if(!G.buildCell){go(0);return;}p=dpt('#ring .ring-b[data-type="'+k2+'"]');txt=t('cPick_'+k2);break;}
    case 'mWave':if(G.wave>=1){go(3);return;}p=dpt('#waveBtn');txt=t('cBuilt_'+C.tw);break;
    case 'mDone':if(C.lastS!==C.s){point(null);say(t('cGo'),[[t('cOk'),function(){stop(true);},1,1]]);C.lastS=C.s;setTimeout(function(){if(C.on&&STEPS[C.s]==='mDone')stop(true);},6000);}return;
    case 'sqPick':if(G.targeting==='squad'){go(STEPS.indexOf('sqRoad'));return;}if(sqAlive()>0){go(STEPS.indexOf('sqWave'));return;}p=dpt('#itemBar .item-btn[data-id="squad"]');txt=t('cSqPick');break;
    case 'sqRoad':if(sqAlive()>0){go(STEPS.indexOf('sqWave'));return;}if(G.targeting!=='squad'){go(STEPS.indexOf('sqPick'));return;}p=roadPt();if(!p){try{var P9=G.path,m9=pos0(P9,P9.total*.3);p=wpt(m9.x,m9.y);}catch(e){}}txt=t('cSqRoad');break;
    case 'sqWave':if(G.wave>=1){stop(true);return;}p=dpt('#waveBtn');txt=t('cSqWave');break;
    case 'mix':if(C.lastS!==C.s){point(null);say('<b>🎓 '+t('cMixT')+'</b>'+t('cMix'),[[t('cOk'),function(){stop(true);},1,1]]);C.lastS=C.s;}return;
    case 'done':if(C.lastS!==C.s){point(null);say('<b>🎉 '+t('cReady')+'</b>'+t('cDone'),[[t('cOk'),function(){stop(true);},1,1]]);C.lastS=C.s;setTimeout(function(){if(C.on&&STEPS[C.s]==='done')stop(true);},9000);}return;
  }
  if(C.lastS!==C.s){say(txt);C.lastS=C.s;}
  point(p);
}
setInterval(tick,120);
})();
