/* ===== links and plugins shown in Settings ===== */
const GITHUB='';            // e.g. 'https://github.com/yourname'
const PLUGINS=[];           // e.g. ['PomSignal','Signal viewer','https://github.com/...']

/* ===== transponder data (receiver's lamedb) ===== */
let tpDb=null;
const SATS={70:'Eutelsat 7E',90:'Eutelsat 9E',100:'Eutelsat 10E',130:'Hotbird',160:'Eutelsat 16E',192:'Astra 19E',235:'Astra 23E',260:'Badr',282:'Astra 28E',360:'Eutelsat 36E',390:'Hellas Sat',420:'Turksat',450:'AzerSpace',460:'AzerSpace',520:'TurkmenAlem',525:'Yahsat',530:'Express AM6',3530:'Eutelsat 7W/8W',3520:'Eutelsat 8W',3550:'Amos 4W',3300:'Hispasat 30W'};
const text=async p=>new TextDecoder().decode(Uint8Array.from(atob(await raw(p)),c=>c.charCodeAt(0)));
const tpKey=(ns,ts,on)=>[ns,ts,on].map(x=>parseInt(x,16)).join(':');
const refKey=r=>{const p=r.split(':');return tpKey(p[6],p[4],p[5])};
function addTp(map,key,data){const d=data.trim().split(/[:,]/).map(Number);
  map.set(key,{fec:['Auto','1/2','2/3','3/4','5/6','7/8','8/9','3/5','4/5','9/10','6/7'][d[3]],sys:d[7]===1?'DVB-S2':'DVB-S',mod:d[7]===1?['Auto','QPSK','8PSK','16QAM','16APSK','32APSK'][d[8]]:'QPSK',freq:Math.round(d[0]/1000),sr:Math.round(d[1]/1000),pol:'HVLR'[d[2]]||'',pos:(d[4]+3600)%3600})}
async function loadTp(){if(tpDb&&tpDb.ip===cfg.ip)return tpDb.map;const map=new Map();
  for(const f of ['lamedb5','lamedb'])try{const L=(await text('/file?file=/etc/enigma2/'+f)).split('\n');let key=null;
    for(const l of L){let m;
      if(m=l.match(/^t:([0-9a-f]+):([0-9a-f]+):([0-9a-f]+),s:(.+)/i))addTp(map,tpKey(m[1],m[2],m[3]),m[4]);
      else if(m=l.match(/^([0-9a-f]{8}):([0-9a-f]{4}):([0-9a-f]{4})\s*$/i))key=tpKey(m[1],m[2],m[3]);
      else if(key&&(m=l.match(/^\ss (.+)/))){addTp(map,key,m[1]);key=null}}
    if(map.size)break}catch(e){}
  if(map.size)tpDb={ip:cfg.ip,map};return map}
const posOf=r=>parseInt(r.split(':')[6],16)>>>16;
const satName=p=>(SATS[p]?SATS[p]+' ':'')+(p>1800?((3600-p)/10).toFixed(1)+'\u00B0W':(p/10).toFixed(1)+'\u00B0E');

/* ===== signal page: channel info, views, share ===== */
let now={name:'-',sat:'',tp:'',extra:''};
const info=el('div','card');info.id='sigInfo';$('sig').prepend(info);
async function sigInfo(){if(page!=='sig'||!cfg.ip||document.hidden)return;
  try{const s=await api('/api/statusinfo'),ref=s.currservice_serviceref||'';
    now={name:s.currservice_station||s.currservice_name||'-',sat:'',tp:'',extra:''};
    if(ref.startsWith('1:0:')&&!iptv(ref)){const t=(await loadTp()).get(refKey(ref));now.sat=satName(t?t.pos:posOf(ref));
      if(t)now.tp=t.freq+' '+t.pol+' '+t.sr}else if(ref)now.sat='IPTV / stream';
    try{await boardInfo(ref);const i=(await api('/api/getcurrent')).info;meta.w=i.width>0?i.width+'x'+i.height:'';now.extra=[i.provider,i.width>0?i.width+'x'+i.height:'',i.sid?'SID '+i.sid:''].filter(Boolean).join('  \u2022  ')}catch(e){}
    info.replaceChildren(el('h3','',now.name),el('b','',[now.sat,now.tp].filter(Boolean).join('  |  ')),el('small','',now.extra))}catch(e){}}
setInterval(sigInfo,3000);

