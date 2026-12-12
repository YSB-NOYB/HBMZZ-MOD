/* HBMZZ 工牌生成器 — 纯本地绘制与导出 */
(function(){
'use strict';

/*
 * LOGO 来源：项目内已克隆站点 docs/assets/brand/logo-mark.svg 与 logo-mark-light.svg。
 * 页面顶部 <img src="assets/brand/logo-mark.svg"> 直接引用站点原始 SVG 文件；
 * canvas 上则按该 SVG 的精确几何（viewBox 0 0 64 64）重绘，并按主题切换配色。
 * 这样既不依赖图片异步加载，也避免 file:// 下外链 SVG 污染 canvas 导致导出失败。
 *   屏框   rect(3.5,3.5,57,57) r3  stroke 3.5
 *   螺钉   四角 3x3
 *   H      立柱 rect(19,17,7,30) / rect(38,17,7,30)
 *   横杠   rect(19,28.5,30,7)（琥珀）
 */
function drawLogo(g,x,y,size,p,isLight){
  var main  = isLight ? '#0a0c0f' : '#e6ecf3';
  var amber = isLight ? '#d8871a' : '#f5a524';
  var screw = isLight ? '#6b7684' : '#48525f';
  g.save();
  g.translate(x,y);
  var k=size/64;
  g.scale(k,k);
  g.strokeStyle=main; g.lineWidth=3.5;
  rr(g,3.5,3.5,57,57,3); g.stroke();
  g.fillStyle=screw;
  [[9.5,9.5],[51.5,9.5],[9.5,51.5],[51.5,51.5]].forEach(function(pt){ g.fillRect(pt[0],pt[1],3,3); });
  g.fillStyle=main;
  g.fillRect(19,17,7,30);
  g.fillRect(38,17,7,30);
  g.fillStyle=amber;
  g.fillRect(19,28.5,30,7);
  g.restore();
}

/* 权限等级体系：等级越高 → 星越多、色越暖、权限清单越长 */
var LEVELS = {
  guest:  { key:'guest',  cn:'访客',   en:'GUEST',   code:'L0', stars:0, color:'#8b98a6', access:['公共区域通行'] },
  staff:  { key:'staff',  cn:'普通',   en:'STAFF',   code:'L1', stars:1, color:'#35c6e8', access:['公共区域通行','基础终端使用','内部文档阅读'] },
  member: { key:'member', cn:'正式',   en:'MEMBER',  code:'L2', stars:2, color:'#43d9a3', access:['公共区域通行','基础终端使用','内部文档阅读','研发区域准入','测试平台操作'] },
  vip:    { key:'vip',    cn:'VIP',    en:'VIP',     code:'L3', stars:3, color:'#f5a524', access:['全部区域通行','核心机房准入','测试平台操作','控制系统读取','优先资源调度'] },
  vvip:   { key:'vvip',   cn:'VVIP',   en:'VVIP',    code:'L4', stars:4, color:'#ff4d6d', access:['全部区域通行','核心机房准入','控制系统读写','全系统最高授权','签发 / 吊销权限'] },
  svip:   { key:'svip',   cn:'SVIP',   en:'SVIP',    code:'L5', stars:5, color:'#C9A961', hi:'#F0DCA8', card:'black', tag:'创始人 / CEO 专属', access:['全部区域通行','核心机房准入','控制系统读写','全系统最高授权','签发 / 吊销权限','创始人 / CEO 专属通道'] }
};
var LEVEL_ORDER = ['guest','staff','member','vip','vvip','svip'];
var curLevel = 'svip';

var PALETTES = {
  dark:  { ink:'#0b0f14', ink2:'#131a22', ink3:'#080b10', cream:'#e9edf2', muted:'#8b98a6', line:'#242c35', amber:'#f5a524', white:'#ffffff' },
  light: { ink:'#f4f1ea', ink2:'#ffffff', ink3:'#e8e3d8', cream:'#0a0c0f', muted:'#6b7684', line:'#d8d2c4', amber:'#d8871a', white:'#111111' }
};

/*
 * 部门 / 职位固定选项。
 * 职位表依据本项目实有角色整理：致谢页明确的「模组调音师」「作者」「协作者」，
 * 站点 / README 涉及的程序、美术、音频、文档、测试、翻译、站点维护等，
 * 以及工牌场景（OPERATOR BADGE）下的运行、安全、管理岗位。
 */
var COMBO_OPTIONS = {
  dept: [
    { group:'研发与工程', items:['技术研发部','反应堆运行部','系统工程中台','测试与质保部'] },
    { group:'创作与内容', items:['音频与美术部','文档与社区部','本地化组'] },
    { group:'运行与保障', items:['安全与辐射防护部','运维保障部','项目管理部'] }
  ],
  pos: [
    { group:'模组开发（MOD）', items:['模组作者','程序开发','模组调音师','音效设计','贴图美术','界面设计','文档编写','本地化翻译','测试验证','站点维护'] },
    { group:'运行与工程（OPS）', items:['首席工程师','系统架构师','反应堆操作员','控制室值班员','辐射防护员','设备维护工程师','运维工程师','安全审计员'] },
    { group:'管理与社区（MGMT）', items:['项目负责人','技术总监','社区运营','管理员'] }
  ]
};
function flatOptions(key){
  return COMBO_OPTIONS[key].reduce(function(a,g){ return a.concat(g.items); },[]);
}

var W=900, H=1320, M=64;
var CW=1000, CH=1400;            /* 任职证明画布 */
var cv = document.getElementById('badgeCanvas');
var ctx = cv.getContext('2d');
var certCv = document.getElementById('certCanvas');
var certCtx = certCv.getContext('2d');
var avatarImg = null;
var partnerImg = null;          /* 自定义上传的合作商 LOGO */
var partnerMode = 'none';       /* none / tnpp / custom */
var tnppImg = null;             /* 预设 TNPP：透明背景 + 黄字原色，直接透出工牌背景实现无缝贴合 */

/* canvas 字体：只接受 "weight size family"，多一个 style 前缀整条会失效 */
function f(weight,size,family){ return weight+' '+size+'px '+(family||'"Microsoft YaHei UI","PingFang SC","Noto Sans SC",sans-serif'); }
function mono(weight,size){ return f(weight,size,'"Consolas","Cascadia Mono",monospace'); }
function rgba(hex,a){ var n=parseInt(hex.slice(1),16); return 'rgba('+((n>>16)&255)+','+((n>>8)&255)+','+(n&255)+','+a+')'; }

function rr(g,x,y,w,h,r){
  g.beginPath();
  g.moveTo(x+r,y);
  g.arcTo(x+w,y,x+w,y+h,r);
  g.arcTo(x+w,y+h,x,y+h,r);
  g.arcTo(x,y+h,x,y,r);
  g.arcTo(x,y,x+w,y,r);
  g.closePath();
}
function fitFont(g,text,maxW,start,min,weight,family){
  var s=start; g.font=f(weight,s,family);
  while(g.measureText(text).width>maxW && s>min){ s-=2; g.font=f(weight,s,family); }
  return s;
}

/* ── Code 128 (字符集 B) 条码：可被手机 / 扫码枪真实识别 ──
 * 编码规则：START_B(104) + 每个可打印字符(ASCII-32) + 校验位 + STOP(106)。
 * 校验位 = (START + Σ 值×位序) mod 103。每个码字对应 11 模块宽窄序列，STOP 为 13 模块。
 * 左右各留 10 模块静区（quiet zone），扫码头靠静区判边界，缺静区会扫不出来。
 */
var C128=[
 '212222','222122','222221','121223','121322','131222','122213','122312','132212','221213',
 '221312','231212','112232','122132','122231','113222','123122','123221','223211','221132',
 '221231','213212','223112','312131','311222','321122','321221','312212','322112','322211',
 '212123','212321','232121','111323','131123','131321','112313','132113','132311','211313',
 '231113','231311','112133','112331','132131','113123','113321','133121','313121','211331',
 '231131','213113','213311','213131','311123','311321','331121','312113','312311','332111',
 '314111','221411','431111','111224','111422','121124','121421','141122','141221','112214',
 '112412','122114','122411','142112','142211','241211','221114','413111','241112','134111',
 '111242','121142','121241','114212','124112','124211','411212','421112','421211','212141',
 '214121','412121','111143','111341','131141','114113','114311','411113','411311','113141',
 '114131','311141','411131','211412','211214','211232','2331112'
];
function rep(ch,n){ var s=''; for(var i=0;i<n;i++) s+=ch; return s; }
function drawBarcode(g,text,x,y,width,height,color){
  var s=String(text||'0');
  /* Code128 B 仅支持 ASCII 32..126；QQ 号为纯数字，天然满足 */
  var codes=[104]; // START B
  for(var i=0;i<s.length;i++){
    var cc=s.charCodeAt(i);
    if(cc>=32 && cc<=126) codes.push(cc-32);
  }
  var sum=104;
  for(var j=1;j<codes.length;j++) sum+=codes[j]*j;
  codes.push(sum%103); // CHECK
  codes.push(106);     // STOP
  /* 展开为 1=条 0=空 的模块序列 */
  var bits='', bar=true;
  codes.forEach(function(code){
    var pat=C128[code];
    for(var k=0;k<pat.length;k++){ bits+=rep(bar?'1':'0',+pat[k]); bar=!bar; }
  });
  var quiet=10, modules=quiet+bits.length+quiet, mw=width/modules;
  g.fillStyle=color;
  var cx=x+quiet*mw;
  for(var b=0;b<bits.length;b++){
    if(bits[b]==='1') g.fillRect(cx+b*mw,y,mw+0.7,height); // +0.7 消除亚像素缝隙
  }
}

/* ── 主绘制 ── */
function draw(g,scale,p){
  var level=LEVELS[curLevel];
  var lvColor=level.color;
  var lvHi=level.hi||lvColor;
  var isLight=(curTheme==='light');
  var name=val('f-name')||'未命名';
  var serial=val('f-serial')||'100861001';
  var dept=val('f-dept')||'—';
  var pos=val('f-pos')||'—';
  var projRaw=val('f-proj').trim();
  var projects=projRaw ? projRaw.split(/[\/,，、]/).map(function(s){return s.trim();}).filter(Boolean) : [];
  var issue=todayDisplay();

  g.save();
  g.setTransform(scale,0,0,scale,0,0);
  g.clearRect(0,0,W,H);

  var isBlack=(level.card==='black');

  /* 底：SVIP 为至尊黑卡——深邃黑底带金属渐变层次（非纯黑、非冷灰），右上合作商 LOGO 区域无缝贴合；
   * 其余等级保留深蓝灰控制台层次 */
  var bgg=g.createLinearGradient(0,0,W,H);
  if(isBlack){
    bgg.addColorStop(0,'#17171C'); bgg.addColorStop(.5,'#0A0A0C'); bgg.addColorStop(1,'#0D0D11');
  }else{
    bgg.addColorStop(0,p.ink2); bgg.addColorStop(.5,p.ink); bgg.addColorStop(1,p.ink3);
  }
  g.fillStyle=bgg; g.fillRect(0,0,W,H);
  if(isBlack){
    var metal=g.createLinearGradient(0,0,W,H);
    metal.addColorStop(0,'rgba(240,220,168,0)'); metal.addColorStop(.42,'rgba(240,220,168,.03)');
    metal.addColorStop(.5,'rgba(240,220,168,.07)'); metal.addColorStop(.58,'rgba(240,220,168,.03)');
    metal.addColorStop(1,'rgba(240,220,168,0)');
    g.fillStyle=metal; g.fillRect(0,0,W,H);
  }
  /* 细网格：琥珀极淡；黑卡不画，保证整面（含右上合作商 LOGO 周围）为黑金无缝 */
  if(!isBlack){
    g.strokeStyle=rgba(p.amber,.028); g.lineWidth=1;
    for(var gx=0;gx<W;gx+=36){ g.beginPath(); g.moveTo(gx,0); g.lineTo(gx,H); g.stroke(); }
    for(var gy=0;gy<H;gy+=36){ g.beginPath(); g.moveTo(0,gy); g.lineTo(W,gy); g.stroke(); }
  }
  /* 顶部等级色光晕（克制）；黑卡不画，避免右上合作商 LOGO 区域偏琥珀色、保持黑金质感 */
  if(!isBlack){
    var glow=g.createRadialGradient(W-40,-30,20,W-40,-30,460);
    glow.addColorStop(0,rgba(lvColor,.13)); glow.addColorStop(1,rgba(lvColor,0));
    g.fillStyle=glow; g.fillRect(W-560,-180,560,560);
  }
  /* 左侧等级色竖条 */
  g.fillStyle=lvColor; g.fillRect(0,0,10,H);

  /* 顶部 LOGO + HBMZZ */
  drawLogo(g,M,72,96,p,isLight);
  g.fillStyle=p.cream; g.font=f(700,46); g.textBaseline='alphabetic';
  g.fillText('HBMZZ',M+116,140);
  g.fillStyle=p.muted; g.font=mono(600,15);
  g.fillText('OPERATOR BADGE · 操作员工牌',M+118,166);

  /* 右上：合作商 LOGO 区域
   * 钥匙口令版本：默认不展示合作商 LOGO，但区域本身在页面顶部保留（见表单）。
   * 当未选择合作商时画布上完全留空、不画占位框；
   * 当添加合作商（tnpp 预设 / custom 上传）时，才在该区域绘制对应 LOGO（白底版本）。
   */
  var plW=300, plH=96, plX=W-M-plW, plY=68;
  var activePartner = partnerMode==='tnpp' ? tnppImg : (partnerMode==='custom' ? partnerImg : null);
  if(activePartner && activePartner.naturalWidth>0 && activePartner.naturalHeight>0){
    var ps=Math.min(plW/activePartner.naturalWidth,plH/activePartner.naturalHeight);
    var pw=activePartner.naturalWidth*ps, ph=activePartner.naturalHeight*ps;
    g.drawImage(activePartner,plX+(plW-pw)/2,plY+(plH-ph)/2,pw,ph);
  }
  /* 无合作商时不画任何占位：区域隐藏，待添加后再显示 */

  /* 分隔线 */
  g.fillStyle=rgba(isBlack?lvHi:lvColor,isBlack?.5:.55); g.fillRect(M,196,W-2*M,2);

  /* ── 主区：头像 + 姓名职位 ── */
  var avY=224, avS=312, avX=M;
  rr(g,avX,avY,avS,avS,18);
  if(avatarImg){
    g.save(); rr(g,avX,avY,avS,avS,18); g.clip();
    var s=Math.max(avS/avatarImg.width,avS/avatarImg.height);
    var w=avatarImg.width*s, h=avatarImg.height*s;
    g.drawImage(avatarImg,avX+(avS-w)/2,avY+(avS-h)/2,w,h);
    g.restore();
    g.strokeStyle=rgba(isBlack?lvHi:lvColor,.6); g.lineWidth=3; rr(g,avX,avY,avS,avS,18); g.stroke();
  } else {
    g.fillStyle=p.ink2; rr(g,avX,avY,avS,avS,18); g.fill();
    g.setLineDash([10,8]); g.strokeStyle=rgba(p.cream,.16); g.lineWidth=2;
    rr(g,avX,avY,avS,avS,18); g.stroke(); g.setLineDash([]);
    g.fillStyle=rgba(p.cream,.22); g.font=f(700,142); g.textAlign='center';
    g.fillText(name.charAt(0)||'?',avX+avS/2,avY+avS/2+50); g.textAlign='left';
  }
  /* 头像角标：等级代码 */
  g.fillStyle=lvColor; rr(g,avX+18,avY+18,70,34,6); g.fill();
  g.fillStyle=isBlack?'#0A0A0C':p.ink; g.font=mono(700,18); g.textAlign='center';
  g.fillText(level.code,avX+18+35,avY+18+24); g.textAlign='left';

  var tx=M+avS+44, maxW=W-M-tx;
  var ty=avY+72;
  g.fillStyle=p.cream; fitFont(g,name,maxW,70,30,700);
  g.fillText(name,tx,ty);
  ty+=42;
  g.fillStyle=p.muted; g.font=mono(600,16);
  g.fillText('部门 / DEPARTMENT',tx,ty); ty+=30;
  g.fillStyle=p.cream; fitFont(g,dept,maxW,32,18,700);
  g.fillText(dept,tx,ty); ty+=48;
  g.fillStyle=p.muted; g.font=mono(600,16);
  g.fillText('职位 / POSITION',tx,ty); ty+=30;
  g.fillStyle=p.cream; fitFont(g,pos,maxW,32,18,700);
  g.fillText(pos,tx,ty);

  /* 星标绘制器 */
  function star(gx,gy,size,on){
    g.beginPath();
    g.moveTo(gx+size*0.5,gy);
    g.lineTo(gx+size*0.615,gy+size*0.34); g.lineTo(gx+size*0.98,gy+size*0.34);
    g.lineTo(gx+size*0.685,gy+size*0.56); g.lineTo(gx+size*0.795,gy+size*0.9);
    g.lineTo(gx+size*0.5,gy+size*0.69); g.lineTo(gx+size*0.205,gy+size*0.9);
    g.lineTo(gx+size*0.315,gy+size*0.56); g.lineTo(gx+size*0.02,gy+size*0.34);
    g.lineTo(gx+size*0.385,gy+size*0.34); g.closePath();
    if(on){ g.fillStyle=lvHi; g.fill(); }
    else { g.strokeStyle=rgba(p.cream,.26); g.lineWidth=2; g.stroke(); }
  }
  var starY=avY+avS-30;
  for(var si=0;si<5;si++) star(tx+si*36,starY,26,si<level.stars);

  /* ── 等级徽章横条（由右上移到下方，独立于权限清单） ── */
  var bandY=avY+avS+34, bandH=88, bandX=M, bandW=W-2*M;
  rr(g,bandX,bandY,bandW,bandH,12);
  if(isBlack){
    var bbg=g.createLinearGradient(bandX,bandY,bandX+bandW,bandY+bandH);
    bbg.addColorStop(0,'#17171C'); bbg.addColorStop(.5,'#0A0A0C'); bbg.addColorStop(1,'#0D0D11');
    g.fillStyle=bbg; g.fill();
    g.save(); rr(g,bandX,bandY,bandW,bandH,12); g.clip();
    var sh=g.createLinearGradient(bandX,bandY,bandX+bandW,bandY+bandH);
    sh.addColorStop(0,'rgba(240,220,168,0)'); sh.addColorStop(.5,'rgba(240,220,168,.16)'); sh.addColorStop(1,'rgba(240,220,168,0)');
    g.fillStyle=sh; g.fillRect(bandX,bandY,bandW,bandH); g.restore();
    g.strokeStyle=lvHi; g.lineWidth=2.5; g.stroke();
  } else {
    g.fillStyle=rgba(lvColor,.08); g.fill();
    g.strokeStyle=rgba(lvColor,.55); g.lineWidth=2; g.stroke();
  }
  g.fillStyle=lvHi; g.fillRect(bandX,bandY,8,bandH);
  g.textAlign='left'; g.font=f(700,46); g.fillStyle=lvHi;
  g.fillText(level.cn,bandX+32,bandY+53);
  g.font=mono(700,15); g.fillStyle=isBlack?lvHi:rgba(lvColor,.85);
  g.fillText(level.en,bandX+34,bandY+77);
  var bStarX=bandX+250, bStarY=bandY+30;
  for(var bi=0;bi<5;bi++) star(bStarX+bi*40,bStarY,34,bi<level.stars);
  g.textAlign='right'; g.font=mono(700,34); g.fillStyle=lvHi;
  g.fillText(level.code,bandX+bandW-28,bandY+54);
  g.font=mono(600,14); g.fillStyle=isBlack?lvHi:rgba(lvColor,.9);
  g.fillText(level.tag?('◆ '+level.tag):('CLEARANCE '+level.cn),bandX+bandW-28,bandY+77);
  g.textAlign='left';

  /* ── 权限清单区 ── */
  var accTop=bandY+bandH+22;
  g.fillStyle=p.muted; g.font=mono(600,15);
  g.fillText('可访问清单 / ACCESS LIST',M,accTop-8);
  var accH=48+level.access.length*28+16;
  rr(g,M,accTop,W-2*M,accH,12);
  g.fillStyle=rgba(isBlack?lvHi:lvColor,isBlack?.045:.05); g.fill();
  g.strokeStyle=rgba(isBlack?lvHi:lvColor,isBlack?.3:.35); g.lineWidth=2; g.stroke();
  g.fillStyle=lvHi; g.fillRect(M,accTop,8,accH);
  var ly=accTop+42;
  level.access.forEach(function(item,idx){
    g.fillStyle=lvHi; g.font=mono(700,17); g.textAlign='center';
    g.fillText(String(idx+1).padStart(2,'0'),M+34,ly);
    g.textAlign='left';
    g.fillStyle=rgba(p.cream,.92); g.font=f(600,20);
    g.fillText(item,M+64,ly);
    if(idx<level.access.length-1){ g.fillStyle=rgba(p.cream,.06); g.fillRect(M+24,ly+11,W-2*M-48,1); }
    ly+=28;
  });

  /* ── 负责项目 chips ── */
  var projY=accTop+accH+42;
  if(projects.length){
    g.fillStyle=p.muted; g.font=mono(600,15);
    g.fillText('负责项目 / PROJECTS',M,projY);
    var chipY=projY+16, cx=M, chipH=42, gap=12;
    projects.forEach(function(pr){
      g.font=f(600,19);
      var tw=g.measureText(pr).width, cw=Math.min(tw+40,W-2*M);
      if(cx+cw>W-M){ cx=M; chipY+=chipH+10; }
      rr(g,cx,chipY,cw,chipH,8);
      g.fillStyle=rgba(p.amber,.10); g.fill();
      g.strokeStyle=rgba(p.amber,.55); g.lineWidth=1.5; g.stroke();
      g.fillStyle=p.amber; g.font=f(600,19);
      g.fillText(pr,cx+20,chipY+28);
      cx+=cw+gap;
    });
  }

  /* ── 条纹码（QQ 号，Code128 可扫描） ── */
  var bcY=H-224;
  var qq=(serial.replace(/\D/g,'')||'0').slice(0,11);
  g.fillStyle=p.muted; g.font=mono(600,14);
  g.fillText('条纹码 / QQ 号 · SCANNABLE CODE128',M,bcY-16);
  /* 白底承载条码，保证扫码对比度；深色主题下必须白底黑条 */
  g.fillStyle='#ffffff'; rr(g,M-10,bcY-4,W-2*M+20,120,6); g.fill();
  drawBarcode(g,qq,M,bcY+8,W-2*M,100,'#0a0a0a');
  g.fillStyle=p.cream; g.font=mono(700,26); g.textAlign='center';
  g.fillText(qq,M+(W-2*M)/2,bcY+142); g.textAlign='left';

  /* ── 页脚 ── */
  var fy=H-52;
  g.fillStyle=rgba(p.cream,.12); g.fillRect(M,fy-22,W-2*M,1);
  g.fillStyle=p.muted; g.font=mono(500,15);
  g.fillText('HBMZZ · 核科技社区版附属',M,fy+6);
  var right='签发 '+issue+'  ·  '+level.code+' '+level.en;
  g.textAlign='right'; g.fillText(right,W-M,fy+6); g.textAlign='left';
  g.fillStyle=lvHi; g.fillRect(M,fy+18,80,4);

  g.restore();
}

/* ── 任职证明绘制（含 HBMZZ 人事部正式公章） ── */
function drawSeal(g,cx,cy,r){
  g.save();
  g.translate(cx,cy);
  g.rotate(-0.12);
  var red='rgba(178,34,34,.90)';
  g.strokeStyle=red; g.fillStyle=red;
  /* 外双环 */
  g.lineWidth=r*0.055; g.beginPath(); g.arc(0,0,r,0,Math.PI*2); g.stroke();
  g.lineWidth=r*0.018; g.beginPath(); g.arc(0,0,r*0.90,0,Math.PI*2); g.stroke();
  /* 环带淡红填充 */
  g.save();
  g.beginPath(); g.arc(0,0,r*0.90,0,Math.PI*2); g.arc(0,0,r*0.62,0,Math.PI*2,true);
  g.fillStyle='rgba(178,34,34,.10)'; g.fill('evenodd');
  g.restore();
  /* 环形文字：上弧机构名、下弧章种 */
  arcText(g,'HBMZZ 人事部',0,0,r*0.755,-Math.PI*0.82,-Math.PI*0.18,r*0.155,true);
  arcText(g,'人事专用章',0,0,r*0.755,Math.PI*0.18,Math.PI*0.82,r*0.135,false);
  /* 中心五角星 */
  star(g,0,-r*0.02,r*0.34,r*0.145,red);
  /* 星下横线 */
  g.fillRect(-r*0.20,r*0.30,r*0.40,r*0.022);
  g.restore();
}
function arcText(g,text,cx,cy,r,a0,a1,size,top){
  var chars=text.split(''), n=chars.length;
  var span=a1-a0, step=n>1?span/(n-1):0;
  g.save(); g.textAlign='center'; g.textBaseline='middle';
  g.font=f(700,Math.round(size),'"Microsoft YaHei UI","PingFang SC",sans-serif');
  g.fillStyle='rgba(178,34,34,.92)';
  for(var i=0;i<n;i++){
    var a=a0+step*i;
    g.save();
    g.translate(cx+Math.cos(a)*r,cy+Math.sin(a)*r);
    g.rotate(a+(top?-Math.PI/2:Math.PI/2));
    g.fillText(chars[i],0,0);
    g.restore();
  }
  g.restore();
}
function star(g,cx,cy,rO,rI,color){
  g.save(); g.fillStyle=color; g.beginPath();
  for(var i=0;i<10;i++){
    var r=i%2?rI:rO, a=-Math.PI/2+i*Math.PI/5;
    var x=cx+Math.cos(a)*r, y=cy+Math.sin(a)*r;
    if(i===0) g.moveTo(x,y); else g.lineTo(x,y);
  }
  g.closePath(); g.fill(); g.restore();
}
function drawCert(g,scale){
  var level=LEVELS[curLevel];
  var name=val('f-name')||'未命名', dept=val('f-dept')||'—', pos=val('f-pos')||'—';
  var serial=(val('f-serial')||'100861001').replace(/\D/g,'').slice(0,11)||'0';
  var issue=todayDisplay();
  var certNo='HBMZZ-HR-'+issue.replace(/\./g,'')+'-'+serial.slice(-4);
  g.save();
  g.setTransform(scale,0,0,scale,0,0);
  g.clearRect(0,0,CW,CH);
  /* 纸底：米白档案纸 */
  g.fillStyle='#f4f1ea'; g.fillRect(0,0,CW,CH);
  var pg=g.createLinearGradient(0,0,0,CH);
  pg.addColorStop(0,'rgba(255,255,255,.5)'); pg.addColorStop(1,'rgba(210,200,180,.18)');
  g.fillStyle=pg; g.fillRect(0,0,CW,CH);
  /* 双线边框 */
  g.strokeStyle='#b9a274'; g.lineWidth=3; g.strokeRect(34,34,CW-68,CH-68);
  g.strokeStyle='#d8cba8'; g.lineWidth=1; g.strokeRect(44,44,CW-88,CH-88);
  /* 四角装饰 */
  g.fillStyle='#b9a274';
  [[34,34],[CW-34,34],[34,CH-34],[CW-34,CH-34]].forEach(function(pt){
    g.fillRect(pt[0]-5,pt[1]-5,10,10);
  });
  /* 顶部 LOGO + 机构名 */
  drawLogo(g,74,72,64,{cream:'#0a0c0f',amber:'#d8871a',muted:'#6b7684'},true);
  g.fillStyle='#1a1a1a'; g.font=f(700,30); g.textAlign='left';
  g.fillText('HBMZZ',152,120);
  g.fillStyle='#8a7a55'; g.font=mono(600,13);
  g.fillText('HUMAN RESOURCES DEPARTMENT · 人事部',152,143);
  /* 标题 */
  g.textAlign='center';
  g.fillStyle='#141414'; g.font=f(700,52,'"Microsoft YaHei UI","PingFang SC",serif');
  g.fillText('任 职 证 明',CW/2,232);
  g.fillStyle='#9a8a63'; g.font=mono(600,15);
  g.fillText('CERTIFICATE OF APPOINTMENT',CW/2,262);
  g.strokeStyle='#b9a274'; g.lineWidth=2; g.beginPath(); g.moveTo(150,284); g.lineTo(CW-150,284); g.stroke();
  /* 正文 */
  g.fillStyle='#2a2a2a'; g.font=f(500,22,'"Microsoft YaHei UI","PingFang SC",serif'); g.textAlign='left';
  var lines=[
    '兹证明  '+name+'  同志，系 HBMZZ 成员，现就任于：',
    '  '+dept+'，担任  '+pos+' 职务。',
    '经核定，其权限等级为 '+level.cn+'（'+level.en+' · '+level.code+'），',
    '享有相应区域通行与系统操作权限，特发此证，以资证明。'
  ];
  lines.forEach(function(ln,i){ g.fillText(ln,110,340+i*44); });
  /* 信息表 */
  var rows=[
    ['姓名 / NAME',name],['部门 / DEPARTMENT',dept],['职位 / POSITION',pos],
    ['权限等级 / CLEARANCE',level.cn+'  '+level.en+'  ['+level.code+']'],
    ['身份识别 / QQ CODE',serial],['签发日期 / DATE',issue],['证明编号 / NO.',certNo]
  ];
  var ty=560, lw=250, rx=110+lw;
  rows.forEach(function(row,i){
    g.fillStyle=i%2?'rgba(185,162,116,.08)':'rgba(255,255,255,.35)';
    g.fillRect(110,ty-26,CW-220,46);
    g.fillStyle='#8a7a55'; g.font=mono(600,15); g.textAlign='left';
    g.fillText(row[0],126,ty+4);
    g.fillStyle='#141414'; g.font=f(700,20);
    g.fillText(row[1],rx,ty+4);
    ty+=52;
  });
  /* 底部落款 + 公章 */
  g.fillStyle='#5a5240'; g.font=f(600,18,'"Microsoft YaHei UI","PingFang SC",serif'); g.textAlign='left';
  g.fillText('签发单位：HBMZZ 人事部',110,CH-190);
  g.fillText('签发日期：'+issue,110,CH-158);
  g.fillStyle='#8a7a55'; g.font=mono(600,14);
  g.fillText('本证明仅限内部使用 · VERIFY: '+certNo,110,CH-120);
  drawSeal(g,CW-218,CH-208,112);
  g.restore();
}
function val(id){ return document.getElementById(id).value; }
function render(){
  var scale=+(document.getElementById('f-scale').value||2);
  cv.width=W*scale; cv.height=H*scale;
  draw(ctx,scale,PALETTES[curTheme]);
  document.getElementById('previewDim').textContent=(W*scale)+' × '+(H*scale);
  /* 证明固定 1×（1000×1400），随表单实时更新 */
  certCv.width=CW; certCv.height=CH;
  drawCert(certCtx,1);
}

/* ── 表单交互 ── */
var curTheme='dark';
['f-name','f-proj','f-serial','f-issue','f-theme','f-scale'].forEach(function(id){
  var el=document.getElementById(id);
  el.addEventListener('input',function(){
    if(id==='f-theme') curTheme=el.value;
    render();
  });
  el.addEventListener('change',function(){
    if(id==='f-theme') curTheme=el.value;
    render();
  });
});

/* ── 部门 / 职位组合框：点击展开选项，失焦收起，直接输入进入自由模式 ── */
function buildCombo(key){
  var input=document.getElementById('f-'+key);
  var wrap=document.getElementById(key+'Combo');
  var menu=document.getElementById(key+'Menu');
  var mode=document.getElementById(key+'Mode');
  var list=COMBO_OPTIONS[key];

  function setMode(m){
    mode.className='combo-mode'+(m?' '+m:'');
    mode.textContent = m==='picked' ? '已选' : m==='free' ? '自由输入' : '点击选择';
  }
  function markSelected(){
    var v=input.value.trim();
    var picked=flatOptions(key).indexOf(v)>=0;
    setMode(picked?'picked':(v?'free':''));
  }
  function close(){ wrap.classList.remove('open'); input.setAttribute('aria-expanded','false'); }
  function open(){
    closeAllCombos();
    wrap.classList.add('open'); input.setAttribute('aria-expanded','true');
    highlight();
  }
  function highlight(){
    Array.prototype.forEach.call(menu.querySelectorAll('.combo-opt'),function(o){
      if(o.getAttribute('data-value')===input.value.trim()) o.classList.add('sel');
      else o.classList.remove('sel');
    });
  }
  list.forEach(function(g){
    var gh=document.createElement('div'); gh.className='combo-group'; gh.textContent=g.group;
    menu.appendChild(gh);
    g.items.forEach(function(item){
      var opt=document.createElement('div');
      opt.className='combo-opt'; opt.setAttribute('role','option'); opt.setAttribute('data-value',item);
      opt.textContent=item;
      opt.addEventListener('mousedown',function(e){ e.preventDefault(); }); /* 防止先失焦 */
      opt.addEventListener('click',function(){
        input.value=item; setMode('picked'); close(); highlight(); render();
      });
      menu.appendChild(opt);
    });
  });
  input.addEventListener('click',function(){ open(); });
  input.addEventListener('focus',function(){ if(!wrap.classList.contains('open')) open(); });
  input.addEventListener('input',function(){ setMode(input.value.trim()?'free':''); close(); render(); });
  input.addEventListener('blur',function(){ setTimeout(close,120); });
  input.addEventListener('keydown',function(e){
    if(e.key==='Escape'){ close(); return; }
    if(e.key==='Enter' && wrap.classList.contains('open')){
      var first=menu.querySelector('.combo-opt.sel')||menu.querySelector('.combo-opt');
      if(first){ e.preventDefault(); input.value=first.getAttribute('data-value'); setMode('picked'); close(); render(); }
    }
  });
  markSelected();
  return { close:close, markSelected:markSelected, input:input };
}
var combos={ dept:buildCombo('dept'), pos:buildCombo('pos') };
function closeAllCombos(){ if(combos){ combos.dept.close(); combos.pos.close(); } }
document.addEventListener('click',function(e){
  if(combos && !e.target.closest('.combo')) closeAllCombos();
});

/* 等级控件 */
function buildLevels(){
  var box=document.getElementById('levels');
  box.innerHTML='';
  LEVEL_ORDER.forEach(function(key){
    var L=LEVELS[key];
    var el=document.createElement('div');
    el.className='level'+(L.card==='black'?' level--black':''); el.setAttribute('role','radio');
    el.setAttribute('aria-checked',key===curLevel?'true':'false');
    el.setAttribute('tabindex',key===curLevel?'0':'-1');
    el.style.setProperty('--lv-color',L.color);
    if(L.hi) el.style.setProperty('--lv-hi',L.hi);
    var stars='';
    for(var i=0;i<5;i++) stars+='<span class="star'+(i<L.stars?' on':'')+'"></span>';
    el.innerHTML='<div class="level-top"><span class="level-cn">'+L.cn+'</span><span class="level-code">'+L.code+'</span></div>'+
      '<div class="level-en">'+L.en+'</div><div class="stars">'+stars+'</div>'+
      (L.tag?'<div class="level-tag">'+L.tag+'</div>':'');
    el.addEventListener('click',function(){ selectLevel(key); });
    el.addEventListener('keydown',function(e){
      if(e.key===' '||e.key==='Enter'){ e.preventDefault(); selectLevel(key); }
    });
    box.appendChild(el);
  });
  updateAccessPreview();
}
function selectLevel(key){
  curLevel=key;
  Array.prototype.forEach.call(document.querySelectorAll('.level'),function(el,i){
    var on=LEVEL_ORDER[i]===key;
    el.setAttribute('aria-checked',on?'true':'false');
    el.setAttribute('tabindex',on?'0':'-1');
  });
  updateAccessPreview();
  render();
}
function updateAccessPreview(){
  var L=LEVELS[curLevel];
  document.getElementById('accessPreview').innerHTML=
    '<b>'+L.cn+' '+L.en+' · '+L.stars+' 星</b>'+(L.tag?' <span class="tag-inline">'+L.tag+'</span>':'')+'　可访问：'+
    L.access.map(function(a){return '<span class="chip">'+a+'</span>';}).join('');
}

/* 头像 */
var drop=document.getElementById('avatarDrop');
var fileInput=document.getElementById('f-avatar');
var thumb=document.getElementById('avatarThumb');
var clearBtn=document.getElementById('btn-clear-avatar');
function loadAvatarFile(file){
  if(!file || !/^image\//.test(file.type)) return;
  var url=URL.createObjectURL(file);
  var img=new Image();
  img.onload=function(){
    avatarImg=img;
    thumb.src=url; thumb.hidden=false;
    drop.classList.add('has-img'); clearBtn.hidden=false;
    render();
  };
  img.onerror=function(){ URL.revokeObjectURL(url); };
  img.src=url;
}
drop.addEventListener('click',function(){ fileInput.click(); });
fileInput.addEventListener('change',function(e){
  var file=e.target.files&&e.target.files[0];
  if(file) loadAvatarFile(file);
});
['dragenter','dragover'].forEach(function(ev){
  drop.addEventListener(ev,function(e){ e.preventDefault(); drop.classList.add('drag'); });
});
['dragleave','drop'].forEach(function(ev){
  drop.addEventListener(ev,function(e){ e.preventDefault(); drop.classList.remove('drag'); });
});
drop.addEventListener('drop',function(e){
  var file=e.dataTransfer&&e.dataTransfer.files&&e.dataTransfer.files[0];
  if(file) loadAvatarFile(file);
});
clearBtn.addEventListener('click',function(e){
  e.stopPropagation();
  avatarImg=null; fileInput.value='';
  thumb.hidden=true; thumb.removeAttribute('src');
  drop.classList.remove('has-img'); clearBtn.hidden=true;
  render();
});

/* ── 签发日期 ── */
function pad2(n){ return String(n).padStart(2,'0'); }
function todayInput(){ var n=new Date(); return n.getFullYear()+'-'+pad2(n.getMonth()+1)+'-'+pad2(n.getDate()); }
function todayDisplay(){
  var raw=document.getElementById('f-issue').value;
  var m=/^(\d{4})-(\d{2})-(\d{2})$/.exec(raw||'');
  return m ? (m[1]+'.'+m[2]+'.'+m[3]) : todayInput().replace(/-/g,'.');
}

/* ── 合作商 LOGO：无 / TNPP 预设（透明贴合）/ 自定义上传 ── */
var partnerDrop=document.getElementById('partnerDrop');
var partnerInput=document.getElementById('f-partner');
var partnerThumb=document.getElementById('partnerThumb');
var partnerClear=document.getElementById('btn-clear-partner');
var partnerModeSel=document.getElementById('f-partner-mode');
var partnerUpload=document.getElementById('partnerUpload');

/* 预设 TNPP：透明背景 + 黄字原色；背景直接透出工牌，与实时预览一致、无缝贴合。
 * 以内嵌 data URI 加载（见 tnpp-data.js），避免 file:// / 静态快照下外链图片污染 canvas
 * 导致 toBlob 导出失败。data URI 视为同源，不会污染画布。 */
var TNPP_SRC=(window.TNPP_DATAURI||'assets/brand/partner-tnpp.png');
function loadTnpp(){ var img=new Image(); img.onload=function(){ tnppImg=img; render(); }; img.src=TNPP_SRC; }

function syncPartnerMode(){
  partnerMode=partnerModeSel.value;
  partnerUpload.hidden = (partnerMode!=='custom');
  render();
}
partnerModeSel.addEventListener('change',syncPartnerMode);

function loadPartnerFile(file){
  if(!file || !/^image\//.test(file.type)) return;
  var url=URL.createObjectURL(file);
  var img=new Image();
  img.onload=function(){
    partnerImg=img;
    partnerThumb.src=url; partnerThumb.hidden=false;
    partnerDrop.classList.add('has-img'); partnerClear.hidden=false;
    render();
  };
  img.onerror=function(){ URL.revokeObjectURL(url); };
  img.src=url;
}
partnerDrop.addEventListener('click',function(){ partnerInput.click(); });
partnerInput.addEventListener('change',function(e){
  var file=e.target.files&&e.target.files[0];
  if(file) loadPartnerFile(file);
});
['dragenter','dragover'].forEach(function(ev){
  partnerDrop.addEventListener(ev,function(e){ e.preventDefault(); partnerDrop.classList.add('drag'); });
});
['dragleave','drop'].forEach(function(ev){
  partnerDrop.addEventListener(ev,function(e){ e.preventDefault(); partnerDrop.classList.remove('drag'); });
});
partnerDrop.addEventListener('drop',function(e){
  var file=e.dataTransfer&&e.dataTransfer.files&&e.dataTransfer.files[0];
  if(file) loadPartnerFile(file);
});
partnerClear.addEventListener('click',function(e){
  e.stopPropagation();
  partnerImg=null; partnerInput.value='';
  partnerThumb.hidden=true; partnerThumb.removeAttribute('src');
  partnerDrop.classList.remove('has-img'); partnerClear.hidden=true;
  render();
});

/* 导出：共用下载函数（含 canvas 污染兜底提示） */
function triggerDownload(href,filename){
  var a=document.createElement('a');
  a.href=href; a.download=filename;
  document.body.appendChild(a); a.click(); a.remove();
  if(href.indexOf('blob:')===0) setTimeout(function(){ URL.revokeObjectURL(href); },2000);
}
function downloadCanvas(canvas,filename){
  try{ canvas.toDataURL('image/png'); }  /* 预检：污染画布会在此抛 SecurityError */
  catch(e){ alert('导出失败：画布被外部图片污染，请改用预设 LOGO 或重新上传图片。'); return; }
  if(canvas.toBlob){
    canvas.toBlob(function(blob){
      if(!blob){ triggerDownload(canvas.toDataURL('image/png'),filename); return; }
      triggerDownload(URL.createObjectURL(blob),filename);
    },'image/png');
  } else {
    triggerDownload(canvas.toDataURL('image/png'),filename);
  }
}
function safeName(){ return (val('f-name').trim()||'badge').replace(/[\\/:*?"<>|]/g,'_'); }
document.getElementById('btn-export').addEventListener('click',function(){
  downloadCanvas(cv,safeName()+'-HBMZZ-'+LEVELS[curLevel].en+'.png');
});
document.getElementById('btn-export-cert').addEventListener('click',function(){
  /* 确保证明画布为最新内容 */
  drawCert(certCtx,1);
  downloadCanvas(certCv,safeName()+'-HBMZZ-任职证明.png');
});

/* 重置 */
document.getElementById('btn-reset').addEventListener('click',function(){
  var defs={'f-name':'','f-serial':'100861001','f-dept':'','f-pos':'','f-proj':''};
  Object.keys(defs).forEach(function(k){ document.getElementById(k).value=defs[k]; });
  document.getElementById('f-issue').value=todayInput();
  document.getElementById('f-theme').value='dark';
  document.getElementById('f-scale').value='2';
  closeAllCombos();
  combos.dept.markSelected(); combos.pos.markSelected();
  avatarImg=null; fileInput.value='';
  thumb.hidden=true; thumb.removeAttribute('src');
  drop.classList.remove('has-img'); clearBtn.hidden=true;
  /* 合作商恢复默认「无」 */
  partnerModeSel.value='none'; partnerMode='none'; partnerUpload.hidden=true;
  partnerImg=null; partnerInput.value='';
  partnerThumb.hidden=true; partnerThumb.removeAttribute('src');
  partnerDrop.classList.remove('has-img'); partnerClear.hidden=true;
  curTheme='dark'; selectLevel('staff');
  render();
});

/* 初始化 */
document.getElementById('f-issue').value=todayInput();
buildLevels();
syncPartnerMode();
loadTnpp();
render();
})();
