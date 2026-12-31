/* ===== Pom Panel plugins: put your telnet install command in the 3rd field ===== */
const POM=[['PomSignal','Signal analyzer for dish alignment',''],['PomRecord','Record the receiver screen to video',''],['PomSkin','Neon FHD skin','']];
const OTHER=[];   // ['Name (author)','short guide','command']

/* ---------- side drawer and pages ---------- */
function page_(id,title){const s=el('section');s.id=id;s.append(el('h3','',title));$('set').after(s);return s}
const card=(...k)=>{const d=el('div','card');d.append(...k);return d};
const btn=(t,fn,cls)=>{const b=el('button',cls||'wide',t);b.onclick=run(fn);return b};
function ask(title,fn){$('sheetTitle').textContent=title;const done=()=>$('sheet').classList.remove('on');
  $('sheetList').replaceChildren(btn('Yes',async()=>{done();await fn()}),btn('Cancel',done));$('sheet').classList.add('on')}
const msgCard=$('text').closest('.card'),shots=[...$('tools').children].filter(c=>c.id!=='remote'&&c!==msgCard);
page_('shot','Screenshot').append(...shots);page_('msg','Message').append(msgCard);
const pPower=page_('power','Power'),pTel=page_('telnet','Telnet'),pPanel=page_('panel','Pom Panel'),pMov=page_('movies','Recordings & movies'),pInfo=page_('info','Receiver');
const ITEMS=[['ch','Channels'],['sig','Signal'],['tools','Remote'],['shot','Screenshot'],['movies','Movies'],['msg','Message'],['power','Power'],['telnet','Telnet'],['panel','Pom Panel'],['info','Receiver info'],['set','Settings']];
const shade=el('div'),drawer=el('div'),menu=el('button','','\u2630');shade.id='shade';drawer.id='drawer';menu.id='menu';
const openDrawer=on=>{drawer.classList.toggle('open',on);shade.classList.toggle('open',on)};
drawer.append(el('h2','','PomStream'),...ITEMS.map(([id,t])=>{const b=el('button','',t);b.onclick=()=>{openDrawer(false);show(id);scrollTo(0,0);if(id==='movies')movies();if(id==='info')info_()};return b}));
menu.onclick=()=>openDrawer(true);shade.onclick=()=>openDrawer(false);$('clock').parentElement.prepend(menu);document.body.append(shade,drawer);

/* ---------- power ---------- */
[['Standby / wake up',0],['Restart Enigma2 GUI',3],['Reboot receiver',2],['Shut down (cannot be switched on from the phone)',1]].forEach(([t,n])=>
  pPower.append(btn(t,()=>ask(t+'?',async()=>{await api('/api/powerstate?newstate='+n).catch(()=>{});say('Command sent')}))));
pPower.append(card(el('b','','Sleep timer')),...[30,60,120].map(m=>btn('Standby in '+m+' minutes',async()=>{await api('/api/sleeptimer?cmd=set&time='+m+'&action=standby&enabled=True');say('Sleep timer set')})));

/* ---------- telnet ---------- */
const out=el('pre'),cmd=el('input');out.id='term';cmd.placeholder='command';
let termOpen=false;
function term(command){if(!cfg.ip){say('Connect to the receiver first');return}
  if(!termOpen){Pom.telnet(cfg.ip.split(':')[0],cfg.user||'root',cfg.pass||'');termOpen=true}Pom.telnetSend(command)}
