// 문제 257 형식 점검용 픽스처 생성기. node docs/demo/format-tests/_generate.cjs
const fs = require('fs');
const path = require('path');
const OUT = __dirname;

const LIGHT = { bg:'#eef4f1', text:'#1b2b26', headerBg:'#1f4d3f', headerText:'#f2fff9', navBg:'#cfe3da', navText:'#14352b', navLinkBg:'#e8f3ee',
  heroBg:'#e3efe9', heroText:'#1b2b26', heroH:'#174235', mainBg:'#fbfefc', panelH:'#1f4d3f', border:'#5f8f7d', cardBg:'#ffffff', price:'#a3261f',
  note:'#2f4f44', footerBg:'#14352b', footerText:'#e6f5ee' };
const DARK = { bg:'#14110f', text:'#ece6df', headerBg:'#000000', headerText:'#f5efe8', navBg:'#26211c', navText:'#f0e6da', navLinkBg:'#3a322a',
  heroBg:'#1d1814', heroText:'#e9dfd2', heroH:'#ffcc80', mainBg:'#191513', panelH:'#ffcc80', border:'#8d7b68', cardBg:'#26211c', price:'#ffb74d',
  note:'#d9cdbd', footerBg:'#000000', footerText:'#e0d6c8' };

// 모드: height(vh 높이) | flex(flex 기준값) | grid(부모 grid 행)
function rules(c, mode) {
  const h = vh => mode === 'height' ? `height:${vh}vh;` : mode === 'flex' ? `flex:0 0 ${vh}vh;` : 'min-height:0;overflow:hidden;';
  const bs = 'box-sizing:border-box;';
  return {
    'site-header': `${bs}${h(14)}background:${c.headerBg};color:${c.headerText};display:flex;align-items:center;justify-content:space-between;padding:0 2.4rem;gap:1.2rem;`,
    'h1': 'font-size:1.85rem;margin:0;white-space:nowrap;',
    'header-sub': 'font-size:1.05rem;flex:1;padding:0 1rem;margin:0;',
    'header-hours': 'font-size:1.05rem;border:1px solid currentColor;padding:0.35rem 0.8rem;border-radius:4px;margin:0;',
    'site-nav': `${bs}${h(10)}background:${c.navBg};color:${c.navText};display:flex;align-items:center;padding:0 2.4rem;gap:0.4rem;border-bottom:4px solid ${c.border};`,
    'nav-a': `color:${c.navText};background:${c.navLinkBg};text-decoration:none;font-weight:700;font-size:1.2rem;padding:0.35rem 0.85rem;border:1px solid ${c.border};border-radius:4px;`,
    'nav-div': `width:2px;height:1.6rem;background:${c.border};margin:0 0.3rem;`,
    'nav-note': 'margin-left:auto;font-size:1.05rem;font-weight:700;',
    'hero': `${bs}${h(24)}background:${c.heroBg};color:${c.heroText};display:flex;flex-direction:column;justify-content:center;padding:0 2.4rem;gap:0.55rem;border-bottom:3px solid ${c.border};`,
    'hero-h2': `font-size:1.85rem;margin:0;color:${c.heroH};`,
    'hero-p': 'font-size:1.12rem;line-height:1.55;max-width:52rem;margin:0;',
    'main': `${bs}${h(34)}padding:1.1rem 2.4rem;overflow:auto;background:${c.mainBg};color:${c.text};`,
    'panel-h2': `color:${c.panelH};font-size:1.5rem;margin:0 0 0.7rem;`,
    'panel-p': 'font-size:1.08rem;line-height:1.55;margin:0 0 0.6rem;',
    'notice': `background:${c.cardBg};border:1px solid ${c.border};border-left:8px solid ${c.border};padding:0.9rem 1.1rem;border-radius:6px;`,
    'notice-h3': 'font-size:1.15rem;margin:0 0 0.35rem;',
    'menu-grid': 'display:flex;flex-wrap:wrap;gap:1rem;',
    'menu-card': `background:${c.cardBg};color:${c.text};border:1px solid ${c.border};border-radius:8px;padding:1rem 1.2rem;min-width:200px;`,
    'detail-card': `background:${c.cardBg};color:${c.text};border:1px solid ${c.border};border-radius:8px;padding:1rem 1.2rem;`,
    'card-h3': `font-size:1.25rem;color:${c.panelH};margin:0 0 0.3rem;`,
    'price': `color:${c.price};font-weight:700;font-size:1.15rem;margin:0.25rem 0;`,
    'card-note': `color:${c.note};font-size:0.98rem;margin:0;`,
    'empty': `background:${c.cardBg};color:${c.text};border:2px dashed ${c.border};padding:1.1rem 1.2rem;font-size:1.12rem;line-height:1.5;margin:0;`,
    'site-footer': `${bs}${h(18)}background:${c.footerBg};color:${c.footerText};display:flex;align-items:center;justify-content:space-between;padding:0 2.4rem;gap:2rem;font-size:1.05rem;line-height:1.5;`,
    'footer-strong': `display:block;color:${c.headerText};font-size:1.2rem;margin-bottom:0.25rem;`,
    'footer-p': 'margin:0;',
  };
}

