// '나' 시안 2차: 속도계 뒤 차량 사진 + 색 바꾸고 저장. node make-b2.mjs → b2.html(눌러 볼 수 있음), b2-all.html(모아 보기)
import { readFileSync, writeFileSync } from 'node:fs';
const css0 = readFileSync('b.html', 'utf8').match(/<style>([\s\S]*?)<\/style>/)[1];
const ic = (n, s = 44) => {
  const amber = /#(FBBF24|FDDC87|FEF2D3)/gi;
  let v = readFileSync(`icons/${n}.svg`, 'utf8').replace(/<\?xml.*?\?>/, '').replace(amber, 'var(--a2)');
  v = v.replace(/#(2DD4BF|60A5FA|A78BFA|8B5CF6|94A3B8|CBD5E1|E2E8F0)/gi, 'var(--a)').replace(/#(62DFCF|6CE1D2|81E5D9|8CE7DC|96EADF|A0ECE2|ABEEE5|BAE6FD|C4B5FD|D5F6F2|DDD6FE|E0F2FE)/gi, 'var(--al)').replace(/#(0E4039|1A1730|1A1D24|1E3A8A|20242C)/gi, 'var(--on)');
  return v.replace('<svg', `<svg style="width:${s}px;height:${s}px;flex:none"`);
};
const p = (d, r) => { const a = (d - 90) * Math.PI / 180; return [200 + r * Math.cos(a), 200 + r * Math.sin(a)]; };
const arc = (f, t, r) => { const [x, y] = p(f, r), [u, v] = p(t, r); return `M${x} ${y}A${r} ${r} 0 ${t - f > 180 ? 1 : 0} 1 ${u} ${v}`; };
const at = v => -135 + v / 240 * 270;
let tick = '';
for (let v = 0; v <= 240; v += 20) { const [x, y] = p(at(v), 168), [u, w] = p(at(v), 154), [m, n] = p(at(v), 134), c = v >= 180 ? '#ff8a7c' : '#b4c2c6'; tick += `<path d="M${x} ${y}L${u} ${w}" stroke="${c}" stroke-width="3"/>${v % 40 ? '' : `<text x="${m}" y="${n + 6}" fill="${c}" font-size="18" text-anchor="middle" stroke="#0009" stroke-width="4" paint-order="stroke">${v}</text>`}`; }
const ring = `<svg viewBox="0 0 400 350" style="width:350px;position:relative"><path d="${arc(-135, 135, 184)}" stroke="#2a363c" stroke-width="13" fill="none" stroke-linecap="round"/><path d="${arc(-135, at(62), 184)}" stroke="var(--a)" stroke-width="13" fill="none" stroke-linecap="round"/>${tick}<g id="num"><text x="200" y="222" fill="#fff" font-size="104" font-weight="700" text-anchor="middle">62</text><text x="200" y="262" fill="#b4c2c6" font-size="22" text-anchor="middle">km/h</text></g></svg>`;
// 기본 사진: 받은 스포티지 사진을 car/make-car.html로 다듬은 것. 불빛은 고른 색을 따름
const car = '<div class="cw"><div class="fl2"></div><img src="car/body.png"><div class="lt"></div><div class="lt core"></div></div>';
const bar = v => `<div class="bar"><b style="width:${v}%"></b></div>`;
const temp = who => `<div class="tp"><div class="k st">−</div><div class="c"><small>${who}</small><b>24.0°</b></div><div class="k st">+</div></div>`;
const body = `<div class="s"><div class="g" style="grid-template-columns:460px 1fr 460px">
<div class="card col spdcard"><div id="car">${car}</div><div class="mid f">${ring}</div><div class="gear"><i>P</i><i>R</i><i>N</i><i class="on">D</i></div><div style="height:18px"></div>
<div class="row"><span class="ln">${ic('fuel', 34)}연료</span><b>74%</b></div>${bar(74)}<div class="row sub"><span>주행 가능 412 km</span><span>평균 12.8 km/L</span></div></div>
<div class="card col"><div class="song"><div class="art" style="width:210px;height:210px">${ic('music', 84)}</div><div class="w"><div class="src">안드로이드 오토 · 재생 중</div><div class="t">밤편지</div><div class="s">아이유</div></div></div><div class="sp"></div><div class="prog">${bar(38)}<div class="tm"><span>1:36</span><span>4:13</span></div></div>
<div class="mk" style="height:120px"><div class="k">${ic('prev', 46)}</div><div class="k main">${ic('playpause', 54)}</div><div class="k">${ic('next', 46)}</div></div></div>
<div class="col"><div class="ck"><b>9:41</b><span>12월 29일 (화)<br>바깥 -3.5°</span></div><div class="tiles f six">${[['projection', '안드로이드 오토'], ['navi', '내비'], ['phone', '전화'], ['radio', '라디오'], ['stock', '순정 홈'], ['palette', '화면 꾸미기']].map(([i, n]) => `<div class="k sq" ${i === 'palette' ? 'id="open"' : ''}>${ic(i, 42)}<span>${n}</span></div>`).join('')}</div></div></div>
<div class="strip">${temp('운전석')}${[['seat', '운전석 3단', 1], ['steering', '핸들 열선', 1], ['climate', '자동', 1], ['ac', '에어컨', 0], ['rear_defrost', '뒷유리', 0], ['seat', '조수석 꺼짐', 0]].map(([i, n, o]) => `<div class="k mini ${o ? 'on' : ''}">${ic(i, 40)}<span>${n}</span></div>`).join('')}${temp('조수석')}</div>
<div id="pn" class="card" hidden><div class="hd"><b>화면 꾸미기</b><div class="k b" id="reset">처음으로</div><div class="k b" id="cancel">취소</div><div class="k b on" id="save">저장</div></div>
<div class="cols"><div>
<label>전체 색</label><div class="sw" id="sw"></div>
<label>색 고르기</label><input type="range" id="h" min="0" max="359">
<label>선명하게</label><input type="range" id="st" min="0" max="100">
<label>배경</label><div class="seg" id="bg"><i data-v="black">검정</i><i data-v="gray">진회색</i><i data-v="tint">고른 색</i></div>
<label>내 색</label><div class="my"><span id="my"></span><i class="k b" id="keep">지금 색 담기</i></div></div>
<div>
<label>차량 사진</label><div class="seg" id="cm"><i data-v="none">없음</i><i data-v="draw">스포티지</i><i data-v="photo">내 사진</i></div>
<label>크기</label><input type="range" id="cs" min="60" max="200">
<label>위아래</label><input type="range" id="cy" min="-50" max="50">
<label>진하기</label><input type="range" id="co" min="10" max="100">
<label>사진 넣기</label><p>USB의 <b>CarLauncher</b> 폴더에 <b>car.png</b>로 넣고<br>꽂은 뒤 '내 사진'을 누르면 됩니다</p></div></div></div>
<input type="file" id="fi" accept="image/*" hidden></div>`;
const css = css0 + `
:root{--al:color-mix(in srgb,var(--a) 45%,white);--on:color-mix(in srgb,var(--a) 30%,var(--b));--ln:color-mix(in srgb,var(--a) 33%,var(--b));--c1:color-mix(in srgb,var(--a) 6%,var(--b1));--c2:color-mix(in srgb,var(--a) 10%,var(--b1));--a2:#f0b45a}
.s{background:radial-gradient(ellipse at 50% 120%,color-mix(in srgb,var(--a) 14%,var(--b)) 0,var(--b) 60%)}.song .s{background:none}
.card{background:linear-gradient(315deg,var(--c2),var(--c1));border-color:var(--ln)}.k{background:linear-gradient(315deg,var(--c2),var(--c1));border-color:var(--ln);cursor:pointer}
.k.on,.mk .main{background:linear-gradient(315deg,var(--on),color-mix(in srgb,var(--a) 17%,var(--b)));border-color:var(--a)}
.ck span,.src,.st{color:color-mix(in srgb,var(--a) 75%,white)}.bar{background:#2a363c}.bar b{background:var(--a)}.gear i{color:#6b7b81}.gear i.on{color:var(--a)}.art{background:var(--on)}
.six{grid-template-columns:1fr 1fr;grid-template-rows:repeat(3,1fr)}.six .sq{gap:10px;font-size:25px}
.spdcard{position:relative;overflow:hidden;padding-top:12px}.spdcard>*{position:relative}.spdcard>#car{position:absolute;left:0;right:0;top:0;height:400px;overflow:hidden;-webkit-mask:linear-gradient(#000 72%,transparent)}#car>*{position:absolute;left:0;top:0;width:100%;height:100%;object-fit:cover}#car>.cw,#car>img.cut{left:17px;top:157px;width:422px;height:204px;object-fit:contain}.cw>*{position:absolute;left:0;top:0;width:100%;height:100%}
.lt{background:var(--a);-webkit-mask:url(car/light.png) 0 0/100% 100%}.core{background:#fff;opacity:.5}.fl2{background:radial-gradient(ellipse 50% 14% at 50% 88%,color-mix(in srgb,var(--a) 55%,transparent),transparent)}.up #num text{transform:translate(200px,150px) scale(.78) translate(-200px,-222px)}.up #num text+text{transform:translateY(-88px)}
#pn{position:absolute;left:520px;top:24px;width:1360px;height:532px;padding:20px 30px}#pn[hidden]{display:none}.hd{display:flex;gap:14px;align-items:center;height:64px;margin-bottom:8px}.hd>b{font-size:32px;flex:1}.b{height:64px;width:190px;font-size:25px;font-style:normal;border-radius:16px}
.cols{display:grid;grid-template-columns:1fr 1fr;gap:56px}.cols>div{display:grid;grid-template-columns:120px 1fr;grid-auto-rows:80px;align-items:center}.cols label{font-size:25px;color:#b4c2c6}.cols p{font-size:21px;line-height:1.5;color:#b4c2c6}.cols p b{color:#fff}
.sw,.my,.my span{display:flex;justify-content:space-between;align-items:center}.my span{gap:16px}.sw i,.my u{width:46px;height:46px;border-radius:50%;cursor:pointer;border:3px solid transparent;background-clip:padding-box;outline:3px solid transparent}.sw i.sel,.my u.sel{outline-color:#fff}.my u{width:54px;height:54px}.my u.no{border:3px dashed #5a6a70;background:none}
.seg{display:grid;grid-template-columns:repeat(3,1fr);height:60px;border:2px solid var(--ln);border-radius:16px;overflow:hidden}.seg i{font-style:normal;font-size:24px;display:flex;align-items:center;justify-content:center;cursor:pointer}.seg i.sel{background:var(--on);box-shadow:inset 0 0 0 2px var(--a);border-radius:14px;font-weight:700}
input[type=range]{-webkit-appearance:none;width:100%;height:60px;background:none;margin:0}input[type=range]::-webkit-slider-runnable-track{height:16px;border-radius:8px;background:var(--tr,#2a363c)}input[type=range]::-webkit-slider-thumb{-webkit-appearance:none;width:44px;height:44px;margin-top:-14px;border-radius:50%;background:#fff;border:6px solid var(--a)}
#h{--tr:linear-gradient(90deg,hsl(0 85% 62%),hsl(60 85% 62%),hsl(120 85% 62%),hsl(180 85% 62%),hsl(240 85% 62%),hsl(300 85% 62%),hsl(359 85% 62%))}`;
function app() {
  const $ = i => document.getElementById(i), q = new URLSearchParams(location.search), demo = q.has('demo'), KEY = 'carlauncher-look';
  const base = { h: 172, st: 66, bg: 'black', cm: 'draw', cs: 100, cy: 0, co: 100, my: [] };
  const sw = [[172, 66], [205, 90], [225, 95], [265, 88], [320, 80], [355, 95], [22, 95], [45, 92], [130, 55], [200, 6]];
  const bgs = { black: ['#020506', '#101619'], gray: ['#15191c', '#20262a'] };
  let L = { ...base }, back, img = '';
  try { if (!demo) { L = { ...base, ...JSON.parse(localStorage[KEY] || '{}') }; img = localStorage[KEY + '-img'] || ''; } } catch (e) {}
  if (demo) for (const [k, v] of q) if (k in base && k !== 'my') L[k] = isNaN(v) ? v : +v;
  const col = (h, s) => `hsl(${h} ${s}% ${s < 15 ? 88 : 62}%)`, draw = $('car').innerHTML;
  function show() {
    const r = document.documentElement.style, b = bgs[L.bg] || [`hsl(${L.h} ${L.st * .5}% 7%)`, `hsl(${L.h} ${L.st * .45}% 12%)`];
    r.setProperty('--a', col(L.h, L.st)); r.setProperty('--b', b[0]); r.setProperty('--b1', b[1]);
    $('st').style.setProperty('--tr', `linear-gradient(90deg,hsl(${L.h} 0% 62%),hsl(${L.h} 100% 62%))`);
    for (const k of ['h', 'st', 'cs', 'cy', 'co']) $(k).value = L[k];
    for (const k of ['bg', 'cm']) for (const i of $(k).children) i.classList.toggle('sel', i.dataset.v === L[k]);
    $('sw').innerHTML = sw.map(([h, s]) => `<i class="${h === L.h && s === L.st ? 'sel' : ''}" data-c="${h},${s}" style="background-color:${col(h, s)}"></i>`).join('');
    $('my').innerHTML = [0, 1, 2].map(i => L.my[i] ? `<u class="${L.my[i][0] === L.h && L.my[i][1] === L.st ? 'sel' : ''}" data-c="${L.my[i]}" style="background-color:${col(...L.my[i])}"></u>` : '<u class="no"></u>').join('');
    const c = $('car'); c.innerHTML = L.cm === 'draw' ? draw : L.cm === 'photo' && img ? `<img class="${img.startsWith('data:image/png') ? 'cut' : ''}" src="${img}">` : '';
    c.parentNode.classList.toggle('up', !!c.firstElementChild); c.style.opacity = L.co / 100; if (c.firstElementChild) c.firstElementChild.style.transform = `translateY(${L.cy}%) scale(${L.cs / 100})`;
  }
  const set = o => { Object.assign(L, o); show(); };
  for (const k of ['h', 'st', 'cs', 'cy', 'co']) $(k).oninput = e => set({ [k]: +e.target.value });
  for (const k of ['sw', 'my']) $(k).onclick = e => { const c = e.target.dataset.c; if (c) { const [h, s] = c.split(',').map(Number); set({ h, st: s }); } };
  $('bg').onclick = e => e.target.dataset.v && set({ bg: e.target.dataset.v });
  $('cm').onclick = e => { const v = e.target.dataset.v; if (v === 'photo') $('fi').click(); else if (v) set({ cm: v }); };
  $('fi').onchange = e => { const f = e.target.files[0]; if (!f) return; const i = new Image(); i.onload = () => { const k = Math.min(1, 920 / i.width), c = document.createElement('canvas'); c.width = i.width * k; c.height = i.height * k; c.getContext('2d').drawImage(i, 0, 0, c.width, c.height); const cut = c.getContext('2d').getImageData(1, 1, 1, 1).data[3] < 20; img = cut ? c.toDataURL('image/png') : c.toDataURL('image/jpeg', .85); set({ cm: 'photo', cs: 100, cy: 0, co: cut ? 100 : 60 }); }; i.src = URL.createObjectURL(f); e.target.value = ''; };
  $('keep').onclick = () => { const n = [L.h, L.st]; if (!L.my.some(m => m + '' === n + '')) set({ my: [...L.my, n].slice(-3) }); };
  $('open').onclick = () => { back = JSON.stringify([L, img]); $('pn').hidden = false; };
  $('cancel').onclick = () => { if (back) [L, img] = JSON.parse(back); $('pn').hidden = true; show(); };
  $('reset').onclick = () => set({ ...base, my: L.my });
  $('save').onclick = () => { try { if (!demo) { localStorage[KEY] = JSON.stringify(L); localStorage[KEY + '-img'] = img; } } catch (e) {} $('pn').hidden = true; };
  if (q.has('open')) $('open').onclick();
  show();
}
writeFileSync('b2.html', `<!DOCTYPE html><html lang="ko"><meta charset="utf-8"><title>나 시안 2차</title><style>${css}</style><body style="overflow:hidden">${body}<script>(${app})()</script></body></html>`);
const f = (t, d, src) => `<h2>${t}</h2><p>${d}</p><div class="fr"><iframe src="b2.html${src}"></iframe></div>`;
writeFileSync('b2-all.html', `<!DOCTYPE html><html lang="ko"><meta charset="utf-8"><title>나 시안 2차</title><style>body{margin:0;padding:10px 30px 50px;background:#0b0f11;color:#eef6f5;font-family:"Malgun Gothic",sans-serif}h2{margin:34px 0 4px;font-size:26px}p{margin:0 0 14px;color:#b4c2c6;font-size:18px}.fr{width:1380px;height:517.5px;overflow:hidden;border-radius:12px}iframe{width:1920px;height:720px;border:0;transform:scale(.71875);transform-origin:0 0}</style><body>
${f('직접 눌러 보세요', "오른쪽 '화면 꾸미기'를 누르면 색과 차량 사진을 바꿀 수 있습니다. 저장하면 다시 열어도 그대로입니다.", '')}
${f('화면 꾸미기를 연 모습', '왼쪽 속도계와 아래 공조 줄이 바로 바뀌어 보면서 고릅니다.', '?demo&open&h=225&st=95')}
${f('색 예시: 빨강, 진회색 배경', '', '?demo&h=355&st=95&bg=gray')}
${f('색 예시: 주황, 배경도 같은 색', '', '?demo&h=22&st=95&bg=tint')}
</body></html>`);
