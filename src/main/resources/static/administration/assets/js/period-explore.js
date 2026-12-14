(function(){
 'use strict';
 const copy=x=>JSON.parse(JSON.stringify(x)),fmt=x=>new Intl.NumberFormat('ko-KR').format(x??0);
 const node=(p,tag,text)=>{const n=document.createElement(tag);if(text!=null)n.textContent=text;p.append(n);return n;};
 window.PeriodExplore={open({domain,source,label,category=null,standard=null}){
  const sales=domain==='SALES',child=sales?'시리즈':'사례',initial={category,standard},base=copy(source),PAGE_SIZE=50;
  const d=document.createElement('dialog');d.className='period-explore';
  const head=node(d,'header'),title=node(head,'h2',child+' 상세 분석'),close=node(head,'button','×');close.setAttribute('aria-label','닫기');title.id='period-explore-title';d.setAttribute('aria-labelledby',title.id);
  const body=node(d,'div');body.className='period-explore-body';
  node(body,'p',(label||'현재 조회')+' · '+(base.query.fromDate||'시작 제한 없음')+' ~ '+(base.query.toDate||'종료 제한 없음'));
  node(body,'p','조회가 적용된 기간·필터와 선택한 행의 범위를 유지합니다.');
  const status=node(body,'p');status.setAttribute('role','status');const controls=node(body,'div');controls.className='period-explore-controls';
  const ml=node(controls,'label','그래프 지표 '),metric=node(ml,'select'),tl=node(controls,'label','형태 '),type=node(tl,'select');type.append(new Option('막대','bar'),new Option('꺾은선','line'));
  const sl=node(controls,'label','대상 찾기 '),search=node(sl,'input');search.type='search';search.maxLength=100;search.placeholder='이름으로 찾기';
  const download=node(controls,'button','전체 비교표 CSV');download.disabled=true;
  const pages=node(body,'div');pages.className='period-explore-controls';const prev=node(pages,'button','이전'),pageLabel=node(pages,'span'),next=node(pages,'button','다음');pageLabel.setAttribute('role','status');
  const chartScroll=node(body,'div');chartScroll.className='period-explore-chart-scroll';chartScroll.tabIndex=0;chartScroll.setAttribute('aria-label','그래프 가로 스크롤');
  const chartBox=node(chartScroll,'div');chartBox.className='period-explore-chart';const canvas=node(chartBox,'canvas');canvas.setAttribute('aria-label','현재 페이지의 대상별 비교 그래프');
  const chartNote=node(body,'p'),scroll=node(body,'div');scroll.className='period-explore-table';const table=node(scroll,'table');
  const foot=node(d,'footer'),back=node(foot,'button','대분류 비교로'),retry=node(foot,'button','다시 조회'),refresh=node(foot,'button','새로 조회'),finish=node(foot,'button','닫기');
  for(const b of d.querySelectorAll('button'))b.type='button';
  let result=null,selected=initial,page=0,chart=null,controller=null,seq=0,pending=initial;
  const exports=ExploreDownloads.attach(d,controls,domain,()=>({result,metric:Math.max(0,result?.metrics.findIndex(m=>m.key===metric.value)??0)}));exports.busy(true);
  function sorted(){const key=metric.value;return result.rows.slice().sort((a,b)=>(b.values[key]??0)-(a.values[key]??0)||a.label.localeCompare(b.label,'ko'));}
  function render(){
   if(!result)return;title.textContent=result.title;table.replaceChildren();
   const all=sorted(),needle=search.value.trim().toLocaleLowerCase('ko'),filtered=needle?all.filter(r=>r.label.toLocaleLowerCase('ko').includes(needle)):all;
   page=Math.max(0,Math.min(page,Math.ceil(filtered.length/PAGE_SIZE)-1));const shown=filtered.slice(page*PAGE_SIZE,(page+1)*PAGE_SIZE);
   const tr=node(node(table,'thead'),'tr');node(tr,'th',selected.category===null?'대분류':child);for(const m of result.metrics)node(tr,'th',m.label+' ('+m.unit+')');if(selected.category===null)node(tr,'th','하위 비교');
   const tb=node(table,'tbody');for(const row of shown){const tr=node(tb,'tr');node(tr,'th',row.label);for(const m of result.metrics)node(tr,'td',fmt(row.values[m.key]));if(selected.category===null){const b=node(node(tr,'td'),'button',child+'별 비교');b.type='button';b.onclick=()=>load({category:row.category,standard:row.standard});}}
   if(!shown.length)node(node(tb,'tr'),'td',needle?'검색어와 일치하는 대상이 없습니다.':'해당 범위의 자료가 없습니다.').colSpan=result.metrics.length+(selected.category===null?2:1);
   const total=node(node(table,'tfoot'),'tr');node(total,'th','원래 조회 전체 합계 · 검색과 무관');for(const m of result.metrics)node(total,'td',fmt(result.totals[m.key]));if(selected.category===null)node(total,'td','');
   prev.disabled=page===0;next.disabled=(page+1)*PAGE_SIZE>=filtered.length;pageLabel.textContent=(filtered.length?`${page+1} / ${Math.ceil(filtered.length/PAGE_SIZE)}페이지 · ${page*PAGE_SIZE+1}~${page*PAGE_SIZE+shown.length}`:'0개')+` · 검색 ${fmt(filtered.length)} / 전체 ${fmt(all.length)}개`;
   back.hidden=selected.category===null||initial.category!==null;download.disabled=!all.length;
   chart?.destroy();chart=null;const m=result.metrics.find(x=>x.key===metric.value);if(!m)return;
   chartNote.textContent='그래프와 표는 같은 페이지의 최대 50개를 표시합니다. 좌우 스크롤로 그래프를, 이전/다음으로 나머지 대상을 확인하세요. 다운로드는 검색·페이지와 무관한 전체 '+fmt(all.length)+'개입니다.'+(sales?' 현장건수는 같은 현장이 여러 분류에 포함되어 행의 합과 전체 합계가 다를 수 있습니다.':' 사례는 저장된 선택 사유 기준입니다.');
   chartBox.style.minWidth=Math.max(320,shown.length*110)+'px';chartScroll.scrollLeft=0;canvas.hidden=!shown.length;if(!shown.length)return;
   let min=0,max=0;for(const r of all){min=Math.min(min,r.values[m.key]??0);max=Math.max(max,r.values[m.key]??0);}if(min===max)max=min+1;
   chart=new Chart(canvas,{type:type.value,data:{labels:shown.map(r=>r.label),datasets:[{label:m.label,data:shown.map(r=>r.values[m.key]??0),backgroundColor:'#2563eb',borderColor:'#2563eb',borderWidth:2}]},options:{responsive:true,maintainAspectRatio:false,animation:false,interaction:{mode:'index',intersect:false},plugins:{legend:{display:false},tooltip:{callbacks:{label:c=>fmt(c.raw)+m.unit}}},scales:{x:{ticks:{autoSkip:false,maxRotation:35,callback:function(v){const s=String(this.getLabelForValue(v));return Array.from(s).length>18?Array.from(s).slice(0,17).join('')+'…':s;}}},y:{min,max,ticks:{precision:0}}}}});
  }
  async function load(target){
   pending=target;const id=++seq;controller?.abort();const active=new AbortController();controller=active;const timeout=setTimeout(()=>active.abort(),60000);status.textContent='선택한 범위를 집계하고 있습니다…';retry.hidden=true;table.inert=controls.inert=pages.inert=true;back.disabled=refresh.disabled=true;exports.busy(true);
   try{
    const token=document.querySelector('meta[name="_csrf"]')?.content,h=document.querySelector('meta[name="_csrf_header"]')?.content||'X-CSRF-TOKEN';
    const response=await AnalyticsHttp.request((sales?'/analytics':'/as-analytics')+'/api/explore',{method:'POST',headers:{'Content-Type':'application/json',...(token?{[h]:token}:{})},body:JSON.stringify(sales?{source:base,...target}:{source:base,category:target.category}),signal:active.signal});
    const value=await AnalyticsHttp.json(response);if(id!==seq||!d.open)return;result=value;selected=target;page=0;search.value='';const old=metric.value;metric.replaceChildren(...result.metrics.map(m=>new Option(m.label,m.key)));if(result.metrics.some(m=>m.key===old))metric.value=old;render();status.textContent='현재 조회 조건의 '+fmt(result.rows.length)+'개 항목을 집계했습니다.'+(result.exportGeneratedAt?' · '+result.exportGeneratedAt:'');
   }catch(e){if(id===seq&&d.open){status.textContent=e.name==='AbortError'?'조회가 지연되었습니다. 다시 조회해 주세요.':e.message;retry.hidden=false;}}
   finally{clearTimeout(timeout);if(id===seq){table.inert=controls.inert=pages.inert=false;back.disabled=refresh.disabled=false;exports.busy(!result);}}
  }
  metric.onchange=()=>{page=0;render();};type.onchange=render;let debounce;search.oninput=()=>{clearTimeout(debounce);debounce=setTimeout(()=>{page=0;render();},180);};prev.onclick=()=>{page--;render();};next.onclick=()=>{page++;render();};refresh.onclick=()=>load(selected);back.onclick=()=>load(initial);retry.onclick=()=>load(pending);
  download.onclick=()=>{if(!result)return;const safe=v=>'"'+String(typeof v==='string'?v.replace(/^([=+@-])/,'\t$1'):v??'').replaceAll('"','""')+'"';const data=[['대상',...result.metrics.map(m=>m.label+' ('+m.unit+')')],...sorted().map(r=>[r.label,...result.metrics.map(m=>r.values[m.key]??0)]),['조회 범위 전체 합계',...result.metrics.map(m=>result.totals[m.key]??0)]];const url=URL.createObjectURL(new Blob(['\ufeff'+data.map(r=>r.map(safe).join(',')).join('\r\n')],{type:'text/csv;charset=utf-8'}));const a=document.createElement('a');a.href=url;a.download=(sales?'sales-series':'as-cases')+'-comparison.csv';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);};
  close.onclick=finish.onclick=()=>d.close();d.addEventListener('close',()=>{seq++;clearTimeout(debounce);controller?.abort();chart?.destroy();d.remove();},{once:true});retry.hidden=true;back.hidden=true;prev.disabled=next.disabled=true;document.body.append(d);d.showModal();void load(initial);
 }};
})();
