/* Crystalhold – leaderboard, level points and the store-review prompt.
   Points per level: base(L) x2 on Hard x lives kept (max 100%) x speed bonus (up to +30%, calling waves early)
   x shop items (-10% each). The best result per level counts. Scores go to Firestore through the
   app's native side (anonymous sign-in + App Check); the server rules check every result. */
(function(){
'use strict';
var LB_SPEED=.3,LB_ITEM=.1;
function lbBase(L){return 50+10*L;}
function lbMax(L,hard){return Math.floor(lbBase(L)*(hard?2:1)*(1+LB_SPEED));}
window.lbMax=lbMax;

/* ---------- names: adjective + noun + number, in the language of the player's country ---------- */
// The order of the words never changes (names are stored as indexes). Add new words only at the end.
var W={
 en:{a:['Brave','Frost','Storm','Iron','Shadow','Golden','Fire','Swift','Mighty','Silver','Wild','Royal','Crystal','Thunder','Night','Stone'],n:['Knight','Dragon','Archer','Wolf','Mage','Titan','Guardian','Hunter','Lion','Falcon','Warrior','King','Giant','Ranger','Eagle','Bear'],o:'an'},
 ar:{a:['الشجاع','الجليدي','العاصف','الحديدي','الغامض','الذهبي','الناري','السريع','القوي','الفضي','البري','الملكي','البلوري','الرعدي','الليلي','الصخري'],n:['الفارس','التنين','الرامي','الذئب','الساحر','العملاق','الحارس','الصياد','الأسد','الصقر','المحارب','الملك','الجبار','الكشاف','النسر','الدب'],o:'n_a'},
 es:{a:['Valiente','DeHielo','DeTormenta','DeHierro','Sombrío','Dorado','DeFuego','Veloz','Poderoso','Plateado','Salvaje','Real','DeCristal','DelTrueno','Nocturno','DePiedra'],n:['Caballero','Dragón','Arquero','Lobo','Mago','Titán','Guardián','Cazador','León','Halcón','Guerrero','Rey','Gigante','Explorador','Cóndor','Oso'],o:'na'},
 pt:{a:['Valente','DeGelo','DaTempestade','DeFerro','Sombrio','Dourado','DeFogo','Veloz','Poderoso','Prateado','Selvagem','Real','DeCristal','DoTrovão','Noturno','DePedra'],n:['Cavaleiro','Dragão','Arqueiro','Lobo','Mago','Titã','Guardião','Caçador','Leão','Falcão','Guerreiro','Rei','Gigante','Patrulheiro','Condor','Urso'],o:'na'},
 fr:{a:['Brave','DeGivre','DeTempête','DeFer','Sombre','Doré','DeFeu','Rapide','Puissant','Argenté','Sauvage','Royal','DeCristal','DuTonnerre','Nocturne','DePierre'],n:['Chevalier','Dragon','Archer','Loup','Mage','Titan','Gardien','Chasseur','Lion','Faucon','Guerrier','Roi','Géant','Rôdeur','Aigle','Ours'],o:'na'},
 de:{a:['Tapferer','Frost','Sturm','Eisen','Schatten','Gold','Feuer','Schneller','Mächtiger','Silber','Wilder','Königlicher','Kristall','Donner','Nacht','Stein'],n:['Ritter','Drache','Schütze','Wolf','Magier','Titan','Wächter','Jäger','Löwe','Falke','Krieger','König','Riese','Späher','Adler','Bär'],o:'an'},
 it:{a:['Coraggioso','DiGhiaccio','DellaTempesta','DiFerro','Oscuro','Dorato','DiFuoco','Veloce','Potente','Argentato','Selvaggio','Reale','DiCristallo','DelTuono','Notturno','DiPietra'],n:['Cavaliere','Drago','Arciere','Lupo','Mago','Titano','Guardiano','Cacciatore','Leone','Falco','Guerriero','Re','Gigante','Ramingo','Grifone','Orso'],o:'na'},
 no:{a:['Modig','Frost','Storm','Jern','Skygge','Gull','Ild','Rask','Mektig','Sølv','Vill','Kongelig','Krystall','Torden','Natt','Stein'],n:['Ridder','Drage','Bueskytter','Ulv','Magiker','Titan','Vokter','Jeger','Løve','Falk','Kriger','Konge','Kjempe','Speider','Ørn','Bjørn'],o:'an'},
 sv:{a:['Modig','Frost','Storm','Järn','Skugg','Guld','Eld','Snabb','Mäktig','Silver','Vild','Kunglig','Kristall','Åsk','Natt','Sten'],n:['Riddare','Drake','Bågskytt','Varg','Magiker','Titan','Väktare','Jägare','Lejon','Falk','Krigare','Kung','Jätte','Spejare','Örn','Björn'],o:'an'},
 nl:{a:['Dappere','IJs','Storm','IJzeren','Schaduw','Gouden','Vuur','Snelle','Machtige','Zilveren','Wilde','Koninklijke','Kristal','Donder','Nacht','Stenen'],n:['Ridder','Draak','Boogschutter','Wolf','Magiër','Titaan','Wachter','Jager','Leeuw','Valk','Krijger','Koning','Reus','Verkenner','Arend','Beer'],o:'an'},
 tr:{a:['Cesur','Buz','Fırtına','Demir','Gölge','Altın','Ateş','Hızlı','Güçlü','Gümüş','Vahşi','Kraliyet','Kristal','Yıldırım','Gece','Taş'],n:['Şövalye','Ejder','Okçu','Kurt','Büyücü','Titan','Muhafız','Avcı','Aslan','Şahin','Savaşçı','Kral','Dev','İzci','Kartal','Ayı'],o:'an'},
 id:{a:['Berani','Es','Badai','Besi','Bayangan','Emas','Api','Cepat','Perkasa','Perak','Liar','Agung','Kristal','Petir','Malam','Batu'],n:['Ksatria','Naga','Pemanah','Serigala','Penyihir','Titan','Penjaga','Pemburu','Singa','Rajawali','Pejuang','Raja','Raksasa','Penjelajah','Garuda','Beruang'],o:'na'},
 pl:{a:['Dzielny','Mroźny','Burzowy','Żelazny','Mroczny','Złoty','Ognisty','Szybki','Potężny','Srebrny','Dziki','Królewski','Kryształowy','Gromowy','Nocny','Kamienny'],n:['Rycerz','Smok','Łucznik','Wilk','Mag','Tytan','Strażnik','Łowca','Lew','Sokół','Wojownik','Król','Olbrzym','Zwiadowca','Orzeł','Niedźwiedź'],o:'an'}
};
var LANGS=Object.keys(W);
var CC_LANG={};
function cl(list,l){list.split(' ').forEach(function(c){CC_LANG[c]=l;});}
cl('SA AE EG IQ JO KW QA BH OM YE SY LB PS LY TN DZ MA SD MR','ar');
cl('ES MX AR CO CL PE VE EC GT CU BO DO HN PY SV NI CR PA UY PR GQ','es');
cl('BR PT AO MZ CV GW ST TL','pt');
cl('FR SN CI CM ML BF NE TD CD CG MG HT LU MC GA BJ TG GN BI RW DJ','fr');
cl('DE AT CH LI','de');cl('IT SM VA','it');cl('NO','no');cl('SE','sv');cl('NL BE SR','nl');cl('TR','tr');cl('ID','id');cl('PL','pl');

function nameText(n){if(!n||n.length<4)return '—';var w=W[n[3]]||W.en;var a=w.a[n[0]]||w.a[0],b=w.n[n[1]]||w.n[0];
  if(w.o==='n_a')return b+'_'+a+n[2];if(w.o==='na')return b+a+n[2];return a+b+n[2];}
function newName(lang){var w=W[lang]||W.en;return [Math.floor(Math.random()*w.a.length),Math.floor(Math.random()*w.n.length),1+Math.floor(Math.random()*99),W[lang]?lang:'en'];}
function myCountry(){var c='';try{if(window.AndroidApp&&AndroidApp.country){c=String(AndroidApp.country()||'').toUpperCase();if(/^[A-Z]{2}$/.test(c))return c;c='';}var ls=(navigator.languages&&navigator.languages.length?navigator.languages:[navigator.language||'']);
  for(var i=0;i<ls.length&&!c;i++){var m=/[-_]([A-Za-z]{2})\b/.exec(ls[i]||'');if(m)c=m[1].toUpperCase();}
  if(!c){var loc=Intl.DateTimeFormat().resolvedOptions().locale||'';var m2=/[-_]([A-Za-z]{2})\b/.exec(loc);if(m2)c=m2[1].toUpperCase();}}catch(e){}
  return /^[A-Z]{2}$/.test(c)?c:'';}
function flag(cc){if(!cc||!/^[A-Z]{2}$/.test(cc))return '🌍';return String.fromCodePoint(0x1F1E6+cc.charCodeAt(0)-65,0x1F1E6+cc.charCodeAt(1)-65);}
window.lbFlag=flag;

/* ---------- local state ---------- */
function st(){S.lb=S.lb||{};var L=S.lb;L.best=L.best||{};L.sv=L.sv||null;L.pend=L.pend||[];
  if(!L.cc&&L.cc!=='')L.cc=myCountry();
  /* the flag now comes from the phone network (not the phone language): fix flags saved by older versions once (the server copy follows with the next better score) */
  if(!L.ccNet&&window.AndroidApp&&AndroidApp.country){var nc=myCountry();if(nc)L.cc=nc;L.ccNet=1;}if(!L.n){L.n=newName(CC_LANG[L.cc]||'en');}return L;}
function lbAvail(){try{return !!(window.AndroidApp&&AndroidApp.lbTokens);}catch(e){return false;}}
window.lbAvail=lbAvail;
function lbTotal(){var L=st(),s=0;for(var k in L.best)s+=L.best[k]|0;return s;}
function fmt(n){try{return (n|0).toLocaleString(LANG==='ar'?'ar':undefined);}catch(e){return String(n|0);}}

/* Scores for levels won before the leaderboard existed: no speed bonus, by stars. */
function seedOld(){var L=st();if(L.seeded)return;L.seeded=1;
  ['easy','hard'].forEach(function(m){var a=(S.prog&&S.prog[m]&&S.prog[m].stars)||[];for(var i=0;i<a.length;i++){var s=a[i]|0;if(!s)continue;
    var k=(m==='hard'?'h':'e')+i,v=Math.floor(lbBase(i)*(m==='hard'?2:1)*s/3);if(v>(L.best[k]|0)){L.best[k]=v;if(L.pend.indexOf(k)<0)L.pend.push(k);}}});
  save();}

/* ---------- points for a won level ---------- */
function levelPoints(){var hard=S.diff==='hard'&&!G.easy,L=G.L,b=lbBase(L)*(hard?2:1);
  var lives=Math.max(0,Math.min(1,G.lives/Math.max(1,G.maxLives)));
  var early=Math.min(1,(G.earlyN||0)/Math.max(1,G.waves-1));
  var items=0;for(var k in (G.itemUse||{}))items+=+G.itemUse[k]||0;
  var itemF=Math.max(.3,1-LB_ITEM*items);
  var p=Math.floor(b*lives*(1+LB_SPEED*early)*itemF*(G.assist?.5:1));
  return Math.min(p,lbMax(L,hard));}
window.lbOnWin=function(){try{if(!G||G.demo)return null;var L=st();seedOld();var k=((S.diff==='hard'&&!G.easy)?'h':'e')+G.L,p=levelPoints(),old=L.best[k]|0;
  /* first win: the player joins the leaderboard by itself (no question before playing) and is told once how to hide */
  if(L.on===undefined&&lbAvail()){L.on=true;L.told=0;save();}
  if(L.on===true&&L.told===0){L.told=1;save();setTimeout(tellJoined,1600);}
  var res={pts:p,best:p>old};if(p>old){L.best[k]=p;if(L.pend.indexOf(k)<0)L.pend.push(k);save();setTimeout(lbSync,1500);}return res;}catch(e){return null;}};

/* ---------- server (Firestore REST, tokens from the app) ---------- */
var PROJ='crystalhold',BASE='https://firestore.googleapis.com/v1/projects/'+PROJ+'/databases/(default)/documents';
var cbs={},cbN=0;
window.__lbTok=function(id,uid,tok,ac){var f=cbs[id];delete cbs[id];if(f)f(uid?{uid:uid,tok:tok,ac:ac}:null);};
function tokens(){return new Promise(function(ok){if(!lbAvail())return ok(null);var id='t'+(++cbN);cbs[id]=ok;try{AndroidApp.lbTokens(id);}catch(e){delete cbs[id];ok(null);}setTimeout(function(){if(cbs[id]){delete cbs[id];ok(null);}},20000);});}
function api(path,body,T,method){var h={'Content-Type':'application/json','Authorization':'Bearer '+T.tok};if(T.ac)h['X-Firebase-AppCheck']=T.ac;
  return fetch(BASE.replace(/\/documents$/,'')+path,{method:method||'POST',headers:h,body:body?JSON.stringify(body):undefined}).then(function(r){return r.json().then(function(j){if(!r.ok)throw j;return j;});});}
function iv(n){return {integerValue:String(n|0)};}
function sv(s){return {stringValue:String(s)};}
function docName(uid,k){return 'projects/'+PROJ+'/databases/(default)/documents/players/'+uid+(k?'/lv/'+k:'');}
function playerFields(L,total,k){return {n:{arrayValue:{values:L.n.slice(0,3).map(iv).concat([sv(L.n[3])])}},cc:sv(L.cc||''),total:iv(total),stars:iv(Math.min(600,totalStars())),lk:sv(k)};}
/* Take over the record the server already keeps for this player (name, flag, best points per level), so a reset or lost
   phone save never costs the leaderboard place. L.sv is set only when everything was read. */
function adoptServer(T,L,f,tot){return api('/documents/players/'+T.uid+'/lv?pageSize=300',null,T,'GET').then(function(r){var lv={};
    (r.documents||[]).forEach(function(dc){var k=String(dc.name||'').split('/').pop(),sc=+(((dc.fields||{}).s||{}).integerValue||0);if(/^[eh][0-9]{1,2}$/.test(k)&&sc>0)lv[k]=sc;});
    var n=f.n&&f.n.arrayValue&&f.n.arrayValue.values;if(n&&n.length===4)L.n=[+((n[0]||{}).integerValue||0),+((n[1]||{}).integerValue||0),+((n[2]||{}).integerValue||0),(n[3]||{}).stringValue||'en'];
    if(f.cc&&f.cc.stringValue!==undefined)L.cc=f.cc.stringValue;
    for(var k in lv)if((L.best[k]|0)<lv[k])L.best[k]=lv[k];
    for(var k2 in L.best)if((L.best[k2]|0)>(lv[k2]|0)&&L.pend.indexOf(k2)<0)L.pend.push(k2);
    L.sv={uid:T.uid,total:tot,lv:lv};});}
var syncing=false;
function lbSync(){var L=st();if(L.on!==true||syncing||!lbAvail()||!navigator.onLine)return Promise.resolve();syncing=true;
  return tokens().then(function(T){if(!T)throw 0;
    var p=Promise.resolve();
    if(!L.sv||L.sv.uid!==T.uid){p=api('/documents/players/'+T.uid,null,T,'GET').then(function(d){var f=d.fields||{},tot=+((f.total||{}).integerValue||0);
        // the server already holds this player's record (the phone's save was lost or reset): keep it, never delete it
        if(tot>0)return adoptServer(T,L,f,tot);
        L.sv={uid:T.uid,total:0,lv:{}};}).catch(function(e){if(e&&e.error&&e.error.code===404){L.sv={uid:T.uid,total:0,lv:{}};for(var k in L.best)if(L.pend.indexOf(k)<0)L.pend.push(k);}else throw e;});}
    return p.then(function step(){var k=L.pend[0];if(!k)return;var s=L.best[k]|0,old=L.sv.lv[k]|0;if(s<=old){L.pend.shift();save();return step();}
      var h=k[0]==='h',lv=parseInt(k.slice(1),10),total=L.sv.total-old+s;
      var body={writes:[
        {update:{name:docName(T.uid,k),fields:{L:iv(lv),h:{booleanValue:h},s:iv(s)}}},
        {update:{name:docName(T.uid),fields:playerFields(L,total,k)},updateTransforms:[{fieldPath:'upd',setToServerValue:'REQUEST_TIME'}]}]};
      return api('/documents:commit',body,T).then(function(){L.sv.lv[k]=s;L.sv.total=total;L.pend.shift();save();return new Promise(function(r){setTimeout(r,1200);}).then(step);});});
  }).catch(function(){}).then(function(){syncing=false;});}
window.lbSync=lbSync;
function lbDeleteServer(T){var L=st();var ks=Object.keys((L.sv&&L.sv.lv)||{}).concat(Object.keys(L.best));var w=[],seen={};
  ks.forEach(function(k){if(seen[k])return;seen[k]=1;w.push({delete:docName(T.uid,k)});});w.push({delete:docName(T.uid)});
  var chunks=[];for(var i=0;i<w.length;i+=400)chunks.push(w.slice(i,i+400));
  return chunks.reduce(function(p,c){return p.then(function(){return api('/documents:commit',{writes:c},T);});},Promise.resolve());}
function q(cc,lim){var qq={from:[{collectionId:'players'}],orderBy:[{field:{fieldPath:'total'},direction:'DESCENDING'},{field:{fieldPath:'upd'},direction:'ASCENDING'}],limit:lim};
  if(cc)qq.where={fieldFilter:{field:{fieldPath:'cc'},op:'EQUAL',value:sv(cc)}};return qq;}
function rankAbove(cc,total){var f={fieldFilter:{field:{fieldPath:'total'},op:'GREATER_THAN',value:iv(total)}};
  var w=cc?{compositeFilter:{op:'AND',filters:[{fieldFilter:{field:{fieldPath:'cc'},op:'EQUAL',value:sv(cc)}},f]}}:f;
  return {structuredAggregationQuery:{structuredQuery:{from:[{collectionId:'players'}],where:w},aggregations:[{alias:'n',count:{}}]}};}
var cache={};
function fetchBoard(cc){var L=st();return tokens().then(function(T){if(!T)throw 0;
  return Promise.all([api('/documents:runQuery',{structuredQuery:q(cc,20)},T),
    (L.on===true&&L.sv&&L.sv.total>0)?api('/documents:runAggregationQuery',rankAbove(cc,L.sv.total),T).catch(function(){return null;}):Promise.resolve(null)]).then(function(r){
    var rows=(r[0]||[]).filter(function(x){return x.document;}).map(function(x){var f=x.document.fields||{},n=((f.n||{}).arrayValue||{}).values||[];
      return {me:x.document.name.split('/').pop()===T.uid,n:[+((n[0]||{}).integerValue||0),+((n[1]||{}).integerValue||0),+((n[2]||{}).integerValue||0),(n[3]||{}).stringValue||'en'],cc:(f.cc||{}).stringValue||'',total:+((f.total||{}).integerValue||0),stars:+((f.stars||{}).integerValue||0)};});
    var rank=null;try{var a=r[1]&&r[1][0]&&r[1][0].result.aggregateFields.n.integerValue;if(a!==undefined)rank=+a+1;}catch(e){}
    var res={rows:rows,rank:rank,t:Date.now()};cache[cc||'w']=res;try{S.lbCache=S.lbCache||{};S.lbCache[cc||'w']=res;}catch(e){}return res;});});}

/* ---------- UI ---------- */
function esc(s){return String(s).replace(/[&<>"]/g,function(c){return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c];});}
var tab='w';
function rowHTML(r,i){var cls=r.me?' me':'';var md=i===0?'🥇':i===1?'🥈':i===2?'🥉':'';
  return '<div class="lbr'+cls+(i<3?' m'+i:'')+'"><span class="rk">'+md+(i+1)+'</span><span class="nm">'+flag(r.cc)+' <bdi>'+esc(nameText(r.n))+'</bdi></span><span class="stt">⭐'+r.stars+'</span><span class="pt">'+fmt(r.total)+'</span></div>';}
function meRow(res){var L=st();var hidden=L.on!==true;var rk=res&&res.rank?fmt(res.rank):'—';var total=hidden?lbTotal():((L.sv&&L.sv.total)||lbTotal());
  return '<div class="lbr me mine"><span class="rk">'+(hidden?'·':rk)+'</span><span class="nm">'+flag(L.cc)+' <bdi>'+esc(nameText(L.n))+'</bdi> <small>'+(hidden?t('lbHidden'):t('lbYou'))+'</small></span><span class="stt">⭐'+Math.min(600,totalStars())+'</span><span class="pt">'+fmt(total)+'</span></div>';}
function boardHTML(res,n){var L=st();if(!res)return '<div class="lbmsg">'+t(navigator.onLine?'lbLoading':'lbOffline')+'</div>';
  var rows=res.rows.slice(0,n),h=rows.map(rowHTML).join('');if(!rows.length)h='<div class="lbmsg">'+t('lbEmpty')+'</div>';
  if(!rows.some(function(r){return r.me;}))h+=meRow(res);return h;}
function head(full){var L=st();return '<div class="lbh">'+(full?'<button class="lbx" data-lb="close">‹</button>':'')+'<b>🏆 '+t('lbTitle')+'</b><span class="lbtabs"><button data-lb="w" class="'+(tab==='w'?'on':'')+'">🌍 '+t('lbWorld')+'</button>'+(L.cc?'<button data-lb="c" class="'+(tab==='c'?'on':'')+'">'+flag(L.cc)+'</button>':'')+'</span>'+
  '<button class="lbib" data-lb="info">ⓘ</button><button class="lbib" data-lb="eye">👁</button>'+(full?'':'<button class="lbmore" data-lb="all">'+t('lbAll')+' ›</button>')+'</div>';}
function renderMini(){var box=document.getElementById('lbMini');if(!box)return;var on=lbAvail();document.getElementById('menu').classList.toggle('lbmode',on);box.hidden=!on;if(!on)return;
  var cc=tab==='c'?st().cc:'';var res=cache[cc||'w']||(S.lbCache&&S.lbCache[cc||'w'])||null;
  box.innerHTML=head(false)+'<div class="lbrows">'+boardHTML(res,10)+'</div>';
  if(!cache[cc||'w']||Date.now()-cache[cc||'w'].t>120000)fetchBoard(cc).then(function(){if(!document.getElementById('menu').hidden)renderMini();}).catch(function(){});}
window.lbRenderTop=function(){var b=document.getElementById('wTop');if(!b)return;if(!lbAvail()){b.hidden=true;return;}
  var res=cache.w||(S.lbCache&&S.lbCache.w);var r=res&&res.rows&&res.rows[0];
  if(r){b.innerHTML='👑 '+flag(r.cc)+' <bdi>'+esc(nameText(r.n))+'</bdi> <small>'+fmt(r.total)+'</small>';b.hidden=false;}else b.hidden=true;
  if(!cache.w||Date.now()-cache.w.t>120000)fetchBoard('').then(function(){if(!document.getElementById('worldScr').hidden)window.lbRenderTop();}).catch(function(){});};
window.lbRenderMini=function(){try{st();renderMini();if(st().on===true)lbSync();}catch(e){}};
function renderFull(){var o=document.getElementById('lbFull');var cc=tab==='c'?st().cc:'';var res=cache[cc||'w']||null;var L=st();
  o.innerHTML='<div class="lbpan">'+head(true)+'<div class="lbrows big">'+boardHTML(res,20)+'</div><div class="lbbot"><button data-lb="name">🎲 '+t('lbName')+'</button><button data-lb="eye">👁 '+t(L.on===true?'lbShown':'lbHiddenBtn')+'</button><button data-lb="del">🗑 '+t('lbDel')+'</button><span>'+t('lbRules')+'</span></div></div>';
  if(!res)fetchBoard(cc).then(renderFull).catch(function(){});}
function openFull(){var o=document.getElementById('lbFull');o.hidden=false;renderFull();}
function dlg(html,btns,cb){var d=document.getElementById('lbDlg');d.innerHTML='<div class="lbdbox">'+html+'<div class="lbdb">'+btns.map(function(b,i){return '<button data-i="'+i+'" class="'+(i===0?'pri':'')+'">'+b+'</button>';}).join('')+'</div></div>';d.hidden=false;
  d.onclick=function(e){var b=e.target.closest('button[data-i]');if(!b)return;d.hidden=true;sfx('ui');cb&&cb(+b.dataset.i);};}
function info(){var ex=lbMax(39,true);dlg('<h3>ⓘ '+t('lbInfoT')+'</h3><ul class="lbinfo"><li>🏁 '+t('lbI1')+'</li><li>❤️ '+t('lbI2')+'</li><li>⚡ '+t('lbI3')+'</li><li>💎 '+t('lbI4')+'</li><li>🔁 '+t('lbI5')+'</li></ul><p class="lbex">'+t('lbIEx',fmt(ex))+'</p>',[t('lbOk')]);}
function askJoin(){var L=st();if(L.on!==undefined||!document.getElementById('lbDlg').hidden)return;
  dlg('<h3>🏆 '+t('lbJoinT')+'</h3><p>'+t('lbJoinD',flag(L.cc)+' '+esc(nameText(L.n)))+'</p><p class="lbsmall">'+t('lbRules')+'</p>',[t('lbYes'),t('lbNo')],function(i){setOn(i===0);});}
function tellJoined(){var L=st();try{if(!document.getElementById('lbDlg').hidden||((document.getElementById('dailyPop')||{}).hidden===false))return setTimeout(tellJoined,1500);}catch(e){}
  dlg('<h3>🏆 '+t('lbNewT')+'</h3><p>'+t('lbNewD',flag(L.cc)+' '+esc(nameText(L.n)))+'</p><p class="lbsmall">'+t('lbRules')+'</p>',[t('lbOk'),'👁 '+t('lbHideMe')],function(i){if(i===1)setOn(false);});}
function setOn(v){var L=st();L.on=v;save();if(v){seedOld();lbSync().then(function(){cache={};renderMini();if(!document.getElementById('lbFull').hidden)renderFull();});}
  else{tokens().then(function(T){if(T&&L.sv)return lbDeleteServer(T).then(function(){L.sv=null;L.pend=Object.keys(L.best);save();});}).catch(function(){}).then(function(){cache={};renderMini();if(!document.getElementById('lbFull').hidden)renderFull();});}
  renderMini();}
function eye(){var L=st();dlg('<h3>👁 '+t('lbJoinT')+'</h3><p>'+t(L.on===true?'lbEyeOn':'lbEyeOff')+'</p>',[t('lbYes'),t('lbNo')],function(i){if((i===0)!==(L.on===true))setOn(i===0);});}
function changeName(){var L=st();var lang=CC_LANG[L.cc]||'en';var opts=[newName(lang),newName(lang),newName(lang)];
  dlg('<h3>🎲 '+t('lbName')+'</h3><div class="lbnames">'+opts.map(function(n,i){return '<button data-n="'+i+'">'+flag(L.cc)+' <bdi>'+esc(nameText(n))+'</bdi></button>';}).join('')+'</div>',[t('lbMore'),t('cancel')],function(i){if(i===0)changeName();});
  document.querySelectorAll('#lbDlg [data-n]').forEach(function(b){b.onclick=function(e){e.stopPropagation();L.n=opts[+b.dataset.n];save();document.getElementById('lbDlg').hidden=true;sfx('ui');
    if(L.on===true&&L.sv&&L.sv.total>0){tokens().then(function(T){if(!T)return;
      return api('/documents:commit',{writes:[{update:{name:docName(T.uid),fields:{n:playerFields(L,0,'').n}},updateMask:{fieldPaths:['n']},currentDocument:{exists:true}}]},T);}).catch(function(){}).then(function(){cache={};renderMini();if(!document.getElementById('lbFull').hidden)renderFull();});}
    renderMini();if(!document.getElementById('lbFull').hidden)renderFull();};});}
function del(){dlg('<h3>🗑 '+t('lbDel')+'</h3><p>'+t('lbDelQ')+'</p>',[t('lbDel'),t('cancel')],function(i){if(i===0)setOn(false);});}
document.addEventListener('click',function(e){var b=e.target.closest('[data-lb]');if(!b)return;e.stopPropagation();sfx('ui');var a=b.dataset.lb;
  if(a==='w'||a==='c'){tab=a;renderMini();if(!document.getElementById('lbFull').hidden)renderFull();}
  else if(a==='info')info();else if(a==='eye')eye();else if(a==='all')openFull();else if(a==='top'){tab='w';openFull();}else if(a==='close')document.getElementById('lbFull').hidden=true;
  else if(a==='name')changeName();else if(a==='del')del();});

/* ---------- store review prompt (Google decides if the window really shows). Never right after a loss.
   - after a win in level 3 (any stars), level 10 and level 60
   - when the player comes back to the game (2nd launch or later) with 3+ levels cleared: a few seconds after the menu shows, no win needed ---------- */
function askStore(key){try{S.rv=S.rv||{};if(S.rv[key])return false;S.rv[key]=1;save();setTimeout(function(){try{AndroidApp.requestReview();}catch(e){}},key==='r'?0:1400);return true;}catch(e){return false;}}
window.lbReview=function(L,stars,win){try{if(!win||!window.AndroidApp||!AndroidApp.requestReview)return;
  var key=(L===2)?'a':(L===9)?'b':(L===59)?'c':null;if(key)askStore(key);}catch(e){}};
window.lbReviewLaunch=function(tries){try{if(!window.AndroidApp||!AndroidApp.requestReview)return;S.rv=S.rv||{};if(S.rv.r)return;
  var cleared=0;['easy','hard'].forEach(function(m){var st=(S.prog&&S.prog[m]&&S.prog[m].stars)||[];for(var i=0;i<st.length;i++)if(st[i]>0)cleared++;});
  if((S.rv.n||0)<2||cleared<3)return;
  var m=document.getElementById('menu'),inGame=(typeof G!=='undefined'&&G&&!G.demo&&!G.over);
  if(!m||m.hidden||inGame){if((tries||0)<4)setTimeout(function(){lbReviewLaunch((tries||0)+1);},6000);return;}
  askStore('r');}catch(e){}};
try{S.rv=S.rv||{};S.rv.n=(S.rv.n||0)+1;save();setTimeout(function(){lbReviewLaunch(0);},6000);}catch(e){}
window.addEventListener('online',function(){try{lbSync();}catch(e){}});
/* lb.js loads after the menu is first shown: draw the leaderboard now (and again shortly, once the app bridge is ready). */
function firstShow(){try{var m=document.getElementById('menu');if(m&&!m.hidden)window.lbRenderMini();}catch(e){}}
firstShow();setTimeout(firstShow,800);setTimeout(firstShow,2500);
})();
