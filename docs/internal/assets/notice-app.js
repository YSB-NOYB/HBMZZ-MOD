/* HBMZZ 裁员通知生成器 — 纯本地绘制与导出 */
(function(){
'use strict';

/* LOGO：按站点原始 SVG 几何（viewBox 0 0 64 64）在 canvas 上重绘 */
function drawLogo(g,x,y,size,isLight){
  var main  = isLight ? '#0a0c0f' : '#e6ecf3';
  var amber = isLight ? '#c8871a' : '#f5a524';
  var screw = isLight ? '#6b7684' : '#48525f';
  g.save(); g.translate(x,y); var k=size/64; g.scale(k,k);
  g.strokeStyle=main; g.lineWidth=3.5; rr(g,3.5,3.5,57,57,3); g.stroke();
  g.fillStyle=screw;
  [[9.5,9.5],[51.5,9.5],[9.5,51.5],[51.5,51.5]].forEach(function(pt){ g.fillRect(pt[0],pt[1],3,3); });
  g.fillStyle=main; g.fillRect(19,17,7,30); g.fillRect(38,17,7,30);
  g.fillStyle=amber; g.fillRect(19,28.5,30,7);
  g.restore();
}

var PALETTES = {
  dark:  { bg:'#0b0f14', bg2:'#131a22', paper:false, title:'#f5a524', ink:'#e9edf2', sub:'#8b98a6', line:'#2b333d', accent:'#f5a524', accentDim:'#8a5c14', stripe:'rgba(245,165,36,.08)', sealOn:true },
  light: { bg:'#f4f1ea', bg2:'#ffffff', paper:true,  title:'#a9761a', ink:'#1a1a1a', sub:'#6b7684', line:'#d8cba8', accent:'#b98a2e', accentDim:'#b9a274', stripe:'rgba(185,162,116,.08)', sealOn:true }
};

var COMBO_OPTIONS = {
  dept: [
    { group:'研发与工程', items:['技术研发部','反应堆运行部','系统工程中台','测试与质保部'] },
    { group:'创作与内容', items:['音频与美术部','文档与社区部','本地化组'] },
    { group:'运行与保障', items:['安全与辐射防护部','运维保障部','项目管理部','人力资源部'] }
  ],
  pos: [
    { group:'模组开发（MOD）', items:['模组作者','程序开发','模组调音师','音效设计','贴图美术','界面设计','文档编写','本地化翻译','测试验证','站点维护'] },
    { group:'运行与工程（OPS）', items:['首席工程师','系统架构师','反应堆操作员','控制室值班员','辐射防护员','设备维护工程师','运维工程师','安全审计员'] },
    { group:'管理与社区（MGMT）', items:['项目负责人','技术总监','社区运营','管理员'] }
  ],
  reason: [
    { group:'经营与组织', items:['公司业务调整','部门撤并','组织架构优化','经营困难','岗位编制取消'] },
    { group:'其他', items:['劳动合同期满','双方协商一致','其他原因'] }
  ]
};
function flatOptions(key){ return COMBO_OPTIONS[key].reduce(function(a,g){ return a.concat(g.items); },[]); }

var SEVERANCE = {
  n1:'N+1 经济补偿', n:'N 经济补偿', n2:'N+2 经济补偿'
};

var W=900, H=1320, M=64;
var cv=document.getElementById('noticeCanvas');
var ctx=cv.getContext('2d');
var curTheme='dark';

/* ── helpers ── */
function f(weight,size,family){ return weight+' '+size+'px '+(family||'"Microsoft YaHei UI","PingFang SC","Noto Sans SC",sans-serif'); }
function mono(weight,size){ return f(weight,size,'"Consolas","Cascadia Mono",monospace'); }
function rr(g,x,y,w,h,r){
  g.beginPath(); g.moveTo(x+r,y); g.arcTo(x+w,y,x+w,y+h,r); g.arcTo(x+w,y+h,x,y+h,r); g.arcTo(x,y+h,x,y,r); g.arcTo(x,y,x+w,y,r); g.closePath();
}
function fitFont(g,text,maxW,start,min,weight,family){
  var s=start; g.font=f(weight,s,family);
  while(g.measureText(text).width>maxW && s>min){ s-=2; g.font=f(weight,s,family); }
  return s;
}
function wrapText(g,text,maxW){
  var lines=[], line='';
  for(var i=0;i<text.length;i++){
    var ch=text[i];
    if(ch==='\n'){ lines.push(line); line=''; continue; }
    if(g.measureText(line+ch).width>maxW && line){ lines.push(line); line=ch; }
    else line+=ch;
  }
  if(line) lines.push(line);
  return lines;
}
function val(id){ return document.getElementById(id).value; }
function todayISO(){
  var d=new Date(), m=('0'+(d.getMonth()+1)).slice(-2), day=('0'+d.getDate()).slice(-2);
  return d.getFullYear()+'-'+m+'-'+day;
}
function cnDate(s){
  if(!s) return '____ 年 __ 月 __ 日';
  var p=s.split('-'); return p[0]+' 年 '+(+p[1])+' 月 '+(+p[2])+' 日';
}
function compact(s){ return (s||'').replace(/-/g,''); }

/* ── 公章 ── */
function arcText(g,text,cx,cy,r,a0,a1,size,top){
  var chars=text.split(''), n=chars.length, span=a1-a0, step=n>1?span/(n-1):0;
  g.save(); g.textAlign='center'; g.textBaseline='middle';
  g.font=f(700,Math.round(size),'"Microsoft YaHei UI","PingFang SC",sans-serif');
  g.fillStyle='rgba(178,34,34,.92)';
  for(var i=0;i<n;i++){
    var a=a0+step*i;
    g.save(); g.translate(cx+Math.cos(a)*r,cy+Math.sin(a)*r);
    g.rotate(a+(top?-Math.PI/2:Math.PI/2)); g.fillText(chars[i],0,0); g.restore();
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
function drawSeal(g,cx,cy,r){
  g.save(); g.translate(cx,cy); g.rotate(-0.12);
  var red='rgba(178,34,34,.90)';
  g.strokeStyle=red; g.fillStyle=red;
  g.lineWidth=r*0.055; g.beginPath(); g.arc(0,0,r,0,Math.PI*2); g.stroke();
  g.lineWidth=r*0.018; g.beginPath(); g.arc(0,0,r*0.90,0,Math.PI*2); g.stroke();
  g.save(); g.beginPath(); g.arc(0,0,r*0.90,0,Math.PI*2); g.arc(0,0,r*0.62,0,Math.PI*2,true);
  g.fillStyle='rgba(178,34,34,.10)'; g.fill('evenodd'); g.restore();
  arcText(g,'HBMZZ 人事部',0,0,r*0.755,-Math.PI*0.82,-Math.PI*0.18,r*0.155,true);
  arcText(g,'人事专用章',0,0,r*0.755,Math.PI*0.18,Math.PI*0.82,r*0.135,false);
  star(g,0,-r*0.02,r*0.34,r*0.145,red);
  g.fillRect(-r*0.20,r*0.30,r*0.40,r*0.022);
  g.restore();
}

/* ── 绘制 ── */
function draw(g,scale,pal){
  var name=val('f-name')||'未命名';
  var serial=(val('f-serial')||'').replace(/\D/g,'').slice(0,11)||'—';
  var dept=val('f-dept')||'—', pos=val('f-pos')||'—';
  var reason=val('f-reason')||'公司业务调整';
  var join=val('f-join')?cnDate(val('f-join')):'—';
  var last=val('f-last')?cnDate(val('f-last')):'____ 年 __ 月 __ 日';
  var issue=val('f-issue')?cnDate(val('f-issue')):cnDate(todayISO());
  var sv=val('f-severance');
  var sev= sv==='custom' ? (val('f-severance-custom')||'协商约定') : SEVERANCE[sv];
  var note=val('f-note').trim();
  var no='HBMZZ-HR-TERM-'+compact(val('f-issue')||todayISO())+'-'+serial.slice(-4);

  g.save();
  g.setTransform(scale,0,0,scale,0,0);
  g.clearRect(0,0,W,H);

  /* 底 */
  g.fillStyle=pal.bg; g.fillRect(0,0,W,H);
  var bg=g.createLinearGradient(0,0,0,H);
  bg.addColorStop(0,'rgba(255,255,255,.04)'); bg.addColorStop(1,pal.paper?'rgba(190,170,130,.14)':'rgba(0,0,0,.24)');
  g.fillStyle=bg; g.fillRect(0,0,W,H);
  /* 网格纹理（深色） */
  if(!pal.paper){
    g.strokeStyle='rgba(255,255,255,.022)'; g.lineWidth=1;
    for(var x=0;x<=W;x+=44){ g.beginPath(); g.moveTo(x,0); g.lineTo(x,H); g.stroke(); }
    for(var y=0;y<=H;y+=44){ g.beginPath(); g.moveTo(0,y); g.lineTo(W,y); g.stroke(); }
  }
  /* 边框 */
  g.strokeStyle=pal.line; g.lineWidth=3; g.strokeRect(30,30,W-60,H-60);
  g.strokeStyle=pal.accentDim; g.lineWidth=1; g.strokeRect(40,40,W-80,H-80);
  g.fillStyle=pal.accentDim;
  [[30,30],[W-30,30],[30,H-30],[W-30,H-30]].forEach(function(pt){ g.fillRect(pt[0]-5,pt[1]-5,10,10); });

  /* 页眉 */
  drawLogo(g,66,66,50,pal.paper);
  g.fillStyle=pal.ink; g.font=f(700,26); g.textAlign='left';
  g.fillText('HBMZZ',132,104);
  g.fillStyle=pal.sub; g.font=mono(600,12);
  g.fillText('HUMAN RESOURCES DEPARTMENT · 人事部',132,126);
  g.textAlign='right'; g.font=mono(600,12); g.fillStyle=pal.sub;
  g.fillText('INTERNAL / 内部文件',W-66,104);
  g.fillStyle=pal.accentDim; g.font=mono(600,11);
  g.fillText(no,W-66,126);

  /* 标题 */
  g.textAlign='center';
  g.fillStyle=pal.title; g.font=f(700,52,'"Microsoft YaHei UI","PingFang SC",serif');
  g.fillText('裁 员 通 知',W/2,216);
  g.fillStyle=pal.sub; g.font=mono(600,15);
  g.fillText('NOTICE OF TERMINATION',W/2,248);
  g.strokeStyle=pal.accentDim; g.lineWidth=2;
  g.beginPath(); g.moveTo(150,272); g.lineTo(W-150,272); g.stroke();

  /* 正文 */
  g.textAlign='left'; g.fillStyle=pal.ink;
  g.font=f(500,21,'"Microsoft YaHei UI","PingFang SC",serif');
  var body=[
    '兹有  '+dept+'  '+pos+'  '+name+'  同志（工号 '+serial+'），',
    '因  '+reason+'，经公司研究决定，自',
    last+' 起解除与该同志的劳动关系。'
  ];
  body.forEach(function(ln,i){ g.fillText(ln,M+46,322+i*38); });

  /* 信息表 */
  var rows=[
    ['姓名 / NAME',name],
    ['部门 / DEPARTMENT',dept],
    ['职位 / POSITION',pos],
    ['工号 / QQ CODE',serial],
    ['入职日期 / HIRED',join],
    ['最后工作日 / LAST DAY',last],
    ['补偿方案 / SEVERANCE',sev],
    ['通知日期 / DATE',issue]
  ];
  var ty=474, lw=250, rx=M+46+lw;
  rows.forEach(function(row,i){
    g.fillStyle= i%2 ? pal.stripe : (pal.paper?'rgba(255,255,255,.35)':'rgba(255,255,255,.02)');
    g.fillRect(M+46,ty-27,W-2*(M+46),46);
    g.fillStyle=pal.sub; g.font=mono(600,14); g.textAlign='left';
    g.fillText(row[0],M+62,ty+3);
    g.fillStyle=pal.ink; g.font=f(700,19);
    fitFont(g,row[1],W-2*(M+46)-lw-40,19,13,700);
    g.fillText(row[1],rx,ty+3);
    ty+=50;
  });

  /* 补充说明 */
  if(note){
    var ny=ty+10;
    g.fillStyle=pal.sub; g.font=mono(600,13); g.textAlign='left';
    g.fillText('补充说明 / REMARKS',M+46,ny);
    g.fillStyle=pal.ink; g.font=f(500,18,'"Microsoft YaHei UI","PingFang SC",serif');
    var lines=wrapText(g,note,W-2*(M+46));
    lines.slice(0,4).forEach(function(ln,i){ g.fillText(ln,M+46,ny+30+i*30); });
  }

  /* 底部落款 + 公章 */
  var baseY=H-208;
  g.fillStyle=pal.sub; g.font=f(600,17,'"Microsoft YaHei UI","PingFang SC",serif'); g.textAlign='left';
  g.fillText('特此通知。',M+46,baseY);
  g.fillStyle=pal.ink; g.font=f(600,18,'"Microsoft YaHei UI","PingFang SC",serif');
  g.fillText('签发单位：HBMZZ 人事部',M+46,baseY+42);
  g.fillText('通知日期：'+issue,M+46,baseY+74);
  g.fillStyle=pal.accentDim; g.font=mono(600,13);
  g.fillText('本通知仅限内部使用 · VERIFY: '+no,M+46,baseY+108);
  drawSeal(g,W-190,H-228,104);

  g.restore();
}

function render(){
  var scale=+(document.getElementById('f-scale').value||2);
  cv.width=W*scale; cv.height=H*scale;
  draw(ctx,scale,PALETTES[curTheme]);
  document.getElementById('previewDim').textContent=(W*scale)+' × '+(H*scale);
}

/* ── 表单交互 ── */
['f-name','f-serial','f-join','f-last','f-issue','f-severance','f-severance-custom','f-note','f-theme','f-scale'].forEach(function(id){
  var el=document.getElementById(id);
  function upd(){
    if(id==='f-theme') curTheme=el.value;
    if(id==='f-severance') document.getElementById('customWrap').hidden = el.value!=='custom';
    render();
  }
  el.addEventListener('input',upd);
  el.addEventListener('change',upd);
});

/* 组合框 */
function buildCombo(key){
  var input=document.getElementById('f-'+key);
  var wrap=document.getElementById(key+'Combo');
  var menu=document.getElementById(key+'Menu');
  var mode=document.getElementById(key+'Mode');
  var list=COMBO_OPTIONS[key];
  function setMode(m){ mode.className='combo-mode'+(m?' '+m:''); mode.textContent = m==='picked'?'已选':m==='free'?'自由输入':'点击选择'; }
  function markSelected(){ var v=input.value.trim(); setMode(flatOptions(key).indexOf(v)>=0?'picked':(v?'free':'')); }
  function close(){ wrap.classList.remove('open'); input.setAttribute('aria-expanded','false'); }
  function open(){ closeAllCombos(); wrap.classList.add('open'); input.setAttribute('aria-expanded','true'); highlight(); }
  function highlight(){
    Array.prototype.forEach.call(menu.querySelectorAll('.combo-opt'),function(o){
      o.classList.toggle('sel', o.getAttribute('data-value')===input.value.trim());
    });
  }
  list.forEach(function(grp){
    var gh=document.createElement('div'); gh.className='combo-group'; gh.textContent=grp.group; menu.appendChild(gh);
    grp.items.forEach(function(item){
      var opt=document.createElement('div'); opt.className='combo-opt'; opt.setAttribute('role','option');
      opt.setAttribute('data-value',item); opt.textContent=item;
      opt.addEventListener('mousedown',function(e){ e.preventDefault(); });
      opt.addEventListener('click',function(){ input.value=item; setMode('picked'); close(); highlight(); render(); });
      menu.appendChild(opt);
    });
  });
  input.addEventListener('click',open);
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
  return { close:close };
}
var combos={ dept:buildCombo('dept'), pos:buildCombo('pos'), reason:buildCombo('reason') };
function closeAllCombos(){ if(combos){ combos.dept.close(); combos.pos.close(); combos.reason.close(); } }
document.addEventListener('click',function(e){ if(combos && !e.target.closest('.combo')) closeAllCombos(); });

/* 动作 */
function noticeText(){
  var no='HBMZZ-HR-TERM-'+compact(val('f-issue')||todayISO())+'-'+((val('f-serial')||'').replace(/\D/g,'').slice(-4)||'0000');
  var sv=val('f-severance'), sev= sv==='custom'?(val('f-severance-custom')||'协商约定'):SEVERANCE[sv];
  var note=val('f-note').trim();
  var s='裁 员 通 知\n\n';
  s+='编号：'+no+'\n\n';
  s+='兹有  '+val('f-dept')+'  '+val('f-pos')+'  '+val('f-name')+'  同志（工号 '+val('f-serial')+'），因 '+val('f-reason')+'，经公司研究决定，自 '+cnDate(val('f-last'))+' 起解除与该同志的劳动关系。\n\n';
  s+='姓名：'+val('f-name')+'\n部门：'+val('f-dept')+'\n职位：'+val('f-pos')+'\n工号：'+val('f-serial')+'\n入职日期：'+cnDate(val('f-join'))+'\n最后工作日：'+cnDate(val('f-last'))+'\n补偿方案：'+sev+'\n通知日期：'+cnDate(val('f-issue')||todayISO())+'\n';
  if(note) s+='\n补充说明：'+note+'\n';
  s+='\n特此通知。\n\n签发单位：HBMZZ 人事部\n通知日期：'+cnDate(val('f-issue')||todayISO());
  return s;
}
document.getElementById('btn-export').addEventListener('click',function(){
  var a=document.createElement('a');
  a.download='HBMZZ-裁员通知-'+(val('f-name')||'未命名')+'.png';
  a.href=cv.toDataURL('image/png'); a.click();
});
document.getElementById('btn-copy').addEventListener('click',function(){
  var t=noticeText();
  function done(){ var b=this; b.textContent='已复制'; setTimeout(function(){ b.textContent='复制通知文本'; },1400); }
  if(navigator.clipboard && navigator.clipboard.writeText){
    navigator.clipboard.writeText(t).then(done.bind(this),function(){ fallbackCopy(t,done); });
  } else fallbackCopy(t,done);
});
function fallbackCopy(t,cb){
  var ta=document.createElement('textarea'); ta.value=t; document.body.appendChild(ta);
  ta.select(); try{ document.execCommand('copy'); cb(); }catch(e){} document.body.removeChild(ta);
}
document.getElementById('btn-reset').addEventListener('click',function(){
  document.getElementById('f-name').value='斯博';
  document.getElementById('f-serial').value='100861001';
  document.getElementById('f-dept').value='技术研发部';
  document.getElementById('f-pos').value='首席工程师';
  document.getElementById('f-reason').value='公司业务调整';
  document.getElementById('f-join').value='';
  document.getElementById('f-last').value='';
  document.getElementById('f-issue').value=todayISO();
  document.getElementById('f-severance').value='n1';
  document.getElementById('f-severance-custom').value='按劳动合同法及双方协商约定执行';
  document.getElementById('f-note').value='';
  document.getElementById('f-theme').value='dark'; curTheme='dark';
  document.getElementById('f-scale').value='2';
  document.getElementById('customWrap').hidden=true;
  combos.dept && Object.keys(combos).forEach(function(k){});
  render();
});

/* 初始化 */
document.getElementById('f-issue').value=todayISO();
render();
})();
