"use strict";
(function () {
    const el = id => document.getElementById(id), copy = value => JSON.parse(JSON.stringify(value));
    const domain = document.body.dataset.domain, api = document.body.dataset.api;
    const number = value => new Intl.NumberFormat("ko-KR").format(value ?? 0);
    const labels = {COMPANY:"업체", CATEGORY:"대분류", SERIES:"시리즈", PRODUCT:"제품", COLOR:"색상", REASON:"선택 사유", HANDLER:"AS 담당자"};
    const states = {NO_DATA:"자료 없음",PARTIAL_DATA:"등록 자료 일부",PARTIAL_PERIOD:"일부 기간",FUTURE:"미도래",EXCLUDED:"범위 밖",NO_PERIOD:"비교 기간 없음",NEW:"신규",ZERO:"—",NEGATIVE_BASE:"비교값 음수",NEGATIVE:"음수 변동",UNEQUAL_PERIOD:"기간 다름",UNAVAILABLE:"비교 불가",NO_COMPARISON:"비교 연도 없음",OK:""};
    let options = null, selectedYears = [], scopes = {}, selectedMonth = 0, result = null, applied = null, chart = null;
    let view = "MONTHLY", chartType = "LINE", controller = null, sequence = 0, busy = false, exporting = false;
    let modal, detail = null, detailController = null, detailSeq = 0;
    let loadingKind = "prepare", preparing = false, hiddenYears = new Set();
    // Category bands remain exact even when an entire month contains missing values.
    Chart.Interaction.modes.hiddenautoAnnualCategory = (chart,event) => {
        const point = Chart.helpers.getRelativePosition(event,chart),area=chart.chartArea;
        if(!area || point.x<area.left || point.x>area.right || point.y<area.top || point.y>area.bottom)return [];
        const axis=chart.options.indexAxis==="y"?"y":"x",scale=chart.scales[axis];
        if(!scale || scale.type!=="category")return [];
        const index=scale.getValueForPixel(point[axis]);
        if(!Number.isInteger(index)||index<0||index>=chart.data.labels.length)return [];
        const items=[];
        for(const meta of chart.getSortedVisibleDatasetMetas()){
            const element=meta.data[index],value=chart.data.datasets[meta.index].data[index];
            if(element&&!element.skip&&value!=null)items.push({element,datasetIndex:meta.index,index});
        }
        return items;
    };
    const storageKey = "hiddenauto.annual." + domain + ".v1";
    const stable = value => Array.isArray(value) ? value.map(stable) : value && typeof value === "object" ? Object.fromEntries(Object.keys(value).sort().map(key => [key, stable(value[key])])) : value;
    const signature = value => JSON.stringify(stable({...value, page:0, view:"MONTHLY"}));
    function node(parent, tag, text, className) { const n = document.createElement(tag); if (text != null) n.textContent = text; if (className) n.className = className; parent.append(n); return n; }
    function message(text, error = false) { el("annualMessage").textContent = text; el("annualMessage").classList.toggle("annual-error", error); }
    function request() {
        const baseYear = Number(el("annualBaseYear").value), comparisonYear = selectedYears.length > 1 ? Number(el("annualComparisonYear").value) : null;
        return {years:[baseYear,...(comparisonYear == null ? [] : [comparisonYear]),...selectedYears.filter(y => y !== baseYear && y !== comparisonYear).sort((a,b) => b-a)],baseYear,comparisonYear,view,periodMode:el("annualPeriod").value,
            fromMonth:Number(el("annualFromMonth").value),toMonth:Number(el("annualToMonth").value),selectedMonth,metric:el("annualMetric").value,dimension:el("annualDimension").value,
            companyKeyword:el("annualCompany").value.trim(),recordKinds:Array.from(document.querySelectorAll("[data-annual-kind]:checked"),n => n.dataset.annualKind),
            statuses:Array.from(document.querySelectorAll("[data-annual-status]:checked"),n => n.dataset.annualStatus),charge:el("annualCharge").value,payment:el("annualPayment").value,
            handler:el("annualHandler").value,category:el("annualCategory").value,reason:el("annualReason").value,scopes:copy(scopes),sort:el("annualSort").value,page:0,size:Number(el("annualSize").value)};
    }
    function dirty() {
        const changed = !!applied && signature(request()) !== signature(applied);
        el("annualDirty").textContent = busy ? "연간 비교를 집계하고 있습니다…" : changed ? "변경한 조건이 아직 적용되지 않았습니다. 조회를 눌러 주세요." : applied ? "표·그래프·다운로드는 같은 조회 결과입니다." : "조건을 정한 후 조회해 주세요.";
        el("annualDirty").classList.toggle("is-dirty", changed);
        el("annualQuery").disabled = busy || exporting || (!options && loadingKind === "prepare"); el("annualQuery").textContent = !options ? loadingKind === "prepare" ? "준비 중…" : "다시 시도" : busy && loadingKind === "query" ? "조회 중…" : "조회";
        el("annualQuery").setAttribute("aria-busy", String(busy)); el("annualCancel").hidden = !busy || loadingKind !== "query";
        el("annualRestore").disabled = busy || exporting || !changed;
        el("annualExcel").textContent = exporting && loadingKind === "excel" ? "엑셀 생성 중…" : "엑셀 다운로드";
        el("annualA4").textContent = exporting && loadingKind === "a4" ? "A4 생성 중…" : "A4 보고서 다운로드";
        el("annualLoading").hidden = !busy && !exporting && loadingKind !== "prepare";
        el("annualLoadingText").textContent = ({prepare:"조회 조건을 준비하고 있습니다…",query:"선택한 연도와 조건으로 집계하고 있습니다…",page:"조회 결과의 다음 페이지를 불러오고 있습니다…",excel:"전체 조회 결과로 엑셀을 생성하고 있습니다…",a4:"선택 연도를 나누어 A4 보고서를 생성하고 있습니다…"})[loadingKind] || "처리 중입니다…";
        el("annualTotals").setAttribute("aria-busy", String(busy));
        el("annualExplore").disabled = busy || exporting || !result;
        for (const id of ["annualExcel","annualA4"]) el(id).disabled = busy || exporting || changed || !result;
        el("annualPrev").disabled = busy || !result || result.page === 0;
        el("annualNext").disabled = busy || !result || (result.page + 1) * result.size >= result.totalRows;
    }
    function remember() {
        if (!applied) return;
        try { sessionStorage.setItem(storageKey, JSON.stringify({request:{...copy(applied),page:result?.page||0},view,chartType,hiddenYears:[...hiddenYears]})); } catch (_) {}
    }
    function setValue(id, value, keepMissing = false) {
        const n = el(id), text = String(value ?? "");
        if (n.tagName === "SELECT") {
            if (keepMissing && !Array.from(n.options).some(o => o.value === text)) n.append(new Option("이전 선택 (" + text + ")", text));
            if (Array.from(n.options).some(o => o.value === text)) n.value = text;
        } else n.value = text;
    }
    function comparisonUI(preferred) {
        const base = Number(el("annualBaseYear").value), selected = preferred ?? Number(el("annualComparisonYear").value);
        const candidates = selectedYears.filter(y => y !== base).sort((a,b)=>b-a);
        el("annualComparisonYear").replaceChildren(...(candidates.length ? candidates.map(y=>new Option(y+"년",String(y))) : [new Option("비교 없음","0")]));
        el("annualComparisonYear").disabled = !candidates.length;
        if (candidates.includes(selected)) el("annualComparisonYear").value = String(selected);
    }
    function yearsUI() {
        const base = Number(el("annualBaseYear").value), box = el("annualYears"); box.replaceChildren();
        const candidates = [...new Set([options.currentYear,options.currentYear-1,options.currentYear-2,...selectedYears])].sort((a,b) => b-a);
        for (const year of candidates) {
            const label = node(box,"label"), input = document.createElement("input"); input.type = "checkbox"; input.value = String(year); input.checked = selectedYears.includes(year);
            input.disabled = !input.checked && selectedYears.length >= (options.maxYears || 10);
            input.onchange = () => { if (!input.checked && selectedYears.length === 1) {input.checked = true;message("비교 연도는 하나 이상 남겨 주세요.",true);return;}
                selectedYears = input.checked ? [...selectedYears,year] : selectedYears.filter(y => y !== year); yearsUI();dirty(); };
            label.append(input,document.createTextNode(year + "년"));
        }
        el("annualBaseYear").replaceChildren(...selectedYears.slice().sort((a,b)=>b-a).map(year => new Option(year + "년",String(year))));
        el("annualBaseYear").value = String(selectedYears.includes(base) ? base : Math.max(...selectedYears));
        comparisonUI();
        el("annualYearCount").textContent = "· " + selectedYears.length + " / " + (options.maxYears || 10) + "개 선택";
    }
    const canonical = s => s.trim().replaceAll("스크레치","스크래치").replace(/\s+/g," ").replaceAll("개폐불량","개폐 불량").replaceAll("댐퍼불량","댐퍼 불량");
    function reasons() {
        const selected = el("annualReason").value, category = el("annualCategory").value, catalog = options?.catalog || {};
        const values = [...new Set((category === "ALL" ? Object.values(catalog).flat() : catalog[category] || []).map(canonical))].sort((a,b)=>a.localeCompare(b,"ko"));
        el("annualReason").replaceChildren(new Option("전체","ALL"),...values.map(v => new Option(v,v))); el("annualReason").value = values.includes(selected) ? selected : "ALL";
    }
    function restoreControls(r) {
        if (Array.isArray(r.years) && r.years.length && r.years.length <= (options.maxYears || 10) && r.years.every(y => Number.isInteger(y) && y >= 1000 && y <= options.currentYear)) selectedYears = [...new Set(r.years)];
        yearsUI();setValue("annualBaseYear",r.baseYear);comparisonUI(r.comparisonYear ?? r.years?.find(y=>y !== r.baseYear));
        for (const [id,key] of [["annualPeriod","periodMode"],["annualFromMonth","fromMonth"],["annualToMonth","toMonth"],["annualMetric","metric"],["annualDimension","dimension"],["annualCompany","companyKeyword"],["annualSort","sort"],["annualCharge","charge"],["annualPayment","payment"],["annualSize","size"]]) if (r[key] != null) setValue(id,r[key]);
        setValue("annualHandler",r.handler||"ALL",true);setValue("annualCategory",r.category||"ALL",true);reasons();setValue("annualReason",r.reason||"ALL",true);
        for (const n of document.querySelectorAll("[data-annual-status]")) if (Array.isArray(r.statuses)) n.checked = r.statuses.includes(n.dataset.annualStatus);
        for (const n of document.querySelectorAll("[data-annual-kind]")) if (Array.isArray(r.recordKinds)) n.checked = r.recordKinds.includes(n.dataset.annualKind);
        selectedMonth = Number.isInteger(r.selectedMonth) && r.selectedMonth >= 0 && r.selectedMonth <= 12 ? r.selectedMonth : 0;
        scopes = r.scopes && typeof r.scopes === "object" && !Array.isArray(r.scopes) ? Object.fromEntries(Object.entries(r.scopes).filter(([key,value])=>options.dimensions.includes(key)&&typeof value==="string"&&value.length<=8000)) : {};
        el("annualMonthRange").hidden = el("annualPeriod").value !== "MONTH_RANGE";
    }
    function header(id, first) {
        const tr = document.createElement("tr");node(tr,"th",first);
        for (const year of applied.years) {const cell=node(tr,"th",year + "년 · " + result.metric.unit + (year === applied.baseYear ? " · 기준" : year === applied.comparisonYear ? " · 비교" : ""));cell.scope="col";cell.classList.toggle("annual-base-column",year===applied.baseYear);cell.classList.toggle("annual-reference-column",year===applied.comparisonYear);}
        node(tr,"th","증감");node(tr,"th","증감률");el(id).replaceChildren(tr);
    }
    function appendValues(tr, values, change, month = 0, groupKey = null, footer = false) {
        for (const value of values) {
            const cell = node(tr,footer?"th":"td");
            if (value.value == null || footer) node(cell,"span",value.value == null ? states[value.state] || "—" : number(value.value));
            else {const button=node(cell,"button",number(value.value));button.type="button";button.title=value.year+"년 원본 상세";button.onclick=()=>openDetails(value.year,month,groupKey);}
            if (value.value != null && value.state !== "OK") node(cell,"small",states[value.state] || "");
        }
        const difference = node(tr,footer?"th":"td",change.difference == null ? "—" : (change.difference>0?"+":"")+number(change.difference));
        difference.classList.toggle("negative",change.difference<0);difference.classList.toggle("positive",change.difference>0);
        node(tr,footer?"th":"td",change.percent == null ? states[change.state]||"—" : (change.percent>0?"+":"")+number(change.percent)+"%");
    }
    function render(data) {
        result = data;
        document.body.classList.toggle("annual-many-years",data.request.years.length>4);
        if (data.request.years.every(y=>hiddenYears.has(y))) hiddenYears.delete(data.request.baseYear);
        el("annualComparisonSummary").textContent = data.request.comparisonYear == null ? "단일 연도 조회 · 증감 비교 없음" : "증감 기준: " + data.request.baseYear + "년 − " + data.request.comparisonYear + "년 · 증감 " + (data.totalChange.difference == null ? "—" : number(data.totalChange.difference) + data.metric.unit) + " · 증감률 " + (data.totalChange.percent == null ? states[data.totalChange.state] || "—" : number(data.totalChange.percent) + "%");
        el("annualContext").textContent = data.metric.label + " · 기준 " + data.request.baseYear + "년 · " + data.generatedAt + " · 최초 등록일: " + (data.firstRecordedDate || "자료 없음");
        el("annualTotals").replaceChildren();
        for (const v of data.totals) {const card=node(el("annualTotals"),"article");node(card,"h2",v.year+"년");node(card,"strong",v.value==null?states[v.state]||"—":number(v.value)+data.metric.unit);node(card,"small",v.fromDate?v.fromDate+" ~ "+v.toDate:"해당 비교 기간 없음");if(v.state!=="OK")node(card,"small",states[v.state]||"");}
        el("annualMetricHelp").textContent=data.metric.help;el("annualWarnings").replaceChildren();for(const warning of data.warnings)node(el("annualWarnings"),"li",warning);
        const scopeBox=el("annualScopes");scopeBox.replaceChildren();
        if(data.scopes.length||data.request.selectedMonth){const reset=node(scopeBox,"button","전체 범위로");reset.type="button";reset.onclick=()=>navigate({...copy(applied),scopes:{},selectedMonth:0},"MONTHLY");}
        if(data.request.selectedMonth){const monthButton=node(scopeBox,"button",data.request.selectedMonth+"월 상세 ×");monthButton.type="button";monthButton.onclick=()=>navigate({...copy(applied),selectedMonth:0},"MONTHLY");}
        data.scopes.forEach((scope,index)=>{const button=node(scopeBox,"button",labels[scope.dimension]+": "+scope.label+" ×");button.type="button";button.onclick=()=>{const kept=Object.fromEntries(data.scopes.slice(0,index).map(s=>[s.dimension,s.key]));navigate({...copy(applied),scopes:kept,dimension:scope.dimension},"MONTHLY");};});
        header("annualMonthHead","월");header("annualGroupHead",labels[applied.dimension]||"비교 대상");
        el("annualMonthBody").replaceChildren();
        for(const month of data.months){const tr=node(el("annualMonthBody"),"tr"),cell=node(tr,"td"),button=node(cell,"button",month.month+"월");button.type="button";button.disabled=month.values.every(value=>value.value==null);button.onclick=()=>navigate({...copy(applied),selectedMonth:month.month},"ANNUAL");appendValues(tr,month.values,month.change,month.month);}
        el("annualGroupBody").replaceChildren();
        for(const row of data.rows){const tr=node(el("annualGroupBody"),"tr"),cell=node(tr,"td"),button=node(cell,"button",row.group.label);button.type="button";button.onclick=()=>{const nextScopes={...copy(applied.scopes),[applied.dimension]:row.group.key};const nextDimension=domain==="SALES"?({COMPANY:"CATEGORY",CATEGORY:"SERIES",SERIES:"PRODUCT",PRODUCT:"COMPANY",COLOR:"PRODUCT"}[applied.dimension]):({COMPANY:"CATEGORY",CATEGORY:"REASON",REASON:"COMPANY",HANDLER:"CATEGORY"}[applied.dimension]);navigate({...copy(applied),scopes:nextScopes,dimension:nextDimension},"MONTHLY");};appendValues(tr,row.values,row.change,0,row.group.key);}
        if(!data.rows.length){const tr=node(el("annualGroupBody"),"tr"),td=node(tr,"td","현재 조건의 등록 자료가 없습니다.");td.colSpan=applied.years.length+3;}
        for(const id of ["annualMonthFoot","annualGroupFoot"]){const tr=document.createElement("tr");node(tr,"th","조회 범위 전체 합계");appendValues(tr,data.totals,data.totalChange,0,null,true);el(id).replaceChildren(tr);}
        el("annualPage").textContent=data.totalRows?number(data.page+1)+" / "+number(Math.ceil(data.totalRows/data.size))+"페이지 · 전체 "+number(data.totalRows)+"개":"0개";
        selectView(view,false);dirty();remember();
    }
    el('annualExplore').onclick=()=>window.AnnualExplore.open({api,domain,request:copy(applied)});
    function draw() {
        chart?.destroy();chart=null;if(!result)return;
        const monthly=view==="MONTHLY", horizontal=chartType==="HORIZONTAL";
        const items=monthly?result.months:result.leaders;
        const colors=["#2563eb","#0f8a7b","#d97706","#9333ea","#dc2626","#0891b2","#4d7c0f","#be185d","#475569","#a16207"];
        const colorYears=applied.years.slice().sort((a,b)=>b-a),points=["circle","rect","triangle","rectRot","crossRot","star","cross","dash","rectRounded","circle"];
        const datasets=applied.years.map((year,index)=>{const style=colorYears.indexOf(year);return {label:year+"년"+(year===applied.baseYear?" · 기준":year===applied.comparisonYear?" · 비교":""),data:items.map(item=>item.values[index].value),borderColor:colors[style],backgroundColor:colors[style],borderWidth:year===applied.baseYear?3:2,borderDash:style>=5?[6,3]:[],pointStyle:points[style],hidden:hiddenYears.has(year),pointRadius:3,pointHitRadius:8,tension:0,spanGaps:false};});
        el("annualChartInner").style.height=(horizontal?Math.max(360,items.length*Math.max(42,applied.years.length*9)+90):380)+"px";
        el("annualChartInner").style.minWidth=(monthly||!horizontal?Math.max(600,items.length*Math.max(48,applied.years.length*10)):600)+"px";
        el("annualChartTitle").textContent=monthly?"같은 월의 변화":"대상별 연도 비교";
        el("annualChartNote").textContent=monthly?"자료가 없는 기간은 빈 구간으로 표시합니다. 금액·건수는 선택한 지표의 단위로 비교합니다.":"현재 정렬 기준 처음 10개 대상 · 표와 전체 합계는 전체 범위입니다.";
        if(!items.length)return;
        chart=new Chart(el("annualChart"),{type:chartType==="LINE"?"line":"bar",data:{labels:items.map(item=>monthly?item.month+"월":item.group.label),datasets},options:{responsive:true,maintainAspectRatio:false,animation:false,indexAxis:horizontal?"y":"x",interaction:{mode:"hiddenautoAnnualCategory",axis:horizontal?"y":"x",intersect:false},scales:{[horizontal?"x":"y"]:{beginAtZero:true,title:{display:true,text:result.metric.unit},ticks:{precision:0,callback:v=>number(v)}}},plugins:{legend:{position:"bottom",labels:{usePointStyle:true,padding:16},onClick:(_event,item)=>{const year=applied.years[item.datasetIndex];if(hiddenYears.has(year))hiddenYears.delete(year);else if(applied.years.filter(y=>!hiddenYears.has(y)).length>1)hiddenYears.add(year);draw();remember();}},tooltip:{callbacks:{label:c=>c.dataset.label+": "+(c.raw==null?"자료 없음":number(c.raw)+result.metric.unit)}}}}});
    }
    function selectView(type,persist=true){view=type;for(const [id,selected]of[["annualMonthly",type==="MONTHLY"],["annualYearly",type==="ANNUAL"]]){el(id+"Tab").setAttribute("aria-selected",String(selected));el(id+"Tab").tabIndex=selected?0:-1;el(id+"Panel").hidden=!selected;}draw();if(persist)remember();}
    function csrf(){const token=document.querySelector('meta[name="_csrf"]'),header=document.querySelector('meta[name="_csrf_header"]');return token?.content?{[header?.content||"X-CSRF-TOKEN"]:token.content}:{};}
    async function fetchData(path,body,signal){const response=await window.AnalyticsHttp.request(api+path,{method:body==null?"GET":"POST",headers:{"Content-Type":"application/json",...csrf()},...(body==null?{}:{body:JSON.stringify(body)}),signal});return window.AnalyticsHttp.json(response);}
    async function query(page=0){
        if(exporting||!options)return;
        const body=request();body.page=page;
        if(!selectedYears.length){message("비교 연도를 선택해 주세요.",true);return;}
        if(body.fromMonth>body.toMonth){message("시작 월은 종료 월보다 늦을 수 없습니다.",true);return;}
        const seq=++sequence;controller?.abort();controller=new AbortController();const signal=controller.signal;
        detailController?.abort();detailSeq++;modal?.hide();busy=true;loadingKind="query";dirty();message("");
        try{const data=await fetchData("/api/query",body,signal);if(seq!==sequence||signal.aborted)return;applied=copy(data.request);render(data);message("연간 비교를 조회했습니다. 자료 상태와 비교 기간을 함께 확인해 주세요.");}
        catch(e){if(seq===sequence)message(e.name==="AbortError"?"조회 대기를 중단했습니다. 이전 결과는 유지됩니다.":e.message,true);}
        finally{if(seq===sequence){busy=false;loadingKind="";controller=null;dirty();}}
    }
    async function navigate(body,nextView){if(busy||exporting)return;restoreControls(body);view=nextView;await query(0);}
    async function page(next){if(busy||exporting||!result)return;busy=true;loadingKind="page";dirty();const token=result.snapshotId,seq=++sequence;try{const data=await fetchData("/api/snapshot/"+encodeURIComponent(token)+"?page="+next+"&size="+applied.size);if(seq===sequence)render(data);}catch(e){if(seq===sequence)message(e.message,true);}finally{if(seq===sequence){busy=false;loadingKind="";dirty();}}}
    function save(blob,name){const url=URL.createObjectURL(blob),a=document.createElement("a");a.href=url;a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(url),2000);}
    function downloadName(type) {
        const period = applied.selectedMonth ? applied.selectedMonth + "월상세" : applied.periodMode === "MONTH_RANGE" ? applied.fromMonth + "-" + applied.toMonth + "월" : ({FULL_YEAR:"연간전체",CLOSED_MONTHS:"완료월",SAME_DAY:"동일일자"})[applied.periodMode];
        const metric = result.metric.label.replace(/[\\/:*?"<>|]/g," ").trim().slice(0,18);
        return [domain==="SALES"?"연간매출":"연간AS",metric,applied.comparisonYear?applied.baseYear+"대"+applied.comparisonYear:applied.baseYear+"년",period,applied.years.join("-"),result.generatedAt.replace(/[^0-9]/g,"").slice(0,14)].join("_") + (type==="excel"?".xlsx":"_A4.html");
    }
    async function download(type){if(busy||exporting||!result)return;if(signature(request())!==signature(applied)){message("변경한 조건을 조회한 뒤 다운로드해 주세요.",true);return;}exporting=true;loadingKind=type;dirty();el("annualExportMessage").textContent="연간 비교 전용 "+(type==="excel"?"엑셀":"A4 보고서")+"를 만들고 있습니다…";
        try{const response=await window.AnalyticsHttp.request(api+"/api/export/"+encodeURIComponent(result.snapshotId)+"/"+type,{method:"POST",headers:csrf()},type==="excel"?"excel":"report");const blob=type==="excel"?await response.blob():new Blob([await window.AnalyticsHttp.report(response,"annual")],{type:"text/html;charset=UTF-8"});save(blob,downloadName(type));el("annualExportMessage").textContent=type==="excel"?"연간 요약·월별 비교·대상별 비교·조회 조건 시트를 내려받았습니다.":"A4 전용 보고서를 내려받았습니다. 파일을 열어 인쇄·PDF 저장을 이용해 주세요.";}
        catch(e){el("annualExportMessage").textContent=e.message;}finally{exporting=false;loadingKind="";dirty();}}
    function openDetails(year,month,groupKey){detail={snapshotId:result.snapshotId,year,month,groupKey:groupKey||null,page:0,size:50};el("annualDetailsTitle").textContent=year+"년 "+(month?month+"월 ":"")+"원본 상세";modal.show();details(0);}
    async function details(nextPage){if(!detail)return;const seq=++detailSeq;detailController?.abort();detailController=new AbortController();const signal=detailController.signal;detail.targetPage=nextPage;el("annualDetailRetry").hidden=true;el("annualDetailLoading").hidden=false;el("annualDetailBody").setAttribute("aria-busy","true");el("annualDetailBody").replaceChildren();el("annualDetailInfo").textContent="원본을 조회하고 있습니다…";el("annualDetailPage").textContent="";el("annualDetailPrev").disabled=true;el("annualDetailNext").disabled=true;
        try{const data=await fetchData("/api/details",{snapshotId:detail.snapshotId,year:detail.year,month:detail.month,groupKey:detail.groupKey,page:nextPage,size:detail.size},signal);if(seq!==detailSeq||signal.aborted)return;detail.page=data.page;const cols=domain==="SALES"?[["id","Order ID"],["date","발주일"],["company","업체"],["category","대분류"],["product","제품"],["status","현재 상태"],["quantity","수량"],["amount","상품 금액"],["metricValue",data.metric.label]]:[["id","AS ID"],["date","신청일"],["company","업체"],["category","대분류"],["reason","선택 사유"],["product","제품"],["handler","현재 담당자"],["status","현재 상태"],["amount","저장 비용"],["metricValue",data.metric.label]];const tr=document.createElement("tr");for(const [key,label]of cols)node(tr,"th",label);el("annualDetailHead").replaceChildren(tr);for(const row of data.rows){const tr=node(el("annualDetailBody"),"tr");for(const [key]of cols)node(tr,"td",row[key]==null?"—":typeof row[key]==="number"?number(row[key]):row[key]);}el("annualDetailInfo").textContent=number(data.totalRows)+"건 · 현재 원본의 선택 지표 합계 "+(data.totalValue==null?"—":number(data.totalValue)+data.metric.unit)+" · "+data.note;el("annualDetailPage").textContent=data.totalRows?(data.page+1)+" / "+Math.ceil(data.totalRows/data.size):"0건";el("annualDetailPrev").disabled=!data.page;el("annualDetailNext").disabled=(data.page+1)*data.size>=data.totalRows;}
        catch(e){if(seq===detailSeq){el("annualDetailInfo").textContent=e.name==="AbortError"?"원본 조회를 중단했습니다.":e.message;el("annualDetailRetry").hidden=false;}}finally{if(seq===detailSeq){el("annualDetailLoading").hidden=true;el("annualDetailBody").setAttribute("aria-busy","false");}}}
    async function initialize(){if(preparing||busy||exporting)return;preparing=true;loadingKind="prepare";dirty();try{options=await fetchData("/api/options");selectedYears=[options.currentYear,options.currentYear-1];yearsUI();el("annualOtherYear").max=String(options.currentYear);el("annualOtherYear").value=String(options.currentYear-3);
        el("annualMetric").replaceChildren(...options.metrics.map(m=>new Option(m.label+" ("+m.unit+")",m.code)));el("annualMetric").value=domain==="SALES"?"SALES":"AS_COUNT";
        el("annualDimension").replaceChildren(...options.dimensions.map(d=>new Option(labels[d],d)));
        for(let month=1;month<=12;month++){el("annualFromMonth").append(new Option(month+"월",String(month)));el("annualToMonth").append(new Option(month+"월",String(month)));}el("annualToMonth").value="12";
        el("annualSalesFilters").hidden=domain!=="SALES";el("annualAsFilters").hidden=domain!=="AS";
        for(const handler of options.handlers||[])el("annualHandler").append(new Option(handler.label,handler.value));
        for(const category of Object.keys(options.catalog||{}))el("annualCategory").append(new Option(category,category));if(domain==="AS")el("annualCategory").append(new Option("미분류","미분류"));reasons();
        el("annualBasis").textContent=domain==="SALES"?"발주일 기준 · 상품 금액·부가세·생산대기·회수는 기존 매출 분석과 같은 기준":"신청일 기준 · 현재 처리·담당자·비용·수납 상태 · 0원은 무상·미정";
        let saved;try{saved=JSON.parse(sessionStorage.getItem(storageKey)||"null");}catch(_){}
        if(Array.isArray(saved?.hiddenYears))hiddenYears=new Set(saved.hiddenYears.filter(y=>Number.isInteger(y)));
        if(saved?.request && typeof saved.request==="object" && !Array.isArray(saved.request)){restoreControls(saved.request);view=saved.view==="ANNUAL"?"ANNUAL":"MONTHLY";chartType=["LINE","BAR","HORIZONTAL"].includes(saved.chartType)?saved.chartType:"LINE";el("annualChartType").value=chartType;}
        loadingKind="";if(selectedYears.every(y=>hiddenYears.has(y)))hiddenYears.delete(Number(el("annualBaseYear").value));dirty();await query(Number.isInteger(saved?.request?.page)&&saved.request.page>=0?saved.request.page:0);
    }catch(e){loadingKind="";busy=false;dirty();message(e.message,true);}finally{preparing=false;}}
    document.addEventListener("DOMContentLoaded",()=>{
        modal=new bootstrap.Modal(el("annualDetailsModal"));el("annualDetailsModal").addEventListener("hide.bs.modal",()=>{detailController?.abort();detailSeq++;el("annualDetailLoading").hidden=true;});
        el("annualForm").addEventListener("submit",e=>{e.preventDefault();if(!options)initialize();else query(0);});el("annualForm").addEventListener("input",dirty);el("annualForm").addEventListener("change",dirty);
        el("annualPeriod").onchange=()=>{selectedMonth=0;el("annualMonthRange").hidden=el("annualPeriod").value!=="MONTH_RANGE";dirty();};el("annualCategory").onchange=()=>{reasons();dirty();};
        el("annualBaseYear").onchange=()=>{comparisonUI();dirty();};
        for(const button of document.querySelectorAll("[data-year-preset]"))button.onclick=()=>{if(!options)return;const count=Math.min(Number(button.dataset.yearPreset),options.maxYears||10);selectedYears=Array.from({length:count},(_,i)=>options.currentYear-i);yearsUI();dirty();};
        el("annualRestore").onclick=()=>{if(applied&&!busy&&!exporting){restoreControls(applied);dirty();message("변경한 조건을 마지막 조회 조건으로 되돌렸습니다.");}};
        el("annualShowAll").onclick=()=>{hiddenYears.clear();draw();remember();};
        el("annualShowPair").onclick=()=>{if(!applied)return;hiddenYears=new Set(applied.years.filter(y=>y!==applied.baseYear&&y!==applied.comparisonYear));draw();remember();};
        el("annualAddYear").onclick=()=>{if(!options)return;const year=Number(el("annualOtherYear").value);if(!Number.isInteger(year)||year<1000||year>options.currentYear){message("현재까지의 유효한 연도를 입력해 주세요.",true);return;}if(selectedYears.includes(year))return;if(selectedYears.length>=(options.maxYears||10)){message("비교 연도는 최대 "+(options.maxYears||10)+"개입니다. 선택한 연도를 하나 해제해 주세요.",true);return;}selectedYears.push(year);yearsUI();dirty();};
        el("annualCancel").onclick=()=>controller?.abort();el("annualSize").onchange=dirty;
        for(const [id,type]of[["annualMonthlyTab","MONTHLY"],["annualYearlyTab","ANNUAL"]]){el(id).onclick=()=>selectView(type);el(id).onkeydown=e=>{if(["ArrowLeft","ArrowRight","Home","End"].includes(e.key)){e.preventDefault();selectView(e.key==="Home"?"MONTHLY":e.key==="End"?"ANNUAL":view==="MONTHLY"?"ANNUAL":"MONTHLY");el(view==="MONTHLY"?"annualMonthlyTab":"annualYearlyTab").focus();}};}
        el("annualChartType").onchange=()=>{chartType=el("annualChartType").value;draw();remember();};el("annualPrev").onclick=()=>page(Math.max(0,result.page-1));el("annualNext").onclick=()=>page(result.page+1);
        el("annualDetailRetry").onclick=()=>details(detail?.targetPage??detail?.page??0);
        el("annualExcel").onclick=()=>download("excel");el("annualA4").onclick=()=>download("a4");el("annualDetailPrev").onclick=()=>details(Math.max(0,detail.page-1));el("annualDetailNext").onclick=()=>details(detail.page+1);
        initialize();
    });
})();
