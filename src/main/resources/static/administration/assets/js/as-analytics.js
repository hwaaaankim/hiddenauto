"use strict";
(function(){
 const el=id=>document.getElementById(id),fmt=v=>new Intl.NumberFormat("ko-KR").format(v??0),copy=v=>JSON.parse(JSON.stringify(v));
 const labels={HANDLER:"AS 담당자",COMPANY:"업체",CATEGORY:"대분류",REASON:"선택 사유",STATUS:"처리 상태",CHARGE:"비용 구분",PAYMENT:"수납 상태"};
 let definitions=[],catalog={},dimensions=[],metrics=["AS_COUNT","COMPLETED_COUNT","PENDING_COUNT","COST","UNCOLLECTED_COST"],chartMetrics=["AS_COUNT"];
 let detailPhase="hidden",pendingDetail=null,detailOpenSequence=0;
 let applied=null,result=null,page=0,sequence=0,controller=null,chart=null,busy=false,exportBusy=false,detailSeq=0,detailController=null,detailScope=null,detailPage=0,modal=null,view="GRAPH";
 const signature=r=>JSON.stringify({...r,page:0});
 const storageKey="hiddenauto.asAnalytics.applied.v1";
 function remember(){
  if(!applied)return;
  try{sessionStorage.setItem(storageKey,JSON.stringify({version:1,query:copy(applied),view}));}catch(_){/* Storage restrictions must not interrupt a successful query. */}
 }
 function selectedValue(id,value,keepMissing=false){
  const node=el(id),text=String(value??"");
  if(keepMissing&&!Array.from(node.options).some(o=>o.value===text))node.append(new Option("이전 선택 ("+text+")",text));
  if(Array.from(node.options).some(o=>o.value===text))node.value=text;
 }
 function restore(){
  let saved;
  try{saved=JSON.parse(sessionStorage.getItem(storageKey)||"null");}catch(_){return null;}
  if(saved?.version!==1||!saved.query||typeof saved.query!=="object")return null;
  const r=saved.query;
  const validDate=v=>v===null||typeof v==="string"&&/^\d{4}-\d{2}-\d{2}$/.test(v)&&Number(v.slice(0,4))>=1000&&Number(v.slice(0,4))<=9998;
  if(!validDate(r.fromDate)||!validDate(r.toDate)||r.fromDate&&r.toDate&&r.fromDate>r.toDate)return null;
  const statuses=Array.isArray(r.statuses)?r.statuses.filter(v=>["REQUESTED","IN_PROGRESS","COMPLETED","CANCELED","UNKNOWN"].includes(v)):[];
  const codes=definitions.map(d=>d.code),restoredMetrics=Array.isArray(r.metrics)?[...new Set(r.metrics.filter(v=>codes.includes(v)))]:[];
  if(!statuses.length||!restoredMetrics.length)return null;
  el("asFrom").value=r.fromDate||"";el("asTo").value=r.toDate||"";
  if(!el("asFrom").checkValidity()||!el("asTo").checkValidity()){quick("MONTH");return null;}
  el("asCompany").value=typeof r.companyKeyword==="string"?r.companyKeyword.slice(0,100):"";
  for(const [id,key]of[["asPrimary","primaryY"],["asTime","timeGrouping"],["asCharge","charge"],["asPayment","payment"],["asChartType","chartType"],["asSortDir","sortDir"],["asPageSize","size"]])selectedValue(id,r[key]);
  if(typeof r.handler==="string"&&/^(ALL|UNASSIGNED|[1-9][0-9]{0,18})$/.test(r.handler))selectedValue("asHandler",r.handler,true);
  if(typeof r.category==="string"&&r.category.length<=255)selectedValue("asCategory",r.category,true);
  reasons();if(typeof r.reason==="string"&&r.reason.length<=300)selectedValue("asReason",r.reason,true);
  for(const node of document.querySelectorAll("[data-as-status]"))node.checked=statuses.includes(node.dataset.asStatus);
  metrics=restoredMetrics;chartMetrics=Array.isArray(r.chartMetrics)?[...new Set(r.chartMetrics.filter(v=>metrics.includes(v)))].slice(0,window.AnalyticsGuide.limit()):[];
  if(!chartMetrics.length)chartMetrics=[metrics[0]];
  dimensions=Array.isArray(r.dimensions)?[...new Set(r.dimensions.filter(v=>Object.hasOwn(labels,v)&&v!==el("asPrimary").value))].slice(0,2):[];
  dimensionUI();selectedValue("asChartLimit",r.chartLimit);if(el("asTime").value==="NONE"&&el("asChartLimit").value==="0")el("asChartLimit").value="10";
  metricsUI();sortUI();selectedValue("asSortKey",r.sortKey);selectView(saved.view==="TABLE"?"TABLE":"GRAPH");
  return {page:Number.isInteger(r.page)&&r.page>=0?r.page:0};
 }
 function queryMessage(text,error=false){
  el("asMessage").textContent=text;el("asMessage").classList.toggle("as-error",error);
  el("asFilterError").textContent=error?text:"";el("asFilterError").hidden=!error;
 }
 function request(){return {fromDate:el("asFrom").value||null,toDate:el("asTo").value||null,primaryY:el("asPrimary").value,dimensions:[...dimensions],timeGrouping:el("asTime").value,
  handler:el("asHandler").value,companyKeyword:el("asCompany").value.trim(),category:el("asCategory").value,reason:el("asReason").value,charge:el("asCharge").value,payment:el("asPayment").value,
  statuses:Array.from(document.querySelectorAll("[data-as-status]:checked"),n=>n.dataset.asStatus),metrics:[...metrics],chartMetrics:[...chartMetrics],chartType:el("asChartType").value,chartLimit:Number(el("asChartLimit").value),sortKey:el("asSortKey").value||"asCount",sortDir:el("asSortDir").value,page,size:Number(el("asPageSize").value)};}
 function dirty(){
  const changed=!!applied&&signature(request())!==signature(applied),disabled=busy||exportBusy||!definitions.length;
  for(const id of ["asQuery","asQueryTop"]){el(id).disabled=disabled;el(id).textContent=busy?"조회 중…":"조회";el(id).setAttribute("aria-busy",String(busy));}
  const text=busy?"조회 중입니다. 변경한 조건은 다음 조회에 적용됩니다.":changed?"변경한 조건이 아직 반영되지 않았습니다. 조회를 눌러 주세요.":applied?"현재 조회 조건이 적용되어 있습니다.":"조건을 정한 후 조회해 주세요.";
  el("asDirty").textContent=text;el("asQueryState").textContent=text;
  el("asTools").classList.toggle("is-dirty",changed);el("asQueryState").classList.toggle("is-dirty",changed);
  for(const id of ["asExcel","asReport","asCsv","asPng"])el(id).disabled=busy||exportBusy||changed||!result?.bundle.totalRows;
 }
 function setBusy(value,text){busy=value;el("asLoading").hidden=!value;el("asLoadingText").textContent=text||"AS를 집계하고 있습니다…";el("asQuery").disabled=value||!definitions.length;el("asTable").setAttribute("aria-busy",String(value));el("asGraphPanel").setAttribute("aria-busy",String(value));el("asPrev").disabled=value||page===0;el("asNext").disabled=value||!result||(page+1)*(applied?.size||50)>=result.bundle.totalRows;dirty();}
 function tools(open){const panel=el("asTools");panel.hidden=!open;panel.classList.toggle("is-open",open);panel.toggleAttribute("inert",!open);for(const id of ["asToolsToggle","asOpenFilters"])el(id).setAttribute("aria-expanded",String(open));if(open)el("asFrom").focus({preventScroll:true});else el("asToolsToggle").focus({preventScroll:true});}
 function dateText(d){return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,"0")}-${String(d.getDate()).padStart(2,"0")}`;}
 function quick(kind){const to=new Date(),from=new Date(to);if(kind==="ALL"){el("asFrom").value="";el("asTo").value="";dirty();return;}if(kind==="MONTH")from.setDate(1);if(kind==="7D")from.setDate(from.getDate()-6);if(kind==="LAST_MONTH"){from.setDate(1);from.setMonth(from.getMonth()-1);to.setDate(0);}if(kind==="YEAR"){from.setDate(1);from.setMonth(0);}el("asFrom").value=dateText(from);el("asTo").value=dateText(to);dirty();}
 const canonical=s=>s.trim().replaceAll("스크레치","스크래치").replace(/\s+/g," ").replaceAll("개폐불량","개폐 불량").replaceAll("댐퍼불량","댐퍼 불량");
 function reasons(){const selected=el("asReason").value,category=el("asCategory").value;const reasons=[...new Set((category==="ALL"?Object.values(catalog).flat():catalog[category]||[]).map(canonical))].sort((a,b)=>a.localeCompare(b,"ko"));el("asReason").replaceChildren(new Option("전체","ALL"));for(const reason of reasons)el("asReason").append(new Option(reason,reason));el("asReason").value=reasons.includes(selected)?selected:"ALL";}
 function dimensionUI(){const primary=el("asPrimary").value,trend=el("asTime").value!=="NONE";dimensions=dimensions.filter(d=>d!==primary);if(trend)dimensions=[];el("asPrimary").disabled=trend;const select=el("asDimensionSelect");select.replaceChildren();for(const [code,label]of Object.entries(labels))if(code!==primary&&!dimensions.includes(code))select.append(new Option(label,code));select.disabled=trend||dimensions.length>=2;el("asAddDimension").disabled=select.disabled;const box=el("asDimensions");box.replaceChildren();for(const dim of dimensions){const button=document.createElement("button");button.type="button";button.textContent=labels[dim]+" ×";button.setAttribute("aria-label",labels[dim]+" 항목 삭제");button.onclick=()=>{dimensions=dimensions.filter(d=>d!==dim);dimensionUI();sortUI();dirty();};box.append(button);}el("asChartLimit").querySelector('[value="0"]').disabled=!trend;if(!trend&&el("asChartLimit").value==="0")el("asChartLimit").value="10";}
 function columns(){const trend=el("asTime").value!=="NONE";return [...(trend?[{key:"period",label:"신청 기간"}]:[el("asPrimary").value,...dimensions].map((dim,i)=>({key:"dim"+i,label:labels[dim]}))),...metrics.map(code=>definitions.find(d=>d.code===code)).filter(Boolean)];}
 function sortUI(){const select=el("asSortKey"),previous=select.value;select.replaceChildren();const cols=columns();for(const c of cols)select.append(new Option(c.label,c.key));select.value=cols.some(c=>c.key===previous)?previous:(el("asTime").value!=="NONE"?"period":definitions.find(d=>d.code===metrics[0])?.key||"asCount");}
 function metricChoice(d,code,graph){
  const choice=document.createElement("div"),label=document.createElement("label"),input=document.createElement("input");choice.className="analytics-choice";input.type="checkbox";
  if(graph){input.dataset.asChartMetric=code;input.checked=chartMetrics.includes(code);}else{input.dataset.asMetric=code;input.checked=metrics.includes(code);}
  label.append(input,document.createTextNode(d.label+(graph?" ("+d.unit+")":"")));choice.append(label,window.AnalyticsGuide.metricButton(d,"as"));return {choice,input};
 }
 function metricsUI(){const box=el("asMetrics");box.replaceChildren();for(const d of definitions){const {choice,input}=metricChoice(d,d.code,false);box.append(choice);input.onchange=()=>{
  if(!input.checked&&metrics.length===1){input.checked=true;el("asMetricsStatus").textContent="표 지표는 하나 이상 남겨 주세요. 다른 지표를 먼저 추가한 후 해제할 수 있습니다.";el("asMetricsStatus").classList.add("is-notice");return;}
  if(input.checked)metrics.push(d.code);else metrics=metrics.filter(c=>c!==d.code);chartMetrics=chartMetrics.filter(c=>metrics.includes(c));if(!chartMetrics.length)chartMetrics=[metrics[0]];
  choice.classList.toggle("is-selected",input.checked);chartMetricsUI();sortUI();dirty();
 };choice.classList.toggle("is-selected",input.checked);}chartMetricsUI();}
 function chartMetricsUI(){const box=el("asChartMetrics");box.replaceChildren();for(const code of metrics){const d=definitions.find(v=>v.code===code);if(!d)continue;const {choice,input}=metricChoice(d,code,true);box.append(choice);input.onchange=()=>{
  if(!input.checked&&chartMetrics.length===1){input.checked=true;syncChartMetricLimit("그래프 지표는 하나 이상 남겨 주세요. 다른 지표를 먼저 선택한 후 해제할 수 있습니다.");return;}
  if(input.checked&&chartMetrics.length>=window.AnalyticsGuide.limit()){input.checked=false;syncChartMetricLimit("최대 "+window.AnalyticsGuide.limit()+"개까지 선택할 수 있습니다. 선택한 지표를 해제하면 다른 지표를 추가할 수 있습니다.");return;}
  chartMetrics=input.checked?[...chartMetrics,code]:chartMetrics.filter(c=>c!==code);syncChartMetricLimit();dirty();
 };}syncChartMetricLimit();}
 function syncChartMetricLimit(notice){const maximum=window.AnalyticsGuide.limit(),full=chartMetrics.length>=maximum;
  for(const input of document.querySelectorAll("[data-as-chart-metric]")){input.disabled=full&&!input.checked;input.closest(".analytics-choice")?.classList.toggle("is-selected",input.checked);input.closest(".analytics-choice")?.classList.toggle("is-disabled",input.disabled);}
  const status=el("asChartMetricsStatus");status.textContent=notice||("현재 "+chartMetrics.length+" / "+maximum+"개 선택 · "+(full?"선택하지 않은 지표는 잠겨 있습니다. 선택한 지표를 해제하면 다시 추가할 수 있습니다.":"정렬 기준: "+(el("asTime").value!=="NONE"?"날짜순":(definitions.find(d=>d.code===chartMetrics[0])?.label||"첫 선택 지표"))+". 표의 선택 항목 중 비교할 지표를 고르세요."));status.classList.toggle("is-at-limit",full);status.classList.toggle("is-notice",!!notice);
  el("asMetricsStatus").textContent="표에 "+metrics.length+"개 지표 선택 · 그래프는 이 중 최대 "+maximum+"개를 비교합니다.";el("asMetricsStatus").classList.remove("is-notice");
 }
 async function post(path,body,signal){const format=path.startsWith("export/")?path.substring(7):"json";return window.AnalyticsHttp.request("/as-analytics/api/"+path,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(body),signal},format);}

 async function query(nextPage=0,preparedQuery=null){
  if(exportBusy)return;
  const body=copy(preparedQuery||request());body.page=nextPage;
  if(!preparedQuery&&(!el("asFrom").checkValidity()||!el("asTo").checkValidity())){queryMessage("신청일을 올바른 날짜로 입력해 주세요.",true);return;}
  if(!body.statuses.length){queryMessage("처리 상태를 하나 이상 선택해 주세요.",true);return;}
  if(body.fromDate&&body.toDate&&body.fromDate>body.toDate){queryMessage("신청 시작일은 종료일보다 늦을 수 없습니다.",true);return;}
  
  pendingDetail=null;detailOpenSequence++;
  const seq=++sequence;controller?.abort();controller=new AbortController();const signal=controller.signal;modal?.hide();detailController?.abort();detailSeq++;
  setBusy(true,"AS 집계와 그래프를 준비하고 있습니다…");queryMessage("");
  try{const response=await post("query",body,signal);const data=await window.AnalyticsHttp.json(response);if(seq!==sequence||signal.aborted)return;el("asLoadingText").textContent="집계 결과와 그래프를 표시하고 있습니다…";await new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)));if(seq!==sequence||signal.aborted)return;
   if(body.page>0&&body.page*body.size>=data.bundle.totalRows){return await query(Math.max(0,Math.ceil(data.bundle.totalRows/body.size)-1),body);}
   applied=copy(body);result=data;page=body.page;render(data);remember();queryMessage(fmt(data.bundle.totalRows)+"행을 조회했습니다.");
  }catch(e){if(seq===sequence){queryMessage(e.name==="AbortError"?"조회 대기를 중단했습니다. 이전 결과는 유지되며 조회를 눌러 다시 시도할 수 있습니다.":e.message,true);}}
  finally{if(seq===sequence){controller=null;setBusy(false);}}
 }
 function addText(parent,tag,text,className){const node=document.createElement(tag);node.textContent=text;if(className)node.className=className;parent.append(node);return node;}
 function render(data){
  let explore=el("asPeriodExplore");if(!explore){explore=document.createElement("button");explore.id="asPeriodExplore";explore.type="button";explore.className="btn btn-light border mb-2";explore.textContent="대분류·사례 상세 비교";el("asContext").after(explore);}
  const snapshot=copy(applied);explore.onclick=()=>PeriodExplore.open({domain:"AS",source:{query:snapshot,groupValues:[]},label:"현재 조회 전체"});
  const b=data.bundle,t=b.totals.metrics;el("asContext").textContent=b.meta.periodText+" · "+b.meta.viewText+" · "+b.meta.yAxisText+" · "+b.meta.generatedAtText;
  el("asKpis").replaceChildren();for(const [label,value,unit,detail]of[["AS 신청",t.asCount,"건",`유상 ${fmt(t.paidCount)}건 · 무상·미정 ${fmt(t.zeroCount)}건`],["미완료",t.pendingCount,"건",`완료 ${fmt(t.completedCount)}건 · 취소 ${fmt(t.canceledCount)}건`],["AS 비용 합계",t.cost,"원","선택한 신청 기간의 현재 저장 비용"],["유상 미수납",t.uncollectedCost,"원",`수납완료 비용 ${fmt(t.collectedCost)}원`]]){const card=addText(el("asKpis"),"div","","as-kpi");addText(card,"span",label);addText(card,"strong",fmt(value)+unit);addText(card,"small",detail);}
  el("asWarnings").replaceChildren();for(const text of b.warnings||[]){const notice=addText(el("asWarnings"),"p",text);notice.classList.toggle("analytics-notice-info",text.startsWith("AS 담당자는"));notice.append(window.AnalyticsGuide.button(text.includes("담당자")?"as-handlers":text.includes("0원")||text.includes("수납")||text.includes("비용")?"as-payment":"as-reason","이 안내의 집계 기준 설명"));}
  el("asInsightLead").textContent=data.insights?.[0]||"";
  el("asInsights").replaceChildren();for(const text of data.insights||[])addText(el("asInsights"),"p",text);
  el("asThead").replaceChildren();const h=document.createElement("tr");for(const col of b.columns){const th=addText(h,"th",col.label+(col.unit?" ("+col.unit+")":""));th.title=col.help||"";th.scope="col";if(col.unit||col.key==="rank")th.className="as-number";if(col.unit)th.append(window.AnalyticsGuide.metricButton(col,"as"));if(col.key!=="rank"){th.tabIndex=0;th.setAttribute("role","columnheader");th.setAttribute("aria-sort",applied.sortKey===col.key?(applied.sortDir==="asc"?"ascending":"descending"):"none");const sort=()=>{
    const body=copy(applied);body.sortKey=col.key;body.sortDir=applied.sortKey===col.key&&applied.sortDir==="desc"?"asc":"desc";
    if(el("asSortKey").value===applied.sortKey&&el("asSortDir").value===applied.sortDir&&Array.from(el("asSortKey").options).some(o=>o.value===col.key)){el("asSortKey").value=body.sortKey;el("asSortDir").value=body.sortDir;}
    query(0,body);
   };th.onclick=sort;th.onkeydown=e=>{if(e.key==="Enter"||e.key===" "){e.preventDefault();sort();}};}}addText(h,"th","상세");el("asThead").append(h);
  el("asTbody").replaceChildren();for(const row of b.rows){const tr=document.createElement("tr");for(const col of b.columns){const td=addText(tr,"td",col.unit||col.key==="rank"?fmt(row[col.key]):row[col.key]??"");if(col.unit||col.key==="rank")td.className="as-number";if(Number(row[col.key])<0)td.classList.add("as-negative");if(["completedCount","pendingCount"].includes(col.key)){const button=document.createElement("button");button.type="button";button.className="analytics-value-button";button.textContent=td.textContent;button.title=col.label+"에 포함된 AS 상세보기";button.onclick=()=>detailsOpen(row,col.key==="completedCount"?"COMPLETED":"PENDING");td.replaceChildren(button);}}const td=addText(tr,"td","","analytics-action-cell");const button=addText(td,"button","상세보기","btn btn-sm btn-light border");button.onclick=()=>detailsOpen(row);const drill=addText(td,"button","대분류·사례 비교","btn btn-sm btn-light border period-explore-open");drill.type="button";const source={query:copy(applied),groupValues:copy(row.groupValues||[]),period:row.period||null};const dims=[applied.primaryY,...(applied.dimensions||[])],ci=dims.indexOf("CATEGORY"),category=!row.period&&ci>=0?row.groupValues?.[ci]:null;if(category!=null)drill.textContent="사례별 비교";drill.onclick=()=>PeriodExplore.open({domain:"AS",source,label:row.label||row.period||"선택 행",category:category??null});el("asTbody").append(tr);}
  if(!b.rows.length){const tr=document.createElement("tr"),td=addText(tr,"td","현재 조건에 해당하는 AS가 없습니다.");td.colSpan=b.columns.length+1;el("asTbody").append(tr);}
  const footer=document.createElement("tr");b.columns.forEach((col,i)=>{const th=addText(footer,"th",col.unit?fmt(t[col.key]):i===0?"전체 합계":"");if(col.unit)th.className="as-number";});addText(footer,"th","전체 범위");el("asTfoot").replaceChildren(footer);
  el("asRowCount").textContent=fmt(b.totalRows)+"행";el("asPageText").textContent=b.totalRows?`${fmt(page+1)} / ${fmt(Math.ceil(b.totalRows/applied.size))}페이지 · 합계는 전체 범위`:"0행";
  draw();dirty();window.AnalyticsGuide.enhance();
 }
 function draw(){chart?.destroy();chart=null;if(view==="GRAPH"&&result?.bundle.chart)chart=window.AnalyticsCharts.render(el("asChart"),result.bundle.chart,el("asChartInner"));el("asGraphNote").textContent=result?.bundle.chart?(result.bundle.chart.note+" · 단위별 독립 축: "+result.bundle.chart.unit):"현재 조건의 그래프 데이터가 없습니다.";}
 function selectView(selected){view=selected;for(const [type,id]of[["GRAPH","asGraph"],["TABLE","asTable"]]){const tab=el(id+"Tab");tab.setAttribute("aria-selected",String(type===view));tab.tabIndex=type===view?0:-1;tab.classList.toggle("is-active",type===view);el(id+"Panel").hidden=type!==view;}if(view==="GRAPH")requestAnimationFrame(draw);remember();}
 function save(blob,name){const url=URL.createObjectURL(blob),link=document.createElement("a");link.href=url;link.download=name;link.click();setTimeout(()=>URL.revokeObjectURL(url),2000);}
 async function download(type){if(busy||exportBusy)return;if(!applied||!result?.bundle.totalRows||signature(request())!==signature(applied)){el("asExportMessage").textContent="조건을 조회한 뒤 다운로드해 주세요.";return;}exportBusy=true;dirty();el("asExportMessage").replaceChildren();addText(el("asExportMessage"),"span","파일을 생성하고 있습니다…");el("asExportMessage").classList.add("analytics-chart-loading");
  try{if(type==="png"){selectView("GRAPH");await new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)));if(!chart)throw new Error("저장할 그래프가 없습니다.");await new Promise((resolve,reject)=>el("asChart").toBlob(blob=>{if(!blob){reject(new Error("이미지를 만들지 못했습니다."));return;}save(blob,"as-analytics.png");resolve();}));}
   else{const response=await post("export/"+type,{...copy(applied),page:0,size:2147483647});const blob=type==="report"?new Blob([await window.AnalyticsHttp.report(response,"as")],{type:"text/html;charset=UTF-8"}):await response.blob();save(blob,"as-analytics."+({excel:"xlsx",report:"html",csv:"csv"}[type]));}el("asExportMessage").textContent=type==="report"?"보고서를 내려받았습니다. 파일을 열고 ‘인쇄·PDF로 저장’을 이용하실 수 있습니다.":"파일 다운로드를 요청했습니다. 다운로드를 요청한 조회 조건의 전체 결과를 포함합니다.";
  }catch(e){el("asExportMessage").textContent=e.message;}finally{exportBusy=false;el("asExportMessage").classList.remove("analytics-chart-loading");dirty();}}
 function detailsOpen(row,kind="ALL",preparedQuery=null){const snapshot=copy(preparedQuery||applied),openId=++detailOpenSequence;if(detailPhase==="closing"){pendingDetail={row:copy(row),kind,query:snapshot,id:openId};return;}pendingDetail=null;el("asDetailKind").value=kind;detailScope={query:snapshot,groupValues:row.groupValues||[],period:row.period||null};detailPage=0;modal.show();details(0);}
 async function details(nextPage){if(!detailScope)return;const seq=++detailSeq;detailController?.abort();detailController=new AbortController();const signal=detailController.signal;el("asDetailsBody").replaceChildren();el("asDetailsSummary").textContent="";el("asDetailPage").textContent="조회 중…";el("asDetailsMessage").textContent="AS 상세 내역을 조회하고 있습니다…";el("asDetailPrev").disabled=true;el("asDetailNext").disabled=true;
  try{const response=await post("details",{...detailScope,kind:el("asDetailKind").value,page:nextPage,size:50},signal);const d=await window.AnalyticsHttp.json(response);if(seq!==detailSeq||signal.aborted)return;detailPage=d.page;for(const row of d.rows){const tr=document.createElement("tr");for(const key of ["id","date","company","category","reason","product","handler","status","charge","price","payment"]){const td=addText(tr,"td",key==="price"?(row.price==null?"미등록":fmt(row.price)):row[key]);if(key==="price")td.className="as-number";if(key==="reason")addText(td,"small",row.subject);}el("asDetailsBody").append(tr);}el("asDetailsSummary").textContent=`${fmt(d.totalRows)}건 · 완료 ${fmt(d.totals.completedCount)}건 · 미완료 ${fmt(d.totals.pendingCount)}건 · AS 비용 ${fmt(d.totals.cost)}원 · 유상 미수납 ${fmt(d.totals.uncollectedCost)}원`;el("asDetailsMessage").textContent=d.totalRows?"집계에 포함된 실제 AS입니다. 선택 사유·원문 제목·현재 AS 담당자를 함께 표시합니다. 신청일 범위의 현재 상태이며 완료일 실적은 아닙니다.":"해당 구간에 신청된 AS가 없습니다.";el("asDetailPage").textContent=d.totalRows?`${fmt(d.page+1)} / ${fmt(Math.ceil(d.totalRows/d.size))}페이지`:"0건";el("asDetailPrev").disabled=!d.page;el("asDetailNext").disabled=(d.page+1)*d.size>=d.totalRows;
  }catch(e){if(seq===detailSeq){el("asDetailPage").textContent="";el("asDetailsMessage").textContent=e.name==="AbortError"?"조회가 중단되었습니다.":e.message;}}}
 async function initialize(){try{const response=await window.AnalyticsHttp.request("/as-analytics/api/options");if(!response.ok||response.redirected)throw new Error("분석 항목을 불러오지 못했습니다. 로그인·권한을 확인하고 새로고침해 주세요.");const options=await window.AnalyticsHttp.json(response);definitions=options.metrics;catalog=options.catalog;for(const h of options.handlers||[])el("asHandler").append(new Option(h.label,h.value));if(Number.isInteger(options.maxChartMetrics)&&options.maxChartMetrics>0)document.body.dataset.chartLimit=String(options.maxChartMetrics);window.AnalyticsGuide.registerMetrics("as",definitions);el("asCategory").replaceChildren(new Option("전체","ALL"),...Object.keys(catalog).map(c=>new Option(c,c)),new Option("미분류","미분류"));reasons();dimensionUI();metricsUI();sortUI();const help=el("asMetricHelp");for(const d of definitions)addText(help,"p",d.label+": "+d.help,"as-basis");const saved=restore();dirty();await query(saved?.page||0);}catch(e){el("asMessage").textContent=e.message;}}
 document.addEventListener("DOMContentLoaded",()=>{
  modal=new bootstrap.Modal(el("asDetailsModal"));el("asDetailsModal").addEventListener("show.bs.modal",()=>{detailPhase="opening";});el("asDetailsModal").addEventListener("shown.bs.modal",()=>{detailPhase="shown";});el("asDetailsModal").addEventListener("hide.bs.modal",()=>{detailPhase="closing";});el("asDetailsModal").addEventListener("hidden.bs.modal",()=>{detailController?.abort();detailSeq++;detailScope=null;detailPhase="hidden";const pending=pendingDetail;pendingDetail=null;if(pending)requestAnimationFrame(()=>{if(pending.id===detailOpenSequence)detailsOpen(pending.row,pending.kind,pending.query);});});
  el("asOpenFilters").onclick=()=>tools(true);el("asToolsToggle").onclick=()=>tools(el("asTools").hidden);el("asToolsClose").onclick=()=>tools(false);document.addEventListener("keydown",e=>{if(e.key==="Escape"&&!window.AnalyticsGuide.isOpen()&&!el("asTools").hidden)tools(false);});
  for(const [id,type]of[["asGraphTab","GRAPH"],["asTableTab","TABLE"]]){el(id).onclick=()=>selectView(type);el(id).onkeydown=e=>{if(["ArrowLeft","ArrowRight","Home","End"].includes(e.key)){e.preventDefault();const target=e.key==="Home"?"GRAPH":e.key==="End"?"TABLE":view==="GRAPH"?"TABLE":"GRAPH";selectView(target);el(target==="GRAPH"?"asGraphTab":"asTableTab").focus();}};}
  for(const node of document.querySelectorAll("[data-as-date]"))node.onclick=()=>quick(node.dataset.asDate);
  el("asHandlerPreset").onclick=()=>{el("asPrimary").value="HANDLER";el("asTime").value="NONE";dimensions=[];metrics=["AS_COUNT","COMPLETED_COUNT","PENDING_COUNT"];chartMetrics=["COMPLETED_COUNT","PENDING_COUNT"];el("asChartType").value="HORIZONTAL";el("asChartLimit").value="10";dimensionUI();metricsUI();sortUI();el("asSortKey").value="completedCount";el("asSortDir").value="desc";dirty();};
  el("asDetailKind").onchange=()=>details(0);
  el("asCategory").onchange=()=>{reasons();dirty();};el("asPrimary").onchange=()=>{dimensionUI();sortUI();dirty();};el("asTime").onchange=()=>{dimensionUI();sortUI();const trend=el("asTime").value!=="NONE";el("asSortKey").value=trend?"period":definitions.find(d=>d.code===metrics[0]).key;el("asSortDir").value=trend?"asc":"desc";el("asChartType").value=trend?"LINE":"BAR";el("asChartLimit").value=trend?"0":"10";syncChartMetricLimit();dirty();};
  el("asAddDimension").onclick=()=>{if(dimensions.length>=2||el("asTime").value!=="NONE")return;const dim=el("asDimensionSelect").value;if(dim&&!dimensions.includes(dim))dimensions.push(dim);dimensionUI();sortUI();dirty();};
  el("asTools").addEventListener("input",dirty);el("asTools").addEventListener("change",dirty);
  el("asFilterForm").addEventListener("submit",e=>{e.preventDefault();query(0);});el("asCancelQuery").onclick=()=>controller?.abort();
  for(const id of ["asChartType","asChartLimit","asSortKey","asSortDir","asPageSize"])el(id).onchange=dirty;
  el("asPrev").onclick=()=>{if(applied)query(Math.max(0,page-1),applied);};el("asNext").onclick=()=>{if(applied)query(page+1,applied);};
  for(const [id,type]of[["asExcel","excel"],["asReport","report"],["asCsv","csv"],["asPng","png"]])el(id).onclick=()=>download(type);
  el("asDetailPrev").onclick=()=>details(Math.max(0,detailPage-1));el("asDetailNext").onclick=()=>details(detailPage+1);
  quick("MONTH");initialize();
 });
})();
