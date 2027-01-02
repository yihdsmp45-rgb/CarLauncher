const fs=require('fs');const AC='#5fe3cf',AM='#ffb84d',RD='#ff8a7c',T='#eef6f4',D='#9db0b4';
const MODE={에코:'#3ddc84',스포츠:'#ff6b5e',스마트:'#b58cff'};
// 안드로이드 오토를 흉내 낸 배경(예시): 왼쪽 줄, 길안내 칸, 지도
const aa=`<rect width="1920" height="720" fill="#1b2026"/><g stroke="#2c343d" stroke-width="26" fill="none"><path d="M120 560 L1920 420"/><path d="M700 0 L860 720"/><path d="M1320 0 L1480 720"/><path d="M120 200 L1920 90"/></g>
<path d="M1040 720 L1012 548 L1400 492 L1330 150 L1920 104" stroke="#4285f4" stroke-width="20" fill="none" stroke-linejoin="round"/><path d="M1026 606 l24 46 -28 -12 -24 20z" fill="#fff"/>
<rect width="110" height="720" fill="#0c0f12"/>${[90,220,350,480].map(y=>`<circle cx="55" cy="${y}" r="30" fill="#2a3138"/>`).join('')}<text x="55" y="672" fill="#cfd8dc" font-size="28" text-anchor="middle">8:02</text>
<rect x="134" y="24" width="470" height="150" rx="22" fill="#0f5b46"/><path d="M190 128 V86 H236 M222 68 l20 18 -20 18" stroke="#fff" stroke-width="9" fill="none"/><text x="280" y="92" fill="#fff" font-size="42" font-weight="700">350 m</text><text x="280" y="138" fill="#d5ece4" font-size="28">우회전</text>
<rect x="134" y="596" width="470" height="100" rx="22" fill="#14181c"/><text x="166" y="656" fill="#9be3b9" font-size="34" font-weight="700">18분</text><text x="260" y="656" fill="#cfd8dc" font-size="28">9.4 km · 8:20 도착</text>`;
const home=(x,y,s,c=AC)=>`<g transform="translate(${x} ${y}) scale(${s})" fill="none" stroke="${c}" stroke-width="3" stroke-linejoin="round" stroke-linecap="round"><path d="M-15 1 L0 -14 L15 1"/><path d="M-11 -2 V14 H11 V-2"/></g>`;
const t=(s,x,y,z,c=T,w=400,a='middle')=>`<text x="${x}" y="${y}" font-size="${z}" fill="${c}" font-weight="${w}" text-anchor="${a}">${s}</text>`;
const box=(x,y,w,h,c=AC,r=22)=>`<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${r}" fill="#10191a" fill-opacity=".93" stroke="${c}" stroke-opacity=".55" stroke-width="2"/>`;
const sign=(x,y,r,n)=>`<circle cx="${x}" cy="${y}" r="${r}" fill="#fff" stroke="#e53935" stroke-width="${r*.2}"/>${t(n,x,y+r*.34,r*.95,'#111',800)}`;
const item=(l,v,u,x,y)=>t(l,x,y,20,D)+`<text x="${x}" y="${y+40}" text-anchor="middle" font-size="36" font-weight="700" fill="${T}">${v}<tspan font-size="20" font-weight="400" fill="${D}"> ${u}</tspan></text>`;
const mode=(m,x,y,z=26)=>`<circle cx="${x-38}" cy="${y-9}" r="7" fill="${MODE[m]}"/>${t(m,x-22,y,z,MODE[m],700,'start')}`;
// 가: 위쪽 띠
const A=(m,cam,warn)=>{const c=warn?RD:MODE[m],x=cam?1000:1180,w=1896-x;let s=box(x,24,w,88,c);let p=x;if(cam){s+=sign(x+56,68,31,cam[0])+t(cam[1],x+150,62,30,T,700)+t(cam[2],x+150,92,20,D);p+=210;s+=`<rect x="${x+215}" y="42" width="2" height="52" fill="#2f4441"/>`}
 if(cam)s+=item('이번 주행','11.5','km/L',p+110,56)+item('배터리','6','칸',p+265,56)+mode(m,p+405,78)+`<rect x="${p+480}" y="42" width="2" height="52" fill="#2f4441"/>`+t('차량 홈',p+612,77,24,T,700)+home(p+540,68,1);
 else s+=item('이번 주행','11.5','km/L',p+110,56)+item('배터리','6','칸',p+265,56)+(warn?t(warn,p+425,78,24,RD,700):mode(m,p+420,78))+`<rect x="${p+520}" y="42" width="2" height="52" fill="#2f4441"/>`+t('차량 홈',p+640,77,24,T,700)+home(p+568,68,1);return s};
