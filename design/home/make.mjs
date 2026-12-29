// 홈 화면 시안 3가지. node make.mjs → index.html(모아 보기), a.html b.html c.html(1920×720)
import { writeFileSync } from 'node:fs';
const ic = (n, s = 44) => `<img src="icons/${n}.svg" style="width:${s}px;height:${s}px">`;
const ring = (d, extra = '') => {
  const p = (deg, r) => { const a = (deg - 90) * Math.PI / 180; return [200 + r * Math.cos(a), 200 + r * Math.sin(a)]; };
  const arc = (f, t, r) => { const [x, y] = p(f, r), [u, v] = p(t, r); return `M${x} ${y}A${r} ${r} 0 ${t - f > 180 ? 1 : 0} 1 ${u} ${v}`; };
  const at = v => -135 + v / 220 * 270; let t = '';
  for (let v = 0; v <= 220; v += 20) { const [x, y] = p(at(v), 168), [u, w] = p(at(v), 154), [m, n] = p(at(v), 132);
    t += `<path d="M${x} ${y}L${u} ${w}" stroke="${v >= 180 ? '#ff7a6b' : '#8fa3a8'}" stroke-width="3"/><text x="${m}" y="${n + 6}" fill="${v >= 180 ? '#ff7a6b' : '#8fa3a8'}" font-size="16" text-anchor="middle">${v}</text>`; }
  return `<svg viewBox="0 0 400 ${extra ? 400 : 350}" style="width:${d}px"><path d="${arc(-135, 135, 184)}" stroke="#1d2a30" stroke-width="13" fill="none" stroke-linecap="round"/><path d="${arc(-135, at(62), 184)}" stroke="#2dd4bf" stroke-width="13" fill="none" stroke-linecap="round"/>${t}<text x="200" y="222" fill="#fff" font-size="104" font-weight="700" text-anchor="middle">62</text><text x="200" y="262" fill="#8fa3a8" font-size="22" text-anchor="middle">km/h</text>${extra}</svg>`;
};
const gear = `<div class="gear"><i>P</i><i>R</i><i>N</i><i class="on">D</i></div>`;
const bar = (v, c = '') => `<div class="bar ${c}"><b style="width:${v}%"></b></div>`;
const btn = (i, name, value = '', on = false, lv = null) => `<div class="k tile ${on ? 'on' : ''}">${ic(i)}<div class="n">${name}</div><div class="v">${value || '&nbsp;'}</div><div class="lv">${lv === null ? '' : [1, 2, 3].map(x => `<u class="${x <= lv ? 'f' : ''}"></u>`).join('')}</div></div>`;
const pill = (i, n) => `<div class="k pill">${ic(i, 34)}<span>${n}</span></div>`;
const dock = items => `<div class="dock" style="grid-template-columns:repeat(${items.length},1fr)">${items.map(x => pill(...x)).join('')}</div>`;
const keys = h => `<div class="mk" style="height:${h}px"><div class="k">${ic('prev', 46)}</div><div class="k main">${ic('playpause', 54)}</div><div class="k">${ic('next', 46)}</div></div>`;
const song = big => `<div class="song"><div class="art" style="width:${big}px;height:${big}px">${ic('music', big * .4)}</div><div class="w"><div class="src">안드로이드 오토 · 재생 중</div><div class="t">밤편지</div><div class="s">아이유</div></div></div>`;
const prog = `<div class="prog">${bar(38)}<div class="tm"><span>1:36</span><span>4:13</span></div></div>`;
const fuel = `<div class="row"><span class="ln">${ic('fuel', 34)}연료</span><b>74%</b></div>${bar(74)}<div class="row sub"><span>주행 가능 412 km</span><span>평균 12.8 km/L</span></div>`;
const clock = `<div class="ck"><b>9:41</b><span>12월 29일 (화)<br>바깥 -3.5°</span></div>`;
const temp = (who, t) => `<div class="tp"><div class="k st">−</div><div class="c"><small>${who}</small><b>${t}°</b></div><div class="k st">+</div></div>`;