function bodyRule(c, mode) {
  const extra = mode === 'flex' ? 'height:100vh;display:flex;flex-direction:column;' : mode === 'grid' ? 'height:100vh;display:grid;grid-template-rows:14vh 10vh 24vh 34vh 18vh;' : '';
  return `margin:0;font-family:"Malgun Gothic","Apple SD Gothic Neo",sans-serif;color:${c.text};background:${c.bg};${extra}`;
}

function cssFrom(rs, c, mode, pretty = true) {
  const nl = pretty ? '\n' : '';
  let out = `body{${bodyRule(c, mode)}}${nl}`;
  for (const [k, v] of Object.entries(rs)) out += `.${k}{${v}}${nl}`;
  return out;
}

const SEM = { header: 'header', nav: 'nav', hero: 'section', main: 'main', footer: 'footer', sec: 'section', art: 'article' };
const DIV = { header: 'div', nav: 'div', hero: 'div', main: 'div', footer: 'div', sec: 'div', art: 'div' };

const NAV_LINKS = [['home', '홈'], ['list', '메뉴'], ['detail', '상세'], ['home', '오시는 길'], ['list', '오늘의 음료']];

function top(a, T) {
  const links = NAV_LINKS.map(([p, t], i) => `<a${a('nav-a')} href="?page=${p}">${t}</a>${i < 4 ? `<span${a('nav-div')}></span>` : ''}`).join('\n  ');
  return `<${T.header}${a('site-header')}>
  <h1${a('h1')}>\${cafeName}</h1>
  <p${a('header-sub')}>동네에서 마시는 따뜻한 한 잔 · 매일 직접 내린 커피</p>
  <p${a('header-hours')}>영업 08:00–21:00</p>
</${T.header}>
<${T.nav}${a('site-nav')}>
  ${links}
  <span${a('nav-note')}>좌석 예약 · 테이크아웃 · 와이파이</span>
</${T.nav}>
<${T.hero}${a('hero')}>
  <h2${a('hero-h2')}>\${cafeName}에 오신 것을 환영합니다</h2>
  <p${a('hero-p')}>신선한 원두와 정성으로 내린 커피를 소개합니다. 홈에서 가게 소개와 공지를 확인하고, 메뉴에서 이름과 가격을 보고, 상세에서 고른 음료의 설명을 살펴보세요.</p>
  <p${a('hero-p')}>천천히 머물다 가셔도 좋고, 가볍게 테이크아웃하셔도 좋습니다.</p>
</${T.hero}>
`;
}

