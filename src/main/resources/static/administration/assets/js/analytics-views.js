"use strict";
let analyticsLastData=null, analyticsDetailsModal=null, analyticsDetailsContext=null, analyticsDetailsBaseScope=null;
let analyticsSitesPage=0,analyticsDetailsModalPhase="hidden",analyticsDetailsPending=null,analyticsDetailsOpenSequence=0;
let analyticsDetailsPage=0, analyticsDetailsTotal=0, analyticsDetailsSequence=0, analyticsDetailsController=null, analyticsDetailsDebounce=null;
const analyticsKindForMetric=key=>({deliveryCount:"DELIVERY",deliveryDoneCount:"DELIVERY_DONE",deliveryPendingCount:"DELIVERY_PENDING",nonDeliveryCount:"NON_DELIVERY",directDeliveryCount:"DIRECT_DELIVERY",siteDeliveryCount:"SITE_DELIVERY",siteOrderCount:"SITE_DELIVERY",siteUnresolvedOrderCount:"SITE_UNRESOLVED"}[key])||(["sales","supplyAmount","vatAmount"].includes(key)?"REVENUE_RECOGNIZED":["pendingSales","pendingSupplyAmount","pendingVatAmount"].includes(key)?"REVENUE_PENDING":({paidSales:"PAID_RECOGNIZED",collectionSales:"COLLECTION_RECOGNIZED",adjustmentSales:"ADJUSTMENT_RECOGNIZED"}[key]|| (key.startsWith("return")?"RETURN":key.startsWith("collection")?"COLLECTION":key.startsWith("paid")?"PAID":key.startsWith("adjustment")?"ADJUSTMENT":({productionRequestQty:"PRODUCTION_REQUEST",productionDoneQty:"PRODUCTION_DONE",productionPendingQty:"PRODUCTION_PENDING"}[key]||"ALL"))));
const analyticsViewElement=id=>document.getElementById(id);
function analyticsChartCodes() {
    const available=xMetrics.length?xMetrics:["SITE_DELIVERY_COUNT","TASK_COUNT","QTY","SALES","PENDING_SALES","SALES_INCLUDING_PENDING","SUPPLY_AMOUNT","VAT_AMOUNT"];
    const choice=analyticsViewElement("analyticsChartMetric")?.value;
    const primary=available.includes(choice)?choice:available[0];
    return [primary,...Array.from(document.querySelectorAll("[data-chart-compare]:checked")).map(input=>input.dataset.chartCompare)];
}
function analyticsRefreshCompare() {
    const box=analyticsViewElement("analyticsChartCompare"),select=analyticsViewElement("analyticsChartMetric");if(!box||!select)return;
    const selected=new Set(Array.from(box.querySelectorAll("input:checked")).map(input=>input.dataset.chartCompare));
    const available=xMetrics.length?xMetrics:["SITE_DELIVERY_COUNT","TASK_COUNT","QTY","SALES","PENDING_SALES","SALES_INCLUDING_PENDING","SUPPLY_AMOUNT","VAT_AMOUNT"];
    const primary=available.includes(select.value)?select.value:available[0];
    select.replaceChildren(new Option("표의 첫 지표",""));
    for(const code of available){const metric=analyticsMetricDefinitions[code];select.append(new Option(metric.label+" ("+metric.unit+")",code));}select.value=primary;
    box.replaceChildren();const composition=analyticsViewElement("analyticsDeliveryView")?.value==="COMPOSITION";
    for(const code of available) {
        if(code===primary)continue;const metric=analyticsMetricDefinitions[code];
        const choice=document.createElement("div"),label=document.createElement("label"),input=document.createElement("input"),text=document.createElement("span");choice.className="analytics-choice";
        input.type="checkbox";input.dataset.chartCompare=code;input.checked=!composition&&selected.has(code);text.textContent=metric.label+" ("+metric.unit+")";
        input.onchange=()=>{
            const maximum=window.AnalyticsGuide.limit();
            if(analyticsChartCodes().length>maximum){input.checked=false;analyticsSyncCompareLimit("최대 "+maximum+"개까지 선택할 수 있습니다. 선택한 항목을 해제하면 다른 항목을 추가할 수 있습니다.");return;}
            analyticsSyncCompareLimit();analyticsRefreshIfLoaded();
        };
        label.append(input,text);choice.append(label,window.AnalyticsGuide.metricButton({...metric,code},"sales"));box.append(choice);
    }
    analyticsSyncCompareLimit();
}
function analyticsSyncCompareLimit(notice) {
    const composition=analyticsViewElement("analyticsDeliveryView")?.value==="COMPOSITION",maximum=window.AnalyticsGuide.limit(),count=analyticsChartCodes().length;
    for(const input of document.querySelectorAll("[data-chart-compare]")){
        input.disabled=composition||count>=maximum&&!input.checked;
        input.closest(".analytics-choice")?.classList.toggle("is-selected",input.checked);
        input.closest(".analytics-choice")?.classList.toggle("is-disabled",input.disabled);
    }
    const status=analyticsViewElement("analyticsCompareStatus");if(status){status.classList.toggle("is-at-limit",!composition&&count>=maximum);status.classList.toggle("is-notice",!!notice);
        status.textContent=notice||(composition?"배송수단 구성은 기준 지표 1개를 배송수단 색상별로 비교합니다. 여러 지표를 비교하려면 다른 보기로 전환해 주세요.":"현재 "+count+" / "+maximum+"개 선택 · 기준 지표 1개 포함. "+(count>=maximum?"추가 항목은 잠겨 있습니다. 선택한 항목을 해제하면 다시 선택할 수 있습니다.":"표의 지표 중 추가할 항목을 선택해 주세요."));}
}
function analyticsRefreshIfLoaded(){if(appliedRequest)queryAndRender(true);}
const analyticsBaseAxis=renderAxisUI;
renderAxisUI=function(){analyticsBaseAxis();analyticsRefreshCompare();analyticsSyncDelivery();};
const analyticsBaseSync=syncAxisOrder;
syncAxisOrder=function(){const first=xMetrics[0];analyticsBaseSync();if(first!==xMetrics[0])analyticsRefreshCompare();};
const analyticsBaseRequest=buildRequestBody;
buildRequestBody=function(){
    const body=analyticsBaseRequest(),grouping=analyticsViewElement("analyticsTimeGrouping")?.value||"NONE";
    const selected=xMetrics.length?xMetrics:["SITE_DELIVERY_COUNT","TASK_COUNT","QTY","SALES","PENDING_SALES","SALES_INCLUDING_PENDING","SUPPLY_AMOUNT","VAT_AMOUNT"];
    const visible=new Set(selected.map(code=>analyticsMetricDefinitions[code].key));
    for(const key of grouping!=="NONE"?["period"]:yPrimary==="COMPANY"?["companyName","ownerName",...(ySubs.includes("ADDRESS")?["address"]:[])]:["type","label"])visible.add(key);
    if(analyticsViewElement("analyticsDeliveryView")?.value!=="NONE")visible.add("deliveryName");
    if(analyticsViewElement("analyticsDeliveryView")?.value==="HANDLER") {visible.add("handlerName");for(const key of ["deliveryName","companyName","ownerName","address","type","label"])visible.delete(key);}
    if(analyticsViewElement("analyticsDeliveryView")?.value==="METHOD")for(const key of ["companyName","ownerName","address","type","label"])visible.delete(key);
    if(!visible.has(sortKey))sortKey="";
    const first=selected[0],defaultMetric=["SUPPLY_AMOUNT","VAT_AMOUNT","SALES"].includes(first)&&["SUPPLY_AMOUNT","VAT_AMOUNT","SALES"].every(code=>selected.includes(code))?"SALES":first;
    if(!sortKey) {sortKey=grouping==="NONE"?analyticsMetricDefinitions[defaultMetric].key:"period";sortDir=grouping==="NONE"?"desc":"asc";}
    body.sortKey=sortKey;body.sortDir=sortDir;
    body.keyword=analyticsViewElement("analyticsKeyword")?.value.trim()||"";
    body.deliveryView=analyticsViewElement("analyticsDeliveryView")?.value||"NONE";
    body.deliveryHandler=analyticsViewElement("analyticsDeliveryHandler")?.value||"ALL";
    body.deliveryMethod=analyticsViewElement("analyticsDeliveryMethod")?.value||"ALL";
    if(body.productBreakdown){
        if(body.deliveryView!=="NONE"||!body.productBreakdown.includeStandard)body.productBreakdown.standardLevel="CATEGORY";
        if(body.deliveryView!=="NONE"||!body.productBreakdown.includeNonStandard)body.productBreakdown.nonStandardLevel="SORT";
    }
    body.recordKinds=Array.from(document.querySelectorAll("[data-record-kind]:checked")).map(input=>input.dataset.recordKind);
    body.timeGrouping=grouping;body.chartType=analyticsViewElement("analyticsChartType")?.value||"BAR";
    body.chartMetrics=analyticsChartCodes();body.chartLimit=Number(analyticsViewElement("analyticsChartLimit")?.value||"0");
    body.chartSortDir=analyticsViewElement("analyticsChartSortDir")?.value||"desc";
    body.compactTable=!!analyticsViewElement("analyticsCompact")?.checked;body.size=Number(analyticsViewElement("analyticsPageSize")?.value||50);
    return body;
};
const analyticsBaseQuery=queryAndRender;
queryAndRender=async function(reset){
    const body=buildRequestBody();
    if(!body.recordKinds.length){alert("주문 유형을 하나 이상 선택해 주세요.");return;}
    if(!reset&&appliedRequest&&body.size!==appliedRequest.size)reset=true;
    return analyticsBaseQuery(reset);
};
const analyticsBaseBusy=setQueryBusy;
setQueryBusy=function(busy){
    analyticsBaseBusy(busy);const graphLoading=analyticsViewElement("analyticsChartLoading");if(graphLoading)graphLoading.hidden=!busy;analyticsViewElement("analyticsGraphPanel")?.setAttribute("aria-busy",String(busy));const loading=analyticsViewElement("analyticsLoading");if(loading&&!window.AnalyticsFeedback)loading.hidden=!busy;
    for(const id of ["analyticsCsvBtn","analyticsPngBtn"]){const node=analyticsViewElement(id);if(node)node.disabled=busy||!totalRows||(id==="analyticsPngBtn"&&!chartInstance);}
    window.AnalyticsFeedback?.setQueryBusy(busy,totalRows,!!chartInstance||!!window.AnalyticsWorkspace?.hasChartData());
};
const analyticsBaseTable=renderTable;
renderTable=function(rows,reset){
    analyticsBaseTable(rows,reset);
    const head=analyticsViewElement("analyticsThead"),body=analyticsViewElement("analyticsTbody");
    if(!head||!body)return;
    if(reset&&head.firstElementChild){const th=document.createElement("th");th.scope="col";th.className="analytics-action-cell";th.textContent="상세";head.firstElementChild.append(th);}
    if(!rows?.length&&body.querySelector(".analytics-empty-cell"))body.querySelector(".analytics-empty-cell").colSpan=currentColumns.length+1;
    if(rows?.length)Array.from(body.children).slice(-rows.length).forEach((tr,index)=>{
        const row=rows[index],scope=row.detailScope;
        currentColumns.forEach((column,colIndex)=>{
            if(!column.unit||!scope)return;
            const cell=tr.children[colIndex],button=document.createElement("button");button.type="button";button.className="analytics-value-button";
            button.textContent=cell.textContent;button.title=column.label+"에 포함된 실제 품목 보기";
            button.onclick=()=>analyticsOpenDetails(scope,analyticsKindForMetric(column.key),String(row.handlerName||row.companyName||row.label||row.deliveryName||row.period||"선택 행")+" · "+column.label);
            cell.replaceChildren(button);
        });
        const td=document.createElement("td"),button=document.createElement("button");td.className="analytics-action-cell";button.type="button";button.className="btn btn-sm btn-light border analytics-detail-button";button.textContent="상세보기";button.disabled=!scope;
        button.onclick=()=>analyticsOpenDetails(scope,"ALL",String(row.handlerName||row.companyName||row.label||row.deliveryName||row.period||"선택 행"));td.append(button);
        if(scope && ["PRODUCT","PERIOD"].includes(scope.mode)){
            const drill=document.createElement("button");drill.type="button";drill.className="btn btn-sm btn-light border period-explore-open";
            const level=scope.standard?appliedRequest?.productBreakdown?.standardLevel:appliedRequest?.productBreakdown?.nonStandardLevel;
            const peers=scope.mode==="PRODUCT" && level==="SERIES" && scope.path?.length>=2;
            const direct=peers || (scope.mode==="PRODUCT" && scope.path?.length===1 && ["CATEGORY","SORT"].includes(level));
            const source={query:JSON.parse(JSON.stringify(appliedRequest)),scope:JSON.parse(JSON.stringify(scope))};
            if(peers){
                // Change only the copied context. Detail, exports and the applied query stay series-specific.
                source.scope.path=[scope.path[0]];
                source.query.productBreakdown[scope.standard?"standardLevel":"nonStandardLevel"]=scope.standard?"CATEGORY":"SORT";
                button.textContent="시리즈 상세";
                drill.textContent="같은 대분류 비교";
                drill.title="현재 기간·검색 조건 안에서 이 대분류의 다른 시리즈와 비교합니다.";
            }else drill.textContent=direct?"시리즈별 비교":"대분류·시리즈 비교";
            drill.onclick=()=>PeriodExplore.open({domain:"SALES",source,label:peers?
                (scope.standard?"규격":"비규격")+" · "+scope.path[0]+" 전체 시리즈"+(source.query.keyword?" · 검색어 필터 유지":"")
                : row.label||row.period||"선택 행",category:direct?scope.path[0]:null,standard:direct?scope.standard:null});
            td.append(drill);
        }tr.append(td);
    });
    for(const th of head.querySelectorAll("th"))th.removeAttribute("aria-sort");
    const sortIndex=currentColumns.findIndex(column=>column.key===sortKey);if(sortIndex>=0&&head.firstElementChild)head.firstElementChild.children[sortIndex].setAttribute("aria-sort",sortDir==="asc"?"ascending":"descending");
    analyticsSizeColumns(rows,reset);
};
function analyticsSizeColumns(rows=[],reset=false){
    const table=analyticsViewElement("analyticsTable");if(!table)return;
    let group=table.querySelector("colgroup");if(reset||!group){group?.remove();group=document.createElement("colgroup");for(let i=0;i<currentColumns.length+1;i++)group.append(document.createElement("col"));table.prepend(group);}
    const actionWidth=table.querySelector(".period-explore-open")?176:108;
    let minimum=actionWidth;
    currentColumns.forEach((column,index)=>{
        const col=group.children[index];if(!col)return;
        let width=column.key==="rank"?90:column.key==="type"?88:column.key==="period"?140:column.key==="ownerName"?130:analyticsIsNumericColumn(column)?200:column.key==="address"?260:220;
        const label=table.tHead?.rows[0]?.cells[index]?.querySelector(".analytics-column-label");
        if(label&&analyticsIsNumericColumn(column)){
            const context=analyticsSizeColumns.measure||(analyticsSizeColumns.measure=document.createElement("canvas").getContext("2d"));
            const style=getComputedStyle(label);
            // Numeric font variants can make the computed font shorthand empty.
            context.font=`${style.fontStyle} ${style.fontWeight} ${style.fontSize} ${style.fontFamily}`;
            width=Math.max(width,Math.ceil(context.measureText(label.textContent).width)+78);
        }
        if(analyticsIsNumericColumn(column)&&column.key!=="rank")for(const row of rows||[])width=Math.max(width,formatAnalyticsNumber(row[column.key]).length*8+70);
        if(!reset&&col.style.width)width=Math.max(width,parseFloat(col.style.width));
        col.style.width=width+"px";
        col.dataset.columnKey=column.key;minimum+=width;
    });
    if(group.lastElementChild)group.lastElementChild.style.width=actionWidth+"px";
    table.style.setProperty("--analytics-table-min-width",minimum+"px");
}
function analyticsRenderFooter(data){
    const table=analyticsViewElement("analyticsTable");if(!table)return;
    table.tFoot?.remove();if(!data.totals)return;
    const footer=table.createTFoot(),tr=footer.insertRow();
    currentColumns.forEach((column,index)=>{const th=document.createElement("th");th.dataset.columnKey=column.key;th.textContent=column.unit?formatAnalyticsNumber(data.totals.metrics?.[column.key]??data.totals[column.key]??0):index===0?"합계":"";th.className=analyticsColumnClass(column);if(column.unit||column.key==="rank")th.classList.add("text-end");tr.append(th);});
    const th=document.createElement("th");th.className="analytics-action-cell";th.textContent="전체 범위";tr.append(th);
    analyticsSizeColumns([data.totals.metrics||data.totals],false);
}
function analyticsRefreshColumnFonts(){
    if(currentColumns?.length)analyticsSizeColumns([...(analyticsLastData?.rows||[]),analyticsLastData?.totals?.metrics||{}],false);
}
document.fonts?.ready.then(analyticsRefreshColumnFonts);
document.fonts?.addEventListener("loadingdone",analyticsRefreshColumnFonts);
const analyticsBaseContext=renderResultContext;
renderResultContext=function(data){
    analyticsLastData=data;analyticsBaseContext(data);analyticsRenderFooter(data);
    let explore=analyticsViewElement("analyticsPeriodExplore");
    if(!explore){explore=document.createElement("button");explore.id="analyticsPeriodExplore";explore.type="button";explore.className="btn btn-light border mb-2";explore.textContent="대분류·시리즈 상세 비교";analyticsViewElement("analyticsResultContext")?.append(explore);}
    explore.disabled=!appliedRequest;
    const appliedSnapshot=appliedRequest?JSON.parse(JSON.stringify(appliedRequest)):null;
    explore.onclick=()=>{if(appliedSnapshot)PeriodExplore.open({domain:"SALES",source:{query:appliedSnapshot,scope:{mode:"ALL"}},label:"현재 조회 전체"});};

    document.body.classList.toggle("analytics-compact",!!appliedRequest?.compactTable);
    const box=analyticsViewElement("analyticsResultContext");if(box){
        const kinds=["PAID","RETURN","PRODUCTION_REQUEST","COLLECTION"];
        Array.from(box.querySelectorAll(".row>div>div")).forEach((card,index)=>{
            if(index>3)return;card.classList.add("analytics-kpi-action");card.tabIndex=0;card.setAttribute("role","button");card.title="포함된 실제 품목 보기";
            const open=()=>analyticsOpenDetails({mode:"ALL"},kinds[index],["유상 주문","0원 반품용","생산 요청","회수"][index]);
            card.onclick=open;card.onkeydown=event=>{if(event.target===card&&(event.key==="Enter"||event.key===" ")){event.preventDefault();open();}};
            if(index===2){const detail=card.lastElementChild;detail.replaceChildren();for(const [kind,key,label]of[["PRODUCTION_DONE","productionDoneQty","완료"],["PRODUCTION_PENDING","productionPendingQty","대기"]]){const button=document.createElement("button");button.type="button";button.className="analytics-value-button me-2";button.textContent=label+" "+formatAnalyticsNumber(data.totals.metrics[key])+"개";button.onclick=event=>{event.stopPropagation();analyticsOpenDetails({mode:"ALL"},kind,"생산 "+label);};detail.append(button);}}
        });
    }
    const select=analyticsViewElement("analyticsSortKey");if(select){select.replaceChildren();for(const column of currentColumns.filter(c=>c.key!=="rank")){const option=document.createElement("option");option.value=column.key;option.textContent=column.label;select.append(option);}select.value=sortKey;}
    if(analyticsViewElement("analyticsSortDir"))analyticsViewElement("analyticsSortDir").value=sortDir;
};
renderChart=function(chart){
    const canvas=analyticsViewElement("analyticsChart");if(!canvas)return;
    chartInstance?.destroy();chartInstance=null;
    if(!chart?.labels?.length){analyticsViewElement("analyticsGraphNote").textContent="현재 조건에 맞는 그래프 데이터가 없습니다.";return;}
    chartInstance=window.AnalyticsCharts.render(canvas,chart,analyticsViewElement("analyticsChartInner"));
    analyticsViewElement("analyticsGraphNote").textContent=(chart.note||chart.title||"")+" · 단위별 독립 축: "+(chart.unit||"");
};
function analyticsSaveBlob(blob,filename){const url=URL.createObjectURL(blob),link=document.createElement("a");link.href=url;link.download=filename;link.click();setTimeout(()=>URL.revokeObjectURL(url),1000);}
async function analyticsExportCsv(){
    let feedback;
    try{
        const body=buildRequestBodyForExport();if(window.AnalyticsFeedback?.isExporting())return;
        feedback=window.AnalyticsFeedback?.startExport("CSV 파일을 생성하고 있습니다","analyticsCsvBtn",analyticsExportCsv);
        const response=await window.AnalyticsHttp.request("/analytics/api/export/csv",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(body)},"csv");
        if(!response.ok)throw new Error(await responseError(response,"CSV 출력에 실패했습니다."));
        feedback?.update("CSV 다운로드를 준비하고 있습니다","생성된 파일 데이터를 읽고 있습니다.");
        analyticsSaveBlob(await response.blob(),"analytics.csv");feedback?.finish("success","CSV 파일을 생성하여 다운로드를 요청했습니다.");
    }catch(error){feedback?.finish("error",error.message||"CSV 출력에 실패했습니다.");if(!feedback)alert(error.message);}
}
function analyticsExportPng(){try{buildRequestBodyForExport();if(!chartInstance)throw new Error("그래프를 먼저 조회해 주세요.");const link=document.createElement("a");link.download="analytics_chart.png";link.href=chartInstance.toBase64Image("image/png",1);link.click();}catch(error){alert(error.message);}}
function analyticsDateText(date){return `${date.getFullYear()}-${String(date.getMonth()+1).padStart(2,"0")}-${String(date.getDate()).padStart(2,"0")}`;}
function analyticsQuickDate(kind){const today=new Date(),from=new Date(today),to=new Date(today);if(kind==="7D")from.setDate(from.getDate()-6);if(kind==="MONTH")from.setDate(1);if(kind==="LAST_MONTH"){from.setDate(1);from.setMonth(from.getMonth()-1);to.setDate(0);}if(kind==="QUARTER"){from.setDate(1);from.setMonth(Math.floor(from.getMonth()/3)*3);}if(kind==="YEAR"){from.setDate(1);from.setMonth(0);}analyticsViewElement("fromDate").value=analyticsDateText(from);analyticsViewElement("toDate").value=analyticsDateText(to);analyticsRefreshIfLoaded();}
function analyticsCancelPendingDetails(){analyticsDetailsPending=null;analyticsDetailsOpenSequence++;}
function analyticsOpenDetails(scope,kind,title,preparedQuery=null){
    if(!preparedQuery&&!appliedRequest)return;
    const snapshot=JSON.parse(JSON.stringify(preparedQuery||appliedRequest)),openId=++analyticsDetailsOpenSequence;
    if(analyticsDetailsModalPhase==="closing"){analyticsDetailsPending={scope:JSON.parse(JSON.stringify(scope)),kind,title,query:snapshot,id:openId};return;}
    analyticsDetailsPending=null;analyticsDetailsContext={query:{...snapshot,page:0,size:50},scope:JSON.parse(JSON.stringify(scope))};analyticsDetailsBaseScope=JSON.parse(JSON.stringify(scope));analyticsDetailsPage=0;analyticsDetailsTotal=0;analyticsSitesPage=0;
    analyticsViewElement("analyticsDetailsSummary").textContent="";
    analyticsViewElement("analyticsSiteSection").hidden=true;analyticsViewElement("analyticsMethodSummarySection").hidden=true;analyticsViewElement("analyticsSiteDisclosure").open=kind==="SITE_DELIVERY"||kind==="SITE_UNRESOLVED";analyticsViewElement("analyticsHandlerSummarySection").hidden=true;analyticsViewElement("analyticsHandlerSummaryDisclosure").open=false;analyticsViewElement("analyticsHandlerDetailReset").hidden=true;
    analyticsViewElement("analyticsDetailsTitle").textContent=title+" · 상세 품목";
    analyticsViewElement("analyticsDetailKind").value=kind||"ALL";analyticsViewElement("analyticsDetailKeyword").value="";analyticsViewElement("analyticsDetailDay").replaceChildren(new Option("날짜 전체",""));analyticsViewElement("analyticsDetailSort").value="date-desc";
    analyticsDetailsModal?.show();analyticsLoadDetails(0);
}
async function analyticsLoadDetails(pageNumber=0,sitePageNumber=0){
    if(!analyticsDetailsContext)return;
    const sequence=++analyticsDetailsSequence;analyticsDetailsController?.abort();const controller=new AbortController();analyticsDetailsController=controller;
    const [sortKey,sortDir]=analyticsViewElement("analyticsDetailSort").value.split("-");
    const request={...analyticsDetailsContext,page:pageNumber,size:50,sitePage:sitePageNumber,siteSize:10,kind:analyticsViewElement("analyticsDetailKind").value,keyword:analyticsViewElement("analyticsDetailKeyword").value.trim(),day:analyticsViewElement("analyticsDetailDay").value,sortKey,sortDir};
    const feedback=window.AnalyticsFeedback?.start("details",{
        host:"analyticsDetailsLoading",title:analyticsViewElement("analyticsDetailKind").selectedOptions[0].textContent+" 품목을 조회하고 있습니다",
        message:(request.day||"조회 기간 전체")+" · 업체·상품·수량 등 실제 품목을 불러오고 있습니다.",
        onCancel:()=>controller.abort(),onRetry:()=>analyticsLoadDetails(pageNumber)
    });
    analyticsViewElement("analyticsDetailsSummary").textContent=`${request.query.fromDate||"과거 전체"} ~ ${request.query.toDate||"미래 전체"}`;
    analyticsViewElement("analyticsDetailsMessage").textContent="집계에 포함된 실제 품목을 조회하고 있습니다.";
    analyticsViewElement("analyticsHandlerSummarySection").hidden=true;analyticsViewElement("analyticsSiteSection").hidden=true;analyticsViewElement("analyticsMethodSummarySection").hidden=true;
    analyticsViewElement("analyticsHandlerDetailReset").disabled=true;
    const loadingBody=analyticsViewElement("analyticsDetailsBody");loadingBody.replaceChildren();const loadingRow=document.createElement("tr"),loadingCell=document.createElement("td");loadingCell.colSpan=16;loadingCell.className="text-center text-muted p-4";loadingCell.textContent="상세 품목 조회 중…";loadingRow.append(loadingCell);loadingBody.append(loadingRow);loadingBody.setAttribute("aria-busy","true");
    analyticsViewElement("analyticsDetailsPrev").disabled=true;analyticsViewElement("analyticsDetailsNext").disabled=true;
    try{
        const response=await window.AnalyticsHttp.request("/analytics/api/details",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(request),signal:controller.signal});
        if(!response.ok)throw new Error(await responseError(response,"상세 목록을 불러오지 못했습니다."));
        if(sequence!==analyticsDetailsSequence||controller.signal.aborted)return;
        feedback?.update("상세 응답을 읽고 있습니다","날짜별 건수와 실제 품목을 정리하고 있습니다.");
        const data=await window.AnalyticsHttp.json(response);if(sequence!==analyticsDetailsSequence||controller.signal.aborted)return;
        analyticsDetailsPage=data.page;analyticsDetailsTotal=data.totalRows;
        const daySelect=analyticsViewElement("analyticsDetailDay"),selected=request.day;daySelect.replaceChildren(new Option("날짜 전체",""));
        for(const day of data.days||[])daySelect.append(new Option(`${day.date} · ${formatAnalyticsNumber(day.count)}건`,day.date));
        if(selected&&!Array.from(daySelect.options).some(o=>o.value===selected))daySelect.append(new Option(selected+" · 0건",selected));daySelect.value=selected;
        const body=analyticsViewElement("analyticsDetailsBody");body.replaceChildren();body.setAttribute("aria-busy","false");let previousDay=null;
        const dayCounts=new Map((data.days||[]).map(day=>[day.date,day.count]));
        if(!data.rows.length){const tr=document.createElement("tr"),td=document.createElement("td");td.colSpan=16;td.className="text-center text-muted p-4";td.textContent="현재 범위와 조건에 해당하는 실제 품목이 없습니다.";tr.append(td);body.append(tr);}
        for(const row of data.rows){
            if(sortKey==="date"&&row.date!==previousDay){const tr=document.createElement("tr"),td=document.createElement("td");tr.className="analytics-detail-day";td.colSpan=16;td.textContent=`${row.date} · 해당일 전체 ${formatAnalyticsNumber(dayCounts.get(row.date)||0)}건`;tr.append(td);body.append(tr);previousDay=row.date;}
            const tr=document.createElement("tr");
            for(const [key,value]of[["date",row.dateTime],["company",row.companyName],["category",row.type+" · "+row.category],["product",row.series+" / "+row.product],["kind",row.kind],["quantity",formatAnalyticsNumber(row.quantity)],["supplyAmount",formatAnalyticsNumber(row.supplyAmount)],["vatAmount",formatAnalyticsNumber(row.vatAmount)],["amount",formatAnalyticsNumber(row.amount)],["recognizedAmount",formatAnalyticsNumber(row.recognizedAmount)],["pendingAmount",formatAnalyticsNumber(row.pendingAmount)],["status",row.status],["shipping",row.deliveryDate+" · "+row.deliveryAddress],["deliveryHandler",row.deliveryHandler],["taskId",row.taskId==null?"—":formatAnalyticsNumber(row.taskId)],["id",formatAnalyticsNumber(row.orderId)]]){
                const td=document.createElement("td");if(key==="kind"){const badge=document.createElement("span");badge.className="analytics-kind-badge analytics-kind-"+row.kindCode;badge.textContent=value;td.append(badge);}else td.textContent=value;
                if(key==="shipping"&&row.siteIssue){const issue=document.createElement("small");issue.className="analytics-site-issue";issue.textContent=row.siteIssue;td.append(issue);}
                if(key==="company"&&row.companyId!=null)td.title="업체번호 "+row.companyId;
                if(key==="product"&&(row.color||row.size||row.deliveryMethod)){const detail=document.createElement("small");detail.className="d-block text-muted mt-1";detail.textContent=[row.color,row.size,row.deliveryMethod].filter(Boolean).join(" · ");td.append(detail);}
                if(["quantity","supplyAmount","vatAmount","amount","recognizedAmount","pendingAmount","taskId","id"].includes(key)){td.className="text-end analytics-detail-number";td.dataset.columnKey=key;if(Number(row[key])<0)td.classList.add("analytics-negative");}tr.append(td);
            }body.append(tr);
        }
        analyticsViewElement("analyticsDetailsSummary").textContent=`${request.query.fromDate||"과거 전체"} ~ ${request.query.toDate||"미래 전체"} · 현장 ${formatAnalyticsNumber(data.totals.siteDeliveryCount)}건 · 주문 ${formatAnalyticsNumber(data.totalRows)}건 · Task ${formatAnalyticsNumber(data.totals.taskGroupCount)}건 · 순수량 ${formatAnalyticsNumber(data.totals.qty)}개 · 공급가액 ${formatAnalyticsNumber(data.totals.supplyIncludingPending)}원 · 부가세 ${formatAnalyticsNumber(data.totals.vatIncludingPending)}원 · 대기 포함 금액 ${formatAnalyticsNumber(data.totals.salesIncludingPending)}원 · 일반 매출 ${formatAnalyticsNumber(data.totals.sales)}원 · 생산대기 금액 ${formatAnalyticsNumber(data.totals.pendingSales)}원`;
        analyticsRenderSitePage(data.sites);analyticsRenderMethodSummary(data.methods||[]);analyticsRenderHandlerSummary(data.handlers||[]);
        analyticsViewElement("analyticsDetailsMessage").textContent=(data.totalRows===0&&request.kind==="SITE_UNRESOLVED"?"현재 상세 조건에는 현장 집계 확인필요 주문이 없습니다.":data.totalRows===0&&request.kind==="SITE_DELIVERY"&&!analyticsDetailsContext.scope.siteKey?"현재 상세 조건에는 현장배송 주문이 없습니다. 다른 수단의 주문은 유형을 ‘현재 범위 전체’로 바꾸어 배송수단별 내역에서 확인해 주세요.":analyticsDetailsContext.scope.siteKey&&data.totalRows===0?"선택한 현장에 현재 조건의 주문이 없습니다. 출고일·주소·수단·담당자가 바뀌면 현장 묶음도 바뀔 수 있으므로 처음 범위로 돌아가 다시 확인해 주세요.":"현장건수는 출고일·실제 배송지·수단·담당자가 같은 현장배송 주문을 묶은 수입니다. 아래 주문·상태·수량은 현재 상세 필터 범위이며, 다른 배송수단은 주문건수로 구분합니다.");
        analyticsViewElement("analyticsDetailsPage").textContent=data.totalRows?`${data.page+1} / ${Math.ceil(data.totalRows/data.size)}페이지` : "0건";
        analyticsViewElement("analyticsDetailsPrev").disabled=data.page===0;analyticsViewElement("analyticsDetailsNext").disabled=(data.page+1)*data.size>=data.totalRows;
        feedback?.finish("success",data.totalRows?`${formatAnalyticsNumber(data.totalRows)}건 중 ${formatAnalyticsNumber(data.rows.length)}건을 표시했습니다.`:"현재 조건에 맞는 품목이 없습니다.");
    }catch(error){
        if(sequence===analyticsDetailsSequence){
            const canceled=error.name==="AbortError";
            feedback?.finish(canceled?"canceled":"error",canceled?"상세 조회 대기를 중단했습니다. 다시 시도할 수 있습니다.":error.message||"상세 목록을 불러오지 못했습니다.");
            analyticsViewElement("analyticsDetailsMessage").textContent=canceled?"조회 대기가 중단되었습니다.":error.message;
            loadingCell.textContent=canceled?"다시 시도를 누르거나 조건을 바꾸어 조회해 주세요.":"상세 목록을 불러오지 못했습니다. 다시 시도를 누르거나 조건을 바꾸어 주세요.";loadingBody.replaceChildren(loadingRow);
            analyticsViewElement("analyticsDetailsPrev").disabled=true;analyticsViewElement("analyticsDetailsNext").disabled=true;
        }
    }finally{
        if(sequence===analyticsDetailsSequence){
            if(controller.signal.aborted){feedback?.finish("canceled","상세 조회 대기를 중단했습니다. 다시 시도할 수 있습니다.");loadingCell.textContent="다시 시도를 누르거나 조건을 바꾸어 조회해 주세요.";loadingBody.replaceChildren(loadingRow);}
            loadingBody.setAttribute("aria-busy","false");analyticsDetailsController=null;analyticsViewElement("analyticsHandlerDetailReset").disabled=false;
        }
    }
}
document.addEventListener("DOMContentLoaded",()=>{
    const primary=analyticsViewElement("analyticsChartMetric");for(const [code,metric]of Object.entries(analyticsMetricDefinitions)){const option=document.createElement("option");option.value=code;option.textContent=metric.label+" ("+metric.unit+")";primary.append(option);}
    analyticsRefreshCompare();
    for(const node of document.querySelectorAll("[data-date-range]"))node.onclick=()=>analyticsQuickDate(node.dataset.dateRange);
    analyticsQuickDate("MONTH");
    for(const id of ["analyticsChartType","analyticsChartLimit","analyticsChartSortDir","analyticsPageSize","analyticsCompact"])analyticsViewElement(id).onchange=()=>{document.body.classList.toggle("analytics-compact",analyticsViewElement("analyticsCompact").checked);analyticsRefreshIfLoaded();};
    primary.onchange=()=>{analyticsRefreshCompare();analyticsRefreshIfLoaded();};
    analyticsViewElement("analyticsTimeGrouping").onchange=()=>{
        const trend=analyticsViewElement("analyticsTimeGrouping").value!=="NONE";sortKey="";sortDir=trend?"asc":"desc";
        analyticsViewElement("analyticsChartType").value=trend?"LINE":yPrimary==="COMPANY"?"HORIZONTAL":"BAR";
        analyticsViewElement("analyticsChartLimit").value=trend?"0":"10";analyticsViewElement("analyticsChartSortDir").disabled=trend;
        analyticsViewElement("analyticsChartLimit").querySelector('[value="0"]').disabled=!trend;renderAxisUI();analyticsRefreshIfLoaded();
    };
    analyticsViewElement("analyticsChartLimit").querySelector('[value="0"]').disabled=true;
    analyticsViewElement("analyticsSortKey").onchange=()=>{sortKey=analyticsViewElement("analyticsSortKey").value;analyticsRefreshIfLoaded();};
    analyticsViewElement("analyticsSortDir").onchange=()=>{sortDir=analyticsViewElement("analyticsSortDir").value;analyticsRefreshIfLoaded();};
    analyticsViewElement("analyticsKeyword").onkeydown=event=>{if(event.key==="Enter"){event.preventDefault();queryAndRender(true);}};
    analyticsViewElement("analyticsCsvBtn").onclick=analyticsExportCsv;analyticsViewElement("analyticsPngBtn").onclick=analyticsExportPng;
    const modalElement=analyticsViewElement("analyticsDetailsModal");analyticsDetailsModal=new bootstrap.Modal(modalElement);
    modalElement.addEventListener("show.bs.modal",()=>{analyticsDetailsModalPhase="opening";});
    modalElement.addEventListener("shown.bs.modal",()=>{analyticsDetailsModalPhase="shown";});
    modalElement.addEventListener("hide.bs.modal",()=>{analyticsDetailsModalPhase="closing";});
    modalElement.addEventListener("hidden.bs.modal",()=>{clearTimeout(analyticsDetailsDebounce);analyticsDetailsController?.abort();analyticsDetailsController=null;analyticsDetailsContext=null;analyticsDetailsSequence++;window.AnalyticsFeedback?.clear("details");analyticsDetailsModalPhase="hidden";const pending=analyticsDetailsPending;analyticsDetailsPending=null;if(pending)requestAnimationFrame(()=>{if(pending.id===analyticsDetailsOpenSequence)analyticsOpenDetails(pending.scope,pending.kind,pending.title,pending.query);});});
    for(const id of ["analyticsDetailKind","analyticsDetailDay","analyticsDetailSort"])analyticsViewElement(id).onchange=()=>analyticsLoadDetails(0);
    analyticsViewElement("analyticsDetailKeyword").oninput=()=>{clearTimeout(analyticsDetailsDebounce);analyticsDetailsDebounce=setTimeout(()=>analyticsLoadDetails(0),300);};
    analyticsViewElement("analyticsSitePrev").onclick=()=>analyticsLoadDetails(analyticsDetailsPage,Math.max(0,analyticsSitesPage-1));analyticsViewElement("analyticsSiteNext").onclick=()=>analyticsLoadDetails(analyticsDetailsPage,analyticsSitesPage+1);
    analyticsViewElement("analyticsDetailsPrev").onclick=()=>analyticsLoadDetails(Math.max(0,analyticsDetailsPage-1));analyticsViewElement("analyticsDetailsNext").onclick=()=>analyticsLoadDetails(analyticsDetailsPage+1);
});