const NS='http://www.w3.org/2000/svg',classicGauge=window.gauge;
let view=+(localStorage.view||0),lastG=[null,0],agcNow=0;
/* ===== full-page portrait views: Spectrum and Twin ===== */
const BARS=[[57,"#ff00c8"],[71,"#fd00b3"],[82,"#fe00a1"],[92,"#ff008e"],[101,"#fd017c"],[108,"#ff006a"],[113,"#fe0056"],[116,"#fe0041"],[117,"#fd002f"],[117,"#ff0624"],[116,"#ff131f"],[114,"#fe201b"],[113,"#fe2d16"],[114,"#fe3a12"],[116,"#fe470d"],[121,"#fe5407"],[128,"#fe6104"],[138,"#ff6f00"],[150,"#fe7e00"],[163,"#fe8d00"],[176,"#ff9b01"],[188,"#fdab00"],[199,"#ffbb00"],[207,"#fecb00"],[212,"#fdd900"],[214,"#fee800"],[212,"#e7ee02"],[208,"#cbef07"],[202,"#aaf20a"],[196,"#8df40f"],[190,"#6ff615"],[185,"#52f81a"],[183,"#32fa1e"],[184,"#15fc24"],[190,"#00fe2e"],[198,"#01fa46"],[212,"#00f95f"],[227,"#01f57b"],[242,"#00f395"],[260,"#00f1ad"],[274,"#00efc6"],[287,"#00ece0"],[295,"#01eaf9"],[298,"#00dcff"],[298,"#01cafe"],[294,"#00b9fe"],[284,"#00a7ff"],[275,"#0196fd"],[264,"#0085fe"],[254,"#0074ff"],[246,"#0062fe"],[242,"#005fff"],[244,"#0056ff"],[250,"#004dff"],[262,"#0044ff"],[276,"#003bff"],[296,"#0032ff"],[316,"#0029ff"],[336,"#0020ff"],[352,"#0017ff"]];
const LOGO=new Image();LOGO.src='data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAGAAAABgCAYAAADimHc4AAAq10lEQVR4nO29e7Bm1XXY+Vt7n9f3uq++3U23mm4QL4FADxMpQZIFCCPLwsKxZXAyxonjSlXkyaQ8VlmTqpmKgUmmahLZlmpSLmucVF5lOyOUkWwGyZITCWS9I8sWAoQQAvoB3TTdfR/f67z2Y/7Y53vcpoHuphvZslbV7nv7nu/sc/Zae73X2p9wmuBB4HotfN5M/7bv3VeCuxH8dc771wJ7gGWB6HTn/asEHgywDjytRB4B+Qqo++XApx6dfeb6CD5vBfzpzCmn9+DbtPAxC7C5+6ZtnTi+Xbz8nMe/SSvdDh9y4D0Of3pP/isIAigEREAUANbZsSBf9+I/OqrrexYPf/YEbMXZS835ojCZyG+/vmtb3V8F/4+1inaCwzmLwbuG2gKIIKdF1L+q4PGesF7vQSJEKaUBhXXmKMhv63z4ITn2+eHpEOEFkeWbawK+2PvuWyLUb2mlL/feUHlvBC8eUXKaXPSDCh684J1HfCISiURYZ79rcO/PDn7qk/N4PNX96tST3qkmN5T7bvlXqcT3aZHLc2dM4fEgkUNpj4hD+Os8Ag6UBokKj8+dMVrk8lTi+8p9t/yrCfI9d54S18/bvR6UgDu457bWdinvyaL4J3NbWh8k3ykn+SFsBQ9OwLd0qgtT33fMp7fvffpj+QS385+Vk24UQA7v+slsOVL3tnR809BVtUAsyA+scj3XIIAPxkjdVUmc2/qz68bduvvIfQXg58XRlAAe5AGu1zdwgxte+M17uzq5pe/KWiHx92MRPyjg8PWCSuOhrT7ZPfSGWx/gAXXDnJk6JcD9XB/dyOfN2oW3fnBZt35t0xW1/BD55wQ8vl5UWbxu899YOXTvBya4hoYAE3NpY8/P/HhXR58eemM8Pvprbd6cQwg2upiuRNHQmnctPf3xz0xwHgW5f5U/svPmjhM+UuG9BSWoH8r8cwgOryq8d8JHjuy8+WqOXpV7EPUA12vhbheni7+6rLOLRt5ZUMoHE+uH4xwNUGrknV3W2UVxuvirwt0u4B54at9PLXV98kQksmy89/zQ3Dxf4CIRMd6vD6W65OIDf7QRAbRc8neWdLZy3JVWI3oSV/jrBi8lcl8OThqcqsJjV1W2Yi1/B/hIFC6qO0q8BzX1Ev7ayv9pbGWC7ia46F8+Tib3l3jvUXcAH5Gnd992hdb6QRFJ3Yvd/QMMIVgTwogigsi8BPZ47/EuuFb+HOxMBXjvS2vt6yNUdFNLJ+nAVU4hf7lkv8gc28vkT1Pwk605+fdssdMgXbRCK4XWGmke5JzDOYe1Fu8cE4K8HKjxrqfTdOirmyJEvcV7AZT/fnOANPwvIggSfqrmp0j4xBYC+BcYcLqICs8UlNZEUUycxCRJgo40eLDGUtcVVV1T1zXOOjzuZRJBvPcCot4SWeHqCo9FlPp+qV5pEKEEJQpRCq0VWunpT6XC30XmZLPzYXc6h3UWay3Ouumu9U2S6EVxJYIohYpi4jSj1WkTpRmIBqWIcMRFjhqP8VLgqgpneVkEaHwCrHB15NB7Kg9+TgG/UiAN4kUpVMP6UaSJo5g4joniGB3HSBwjkQYdkAIEceMcGIs3Na42mKqiNjV1bahNjTU2EMK5KXdMnz35RxSiInSUkLRaRFkHsja8/ydgUMC/+yKq26G1volD4Tw4X+O8PWsieITKg0PviTyyZMIfX5HtP0udhbSeaEWkNVEckyYJaZoRt1Kk1YI0hTgBHYPSYcgcAbwDZxFn0KZGVyVpnmPzgqooKaqSuqowxmDtjCMmSxURlNKoKCJKUuI4g9UV+LVb4M0Xhees1fDfvo2oiJYDYz3GgvUEnXAWRPAgDc6XIo/Sfl6RnWeYiBppdnwcx6RpSitrEXfaSLcLWQviDFotWOrC9i5s68BCBp0mPlhbGFSwkcOxIRwfwHAMVYGuc1qjMclwSJnn5EVBVdVYa3DOAdJw3OwdkjRDJRksL8Jrd4Nr7M5f+BtwrIRv70fXlpYx1NZinAdvcGepOQOuRUcu7MdzgtyXAmlYXmmFjmLSNKHdapF1uqjFHrS6kHXgghV47QVw5SrsXYTl7MV989zAsyN4fA0ePgpPPAfZAN0d0R4MiAYD8nFOUZZYaxAEPRF1aUISxcRZCt0ubFTw21+F978tvHCi4e/9CPzmGJwjKSvS2lAbh3U+BPdfxs6N/CuG/DlrI4lpZS06nQ7p4gIsLELWg3074G374NpdsJSc/uStCC5eDOPHLobH1+FPD8CDT0O6SdJuE61vEo1HVFUNEDivlRFJhKQppAm0Uuh2YH8fPnMAbrkYjIPdXbjlKvjPObJUkhUVRWWorQsO2suwHxsOOL8wQb7WEXGS0Gq36HV7xCtL0FuClRX4scvghr3QaUqK5mQ1AGMLoxoKG67FKiC+G8N84Fw8XLEcxnf2wX3fhUefQaUtOhubpHmOd44oS5FawY1Xwk9eA7/7NShqiJIw75cOw2UrcPliEPhvvxD+4ln4VkHcy0mLkrI24IKVdbYK+RXggGDDh52fknXa9HoLxKsr0FmGK14FP3cVXLwQPj5BvAMODOCxdTiwCSfGMK6C7PcetIIsDnphVw8uXYLLlmCp0RHWw2uW4dVvgj9ehT/5LiQZ0WgExoBX8J4r4R9eB6mG//FH4f/+BkShzgFn4NNPw94uJAq0wLsvgydPIGVONszJy4rauIYIZ8cFkTvPgU+lBFGaKE7I2m16vUXiHasB+dddAv/DVdDWgdUjBRb4xjH470fg4DoMR1CXYGqwJlg+0JQIaNARfCeBL7dg+wJcvQPecgFc0Go4ReCnLoE9C/DRRyDrg62hcPCGfQH5tYWrt8N7roI/fgK0C8850ocvH4N3XBCU8pXL8Po98KUhcW9EkucUlcFbd9a64LxygIiAUug4IWm16XYXSFZXobMNrr8M7rgyKFfrA/K/N4A/PgDfew7yAZRjGI9xRYGtaqxpFtvMrbRGxzE6TYLZOtqEI2vwF0fhrRfCO3aF3WscXLsdOm+E3/9OmNd5+KP98KoluKgX3uHHLoQnR0GJOwvKwNeegzeswHKjk27cC986gipGpNkIXVRIbaaxojOF86YDZi5+TJRmdDpdspWV2c6/48ogrx2BvT97BP7kKdhcg7yP7w8woxFlUVDVFXVtMNbh3MyzVSr4EBNTNm21iBd6UOVw3xCe2ISffTXszAIRXrMIP38lfPTJYIk7gU89C/+gDakKRSPv3gf/ZghVsHro5/C1E/ATuwLRLlmEy3dCf5Ok3SEe5xRlBc7j7EtWIj4PzgsHeECJanZoQqvVpr24iPSW4fI98POvmdRuBFHyXw7Cnz4J+QZsrFH3NymKMVVdUNf11JEyxmOtDya6n3nRwYPOSUc57VFOZzgmWinhYQNrJfziFXBhuyHCArxrH/zXI9ABNix8eQNu2hYQvLcNb9wJX3kapAYsPLQGb90OvSi895t2wUOHiTodkv4QFRXBIxd/xnLo/OkApVA6ODjtTo9oYRlWVsMObOnA8krg44fg80/C6AT2+HHywSZlNcK5EpxBxzWiQExgcIfHG7AOvBe8tUhtUcpQVoa8qsmrioWqpl2bgJB/D/zSa2BPKzz3by7D4Qoe24S2godH8NoFuCAOm+KtOwPSx8OgC9YLeGgT3rotrO2aFdi5jIw2ibMMPUpAGbw9czGkzke5HqJAReg4IW21yRYXIFuAd14CeztgfBA79z8HD+yH4RrV0WNsrK8zGA+oTY7WFZ3FksUoYXkBlpcdiwvQaQtpKkSRICrg13pHbS1lVTPOC/qDESc2+vSfO4FfOwGHn4M/eBIGJhDdA+9YhV4rWDy1ha8PGpR42JnCFSvgoqaMysAjfaas143g8lWIWiStNjpOkCZMcqa4Oj/Jd9EoHREnKa12F91eCE7WDY0cjQSeHMOnD0C+QXVsjfWNPsPRiLouUVFNW2Lav/gFkn/4BZIdmvZyi6Wdnm3bYHFBaHWEJBV0HELWHrDeUxtLUdUMR2PW+gP6x9fw/XXYfxT+v8ON6POwqOGNi1ApiIGncjhqZr7Hj6xAnDYRQw9HxnC4nF2/chmyDjprEccJoiO86DPG1TlXwhPLR0UxSdoi63Yh7QVHpqUDAYyHTz4DmxuYtQ3WN/sMRmOcrUhiS5x40kxguYSbHoTX7YcH3o489mrSTk3cqUk3FYMRjHKoKqjriVgihKQx+LxAVNBD3SSDrx+B1y3D1b3ABW/owkMjGJdgLTwyhp2NP3JxB3Z24ZkKtA9O2pNj2JM113uw1EX3M6IkRXQMqsY7dUZOmfIozvWYhHfTrAnvXrACb9o20c7wF5vw+HH8eEC/QX5ZVRjrQHmSBKQnwdnqC+w+Cnd8DP7up+DKHLWjQ3eXsLodlhcVnY4izRRRrFBNwbx1jrI2jPOSjcGQcqMPoz587tmwASDI/9d0oFaBK/eXUDTXYoFXL4CfiCEH+8czzK0ksLOHRClRkqJ0BKLPGFfnXAd4UdNdl7RbSNSGq1eD3MQHR+trxyEfUmwOGIyCGVcZi/UeUUGs0FYBCcpDpaESuPohuOM/wjv/HPbExDsyVnZ5Vhux1G4LcSqoaJ4INeO8ZDAY4vMRPLUOj41m8ccr2pDEYWNsWjhSz5B8cQeiGFBBDB2rYNQ4ggp4VRdUEnRAFIHS+DPUA+dcByAa0RFRnBBnLWh14KrliXyCQzns7+PLnOEoJy8qqjqEd33zGVECqYCeyDUfRq4gHsMNfwJ3/D/wNw4jOzt0LohY3elZWRZ6PSHLhCgOStp6R1XXjPKCcjiC0Ri+uTFD8o4ItiVgJYjHZ8zs2u4MOmngAIChCfmBCVzQhjhFxwlKTTjgzPB1TjnAi8IrhehgAUVRBsvdYPlM4DsjGOZUec64CWjV1oVME4KXkC9Ay8ximQpMF5ynXGDnIXjv78FPfwYuq4m3d1jeBdtXYXExKOk4AVEe42YWEnUBTw1gOLeTd6VgVfj9uTkCLESwmILXgEBl4cTc9dUMkgQVxYiOQKkz5oBz6gcIgp6k+OIEpRPY0YHFSYQTOBBiO0VeUTYhXds4VeGlmg2n1ExMzNsJ4sP/68Y6ef2fwUWPw9euR/7sGtqxJ85KonVFXwl5IVjnMdZSlBWmrojW8mDRXN4Kc+5sxIwC+h4qICH0ei6lcEgBIejGxhwBFmNIE0Q3BJCJCDp9JXyOPeHABSiNjmJExbCtNUum5B6Ol3hrKCpDZS3WBc9WJJiSTaZobrzQo5pF5gram3DzvXD5I/DATcQP72ZFcrxyOISi9DjvqIzFVDVRUcNzcwRYbvLNuPCOuYekefZCHDhgEjaZcA6EIGISI0ojjfz3jb44XUvonJqhShRhJ+mGJWNYmEusjCyMDdZaamMx1mOdx3qZ9u6EcQZZOuWC/DbA3ifg7x6Ar19H9Mm30Ot3KbKc2grOe4xz1MaSWbt1J2cK4omJTLCEFpvnt6MmD928Uz5HgEQFBY4OPoBMRNDp88A55QA/0QMNFyA6LGAChYM67PgmjN40ujX3wvT3M0qTTsRSJSHI9qNfgEu+Q3rv20g+ewWSg7cNfkNZw8yagUbhq6BfHFDNoS9tNtXkfeq5a1pCFLdZc+AAma7ldOAcx4IUrrFvwy5WW7NaobCsiekQyjymn5UpB/hmrjPOVYsHpwKhLzqG/OifwxcvxfsEJ3OhEtRJrXKT552E7DDpSddOxtf8mmfjdGNC55wDHNLUzoRdIPO7KVFB1oo+yWRTc7t/ngPO4N0mpmLLweYCfOImyk+/gXJggoXpJvK5KW1J9exey6xj6+ReUAdbdJI66Z2a8JCjqZQ5cw44t0rY+RBwNM7jnEcN52LkbQVZgqio0RETq0EB/ux0ABJER9Js6W++Gf7bDdjHF+mbnHEtVEYBGlQUPFYVQ2+u/a0AagLytYZs7tljP3uOV5DNEa70UHkcgm3EqZ0Tq6cD55QA3oewiXU0ZRuWaH3OcekoWEhRunFeJgVXYnG4MyeAUyF92PJwZC988Z3wrUuoN0rW8pz1TcW4ECqjiaII0TE6TkKQbXWOAMNG+UYSuLQ19+yha9hSGp12MgEcxnusY4r8CfefDkT+nOoAwXrBOE9lLJW1pMea+Eomwa7e3UJ/JyNJs4YIEV5ZxLNFDOFfRAdMxE3mIG/DV98B//3N+KMRo+GYtXVFfxA1gTrBo4lUTBSnRHEWwtC756yz4xMZoqCjIZs8h5CwEZhYdyzMEWBgoXTU1gWOb0TvmXDwOeUAmYgf66hqQ2lrescLeLaGi5oFX9ZGvtQmbbeJ0wwV5dOcqiMswjoJu3u+W2Tymk5B7IKcfuyN8KUfgye2UwzHbG6WbPQjhiPIyxAhdU4TxRE6TkmyFknShl0d2D6HyCPNfE7BNrXVb9k0s0LSKIKVOatu3eDK4EwGk3qeg08PzrESDkQwzlPWlnFVYQYF0ffyOQKksL1Ha9Qha7WJR2PKqsbi8Tis9xgn+FoQJ1sRr1xQssd2wVfeBQ9eiVmv2RyMWd9UDIaQ51BWEJJhCqUilE5J0hatbheddOGq7gzJI+CoC+LHaNg1JxGOWehPOECHMphtc4R7rsbWhtI0RJgaH2dAgHOelPdQNxwwzkvybkHvoSG8YzFQZ0HgmkWSwwt0FoYMRzlFVeNKhxeD9Z7SeEwuxIamRkegY6FI4Cs3wlffhns2Yzgcs7Yh9Aea0RiKZtdbGxChRKP1pOy8S6ezgKwuwRtbs/fd72Hggi+QRfCqOXwcNFDapqVFh8qIpbnrh0tqayhri7Gu8erlTDng3OaEnQ+xl0ksfljndL7XRz25HS5NmpxrB/WNZRbqEcNhQwDv8A6MsxS1ZzQSFguNpD54UY9dDV94F/7J3eSjnPV+wcZmEDdFAWUd6q1ckysWUagoIklbtDs9ekuLtNIleNMSrDTiTYBHXMO2Gl6lYWVuMU9U4dkoIIZXJbMIbe7hcEFh6y0xLdeY1acL5z4j1ni5tXEURUV/lLOQDek8sAmXbg9e6A4Fb1+h9UdjFreVFFWNdZaqAucr8grWNzWdKCc+sYj7L38b/+3XUZaWQT5io6/oDzV5Hna9MZNdD6EST6GjiDjNaHe69JaWWOytIHu2wQ3tJjEE7AcO2RD3qSN4zZzIO+HhUBXyEaJAJ/DqOcX9jMEdL8lNRVWZhgMmRdXfTxFEMEdrY8mrmuEwZ6M3JPuLdfT3luDSOLzlDS3k8e0sPVxTbguiR4aCtYqyqujHhqOfuQ71H3fhT6xi0iF5IYzGEeM87Pq6BmObXU/T1qQC8tM0pd3t0ltaZmV1lay3Hd6zDD2ZKfevuXCzVUG2X8ZM4T9UhfJ38UAcoqIXzcn/7xZUo5xxWTUhdY/1YM8Qn+elLmgScykrwzjP2ewP6SSbLP3hGvzKzrD7EuC2ReI1y6oPUUtRinyssTYntxWHv/A6dFJDNKbuR1QVVLWnqsAYmeaAt9SfRhFpmtHpdFhaXmL7jlUWWjvgndvhmih4vRp4ENhvg8lZRfB6Ce/kCeHob5aEDwv4BC7JoMvMTn50zLguyfOKalI0doa7H85XXVAT7KmNZVxUxIMxabtP+u3jtP64Dbf2Ql52h8AvLpP9e9ghGh1FbK7HjMcD6jqnikpcHWFzhWkKs4yZJd99kz1TokK9fxyTNchfWFpkdXWFpdZ25J074MfTGfJPAPebUHpYadip4ZrwzijgWwaOFCAOVARJBm9oHDcB9hvMgRHDOicvyqCE3cQHODN8nrfaUOvBW4dUNaNxTrw+IEla7Pz0MZJXJXBtGtz/CxX80grZH0Rs35+QpBmbm21Gw2GojqtKvDN4Z0Ecoj26WaNI6C2LoogkSciyjHanzeLSAiu9Zbq9VeTmFXhX0pRAAiXwiQr6JaSE2p+3E5xE11z/Qg6+DmLNJ7CvBftkVrn99Zxxf8wwLyjKitrYJqwOZxpAPH/9AU2QqjIWKUrUcISON9A6ZsfvxUTtC+DKOIQA9gj88iLJvQnbvtGhFXfpd0KdUD7OKcuSuqox1uLcRAYIWjVNfUlC1mp2frfLQrpEsmcJbunB6/Vs5xvgowU8PoTUQD+GH8/gImaf+UINhwusOJTWELXgb8WNKSqw6bHfHNKvx4xGBUVZb7GAzhTOa3V04AIPlUHG+SwIJ5rt/1YR/4MdcHUcFt8Dfr6Fuial+0CX1lMDFrIh44UxeV1QzTXbQcigRY3YSeOUdtyinXZJVrvItV24MYEFmhgPIeD2+0Pqb25QqALZ9LR/ZAV1w5xeeNrBA0OMVHhAk8Kr28E6moinr5aMjw7o56OQ6K9DYuls5D+c7/6ASXzHumCoy3iavHAIq7/ryX56O9yYhs9b4HUKruqiH23TfXCZzlMlZr3AFBXWGKwP0VVBiHSEjmPiborancGVKbwhgtXm+Y6A/Gcd7g82GT56gr4ZUFU1Ua2IXredLJZgNZTgfn8DMxxjtSNJEkg7cFPU7H6g7zFf7LNRDhkOxqGiYyp+zjB83sB575AJ3aQebyyurHAyDmFb56mdY9t/NvSe2obc2oXV5l20h2sUXJMhg4z4yALxUQebLmSyHMFz7TWxm10KdjILL0x2qwK+XFHdu876sydYzzcZD0ZY50jimOpD32XXP7mMztuWGf67Z6m/O4S2kOgEZTN4cwZ7mXHIZ0sGz/TZGM88+In4OVs8viI9YnhwzuNqi6ecmqmVcRTLNSt/WrL4vRWy6xfgujSEKyY39iSMyzUzN/QFHjJZiwIetdjPjRh+a5210Tobgw2Gm0OKsgAgThKKvCL/zUfofXoZ81iObsdkZUaqWsiFGbxDZsr7kCP/003Wyj79zSHjoqSqzVkr3wm8Il2SIUgngRNqi/Ulxnlq40K9zmLFsM5Z/OiQ7pcWSK/tIm9MQlzmxXC+BQQ2gccM5us5428P6A822Sg26W/0GQ6HFHmBMTWIEBUVRVoxqkrWH9gkW2zRci0UEa6l4GeS4CPYMMzHR6ytb7De7zMcjUN/2MT7Rc4ai+e9R2wCvvnHOY8zFucrjA15g6KsGY9yNnsjekWf3sEu7c91Sfe0iC9OURdGsKqgK7NYvSFkqzY8/ojF7q+oDhTkx8YM8yGDashwMGQ0HDEejynL0OxhrQtZR2Uo65ooKomThKrv8F5opR2in+3CXoWvPRIL9lMl6w+ucWK8QX9zyCgvQzVfo3x5GefrvTIiaB584/17h3F1yB0YQ15WDMcF/daIVqdPe9wiO9ai9VBKkqTEaYzONCoOiX5vHbZ02NJQlRVFXVCYgrzKyfOc8SinyIMJW9XBgnK2OeVEQMRTW4uqLbEJnriWmIW9nvQtoZJPYsE8VLH2iec4nq+xvtZnMB43st++LNk/gVesUXsewvnjoVhqkj+u6lC5NsoLkuGINElI0jDiOCaKIrToUHskoS/XeYexhtoY6qqiKqqA8CocL2Mm7U3zB3YA+KYGwzX1SF4QVREnNWtPbPDk//o4F995KW7T8vS/PkR/o89Gf4P+YMi4CT1MAm9nK/sn8MpzwDx4kObIGeM8tQ0l5booA8Kb2I7WGq3DkTWqOS3Fez87TMlYjDWNn2CxxmJdc3SNb3a95/liwnu8CixZGcs4L1FRzjNfPcL4AwVYYXCgT+EKhv0ho3FOWdfT9OO52LznPB9wpjCt4LMecQ4RjxiH1CY0+qlQ8y+i5g5uItTdeJpzgWbEmCB82ja6ZZc+H2G2MZOpLUiFY0TVsgz+fIyIYJWlLMrAWWWNMW6ac3i5ux++3xxwMjSiScSDE0RC1kSanGz4Mfe+jUiZ1GGe/PO0EORper8dvq5DRq4y6EiFdgZjMdZOuWvWJntu8PZ90QEvBn76z6T+1s9fYbpwYY59Trr/DM1Cj4RmP+MwtkYpOyV04CaHm3CVn+Qezg28TA6Ye5EXqiCZ4ujFDLVw88lHRm1B/cnznHIXTrjkRZ421QV+y9/wwTKy0IjC+WdP7lDTqmznT5rjLOGM/YDJAqURDZOO+Pm/b33p2WkiM5k8m2zLYXzNYX1b8DpZ6MmH8Z3MEI1+kOb3LYwymWIanJrs5K3z+Caxg0iow2rWNn3dyfPxiJ+ta0LVsyHHmYsgEdRkKIWWoCQVMwXZrHdqKoZqgVByMiUEIZ6PEpRuDuRrTtKaUnOyMOcC+zuHs1tPJxHCgSATZa21NEr7pBMWHTgfyiWtnSjtyfswTWeG8+v09By7ZmdsmSjcZ5t3sVMxdTZH1py2CBImCRBBK0WsIxKliXUYWhRq7pxPh8c6F2ryraVytjnqq6mel4B4FWtUHKGTCBVpRKvZwXwADdK9sdjKILXB1RbnLPhQKxtpRRwrkkQRx5ooagjRcIJvPHBrPXXtqCtLVbtQPhm8KUTp6dEKOgqHBaooajZE8z4TfWAN1hhcXWHqGmdqPLYhwvPKrl+cAKfNAZMdrzRpFNOOYtppQltFZFaRKE3UiBCPx3lPJY4ycuQqFGmN65rCGgwetEIlEbqVEHdTSGN8HKFiHWr1J7LDOqS2UBuisqYelti8QkLZG7EW0kTTbmvanZhWAlkCcSwhcyZh9xsLVeUoamFcOMZDw7iw1LXDegl1o0lG0moRt9qgW0icoXQciEAjRm2Nq0uwOabIkfEYU+b4qinPcJwRJ0RuGux+YULMdn84Z60Tpyy1WiwWmuWlHgt7lsiUJp4jgPWeCs9wfcT6wTU2WjFaV1BXlOLwsUZ1UqLFFiZJWblgicXVHpLopumheS3j8JVh89iQtaMbJGlJ3c9x4wJlLWksdDuapYWIpcyzvHsbnaUWSQJaBzHkHBjjKQpP/9l11k8M2Ugz1KZhXDhqp5EoI+70iFqL6HSZHRf2SLsJEunZl3U5jzMOk9cce3qEH66TJevkfT2tCvee0zzIL+A8Cg0+6sVjjs0Rk1pFZFFCr9VmW52w99aL2PYTMdHmoQmVtt5nLKsL29h28Gqe/siTiIxxWoM4bBahllr4xQ7XvXsf/vqaw5210Gl4EvFxniuGK/j7t/Nnnz5IrDROKbSp6aSwtKDZuZpw4XuvpHvtYVR2pHkXPyOkF/CKHScu5fh9NYe+9ASoDN93KBsjaRfV2sbyhTt4/R09ju71jJRHiQ+noDQ4815Ifcp1axlPfLTNwQdjEgfWWsS6cGDHC5jIJ29rj7eRR20Ialsoqjg1GyhRiGi0jsjSlF4RsfsnL2bnu4/A+/4FHDoeFvw8zIGKNYv/7A70P72d8q7vUHY0BovpxRRpi7f+7Yv5wnsf4QPH/pD+uJwhbn4i71lKMj50x3t5c3Q5X/l/nyRbgLgs6bQ9yx3PRb90DZ3r/gWc+NdQzvV/zYOHaHUvF/xP/wFrLqX80lPUvgV1gksXyZa288b39/g/peS+h+3MgpqixU//9rqdit/81RbV/7Gdpx8t0WmBhHqZoAteHPteocTjNpRDnhaJm9agF2vADhwQS0y302X7ezL4lX+Jf+wodDqQZpDNjTQL538Swa/8Dt30EZb/5m6yWpNkKSQJO/dsY3zTkH909GP0S4MmQ/kE5dO5kaDJ2Cgrfum5j2JuLti+awVJE5J2ShYJK6+9mM6bPod/9kNNzYo69SDCDw5C/vdZvaVHt9chbYUTcx1drrqhyx92av7TNy0dEVrNaAvNEDIRukr44pOODx4vec172qB66DQDFc+a9V4Elw4IOJenlffysBDhUW6+x2k6mtZL37QVKSskuxaIRkfg4HFkWy9oOO+fP5yDJMJHMTz4CNllPbQJx4xZiVjd2eXB9BmUMcQ6wTb9hScPiyPSKdQVD7cOs3pBDyM6KHElZHuWgC8BTfvTXKvH1mGQSEFxiHjbftKlxWC+xjEqSmlfqPjzNcdSGjb9pF9tfgZPkPUrLeHRNU+9A9J2ilOzjp+T+8VOHh7lhAjv5WFlvXy5aWA75dcSTvu+Ji8hgi0dPslmnDkxHZ83JFwzBrotbAFWmjYeL1SVp0tKUxeHeonh8XR9Slk5PKEZxHrBVg6kx6yQ9oVG+NLNkE/oYGqHRZqQOPg6NHUaN2vUP9XQEjzhREFkJwc5yrTr8zSGOBGsly8rceqzhS1L0Kc8N2JSbu28UDsotdB/us9wdAH87FvxR54Nh1z3x88fgwJ/8BhyyQ7cm3+U9a8cp0igLC3iHfv3b/CmZ1/NFYt7qKo1nK1wtjzFqKiqNa5Z3sfrD+/jwIFNcI6yMBROsf7tZ3Gj25FWC1+XQQydclh8bWD5vQy+s4fBiQ3KGsrSYF3JoW9Y3rszxms4kXtGFQxPMQYVHC8dt706YvCgZ5yHE3knTeeTHoEXFOdoVdiyFKc+KwC/fuE9X8x0+y2lKxzhYIQtoCQcjteKY5ayFtt1m727t3HF3dtIP/X78NWHw7bY4tpLWPTObfj3/QIH713lifsOcqJt6GMxnZi6m3Hxj+zi4n8Cv5F+hkfqY3iRWYigCQco77k62cmvjX+cx/8vy8FvPUs8ztFVyUJLWG1ZLrn5Uvb+4pPgfwPcM0wDPFOQoI+St1Mc+gCPffgZnjk4ZH2oyOsE1VrEJTt46y8scehGy+8dNOTWh+Mq/Mn4gJ/YHXHj/oj7PzwiXz9Mvn6cctjHlAXWmhfxBcSmKlOFHX/5fz90+9sE4J9d+LH3tfXC74zcwKogRLfeIsH7TXREJ05YarXYRsrOpUV2376H3h5P1IQnplYfYJyjGGueu+84hx88ylpm2ChLcnHYVBMttrCdFjsv3sbrbtxGvNM3R9QzMx8dYC31EeGb9x/n2IE11GiMHeRoY2glsLQYs63t2H31bna8dQfpkiVqulGn01ioa2H4lOeZB57kuaNj1gee/tBR2QhJOiS9RUi3c9Xf6rHnzYJvN065zN7HW6CGtUfgwc+NqQbHKAcnKAZ96mKMreupl34qcHjbUT09tv1f/ueHbvuIANy57xNL1vsnlOhl563nFEdlK6WIlCKNItpRwkKa0dMx3VzTjVMyFRHLTFYb76m8Y1SVDGLDMDL0y5KxNVQ4fKRQrYS4l0ErxSYpcSdD0mirJ9w4YvWoQFcl5CX1oMAVFcpZkkhoZ5reQkwv83RTodOOSdOmJblxxGoDReEYjgzDWugPHcNhTVF6jFPh4KWsTdrt4fUCKukStxJUpBvuJsSgjMOUNXU+Qvk+1ahPNRpSFzmmqnBu8lUnp8a/Ei3O23UtcsndB356I7qT+6O7D9y48b/t/fiHEun+85HfsGpLMGb67HCmj3E4X1N7GEeGzSwmUYa4CcxN9LIlnM1QaUtZG/JxTWmbAzrwYASxHlM7olZNlFW48TgsWM1vXYczFlUZ6rwOFXJljTcWvKOuJTSD1I5hKyLLNPHQhnjQXCjCOk/dlLbneU1RWMrSYkxoKxLjMMZS1zVJNkanKa4MZ8GJqCklnTN4U2OqElMU1GWBqUpsbV4yWeNwLpNulPvND9194Kc37uT+SMDLndwlw52XtJJk8eFIxftqX3k5BRfIXBQ0UopI6WaEQNwkIjoJQYdIqMM0pxpa10REGw9VlEK0RkXN0OELHZ6X9bIhIOeMxRmLn3yhTojpobUQaUUUhbElIkoIIDsXAnLGOkztpuXuodgXaM45VTo0c+tIN6egzL3PJJprLc6aJigXfp8E4l5I9ntwsSRiXH2gqjav7h59Ir+bu3wE4r/NPepjR28f/S97PvG+mPjTHmM9Xp1MycmJLWJDpLMSjxLXEIZZXgCmYd4QkvazXO0kDo+ExIdtcsDKTGPxW8La3s8W7mZh30luQGjKHK1D1R6l3DQUPcsfB+Q5T2iHbeZyc19rIoSwuViHknr2fTVbwtFNeHyad54hPYyTQtfz6EecEEfWl+/7zaN/b3Qb9+jwtwbu5M7obu42H7jwjz7Y0cu/NnIbL/51tpOkDEx3yPPyKM3Cp5mtU+yOSb53Mt8LTTRLnpz6S3kmyJ7Ox/MYaTrZ85Ixp5xH5v849y6TOWYJp5eMO+DrjlqKR3b9Nz546Kc+MMH1SUv1cid3abjLjS/81L2Z7t2Su82aM/hO4VMS4CzgL+s8ZzeHr1tqMS7s4JPtQ+++Fe5Sd3OXneTXtvCLx8td3CVHdl2bLUTJvZnu3jR+KU74IbwgeHzdVktxYYef7Zvq1l1HvlHcxV1epsd9naRoJxd+98itY+v778nt6L5Mr8QOZS1y6ljRD8fzRoMrm+mVOLej+6zvv+d3j9w6nsfxDOengDu5U93N3Q6Q9+/7k3+pST/gsBhfGBC9Ndv6Q5hAY2LYSLJIobGUH/ytA+/8p4Cfw+kWeEFENmkFBPH/897/egvo30pU6/LKj7G+Ng0RzuJYqx848DRlAlriKJE2lcu/C/b9Hz548yfn8Xiqm1+wJkUQL4i/jXv0hw/e/Mkql2srV/y69+poqpaiSHW0R0vokxbrglHpz+U5pH9Jh2/W2jTna4lUR6dqKfJeHa1c8etVLtd++ODNn7yNe/QEjy+M59OA27hHf4zbLcA/3v3xbSpevl28/JzDvSlSaRvAeYvzhnDu1Q8uCAolEaoJmRlXjhXq6178R129fs9vH/6ZE7AVZy8+32mDlzt5QN/NjdN83y/ve+BKDTd6uM5791pgj8cvS/guoh8oaCIjRpB14GkR9YjAVyzc/zsHbnh08rk7uT+6mxumZuZLwf8PBHWRk9WXX+8AAAAASUVORK5CYII=';
const board=document.createElement('canvas');board.id='board';board.width=1080;board.height=1920;
let meta={ref:'',pic:null,ev:[],tp:null,w:'',agc:0},sum=0,count=0;
const TV=!!(window.Pom&&Pom.isTv&&Pom.isTv());
function drawBoard(){if(TV){drawWide();return}const x=board.getContext('2d'),twin=view===3,[db,pct]=lastG;
  const R=(a,b,w,h,r,fill,stroke)=>{x.beginPath();x.roundRect(a,b,w,h,r);if(fill){x.fillStyle=fill;x.fill()}if(stroke){x.lineWidth=4;x.strokeStyle=stroke;x.stroke()}};
  const T=(s,a,b,size,col,al,max)=>{x.font=size+'px Chakra,sans-serif';x.fillStyle=col;x.textAlign=al||'center';x.textBaseline='middle';x.fillText(s,a,b,max||1040)};
  x.fillStyle='#23000e';x.fillRect(0,0,1080,1920);
  x.shadowColor='#0a9bff';x.shadowBlur=24;R(20,20,1040,250,34,'#08102a','#0a9bff');x.shadowBlur=0;
  R(45,48,200,120,14,'#101c3c','#1d6b9c');
  if(meta.pic&&meta.pic.complete&&meta.pic.naturalWidth){const i=meta.pic,k=Math.min(180/i.width,104/i.height);x.drawImage(i,145-i.width*k/2,108-i.height*k/2,i.width*k,i.height*k)}
  const d=new Date();
  T(now.name,270,80,46,'#fff','left',510);T(now.sat,270,145,38,'#ffe600','left',510);
  T(d.toLocaleTimeString('en-GB'),1035,80,46,'#ffe600','right');T(d.toLocaleDateString('en-GB').replace(/\//g,'-'),1035,142,30,'#10bfff','right');
  x.fillStyle='#1d6b9c';x.fillRect(45,187,990,3);if(LOGO.complete)x.drawImage(LOGO,45,200,60,60);
  T('Pom',120,232,40,'#ff1f4f','left');x.font='40px Chakra,sans-serif';T('Stream',120+x.measureText('Pom').width+4,232,40,'#ffe600','left');T('t.me/VuSolo',1035,232,32,'#fff','right');
  const hmax=Math.max(...BARS.map(b=>b[0]));
  const column=(x0,w,y0,h,val,mirror)=>{const step=h/60,lit=Math.round(val*60);BARS.forEach(([bh,c],i)=>{const y=y0+h-(i+1)*step,L=w*bh/hmax,a=mirror?x0:x0+w-L,on=i<lit;
    x.shadowColor=c;x.shadowBlur=on?14:0;R(a,y+3,L,step-6,6,on?c:'#092342');x.shadowBlur=0;if(on)R(mirror?a+L-12:a,y+3,12,step-6,5,'#d7ebff')})};
  const big=db==null?pct+'%':db.toFixed(2),unit=db==null?'SNR':'dB',u=db==null?'%':'',val=v=>v==null?'-':v.toFixed(2)+u;
  const avg=count?sum/count:null,pk=count?peak:null,mn=count?low:null,lock=pct>0?'LOCKED':'NO LOCK',lc=pct>0?'#00ff2a':'#ff3048';
  if(twin){column(30,300,370,1250,pct/100,false);column(750,300,370,1250,meta.agc/100,true);
    T('SNR',180,325,48,'#00ee44');T('AGC',900,325,48,'#10bfff');
    T(big,540,450,120,'#ffe600','center',390);T(unit,540,555,80,'#00ee44');T(lock,540,690,56,lc);
    T('SNR',540,830,34,'#10bfff');T(pct+'%',540,925,130,'#fff');T('AGC',540,1080,34,'#10bfff');T(meta.agc+'%',540,1160,100,'#ffe600');
    [['PEAK '+val(pk),38,'#10bfff'],['AVG '+val(avg),34,'#fff'],['MIN '+val(mn),34,'#fff'],['BER '+($('ber').textContent||'-'),34,'#fff']].forEach(([s,z,c],i)=>T(s,540,1320+i*65,z,c))}
  else{column(30,310,300,1330,pct/100,false);
    T(big,625,420,190,'#ffe600','center',500);T(unit,975,455,100,'#00ee44');T(lock,725,575,60,lc);
    T('PEAK '+val(pk),725,645,40,'#10bfff');T('MIN '+val(mn)+'   AVG '+val(avg),725,710,34,'#fff','center',640);
    T(pct+'%',725,890,220,'#fff');T('AGC  '+meta.agc+'%',725,1100,64,'#ffe600');
    meta.ev.slice(0,2).forEach((e,i)=>{const y=1250+i*170;T((i?'NEXT  ':'NOW  ')+fmtTime(e.begin_timestamp),725,y,i?32:40,'#10bfff');T(e.title||'-',725,y+70,i?34:44,'#fff','center',640)})}
  const t=meta.tp||{},type=parseInt(meta.ref.split(':')[2]||'0',16);
  const tiles=[['FREQUENCY',t.freq],['POLARITY',t.pol],['SYMBOL RATE',t.sr],['FEC',t.fec],['SYSTEM',t.sys],['MODULATION',t.mod],['PICTURE',meta.w],['CODEC',{1:'MPEG-2',17:'H.264',22:'H.264',25:'H.264',31:'HEVC',32:'HEVC'}[type]]];
  tiles.forEach(([k,v],i)=>{const a=20+(i%4)*262,b=1662+Math.floor(i/4)*112,[f,s]=[['#a0032f','#ff5c7c'],['#0058ab','#5cb8ff'],['#008b32','#55e88a'],['#a0890c','#ffe55c']][i%4];
    R(a,b,254,102,18,f,s);T(k,a+127,b+30,28,'#fff','center',238);T(v||'-',a+127,b+72,38,'#fff','center',238)})}
async function boardInfo(ref){if(meta.ref!==ref){meta={ref,pic:null,ev:[],tp:null,w:'',agc:meta.agc};
    picon(ref,now.name).then(d=>{if(d&&meta.ref===ref){const i=new Image();i.src='data:image/png;base64,'+d;meta.pic=i}})}
  if(ref.startsWith('1:0:')&&!iptv(ref))meta.tp=(await loadTp()).get(refKey(ref))||null;
  try{meta.ev=((await api('/api/epgservice?sRef='+enc(ref))).events||[]).filter(e=>e.title&&e.title!=='N/A').slice(0,2)}catch(e){}}
window.gauge=(db,pct)=>{lastG=[db,pct];meta.agc=agcNow||0;const v=db!=null?db:pct;if(v>0){sum+=v;count++}
  if(view>1){drawBoard();return}const g=$('gauge');if(view===0)classicGauge(db,pct);else{g.replaceChildren();orb(g,db,pct)}};
const chips=el('div','chips'),names=['Classic','Red orb','Spectrum','Twin'];
names.forEach((n,i)=>{const b=el('button','chip',n);b.onclick=()=>{view=i;localStorage.view=i;mark();gauge(...lastG)};chips.append(b)});
function mark(){[...chips.children].forEach((b,i)=>b.classList.toggle('on',i===view));$('sig').classList.toggle('board',view>1)}
if(view>3)view=0;
[info,$('gauge').parentElement,$('snrT').closest('.card'),$('peak').closest('.stats')].forEach(e=>e.classList.add('classicOnly'));
$('sig').prepend(chips,board);mark();gauge(0,0);
document.fonts.load('40px Chakra').then(()=>gauge(...lastG));
$('reset').addEventListener('click',()=>{sum=0;count=0});
const share=el('button','wide','Share this signal report');$('sig').append(share);
share.onclick=run(async()=>{await sigInfo();if(view>1){drawBoard();Pom.picture(board.toDataURL('image/jpeg',.92).split(',')[1],true);return}const c=document.createElement('canvas');c.width=1080;c.height=1500;const x=c.getContext('2d');
  const t=(s,px,py,size,col,al)=>{x.font='bold '+size+'px sans-serif';x.fillStyle=col;x.textAlign=al||'center';x.fillText(s,px,py,980)};
  const bg=x.createRadialGradient(540,715,80,540,715,900);bg.addColorStop(0,['#1b1240','#3d0716'][view]);bg.addColorStop(1,'#08050f');x.fillStyle=bg;x.fillRect(0,0,1080,1500);x.drawImage(LOGO,330,45,64,64);t('PomStream',560,80,48,'#ff1f4f');t(now.name,540,180,64,'#fff');
  t([now.sat,now.tp].filter(Boolean).join('  |  '),540,250,42,'#ffe000');t(now.extra,540,310,30,'#b9b4e0');
  const s=$('gauge').cloneNode(true);s.setAttribute('xmlns',NS);s.setAttribute('width',900);s.setAttribute('height',750);
  const im=new Image();await new Promise((ok,no)=>{im.onload=ok;im.onerror=()=>no(new Error('picture failed'));im.src='data:image/svg+xml;charset=utf-8,'+encodeURIComponent(new XMLSerializer().serializeToString(s))});
  x.drawImage(im,90,340,900,750);
  [['SNR',$('snrT').textContent],['AGC',$('agcT').textContent],['BER',$('ber').textContent],['PEAK',$('peak').textContent],['MIN',$('min').textContent]].forEach(([k,v],i)=>{t(k,120+i*210,1190,32,'#7ecbff');t(v,120+i*210,1250,40,'#fff')});
  t(new Date().toLocaleString('en-GB'),540,1370,34,'#fff');t('t.me/VuSolo',540,1430,34,'#ff9db0');
  Pom.picture(c.toDataURL('image/jpeg',.92).split(',')[1],true)});

/* ===== dish beep: faster and louder with stronger signal ===== */
let audio=null,gain=null,beepAt=0;
$('beep').onclick=()=>{beeping=!beeping;$('beep').textContent='Dish beep: '+(beeping?'on':'off');
  if(beeping&&!audio){audio=new AudioContext();const o=audio.createOscillator();gain=audio.createGain();gain.gain.value=0;o.type='square';o.frequency.value=950;o.connect(gain).connect(audio.destination);o.start()}
  if(audio)audio.resume()};
setInterval(()=>{if(!gain)return;const v=Math.min(lastG[1]/100,1),t=Date.now();let on=false;
  if(beeping&&page==='sig'&&!document.hidden&&v>0){const period=90+1100*Math.pow(1-v,1.3);
    if(v>=.99)on=true;else{if(t-beepAt>=period)beepAt=t;on=t-beepAt<60}}
  gain.gain.setTargetAtTime(on?.04+.36*v*v:0,audio.currentTime,.004)},20);

/* ===== picons ===== */
const PDIRS=['/usr/share/enigma2/picon','/usr/share/picon','/media/usb/picon','/media/hdd/picon'];
const icons=new Map(),queue=[];let active=0;
function picon(ref,name){if(!icons.has(ref))icons.set(ref,new Promise(done=>{queue.push({ref,name,done});pump()}));return icons.get(ref)}
async function pump(){if(active>=3||!queue.length)return;active++;const {ref,name,done}=queue.shift();
  const p=ref.split(':').slice(0,10);if(p[0]!=='1')p[0]='1';
  const files=[p.join('_').toUpperCase(),name.toLowerCase().replace(/[^a-z0-9]/g,'')].filter(Boolean);let found='';
  search:for(const f of files)for(const path of ['/picon/'+f+'.png',...PDIRS.map(d=>'/file?file='+d+'/'+f+'.png')])
    try{const d=await raw(path);if(d.startsWith('iVBOR')){found=d;break search}}catch(e){}
  done(found||NOPICON);active--;pump()}
/* channels without a picon show the channel name of the author */
const NOPICON=(()=>{const c=document.createElement('canvas');c.width=220;c.height=132;const x=c.getContext('2d');
  x.fillStyle='#2a0712';x.beginPath();x.roundRect(2,2,216,128,22);x.fill();x.lineWidth=4;x.strokeStyle='#ff1f4f';x.stroke();
  x.fillStyle='#fff';x.font='bold 34px sans-serif';x.textAlign='center';x.textBaseline='middle';x.fillText('@VUSOLO',110,66,200);
  return c.toDataURL('image/png').split(',')[1]})();
const seen=new IntersectionObserver(es=>es.forEach(async e=>{if(!e.isIntersecting)return;seen.unobserve(e.target);
  const r=e.target,d=await picon(r.dataset.ref,r.dataset.name);if(d){const i=el('img','picon');i.src='data:image/png;base64,'+d;r.querySelector('.num').replaceWith(i)}}),{rootMargin:'200px'});
const classicDraw=window.draw;
window.draw=()=>{classicDraw();seen.disconnect();document.querySelectorAll('#list .ch[data-ref]').forEach(r=>seen.observe(r))};
$('find').oninput=()=>draw();

/* ===== streaming and multi view ===== */
let playing=[],choices=[];
const classicStream=window.stream;
window.stream=(ref,t,p,n)=>{playing=[ref];classicStream(ref,t,p,n);
  const c=channels.find(c=>c.servicereference===ref);picon(ref,c?clean(c.servicename):t||'').then(d=>{if(playing[0]===ref)Pom.logo(d)})};
function nameOf(r){return nameOf_(r)}
const nameOf_=r=>clean((channels.find(c=>c.servicereference===r)||{}).servicename||'Channel');
const urlOf=r=>iptv(r)||dvbUrl(r);
const band=t=>t.pos+':'+('HL'.includes(t.pol)?'H':'V')+(t.freq>=11700?'hi':'lo');
/* 0 same frequency, 1 same satellite, band and polarity, 2 other */
function rank(map,a,b){if(iptv(b))return iptv(a)?1:2;if(!iptv(a)&&refKey(a)===refKey(b))return 0;const x=map.get(refKey(a)),y=map.get(refKey(b));return x&&y&&band(x)===band(y)?1:2}
async function candidates(base){const map=await loadTp();return channels.filter(c=>!c.servicereference.startsWith('1:64:')&&!base.includes(c.servicereference))
  .map(c=>({ref:c.servicereference,r:rank(map,base[0],c.servicereference),t:map.get(refKey(c.servicereference))})).sort((a,b)=>a.r-b.r)}
const label=c=>['\u25CF','\u25D0','\u25CB'][c.r]+' '+nameOf(c.ref)+(c.t&&!iptv(c.ref)?'  ('+c.t.freq+' '+c.t.pol+')':'');
function startMulti(list){playing=list;Pom.multi(list.map(urlOf).join('\n'),list.map(nameOf).join('\n'),cfg.user,cfg.pass)}
window.multi=run(async(ref,n)=>{const list=[ref,...(await candidates([ref])).filter(c=>c.r<2).slice(0,n-1).map(c=>c.ref)];
  if(list.length<2){say('Use "choose channels" to pick another frequency');return}startMulti(list)});
window.pickMulti=run(async()=>{closeCtxMenu();const base=ctxRef,chosen=new Set(),all=await candidates([base]);
  $('sheetTitle').textContent='Choose up to 3 more  (\u25CF same frequency, \u25D0 FBC group, \u25CB other)';
  const go=el('button','wide','Start multi view');go.onclick=()=>{if(!chosen.size)return;$('sheet').classList.remove('on');startMulti([base,...chosen])};
  $('sheetList').replaceChildren(go,...all.slice(0,200).map(c=>{const b=el('button','',label(c));b.onclick=()=>{if(chosen.delete(c.ref))b.classList.remove('on');else if(chosen.size<3){chosen.add(c.ref);b.classList.add('on')}};return b}));
  $('sheet').classList.add('on')});
window.pomAdd=run(async()=>{if(!playing.length||playing.length>=4){say('Four pictures at most');return}
  choices=(await candidates(playing)).slice(0,200);if(choices.length)Pom.choose(choices.map(label).join('\n'))});
window.pomPicked=i=>{if(choices[i])startMulti([...playing,choices[i].ref])};

/* ===== settings ===== */
function linkCard(title,url){const b=el('button');b.append(el('small','',title),document.createTextNode(url.replace('https://','')));b.onclick=()=>Pom.open(url);return b}
if(GITHUB)$('about').append(linkCard('GitHub',GITHUB));
if(PLUGINS.length){const c=el('div','card about');c.append(el('h3','','More plugins by VuSolo'),...PLUGINS.map(([n,d,u])=>linkCard(n+' - '+d,u)));$('set').append(c)}

/* ===== Android TV: wide signal pages and remote-control focus ===== */
function drawWide(){const x=board.getContext('2d'),twin=view===3,[db,pct]=lastG;if(board.width!==1920){board.width=1920;board.height=1080}
  const R=(a,b,w,h,r,f,s)=>{x.beginPath();x.roundRect(a,b,w,h,r);x.fillStyle=f;x.fill();if(s){x.lineWidth=4;x.strokeStyle=s;x.stroke()}};
  const T=(s,a,b,z,c,al,max)=>{x.font=z+'px Chakra,sans-serif';x.fillStyle=c;x.textAlign=al||'center';x.textBaseline='middle';x.fillText(s,a,b,max||1800)};
  x.fillStyle='#23000e';x.fillRect(0,0,1920,1080);R(30,25,1860,150,34,'#08102a','#0a9bff');R(55,40,200,120,14,'#101c3c');
  const i=meta.pic;if(i&&i.naturalWidth){const k=Math.min(180/i.width,104/i.height);x.drawImage(i,155-i.width*k/2,100-i.height*k/2,i.width*k,i.height*k)}
  T(now.name,285,70,54,'#fff','left',700);T(now.sat,285,135,42,'#ffe600','left',700);
  if(LOGO.complete)x.drawImage(LOGO,1040,60,80,80);T('PomStream',1140,80,46,'#ff1f4f','left');T('t.me/VuSolo',1140,130,30,'#fff','left');
  const d=new Date();T(d.toLocaleTimeString('en-GB'),1860,75,64,'#ffe600','right');T(d.toLocaleDateString('en-GB'),1860,135,36,'#10bfff','right');
  const u=db==null?'%':' dB',val=v=>count?v.toFixed(2)+u:'-';
  T(db==null?pct+'%':db.toFixed(2)+' dB',480,285,170,'#ffe600','center',800);T(pct>0?'LOCKED':'NO LOCK',1180,240,60,pct>0?'#00ff2a':'#ff3048');
  T('PEAK '+val(peak)+'   MIN '+val(low),1180,310,36,'#10bfff');T(pct+'%',1720,260,120,'#fff');T('AGC '+meta.agc+'%',1720,350,44,'#ffe600');
  const max=Math.max(...BARS.map(b=>b[0]));
  const row=(base,h,value,down)=>BARS.forEach(([bh,c],n)=>{const L=h*bh/max,on=n<Math.round(value*60);R(65+n*30,down?base:base-L,22,L,6,on?c:'#092342')});
  if(twin){row(640,240,pct/100,false);row(660,210,meta.agc/100,true);T('SNR',35,610,26,'#00ee44');T('AGC',35,690,26,'#10bfff')}else row(820,420,pct/100,false);
  const t=meta.tp||{};[['FREQUENCY',t.freq],['POLARITY',t.pol],['SYMBOL RATE',t.sr],['FEC',t.fec],['SYSTEM',t.sys],['MODULATION',t.mod],['PICTURE',meta.w],['BER',$('ber').textContent]].forEach(([k,v],n)=>{
    const a=30+n*233;R(a,905,225,130,18,['#a0032f','#0058ab','#008b32','#a0890c'][n%4]);T(k,a+112,940,26,'#fff','center',210);T(v||'-',a+112,995,42,'#fff','center',210)})}
if(TV){document.body.classList.add('tv');
  const prevDraw=window.draw;window.draw=()=>{prevDraw();document.querySelectorAll('#list .ch[data-ref]').forEach(r=>r.children[1].tabIndex=0)};draw();
  const seenEl=e=>e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden';
  const layer=()=>[$('sheet'),$('ctxMenu')].find(e=>e&&seenEl(e));
  window.tvKey=key=>{const top=layer(),all=[...(top||document).querySelectorAll('button,input,[tabindex]')].filter(seenEl),cur=document.activeElement;
    if(!all.includes(cur)){all[0]&&all[0].focus();return ''}
    if(key==='ok'){if(cur.tagName==='INPUT')return 'input';cur.click();return ''}
    const c=e=>{const r=e.getBoundingClientRect();return [r.x+r.width/2,r.y+r.height/2]},[a,b]=c(cur);let best=null,score=1e9;
    for(const e of all){if(e===cur)continue;const [p,q]=c(e),dx=p-a,dy=q-b,main={up:-dy,down:dy,left:-dx,right:dx}[key],side=key==='up'||key==='down'?Math.abs(dx):Math.abs(dy);
      if(main>4&&main+side*3<score){best=e;score=main+side*3}}
    if(best){best.focus();best.scrollIntoView({block:'nearest'});if(!top&&!best.closest('nav'))scrollBy(0,key==='down'?40:key==='up'?-40:0)}else scrollBy(0,key==='down'?200:key==='up'?-200:0);return ''};
  window.tvBack=()=>{const top=layer();if(top===$('sheet')){top.classList.remove('on');return true}if(top){closeCtxMenu();return true}if(page!=='ch'){show('ch');return true}return false};}