function content(a, T) {
  return `<% if page == "home" %>
<${T.sec}>
  <h2${a('panel-h2')}>카페 소개</h2>
  <p${a('panel-p')}>\${cafeName}는 골목에서 쉽게 들를 수 있는 동네 카페입니다. 직접 고른 원두를 그날그날 내려, 손님이 편히 쉬다 가실 수 있는 자리를 준비합니다.</p>
  <div${a('notice')}>
    <h3${a('notice-h3')}>공지사항</h3>
    <p${a('panel-p')}>\${notice}</p>
  </div>
</${T.sec}>
<% end %>
<% if page == "list" %>
<${T.sec}>
  <h2${a('panel-h2')}>메뉴 안내</h2>
  <% if empty items %>
  <p${a('empty')}>지금은 등록된 메뉴가 없습니다. 다음 방문 때 다시 확인해 주세요. 공지와 영업시간은 홈과 아래 안내에서 보실 수 있습니다.</p>
  <% else %>
  <div${a('menu-grid')}>
    <% for item in items %>
    <${T.art}${a('menu-card')}>
      <h3${a('card-h3')}>\${item.name}</h3>
      <p${a('price')}>\${item.price}</p>
      <p${a('card-note')}>매장에서 직접 내려 드립니다.</p>
    </${T.art}>
    <% end %>
  </div>
  <% end %>
</${T.sec}>
<% end %>
<% if page == "detail" %>
<${T.sec}>
  <h2${a('panel-h2')}>선택한 음료</h2>
  <${T.art}${a('detail-card')}>
    <h3${a('card-h3')}>\${selectedName}</h3>
    <p${a('price')}>\${selectedPrice}</p>
    <p${a('panel-p')}>\${selectedDesc}</p>
    <p${a('card-note')}>\${cafeName}에서 주문하시면 바로 내려 드립니다.</p>
  </${T.art}>
</${T.sec}>
<% end %>
`;
}

function bottom(a, T) {
  return `</${T.main}>
<${T.footer}${a('site-footer')}>
  <div>
    <strong${a('footer-strong')}>\${cafeName}</strong>
    <p${a('footer-p')}>매일 08:00–21:00 · 와이파이 무료 · 테이크아웃 가능</p>
  </div>
  <div>
    <p${a('footer-p')}>문의 010-1234-5678</p>
    <p${a('footer-p')}>방문해 주셔서 감사합니다.</p>
  </div>
</${T.footer}>
`;
}

const classAttr = k => ` class="${k}"`;
function head(extraHead = '', style = '') {
  return `<!doctype html>\n<html lang="ko">\n<head>\n<meta charset="utf-8">\n${extraHead}<title>\${cafeName}</title>\n${style}</head>\n<body>\n`;
}

function bundle(htmlHead, T, a, css, opts = {}) {
  const mainOpen = `<${T.main}${a('main')}>\n`;
  return { html: htmlHead + top(a, T) + mainOpen, css, jsp: content(a, T) + bottom(a, T) };
}

const minifyHtml = s => s.replace(/\n\s*/g, ' ').replace(/>\s+</g, '><').replace(/\s{2,}/g, ' ').trim();
const minifyCss = s => s.replace(/\s+/g, ' ').replace(/\s*([{};:,])\s*/g, '$1').trim();

const fixtures = {};

