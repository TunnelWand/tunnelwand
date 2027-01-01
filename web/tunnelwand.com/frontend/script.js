// TunnelWand home page: the scroll journey and the beta sign-up.
{
const $=s=>document.querySelector(s), $$=s=>[...document.querySelectorAll(s)];
const stage=$('#stage'), track=$('#track'), cv=$('#cv'), cx=cv.getContext('2d');
let tl0=null,W=0,H=0,tall=false;
// The logo's geometry, in its own 64 unit grid. The beam runs between two lines, top and bottom.
const top=u=>17+.353*(u-10.67), bot=u=>20.5+.609*(u-9.2);
const arc=[19.6,18.75,17.9].map(v=>[32-Math.sqrt(576-(28-v)**2),v]);
// Everything the scroll moves
const S={x:0,y:0,s:1,beam:0,k:0,T:0,E:.004,tilt:0};
const w1={x:.5,y:.47,a:25.4,f:0,l:0}, w2={x:.7,y:.42,a:25.4,f:0,l:1}, w3={x:-.02,y:.1,a:20,f:0,l:1}, w4={x:.7,y:.5,a:25.4,f:0,l:1}, w5={x:.7,y:.5,a:25.4,f:0,l:1};
const fit={}, end={beam:0};
const mix=(a,b,t)=>a.map((v,i)=>v+(b[i]-v)*t), rgb=c=>`rgb(${c.map(Math.round)})`;
const BLK=[26,24,22], TONE=[[222,166,115],[168,94,55],[123,67,39],[76,42,27],[44,29,22],[26,24,22]];
const tone=q=>{q=Math.max(0,Math.min(.9999,q))*5;const i=q|0;return mix(TONE[i],TONE[i+1],q-i)};
let grain=null;const gi=new Image();gi.onload=()=>{grain=cx.createPattern(gi,'repeat');last='';draw()};gi.src='img/grain.jpg';

function archPath(x,y,s){cx.beginPath();cx.arc(x,y-6*s,24*s,Math.PI,0);cx.lineTo(x+24*s,y+26*s);cx.lineTo(x-24*s,y+26*s);cx.closePath()}
let last='';
function draw(){
  const key=[W,H,S.x,S.y,S.s,S.k,S.T,S.E].join();if(key===last)return;last=key;
  const d=Math.min(devicePixelRatio||1,2);cx.setTransform(d,0,0,d,0,0);cx.clearRect(0,0,W,H);
  archPath(S.x,S.y,S.s);cx.fillStyle=rgb(BLK);cx.fill();
  if(S.k>0){
    const vx=W*w1.x,vy=H*w1.y,big=Math.hypot(W,H)/26,r=.76,e=S.E*H/56,span=Math.log(big/Math.max(e,.3));
    const f=S.T-Math.floor(S.T);
    for(let j=0;j<40;j++){const s=big*Math.pow(r,j-f);if(s<e*1.12)break;
      const q=Math.log(s/Math.max(e,.3))/span,c=mix(BLK,tone(q*1.02),S.k);
      archPath(vx,vy,s*1.012);cx.fillStyle=rgb(mix(c,[14,8,5],.55*S.k));cx.fill();
      archPath(vx,vy+s*.12,s*.992);cx.fillStyle=rgb(mix(c,[14,8,5],.25*S.k));cx.fill();
      archPath(vx,vy+s*.2,s*.975);cx.fillStyle=rgb(c);cx.fill();
      archPath(vx,vy,s*1.012);cx.strokeStyle=`rgba(255,222,180,${.2*S.k*(1-q*.8)})`;cx.lineWidth=1.1;cx.stroke()}
    archPath(vx,vy,e);cx.fillStyle=`rgba(243,220,185,${Math.min(1,S.k*1.4)})`;cx.fill()
  }
  if(S.k>0){const g=cx.createLinearGradient(0,H*.66,0,H);g.addColorStop(0,'rgba(20,11,7,0)');g.addColorStop(.45,`rgba(20,11,7,${.72*S.k})`);g.addColorStop(1,`rgba(20,11,7,${.8*S.k})`);cx.fillStyle=g;cx.fillRect(0,H*.6,W,H)}
  if(grain&&S.k>0){cx.globalCompositeOperation='multiply';cx.globalAlpha=.55;cx.fillStyle=grain;cx.fillRect(0,0,W,H);cx.globalAlpha=1;cx.globalCompositeOperation='source-over'}
}
// A beam from the arch, exactly as in the logo
function logoBeam(el,x,y,s,l,far){const p=(u,v)=>`${(x+(u-32)*s).toFixed(1)}px ${(y+(v-34)*s).toFixed(1)}px`;
  if(l<=.002){el.style.visibility='hidden';return}el.style.visibility='visible';const e=10.7+(far-10.7)*l;
  el.style.clipPath=`polygon(${[p(10.67,17),p(e,top(e)),p(e,bot(e)),p(9.2,20.5),...arc.map(a=>p(...a))].join()})`}
// Light from any point: a streak when f is small, the whole screen at 180
function light(el,w,da=0){
  if(w.f<=0||w.l<=0){el.style.visibility='hidden';return}el.style.visibility='visible';
  if(w.f>=179){el.style.clipPath='none';return}
  const X=w.x*W,Y=w.y*H,n=Math.max(1,Math.ceil(w.f/10)),R=w.l*Math.hypot(W,H)*(1.25+(w.o||0)*2),o=[`${X}px ${Y}px`];
  for(let i=-n;i<=n;i++){const a=(w.a+da+w.f*i/n)*Math.PI/180;o.push(`${(X+R*Math.cos(a)).toFixed(1)}px ${(Y+R*Math.sin(a)).toFixed(1)}px`)}
  el.style.clipPath=`polygon(${o.join()})`}

const hillsun=(el,x,y,s,at)=>{const u=32+(at*W-x)/s,a=y+(top(u)-34)*s,b=y+(bot(u)-34)*s;Object.assign(el.style,{left:at*W+'px',top:(a+(b-a)*.44)+'px',width:(b-a)*.56+'px'})};
const farU=(x,s)=>tall?56:32+(W*1.06-x)/s;
function layout(){
  W=stage.clientWidth;H=innerHeight;tall=W<=800||W<H;const d=Math.min(devicePixelRatio||1,2);cv.width=W*d;cv.height=H*d;last='';
  fit.y=H*(tall?.735:.555);fit.s=(tall?Math.min(H*(H<=720&&W<=500?.36:.42),W*.95):Math.min(H*.7,W*.46))/56;const under=id=>{const t=$(id+' .t');return t.offsetTop+t.offsetHeight+30};
  if(tall){const y0=under('#s0'),room=H*.94-y0;fit.s=Math.min(fit.s,room/56);fit.y=Math.max(fit.y,y0+30*fit.s)}
  fit.x=tall?24+24*fit.s:W*.7;
  const p1=$('#ph1'),u1=$('#sun1');p1.style.top=u1.style.top='';if(tall){const pw=p1.offsetWidth,edge=Math.max(under('#s1'),H*.68-pw*1.02);p1.style.top=edge+pw*1.02+'px';u1.style.top=edge+pw*.72+'px'}
  fit.big=Math.hypot(W,H)/26;
  hillsun($('#sun0'),fit.x,fit.y,fit.s,tall?(fit.x+17*fit.s)/W:.93);
  const E=$('#end'),eh=E.clientHeight;fit.es=(tall?Math.min(eh*.4,W-48,eh*.9-under('#end')-40):Math.min(eh*.5,W*.38))/56;fit.ex=(tall?24:W*.066)+24*fit.es;fit.ey=(tall?under('#end')+18:eh*(eh<560?.14:.2))+30*fit.es;
  const s=fit.es,x=fit.ex,y=fit.ey;$('#arch path').setAttribute('d',`M${x-24*s} ${y-6*s}A${24*s} ${24*s} 0 0 1 ${x+24*s} ${y-6*s}V${y+26*s}H${x-24*s}Z`);
  hillsun($('#sun9'),x,y,s,tall?(x+17*s)/W:.62);
}
const mouse={v:0};
function render(){draw();
  logoBeam($('#b0'),S.x,S.y,S.s,S.beam,farU(fit.x,fit.s));
  logoBeam($('#b9'),fit.ex,fit.ey,fit.es,end.beam,farU(fit.ex,fit.es))}

layout();Object.assign(S,{x:fit.x,y:fit.y,s:fit.s,beam:1});end.beam=1;render();
const still=matchMedia('(prefers-reduced-motion:reduce)').matches;
let goTo=null;
if(window.gsap&&window.ScrollTrigger&&!still){
  gsap.registerPlugin(ScrollTrigger);ScrollTrigger.config({ignoreMobileResize:true});
  document.documentElement.classList.add('go');layout();
  // on arrival the beam runs out of the arch
  const intro={v:0};let tl=null;
  const paint=()=>{
    const t=tl?tl.time():0;S.beam=Math.min(intro.v,S.out??1);render();
    light($('#s1'),w1);light($('#s4'),w4);light($('#s5'),w5);
    if(w4.f>=179)$('#s1').style.visibility='hidden';if(w5.f>=179)$('#s4').style.visibility='hidden';
    cv.style.visibility=w1.f>=179?'hidden':'visible';
    $('#nav').classList.toggle('lt',(t>.85&&t<L.how-.1)||(t>L.home+.75&&t<L.calm+.95))
  };
  const L={how:5.35,home:7.6,calm:10.8};
  const up=(t,q,at,o={})=>t.fromTo(q,{y:46,autoAlpha:0},{y:0,autoAlpha:1,duration:.55,stagger:.12,ease:'power3.out',...o},at);
  const off=(t,q,at)=>t.to(q,{y:-40,autoAlpha:0,duration:.4,stagger:.05,ease:'power2.in'},at);
  const hills=(t,id,at)=>t.fromTo($$(id+'>.h'),{yPercent:i=>26+i*13},{yPercent:0,duration:1.5,ease:'power2.out',stagger:.05},at).fromTo($$(id+'>.h'),{x:i=>(i%2?-1:1)*(20+i*16)},{x:i=>(i%2?1:-1)*(20+i*16),duration:3.6,ease:'none'},at);
  const spread=(t,w,at,d)=>{const x=w.x,y=w.y,a=w.a*Math.PI/180,R=Math.hypot(W,H)*1.05;t.fromTo(w,{x,y,o:0},{x:x-R*Math.cos(a)/W,y:y-R*Math.sin(a)/H,o:1,duration:d,ease:'power2.in',immediateRender:false},at).to(w,{f:89.5,duration:d,ease:'power2.in'},at).set(w,{f:180},at+d)};
  function make(){
    if(tl){tl.scrollTrigger.kill();tl.revert()}
    layout();Object.assign(S,{x:fit.x,y:fit.y,s:fit.s,out:1,k:0,T:0,E:.004});Object.assign(w1,{x:.5,y:.47,f:0,l:0,o:0});for(const w of[w2,w3,w4,w5])Object.assign(w,{f:0,o:0});Object.assign(w3,{x:-.02,y:.1});Object.assign(w3,{a:12});
    const sun=[parseFloat(getComputedStyle($('#sun1')).left)/W,parseFloat(getComputedStyle($('#sun1')).top)/H];w2.x=sun[0];w2.y=sun[1];w2.a=25.4;
    w4.x=sun[0];w4.y=sun[1];
    const b=$('#blk'),bh=b.offsetHeight,bw=b.offsetWidth,wx=b.offsetLeft+bw/2,wy=b.offsetTop+bh*.609;w5.x=wx/W;w5.y=wy/H;
    const z=Math.max(2,Math.min(W*.78/(bw*.5),2*(H*.52-104)/(bh*.28)));
    tl=gsap.timeline({defaults:{ease:'none'},onUpdate:paint,scrollTrigger:{trigger:track,start:'top top',end:'bottom bottom',scrub:.7}});
    // into the arch
    tl.to($('#s0 .t').children,{y:-50,autoAlpha:0,duration:.45,stagger:.05,ease:'power2.in'},.05)
      .to(S,{out:0,duration:.75,ease:'power2.inOut'},.05)
      .to(S,{s:fit.big,duration:1.05,ease:'power3.in'},.25).to(S,{x:W/2,y:H*.5,duration:1.05,ease:'power2.inOut'},.25)
      .to(S,{k:1,duration:.6},1.15)
      .fromTo(S,{T:0},{T:9.5,duration:4,ease:'power1.inOut'},1.1).fromTo(S,{E:.006},{E:.05,duration:2.3,ease:'power2.in'},1.2);
    up(tl,'#y1',1.55,{duration:.35});off(tl,'#y1',2.2);up(tl,'#y2',2.55,{duration:.35});off(tl,'#y2',3.2);
    // the wand: a streak, then the logo's beam, then daylight
    tl.fromTo(w1,{l:0,f:.35},{l:1,f:.7,duration:.6,ease:'power2.in'},3.0).to(w1,{f:5.95,duration:.55,ease:'power2.inOut'},3.6);spread(tl,w1,4.4,1);
    hills(tl,'#s1',4.1);
    tl.fromTo('#sun1',{y:H*.2},{y:0,duration:1.3,ease:'power2.out'},4.6).fromTo('#ph1',{y:H*.75,rotation:7},{y:0,rotation:0,duration:.95,ease:'power3.out'},5.0)
      .fromTo('#sun1 .pl',{scale:0,transformOrigin:'45% 50%'},{scale:1,duration:.35,ease:'back.out(2)'},6.35);
    up(tl,'#s1 h2',5.05);up(tl,'#s1 li',5.45,{stagger:.32,duration:.4});
    // press play, and it turns out we were in someone's living room
    const n=L.home;tl.fromTo(w4,{f:0},{f:5.95,duration:.3,ease:'power2.out'},n-.1);spread(tl,w4,n+.2,.7);tl
      .fromTo('#blk',{scale:z,x:W/2-wx,y:H*.52-wy},{scale:1,x:0,y:0,duration:1.6,ease:'power2.inOut',force3D:false},n+.95)
      .fromTo($$('#s4>.h'),{yPercent:i=>30+i*20},{yPercent:0,duration:1.6,ease:'power2.inOut'},n+.95);
    $$('.blk u').forEach((u,i)=>tl.fromTo(u,{opacity:0},{opacity:1,duration:.04},n+1.5+i*.15).to(u,{opacity:0,duration:.04},n+2.35+i*.09));
    up(tl,'#s4 .t>*',n+2.1);
    // and out into the open
    tl.fromTo(w5,{f:0},{f:5.95,duration:.35,ease:'power2.out'},L.calm-.15);spread(tl,w5,L.calm+.2,.8);hills(tl,'#s5',L.calm+.1);
    tl.fromTo('#sun5',{y:H*.42},{y:0,duration:1.4,ease:'power2.out'},L.calm+.45);up(tl,'#s5 h2',L.calm+.8);up(tl,'#s5 li',L.calm+1.05,{stagger:.2,duration:.4});tl.to({},{duration:.35},L.calm+2);
    paint();
  }
  make();
  const endTl=()=>gsap.timeline({onUpdate:render,scrollTrigger:{trigger:'#get',start:'top 45%',end:'bottom bottom',scrub:.7,invalidateOnRefresh:true}})
    .fromTo(end,{beam:0},{beam:1,duration:1.4,ease:'power1.inOut'},0).fromTo('#b9 .h',{yPercent:i=>30-i*2},{yPercent:0,duration:1.6,ease:'power2.out'},0).fromTo('#sun9',{y:()=>H*.3},{y:0,duration:.7,ease:'power2.out'},1);
  let et=endTl();
  gsap.to(intro,{v:1,duration:1.5,ease:'power3.inOut',delay:.1,onUpdate:paint});
  let rw=innerWidth,rh=innerHeight,rt;addEventListener('resize',()=>{if((innerWidth===rw&&/INPUT/.test(document.activeElement?.tagName))||innerWidth===rw&&Math.abs(innerHeight-rh)<130)return;rw=innerWidth;rh=innerHeight;clearTimeout(rt);rt=setTimeout(()=>{make();et.scrollTrigger.kill();et.kill();et=endTl();ScrollTrigger.refresh();paint()},150)});
  document.fonts?.ready.then(()=>ScrollTrigger.refresh());
  goTo=id=>{const at={how:6.9,private:10.5}[id];if(at)return track.offsetTop+(track.offsetHeight-innerHeight)*at/tl.duration();if(id==='top')return 0;return $('#'+id)?.offsetTop};
}else{addEventListener('resize',()=>{layout();Object.assign(S,{x:fit.x,y:fit.y,s:fit.s});render()});goTo=id=>id==='top'?0:$({how:'#s1',private:'#s4'}[id]||'#'+id)?.getBoundingClientRect().top+scrollY}
document.addEventListener('click',e=>{const a=e.target.closest('a[href^="#"]');if(!a||a.dataset.os)return;if(a.hash==='#join'){e.preventDefault();join(a);return}const y=goTo(a.getAttribute('href').slice(1));if(y==null)return;e.preventDefault();scrollTo({top:y,behavior:still?'auto':'smooth'})});

// Old links to the site still land in the right place
const names={download:'join',faq:'ask',features:'how'};
addEventListener('load',()=>{const h=location.hash.slice(1);if(h)setTimeout(()=>{const y=goTo(names[h]||h);if(y!=null)scrollTo({top:y,behavior:'instant'})},150)});

// ---- Beta sign-up.
// SIGNUP_URL is the address that saves sign-ups. It gets a JSON POST: {email, computer, phone, model}.
// It must also be in connect-src in index.html. If the request fails, or the URL is empty, the form writes an
// email to SIGNUP_MAIL in the visitor's own mail app instead, and they send it.
const SIGNUP_URL='https://api.tunnelwand.com/api/v1/beta/signups';
const SIGNUP_MAIL='support@tunnelwand.com';
const F=$('#beta'),pick=n=>F.querySelector(`[name=${n}]:checked`)?.value||'';
const later={Mac:'The Mac version isn’t in the beta yet. Sign up and we’ll email you when it is.',iPhone:'The iPhone app isn’t in the beta yet. Sign up and we’ll email you when it is.'};
const say=(id,t)=>{$(id).textContent=t};
const mail=()=>/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test($('#em').value.trim());
const sync=()=>{say('#pch',later[pick('computer')]||'');say('#phh',later[pick('phone')]||'');$('#mf').hidden=pick('phone')==='iPhone'};
F.addEventListener('change',e=>{sync();if(e.target.name==='computer')say('#pce','');if(e.target.name==='phone')say('#phe','')});
$('#em').addEventListener('input',()=>{if($('#em').getAttribute('aria-invalid')&&mail()){$('#em').removeAttribute('aria-invalid');say('#eme','')}});
F.addEventListener('submit',async e=>{e.preventDefault();say('#fe','');
  const em=$('#em').value.trim(),pc=pick('computer'),ph=pick('phone');let bad=null;
  if(!mail()){say('#eme',em?'Check your email address. It should look like name@gmail.com.':'Enter your email address.');$('#em').setAttribute('aria-invalid','true');bad=$('#em')}
  if(!pc){say('#pce','Choose your computer.');bad=bad||$('#c1')}
  if(!ph){say('#phe','Choose your phone.');bad=bad||$('#p1')}
  if(bad){bad.focus();return}
  const go=$('#go');go.disabled=true;go.textContent='Sending';
  const model=ph==='Android'?$('#md').value.trim():'';let sent=false;
  // The time limit leaves room for a server that has to wake up.
  if(SIGNUP_URL)try{sent=(await fetch(SIGNUP_URL,{method:'POST',credentials:'omit',headers:{'Content-Type':'application/json'},body:JSON.stringify({email:em,computer:pc,phone:ph,model}),signal:AbortSignal.timeout(15000)})).ok}catch{}
  // A browser may refuse to open the mail app this long after the click, so the next screen links to it too.
  if(!sent)location.href=$('#okm').href=`mailto:${SIGNUP_MAIL}?subject=${encodeURIComponent('TunnelWand beta')}&body=${encodeURIComponent(`I’d like to join the TunnelWand beta.\r\n\r\nEmail for the invite: ${em}\r\nComputer: ${pc}\r\nPhone: ${ph}${model?' ('+model+')':''}\r\n`)}`;
  const wait=pc==='Mac'||ph==='iPhone';
  say('#okh',!sent?'Now send the email':wait?'We’ll let you know':'You’re on the list');
  say('#okp',!sent?'We’ve written it for you in your email app. Send it and you’re on the list.':wait?`We’ll email ${em} when TunnelWand is ready for your ${pc==='Mac'&&ph==='iPhone'?'Mac and iPhone':pc==='Mac'?'Mac':'iPhone'}.`:`We’ll email your invite to ${em} when your place is ready.`);
  $('#okn').hidden=sent;
  F.hidden=true;$('#ok').hidden=false;$('#ok').focus({preventScroll:true});const c=$('#card').getBoundingClientRect();if(!jd.open&&c.top<0)$('#card').scrollIntoView({block:'center'});
  go.disabled=false;go.textContent='Join the beta'});
$('#again').addEventListener('click',()=>{F.reset();sync();F.hidden=false;$('#ok').hidden=true;$('#em').focus()});
sync();


// ---- Join the beta: the same form, lifted into a small window. It goes back to its section on closing.
const jd=$('#jd'),card=$('#card'),spot=document.createComment('form');let from=null;card.before(spot);
function join(btn){
  const r=card.getBoundingClientRect();
  if(r.top>=0&&r.top<innerHeight*.5){const i=$('#em');if(!F.hidden)i.focus({preventScroll:true});return} // the form is already on screen
  from=btn;const hold=document.createElement('div');hold.id='hold';hold.className='card';hold.style.height=r.height+'px';spot.after(hold);
  jd.append(card);const bar=innerWidth-document.documentElement.clientWidth;document.documentElement.style.overflow='hidden';document.body.style.paddingRight=bar?bar+'px':'';
  jd.showModal();jd.scrollTop=0;if(F.hidden)$('#ok').focus({preventScroll:true});else if(matchMedia('(pointer:fine)').matches)$('#em').focus({preventScroll:true});else $('#x').focus({preventScroll:true})}
const leave=()=>{if(!jd.open||jd.classList.contains('out'))return;jd.classList.add('out');setTimeout(()=>{jd.classList.remove('out');jd.close()},still?0:150)};
jd.addEventListener('close',()=>{$('#hold')?.remove();spot.after(card);document.documentElement.style.overflow='';document.body.style.paddingRight='';from?.focus({preventScroll:true});from=null});
jd.addEventListener('cancel',e=>{e.preventDefault();leave()});$('#x').addEventListener('click',leave);
let down=null;jd.addEventListener('pointerdown',e=>down=e.target);jd.addEventListener('click',e=>{if(e.target===jd&&down===jd)leave()});
}
