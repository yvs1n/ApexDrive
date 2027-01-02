const $=s=>document.querySelector(s)
const pages=[
['Home','At a glance.','Read your speed, catch the next turn and skip a track from one screen. Try the controls beside the album cover.'],
['Map','Next turn.','Open the map for a wider view of the route. Your next turn stays in the upper left as you zoom in.'],
['Media','On air.','Tune the radio in 0.1 MHz steps or jump straight to a preset. Switch to USB to pick up the track from home.'],
['Phone','One touch.','Call a favourite or return a recent call. Try a name to preview the call controls.'],
['Apps','Shortcuts.','Six large targets put common tasks within reach. Pick a shortcut to open its screen.'],
['Settings','After dark.','Switch between day and night, then change units and check the dial on Home.'],
['Identity','Senda.','Spanish for “path”. Two bends trace an S, separated by a strip of open road. The same orange marks the needle, route and selected key.']]
const tracks=[['Coast Road','Mira Vale'],['Late Light','Atlas Bay'],['Alto','The Narrows']]
let index=-1,miles=false,day=false,playing=false,track=0,fm=true,frequency=945,zoom=1,recent=false,call='',muted=false
const btn=(action,label,body)=>`<button data-act="${action}" aria-label="${label}">${body||label}</button>`
const control=(id,name)=>btn(id,name,icon(id))
const unit=()=>miles?'mi':'km'
function mapPanel(big=false){return `<div class="map">${chart()}<div class="direction">${icon('turn')}<div><strong>${miles?'0.5 mi':'800 m'}</strong>Al Marsa St</div></div>
${big?`<div class="zoom">${control('plus','Zoom in')}${control('minus','Zoom out')}</div><div class="eta">18:57 &nbsp; · &nbsp; 15 min &nbsp; · &nbsp; ${miles?'7.1 mi':'11.4 km'}</div>`:btn('go1','Open map','<i></i>')}</div>`}
function player(){return `<div class="player"><img src="coast.svg" alt=""><div><small>USB &nbsp; / &nbsp; ${playing?'PLAYING':'PAUSED'}</small><strong>${tracks[track][0]}</strong>${tracks[track][1]}</div>${control('prev','Previous track')}${playing?control('pause','Pause'):control('play','Play')}${control('next','Next track')}</div>`}
function home(){return `<div class="home"><div class="meters">${dial(miles?52:84)}<div class="trip"><div><small>TRIP A</small>${miles?'26.5':'42.6'} ${unit()}</div><div><small>DRIVE TIME</small>00:38</div></div></div>${mapPanel()}${player()}</div>`}
function tabs(labels,state){return `<div class="tabs">${labels.map((l,i)=>`<button data-act="tab${i}" aria-pressed="${state===i}">${l}</button>`).join('')}</div>`}
function media(){return tabs(['FM radio','USB'],fm?0:1)+(fm?`<div class="radio"><div>${control('prev','Tune down')}<strong>${(frequency/10).toFixed(1)} <small>MHz</small></strong>${control('next','Tune up')}</div><div class="scale"><div style="left:${50-(frequency-875)*1.8}%">${series(206,i=>`<i>${i%10===5?`<span>${(875+i)/10}</span>`:''}</i>`)}</div></div></div><div class="presets">${[881,923,945,991,1035,1071].map(n=>btn('fm'+n,(n/10).toFixed(1))).join('')}</div>`:player())}
function phone(){return call?`<div class="calling">Simulated call<strong>${call}</strong><div>${btn('mute',muted?'Unmute':'Mute')}${btn('end','End call')}</div></div>`:tabs(['Favourites','Recent'],+recent)+`<div class="contacts">${(recent?['Omar','Nora','Studio']:['Home','Nora','Omar','Studio']).map(n=>btn('call'+n,n,icon('Phone')+n)).join('')}</div>`}
function apps(){return `<div class="apps">${['Map','radio','Media','Phone','Home','Settings'].map((n,i)=>btn(['go1','fm945','usb','go3','go0','go5'][i],n,icon(n)+['Navigation','FM radio','USB music','Phone','Trip','Settings'][i])).join('')}</div>`}
function settings(){return `<div class="prefs">Display ${tabs(['Night','Day'],+day)}</div><div class="prefs">Distance ${tabs(['Kilometres','Miles'],+miles)}</div><div class="prefs">Instrument preview <strong>${miles?'52 mph':'84 km/h'}</strong></div>`}
function identity(){return `<div class="identity"><b class="brand"><img src="mark.svg" alt="">SENDA</b><div>Atkinson Hyperlegible Next &nbsp; / &nbsp; Regular + Semibold</div><div class="colors">${['#14171B','#A6AFB7','#F4F5F6','#FF763D'].map(c=>`<div style="background:${c}">${c}</div>`).join('')}</div></div>`}
function draw(){
$('.screen').className='screen'+(day&&index!==6?' day':'')+(index===6?' sheet':'')
$('.bar').innerHTML=`<b class="brand"><img src="mark.svg" alt="">SENDA</b><span>28°C</span>${icon('signal')}${icon('bt')}${btn('light','Switch appearance',icon(day?'moon':'sun'))}<b>18:42</b>`
$('#view').innerHTML=[home,()=>mapPanel(true),media,phone,apps,settings,identity][index]()
$('nav').innerHTML=pages.slice(0,6).map(([n],i)=>`<button data-act="go${i}" aria-pressed="${index===i}">${icon(n)}${n}</button>`).join('')
if(index===1)$('.chart').style.transform='scale('+zoom+')'
if(index===2&&fm)$('[data-act="fm'+frequency+'"]')?.classList.add('selected')
}
function show(i){
if(i===index)return
index=i
const [title,heading,body]=pages[i]
$('aside').innerHTML=`<small>0${i+1} &nbsp; / &nbsp; ${title.toUpperCase()}</small><h1>${heading}</h1><p>${body}</p>`
$('#next').textContent=i===6?'↑   Back to start':'↓   Scroll to explore'
$('#steps').innerHTML=pages.map(([n],j)=>`<button data-act="go${j}" aria-current="${j===i}">${n}</button>`).join('')
$('#count').textContent='0'+(i+1)+' / 07'
draw()
if(!matchMedia('(prefers-reduced-motion: reduce)').matches)for(let el of [$('aside'),$('#view')])el.animate([{opacity:.2,transform:'translateY(8px)'},{opacity:1,transform:'none'}],{duration:220,easing:'ease-out'})
}
function jump(i){show(i);scrollTo(0,i*($('main').offsetHeight-$('article').offsetHeight)/6)}
function scrollUpdate(){
let f=scrollY*6/($('main').offsetHeight-$('article').offsetHeight)
show(Math.min(6,Math.max(0,Math.round(f))))
$('#case').style.setProperty('--tilt',Math.sin(f*2*Math.PI)*3+'deg')
}
addEventListener('scroll',scrollUpdate,{passive:true})
addEventListener('resize',scrollUpdate)
$('#next').onclick=()=>jump((index+1)%7)
$('#expand').onclick=()=>document.body.classList.add('full')
$('#exit').onclick=()=>document.body.classList.remove('full')
addEventListener('keydown',e=>{if(e.key==='Escape')$('#exit').click()
if(e.target.matches('select'))return; if(['ArrowRight','ArrowLeft'].includes(e.key))jump(Math.max(0,Math.min(6,index+(e.key==='ArrowRight'?1:-1))))})
document.addEventListener('click',e=>{
let b=e.target.closest('[data-act]');if(!b)return
let a=b.dataset.act,d=a==='prev'?-1:1
if(a.startsWith('go'))return jump(+a.slice(2))
if(a==='light')day=!day
if(a==='plus'||a==='minus')zoom=Math.min(2,Math.max(1,zoom+(a==='plus'?.25:-.25)))
if(a==='play'||a==='pause')playing=!playing
if(a==='prev'||a==='next'){
if(index===2&&fm)frequency=875+(frequency-875+206+d)%206
else track=(track+3+d)%3}
if(a.startsWith('fm')){frequency=+a.slice(2);fm=true;if(index!==2)return jump(2)}
if(a==='usb'){fm=false;return jump(2)}
if(a.startsWith('call')){call=a.slice(4);muted=false}
if(a==='mute')muted=!muted
if(a==='end')call=''
if(a.startsWith('tab')){
let second=a==='tab1'
if(index===2)fm=!second
if(index===3)recent=second
if(index===5){if(b.closest('.prefs')===$('.prefs'))day=second;else miles=second}}
draw()
})
scrollUpdate()
function fit(){
const ratio=innerWidth/innerHeight
const value=$('select').value
const format=value==='auto'?(ratio<.85?'tall':ratio>2.18?'wide':'base'):value
document.body.classList.remove('base','wide','tall')
document.body.classList.add(format)
}
$('select').onchange=fit
addEventListener('resize',fit)
fit()
