(function () {
  'use strict';
  const clone=value=>JSON.parse(JSON.stringify(value));
  const format=value=>value==null?'—':new Intl.NumberFormat('ko-KR').format(value);
  const statuses={NO_DATA:'자료 없음',PARTIAL_DATA:'등록 자료 일부',NO_PERIOD:'비교 기간 없음',EXCLUDED:'범위 밖',FUTURE:'미도래',PARTIAL_PERIOD:'일부 기간'};
  const colors=['#2563eb','#078979','#d97706','#9333ea','#db2777','#0891b2','#4d7c0f','#b91c1c','#475569','#a16207','#6d28d9','#0e7490'];
  function node(parent,tag,text,cls){const n=document.createElement(tag);if(text!=null)n.textContent=text;if(cls)n.className=cls;parent.append(n);return n;}
  window.AnnualExplore={open({api,domain,request}){
    if(!request)return;
    const sales=domain==='SALES', childDimension=sales?'SERIES':'REASON', childLabel=sales?'시리즈':'사례';
    const dialog=document.createElement('dialog');dialog.className='annual-explore';
    const header=node(dialog,'header',null,'annual-explore-head');
    const title=node(header,'h2','대분류별 연간 비교'),close=node(header,'button','×');close.type='button';close.setAttribute('aria-label','상세 비교 닫기');
    title.id='annualExploreTitle';dialog.setAttribute('aria-labelledby',title.id);
    const body=node(dialog,'div',null,'annual-explore-body'), context=node(body,'p',null,'annual-muted');
    context.textContent=`${request.years.join('·')}년 · 현재 조회한 지표·기간·업체·필터를 적용합니다. 본 화면의 조회 상태는 유지됩니다.`;
    const crumbs=node(body,'nav',null,'annual-explore-crumbs');crumbs.setAttribute('aria-label','상세 분석 단계');
    const status=node(body,'p');status.setAttribute('role','status');status.setAttribute('aria-live','polite');
    const controls=node(body,'div',null,'annual-explore-controls');
    const typeLabel=node(controls,'label','그래프 형태 '),type=node(typeLabel,'select');type.append(new Option('막대','bar'),new Option('꺾은선','line'));
    const exportButton=node(controls,'button','비교표 CSV 다운로드');exportButton.type='button';exportButton.disabled=true;
    const choices=node(body,'div',null,'annual-explore-choices');choices.setAttribute('aria-label','그래프에 표시할 대상');
    const chartScroll=node(body,'div',null,'annual-chart-scroll'),chartBox=node(chartScroll,'div',null,'annual-explore-chart'),canvas=node(chartBox,'canvas');canvas.setAttribute('aria-label','대상별 연간 비교 그래프');
    const tableScroll=node(body,'div',null,'table-responsive annual-table-scroll'),table=node(tableScroll,'table',null,'table annual-table');
    const footer=node(dialog,'footer',null,'annual-explore-foot'),back=node(footer,'button','대분류 비교로'),retry=node(footer,'button','다시 조회'),finish=node(footer,'button','닫기');
    for(const button of [back,retry,finish])button.type='button';back.hidden=true;retry.hidden=true;
    let chart=null,controller=null,seq=0,result=null,category=null,hidden=new Set();
    function dispose(){seq++;controller?.abort();chart?.destroy();dialog.remove();}
    dialog.addEventListener('close',dispose,{once:true});close.onclick=finish.onclick=()=>dialog.close();
    dialog.addEventListener('cancel',()=>controller?.abort());
    function draw(){
      chart?.destroy();chart=null;if(!result)return;
      const rows=result.rows.filter(row=>!hidden.has(row.group.key));
      chartBox.style.minWidth=Math.max(280,result.request.years.length*Math.max(72,rows.length*16))+'px';
      if(!rows.length){canvas.hidden=true;return;}canvas.hidden=false;
      const datasets=rows.map(row=>{const i=result.rows.indexOf(row);return {label:row.group.label,data:row.values.map(v=>v.value),borderColor:colors[i%colors.length],backgroundColor:colors[i%colors.length],borderDash:i>=colors.length?[5,3]:[],borderWidth:2,pointStyle:['circle','rect','triangle','rectRot'][Math.floor(i/colors.length)%4],tension:0,spanGaps:false};});
      chart=new Chart(canvas,{type:type.value,data:{labels:result.request.years.map(y=>y+'년'),datasets},options:{responsive:true,maintainAspectRatio:false,animation:window.matchMedia('(prefers-reduced-motion:reduce)').matches?false:undefined,interaction:{mode:'index',intersect:false},plugins:{legend:{display:false},tooltip:{callbacks:{label:item=>item.dataset.label+': '+format(item.raw)+result.metric.unit}}},scales:{y:{title:{display:true,text:result.metric.label+' ('+result.metric.unit+')'},ticks:{precision:0,callback:format}}}}});
    }
    function render(){
      table.replaceChildren();choices.replaceChildren();crumbs.replaceChildren();
      const root=node(crumbs,'button','대분류별 비교');root.type='button';root.disabled=!category;root.onclick=()=>load(null);
      if(category)node(crumbs,'span','› '+category.label+' › '+childLabel+'별 비교');
      const head=node(table,'thead'),headRow=node(head,'tr');node(headRow,'th',category?childLabel:'대분류');
      for(const year of result.request.years)node(headRow,'th',year+'년 · '+result.metric.unit);
      if(!category)node(headRow,'th',childLabel+' 비교');
      const tbody=node(table,'tbody');
      result.rows.forEach((row,index)=>{
        const label=node(choices,'label'),input=node(label,'input');input.type='checkbox';input.checked=!hidden.has(row.group.key);
        label.style.setProperty('--annual-item-color',colors[index%colors.length]);
        label.append(document.createTextNode(row.group.label));input.onchange=()=>{input.checked?hidden.delete(row.group.key):hidden.add(row.group.key);draw();};
        const tr=node(tbody,'tr');node(tr,'th',row.group.label);
        for(const v of row.values){const td=node(tr,'td',v.value==null?(statuses[v.state]||'—'):format(v.value));if(v.state!=='OK'&&v.value!=null)node(td,'small',statuses[v.state]||v.state);}
        if(!category){const td=node(tr,'td'),button=node(td,'button',childLabel+'별 비교 →');button.type='button';button.onclick=()=>load(row.group);}
      });
      if(!result.rows.length){const td=node(node(tbody,'tr'),'td','현재 조건의 등록 자료가 없습니다.');td.colSpan=result.request.years.length+(category?1:2);}
      const tr=node(node(table,'tfoot'),'tr');node(tr,'th','조회 범위 전체 합계');
      for(const v of result.totals)node(tr,'td',v.value==null?(statuses[v.state]||'—'):format(v.value));
      if(!category)node(tr,'td','');
      const warn=node(body,'p',null,'annual-muted annual-explore-warning');
      body.querySelectorAll('.annual-explore-warning').forEach(n=>{if(n!==warn)n.remove();});
      warn.textContent=sales?'현장건수·Task 수는 대상 간 중복이 있어 행의 합계와 전체 합계가 다를 수 있습니다. 금액은 기존 부가세·반품·회수 집계 기준을 적용합니다.':'사례는 AS 신청 제목에 저장된 대분류·선택 사유 기준입니다. 자유기재 상세 사유는 임의로 분류하지 않으며, 기존 분류가 없는 신청은 미분류에 포함합니다.';
      title.textContent=category?category.label+' · '+childLabel+'별 연간 비교':'대분류별 연간 비교';
      back.hidden=!category;exportButton.disabled=!result.rows.length;draw();
    }
    async function load(nextCategory){
      const id=++seq;controller?.abort();const activeController=new AbortController();controller=activeController;
      status.textContent='같은 조회 조건으로 상세 비교를 집계하고 있습니다…';status.classList.remove('annual-error');retry.hidden=true;body.setAttribute('aria-busy','true');
      table.inert=choices.inert=true;exportButton.disabled=true;back.disabled=true;
      const bodyRequest={...clone(request),dimension:nextCategory?childDimension:'CATEGORY',view:'ANNUAL',page:0};
      if(nextCategory)bodyRequest.scopes={...bodyRequest.scopes,CATEGORY:nextCategory.key};
      const timeout=setTimeout(()=>activeController.abort(),60000);
      try{
        const token=document.querySelector('meta[name="_csrf"]')?.content,header=document.querySelector('meta[name="_csrf_header"]')?.content||'X-CSRF-TOKEN';
        const response=await AnalyticsHttp.request(api+'/api/explore',{method:'POST',headers:{'Content-Type':'application/json',...(token?{[header]:token}:{})},body:JSON.stringify(bodyRequest),signal:activeController.signal});
        const value=await AnalyticsHttp.json(response);if(id!==seq||!dialog.open)return;
        category=nextCategory;result=value;hidden=new Set();render();
        status.textContent=result.metric.label+' · '+result.totalRows+'개 '+(category?childLabel:'대분류')+' · '+result.generatedAt;
      }catch(error){if(id!==seq||!dialog.open)return;status.textContent=error.name==='AbortError'?'조회가 지연되었습니다. 다시 조회해 주세요.':error.message;status.classList.add('annual-error');retry.hidden=false;retry.onclick=()=>load(nextCategory);}
      finally{clearTimeout(timeout);if(id===seq){body.removeAttribute('aria-busy');table.inert=choices.inert=false;back.disabled=false;exportButton.disabled=!result?.rows.length;}}
    }
    exportButton.onclick=()=>{
      if(!result)return;const safe=value=>'"'+(typeof value==='string'?value.replace(/^([=+@-])/,'\t$1'):String(value??'')).replaceAll('"','""')+'"';
      const rows=[['대상',...result.request.years.map(y=>y+'년 '+result.metric.unit)],...result.rows.map(r=>[r.group.label,...r.values.map(v=>v.value??statuses[v.state]??'—')])];
      const blob=new Blob(['\ufeff'+rows.map(row=>row.map(safe).join(',')).join('\r\n')],{type:'text/csv;charset=utf-8'}),url=URL.createObjectURL(blob),a=document.createElement('a');
      a.href=url;a.download='annual-'+domain.toLowerCase()+'-'+(category?'details':'categories')+'.csv';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);
    };
    back.onclick=()=>load(null);type.onchange=draw;document.body.append(dialog);dialog.showModal();void load(null);
  }};
})();
