"use strict";
(function(global){
    const entries=new Set();
    let nextId=0,frame=0;
    function schedule(){if(!frame)frame=requestAnimationFrame(refresh);}
    function refresh(){
        frame=0;
        const header=document.getElementById("page-topbar");
        const top=header&&getComputedStyle(header).position==="fixed"?Math.max(0,header.getBoundingClientRect().bottom)+8:0;
        for(const entry of entries){
            const {viewport,table,shell,bar,rail,spacer}=entry;
            if(!viewport.isConnected){entry.resize?.disconnect();entry.mutation.disconnect();entries.delete(entry);continue;}
            if(!viewport.clientWidth||!table.getClientRects().length)continue;
            const maximum=Math.max(0,viewport.scrollWidth-viewport.clientWidth),overflow=maximum>1;
            shell.style.setProperty("--analytics-table-sticky-top",viewport.closest(".modal-body")?"0px":top+"px");
            if(bar.hidden===overflow)bar.hidden=!overflow;
            viewport.tabIndex=overflow?0:entry.tabIndex;
            if(!overflow){entry.position=0;continue;}
            // The body may have a vertical scrollbar; equal ranges keep both ends aligned.
            const width=rail.clientWidth+maximum;
            if(spacer.style.width!==width+"px")spacer.style.width=width+"px";
            entry.position=Math.min(entry.position,maximum);
            for(const node of [viewport,rail])if(Math.abs(node.scrollLeft-entry.position)>.5)node.scrollLeft=entry.position;
        }
    }
    function attach(viewport){
        if(viewport.dataset.analyticsScrollReady)return;
        const table=viewport.querySelector("table");if(!table)return;
        viewport.dataset.analyticsScrollReady="true";
        if(!viewport.id)viewport.id="analyticsTableViewport"+(++nextId);
        const label=viewport.dataset.analyticsScroll||"분석 표";
        const shell=document.createElement("div"),bar=document.createElement("div"),caption=document.createElement("div"),name=document.createElement("span"),hint=document.createElement("span"),rail=document.createElement("div"),spacer=document.createElement("div");
        shell.className="analytics-scroll-shell";bar.className="analytics-scroll-top";bar.hidden=true;
        caption.className="analytics-scroll-caption";name.textContent="표 좌우 이동";hint.textContent="위·아래 스크롤 연동";caption.append(name,hint);
        rail.className="analytics-scroll-rail";rail.tabIndex=0;rail.setAttribute("role","region");rail.setAttribute("aria-label",label+" 상단 가로 스크롤. 좌우 방향키 또는 Home·End로 이동합니다.");rail.setAttribute("aria-controls",viewport.id);
        spacer.className="analytics-scroll-spacer";spacer.setAttribute("aria-hidden","true");rail.append(spacer);bar.append(caption,rail);
        viewport.before(shell);shell.append(bar,viewport);
        if(!viewport.hasAttribute("aria-label"))viewport.setAttribute("aria-label",label+" 가로 스크롤");
        if(!viewport.hasAttribute("role"))viewport.setAttribute("role","region");
        const entry={viewport,table,shell,bar,rail,spacer,position:viewport.scrollLeft,tabIndex:viewport.tabIndex};entries.add(entry);
        const sync=source=>{
            if(!viewport.clientWidth||bar.hidden)return;
            entry.position=source.scrollLeft;
            const target=source===rail?viewport:rail;
            if(Math.abs(target.scrollLeft-entry.position)>.5)target.scrollLeft=entry.position;
        };
        viewport.addEventListener("scroll",()=>sync(viewport),{passive:true});rail.addEventListener("scroll",()=>sync(rail),{passive:true});
        rail.addEventListener("keydown",event=>{
            if(event.altKey||event.ctrlKey||event.metaKey)return;
            const maximum=Math.max(0,viewport.scrollWidth-viewport.clientWidth);
            const positions={ArrowLeft:viewport.scrollLeft-80,ArrowRight:viewport.scrollLeft+80,Home:0,End:maximum};
            if(!(event.key in positions))return;
            event.preventDefault();rail.scrollLeft=Math.max(0,Math.min(positions[event.key],maximum));sync(rail);
        });
        if(global.ResizeObserver){entry.resize=new ResizeObserver(schedule);entry.resize.observe(viewport);entry.resize.observe(table);}
        entry.mutation=new MutationObserver(schedule);entry.mutation.observe(table,{childList:true,subtree:true,characterData:true,attributes:true,attributeFilter:["style","class"]});
    }
    function initialize(){
        document.querySelectorAll("[data-analytics-scroll]").forEach(attach);
        const header=document.getElementById("page-topbar");if(header&&global.ResizeObserver)new ResizeObserver(schedule).observe(header);
        global.addEventListener("resize",schedule,{passive:true});document.addEventListener("toggle",schedule,true);document.addEventListener("shown.bs.modal",schedule);document.fonts?.ready.then(schedule);schedule();
    }
    global.AnalyticsTableScroll={refresh:schedule};
    if(document.readyState==="loading")document.addEventListener("DOMContentLoaded",initialize,{once:true});else initialize();
})(window);