// 나: 오른쪽 세로 카드
const B=(m,cam,warn)=>{const c=warn?RD:MODE[m],h=cam?580:376,y=24,x=1686;let s=box(x,y,210,h,c);let q=y;if(cam){s+=sign(x+105,y+66,42,cam[0])+t(cam[1],x+105,y+140,30,T,700)+t(cam[2],x+105,y+168,20,D);q+=196;s+=`<rect x="${x+24}" y="${q}" width="162" height="2" fill="#2f4441"/>`;}
 s+=(warn?t(warn,x+105,q+50,23,RD,700):mode(m,x+108,q+50))+item('이번 주행','11.5','km/L',x+105,q+104)+item('배터리','6','칸',x+105,q+194);const by=y+h-106;s+=`<rect x="${x+16}" y="${by}" width="178" height="90" rx="16" fill="#1d3d39" stroke="${AC}" stroke-width="2"/>`+home(x+52,by+46,1)+t('차량 홈',x+124,by+54,24,T,700);return s};
// 다: 접힌 단추 → 필요할 때만 커짐
const C=(m,cam,warn)=>{const c=warn?RD:MODE[m];let s='';if(cam)s+=box(1560,24,226,104,c)+sign(1616,76,36,cam[0])+t(cam[1],1714,72,30,T,700)+t(cam[2],1714,102,20,D);if(warn)s+=box(1470,24,316,104,RD)+t(warn,1628,86,26,RD,700);return s+box(1800,24,96,104,c)+home(1848,66,1.15)+t('홈',1848,112,20,T)};
const wrap=(f,...a)=>`<svg xmlns="http://www.w3.org/2000/svg" width="940" viewBox="0 0 1920 720" font-family="Malgun Gothic">${aa}${f(...a)}</svg>`;
const cap=(h,p,a,b,c)=>`<h2>${h}</h2><p>${p}</p><div class=r>${a}${b}</div>`;
const cam=['70','350 m','단속 카메라'],sec=['90','평균 86','구간 4.2 km'];
fs.writeFileSync('m.html',`<meta charset=utf-8><style>body{margin:0;background:#07090b;color:#eef6f4;font-family:Malgun Gothic;padding:20px;width:1900px;box-sizing:border-box}h2{font-size:27px;margin:12px 0 2px}p{margin:0 0 8px;color:#9db0b4;font-size:19px}.r{display:flex;gap:16px}svg{border-radius:14px}</style>`
+cap('가안 · 위쪽 띠','평소(에코) / 단속 카메라가 있을 때(스포츠)',wrap(A,'에코'),wrap(A,'스포츠',cam))
+cap('나안 · 오른쪽 세로 카드','평소(스마트) / 구간 단속 중(에코)',wrap(B,'스마트'),wrap(B,'에코',sec))
+cap('다안 · 작은 홈 단추, 알릴 것이 있을 때만 커짐','단속 카메라가 있을 때 / 타이어 저압일 때',wrap(C,'에코',cam),wrap(C,'에코',null,'뒤 왼쪽 타이어 저압')));
