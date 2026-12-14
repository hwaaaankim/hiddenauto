(function(){
 'use strict';
 window.ExploreDownloads={attach(dialog,parent,domain,current){
  const status=document.createElement('p');status.setAttribute('role','status');status.className='explore-export-status';parent.after(status);
  const buttons=[];let active=null,closed=false;
  for(const [kind,label]of [['excel','전체 비교표 엑셀'],['report','분할 보고서 다운로드']]){
   const button=document.createElement('button');button.type='button';button.textContent=label;parent.append(button);buttons.push(button);
   button.onclick=async()=>{
    const item=current();if(!item?.result?.exportToken){status.textContent='상세 결과를 다시 조회한 뒤 다운로드해 주세요.';return;}
    active?.abort();const controller=new AbortController();active=controller;buttons.forEach(b=>b.disabled=true);status.textContent='조회된 전체 결과로 '+(kind==='excel'?'엑셀':'분할 보고서')+'를 만들고 있습니다…';
    const timeout=setTimeout(()=>controller.abort(),120000);
    try{
     const token=document.querySelector('meta[name="_csrf"]')?.content,header=document.querySelector('meta[name="_csrf_header"]')?.content||'X-CSRF-TOKEN';
     const api=(domain==='SALES'?'/analytics':'/as-analytics')+'/explore-export/'+encodeURIComponent(item.result.exportToken)+'/'+kind+'?metric='+Math.max(0,item.metric||0);
     const response=await AnalyticsHttp.request(api,{method:'POST',headers:token?{[header]:token}:{},signal:controller.signal},kind==='excel'?'excel':'report');
     const blob=kind==='report'?new Blob([await AnalyticsHttp.report(response,'explore')],{type:'text/html;charset=utf-8'}):await response.blob();if(closed)return;
     const url=URL.createObjectURL(blob),a=document.createElement('a');a.href=url;a.download=domain.toLowerCase()+'-details-'+(kind==='excel'?'all.xlsx':'report.html');a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);
     status.textContent=kind==='excel'?'전체 대상의 엑셀을 저장했습니다. 많은 행·지표는 시트로 나뉩니다.':'전체 대상의 보고서를 저장했습니다. 파일을 열고 인쇄/PDF 저장하면 여러 페이지로 출력됩니다.';
    }catch(error){if(!closed)status.textContent=error.name==='AbortError'?'다운로드가 지연되었습니다. 다시 시도해 주세요.':error.message;}
    finally{clearTimeout(timeout);if(active===controller){active=null;buttons.forEach(b=>b.disabled=false);}}
   };
  }
  dialog.addEventListener('close',()=>{closed=true;active?.abort();},{once:true});
  return {busy(value){buttons.forEach(b=>b.disabled=value||!!active);}};
 }};
})();
