const glyphs={
Home:'M3 11 12 3l9 8v10h-6v-7H9v7H3Z',
Map:'M12 2 21 21l-9-4-9 4Z',
Media:'M9 17V5l12-3v14M9 9l12-3M9 17a3.5 3 0 1 1-7 0 3.5 3 0 1 1 7 0M21 16a3.5 3 0 1 1-7 0 3.5 3 0 1 1 7 0',
Phone:'M3 4Q2 20 20 22l2-6-6-3-2 3q-4-2-6-6l3-2-3-6Z',
Apps:'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
Settings:'M3 6h9m5 0h4M3 12h3m5 0h10M3 18h10m5 0h3M12 4h5v4h-5zM6 10h5v4H6zM13 16h5v4h-5z',
sun:'M12 1v3m0 16v3M1 12h3m16 0h3M4 4l2 2m12 12 2 2M4 20l2-2M18 6l2-2M17 12a5 5 0 1 1-10 0 5 5 0 1 1 10 0',
moon:'M20 16A10 10 0 0 1 8 3a9.5 9.5 0 1 0 12 13Z',
bt:'M5 6l13 11-7 5V2l7 5L5 18',signal:'M4 20v-3m5 3v-8m5 8V7m5 13V2',
next:'M5 5v14l11-7zM19 5v14',prev:'M19 5v14L8 12zM5 5v14',play:'M6 3v18l14-9z',pause:'M6 4h3v16H6zM15 4h3v16h-3z',
turn:'M6 21V10q0-3 3-3h11m-5-5 5 5-5 5',radio:'M3 8h18v12H3ZM3 8l15-6M13 12h5m-5 4h5m-8-2a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0',
check:'M3 12l6 6L21 5',plus:'M4 12h16M12 4v16',minus:'M4 12h16'}
function icon(k){return `<svg aria-hidden="true" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.75" stroke-linejoin="round" stroke-linecap="round" fill="${['next','prev','play','pause'].includes(k)?'currentColor':'none'}"><path d="${glyphs[k]}"/></svg>`}
const series=(n,f)=>Array.from({length:n},(_,i)=>f(i)).join('')
function dial(speed){
const pt=(v,r)=>[209-Math.sin((v*1.2+48)*Math.PI/180)*r,204+Math.cos((v*1.2+48)*Math.PI/180)*r]
// clockwise sweep
const pos=(v,r)=>pt(v,r)
const arc=(v,r)=>`M${pos(0,r)}A${r} ${r} 0 ${v>150?1:0} 1 ${pos(v,r)}`
return `<svg class="dial" viewBox="0 0 418 400">
<path d="${arc(220,186)}" stroke="var(--rule)" fill="none" stroke-width="2"/>
<path d="${arc(220,156)}" stroke="var(--rule)" fill="none" stroke-width="5"/>
<path d="${arc(speed,156)}" stroke="var(--a)" fill="none" stroke-width="5"/>
${series(111,i=>{let [x,y]=pos(i*2,130);return `<path d="M${pos(i*2,181)}L${pos(i*2,i%10===0?162:i%5===0?167:174)}" stroke="${i%5?'var(--sub)':'currentColor'}" stroke-width="${i%10?1.3:3}"/>${i%10?'':`<text x="${x}" y="${y+7}" text-anchor="middle" fill="currentColor" font-size="20">${i*2}</text>`}`})}
<path fill="var(--a)" d="M${pos(speed,193)} L${pos(speed-2,110)} L${pos(speed+2,110)}Z"/>
<text x="209" y="231" text-anchor="middle" fill="currentColor" font-size="109" font-weight="600" letter-spacing="-4">${speed}</text>
<text x="209" y="266" text-anchor="middle" fill="var(--sub)" font-size="22">${miles?'mph':'km/h'}</text>
<circle cx="209" cy="331" r="26" fill="#fafafa" stroke="#df4635" stroke-width="5"/><text x="209" y="339" text-anchor="middle" font-size="24" font-weight="bold">${miles?60:100}</text></svg>`}
function chart(){
const coast='M-60 209 Q100 214 185 152L385 43 458 13 475 -50H1100V700H-60Z'
const route='M305 650L389 488Q410 448 430 433L562 330Q579 318 568 301L493 200Q483 186 505 171L815 -45'
return `<svg class="chart" viewBox="0 0 1024 540" preserveAspectRatio="xMidYMid slice">
<defs><pattern id="blocks" width="138" height="96" patternUnits="userSpaceOnUse" patternTransform="rotate(-35)"><path stroke="#485057" stroke-width="2" fill="none" d="M0 1H138M0 32H138M0 63H138M1 0V96M47 0V63M92 32V96M116 0V32"/><path stroke="#343b42" stroke-width="14" d="M7 16H40M52 16H108M10 48H39M56 49H86M99 48H132M7 80H84M100 80H130"/></pattern><clipPath id="land"><path d="${coast}"/></clipPath></defs>
<rect width="100%" height="100%" fill="#142f40"/><path d="${coast}" stroke="#59737a" stroke-width="6" fill="#292f36"/><g clip-path="url(#land)"><rect width="100%" height="100%" fill="url(#blocks)"/>
<path fill="#304a41" d="M666 447l168-111 90 113-154 121zM562 51l81-67H530Z"/>
<path d="M116 202L177 295Q200 325 242 298L540 98Q586 64 551 -5" stroke="#68777b" stroke-width="40" fill="none"/><path d="M116 202L177 295Q200 325 242 298L540 98Q586 64 551 -5" stroke="#142f40" stroke-width="34" fill="none"/>
${['M0 480L260 357 840 -50M-10 270L210 172 514 -24M187 146L491 560M684 -10L1034 479M13 550L350 387 950 -24M440 98L825 612M0 379L320 570M555 566L1090 216','M268 590L604 355 1080 28M263 579L598 346 1074 19M576 314C526 250 654 253 585 337S734 412 641 320L433 32'].map((d,i)=>[0,1].map(j=>`<path d="${d}" stroke="${j?i?'#79828a':'#59636c':'#22292e'}" fill="none" stroke-width="${(j?5:9)+i*2}"/>`).join('')).join('')}
</g><g fill="#c1cad1" font-size="24" paint-order="stroke" stroke="#242b32" stroke-width="5"><text x="193" y="397" transform="rotate(-34 193 397)">Dubai Marina</text><text x="739" y="198" transform="rotate(-35 739 198)">Sheikh Zayed Rd</text><text x="746" y="460">Jumeirah</text><text x="746" y="488">Lake Towers</text></g>
<path d="${route}" stroke="#22252a" fill="none" stroke-width="22"/><path d="${route}" stroke="#ff793f" fill="none" stroke-width="12"/>
<g transform="translate(481 393) rotate(52)"><circle r="53" fill="#ff702933"/><path d="M0-40 28 31 0 19-28 31Z" fill="#fff" stroke="#181b20" stroke-width="5"/></g></svg>`}