function analyticsNarrowDetails(patch){
    analyticsDetailsContext.scope={...analyticsDetailsContext.scope,...patch};analyticsLoadDetails(0);
}
function analyticsDetailCell(tr,text,number=false){const td=document.createElement("td");td.textContent=text;td.className=number?"text-end":"";tr.append(td);return td;}
function analyticsDetailAction(tr,label,action){const td=document.createElement("td"),button=document.createElement("button");button.type="button";button.className="btn btn-sm btn-light border";button.textContent="상세보기";button.setAttribute("aria-label",label);button.onclick=action;td.append(button);tr.append(td);}
function analyticsRenderMethodSummary(methods){
    const body=analyticsViewElement("analyticsMethodSummaryBody");body.replaceChildren();analyticsViewElement("analyticsMethodSummarySection").hidden=!methods.length;
    for(const method of methods){const tr=document.createElement("tr");analyticsDetailCell(tr,method.name);analyticsDetailCell(tr,method.site?formatAnalyticsNumber(method.metrics.siteDeliveryCount):"—",true);analyticsDetailCell(tr,formatAnalyticsNumber(method.metrics.taskCount),true);analyticsDetailCell(tr,formatAnalyticsNumber(method.metrics.qty),true);analyticsDetailAction(tr,method.name+" 주문 상세보기",()=>analyticsNarrowDetails({deliveryMethod:method.key}));body.append(tr);}
}
function analyticsRenderSitePage(sites){
    const body=analyticsViewElement("analyticsSiteBody");body.replaceChildren();const known=sites?.totalRows||0,unknown=sites?.unresolvedOrderCount||0;analyticsViewElement("analyticsSiteSection").hidden=!known&&!unknown;
    analyticsSitesPage=sites?.page||0;analyticsViewElement("analyticsSiteCount").textContent="· "+formatAnalyticsNumber(known)+"건";
    const issue=analyticsViewElement("analyticsSiteIssues");issue.hidden=!unknown;issue.replaceChildren();if(unknown){const text=document.createElement("span");text.textContent="현장 묶음 확인이 필요한 주문 "+formatAnalyticsNumber(unknown)+"건은 현장건수에서 제외하고 주문건수·수량에는 포함했습니다. ";const button=document.createElement("button");button.type="button";button.className="analytics-value-button";button.textContent="부족한 정보 확인";button.onclick=()=>{analyticsViewElement("analyticsDetailKind").value="SITE_UNRESOLVED";analyticsLoadDetails(0);};issue.append(text,button);}
    for(const site of sites?.rows||[]){const tr=document.createElement("tr");analyticsDetailCell(tr,site.date);const address=analyticsDetailCell(tr,site.address);address.title=site.companies;const note=document.createElement("small");note.className="d-block text-muted mt-1";note.textContent=site.companies;address.append(note);analyticsDetailCell(tr,site.method+" · "+site.handler);analyticsDetailCell(tr,formatAnalyticsNumber(site.orderCount),true);analyticsDetailCell(tr,formatAnalyticsNumber(site.quantity),true);analyticsDetailCell(tr,site.completedOrderCount===site.orderCount?"조회 주문 전체 완료":site.completedOrderCount?"일부 완료 ("+formatAnalyticsNumber(site.completedOrderCount)+"/"+formatAnalyticsNumber(site.orderCount)+")":"미완료");analyticsDetailAction(tr,site.date+" "+site.address+" 현장 주문 보기",()=>analyticsNarrowDetails({siteKey:site.key}));body.append(tr);}
    if(!sites?.rows?.length){const tr=document.createElement("tr"),td=analyticsDetailCell(tr,"현재 범위에서 확인 가능한 현장 묶음이 없습니다.");td.colSpan=7;body.append(tr);}
    analyticsViewElement("analyticsSitePage").textContent=known?formatAnalyticsNumber(analyticsSitesPage+1)+" / "+formatAnalyticsNumber(Math.ceil(known/sites.size))+"페이지 · 총 "+formatAnalyticsNumber(known)+"현장":"0현장";
    analyticsViewElement("analyticsSitePrev").disabled=!analyticsSitesPage;analyticsViewElement("analyticsSiteNext").disabled=!known||(analyticsSitesPage+1)*sites.size>=known;
}
function analyticsRenderHandlerSummary(handlers){
    const section=analyticsViewElement("analyticsHandlerSummarySection"),body=analyticsViewElement("analyticsHandlerSummaryBody");body.replaceChildren();section.hidden=!handlers.length;
    analyticsViewElement("analyticsHandlerSummaryCount").textContent="· "+formatAnalyticsNumber(handlers.length)+"명/미지정 그룹";
    for(const handler of handlers){const tr=document.createElement("tr");analyticsDetailCell(tr,handler.name);for(const key of ["siteDeliveryCount","taskCount","qty"])analyticsDetailCell(tr,formatAnalyticsNumber(handler.metrics[key]),true);analyticsDetailAction(tr,handler.name+" 배송 주문 보기",()=>analyticsNarrowDetails({deliveryHandler:handler.key}));body.append(tr);}
    analyticsViewElement("analyticsHandlerDetailReset").hidden=JSON.stringify(analyticsDetailsContext?.scope)===JSON.stringify(analyticsDetailsBaseScope);
}
function analyticsDeliveryMetrics(){
    xMetrics=["SITE_DELIVERY_COUNT","TASK_COUNT","QTY"];sortKey="siteDeliveryCount";renderAxisUI();analyticsViewElement("analyticsChartMetric").value="SITE_DELIVERY_COUNT";analyticsRefreshCompare();for(const input of document.querySelectorAll("[data-chart-compare]"))input.checked=["TASK_COUNT","QTY"].includes(input.dataset.chartCompare);analyticsSyncCompareLimit();
}
function analyticsSyncDelivery() {
    const view=analyticsViewElement("analyticsDeliveryView");if(!view)return;view.disabled=!yPrimary;
    const active=view.value!=="NONE",handler=view.value==="HANDLER"||analyticsViewElement("analyticsDeliveryHandler").value!=="ALL";
    for(const option of analyticsViewElement("analyticsDeliveryMethod").options)option.disabled=handler&&option.value!=="ALL"&&option.dataset.handled!=="true";
    analyticsViewElement("analyticsDeliveryPreset").disabled=!yPrimary;
    analyticsViewElement("analyticsHandlerDetailReset").onclick=()=>{if(analyticsDetailsContext){analyticsDetailsContext.scope=JSON.parse(JSON.stringify(analyticsDetailsBaseScope));analyticsLoadDetails(0);}};
    for(const id of ["analyticsTimeGrouping","btnAddDimStandard","btnAddDimNonStandard","standardLevelSelect","nonStandardLevelSelect"]){const node=analyticsViewElement(id);if(node)node.disabled=active||(id.startsWith("btnAddDim")&&yPrimary!=="PRODUCT");}
    for(const node of document.querySelectorAll("#xAxisBox [data-dimension] button, [data-dimension] button"))node.disabled=active;
    analyticsViewElement("analyticsDeliveryHelp").textContent=handler?"직배송·현장배송 대상의 현재 담당자별 현장건수·주문건수·순수량을 봅니다. 현장건수는 현장배송만 출고일·주소·수단·담당자로 묶으며, 직배송은 주문건수에 포함합니다.":"기본 표에는 현장건수·주문건수·순수량을 함께 표시합니다. 배송수단별 집계와 개별 현장의 주문은 상세팝업에서 확인합니다. 배송수단 필터는 전체 조회 대상을 좁히는 선택 조건입니다.";
}
document.addEventListener("DOMContentLoaded",()=>{
    let regularView=null;
    const presentationIds=["analyticsTimeGrouping","analyticsChartType","analyticsChartLimit","analyticsChartSortDir","analyticsChartMetric"];
    analyticsViewElement("analyticsDeliveryView").onchange=()=>{
        if(analyticsViewElement("analyticsDeliveryView").value!=="NONE"){
            if(!regularView) regularView={metrics:[...xMetrics],selected:analyticsChartCodes(),sortKey,sortDir,primary:yPrimary,
                fields:Object.fromEntries(presentationIds.map(id=>[id,analyticsViewElement(id).value])),
                method:analyticsViewElement("analyticsDeliveryMethod").value};
            analyticsViewElement("analyticsTimeGrouping").value="NONE";analyticsViewElement("analyticsChartSortDir").disabled=false;
            analyticsViewElement("analyticsChartLimit").querySelector('[value="0"]').disabled=true;if(analyticsViewElement("analyticsChartLimit").value==="0")analyticsViewElement("analyticsChartLimit").value="10";
            // Delivery reports use category levels in the request only. Keep user settings.
        } else if(regularView) {
            const saved=regularView;regularView=null;
            xMetrics=[...saved.metrics];
            for(const id of presentationIds)if(id!=="analyticsChartMetric")analyticsViewElement(id).value=saved.fields[id];
            const trend=saved.fields.analyticsTimeGrouping!=="NONE";
            analyticsViewElement("analyticsChartSortDir").disabled=trend;
            analyticsViewElement("analyticsChartLimit").querySelector('[value="0"]').disabled=!trend;
            analyticsSyncDelivery();
            const method=analyticsViewElement("analyticsDeliveryMethod");
            if(method.value==="ALL" && [...method.options].some(o=>o.value===saved.method && !o.disabled))method.value=saved.method;
            renderAxisUI();
            analyticsViewElement("analyticsChartMetric").value=saved.fields.analyticsChartMetric;
            analyticsRefreshCompare();
            for(const cb of document.querySelectorAll("[data-chart-compare]"))cb.checked=saved.selected.includes(cb.dataset.chartCompare);
            analyticsSyncCompareLimit();
            sortKey=yPrimary===saved.primary?saved.sortKey:"";sortDir=saved.sortDir;
            analyticsViewElement("analyticsSortDir").value=sortDir;
            page=0;analyticsRefreshIfLoaded();return;
        }
        if(analyticsViewElement("analyticsDeliveryView").value==="HANDLER") {const method=analyticsViewElement("analyticsDeliveryMethod");if(method.selectedOptions[0]?.dataset.handled!=="true")method.value="ALL";}
        sortKey="";renderAxisUI();if(analyticsViewElement("analyticsDeliveryView").value!=="NONE")analyticsDeliveryMetrics();analyticsRefreshCompare();analyticsRefreshIfLoaded();
    };
    analyticsViewElement("analyticsDeliveryMethod").onchange=analyticsRefreshIfLoaded;
    analyticsViewElement("analyticsDeliveryHandler").onchange=()=>{analyticsSyncDelivery();const method=analyticsViewElement("analyticsDeliveryMethod");if(method.selectedOptions[0]?.disabled)method.value="ALL";analyticsRefreshIfLoaded();};
    analyticsViewElement("analyticsDeliveryPreset").onclick=()=>{analyticsDeliveryMetrics();analyticsRefreshIfLoaded();};
    window.AnalyticsHttp.request("/analytics/api/delivery-handlers").then(async r=>{if(!r.ok||r.redirected)throw new Error();for(const h of await window.AnalyticsHttp.json(r))analyticsViewElement("analyticsDeliveryHandler").append(new Option(h.label,h.value));}).catch(()=>{const notice=analyticsViewElement("analyticsHandlerOptionsMessage");notice.hidden=false;notice.textContent="담당자 목록을 불러오지 못했습니다. 전체·미지정 조회 및 담당자별 결과는 이용할 수 있습니다. 새로고침 후 다시 확인해 주세요.";});
    window.AnalyticsHttp.request("/analytics/api/delivery-methods").then(async r=>{if(!r.ok)throw new Error("배송수단 목록 조회 실패");for(const d of await window.AnalyticsHttp.json(r)){const option=new Option(d.label,d.value);option.dataset.handled=String(d.handled==="true");analyticsViewElement("analyticsDeliveryMethod").append(option);}analyticsSyncDelivery();})
        .catch(()=>{analyticsViewElement("analyticsDeliveryHelp").textContent="배송수단 목록을 불러오지 못했습니다. 전체·미지정 조회는 가능하며 새로고침 후 다시 확인해 주세요.";});
    analyticsSyncDelivery();
});

window.AnalyticsGuide.registerMetrics("sales",analyticsMetricDefinitions);