const A = `<div class="g" style="grid-template-columns:560px 560px 1fr">
 <div class="col">${clock}<div class="card f col">${song(150)}<div class="sp"></div>${prog}${keys(100)}</div></div>
 <div class="col"><div class="mid f">${ring(400, `<g font-size="34" font-weight="700" text-anchor="middle">${['P', 'R', 'N', 'D'].map((x, i) => `<text x="${125 + i * 50}" y="345" fill="${x === 'D' ? '#2dd4bf' : '#46565c'}">${x}</text>`).join('')}</g>`)}</div><div class="card">${fuel}</div></div>
 <div class="tiles" style="grid-template-columns:repeat(3,1fr)">${btn('climate', '공조', '켜짐 · 24.0°', true)}${btn('ac', '에어컨', '꺼짐')}${btn('rear_defrost', '뒷유리 열선', '꺼짐')}${btn('steering', '핸들 열선', '켜짐', true)}${btn('seat', '운전석 열선', '3단', true, 3)}${btn('seat', '조수석 열선', '꺼짐', false, 0)}</div>
</div>${dock([['projection', '안드로이드 오토'], ['navi', '내비'], ['phone', '전화'], ['radio', '라디오'], ['settings', '차량 설정'], ['stock', '순정 홈']])}`;

const B = `<div class="g" style="grid-template-columns:460px 1fr 460px">
 <div class="card col"><div class="mid f">${ring(330)}</div>${gear}<div style="height:22px"></div>${fuel}</div>
 <div class="card col">${song(210)}<div class="sp"></div>${prog}${keys(120)}</div>
 <div class="col">${clock}<div class="tiles f" style="grid-template-columns:1fr 1fr">${[['projection', '안드로이드 오토'], ['navi', '내비'], ['phone', '전화'], ['stock', '순정 홈']].map(([i, n]) => `<div class="k sq">${ic(i, 48)}<span>${n}</span></div>`).join('')}</div></div>
</div><div class="strip">${temp('운전석', '24.0')}${[['seat', '운전석 3단', 1], ['steering', '핸들 열선', 1], ['climate', '자동', 1], ['ac', '에어컨', 0], ['rear_defrost', '뒷유리', 0], ['seat', '조수석 꺼짐', 0]].map(([i, n, o]) => `<div class="k mini ${o ? 'on' : ''}">${ic(i, 40)}<span>${n}</span></div>`).join('')}${temp('조수석', '24.0')}</div>`;

const C = `<div class="top"><div class="ck"><b>9:41</b><span>12월 29일 (화)<br>바깥 -3.5°</span></div><div class="spd"><b>62</b><span>km/h</span></div>${gear}<div class="fl">${ic('fuel', 34)}<div><div class="row"><b>74%</b><span class="d">412 km</span></div>${bar(74)}</div></div></div>
<div class="g" style="grid-template-columns:1fr 1fr">
 <div class="card col">${song(190)}<div class="sp"></div>${prog}${keys(116)}</div>
 <div class="card col"><div class="two">${temp('운전석', '24.0')}${temp('조수석', '24.0')}</div>
  <div class="fan"><div class="k st">−</div><div class="c">${ic('fan', 38)}<span>바람 3단</span>${bar(38)}</div><div class="k st">+</div></div>
  <div class="tiles f" style="grid-template-columns:repeat(4,1fr);grid-template-rows:1fr 1fr">${[['climate', '자동', 1], ['ac', '에어컨', 0], ['front_defrost', '앞유리', 0], ['rear_defrost', '뒷유리', 0], ['seat', '운전석 3단', 1], ['seat', '조수석 꺼짐', 0], ['steering', '핸들 열선', 1], ['recirc', '내기 순환', 0]].map(([i, n, o]) => `<div class="k mini ${o ? 'on' : ''}">${ic(i, 38)}<span>${n}</span></div>`).join('')}</div></div>
</div>${dock([['projection', '안드로이드 오토'], ['navi', '내비'], ['phone', '전화'], ['radio', '라디오'], ['stock', '순정 홈']])}`;