window.telnetOut=b=>{const s=new TextDecoder().decode(Uint8Array.from(atob(b),c=>c.charCodeAt(0))).replace(/\x1b\[[0-9;?]*[A-Za-z]/g,'').replace(/\r/g,'');
  out.textContent=(out.textContent+s).slice(-12000);out.scrollTop=out.scrollHeight};
window.telnetClosed=()=>{termOpen=false;out.textContent+='\n[disconnected]\n'};
const send=()=>{if(cmd.value){term(cmd.value);cmd.value=''}};cmd.onkeydown=e=>{if(e.key==='Enter')send()};
const quick=el('div','chips');[['Reboot','reboot'],['Restart GUI','killall -9 enigma2'],['Free space','df -h'],['Memory','free']].forEach(([t,c])=>quick.append(btn(t,()=>c==='reboot'||c.startsWith('killall')?ask(t+'?',()=>term(c)):term(c),'chip')));
pTel.append(out,cmd,btn('Run',send),quick,btn('Disconnect',()=>{Pom.telnetClose();termOpen=false}));

/* ---------- Pom Panel ---------- */
for(const [head,list] of [['My plugins',POM],['Useful plugins',OTHER]]){if(!list.length)continue;pPanel.append(el('h3','',head));
  for(const [name,guide,command] of list){const logo=el('div','plogo',name.slice(0,3)),b=btn(command?'Install on receiver':'Install command coming soon',()=>ask('Install '+name+'?',()=>{show('telnet');term(command)}));b.disabled=!command;
    pPanel.append(card(logo,el('h3','',name),el('small','',guide),b))}}
pPanel.append(btn('Restart GUI after installing',()=>ask('Restart GUI?',()=>api('/api/powerstate?newstate=3').catch(()=>{}))));

/* ---------- movies and receiver info ---------- */
async function movies(dir){try{const d=await api('/api/movielist'+(dir?'?dirname='+enc(dir):'')),base=d.directory||dir||'';
  pMov.replaceChildren(el('h3','',base||'Movies'),...(dir?[btn('\u2190 Back',()=>movies())]:[]),
    ...(d.bookmarks||[]).map(x=>btn('\uD83D\uDCC1 '+x,()=>movies(base.replace(/\/?$/,'/')+x+'/'),'wide')),
    ...(d.movies||[]).map(m=>card(el('b','',m.eventname||m.filename),el('small','',[m.recordingtime?fmtTime(m.recordingtime):'',m.length,m.filesize_readable].filter(Boolean).join('  \u2022  ')),
      btn('Play',()=>{playing=[];Pom.play('http://'+cfg.ip+'/file?file='+encodeURIComponent(m.filename),cfg.user||'',cfg.pass||'',m.eventname||'Movie','','')}))));
}catch(e){say('Cannot read the movie list')}}
async function info_(){try{const i=(await api('/api/about')).info,t=((await api('/api/timerlist').catch(()=>({}))).timers)||[];
  const line=(k,v)=>el('div','',k+': '+(v||'-'));
  pInfo.replaceChildren(el('h3','','Receiver'),card(line('Model',[i.brand,i.model].join(' ')),line('Image',[i.imagedistro,i.imagever].join(' ')),line('Enigma2',i.enigmaver),line('OpenWebif',i.webifver)),
    card(el('b','','Tuners'),...(i.tuners||[]).map(x=>line(x.name,x.type))),card(el('b','','Storage'),...(i.hdd||[]).map(h=>line(h.model,h.free+' free of '+h.capacity))),
    card(el('b','','Timers'),...t.map(x=>line(x.name,x.servicename+'  '+fmtTime(x.begin)))))}catch(e){say('Cannot read receiver information')}}

/* ---------- search in every bouquet ---------- */
let every=null,own=null;
async function allChannels(){if(every&&every.ip===cfg.ip)return every.list;const seen=new Map();
  for(const o of [...$('bouquet').options])try{for(const c of (await api('/api/getservices?sRef='+enc(o.value))).services)
    if(!c.servicereference.startsWith('1:64:')&&!seen.has(c.servicereference))seen.set(c.servicereference,{...c,bq:o.textContent})}catch(e){}
  every={ip:cfg.ip,list:[...seen.values()]};return every.list}
$('find').oninput=run(async()=>{const q=$('find').value.trim();
  if(!q){if(own){channels=own;own=null}draw();return}
  if(!own)own=channels;const all=await allChannels();if($('find').value.trim()!==q)return;channels=all;draw()});
$('bouquet').addEventListener('change',()=>{own=null;$('find').value=''});

/* ---------- multi view from any bouquet, with tuner rules ---------- */
let lock=localStorage.lock!=='0';
function fits(map,a,b){if(!lock||iptv(a)||iptv(b)||refKey(a)===refKey(b))return true;const x=map.get(refKey(a)),y=map.get(refKey(b));return !x||!y||x.pos!==y.pos||band(x)===band(y)}
const find_=r=>((every&&every.list)||[]).concat(channels).find(c=>c.servicereference===r);
window.pickMulti=run(async()=>{closeCtxMenu();const chosen=[ctxRef],map=await loadTp(),all=await allChannels();
  const sel=el('select'),q=el('input'),go=btn('',()=>{if(chosen.length<2)return;$('sheet').classList.remove('on');startMulti(chosen)}),list=el('div'),sw=btn('',()=>{lock=!lock;localStorage.lock=lock?'1':'0';paint()},'chip');
  q.placeholder='Search all bouquets';['All bouquets',...new Set(all.map(c=>c.bq))].forEach(n=>sel.append(el('option','',n)));
  function paint(){go.textContent='Start multi view ('+chosen.length+')';sw.textContent='Tuner rules: '+(lock?'on':'off (Unicable / several cables)');
    const text=q.value.toLowerCase();
    list.replaceChildren(...all.filter(c=>(sel.selectedIndex===0||c.bq===sel.value)&&c.servicename.toLowerCase().includes(text)).slice(0,150).map(c=>{
      const r=c.servicereference,on=chosen.includes(r),ok=on||chosen.every(x=>fits(map,x,r)),t=map.get(refKey(r));
      const b=btn((on?'\u2714 ':ok?'':'\uD83D\uDD12 ')+clean(c.servicename)+(t&&!iptv(r)?'  ('+t.freq+' '+t.pol+')':''),()=>{
        if(on){if(chosen.length>1)chosen.splice(chosen.indexOf(r),1)}else if(chosen.length<4)chosen.push(r);paint()},on?'on':'');b.disabled=!ok;return b}))}
  sel.onchange=paint;q.oninput=paint;$('sheetTitle').textContent='Choose up to 4 channels';$('sheetList').replaceChildren(go,sw,sel,q,list);paint();$('sheet').classList.add('on')});
window.multi=run(async(ref,n)=>{const map=await loadTp(),list=[ref];
  for(const c of channels){const r=c.servicereference;if(list.length<n&&!list.includes(r)&&!r.startsWith('1:64:')&&!!iptv(r)===!!iptv(ref)&&list.every(x=>fits(map,x,r)))list.push(r)}
  if(list.length<2){say('Use "choose channels"');return}startMulti(list)});
window.pomAdd=run(async()=>{if(!playing.length||playing.length>=4)return;const map=await loadTp();
  choices=(await allChannels()).map(c=>c.servicereference).filter(r=>!playing.includes(r)&&playing.every(x=>fits(map,x,r))).slice(0,300).map(ref=>({ref}));
  if(choices.length)Pom.choose(choices.map(c=>clean(find_(c.ref).servicename)+'  \u2022  '+find_(c.ref).bq).join('\n'))});
window.nameOf=r=>{const c=find_(r);return c?clean(c.servicename):nameOf_(r)};
