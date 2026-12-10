(function (D) {
  'use strict';
  const $=s=>document.querySelector(s), container=$('#graph'), frameToken=new URLSearchParams(location.search).get('channel');
  const post=(type,data={})=>parent.postMessage({app:'hiddenbath-diagram',channel:frameToken,type,...data},location.origin);
  let opts,config,answers,fields,layout,graph,board,selected=null,history=[],cursor=-1,loading=false,tool=null,emptyRegions=[],measurementCache=null,exactMove=false,lastReport=null,resizeWarning='';
  const clean=n=>Math.abs(n)<1e-8?0:Math.round(n*1e6)/1e6;
  const fmt=n=>typeof n==='number'?String(clean(n)):String(n??'—');
  const editable=()=>!opts?.readOnly;
  const cellKey=cell=>cell?.pdItem?.id||cell?.pdId;
  const selectionKeys=()=>graph.getSelectionCells().map(cellKey);
  const coordinate=g=>({x:clean(g.x+g.width/2-layout.width/2),y:clean(layout.height/2-g.y-g.height/2)});
  let noticeTimer=0,noticeHideTimer=0,fitFrame=0,viewPending=false,autoFit=true;
  function notice(message,timeout=4000){
    clearTimeout(noticeTimer);clearTimeout(noticeHideTimer);
    const node=$('#interaction-notice'),guide=$('#step-guide');
    node.classList.remove('pd-notice-leaving');
    $('#notice-text').textContent=message||'';node.hidden=!message;
    guide.hidden=!!message;
    if(message&&timeout)noticeTimer=setTimeout(()=>{
      node.classList.add('pd-notice-leaving');
      noticeHideTimer=setTimeout(()=>notice(''),matchMedia('(prefers-reduced-motion: reduce)').matches?0:360);
    },timeout);
  }
  $('#notice-close').onclick=()=>notice('');
  // Layout and selection can change in the same frame. Fit once after they settle.
  // Explicit wheel/button zoom is retained until the user chooses 전체 보기 again.
  function scheduleView(){
    if(fitFrame)return;
    fitFrame=requestAnimationFrame(()=>{
      fitFrame=0;if(!graph||!board)return;
      if(graph.isMouseDown||gesture){viewPending=true;return;}
      viewPending=false;if(autoFit)fit();else drawGuides();
    });
  }
  function measurementOptions(scale){return {scale,showParts:$('#show-dimensions').checked,showRuler:$('#show-rulers').checked,compact:true};}
  function gapPadding(){
    if(!selected)return {right:0,bottom:0};
    const gap=nearest(displayGeometry(selected));
    return {right:gap.top>0||gap.bottom>0?110:0,bottom:$('#show-rulers').checked&&(gap.left>0||gap.right>0)?35:0};
  }
  function constrainedResize(v,old,requested){const r={...requested};for(const [axis,pos,limit]of [['width','x',layout.width],['height','y',layout.height]]){if(Math.abs(r[pos]-old[pos])>1e-7&&r[pos]<0){r[pos]=0;r[axis]=old[pos]+old[axis];}else if(Math.abs(r[pos]-old[pos])<=1e-7)r[axis]=Math.min(r[axis],limit-old[pos]);}return D.resize(v,answers,old,r);}
  function resizeNotice(v,old,requested){const messages=['width','height'].filter(axis=>v[axis]?.mode==='RANGE'&&Math.abs(requested[axis]-old[axis])>1e-7).map(axis=>{const [lo,hi]=D.bounds(v[axis],answers,D.sizeStep(v));return requested[axis]<lo-1e-7||requested[axis]>hi+1e-7?D.dimensionMessage(v,axis,requested[axis]<lo?Math.floor(requested[axis]):Math.ceil(requested[axis]),answers,opts.labels):'';}).filter(Boolean);return messages.join(' / ');}
  function updateStepGuide(){
    const node=$('#step-guide');if(!node||!opts)return;
    let action,link;
    if(opts.readOnly){action='도형을 선택하면 중심 좌표·치수·주변 간격을 확인할 수 있습니다. 출력으로 종이 도면을 만들 수 있습니다.';link='view';}
    else if(opts.template){action=tool?'선택한 도구로 외곽 안에서 드래그하세요. 그리기를 마치면 기호 적용을 누르고, 이전 창에서 도형저장으로 종류를 저장하세요.':'오른쪽에서 선·삼각형 등 도구를 고르고 외곽 안에서 드래그하세요. 선택 도구 또는 오른쪽 기호 목록에서 선택해 이동·크기 변경·삭제할 수 있습니다.';link='marks';}
    else if(!board||!graph.getChildVertices(board).length){action='오른쪽 항목 아래의 ＋ 도형 이름을 누르세요. 도형 1개를 만들면 해당 항목의 개수가 1개 늘어납니다.';link='customer';}
    else if(selected){action='선택한 도형을 이동하거나 오른쪽에 위치·치수를 입력하세요. 중심 X/Y는 바탕 도면 중앙 기준이며 오른쪽 +X, 위쪽 +Y입니다.';link='coordinates';}
    else if(config.mode==='FILL'){action='노란 빈 공간까지 모두 채운 뒤 확정을 누르세요. 도형 선택 후 남은 공간에 맞추기는 허용 치수 안에서만 동작합니다.';link='mode';}
    else{action='필요한 도형을 배치한 뒤 확정을 누르세요. 빈 공간을 남겨도 되며, 확정한 개수가 이전 질문 화면에 반영됩니다.';link='customer';}
    node.innerHTML='<strong>지금 할 일</strong> '+D.esc(action)+' <a href="/front/product-diagram/help.html#'+link+'" target="_blank" rel="noopener">사용법 ↗</a>';
  }
  function sendCancel(){if(history.length>1&&!opts?.readOnly&&!confirm('편집 내용을 적용하지 않고 닫으시겠습니까?'))return;post('cancel');}
  $('#cancel').onclick=sendCancel;
  window.addEventListener('message',event=>{
    if(event.origin!==location.origin||event.source!==parent||event.data?.app!=='hiddenbath-diagram'||event.data.channel!==frameToken)return;
    if(event.data.type==='apply-rejected'){notice('확정 적용 실패'+': '+event.data.message);return;}
    if(event.data.type!=='init'||opts)return;
    try{init(event.data.options);}catch(e){notice(e.message);post('error',{message:e.message});}
  });
  post('ready');
  function init(input){
    opts=input;if(opts.template)opts.marks=(opts.marks||[]).map(m=>({...m,_editorId:D.id()}));config=D.copy(input.config);opts.labels=opts.labels||config.fieldLabels||{};answers=input.answers||{};fields=input.fields||[...new Set(config.variants.map(v=>v.fieldKey))];
    const w=opts.template?(opts.sampleWidth||1000):opts.readOnly?input.layout.width:D.source(config.width,answers),h=opts.template?(opts.sampleHeight||1000):opts.readOnly?input.layout.height:D.source(config.height,answers);
    layout=opts.template?{schemaVersion:1,revision:config.revision,width:w,height:h,items:[]} : D.copy(input.layout||{schemaVersion:1,revision:config.revision,width:w,height:h,items:[]});
    // Preserve old coordinates when upstream answers change, require explicit application again.
    if(!opts.readOnly){layout.width=w;layout.height=h;layout.revision=config.revision;layout.snapshot=config;}
    $('#title').textContent=opts.title||'정면 도면 배치';$('#subtitle').textContent=opts.template?'내부 기호만 그려 주세요. 외곽 치수 규칙은 이전 단계에서 설정합니다. 휠 확대·축소 / Shift+휠 가로 이동.':`${layout.width} × ${layout.height} mm · 위치 1mm / 크기는 도형별 조정 단위 · 중앙 (0,0) · 오른쪽 +X / 위쪽 +Y · ${config.mode==='FILL'?'전체 영역 채우기':'위치 지정'}`;
    $('#apply').textContent=opts.template?'기호 적용':'확정';$('#apply').hidden=!!opts.readOnly;$('#cancel').textContent=opts.readOnly?'닫기':'취소';
    if(typeof mxGraph==='undefined')throw Error('도형 도구를 불러오지 못했습니다. 새로고침 후 다시 시도해 주세요.');
    function MarkLine(){mxShape.call(this);} mxUtils.extend(MarkLine,mxShape); MarkLine.prototype.svgStrokeTolerance=14;MarkLine.prototype.paintVertexShape=function(canvas,x,y,w,h){canvas.begin();canvas.moveTo(x,this.style.reverse==='1'?y+h:y);canvas.lineTo(x+w,this.style.reverse==='1'?y:y+h);canvas.stroke();}; mxCellRenderer.registerShape('pdLine',MarkLine);
    mxConstants.VERTEX_SELECTION_COLOR='#2563eb';mxConstants.VERTEX_SELECTION_STROKEWIDTH=2;mxConstants.VERTEX_SELECTION_DASHED=false;
    graph=new mxGraph(container);graph.setExtendParents(false);graph.setExtendParentsOnAdd(false);graph.setConstrainChildren(false);graph.setConnectable(false);graph.setCellsEditable(false);graph.setCellsDisconnectable(false);graph.setAllowDanglingEdges(false);graph.setDropEnabled(false);graph.setMultigraph(false);graph.setCellsCloneable(false);graph.setCellsSelectable(true);graph.setPanning(true);graph.panningHandler.useLeftButtonForPanning=false;graph.setGridEnabled(true);graph.gridSize=1;graph.setHtmlLabels(false);graph.setCellsBendable(false);graph.setCellsDeletable(!opts.readOnly);graph.setCellsResizable(!opts.readOnly);graph.setCellsMovable(!opts.readOnly);
    // This bundled handler expects draw.io's composite helper, absent from the base mxGraph.
    // Our only selectable composites are direct board children; decorative children map to their owner.
    graph.getCompositeParent=cell=>{let owner=cell;while(owner&&owner!==board&&owner.parent!==board&&owner.parent!==graph.getDefaultParent())owner=owner.parent;return owner||cell;};
    if(graph.graphHandler){
      graph.graphHandler.guidesEnabled=true;graph.graphHandler.previewColor='#2563eb';const createMovePreview=graph.graphHandler.createPreviewShape;graph.graphHandler.createPreviewShape=function(bounds){const shape=createMovePreview.call(this,bounds);shape.isDashed=false;shape.strokewidth=2;return shape;};
      graph.graphHandler.setRemoveCellsFromParent(false);
      graph.graphHandler.scrollOnMove=false;
      graph.graphHandler.isPropagateSelectionCell=()=>false;
      graph.graphHandler.getGuideStates=()=>board?[graph.view.getState(board),...graph.getChildVertices(board).filter(c=>!graph.isCellSelected(c)).map(c=>graph.view.getState(c))].filter(Boolean):[];
      const originalPreviewBounds=graph.graphHandler.getPreviewBounds;
      graph.graphHandler.getPreviewBounds=function(cells){if(opts.template)return originalPreviewBounds.call(this,cells);let bounds=null;for(const cell of cells){const st=graph.view.getState(cell);if(st){const rect=new mxRectangle(st.x,st.y,st.width,st.height);if(bounds)bounds.add(rect);else bounds=rect;}}return bounds;};
      const originalGetDelta=graph.graphHandler.getDelta;
      graph.graphHandler.getDelta=function(me){const delta=originalGetDelta.call(this,me);if(!opts.template&&this.cells?.length){const gs=this.cells.filter(c=>c.parent===board).map(c=>c.geometry);if(gs.length){const left=Math.min(...gs.map(g=>g.x)),top=Math.min(...gs.map(g=>g.y)),right=Math.max(...gs.map(g=>g.x+g.width)),bottom=Math.max(...gs.map(g=>g.y+g.height)),scale=graph.view.scale,g=new mxRectangle(left+Math.round(delta.x/scale),top+Math.round(delta.y/scale),right-left,bottom-top);snap(null,g);g.x=Math.max(0,Math.min(layout.width-g.width,g.x));g.y=Math.max(0,Math.min(layout.height-g.height,g.y));delta.x=(g.x-left)*scale;delta.y=(g.y-top)*scale;}}return delta;};
      const originalPreview=graph.graphHandler.updatePreview;
      graph.graphHandler.updatePreview=function(...args){if(!opts.template&&this.cells?.length&&this.currentDx!=null){const gs=this.cells.filter(c=>c.parent===board).map(c=>c.geometry);if(gs.length){const left=Math.min(...gs.map(g=>g.x)),top=Math.min(...gs.map(g=>g.y)),right=Math.max(...gs.map(g=>g.x+g.width)),bottom=Math.max(...gs.map(g=>g.y+g.height)),scale=graph.view.scale,g=new mxRectangle(left+this.currentDx/scale,top+this.currentDy/scale,right-left,bottom-top);snap(null,g);g.x=Math.max(0,Math.min(layout.width-g.width,g.x));g.y=Math.max(0,Math.min(layout.height-g.height,g.y));this.currentDx=(g.x-left)*scale;this.currentDy=(g.y-top)*scale;}}const result=originalPreview.apply(this,args);drawGuides();return result;};
    }
    graph.isCellSelectable=cell=>cell!==board && cell?.parent===board;
    graph.isCellMovable=cell=>editable() && cell!==board && cell?.parent===board;
    graph.isCellResizable=cell=>editable() && cell!==board && cell?.parent===board && (opts.template||['width','height'].some(axis=>variant(cell)?.[axis]?.mode==='RANGE'));
    graph.isCellDeletable=cell=>editable()&&cell?.parent===board;
    // Apply the manufacturing unit to the drag preview as well as the committed geometry.
    // Each frame owns its handler; leave the bundled library and internal-mark editor unchanged.
    const createVertexHandler=graph.createVertexHandler;
    graph.createVertexHandler=function(state){
      const handler=createVertexHandler.call(this,state),v=variant(state.cell);
      handler.getSelectionBounds=function(s){return new mxRectangle(s.x,s.y,s.width,s.height);};
      const originalResizeVertex=handler.resizeVertex;handler.resizeVertex=function(...args){const result=originalResizeVertex.apply(this,args);drawGuides();return result;};
      const oldResizePreview=handler.updateLivePreview;
      handler.updateLivePreview=function(...args){const result=oldResizePreview.apply(this,args);drawGuides();return result;};
      if(!opts.template&&v){
        handler.livePreview=true;
        const start=handler.start;handler.start=function(...args){resizeWarning='';notice('');return start.apply(this,args);};
        handler.union=function(old,dx,dy,index){
          const requested={x:old.x,y:old.y,width:old.width,height:old.height};
          if([0,3,5].includes(index)){requested.x+=dx;requested.width-=dx;}
          if([2,4,7].includes(index))requested.width+=dx;
          if(index<3){requested.y+=dy;requested.height-=dy;}
          if(index>4)requested.height+=dy;
          resizeWarning=resizeNotice(v,old,requested);notice(resizeWarning);
          const n=constrainedResize(v,old,requested);
          if(n.width<=layout.width)n.x=Math.max(0,Math.min(layout.width-n.width,n.x));
          if(n.height<=layout.height)n.y=Math.max(0,Math.min(layout.height-n.height,n.y));
          return new mxRectangle(n.x,n.y,n.width,n.height);
        };
      }
      return handler;
    };
    const updateEvent=graph.updateMouseEvent;
    graph.updateMouseEvent=function(event,name){updateEvent.call(this,event,name);let cell=event.getCell();while(cell&&cell!==board&&cell.parent!==board)cell=cell.parent;if(cell&&cell!==board)event.state=graph.view.getState(cell);return event;};
    graph.isValidDropTarget=()=>false;graph.isCellFoldable=()=>false;
    graph.convertValueToString=cell=>cell?.pdMark?.kind==='TEXT'?cell.pdMark.text:String(cell?.value??'');
    const moving=graph.moveCells;
    graph.moveCells=function(cells,dx,dy,...rest){
      if(!editable())return cells;const previous=state();loading=true;
      let result;try{result=moving.call(this,cells,opts.template?clean(dx):Math.round(dx),opts.template?clean(dy):Math.round(dy),...rest);const raw=cells.filter(c=>c.parent===board).map(cell=>{const g=cell.geometry.clone();g.x=opts.template?clean(g.x):Math.round(g.x);g.y=opts.template?clean(g.y):Math.round(g.y);return {cell,g};});if(raw.length){const left=Math.min(...raw.map(x=>x.g.x)),top=Math.min(...raw.map(x=>x.g.y)),right=Math.max(...raw.map(x=>x.g.x+x.g.width)),bottom=Math.max(...raw.map(x=>x.g.y+x.g.height)),group=new mxRectangle(left,top,right-left,bottom-top);if(!exactMove)snap(null,group);if(!opts.template){group.x=Math.max(0,Math.min(layout.width-group.width,group.x));group.y=Math.max(0,Math.min(layout.height-group.height,group.y));}for(const {cell,g} of raw){const next=g.clone();next.x+=group.x-left;next.y+=group.y-top;graph.model.setGeometry(cell,next);}if(!opts.template&&blockingIssues(state(),previous).length)for(const {cell,g} of raw)graph.model.setGeometry(cell,g);}}finally{loading=false;}
      finish(previous);return result;
    };
    const resizing=graph.resizeCells;
    graph.resizeCells=function(cells,bounds,...rest){
      if(!editable())return cells;const previous=state(),warning=bounds.map((b,i)=>{const v=variant(cells[i]);return !opts.template&&v?resizeNotice(v,cells[i].geometry,b):'';}).filter(Boolean).join(' / ')||resizeWarning;const corrected=bounds.map((b,i)=>{const v=variant(cells[i]),n=!opts.template&&v?constrainedResize(v,cells[i].geometry,b):{x:clean(b.x),y:clean(b.y),width:clean(b.width),height:clean(b.height)};return new mxRectangle(n.x,n.y,n.width,n.height);});
      loading=true;let result;try{result=resizing.call(this,cells,corrected,...rest);}finally{loading=false;}if(finish(previous))notice(warning);resizeWarning='';return result;
    };
    graph.getSelectionModel().addListener(mxEvent.CHANGE,()=>{if(loading)return;selected=graph.getSelectionCell();drawSelection();drawGuides();renderObjects();});
    graph.addMouseListener({mouseDown(){},mouseMove(){},mouseUp(){drawGuides();if(viewPending)scheduleView();}});
    graph.panningHandler.addListener(mxEvent.PAN_START,()=>{autoFit=false;});
    window.addEventListener('blur',()=>{cancelDrawing();graph.fireEvent(new mxEventObject(mxEvent.ESCAPE));graph.graphHandler?.reset();graph.isMouseDown=false;drawGuides();if(viewPending)scheduleView();});
    graph.view.addListener(mxEvent.SCALE_AND_TRANSLATE,drawGuides);graph.view.addListener(mxEvent.SCALE,drawGuides);
    container.addEventListener('wheel',event=>{if(event.shiftKey||event.altKey)return;event.preventDefault();const delta=event.deltaY*(event.deltaMode===1?16:event.deltaMode===2?container.clientHeight:1);zoomAt(Math.exp(Math.max(-.16,Math.min(.16,-delta*.001))),event.clientX,event.clientY);},{passive:false});
    for(const id of ['show-grid','show-rulers','show-dimensions','show-validation'])$('#'+id).onchange=()=>{drawGuides();scheduleView();};
    draw();remember();palette();scheduleView();
    new ResizeObserver(scheduleView).observe(container);
    $('#select-tool').onclick=()=>chooseTool(null);$('#toolbar-delete').onclick=remove;$('#toolbar-duplicate').onclick=duplicate;
    $('#undo').onclick=()=>restore(cursor-1);$('#redo').onclick=()=>restore(cursor+1);
    $('#fit').onclick=()=>{autoFit=true;scheduleView();};$('#zoom-in').onclick=()=>zoom(1.2);$('#zoom-out').onclick=()=>zoom(1/1.2);
    $('#print').onclick=()=>{const win=window.open('','_blank');if(!win)return notice('출력 창을 열 수 없습니다. 팝업 설정을 확인해 주세요.');win.document.write('<!doctype html><html lang="ko"><meta charset="UTF-8"><title>확정 도면</title><body>'+D.svg(opts.template?templateDrawing():state(),opts.template?templateDrawing().snapshot:config,$('#show-dimensions').checked,$('#show-rulers').checked)+(opts.template?'':'<p>실무형 제품답변: '+D.esc(D.workText(state(),config))+'</p>')+table()+'</body></html>');win.document.close();win.focus();win.print();};
    $('#apply').onclick=()=>{
      if(opts.template){const marks=state().marks;if(marks.some(m=>[m.x1,m.y1,m.x2,m.y2].some(n=>!D.integer(n)||n<0||n>1000)))return notice('기호는 바탕 도형 안에 놓아 주세요.');if(marks.length>100)return notice('내부 기호는 최대 100개입니다.');const cleaned=marks.map(({_editorId,...m})=>m);post('apply',{marks:cleaned});return;}
      const value=state(),result=check(value);if(result.errors.length){status();$('#validation').scrollIntoView({block:'nearest'});notice(result.errors.join(' / '));return;}
      post('apply',{answer:{choices:[],fields:result.counts,diagram:{...value,snapshot:config}}});
    };
    document.addEventListener('keydown',event=>{if(/INPUT|TEXTAREA|SELECT/.test(event.target.tagName)||event.target.closest('#notice-text'))return;
      if(event.key==='Escape'){event.preventDefault();graph.fireEvent(new mxEventObject(mxEvent.ESCAPE));graph.isMouseDown=false;if(tool||gesture){chooseTool(null);notice('선택 도구로 전환했습니다.');}else graph.clearSelection();}
      if((event.ctrlKey||event.metaKey)&&event.key.toLowerCase()==='a'){event.preventDefault();graph.setSelectionCells(graph.getChildVertices(board));}
      if((event.ctrlKey||event.metaKey)&&event.key.toLowerCase()==='z'){event.preventDefault();restore(cursor+(event.shiftKey?1:-1));}
      if((event.ctrlKey||event.metaKey)&&event.key.toLowerCase()==='y'){event.preventDefault();restore(cursor+1);}
      if(event.key==='Delete'||event.key==='Backspace'){event.preventDefault();remove();}
      if((event.ctrlKey||event.metaKey)&&event.key.toLowerCase()==='d'){event.preventDefault();duplicate();}
      const delta={ArrowLeft:[-1,0],ArrowRight:[1,0],ArrowUp:[0,-1],ArrowDown:[0,1]}[event.key];if(delta&&editable()&&selected){event.preventDefault();moveExact(graph.getSelectionCells(),delta[0]*(opts.template?Math.max(1,layout.width/1000):1)*(event.shiftKey?10:1),delta[1]*(opts.template?Math.max(1,layout.height/1000):1)*(event.shiftKey?10:1));}
    });
    installDrawingGestures();
  }
  let gesture=null;
  function moveExact(cells,dx,dy){exactMove=true;try{return graph.moveCells(cells,dx,dy);}finally{exactMove=false;}}
  function displayGeometry(cell){if(opts.template&&cell?.pdMark?.kind==='LINE'){const {a,b}=markPoints(cell);return new mxRectangle(Math.min(a.x,b.x),Math.min(a.y,b.y),Math.abs(b.x-a.x),Math.abs(b.y-a.y));}return cell.geometry;}
  function markPoints(cell){const m=state().marks.find(m=>m._editorId===cell.pdId);return {m,a:{x:m.x1*layout.width/1000,y:m.y1*layout.height/1000},b:{x:m.x2*layout.width/1000,y:m.y2*layout.height/1000}};}
  function lineGeometry(a,b){return {length:Math.hypot(b.x-a.x,b.y-a.y),angle:Math.atan2(a.y-b.y,b.x-a.x)*180/Math.PI,cx:(a.x+b.x)/2,cy:(a.y+b.y)/2};}
  function lineAt(center,length,angle){const r=angle*Math.PI/180,dx=Math.cos(r)*length/2,dy=-Math.sin(r)*length/2;return {a:{x:center.x-dx,y:center.y-dy},b:{x:center.x+dx,y:center.y+dy}};}
  function commitLine(key,a,b){if(!editable())return;const epsilon=1e-6;if([a,b].some(p=>p.x < -epsilon||p.y < -epsilon||p.x>layout.width+epsilon||p.y>layout.height+epsilon))return notice('회전·끝점 변경 결과가 바탕 밖으로 나갑니다. 선을 안쪽으로 옮기거나 길이를 줄여 주세요.');const next=state(),mark=next.marks.find(m=>m._editorId===key);if(!mark)return;Object.assign(mark,{x1:Math.round(a.x/layout.width*1000),y1:Math.round(a.y/layout.height*1000),x2:Math.round(b.x/layout.width*1000),y2:Math.round(b.y/layout.height*1000)});if(mark.x1===mark.x2&&mark.y1===mark.y2)return notice('선의 시작점과 끝점을 다르게 지정해 주세요.');applyState(next,[key]);remember();notice('');}
  function installLineInspector(cell,disabled){const {a,b}=markPoints(cell),value=lineGeometry(a,b),key=cell.pdId,node=document.createElement('section');node.className='pd-line-inspector';node.innerHTML='<h3>선 회전·끝점</h3><div class="pd-grid"><label>각도 (°)<input type="number" step="any" data-line-angle value="'+fmt(value.angle)+'" '+disabled+'></label><label>선 길이 (mm)<input type="number" min="0.001" step="any" data-line-length value="'+fmt(value.length)+'" '+disabled+'></label>'+[['ax','시작 X',a.x-layout.width/2],['ay','시작 Y',layout.height/2-a.y],['bx','끝 X',b.x-layout.width/2],['by','끝 Y',layout.height/2-b.y]].map(([field,label,n])=>'<label>'+label+' (mm)<input type="number" step="any" data-line-point="'+field+'" value="'+fmt(n)+'" '+disabled+'></label>').join('')+'</div><div class="pd-actions"><button type="button" data-line-turn="-15" '+disabled+'>−15°</button><button type="button" data-line-turn="15" '+disabled+'>＋15°</button><button type="button" data-line-turn="90" '+disabled+'>＋90°</button></div><small>끝점의 파란 점은 길이·방향, 둥근 회전점은 각도를 조절합니다. Shift를 누르면 그리기는 45°, 회전은 15° 간격으로 맞춥니다.</small>';
    $('#selection').append(node);const update=(length,angle)=>{if(!Number.isFinite(length)||length<=0||!Number.isFinite(angle))return notice('선 길이와 각도를 확인해 주세요.');const next=lineAt({x:value.cx,y:value.cy},length,angle);commitLine(key,next.a,next.b);};node.querySelector('[data-line-angle]').onchange=e=>e.target.value.trim()===''?notice('각도를 입력해 주세요.'):update(value.length,Number(e.target.value));node.querySelector('[data-line-length]').onchange=e=>e.target.value.trim()===''?notice('선 길이를 입력해 주세요.'):update(Number(e.target.value),value.angle);node.querySelectorAll('[data-line-turn]').forEach(button=>button.onclick=()=>update(value.length,value.angle+Number(button.dataset.lineTurn)));node.querySelectorAll('[data-line-point]').forEach(input=>input.onchange=()=>{if([...node.querySelectorAll('[data-line-point]')].some(field=>field.value.trim()===''))return notice('시작점과 끝점의 네 좌표를 입력해 주세요.');const val=field=>Number(node.querySelector('[data-line-point='+field+']').value),nextA={x:val('ax')+layout.width/2,y:layout.height/2-val('ay')},nextB={x:val('bx')+layout.width/2,y:layout.height/2-val('by')};if(![nextA.x,nextA.y,nextB.x,nextB.y].every(Number.isFinite))return notice('네 좌표에 유효한 숫자를 입력해 주세요.');commitLine(key,nextA,nextB);});
  }
  function snappedPoint(event,clamp=true){let p=point(event);if($('#snap')?.checked&&!event.altKey){const threshold=(opts.template?7/graph.view.scale:10.000001),others=graph.getChildVertices(board).filter(c=>!gesture||c.pdId!==gesture.key).map(c=>c.geometry),xs=[0,layout.width/2,layout.width],ys=[0,layout.height/2,layout.height];for(const g of others){xs.push(g.x,g.x+g.width/2,g.x+g.width);ys.push(g.y,g.y+g.height/2,g.y+g.height);}for(const [axis,values]of[['x',xs],['y',ys]]){let best=threshold;for(const value of values)if(Math.abs(value-p[axis])<best){best=Math.abs(value-p[axis]);p[axis]=value;}}}if(clamp)p={x:Math.max(0,Math.min(layout.width,p.x)),y:Math.max(0,Math.min(layout.height,p.y))};return p;}
  function cancelDrawing(){gesture=null;const preview=$('#draw-preview');if(preview)preview.innerHTML='';}
  function previewDrawing(){if(!gesture)return;const a=gesture.a,b=gesture.b,s=graph.view.scale,ox=(graph.view.translate.x-layout.width/2)*s,oy=(graph.view.translate.y-layout.height/2)*s,x=ox+Math.min(a.x,b.x)*s,y=oy+Math.min(a.y,b.y)*s,w=Math.abs(b.x-a.x)*s,h=Math.abs(b.y-a.y)*s,x1=ox+a.x*s,y1=oy+a.y*s,x2=ox+b.x*s,y2=oy+b.y*s,attrs='stroke="#2563eb" stroke-width="2" fill="#bfdbfe" fill-opacity=".22"';let shape;
    if(gesture.kind==='LINE')shape='<line x1="'+x1+'" y1="'+y1+'" x2="'+x2+'" y2="'+y2+'" '+attrs+'/>';
    else if(gesture.kind==='ELLIPSE')shape='<ellipse cx="'+(x+w/2)+'" cy="'+(y+h/2)+'" rx="'+w/2+'" ry="'+h/2+'" '+attrs+'/>';
    else if(gesture.kind?.startsWith('TRIANGLE'))shape='<polygon points="'+(gesture.kind==='TRIANGLE_LEFT'?`${x+w},${y} ${x},${y+h/2} ${x+w},${y+h}`:`${x},${y} ${x+w},${y+h/2} ${x},${y+h}`)+'" '+attrs+'/>';
    else shape='<rect x="'+x+'" y="'+y+'" width="'+Math.max(1,w)+'" height="'+Math.max(1,h)+'" '+attrs+'/>';
    const svg=$('#draw-preview');svg.style.width=$('#guides').style.width;svg.style.height=$('#guides').style.height;svg.innerHTML=shape;const metric=lineGeometry(a,b);notice(gesture.kind==='LINE'?'선 미리보기 · 길이 '+fmt(Math.round(metric.length*100)/100)+'mm / 각도 '+fmt(Math.round(metric.angle*100)/100)+'°':'그리는 중 · 가로 '+fmt(Math.abs(b.x-a.x))+' / 높이 '+fmt(Math.abs(b.y-a.y))+'mm');
  }
  function drawLineHandles(){const svg=$('#line-handles');if(!svg)return;svg.innerHTML='';svg.style.width=$('#guides').style.width;svg.style.height=$('#guides').style.height;if(!opts?.template||!editable()||tool||!selected||graph.getSelectionCount()!==1||selected.pdMark?.kind!=='LINE')return;const {a,b}=markPoints(selected),s=graph.view.scale,ox=(graph.view.translate.x-layout.width/2)*s,oy=(graph.view.translate.y-layout.height/2)*s,x1=ox+a.x*s,y1=oy+a.y*s,x2=ox+b.x*s,y2=oy+b.y*s,dx=x2-x1,dy=y2-y1,length=Math.hypot(dx,dy)||1,cx=(x1+x2)/2,cy=(y1+y2)/2,rx=cx+dy/length*32,ry=cy-dx/length*32;svg.innerHTML='<line x1="'+cx+'" y1="'+cy+'" x2="'+rx+'" y2="'+ry+'" stroke="#93b4df" stroke-dasharray="3 3"/><circle data-line-handle="0" cx="'+x1+'" cy="'+y1+'" r="6"/><circle data-line-handle="1" cx="'+x2+'" cy="'+y2+'" r="6"/><circle data-line-handle="rotate" cx="'+rx+'" cy="'+ry+'" r="7" class="pd-rotation-handle"><title>선을 회전하려면 드래그하세요</title></circle>';
  }
  function installDrawingGestures(){
    const consume=event=>{event.preventDefault();event.stopImmediatePropagation();};
    container.addEventListener('pointerdown',event=>{if(!opts.template||!editable()||event.button>0)return;const handle=event.target.closest?.('[data-line-handle]');if(handle&&selected){const {a,b}=markPoints(selected),metric=lineGeometry(a,b);gesture={type:handle.dataset.lineHandle==='rotate'?'rotate':'endpoint',kind:'LINE',key:selected.pdId,index:Number(handle.dataset.lineHandle),a,b,center:{x:metric.cx,y:metric.cy},length:metric.length};}else if(tool){const p=snappedPoint(event);gesture={type:'draw',kind:tool,a:p,b:{...p}};}else return;try{container.setPointerCapture(event.pointerId);}catch{}consume(event);previewDrawing();},true);
    container.addEventListener('pointermove',event=>{if(!gesture)return;consume(event);let p=snappedPoint(event,gesture.type!=='rotate');if(gesture.type==='rotate'){let angle=Math.atan2(gesture.center.y-p.y,p.x-gesture.center.x)*180/Math.PI-90;if(event.shiftKey)angle=Math.round(angle/15)*15;Object.assign(gesture,lineAt(gesture.center,gesture.length,angle));}else if(gesture.type==='endpoint'){gesture[gesture.index?'b':'a']=p;}else{if(gesture.kind==='LINE'&&event.shiftKey){const dx=p.x-gesture.a.x,dy=p.y-gesture.a.y,len=Math.hypot(dx,dy),angle=Math.round(Math.atan2(dy,dx)/(Math.PI/4))*Math.PI/4;p={x:Math.max(0,Math.min(layout.width,gesture.a.x+len*Math.cos(angle))),y:Math.max(0,Math.min(layout.height,gesture.a.y+len*Math.sin(angle)))};}gesture.b=p;}previewDrawing();},true);
    container.addEventListener('pointercancel',()=>{cancelDrawing();notice('그리기를 취소했습니다.');drawLineHandles();});
    container.addEventListener('pointerup',event=>{if(!gesture)return;consume(event);const g=gesture;if(g.type==='draw'&&g.a.x===g.b.x&&g.a.y===g.b.y)g.b=snappedPoint(event);cancelDrawing();if(g.type!=='draw'){commitLine(g.key,g.a,g.b);drawLineHandles();return;}const mark={kind:g.kind,_editorId:D.id(),x1:Math.round(g.a.x/layout.width*1000),y1:Math.round(g.a.y/layout.height*1000),x2:Math.round(g.b.x/layout.width*1000),y2:Math.round(g.b.y/layout.height*1000),text:null};if(mark.kind==='TEXT'){mark.text=prompt('표시할 문자 (80자 이하)','')?.slice(0,80);if(!mark.text)return;mark.x2=Math.min(1000,mark.x1+300);mark.y2=Math.min(1000,mark.y1+100);}if(mark.x1===mark.x2&&mark.y1===mark.y2)return;if(mark.kind!=='LINE'&&(mark.x1===mark.x2||mark.y1===mark.y2))return notice('가로·세로가 있는 영역을 드래그해 주세요.');const next=state();if(next.marks.length>=100)return notice('내부 기호는 최대 100개입니다.');next.marks.push(mark);applyState(next,[mark._editorId]);remember();chooseTool(null);drawLineHandles();notice('기호를 선택했습니다. 이동·조절점·선 끝점·회전점으로 편집하세요.');},true);
  }
  function check(value,allowGaps=false){return D.validate(config,value,answers,fields,allowGaps,opts.countRules||[]);}
  function variant(cell){return config.variants.find(v=>v.key===cell?.pdItem?.variantKey);}
  function state(){
    if(opts.template)return {marks:graph.getChildVertices(board).map(cell=>{const g=cell.geometry,m=cell.pdMark;return {...m,_editorId:cell.pdId,x1:Math.round((m.x1<=m.x2?g.x:g.x+g.width)/layout.width*1000),y1:Math.round((m.y1<=m.y2?g.y:g.y+g.height)/layout.height*1000),x2:Math.round((m.x1<=m.x2?g.x+g.width:g.x)/layout.width*1000),y2:Math.round((m.y1<=m.y2?g.y+g.height:g.y)/layout.height*1000)};})};
    return {...layout,items:graph.getChildVertices(board).map(cell=>({id:cell.pdItem.id,variantKey:cell.pdItem.variantKey,x:Math.round(cell.geometry.x),y:Math.round(cell.geometry.y),width:Math.round(cell.geometry.width),height:Math.round(cell.geometry.height)}))};
  }
  function draw(){
    loading=true;graph.model.beginUpdate();try{graph.clearSelection();for(const old of graph.getChildVertices(graph.getDefaultParent()))graph.model.remove(old);board=graph.insertVertex(graph.getDefaultParent(),'board','',-layout.width/2,-layout.height/2,layout.width,layout.height,`shape=${opts.template&&config.variants[0]?.shape==='ELLIPSE'?'ellipse':'rectangle'};fillColor=#ffffff;fillOpacity=35;strokeColor=#334155;strokeWidth=2;resizable=0;movable=0;deletable=0;selectable=0;foldable=0;`);
      if(opts.template){for(const m of opts.marks||[])markCell(m);}else for(const item of layout.items)itemCell(item);
    }finally{graph.model.endUpdate();loading=false;}selected=null;drawSelection();drawGuides();status();renderObjects();
  }
  function itemCell(item){const v=config.variants.find(v=>v.key===item.variantKey);const cell=graph.insertVertex(board,item.id,'',item.x,item.y,item.width,item.height,`shape=${v?.shape==='ELLIPSE'?'ellipse':'rectangle'};fillColor=#eff6ff;strokeColor=${v?'#475569':'#dc2626'};strokeWidth=1.5;rotatable=0;editable=0;recursiveResize=0;`);cell.pdItem=item;
    // Decorative children never become standalone parts or counts.
    for(const mark of v?.marks||[])addMark(cell,mark,item.width,item.height);return cell;}
  function addMark(parent,m,w,h){const x=m.x1*w/1000,y=m.y1*h/1000,x2=m.x2*w/1000,y2=m.y2*h/1000;
    if(m.kind==='LINE'){const edge=graph.insertEdge(parent,null,'',null,null,'endArrow=none;startArrow=none;strokeColor=#475569;strokeWidth=1.4;movable=0;resizable=0;selectable=0;');const g=edge.geometry.clone();g.setTerminalPoint(new mxPoint(x,y),true);g.setTerminalPoint(new mxPoint(x2,y2),false);graph.model.setGeometry(edge,g);return edge;}
    const shape={RECT:'rectangle',ELLIPSE:'ellipse',TEXT:'label',TRIANGLE_LEFT:'triangle;direction=west',TRIANGLE_RIGHT:'triangle;direction=east'}[m.kind]||'rectangle';
    const markCell=graph.insertVertex(parent,null,m.kind==='TEXT'?m.text:'',Math.min(x,x2),Math.min(y,y2),Math.max(1,Math.abs(x2-x)),Math.max(1,Math.abs(y2-y)),`shape=${shape};fillColor=none;strokeColor=${m.kind==='TEXT'?'none':'#475569'};fontColor=#334155;fontSize=${m.kind==='TEXT'?D.markFont(m,w,h):Math.max(12,Math.min(w,h)*.07)};whiteSpace=wrap;movable=0;resizable=0;selectable=0;editable=0;fontStyle=${(m.bold?1:0)+(m.italic?2:0)+(m.underline?4:0)};`);markCell.pdMark=m;return markCell;}
  function markCell(m){const shape={LINE:'pdLine',RECT:'rectangle',ELLIPSE:'ellipse',TEXT:'label',TRIANGLE_LEFT:'triangle;direction=west',TRIANGLE_RIGHT:'triangle;direction=east'}[m.kind];const cell=graph.insertVertex(board,null,m.kind==='TEXT'?m.text:'',Math.min(m.x1,m.x2)*layout.width/1000,Math.min(m.y1,m.y2)*layout.height/1000,Math.max(.1,Math.abs(m.x2-m.x1)*layout.width/1000),Math.max(.1,Math.abs(m.y2-m.y1)*layout.height/1000),`shape=${shape};reverse=${(m.x2-m.x1)*(m.y2-m.y1)<0?1:0};fillColor=#ffffff;fillOpacity=0;pointerEvents=1;strokeColor=${m.kind==='TEXT'?'none':'#475569'};fontSize=${m.kind==='TEXT'?D.markFont(m,layout.width,layout.height):36};strokeWidth=2;rotatable=0;editable=0;fontStyle=${(m.bold?1:0)+(m.italic?2:0)+(m.underline?4:0)};`);cell.pdMark=m;cell.pdId=m._editorId||D.id();return cell;}
  function applyState(s,keys=[]){const feedback=$('#placement-action-result');if(feedback){feedback.hidden=true;feedback.textContent='';}if(opts.template)opts.marks=D.copy(s.marks);else layout=D.copy(s);draw();const cells=graph.getChildVertices(board).filter(c=>keys.includes(cellKey(c)));graph.setSelectionCells(cells);selected=graph.getSelectionCell();drawSelection();renderObjects();drawGuides();}
  function remember(){const s=JSON.stringify(state());if(history[cursor]===s)return;history=history.slice(0,cursor+1);history.push(s);if(history.length>100)history.shift();cursor=history.length-1;buttons();}
  function restore(i){if(i<0||i>=history.length||!editable())return;const keys=selectionKeys();cursor=i;applyState(JSON.parse(history[cursor]),keys);buttons();notice('');}
  function buttons(){const edit=editable();$('#undo').disabled=!edit||cursor<=0;$('#redo').disabled=!edit||cursor>=history.length-1;$('#toolbar-delete').disabled=!edit||!graph.getSelectionCount();$('#toolbar-duplicate').disabled=!edit||!graph.getSelectionCount();$('#select-tool').setAttribute('aria-pressed',String(!tool));$('#apply').disabled=!!opts.readOnly;}
  function blockingIssues(next,previous){
    const report=check(next,true);if(!report.errors.length)return [];
    const oldItems=new Map((previous.items||[]).map(i=>[i.id,i])),changed=new Set(next.items.filter(i=>{const old=oldItems.get(i.id);return !old||['x','y','width','height','variantKey'].some(k=>i[k]!==old[k]);}).map(i=>i.id));
    const before=check(previous,true),key=i=>JSON.stringify([i.code,[...(i.itemIds||[])].sort(),i.axis,i.fieldKey]),oldIssues=new Map(before.issues.map(i=>[key(i),i]));
    return report.issues.filter(issue=>{const old=oldIssues.get(key(issue));if(!old)return true;if(issue.code==='DIMENSION'&&issue.actual===old.actual&&JSON.stringify(issue.expected)===JSON.stringify(old.expected))return false;if(issue.itemIds?.length)return issue.itemIds.some(id=>changed.has(id));if(issue.code==='COUNT_MAX')return issue.actual>old.actual;return true;}).map(i=>i.message);
  }
  function finish(previous){
    const next=state(),keys=selectionKeys();let errors=[];
    if(opts.template){for(const m of next.marks){const old=previous.marks?.find(x=>x._editorId===m._editorId);if(m.kind==='TEXT'&&old){const ow=Math.abs(old.x2-old.x1),oh=Math.abs(old.y2-old.y1),nw=Math.abs(m.x2-m.x1),nh=Math.abs(m.y2-m.y1);if(ow>0&&oh>0&&(nw!==ow||nh!==oh)){const base=D.markFont(old,layout.width,layout.height)*1000/Math.min(layout.width,layout.height);m.fontSize=Math.max(1,Math.min(300,Math.round(base*Math.max(nw/ow,nh/oh))));}}if(m.kind==='LINE'&&m.x1===m.x2&&m.y1===m.y2)errors.push('선의 시작점과 끝점을 다르게 지정해 주세요.');if(m.kind!=='LINE'&&m.kind!=='TEXT'&&(m.x1===m.x2||m.y1===m.y2))errors.push('기호가 너무 작습니다. 가로·세로를 조금 늘려 주세요.');if(Math.min(m.x1,m.x2)<0||Math.min(m.y1,m.y2)<0||Math.max(m.x1,m.x2)>1000||Math.max(m.y1,m.y2)>1000)errors.push('내부 기호는 외곽 도형 안에 놓아 주세요.');}}
    else errors=blockingIssues(next,previous);
    if(errors.length){applyState(previous,keys);notice(errors.join(' / '));return;}
    applyState(next,keys);remember();notice('');return true;
  }
  function snap(cell,g){if(!$('#snap')?.checked)return;const threshold=(opts.template?7/graph.view.scale:10.000001),others=graph.getChildVertices(board).filter(c=>c!==cell&&!graph.isCellSelected(c)).map(c=>c.geometry);let bestX=threshold,bestY=threshold,newX=g.x,newY=g.y;
    const xs=[0,layout.width/2,layout.width],ys=[0,layout.height/2,layout.height];for(const o of others){xs.push(o.x,o.x+o.width/2,o.x+o.width);ys.push(o.y,o.y+o.height/2,o.y+o.height);}
    for(const x of xs)for(const offset of [0,g.width/2,g.width]){const dx=x-g.x-offset;if(Math.abs(dx)<bestX){bestX=Math.abs(dx);newX=opts.template?clean(g.x+dx):Math.round(g.x+dx);}}
    for(const y of ys)for(const offset of [0,g.height/2,g.height]){const dy=y-g.y-offset;if(Math.abs(dy)<bestY){bestY=Math.abs(dy);newY=opts.template?clean(g.y+dy):Math.round(g.y+dy);}}g.x=newX;g.y=newY;
  }
  function point(event){const r=container.getBoundingClientRect(),v=graph.view;return {x:Math.round((event.clientX-r.left+container.scrollLeft)/v.scale-v.translate.x+layout.width/2),y:Math.round((event.clientY-r.top+container.scrollTop)/v.scale-v.translate.y+layout.height/2)};}
  function fit(){
    if(container.clientWidth<=0||container.clientHeight<=0)return;
    const drawing=stateForMeasurements(),extra=gapPadding(),margin=12;
    // Remove stale scrollbars before measuring the actual available viewport.
    container.style.overflow='hidden';container.scrollLeft=0;container.scrollTop=0;
    const width=container.clientWidth,height=container.clientHeight;
    let scale=2,m,p;
    const measure=()=>{
      m=D.measure(drawing,measurementOptions(scale));
      const b=m.bounds;
      p={left:m.extent.left+b.minX*scale,top:m.extent.top+b.minY*scale,
        right:m.extent.right-(b.maxX-layout.width)*scale+extra.right,
        bottom:m.extent.bottom-(b.maxY-layout.height)*scale+extra.bottom};
    };
    // Small parts may require additional dimension lanes as the scale shrinks.
    // Re-measure those lanes before committing the final scale and translation.
    for(let pass=0;pass<12;pass++){
      measure();const b=m.bounds,next=Math.max(.0001,Math.min(scale,
        (width-p.left-p.right-margin*2)/(b.maxX-b.minX),
        (height-p.top-p.bottom-margin*2)/(b.maxY-b.minY)));
      if(Math.abs(next-scale)<.000001)break;scale=next;
    }
    measure();const b=m.bounds,
      x=p.left+Math.max(margin,(width-p.left-p.right-(b.maxX-b.minX)*scale)/2)-b.minX*scale,
      y=p.top+Math.max(margin,(height-p.top-p.bottom-(b.maxY-b.minY)*scale)/2)-b.minY*scale;
    graph.view.scaleAndTranslate(scale,layout.width/2+x/scale,layout.height/2+y/scale);
    drawGuides();container.style.overflow='auto';
  }
  function zoom(factor){const rect=container.getBoundingClientRect();zoomAt(factor,rect.left+container.clientWidth/2,rect.top+container.clientHeight/2);}
  function zoomAt(factor,clientX,clientY){autoFit=false;const rect=container.getBoundingClientRect(),old=graph.view.scale,next=Math.max(.0001,Math.min(10,old*factor)),sx=container.scrollLeft,sy=container.scrollTop,px=clientX-rect.left+sx,py=clientY-rect.top+sy,worldX=px/old-graph.view.translate.x,worldY=py/old-graph.view.translate.y,padding=D.measure(stateForMeasurements(),measurementOptions(next)).extent;let tx=px/next-worldX,ty=py/next-worldY;const dx=Math.max(0,padding.left+10-(tx-layout.width/2)*next),dy=Math.max(0,padding.top+10-(ty-layout.height/2)*next);tx+=dx/next;ty+=dy/next;graph.view.scaleAndTranslate(next,tx,ty);container.scrollLeft=sx+dx;container.scrollTop=sy+dy;}
  function previewGeometry(cell){const h=graph.selectionCellsHandler?.getHandler(cell);if(h?.index!=null&&h.unscaledBounds)return h.unscaledBounds; if(h?.index!=null&&h.bounds){const b=h.bounds,bs=graph.view.getState(board),scale=graph.view.scale;return new mxRectangle((b.x-bs.x)/scale,(b.y-bs.y)/scale,b.width/scale,b.height/scale);}return displayGeometry(cell);}
  function stateForMeasurements(){const g=selected?displayGeometry(selected):null;return opts.template?{width:layout.width,height:layout.height,items:g?[{x:clean(g.x),y:clean(g.y),width:clean(g.width),height:clean(g.height)}]:[]}:{...state(),items:graph.getChildVertices(board).map(cell=>({...cell.pdItem,...previewGeometry(cell)}))};}
  function drawGuides(){if(!graph||!board)return;const s=graph.view.scale,t=graph.view.translate,ox=(t.x-layout.width/2)*s,oy=(t.y-layout.height/2)*s,w=layout.width*s,h=layout.height*s;
    $('#zoom').textContent=Math.round(s*100)+'%';let minor=10,major=100;while(minor*s<6)minor*=5;while(major*s<35)major*=10;container.style.backgroundSize=`${major*s}px ${major*s}px,${major*s}px ${major*s}px,${minor*s}px ${minor*s}px,${minor*s}px ${minor*s}px`;container.style.backgroundPosition=`${ox}px ${oy}px`;container.classList.toggle('pd-no-grid',!$('#show-grid').checked);
    const drawing=stateForMeasurements(),measureOptions={scale:s,ox,oy,showParts:$('#show-dimensions').checked,showRuler:$('#show-rulers').checked,compact:true},key=JSON.stringify([layout.width,layout.height,measureOptions,drawing.items.map(i=>[i.x,i.y,i.width,i.height])]);if(measurementCache?.key!==key)measurementCache={key,value:D.measure(drawing,measureOptions)};const m=measurementCache.value;let out=m.markup+(opts.template?'':D.frameSvg(drawing,{scale:s,ox,oy}));
    if($('#show-validation').checked){
      out+=emptyRegions.slice(0,100).map((r,i)=>{const rw=Math.max(3,r.width*s),rh=Math.max(3,r.height*s),x=ox+(r.x+r.width/2)*s-rw/2,y=oy+(r.y+r.height/2)*s-rh/2;return `<g data-pd-gap-region="${i}" data-gap-width="${r.width}" data-gap-height="${r.height}"><title>${i+1}번 빈 공간: ${D.esc(D.regionText(r))}</title><rect x="${x}" y="${y}" width="${rw}" height="${rh}" fill="#fbbf24" fill-opacity=".35" stroke="#b45309" stroke-width="2" stroke-dasharray="4 2"/>${rw>85&&rh>20?`<text x="${x+rw/2}" y="${y+rh/2}" text-anchor="middle" font-size="12" fill="#92400e" stroke="white" stroke-width="3" paint-order="stroke">빈 공간 ${r.width} × ${r.height}mm</text>`:''}</g>`;}).join('');
      const badIds=new Set((lastReport?.issues||[]).flatMap(issue=>issue.itemIds||[]));
      for(const item of drawing.items)if(badIds.has(item.id))out+=`<rect data-pd-invalid-item="${D.esc(item.id)}" x="${ox+item.x*s}" y="${oy+item.y*s}" width="${item.width*s}" height="${item.height*s}" fill="#ef4444" fill-opacity=".1" stroke="#dc2626" stroke-width="3"/>`;
      for(const issue of lastReport?.issues||[])if(issue.code==='OVERLAP'&&issue.region){const r=issue.region;out+=`<rect data-pd-overlap x="${ox+r.x*s}" y="${oy+r.y*s}" width="${Math.max(3,r.width*s)}" height="${Math.max(3,r.height*s)}" fill="#ef4444" fill-opacity=".4" stroke="#b91c1c" stroke-width="2"/>`;}
    }
    const line=(x1,y1,x2,y2,color='#c1ccd9',dash=false,arrow=false)=>`<line x1="${x1}" y1="${y1}" x2="${x2}" y2="${y2}" stroke="${color}" stroke-width="1" ${dash?'stroke-dasharray="4 4"':''} ${arrow?`marker-start="url(#${m.markerId})" marker-end="url(#${m.markerId})"`:''}/>`;
    const text=(x,y,value,color='#60758c')=>`<text x="${x}" y="${y}" fill="${color}" font-size="11" text-anchor="middle" stroke="white" stroke-width="3" paint-order="stroke">${D.esc(value)}</text>`;
    // Every coordinate/dimension label stays outside the complete board, including gap labels.
    let g=selected?previewGeometry(selected):null;if(g&&graph.graphHandler?.currentDx!=null){g=g.clone();g.x+=Math.round(graph.graphHandler.currentDx/s);g.y+=Math.round(graph.graphHandler.currentDy/s);}
    if(g){const x=ox+g.x*s,r=x+g.width*s,y=oy+g.y*s,b=y+g.height*s,c=coordinate(g),gap=nearest(g),bottom=oy+h+m.extent.bottom+($('#show-rulers').checked?12:-10),right=ox+w+m.extent.right+12,outerLeft=ox+m.bounds.minX*s,outerTop=oy+m.bounds.minY*s;
      out+=`<rect x="${x+1}" y="${y+1}" width="${Math.max(0,r-x-2)}" height="${Math.max(0,b-y-2)}" fill="none" stroke="#2563eb" stroke-width="2"/>`;
      if($('#show-rulers').checked)out+=text((x+r)/2,outerTop-39,`중심 X ${fmt(c.x)} mm`,'#0e7490')+text(outerLeft-45,(y+b)/2,`Y ${fmt(c.y)}`,'#0e7490');
      if(gap.left>0){out+=line(x-gap.left*s,bottom,x,bottom,'#d6a769',false,true)+text(x-gap.left*s/2,bottom-5,'간격 '+fmt(gap.left)+' mm','#ac7b3b');}
      if(gap.right>0){out+=line(r,bottom,r+gap.right*s,bottom,'#d6a769',false,true)+text(r+gap.right*s/2,bottom-5,'간격 '+fmt(gap.right)+' mm','#ac7b3b');}
      if(gap.top>0)out+=line(right,y-gap.top*s,right,y,'#d6a769',false,true)+text(right+32,y-gap.top*s/2,'간격 '+fmt(gap.top),'#ac7b3b');
      if(gap.bottom>0)out+=line(right,b,right,b+gap.bottom*s,'#d6a769',false,true)+text(right+32,b+gap.bottom*s/2,'간격 '+fmt(gap.bottom),'#ac7b3b');

    }
    const extra=gapPadding(),svg=$('#guides');svg.style.width=Math.max(container.clientWidth,Math.ceil(ox+w+m.extent.right+extra.right+8))+'px';svg.style.height=Math.max(container.clientHeight,Math.ceil(oy+h+m.extent.bottom+extra.bottom+8))+'px';svg.innerHTML=out;drawLineHandles();if(gesture)previewDrawing();
  }
  function nearest(g){const out={left:g.x>=layout.width?g.x-layout.width:g.x>=0?g.x:null,right:g.x+g.width<=0?-g.x-g.width:g.x+g.width<=layout.width?layout.width-g.x-g.width:null,top:g.y>=layout.height?g.y-layout.height:g.y>=0?g.y:null,bottom:g.y+g.height<=0?-g.y-g.height:g.y+g.height<=layout.height?layout.height-g.y-g.height:null};for(const c of graph.getChildVertices(board)){if(c===selected)continue;const a=c.geometry;
    if(a.y<g.y+g.height&&a.y+a.height>g.y){if(a.x+a.width<=g.x)out.left=Math.min(out.left??Infinity,g.x-a.x-a.width);if(a.x>=g.x+g.width)out.right=Math.min(out.right??Infinity,a.x-g.x-g.width);}
    if(a.x<g.x+g.width&&a.x+a.width>g.x){if(a.y+a.height<=g.y)out.top=Math.min(out.top??Infinity,g.y-a.y-a.height);if(a.y>=g.y+g.height)out.bottom=Math.min(out.bottom??Infinity,a.y-g.y-g.height);}}
    return out;}
  function palette(){if(opts.template){$('#palette').innerHTML='<h3>내부 기호 도구</h3><small>한 번 그린 뒤 선택 도구로 자동 전환합니다. Shift+클릭은 여러 개 선택입니다.</small><label class="pd-snap-toggle"><input id="snap" type="checkbox" checked><span>경계·기호에 붙이기</span></label>'+Object.entries({LINE:'선',RECT:'사각형',ELLIPSE:'원·타원',TRIANGLE_LEFT:'좌향 삼각형',TRIANGLE_RIGHT:'우향 삼각형',TEXT:'문자'}).map(([k,v])=>`<button data-tool="${k}">${v}</button>`).join('');document.querySelectorAll('[data-tool]').forEach(b=>{b.disabled=!!opts.readOnly;b.onclick=()=>{chooseTool(b.dataset.tool);graph.clearSelection();notice(b.textContent+' · 도형 안에서 드래그해 주세요.');};});bindSnap();return;}
    if(opts.readOnly){$('#palette').innerHTML='<h3>확정 배치 도면</h3><small>주문·실제품 사양에 저장된 원본 도면입니다. 선택하면 위치·중심점·치수를 확인할 수 있습니다.</small>';return;}
    $('#palette').innerHTML='<h3>배치할 항목</h3><label class="pd-snap-toggle"><input id="snap" type="checkbox" checked><span>경계·도형에 붙이기</span></label>'+fields.map(k=>`<div><strong>${D.esc(opts.labels?.[k]||config.variants.find(v=>v.fieldKey===k)?.fieldLabel||config.variants.find(v=>v.fieldKey===k)?.name||'항목')}</strong>${config.variants.filter(v=>v.fieldKey===k&&D.available(v,answers,fields)).map(v=>`<button class="pd-variant" data-variant="${D.esc(v.key)}" ${opts.readOnly?'disabled':''} title="${D.esc(v.name)}"><span>＋ ${D.esc(v.name)}</span></button>`).join('')||'<small>현재 조건에서 생성할 도형이 없습니다.</small>'}</div>`).join('');document.querySelectorAll('[data-variant]').forEach(b=>b.onclick=()=>add(b.dataset.variant));bindSnap();const equal=document.createElement('button');equal.type='button';equal.className='pd-variant';equal.innerHTML='<span>선택된 도형 동일넓이로 배치</span>';equal.onclick=equalWidth;equal.title='현재 배치된 모든 도형의 가로를 같은 크기로 나눕니다. 높이·세로 위치와 도형별 허용 제한은 유지합니다.';const help=document.createElement('small');help.className='pd-equal-help';help.textContent='현재 도면에 배치한 모든 도형이 대상입니다. 높이·세로 위치와 제작 제한은 유지합니다.';const feedback=document.createElement('div');feedback.id='placement-action-result';feedback.className='pd-placement-feedback';feedback.hidden=true;feedback.setAttribute('role','alert');$('#palette').append(equal,help,feedback);}
  function equalWidth(){if(!editable())return;try{const next=D.equalWidth(config,state(),answers,fields,opts.countRules||[]);applyState(next,next.items.map(i=>i.id));remember();notice('왼쪽 순서대로 가로 '+next.items[0].width+'mm씩 배치했습니다.');}catch(e){const panel=$('#placement-action-result');panel.hidden=false;panel.innerHTML='<strong>동일넓이로 배치할 수 없습니다</strong><p>'+D.esc(e.message)+'</p>';notice(e.message,0);}}
  function bindSnap(){if($('#snap'))$('#snap').onchange=event=>{if(graph.graphHandler)graph.graphHandler.guidesEnabled=event.target.checked;};}
  function chooseTool(value){cancelDrawing();tool=value;document.querySelectorAll('[data-tool]').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.tool===tool)));container.classList.toggle('pd-drawing',!!tool);buttons();drawLineHandles();updateStepGuide();}
  function add(key){if(!editable())return;const v=config.variants.find(v=>v.key===key),s=state();const existing=check(s,true);if(existing.errors.length)return notice('기존 배치의 오류를 먼저 수정하거나 해당 도형을 삭제해 주세요. '+existing.errors.join(' / '),0);if(s.items.length>=500)return notice('배치 도형은 최대 500개입니다.');let w,h;try{w=D.bounds(v.width,answers,D.sizeStep(v))[0];h=D.bounds(v.height,answers,D.sizeStep(v))[0];}catch(e){return notice(e.message);}
    if(w>s.width||h>s.height)return notice(`[${v.name}]의 최소 허용 크기 ${w} × ${h}mm가 배치 영역 ${s.width} × ${s.height}mm보다 큽니다. 도형의 가로·높이 제한 또는 도면의 가감값을 확인해 주세요. 기존 배치는 변경하지 않았습니다.`,0);
    const xs=[0,...s.items.flatMap(i=>[i.x+i.width,i.x-w]),Math.floor((s.width-w)/2)],ys=[0,...s.items.flatMap(i=>[i.y+i.height,i.y-h]),Math.floor((s.height-h)/2)];
    let found;for(const y of ys){for(const x of xs){const n={id:D.id(),variantKey:key,x,y,width:w,height:h},test={...s,items:[...s.items,n]};if(!check(test,true).errors.length){found=n;break;}}if(found)break;}
    if(!found)return notice(config.mode==='FILL'?'도형을 놓을 공간이 없습니다. 기존 도형의 위치·크기를 바꾸거나 삭제한 뒤 추가하세요.':'겹치지 않는 위치에 도형을 놓을 수 없습니다. 기존 도형을 옮긴 뒤 추가하세요.');
    s.items.push(found);applyState(s);selected=graph.getChildVertices(board).find(c=>c.pdItem.id===found.id);graph.setSelectionCell(selected);remember();notice('도형을 추가했습니다. 오른쪽에서 위치와 치수를 직접 입력할 수 있습니다.',4000);}
  function renderObjects(){const node=$('#objects');if(!node||!graph||!board)return;const cells=graph.getChildVertices(board),keys=new Set(selectionKeys());node.innerHTML='<h3>'+ (opts.template?'내부 기호 목록':'배치 도형 목록')+'</h3><small>목록에서도 선택할 수 있습니다. Shift+클릭으로 여러 개를 선택하세요.</small><div class="pd-object-list">'+cells.map((cell,i)=>{const g=cell.geometry,name=opts.template?({LINE:'선',RECT:'사각형',ELLIPSE:'원·타원',TEXT:'문자',TRIANGLE_LEFT:'좌향 삼각형',TRIANGLE_RIGHT:'우향 삼각형'}[cell.pdMark.kind]):variant(cell)?.name||'사용 불가 도형';return `<button type="button" data-object="${i}" aria-pressed="${keys.has(cellKey(cell))}" title="${D.esc(name)} 선택"><span>${i+1}. ${D.esc(name)}</span><small>${Math.round(g.width)} × ${Math.round(g.height)} mm</small></button>`;}).join('')+'</div>';
    node.querySelectorAll('[data-object]').forEach(b=>b.onclick=event=>{chooseTool(null);const cell=cells[Number(b.dataset.object)],selection=event.shiftKey?graph.getSelectionCells().filter(c=>c!==cell):[];if(!event.shiftKey||!graph.isCellSelected(cell))selection.push(cell);graph.setSelectionCells(selection);});
  }
  function drawSelection(){scheduleView();updateStepGuide();buttons();const cells=graph.getSelectionCells();if(!selected||selected===board){$('#selection').innerHTML=`<h3>선택·편집</h3><small>선택 도구로 도형을 누르거나 아래 목록에서 고르세요. ${opts.template?'방향키 미세 이동, Shift로 10배 이동':'방향키 1mm, Shift+방향키 10mm 이동'}. Delete 삭제, Ctrl+D 복제.</small>`;return;}
    const g=displayGeometry(selected),v=variant(selected),gap=nearest(g),center=coordinate(g),disabled=editable()?'':'disabled',multi=cells.length>1;
    $('#selection').innerHTML=`<h3>${multi?cells.length+'개 선택':D.esc(opts.template?'내부 기호':v?.name||'사용 불가 도형')}</h3><div class="pd-grid">${[['x','중심 X',center.x],['y','중심 Y',center.y],['width','가로',g.width],['height','높이',g.height]].map(([key,label,value])=>`<label>${label} (mm)<input data-geometry="${key}" type="number" step="${opts.template?'any':['width','height'].includes(key)&&v?.[key]?.mode==='RANGE'?D.sizeStep(v):'1'}" ${!opts.template&&v?.[key]?.mode==='RANGE'?`min="${D.bounds(v[key],answers,D.sizeStep(v))[0]}" max="${D.bounds(v[key],answers,D.sizeStep(v))[1]}"`:''} value="${fmt(value)}" ${disabled} ${['width','height'].includes(key)&&(multi||!opts.template&&v?.[key]?.mode!=='RANGE')?'readonly':''}></label>`).join('')}</div><small class="pd-selection-help">도면 중앙 (0,0) · 오른쪽 +X / 위쪽 +Y. ${opts.template?'내부 기호는 소수 좌표로 편집할 수 있으며 고객 치수에 비례해 표시됩니다.':'위치는 1mm, 범위 치수는 '+D.sizeStep(v)+'mm 배수로 조절합니다. 드래그는 '+D.sizeStep(v)+'mm 움직일 때 한 단계 바뀝니다.'}${opts.template?'':' 고정값·앞 답변 연결 축은 잠기며, 범위 축만 크기를 바꿀 수 있습니다.'}</small><div class="pd-metric">중심에서 외곽까지 가로 ${fmt(g.width/2)} / 세로 ${fmt(g.height/2)} mm<br>왼쪽 간격 ${fmt(gap.left??'—')} / 오른쪽 ${fmt(gap.right??'—')}<br>위 간격 ${fmt(gap.top??'—')} / 아래 ${fmt(gap.bottom??'—')} mm${graph.getChildVertices(board).some(c=>c!==selected&&c.geometry.width===g.width)?'<br>같은 폭의 도형 있음':''}${graph.getChildVertices(board).some(c=>c!==selected&&c.geometry.height===g.height)?'<br>같은 높이의 도형 있음':''}</div>${opts.template&&selected.pdMark?.kind==='LINE'&&!multi?'<button type="button" id="line-endpoints">선의 시작점·끝점 입력</button>':''}${opts.template&&selected.pdMark?.kind==='TEXT'&&!multi?'<button type="button" id="edit-mark-text">문자 수정</button>':''}<div class="pd-actions"><button id="duplicate" ${disabled}>복제</button><button id="delete" ${disabled}>삭제</button>${!opts.template?'<button id="remaining" '+disabled+'>남은 공간에 맞추기</button>':''}</div>${multi?'<div class="pd-align-tools">'+[['left','왼쪽'],['centerX','가로 중앙'],['right','오른쪽'],['top','위쪽'],['centerY','세로 중앙'],['bottom','아래쪽']].map(([key,name])=>'<button type="button" data-align="'+key+'" '+disabled+'>'+name+' 정렬</button>').join('')+'</div>':''}${opts.template?'<div class="pd-actions"><button type="button" data-layer="up" '+disabled+'>앞으로</button><button type="button" data-layer="down" '+disabled+'>뒤로</button></div>':''}`;
    document.querySelectorAll('[data-geometry]').forEach(input=>{input.onkeydown=event=>{if(event.key==='Enter'){event.preventDefault();const key=input.dataset.geometry;input.dispatchEvent(new Event('change'));queueMicrotask(()=>{$('[data-geometry='+key+']')?.focus();});}};input.onchange=()=>{if(!editable()||loading||!selected||!input.isConnected)return;if(input.value.trim()==='')return notice('값을 입력해 주세요.');const n=Number(input.value),key=input.dataset.geometry;if(!Number.isFinite(n))return notice('유효한 숫자를 입력해 주세요.');let target=clean(key==='x'?n+layout.width/2-g.width/2:key==='y'?layout.height/2-n-g.height/2:n);if(!opts.template&&Math.abs(target-Math.round(target))<1e-7)target=Math.round(target);if(!opts.template&&!D.integer(target)) {drawSelection();return notice('실제 위치·치수는 1mm 간격이어야 합니다. 홀수 치수의 중심은 0.5mm로 표시될 수 있습니다.');}if(key==='x'||key==='y'){moveExact(cells,key==='x'?target-g.x:0,key==='y'?target-g.y:0);}else{const previous=state(),next=selected.geometry.clone();if(opts.template&&(target<0||target===0&&selected.pdMark?.kind!=='LINE'))return notice('크기는 0보다 커야 합니다.');if(!opts.template){const d=v?.[key];if(multi||d?.mode!=='RANGE'){drawSelection();return notice('고정값·앞 답변 연결 치수는 직접 변경할 수 없습니다.');}const step=D.sizeStep(v),[lo,hi]=D.bounds(d,answers,step);if(target<lo||target>hi||target%step!==0){drawSelection();return notice(D.dimensionMessage(v,key,target,answers,opts.labels));}}next[key]=target;graph.model.setGeometry(selected,next);finish(previous);}};});
    if(opts.template&&selected.pdMark?.kind==='TEXT'&&!multi)installTextInspector(selected,disabled);
    if(opts.template&&selected.pdMark?.kind==='LINE'&&!multi)installLineInspector(selected,disabled);
    $('#duplicate').onclick=duplicate;$('#delete').onclick=remove;$('#remaining')?.addEventListener('click',remaining);
    $('#line-endpoints')?.addEventListener('click',()=>{if(!editable())return;const old=state(),mark=old.marks.find(m=>m._editorId===selected.pdId),values=['x1','y1','x2','y2'].map(key=>key[0]==='x'?mark[key]*layout.width/1000-layout.width/2:layout.height/2-mark[key]*layout.height/1000),raw=prompt('시작X, 시작Y, 끝X, 끝Y (도면 중앙 기준 · 오른쪽 +X / 위쪽 +Y · mm)',values.join(', '));if(raw==null)return;const parts=raw.split(',');if(parts.some(v=>v.trim()===''))return notice('시작점과 끝점의 네 좌표를 입력해 주세요.');const input=parts.map(v=>Number(v.trim())),list=input.map((v,i)=>i%2?layout.height/2-v:v+layout.width/2);if(list.length!==4||!list.every(Number.isFinite)||list[0]===list[2]&&list[1]===list[3])return notice('서로 다른 두 점의 좌표를 입력해 주세요.');if(list.some((v,i)=>v<0||v>(i%2?layout.height:layout.width)))return notice('두 점은 바탕 도형 안에 있어야 합니다.');['x1','y1','x2','y2'].forEach((key,i)=>mark[key]=Math.round(list[i]/(key[0]==='x'?layout.width:layout.height)*1000));applyState(old,[mark._editorId]);remember();});
    $('#edit-mark-text')?.addEventListener('click',()=>{if(!editable())return;const text=prompt('표시할 문자 (80자 이하)',selected.pdMark.text||'');if(text==null)return;const next=state(),mark=next.marks.find(m=>m._editorId===selected.pdId);mark.text=text.slice(0,80);applyState(next,[mark._editorId]);remember();});
    document.querySelectorAll('[data-align]').forEach(b=>b.onclick=()=>alignSelection(b.dataset.align));document.querySelectorAll('[data-layer]').forEach(b=>b.onclick=()=>reorder(b.dataset.layer));
  }
  function installTextInspector(cell,disabled){const m=cell.pdMark,node=document.createElement('section');node.innerHTML='<h3>문자 서식</h3><label>글자 크기 (pt · 미리보기 기준)<input type="number" min="1" max="300" step="1" data-font-size value="'+Math.max(1,Math.round(D.markFont(m,layout.width,layout.height)*1000/Math.min(layout.width,layout.height)))+'" '+disabled+'></label><div class="pd-actions">'+[['bold','굵게'],['italic','기울임'],['underline','밑줄']].map(([key,label])=>'<button type="button" data-font="'+key+'" aria-pressed="'+!!m[key]+'" '+disabled+'>'+label+'</button>').join('')+'</div><small>문자 크기는 실제 도형 크기에 비례합니다. 영역 크기와 별도로 조절할 수 있습니다.</small>';$('#selection').append(node);const update=(key,value)=>{if(!editable())return;const next=state(),mark=next.marks.find(x=>x._editorId===cell.pdId);mark[key]=value;applyState(next,[cell.pdId]);remember();};node.querySelector('[data-font-size]').onchange=e=>{const n=Number(e.target.value);if(!D.integer(n)||n<1||n>300)return notice('문자 크기는 1~300pt 정수로 입력해 주세요.');update('fontSize',n);};node.querySelectorAll('[data-font]').forEach(b=>b.onclick=()=>update(b.dataset.font,!m[b.dataset.font]));}
  function remove(){if(!editable()||!graph.getSelectionCount())return;const keys=new Set(selectionKeys()),next=state();if(opts.template)next.marks=next.marks.filter(m=>!keys.has(m._editorId));else next.items=next.items.filter(i=>!keys.has(i.id));applyState(next);remember();notice('선택한 도형을 삭제했습니다. 실행 취소로 되돌릴 수 있습니다.');}
  function duplicate(){if(!editable()||!graph.getSelectionCount())return;const keys=new Set(selectionKeys()),next=state();if(!opts.template){const existing=check(next,true);if(existing.errors.length)return notice('기존 배치의 오류를 먼저 수정한 뒤 복제해 주세요. '+existing.errors.join(' / '),0);}if(opts.template){const source=next.marks.filter(m=>keys.has(m._editorId));if(next.marks.length+source.length>100)return notice('내부 기호는 최대 100개입니다.');const dx=10000/layout.width,dy=10000/layout.height,added=source.map(m=>({...m,_editorId:D.id(),x1:m.x1+dx,x2:m.x2+dx,y1:m.y1+dy,y2:m.y2+dy}));if(added.some(m=>Math.max(m.x1,m.x2)>1000||Math.max(m.y1,m.y2)>1000))return notice('10mm 옮겨 복제할 공간이 없습니다. 위치를 옮긴 뒤 복제하세요.');next.marks.push(...added.map(m=>({...m,x1:Math.round(m.x1),x2:Math.round(m.x2),y1:Math.round(m.y1),y2:Math.round(m.y2)})));applyState(next,added.map(m=>m._editorId));}else{const source=next.items.filter(i=>keys.has(i.id));if(next.items.length+source.length>500)return notice('배치 도형은 최대 500개입니다.');const added=[];for(const item of source){let found;const xs=[item.x+item.width,...next.items.flatMap(i=>[i.x+i.width,i.x-item.width]),0],ys=[item.y,...next.items.flatMap(i=>[i.y+i.height,i.y-item.height]),0];for(const y of ys){for(const x of xs){const test={...item,id:D.id(),x,y};if(!check({...next,items:[...next.items,test]},true).errors.length){found=test;break;}}if(found)break;}if(!found)return notice('선택한 도형을 모두 복제할 공간이 없습니다. 기존 배치는 유지됩니다.');next.items.push(found);added.push(found);}applyState(next,added.map(i=>i.id));}remember();notice('복제했습니다. 위치를 조정한 뒤 확정해 주세요.');}
  function alignSelection(mode){if(!editable())return;const cells=graph.getSelectionCells();if(cells.length<2)return;const previous=state(),left=Math.min(...cells.map(c=>c.geometry.x)),top=Math.min(...cells.map(c=>c.geometry.y)),right=Math.max(...cells.map(c=>c.geometry.x+c.geometry.width)),bottom=Math.max(...cells.map(c=>c.geometry.y+c.geometry.height));loading=true;graph.model.beginUpdate();try{for(const cell of cells){const g=cell.geometry.clone();if(mode==='left')g.x=left;if(mode==='right')g.x=right-g.width;if(mode==='centerX')g.x=Math.round((left+right-g.width)/2);if(mode==='top')g.y=top;if(mode==='bottom')g.y=bottom-g.height;if(mode==='centerY')g.y=Math.round((top+bottom-g.height)/2);graph.model.setGeometry(cell,g);}}finally{graph.model.endUpdate();loading=false;}finish(previous);}
  function reorder(direction){if(!opts.template||!editable())return;const next=state(),keys=new Set(selectionKeys()),a=next.marks;if(direction==='up'){for(let i=a.length-2;i>=0;i--)if(keys.has(a[i]._editorId)&&!keys.has(a[i+1]._editorId))[a[i],a[i+1]]=[a[i+1],a[i]];}else for(let i=1;i<a.length;i++)if(keys.has(a[i]._editorId)&&!keys.has(a[i-1]._editorId))[a[i],a[i-1]]=[a[i-1],a[i]];applyState(next,[...keys]);remember();}
  function remaining(){if(!selected||opts.template||!editable())return;const previous=state(),sid=selected.pdItem.id,v=variant(selected),regions=D.gaps({...previous,items:previous.items.filter(x=>x.id!==sid)}),g=selected.geometry;
    for(const r of regions.filter(r=>r.x<=g.x+g.width/2&&r.x+r.width>=g.x+g.width/2&&r.y<=g.y+g.height/2&&r.y+r.height>=g.y+g.height/2)){
      const next=D.copy(previous),i=next.items.find(x=>x.id===sid);Object.assign(i,r);if(!blockingIssues(next,previous).length){applyState(next);remember();return notice('허용 치수 안에서 남은 영역에 맞췄습니다.');}}
    notice(v.name+': 남은 영역이 허용 치수·크기 조정 단위 ('+D.sizeStep(v)+'mm 배수)를 만족하지 않습니다.');}
  function focusGap(index){autoFit=false;const r=emptyRegions[index];if(!r)return;const scale=Math.min(10,Math.max(graph.view.scale,40/Math.max(1,Math.min(r.width,r.height))));graph.view.scaleAndTranslate(scale,layout.width/2-r.x-r.width/2+container.clientWidth/(2*scale),layout.height/2-r.y-r.height/2+container.clientHeight/(2*scale));container.scrollLeft=0;container.scrollTop=0;drawGuides();notice(`${index+1}번 빈 공간 · ${D.regionText(r)}. 주황색 표시는 작은 틈도 보이도록 최소 3픽셀로 강조하며 실제 검사는 mm 치수로 합니다.`);}
  function status(){
    if(opts.template){$('#validation').hidden=true;$('#status').textContent='내부 기호 '+graph.getChildVertices(board).length+'개 · 고객 치수에 비례해 표시됩니다. 기호 적용 후 이전 창에서 도형저장을 눌러 주세요.';buttons();renderObjects();updateStepGuide();return;}
    const result=opts.readOnly?{errors:[],counts:state().items.reduce((a,i)=>{const v=config.variants.find(v=>v.key===i.variantKey);if(v)a[v.fieldKey]=(a[v.fieldKey]||0)+1;return a;},{})}:check(state());lastReport=result;
    $('#counts').innerHTML='<section class="pd-work-answer"><strong>실무형 제품답변</strong><p>'+D.esc(D.workText(state(),config)||'배치한 도형이 없습니다.')+'</p></section><h3>배치 개수</h3>'+fields.map(k=>`<div class="pd-count"><span>${D.esc(opts.labels?.[k]||config.variants.find(v=>v.fieldKey===k)?.name||'항목')}</span><strong>${D.esc(D.countText(state(),k,config)??(result.counts[k]||0)+'개')}</strong></div>`).join('');
    $('#status').textContent=result.errors.length?result.errors[0]+(result.errors.length>1?` (외 ${result.errors.length-1}건 · 오른쪽 상세 검증 확인)`:''):opts.readOnly?'저장된 확정 도면 · 조회 전용':'배치 검사를 통과했습니다. 확정을 누르면 개수를 질문에 반영합니다.';$('#status').classList.toggle('pd-error',!!result.errors.length);
    emptyRegions=!opts.readOnly&&config.mode==='FILL'?(result.coverage?.gaps||[]):[];
    const panel=$('#validation');panel.hidden=!!opts.readOnly;
    if(!opts.readOnly){const open=!!panel.querySelector('.pd-debug[open]');panel.innerHTML=D.diagnosticsHtml(result);if(open)panel.querySelector('.pd-debug').open=true;
      panel.querySelectorAll('[data-pd-gap]').forEach(button=>button.onclick=()=>focusGap(Number(button.dataset.pdGap)));
      panel.querySelector('[data-pd-copy-debug]').onclick=async()=>{try{await navigator.clipboard.writeText(panel.querySelector('pre').textContent);notice('검사 정보를 복사했습니다.');}catch{panel.querySelector('.pd-debug').open=true;notice('상세 검사 정보의 내용을 선택해 복사해 주세요.');}};
    }
    buttons();drawGuides();updateStepGuide();renderObjects();document.querySelectorAll('[data-variant]').forEach(b=>b.disabled=!editable());
  }
  function templateDrawing(){const v={...config.variants[0],key:'template-print',marks:state().marks};return {width:layout.width,height:layout.height,items:[{id:'template',variantKey:v.key,x:0,y:0,width:layout.width,height:layout.height}],snapshot:{variants:[v]}};}
  function table(){if(opts.template)return '';return '<table border="1" cellpadding="8"><tr><th>번호</th><th>종류</th><th>가로×높이 mm</th><th>중앙 원점 중심 X / Y mm</th></tr>'+state().items.map((i,n)=>`<tr><td>${n+1}</td><td>${D.esc(config.variants.find(v=>v.key===i.variantKey)?.name)}</td><td>${i.width} × ${i.height}</td><td>${i.x+i.width/2-layout.width/2} / ${layout.height/2-i.y-i.height/2}</td></tr>`).join('')+'</table>';}
})(ProductDiagram);