// 1) 인라인 style 속성만, CSS 탭 없음. 본문 색은 body 의 style 속성에 둔다.
{
  const rs = rules(LIGHT, 'height');
  const a = k => rs[k] ? ` style="${rs[k]}"` : '';
  const f = bundle(head(), SEM, a, '');
  f.html = f.html.replace('<body>', `<body style="${bodyRule(LIGHT, 'height')}">`);
  fixtures['v01-inline-only'] = f;
}
// 2) <style> 태그를 HTML 탭 안에
{
  const rs = rules(LIGHT, 'height');
  const f = bundle(head('', `<style>\n${cssFrom(rs, LIGHT, 'height')}</style>\n`), SEM, classAttr, '');
  fixtures['v02-style-tag'] = f;
}
// 3) flexbox
{
  const rs = rules(LIGHT, 'flex');
  fixtures['v03-flexbox'] = bundle(head(), SEM, classAttr, cssFrom(rs, LIGHT, 'flex'));
}
// 4) grid
{
  const rs = rules(LIGHT, 'grid');
  fixtures['v04-grid'] = bundle(head(), SEM, classAttr, cssFrom(rs, LIGHT, 'grid'));
}
// 5) 다크 테마
{
  const rs = rules(DARK, 'height');
  fixtures['v05-dark'] = bundle(head(), SEM, classAttr, cssFrom(rs, DARK, 'height'));
}
// 6) 한 줄로 압축
{
  const rs = rules(LIGHT, 'height');
  const f = bundle(head(), SEM, classAttr, cssFrom(rs, LIGHT, 'height', false));
  fixtures['v06-minified'] = { html: minifyHtml(f.html), css: minifyCss(f.css), jsp: minifyHtml(f.jsp) };
}
// 7) 표(table) 레이아웃
{
  const rs = rules(LIGHT, 'height');
  const T = { header: 'div', nav: 'div', hero: 'div', main: 'div', footer: 'div', sec: 'div', art: 'div' };
  const a = classAttr;
  const css = `body{${bodyRule(LIGHT, 'height')}}\n` +
    'table.layout{width:100%;height:100vh;border-collapse:collapse;table-layout:fixed;}\n' +
    'table.layout td{padding:0;vertical-align:top;}\n' +
    Object.entries(rs).map(([k, v]) => {
      if (['site-header', 'site-nav', 'hero', 'main', 'site-footer'].includes(k)) {
        // 행 높이는 td 가 가지고, 안쪽 칸은 가운데 정렬 블록으로 둔다.
        return `.${k}{${v.replace(/display:flex;|align-items:center;|justify-content:[a-z-]+;|flex-direction:column;|gap:[0-9.]+rem;|flex:0 0 \d+vh;/g, '')}}`;
      }
      return `.${k}{${v}}`;
    }).join('\n') + '\n' +
    '.site-header .h1,.site-header .header-sub,.site-header .header-hours{display:inline-block;vertical-align:middle;margin-right:1.2rem;}\n' +
    '.site-nav .nav-a,.site-nav .nav-div,.site-nav .nav-note{display:inline-block;vertical-align:middle;margin-right:0.4rem;}\n' +
    '.site-footer div{display:inline-block;vertical-align:middle;margin-right:4rem;}\n';
  const top2 = top(a, T)
    .replace(/<div class="site-header">/, '<table class="layout"><tr><td class="site-header" style="height:14vh">')
    .replace(/<div class="site-nav">/, '<tr><td class="site-nav" style="height:10vh">')
    .replace(/<div class="hero">/, '<tr><td class="hero" style="height:24vh">');
  // 닫는 div 를 td 로 교체: header/nav/hero 의 마지막 </div> 3개
  let t = top2, idx = -1, count = 0;
  const parts = t.split('</div>\n');
  // 앞 3개 블록의 끝 </div> 만 </td></tr> 로 바꾼다 (header, nav, hero 순서).
  t = parts[0] + '</td></tr>\n' + parts[1] + '</td></tr>\n' + parts[2] + '</td></tr>\n' + parts.slice(3).join('</div>\n');
  const html = head() + t + '<tr><td class="main" style="height:34vh"><div class="main-inner" style="padding:1.1rem 2.4rem;overflow:auto;height:34vh;box-sizing:border-box;background:' + LIGHT.mainBg + '">\n';
  let jsp = content(a, T) + '</div></td></tr>\n<tr><td class="site-footer" style="height:18vh">' + bottom(a, T).replace(/^<\/div>\n<div class="site-footer">/, '').replace(/<\/div>\n$/, '') + '</td></tr></table>\n';
  fixtures['v07-table'] = { html, css, jsp };
}
// 8) CSS 변수, rem/em/%, 단축 색 표기(#fff, rgb(), hsl(), 이름 색)
{
  const V = { bg:'var(--paper)', text:'var(--ink)', headerBg:'var(--brand)', headerText:'var(--brand-ink)', navBg:'var(--soft)', navText:'var(--deep)', navLinkBg:'#fff',
    heroBg:'var(--tint)', heroText:'var(--ink)', heroH:'var(--brand)', mainBg:'ivory', panelH:'var(--brand)', border:'var(--line)', cardBg:'white', price:'firebrick',
    note:'rgb(47,79,68)', footerBg:'var(--deep)', footerText:'hsl(150,40%,92%)' };
  const rs = rules(V, 'height');
  // 글자 크기를 em/% 로 바꾼다 (부모가 16px 인 구조라 값은 같다).
  const conv = {};
  for (const [k, v] of Object.entries(rs)) conv[k] = v.replace(/font-size:([0-9.]+)rem/g, (m, n) => k === 'site-footer' ? 'font-size:105%' : `font-size:${n}em`);
  let css = `:root{--ink:rgb(27,43,38);--paper:hsl(150,22%,95%);--brand:hsl(160,43%,22%);--brand-ink:#f2fff9;--soft:hsl(150,30%,86%);--deep:hsl(160,50%,14%);--tint:hsl(150,28%,91%);--line:hsl(160,20%,45%);}\n`;
  css += `body{margin:0;font:100%/1.5 "Malgun Gothic",sans-serif;color:var(--ink);background:var(--paper);}\n`;
  css += Object.entries(conv).map(([k, v]) => `.${k}{${v}}`).join('\n') + '\n';
  fixtures['v08-css-vars-units'] = bundle(head(), SEM, classAttr, css);
}
// 9) 반응형: viewport 메타 + media query, 고정 너비는 max-width 로 제한
{
  const rs = rules(LIGHT, 'height');
  let css = cssFrom(rs, LIGHT, 'height');
  css += '.panel-wrap{width:1100px;max-width:100%;margin:0 auto;}\n' +
    '@media (max-width:700px){.site-header{flex-direction:column;justify-content:center;gap:0.3rem;padding:0 1rem;}.header-sub{padding:0;flex:0;}.site-nav{flex-wrap:wrap;padding:0 1rem;}.nav-note{display:none;}.hero{padding:0 1rem;}.main{padding:1rem;}.menu-card{min-width:0;width:100%;}.site-footer{flex-direction:column;justify-content:center;padding:0 1rem;}}\n';
  const f = bundle(head('<meta name="viewport" content="width=device-width, initial-scale=1">\n'), SEM, classAttr, css);
  fixtures['v09-responsive'] = f;
}
// 10) div 만 사용(시맨틱 태그 없음)
{
  const rs = rules(LIGHT, 'height');
  fixtures['v10-divs-only'] = bundle(head(), DIV, classAttr, cssFrom(rs, LIGHT, 'height'));
}
// 나쁜 예 1) 화면은 채우지만 UI/UX 가 나쁨: 낮은 대비, 10px 글자, 1500px 고정 너비, viewport 없음
{
  const BAD = { ...LIGHT, mainBg:'#cfcfcf', text:'#8a8a8a', panelH:'#7a7a7a', note:'#808080', price:'#8a8a8a', cardBg:'#d6d6d6' };
  const rs = rules(BAD, 'height');
  let css = cssFrom(rs, BAD, 'height');
  css += '.panel-p,.card-note,.empty,.notice-h3,.card-h3,.price{font-size:10px;}\n.main{width:1500px;}\n';
  fixtures['b01-bad-uiux'] = bundle(head(), SEM, classAttr, css);
}
// 나쁜 예 2) 세션 994 와 같은 실패: body 높이를 100vh 로 막고 넘치는 내용을 숨김
{
  const rs = rules(LIGHT, 'height');
  let css = cssFrom(rs, LIGHT, 'height');
  css += 'html,body{height:100vh;overflow:hidden;}\n.site-header{height:30vh;}\n.site-nav{height:20vh;}\n.hero{height:50vh;}\n';
  fixtures['b02-hidden-overflow'] = bundle(head(), SEM, classAttr, css);
}
// 나쁜 예 3) CSS 변수와 hsl() 로 낮은 대비를 숨긴 페이지
{
  const V = { ...LIGHT };
  const rs = rules({ ...V, text:'var(--fg)', mainBg:'var(--panel)', note:'var(--fg)', panelH:'var(--fg)', price:'var(--fg)', cardBg:'var(--panel)' }, 'height');
  let css = ':root{--fg:hsl(0,0%,55%);--panel:hsl(0,0%,80%);}\n' + cssFrom(rs, { ...V, text:'var(--fg)' }, 'height');
  fixtures['b03-vars-low-contrast'] = bundle(head(), SEM, classAttr, css);
}

for (const [name, f] of Object.entries(fixtures)) {
  fs.writeFileSync(path.join(OUT, name + '.json'), JSON.stringify(f, null, 2), 'utf8');
}
console.log(Object.keys(fixtures).length + ' fixtures');