const css = `*{box-sizing:border-box;margin:0}body{background:#05080a;font-family:"Malgun Gothic",sans-serif;color:#eef6f5}
.s{width:1920px;height:720px;padding:24px 40px;display:flex;flex-direction:column;gap:16px;background:radial-gradient(ellipse at 50% 120%,#06251f 0,#020506 60%);overflow:hidden;position:relative}
.g{flex:1;min-height:0;display:grid;gap:20px}.col{display:flex;flex-direction:column;min-height:0;min-width:0}.col>.ck+*{margin-top:12px}.f{flex:1;min-height:0}.sp{flex:1}.mid{display:flex;align-items:center;justify-content:center}
.card{background:linear-gradient(315deg,#0a1a1c,#0d1518);border:2px solid #17504a;border-radius:22px;padding:22px 26px}
.k{background:linear-gradient(315deg,#0b2022,#0d1518);border:2px solid #17504a;border-radius:20px;display:flex;align-items:center;justify-content:center}
.k.on{background:linear-gradient(315deg,#0f4f47,#0d2c2b);border-color:#2dd4bf}
.ck{display:flex;align-items:center;justify-content:space-between;height:92px}.ck b{font-size:80px;font-weight:300;line-height:1}.ck span{font-size:25px;line-height:1.4;color:#5fd9c8;text-align:right}
.song{display:flex;gap:26px;align-items:center}.art{flex:none;border-radius:18px;background:#12292b;display:flex;align-items:center;justify-content:center}.w{min-width:0}.src{font-size:24px;color:#5fd9c8}.t{font-size:52px;font-weight:700;margin:8px 0 6px}.s1{}.song .s{all:unset;font-size:28px;color:#9db0b4}
.bar{height:12px;border-radius:6px;background:#26343a}.bar b{display:block;height:100%;border-radius:6px;background:#2dd4bf}.tm{display:flex;justify-content:space-between;font-size:22px;color:#9db0b4;margin:8px 0 14px}
.mk{display:grid;grid-template-columns:10fr 13fr 10fr;gap:14px}.mk .main{background:#0f4f47;border-color:#2dd4bf}
.tiles{display:grid;gap:14px}.tile{flex-direction:column;align-items:flex-start;padding:18px 22px}.tile .n{font-size:26px;font-weight:700;margin-top:16px;white-space:nowrap}.tile .v{font-size:22px;color:#5fd9c8;margin-top:6px}.lv{height:8px;display:flex;gap:8px;margin-top:14px}.lv u{width:32px;height:8px;border-radius:4px;background:#26343a}.lv u.f{flex:none;background:#f0b45a}
.sq{flex-direction:column;gap:14px;font-size:27px}.dock{display:grid;gap:16px;height:84px}.pill{border-radius:42px;gap:16px;font-size:27px;font-weight:600}
.row{display:flex;justify-content:space-between;align-items:center;font-size:30px;margin-bottom:10px}.row .ln{display:flex;gap:14px;align-items:center}.row.sub{font-size:23px;color:#9db0b4;margin:12px 0 0}
.gear{display:flex;justify-content:space-between;padding:0 40px}.gear i{font-style:normal;font-size:44px;font-weight:700;color:#46565c}.gear i.on{color:#2dd4bf}
.strip{height:124px;display:grid;grid-template-columns:300px repeat(6,1fr) 300px;gap:14px}.mini{flex-direction:column;gap:9px;font-size:23px}
.tp{display:grid;grid-template-columns:84px 1fr 84px;align-items:stretch}.tp .c{display:flex;flex-direction:column;align-items:center;justify-content:center}.tp small{font-size:22px;color:#9db0b4}.tp b{font-size:44px}.st{font-size:46px;font-weight:300;color:#5fd9c8}
.two{display:grid;grid-template-columns:1fr 1fr;gap:28px;height:92px;margin-bottom:14px}.fan{display:grid;grid-template-columns:84px 1fr 84px;gap:24px;height:72px;margin-bottom:14px}.fan .c{display:flex;align-items:center;gap:18px;font-size:26px}.fan .bar{flex:1}
.top{height:92px;display:grid;grid-template-columns:480px 1fr 400px 420px;gap:30px;align-items:center}.top .ck{gap:20px;justify-content:flex-start}.top .ck span{text-align:left}.spd{display:flex;align-items:baseline;justify-content:center;gap:14px}.spd b{font-size:88px;line-height:1}.spd span{font-size:26px;color:#9db0b4}.fl{display:flex;gap:18px;align-items:center}.fl>div{flex:1}.fl .row{margin-bottom:8px}.d{color:#9db0b4;font-size:25px}`;
const page = b => `<!DOCTYPE html><html lang="ko"><meta charset="utf-8"><title>홈 화면 시안</title><style>${css}</style><body>${b}</body></html>`;
const all = { a: A, b: B, c: C };
for (const k in all) writeFileSync(k + '.html', page(`<div class="s">${all[k]}</div>`));
const cap = { a: ['가. 홈런처 모양 그대로', '원형 속도계가 가운데. 공조는 켜고 끄기 위주'], b: ['나. 우리 시안 배치', '속도·곡·바로가기 + 아래 공조 한 줄. 온도 조절 가능'], c: ['다. 곡과 공조를 반반', '화면을 전환하지 않고 곡과 공조를 크게. 속도는 위에 작게'] };
writeFileSync('index.html', page(Object.keys(all).map(k => `<h2 style="font-size:34px;padding:44px 40px 6px">${cap[k][0]}</h2><p style="font-size:24px;color:#9db0b4;padding:0 40px 18px">${cap[k][1]}</p><div class="s">${all[k]}</div>`).join('')).replace('<style>', '<style>body{zoom:.75}'));
