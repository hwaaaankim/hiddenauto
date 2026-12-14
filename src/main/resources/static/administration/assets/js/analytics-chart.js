"use strict";
window.AnalyticsCharts = {
    render(canvas, chart, container) {
        if (!chart?.labels?.length) return null;
        if((chart.labels.length>50||(chart.series?.length||0)>8)&&!chart.windowed&&container){
            const nav=document.createElement('div');nav.className='analytics-chart-pages';nav.style.cssText='display:flex;flex-wrap:wrap;gap:10px;align-items:center;margin:10px 0';
            const button=text=>{const n=document.createElement('button');n.type='button';n.className='btn btn-light border';n.textContent=text;nav.append(n);return n;};
            const prev=button('이전 그래프'),label=document.createElement('span');label.setAttribute('role','status');nav.append(label);const next=button('다음 그래프'),seriesPrev=button('이전 지표'),seriesNext=button('다음 지표');container.parentElement.before(nav);
            const source=chart.series?.length?chart.series:[{label:chart.title,unit:chart.unit,values:chart.values}];
            const limits=source.reduce((out,s)=>{const key=s.unit||chart.unit,range=out[key]||(out[key]=[0,0]);for(const v of s.values)if(v!=null){range[0]=Math.min(range[0],v);range[1]=Math.max(range[1],v);}return out;},{});
            let page=0,seriesPage=0,current=null;
            const update=()=>{current?.destroy();const start=page*50,end=Math.min(start+50,chart.labels.length),si=seriesPage*8,se=Math.min(si+8,source.length);current=window.AnalyticsCharts.render(canvas,{...chart,windowed:true,labels:chart.labels.slice(start,end),values:chart.values?.slice(start,end),series:source.slice(si,se).map(s=>({...s,values:s.values.slice(start,end)})),axisLimits:limits},container);prev.disabled=page===0;next.disabled=end===chart.labels.length;seriesPrev.disabled=seriesPage===0;seriesNext.disabled=se===source.length;seriesPrev.hidden=seriesNext.hidden=source.length<=8;label.textContent=`${start+1}~${end} / ${chart.labels.length}개 · 지표 ${si+1}~${se} / ${source.length}개 · PNG는 현재 구간, 엑셀·보고서는 선택 전체`;container.parentElement.scrollLeft=0;};
            prev.onclick=()=>{page--;update();};next.onclick=()=>{page++;update();};seriesPrev.onclick=()=>{seriesPage--;update();};seriesNext.onclick=()=>{seriesPage++;update();};update();
            return {destroy(){current?.destroy();nav.remove();},toBase64Image(...args){return current?.toBase64Image(...args);},resize(){current?.resize();}};
        }
        const series=chart.series?.length?chart.series:[{label:chart.title,unit:chart.unit,color:"#2563eb",values:chart.values}];
        const units=[...new Set(series.map(s=>s.unit||chart.unit))], mixed=units.length>1;
        const horizontal=chart.type==="horizontal", line=chart.type==="line";
        if(container)container.style.height=(horizontal?Math.max(340,chart.labels.length*Math.max(36,series.length*7)+130):420+Math.max(0,series.length-4)*18)+"px";
        if(container){container.style.minWidth=horizontal?"600px":Math.max(600,chart.labels.length*Math.max(64,series.length*18))+"px";}
        const axes={};
        units.forEach((unit,index)=>{axes["value"+index]={axis:horizontal?"x":"y",position:horizontal?(index===0?"bottom":"top"):(index===0?"left":"right"),beginAtZero:true,stacked:!!chart.stacked,
            title:{display:true,text:unit+" 축 · "+(series.filter(s=>(s.unit||chart.unit)===unit).length>2?series.filter(s=>(s.unit||chart.unit)===unit).length+"개 지표":series.filter(s=>(s.unit||chart.unit)===unit).map(s=>s.label).join(" / "))},
            grid:{drawOnChartArea:index===0,color:"#e2e8f0"},ticks:{precision:0,callback:v=>new Intl.NumberFormat("ko-KR").format(v)}};});
        if(chart.axisLimits&&!chart.stacked)units.forEach((unit,index)=>{const limits=chart.axisLimits[unit];if(limits){axes['value'+index].min=limits[0];axes['value'+index].max=limits[1]===limits[0]?limits[0]+1:limits[1];}});
        axes.category={axis:horizontal?"y":"x",type:"category",stacked:!!chart.stacked,grid:{display:false},ticks:{autoSkip:!horizontal,maxRotation:40,callback:function(value){const label=String(this.getLabelForValue(value)),characters=Array.from(label),limit=horizontal?22:14;return characters.length>limit?characters.slice(0,limit-1).join("")+"…":label;}}};
        const white={id:"analyticsWhite",beforeDraw(c){c.ctx.save();c.ctx.globalCompositeOperation="destination-over";c.ctx.fillStyle="#fff";c.ctx.fillRect(0,0,c.width,c.height);c.ctx.restore();}};
        return new Chart(canvas,{type:line?"line":"bar",data:{labels:chart.labels,datasets:series.map((s,index)=>{
            const unit=s.unit||chart.unit,axis="value"+units.indexOf(unit),asLine=line||(!horizontal&&mixed&&units.includes("원")&&unit!=="원");
            return {label:s.label+" ("+unit+")",data:s.values,type:asLine?"line":"bar",unit,borderColor:s.color,backgroundColor:s.color,borderWidth:asLine?2:0,borderDash:asLine&&index>=4?[6,3]:[],pointStyle:["circle","rect","triangle","rectRot"][index%4],
                xAxisID:horizontal?axis:"category",yAxisID:horizontal?"category":axis,pointRadius:chart.labels.length>60?0:3,pointHitRadius:8,tension:0,fill:false,order:asLine?0:1};
        })},plugins:[white],options:{indexAxis:horizontal?"y":"x",responsive:true,maintainAspectRatio:false,animation:false,interaction:{mode:"index",axis:horizontal?"y":"x",intersect:false},scales:axes,
            plugins:{legend:{display:series.length>1,position:"bottom"},tooltip:{callbacks:{label:c=>c.dataset.label+": "+new Intl.NumberFormat("ko-KR").format(c.raw),footer:()=>mixed?"단위별 독립 축":chart.stacked?"배송수단별 구성 (저장된 부호 유지)":""}}}}});
    }
};
