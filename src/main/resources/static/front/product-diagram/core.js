(function (root, factory) {
  const api = factory(); if (typeof module === 'object' && module.exports) module.exports = api; else root.ProductDiagram = api;
})(typeof globalThis === 'object' ? globalThis : this, function () {
  'use strict';
  const copy = x => JSON.parse(JSON.stringify(x)), integer = n => Number.isSafeInteger(n), esc = x => String(x ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const id = () => 'D' + (globalThis.crypto?.randomUUID?.() || Math.random().toString(36).slice(2)).replace(/-/g,'');
  function source(ref, answers) {
    const v = answers?.[ref?.questionKey]?.fields?.[ref?.fieldKey];
    if (v == null || v === '' || !integer(Number(v)) || Number(v)<1 || Number(v)>1000000) throw Error('앞 질문의 가로·높이는 1~1,000,000mm 정수로 입력해 주세요.');
    const offset=ref?.offset??0;
    if(!integer(offset)||Math.abs(offset)>1000000)throw Error('가감값은 −1,000,000~1,000,000mm 정수여야 합니다.');
    split(ref);
    const result=Number(v)+offset;
    if(!integer(result)||result<1||result>1000000)throw Error(`기준 ${v}mm에 ${offset}mm를 적용한 ${result}mm는 도면 치수로 사용할 수 없습니다. 1~1,000,000mm가 필요합니다.`);
    return result;
  }
  // Leading means left for width, top for height; omitted values retain the legacy half split.
  function split(ref) {
    const total=Math.abs(ref?.offset??0),leading=ref?.leading??total/2;
    if(!integer(ref?.offset??0)||total>1000000||typeof leading!=='number'||!Number.isFinite(leading)||leading<0||leading>total)throw Error(`좌측·상단 배분값은 0~${total}mm여야 합니다. 반대쪽과의 합은 가감 총량과 같아야 합니다.`);
    const trailing=Number((total-leading).toPrecision(15));
    return {leading,trailing};
  }
  function sizeStep(v) {
    const n=v?.sizeStep??1;
    if(!integer(n)||n<1||n>1000000)throw Error('도형 크기 조정 단위는 1~1,000,000mm의 정수로 입력해 주세요.');
    return n;
  }
  function bounds(d, answers, step=1) {
    if (d?.mode === 'FIXED') {
      if(!integer(d.value)||d.value<1||d.value>1000000)throw Error('고정 치수는 1~1,000,000mm의 정수로 입력해 주세요.');
      return [d.value,d.value];
    }
    if (d?.mode === 'REFERENCE') {const n=source(d.source,answers);return [n,n];}
    if (d?.mode === 'RANGE') {
      sizeStep({sizeStep:step});
      if(!integer(d.min)||!integer(d.max)||d.min<0||d.max>1000000)throw Error('도형의 최소·최대 치수를 정수 mm로 입력해 주세요.');
      const low=d.min+(d.minInclusive?0:1),high=d.max-(d.maxInclusive?0:1);
      if(low<1||low>high)throw Error('도형 치수 범위가 비어 있거나 허용 크기를 벗어났습니다.');
      const lo=Math.ceil(low/step)*step,hi=Math.floor(high/step)*step;
      if(lo>hi)throw Error('도형 치수 범위 안에 크기 조정 단위의 배수가 없습니다. 최소·최대 또는 조정 단위를 확인해 주세요.');
      return [lo,hi];
    }
    throw Error('치수 방식을 설정해 주세요.');
  }
  // Quantize the total movement from the drag's starting geometry, before any pixel/grid rounding.
  function resize(v, answers, old, requested) {
    const step=sizeStep(v),next={x:old.x,y:old.y,width:old.width,height:old.height};
    for(const axis of ['width','height']) {
      const d=v[axis],pos=axis==='width'?'x':'y',[lo,hi]=bounds(d,answers,step);
      if(d.mode!=='RANGE'){next[axis]=lo;continue;}
      const delta=requested[axis]-old[axis];
      const ticks=Math.floor((Math.abs(delta)+1e-8)/step)*Math.sign(delta);
      let value=old[axis]+ticks*step;
      // An old draft may no longer lie on the new unit after a setting change.
      if(value%step!==0)value=Math.round(value/step)*step;
      next[axis]=Math.max(lo,Math.min(hi,value));
      if(Math.abs(requested[pos]-old[pos])>1e-7)next[pos]=old[pos]+old[axis]-next[axis];
    }
    return next;
  }
  // Display counts by saved variant identity; numeric fields remain the pricing input.
  function countText(layout,fieldKey,config=layout?.snapshot) {
    if(!Array.isArray(layout?.items)||!Array.isArray(config?.variants))return null;
    const variants=new Map(config.variants.map(v=>[v.key,v])),counts=new Map();
    for(const item of layout.items){const v=variants.get(item?.variantKey);if(!v)return null;if(v.fieldKey===fieldKey)counts.set(v.key,(counts.get(v.key)||0)+1);}
    const parts=config.variants.filter(v=>v.fieldKey===fieldKey&&counts.has(v.key)).map(v=>`${v.name} ${counts.get(v.key)}개 · 가로 ${layout.items.filter(i=>i.variantKey===v.key).map(i=>i.width+"mm").join(" / ")}`);
    const total=[...counts.values()].reduce((sum,n)=>sum+n,0);
    return parts.length?parts.join(', ')+(parts.length>1?` (합계 ${total}개)`:''):'0개';
  }
  function workText(layout,config=layout?.snapshot){
    if(!layout?.items||!config?.variants)return '';const f=config.answerFormat||{direction:'LTR',separator:'',sizeTemplate:'(사이즈)'},variants=new Map(config.variants.map(v=>[v.key,v]));
    return [...layout.items].sort((a,b)=>(f.direction==='RTL'?b.x-a.x:a.x-b.x)||a.y-b.y||(String(a.id)<String(b.id)?-1:String(a.id)>String(b.id)?1:0)).map(item=>{const v=variants.get(item.variantKey);if(!v)return '사용 불가 도형';return (v.workName?.trim()||v.name)+(f.sizeTemplate||'').split('사이즈').join(String(item.width));}).join(f.separator??'');
  }
  function variantName(v,labels={}) {
    const field=labels[v.fieldKey],name=v.name||'도형';
    return field&&!name.startsWith(field)?field+' - '+name:name;
  }
  function dimensionMessage(v,axis,n,answers,labels={}) {
    const d=v[axis],step=sizeStep(v),[lo,hi]=bounds(d,answers,step),name=variantName(v,labels),label=axis==='width'?'가로':'높이';
    if(d.mode!=='RANGE')return n===lo?'':`[${name}]의 ${label}는 ${d.mode==='REFERENCE'?'앞 답변 연결값':'고정값'} ${lo}mm와 같아야 합니다. (입력 ${numberText(n)}mm)`;
    const range=`허용 ${lo}~${hi}mm · 크기 조정 ${step}mm 단위`;
    if(n<lo-1e-7)return `[${name}]의 ${label}는 최소 ${lo}mm입니다. ${lo}mm 미만으로 제작할 수 없습니다. (시도 ${numberText(n)}mm / ${range})`;
    if(n>hi+1e-7)return `[${name}]의 ${label}는 최대 ${hi}mm입니다. ${hi}mm를 초과하여 제작할 수 없습니다. (시도 ${numberText(n)}mm / ${range})`;
    if(!integer(n)||n%step!==0)return `[${name}]의 ${label}는 ${step}mm 배수로 입력해 주세요. (입력 ${numberText(n)}mm / ${range})`;
    return '';
  }
  function matches(c, answers) {
    const a=answers?.[c.groupKey]; if (!a) return false;
    let v=c.fieldKey ? a.fields?.[c.fieldKey] : (a.choices||[]), present=Array.isArray(v)?v.length>0:v!=null && v!=='';
    if(c.operator==='PRESENT')return present; if(c.operator==='ABSENT')return !present;
    if(Array.isArray(v)){const yes=v.some(k=>(c.choiceKeys||[]).includes(k));return c.operator==='NE'?!yes:yes;}
    if(!present)return false;v=Number(v);const lo=Number(c.lower),hi=Number(c.upper);
    return {EQ:()=>v===lo,NE:()=>v!==lo,GT:()=>v>lo,GE:()=>v>=lo,LT:()=>v<lo,LE:()=>v<=lo,RANGE:()=> (c.lowerInclusive?v>=lo:v>lo)&&(c.upperInclusive?v<=hi:v<hi)}[c.operator]?.() || false;
  }
  const available=(v,answers,fields)=> (!fields || fields.includes(v.fieldKey)) && (v.conditions||[]).every(c=>matches(c,answers));
  function overlap(a,as,b,bs) {
    if(a.x+a.width<=b.x||b.x+b.width<=a.x||a.y+a.height<=b.y||b.y+b.height<=a.y)return false;
    if(as==='RECT'&&bs==='RECT')return true;
    function er(e,r){const ax=e.width/2,ay=e.height/2,cx=e.x+ax,cy=e.y+ay,dx=cx-Math.max(r.x,Math.min(cx,r.x+r.width)),dy=cy-Math.max(r.y,Math.min(cy,r.y+r.height));return dx*dx/(ax*ax)+dy*dy/(ay*ay)<1-1e-12;}
    if(as==='RECT')return er(b,a);if(bs==='RECT')return er(a,b);
    const ax=a.width/2,ay=a.height/2,bx=b.width/2,by=b.height/2,dx=Math.abs(a.x+ax-b.x-bx),dy=Math.abs(a.y+ay-b.y-by);
    if(dx*dx/(ax*ax)+dy*dy/(ay*ay)<=1)return true;
    const projected=l=>{const x=dx/(1+l*bx*bx/(ax*ax)),y=dy/(1+l*by*by/(ay*ay));return x*x/(ax*ax)+y*y/(ay*ay);};
    let lo=0,hi=1;while(projected(hi)>1)hi*=2;for(let i=0;i<100;i++){const m=(lo+hi)/2;if(projected(m)>1)lo=m;else hi=m;}
    const x=dx/(1+hi*bx*bx/(ax*ax)),y=dy/(1+hi*by*by/(ay*ay));return (x-dx)**2/(bx*bx)+(y-dy)**2/(by*by)<1-1e-12;
  }
  const numberText=n=>Number.isFinite(n)?n.toLocaleString('ko-KR',{maximumFractionDigits:6}):String(n);
  const regionText=r=>`${numberText(r.width)} × ${numberText(r.height)}mm (왼쪽 ${numberText(r.x)}mm · 위 ${numberText(r.y)}mm부터)`;
  function validate(config,layout,answers,fields,allowGaps=false,countRules=[]) {
    const errors=[],issues=[],variants=new Map((Array.isArray(config?.variants)?config.variants:[]).map(v=>[v.key,v])),counts=Object.fromEntries((fields||[...new Set((config?.variants||[]).map(v=>v.fieldKey))]).map(k=>[k,0]));
    const add=(code,message,detail={})=>{errors.push(message);issues.push({code,message,...detail});};
    const report=()=>({errors:[...new Set(errors)],issues,counts,area,total,coverage,debug:{schemaVersion:layout?.schemaVersion,configRevision:config?.revision,layoutRevision:layout?.revision,expectedBoard:{width:w,height:h},submittedBoard:layout?{width:layout.width,height:layout.height}:null,mode:config?.mode,counts,issues,coverage:coverage?{missingArea:coverage.missingArea,gapCount:coverage.gaps.length,coveredArea:coverage.coveredArea}:null,items:Array.isArray(layout?.items)?layout.items.slice(0,500):[],units:'mm / mm²; screen zoom does not change validation'}});
    let w=null,h=null,area=0,total=null,coverage=null;
    if(!layout){add('MISSING_LAYOUT','확정된 도면 배치 정보가 없습니다. 배치한 그림이 임시로 보이더라도 가격계산에 사용할 확정 답변은 아직 전달되지 않은 상태입니다.');return report();}
    if(layout.schemaVersion!==1)add('SCHEMA_VERSION','도면 데이터 형식을 읽을 수 없습니다. 배치 수정에서 도면을 다시 확인해 주세요.',{actual:layout.schemaVersion,expected:1});
    if(layout.revision!==config?.revision)add('CONFIG_CHANGED','도형 설정이 변경되었습니다. 현재 설정의 치수·단위·도형 종류로 배치를 다시 확인해야 합니다.',{actual:layout.revision,expected:config?.revision});
    // Counts describe placed active shapes even when an upstream board size is temporarily missing.
    if(Array.isArray(layout.items)&&layout.items.length<=500)for(const item of layout.items){const v=variants.get(item?.variantKey);if(v&&available(v,answers,fields))counts[v.fieldKey]=(counts[v.fieldKey]||0)+1;}
    try{w=source(config.width,answers);h=source(config.height,answers);total=w*h;}catch(ex){add('SOURCE_MISSING',ex.message+' 도면 크기로 연결한 앞 질문을 먼저 확인해 주세요.');return report();}
    if(layout.width!==w||layout.height!==h)add('BOARD_CHANGED',`앞 질문의 도면 크기가 변경되었습니다. 현재 필요한 크기 ${w} × ${h}mm / 배치 당시 ${layout.width} × ${layout.height}mm입니다. 배치 수정에서 새 크기에 맞춰 확인해 주세요.`,{expected:{width:w,height:h},actual:{width:layout.width,height:layout.height}});
    if(!Array.isArray(layout.items)||layout.items.length>500){add('ITEM_LIMIT',`배치 도형은 최대 500개입니다. 전달된 개수: ${Array.isArray(layout.items)?layout.items.length:'배치 목록 없음'}`);return report();}
    const ids=new Set();let validGeometry=true;
    layout.items.forEach((x,i)=>{
      if(!x){add('EMPTY_ITEM',`${i+1}번 도형의 배치 정보가 비어 있습니다.`);validGeometry=false;return;}
      const v=variants.get(x.variantKey),name=`${i+1}번 ${v?'['+variantName(v,config.fieldLabels)+']':'도형'}`,itemIds=[x.id];
      if(!v||!available(v,answers,fields)){validGeometry=false;add('VARIANT_UNAVAILABLE',`${name}: 현재 앞 답변·분기에서 허용하지 않는 도형입니다. 이 도형을 삭제하고 현재 허용되는 종류를 다시 배치해 주세요.`,{itemIds});return;}
      if(!/^[A-Za-z0-9_-]{1,80}$/.test(x.id)||ids.has(x.id))add('ITEM_ID',`${name}: 배치 식별값이 중복되거나 올바르지 않습니다. 해당 도형을 삭제 후 다시 추가해 주세요.`,{itemIds});ids.add(x.id);
      const valid=[x.x,x.y,x.width,x.height].every(integer)&&x.width>=1&&x.height>=1&&x.width<=1000000&&x.height<=1000000&&Math.abs(x.x)<=1000000&&Math.abs(x.y)<=1000000;
      if(!valid){add('INTEGER_GEOMETRY',`${name}: 위치·치수는 정수 mm여야 합니다. 현재 왼쪽 ${x.x}, 위 ${x.y}, 가로 ${x.width}, 높이 ${x.height}mm입니다.`,{itemIds,actual:{x:x.x,y:x.y,width:x.width,height:x.height}});validGeometry=false;return;}
      if((x.x<0||x.y<0||x.x+x.width>w||x.y+x.height>h)){const outside={left:Math.max(0,-x.x),top:Math.max(0,-x.y),right:Math.max(0,x.x+x.width-w),bottom:Math.max(0,x.y+x.height-h)};add('OUTSIDE_BOARD',`${name}: 도면 밖으로 나갑니다. ${[['left','왼쪽'],['right','오른쪽'],['top','위'],['bottom','아래']].filter(([k])=>outside[k]>0).map(([k,label])=>label+' '+outside[k]+'mm 초과').join(' / ')}. 위치 또는 크기를 안쪽으로 조정해 주세요.`,{itemIds,outside});}
      try{const step=sizeStep(v);for(const axis of ['width','height']){const d=v[axis],[lo,hi]=bounds(d,answers,step),label=axis==='width'?'가로':'높이';if(x[axis]<lo||x[axis]>hi||d.mode==='RANGE'&&x[axis]%step!==0)add('DIMENSION',`${name}: ${label} ${x[axis]}mm는 허용되지 않습니다. ${d.mode==='RANGE'?`허용 ${lo}~${hi}mm · ${step}mm 배수로 입력해 주세요.`:`${d.mode==='REFERENCE'?'앞 답변 연결값':'고정값'} ${lo}mm와 같아야 합니다.`}`,{itemIds,axis,actual:x[axis],expected:{min:lo,max:hi,step:d.mode==='RANGE'?step:null,mode:d.mode}});}}catch(ex){add('DIMENSION_CONFIG',`${name}: ${ex.message}`,{itemIds});}
      for(let j=0;j<i;j++){const other=layout.items[j],ov=variants.get(other?.variantKey);if(ov&&other&&other.width>0&&other.height>0&&[other.x,other.y,other.width,other.height].every(integer)&&overlap(x,v.shape,other,ov.shape)){const r={x:Math.max(x.x,other.x),y:Math.max(x.y,other.y),width:Math.min(x.x+x.width,other.x+other.width)-Math.max(x.x,other.x),height:Math.min(x.y+x.height,other.y+other.height)-Math.max(x.y,other.y)};add('OVERLAP',`${name}과 ${j+1}번 ${ov.name}이 겹칩니다. ${v.shape==='RECT'&&ov.shape==='RECT'?'겹친 영역':'겹침 확인 범위'} ${regionText(r)}. 두 도형의 변이 맞닿도록 위치·크기를 조정해 주세요.`,{itemIds:[x.id,other.id],region:r});}}
      if(config.mode==='FILL'&&v.shape!=='RECT')add('FILL_SHAPE',`${name}: 전체 영역 꽉 채우기는 사각형만 사용할 수 있습니다.`,{itemIds});
      area+=x.width*x.height;
    });
    for(const f of countRules){const n=counts[f.key]||0,name=f.labels?.customer||config.fieldLabels?.[f.key]||'항목';if(f.max!=null&&n>Number(f.max))add('COUNT_MAX',`${name}: 현재 ${n}개 / 최대 ${f.max}개입니다. ${n-Number(f.max)}개를 줄여 주세요.`,{fieldKey:f.key,actual:n,max:Number(f.max)});if(!allowGaps&&f.min!=null&&n<Number(f.min))add('COUNT_MIN',`${name}: 현재 ${n}개 / 최소 ${f.min}개입니다. ${Number(f.min)-n}개를 더 배치해 주세요.`,{fieldKey:f.key,actual:n,min:Number(f.min)});}
    if(!allowGaps&&config.mode==='FILL'&&validGeometry){const regions=gaps({...layout,width:w,height:h}),missingArea=regions.reduce((sum,r)=>sum+r.width*r.height,0);coverage={gaps:regions,missingArea,coveredArea:total-missingArea,fillPercent:100*(total-missingArea)/total};if(missingArea>0)add('EMPTY_SPACE',`빈 공간 ${regions.length}곳 · 합계 ${numberText(missingArea)}mm²가 남아 있습니다. ${regions.slice(0,3).map((r,i)=>`${i+1}번 ${regionText(r)}`).join(' / ')}${regions.length>3?' 외 '+(regions.length-3)+'곳':''}. 주황색 표시를 확인하고 도형을 이동하거나 허용 치수 안에서 늘려 주세요.`,{missingArea,gapCount:regions.length,regions:regions.slice(0,50)});}
    return report();
  }
  function diagnosticsHtml(report,{serverErrors=[],confirmed=false}={}){
    const errors=[...new Set([...report.errors,...serverErrors])],coverage=report.coverage;
    const json=JSON.stringify({...report.debug,answerConfirmed:confirmed,serverErrors},null,2);
    return `<section class="pd-diagnostics ${errors.length?'has-errors':'is-valid'}" aria-label="도면 상세 검증"><strong>${errors.length?'도면 확인이 필요합니다':'도면 배치 검사를 통과했습니다'}</strong>${coverage?`<p>전체 ${numberText(report.total)}mm² · 채운 면적 ${numberText(coverage.coveredArea)}mm² · 빈 면적 ${numberText(coverage.missingArea)}mm²</p>`:''}${errors.length?`<ul>${errors.slice(0,12).map(message=>`<li>${esc(message)}</li>`).join('')}</ul>${errors.length>12?`<small>추가 ${errors.length-12}건은 상세 검사 정보에서 확인하세요.</small>`:''}`:''}${coverage?.gaps.length?`<div class="pd-gap-list"><b>빈 공간 위치 · 도면 왼쪽 위 기준</b>${coverage.gaps.slice(0,20).map((r,i)=>`<button type="button" data-pd-gap="${i}">${i+1}. ${esc(regionText(r))} · 확대</button>`).join('')}</div>`:''}<details class="pd-debug"><summary>상세 검사 정보 · 관리자 문의용</summary><p>화면 확대율과 관계없이 실제 mm 단위로 검사합니다. 아래 내용을 복사해 전달하실 수 있습니다.</p><button type="button" data-pd-copy-debug>검사 정보 복사</button><pre>${esc(json)}</pre></details></section>`;
  }
  function gaps(layout){
    let regions=[{x:0,y:0,width:layout.width,height:layout.height}];
    for(const p of layout.items){const next=[];for(const r of regions){const x=Math.max(r.x,p.x),y=Math.max(r.y,p.y),x2=Math.min(r.x+r.width,p.x+p.width),y2=Math.min(r.y+r.height,p.y+p.height);if(x>=x2||y>=y2){next.push(r);continue;}
      if(y>r.y)next.push({...r,height:y-r.y});if(y2<r.y+r.height)next.push({...r,y:y2,height:r.y+r.height-y2});if(x>r.x)next.push({x:r.x,y,width:x-r.x,height:y2-y});if(x2<r.x+r.width)next.push({x:x2,y,width:r.x+r.width-x2,height:y2-y});}regions=next;}return regions;
  }
  function equalWidth(config,layout,answers,fields,countRules=[]){
    const next=copy(layout),items=next.items;
    const fail=(summary,details=[])=>{const error=Error(summary+(details.length?' '+details.join(' / '):'')+' 기존 배치는 변경하지 않았습니다.');error.details=details;throw error;};
    if(!items?.length)fail('먼저 도형을 배치해 주세요. 현재 도면에 배치한 모든 도형을 같은 가로로 나눕니다.');
    const w=source(config.width,answers),target=w/items.length;
    const variants=new Map(config.variants.map(v=>[v.key,v])),errors=[];
    if(!integer(target))errors.push(`각 ${numberText(target)}mm는 정수 mm가 아닙니다. 도형 개수 또는 도면 넓이를 변경해 주세요.`);
    items.forEach((item,index)=>{const v=variants.get(item.variantKey);if(!v){errors.push(`${index+1}번 도형의 종류를 사용할 수 없습니다. 현재 설정의 도형으로 다시 추가해 주세요.`);return;}const message=dimensionMessage(v,'width',target,answers,config.fieldLabels);if(message)errors.push(`${index+1}번 도형: ${message}`);});
    if(errors.length)fail(`배치 넓이 ${numberText(w)}mm ÷ ${items.length}개 = 각 ${numberText(target)}mm가 필요합니다.`,errors);
    items.sort((a,b)=>a.x-b.x||a.y-b.y);items.forEach((item,i)=>{item.x=i*target;item.width=target;});
    const report=validate(config,next,answers,fields,true,countRules);
    if(report.errors.length)fail(`각 ${target}mm의 동일넓이 배치를 적용할 수 없습니다.`,report.errors);
    return next;
  }
  function frameSvg(layout,{scale=1,ox=0,oy=0,unit=1}={}){
    const c=layout.snapshot;if(!c)return '';const sx=split(c.width),sy=split(c.height),outerTop=oy-((c.height?.offset||0)<0?sy.leading:0)*scale,outerLeft=ox-((c.width?.offset||0)<0?sx.leading:0)*scale;let out='';
    for(const axis of ['width','height']){const offset=c[axis]?.offset||0;if(!offset)continue;const horizontal=axis==='width',effective=layout[axis],base=effective-offset,{leading,trailing}=split(c[axis]),first=leading*scale,last=trailing*scale,w=layout.width*scale,h=layout.height*scale;
      if(offset<0){if(horizontal)out+=`<rect x="${ox-first}" y="${oy}" width="${first}" height="${h}" fill="#334155"/><rect x="${ox+w}" y="${oy}" width="${last}" height="${h}" fill="#334155"/>`;else out+=`<rect x="${ox}" y="${oy-first}" width="${w}" height="${first}" fill="#334155"/><rect x="${ox}" y="${oy+h}" width="${w}" height="${last}" fill="#334155"/>`;}
      if(offset>0){const attrs='fill="#e0f2fe" fill-opacity=".35" stroke="#334155" stroke-width="'+unit+'" stroke-dasharray="'+(4*unit)+' '+(2*unit)+'"';out+=horizontal?`<rect x="${ox}" y="${oy}" width="${first}" height="${h}" ${attrs}/><rect x="${ox+w-last}" y="${oy}" width="${last}" height="${h}" ${attrs}/>`:`<rect x="${ox}" y="${oy}" width="${w}" height="${first}" ${attrs}/><rect x="${ox}" y="${oy+h-last}" width="${w}" height="${last}" ${attrs}/>`;}
      if(horizontal){const start=ox+(offset<0?-first:first),end=start+base*scale,y=outerTop-76*unit;out+=`<path d="M${start} ${oy}V${y}H${end}V${oy}" fill="none" stroke="#7890a9" stroke-width="${unit}"/><text x="${(start+end)/2}" y="${y-6*unit}" text-anchor="middle" font-size="${15*unit}" font-weight="700" fill="#334155">기준 ${base} mm</text>`;
        for(const [x,label,value] of [[offset<0?ox-first/2:ox+first/2,'왼쪽',leading],[offset<0?ox+w+last/2:ox+w-last/2,'오른쪽',trailing]])if(value>0)out+=`<text x="${x}" y="${outerTop-12*unit}" text-anchor="middle" font-size="${11*unit}" fill="#334155" stroke="white" stroke-width="${3*unit}" paint-order="stroke">${label} ${value} mm</text>`;
      }
      if(!horizontal){const start=oy+(offset<0?-first:first),end=start+base*scale,x=outerLeft-108*unit;out+=`<path d="M${ox} ${start}H${x}V${end}H${ox}" fill="none" stroke="#7890a9" stroke-width="${unit}"/><text x="${x-8*unit}" y="${(start+end)/2}" transform="rotate(-90 ${x-8*unit} ${(start+end)/2})" text-anchor="middle" font-size="${15*unit}" font-weight="700" fill="#334155">기준 ${base} mm</text>`;}
      const text=`기준 ${base}mm ${offset<0?'−':'+'} ${Math.abs(offset)}mm = 배치 ${effective}mm · ${[[horizontal?'좌':'위',leading],[horizontal?'우':'아래',trailing]].filter(([,n])=>n>0).map(([name,n])=>name+' '+n+'mm').join(' · ')} ${offset<0?'제외':'확장'}`;
      out+=`<text x="${ox+w/2}" y="${outerTop-(horizontal?110:132)*unit}" text-anchor="middle" font-size="${12*unit}" font-weight="700" fill="#334155" stroke="white" stroke-width="${3*unit}" paint-order="stroke">${esc(text)}</text>`;
    }return out.replace(/<rect\b[^>]*\/>/g,rect=>/\b(?:width|height)="0"/.test(rect)?'':rect);
  }
  function markFont(m,w,h){if(m.fontSize!=null)return m.fontSize*Math.min(w,h)/1000;const width=Math.abs(m.x2-m.x1)*w/1000,height=Math.abs(m.y2-m.y1)*h/1000,units=[...String(m.text||'')].reduce((sum,c)=>sum+(c.charCodeAt(0)>127?1:.6),0);return Math.max(1,Math.min(Math.max(10,Math.min(w,h)*.07),width/Math.max(1,units),height*.8));}
  function marksSvg(marks,w,h){return (marks||[]).map(m=>{const x=m.x1*w/1000,y=m.y1*h/1000,x2=m.x2*w/1000,y2=m.y2*h/1000,ww=x2-x,hh=y2-y,base='fill="none" stroke="currentColor" vector-effect="non-scaling-stroke"';
    if(m.kind==='LINE')return `<path d="M${x} ${y}L${x2} ${y2}" ${base}/>`;
    if(m.kind==='TEXT')return `<text font-weight="${m.bold?700:400}" font-style="${m.italic?'italic':'normal'}" text-decoration="${m.underline?'underline':'none'}" x="${(x+x2)/2}" y="${(y+y2)/2}" text-anchor="middle" dominant-baseline="central" font-size="${markFont(m,w,h)}" fill="currentColor">${esc(m.text)}</text>`;
    if(m.kind==='RECT')return `<rect x="${Math.min(x,x2)}" y="${Math.min(y,y2)}" width="${Math.abs(ww)}" height="${Math.abs(hh)}" ${base}/>`;
    if(m.kind==='ELLIPSE')return `<ellipse cx="${(x+x2)/2}" cy="${(y+y2)/2}" rx="${Math.abs(ww)/2}" ry="${Math.abs(hh)/2}" ${base}/>`;
    const left=Math.min(x,x2),right=Math.max(x,x2),top=Math.min(y,y2),bottom=Math.max(y,y2),points=m.kind==='TRIANGLE_LEFT'?`${right},${top} ${left},${(top+bottom)/2} ${right},${bottom}`:`${left},${top} ${right},${(top+bottom)/2} ${left},${bottom}`;return `<polygon points="${points}" ${base}/>`;
  }).join('');}
  let measurementSerial=0;
  function measure(layout,{scale=1,ox=0,oy=0,unit=1,showParts=true,showRuler=true,compact=false}={}) {
    const u=unit,s=scale,w=layout.width*s,h=layout.height*s,midX=layout.width/2,midY=layout.height/2;
    const sx=split(layout.snapshot?.width),sy=split(layout.snapshot?.height),negativeX=(layout.snapshot?.width?.offset||0)<0,negativeY=(layout.snapshot?.height?.offset||0)<0;
    const items=layout.items||[],bounds={minX:Math.min(negativeX?-sx.leading:0,...items.map(i=>i.x)),minY:Math.min(negativeY?-sy.leading:0,...items.map(i=>i.y)),maxX:Math.max(layout.width+(negativeX?sx.trailing:0),...items.map(i=>i.x+i.width)),maxY:Math.max(layout.height+(negativeY?sy.trailing:0),...items.map(i=>i.y+i.height))};
    const left=ox+bounds.minX*s,top=oy+bounds.minY*s,right=ox+bounds.maxX*s,bottom=oy+bounds.maxY*s;
    const topOffset=compact&&!showRuler?31:57,leftOffset=compact&&!showRuler?54:78;
    const marker='pd-arrow-'+(++measurementSerial),font=15*u,rulerFont=11*u;
    const line=(x1,y1,x2,y2,color='#b1bfce',arrow=false)=>`<line x1="${x1}" y1="${y1}" x2="${x2}" y2="${y2}" stroke="${color}" stroke-width="${u}" ${arrow?`marker-start="url(#${marker})" marker-end="url(#${marker})"`:''}/>`;
    const label=(x,y,value,rotate=false,color='#334155',dimension=true)=>`<text x="${x}" y="${y}" ${rotate?`transform="rotate(-90 ${x} ${y})"`:''} text-anchor="middle" font-family="sans-serif" font-size="${dimension?font:rulerFont}" font-weight="${dimension?700:400}" data-pd-label="${dimension?'dimension':'axis'}" fill="${color}" stroke="white" stroke-width="${3*u}" paint-order="stroke">${esc(value)}</text>`;
    let markup=`<defs><marker id="${marker}" viewBox="0 0 6 6" refX="6" refY="3" markerWidth="${6*u}" markerHeight="${6*u}" markerUnits="userSpaceOnUse" orient="auto-start-reverse"><path d="M0 0 6 3 0 6" fill="none" stroke="#7890a9" stroke-width="1"/></marker></defs>`;
    function horizontal(x1,x2,y,value,color){markup+=line(x1,oy+h,x1,y+4*u)+line(x2,oy+h,x2,y+4*u)+line(x1,y,x2,y,color,true)+label((x1+x2)/2,y-5*u,value,false,color);}
    function vertical(y1,y2,x,value,color){markup+=line(ox+w,y1,x+4*u,y1)+line(ox+w,y2,x+4*u,y2)+line(x,y1,x,y2,color,true)+label(x+14*u,(y1+y2)/2,value,true,color);}
    markup+=line(ox,top-topOffset*u,ox+w,top-topOffset*u,'#7890a9',true)+line(ox,oy,ox,top-(topOffset+6)*u)+line(ox+w,oy,ox+w,top-(topOffset+6)*u)+label(ox+w/2,top-(topOffset+7)*u,layout.width+' mm');
    markup+=line(left-leftOffset*u,oy,left-leftOffset*u,oy+h,'#7890a9',true)+line(ox,oy,left-(leftOffset+6)*u,oy)+line(ox,oy+h,left-(leftOffset+6)*u,oy+h)+label(left-(leftOffset+9)*u,oy+h/2,layout.height+' mm',true);
    function spans(axis){const result=new Map();for(const item of layout.items||[]){const start=axis==='x'?item.x:item.y,length=axis==='x'?item.width:item.height,key=start+':'+length;if(!result.has(key))result.set(key,{start,length});}return [...result.values()].filter(x=>x.length>0).sort((a,b)=>a.start-b.start||a.length-b.length);}
    function dimensions(axis){const lanes=[];for(const part of spans(axis)){const start=part.start*s,end=(part.start+part.length)*s,center=(start+end)/2,half=Math.max((end-start)/2,(String(part.length).length+3)*font*.32+16*u);let lane=0;while(lanes[lane]!=null&&lanes[lane]>center-half+.1)lane++;lanes[lane]=center+half;if(axis==='x')horizontal(ox+start,ox+end,bottom+(33+lane*28)*u,(Math.round(part.length*1e6)/1e6)+' mm','#475569');else vertical(oy+start,oy+end,right+(36+lane*28)*u,(Math.round(part.length*1e6)/1e6)+' mm','#475569');}return lanes.length;}
    const xLanes=showParts?dimensions('x'):0,yLanes=showParts?dimensions('y'):0;
    let major=100,minor=10;
    while(major*s/u<28)major*=10;
    if(minor*s/u<3)minor=major;
    while(Math.max(bounds.maxX-bounds.minX,bounds.maxY-bounds.minY)/minor>2500)minor*=10;
    if(showRuler){
      for(const axis of ['x','y']){const low=axis==='x'?bounds.minX-midX:midY-bounds.maxY,high=axis==='x'?bounds.maxX-midX:midY-bounds.minY;let lastLabel=-Infinity;
        for(let value=Math.ceil(low/minor)*minor;value<=high;value+=minor){const big=value%major===0,x=axis==='x'?ox+(value+midX)*s:left-8*u,y=axis==='y'?oy+(midY-value)*s:top-8*u;markup+=`<circle cx="${x}" cy="${y}" r="${(big?1.8:.7)*u}" fill="${big?'#8397ae':'#c1ccd9'}"/>`;
          const position=axis==='x'?x:-y;if(big&&position-lastLabel>=28*u){markup+=axis==='x'?label(x,top-21*u,value,false,'#62758c',false):label(left-32*u,y+3*u,value,false,'#62758c',false);lastLabel=position;}
        }
      }
      // Origin labels live on the outer rulers. No coordinate text or axes cover the furniture.
      markup+=label(right+10*u,top-21*u,'+X',false,'#62758c',false)+label(left-32*u,top-39*u,'+Y',false,'#62758c',false);
    }
    return {markup,extent:{left:Math.max(leftOffset+32,layout.snapshot?.height?.offset?142:0)*u-bounds.minX*s,top:Math.max(topOffset+28,layout.snapshot?.width?.offset||layout.snapshot?.height?.offset?154:0)*u-bounds.minY*s,right:Math.max(70,58+yLanes*28)*u+(bounds.maxX-layout.width)*s,bottom:Math.max(54,40+xLanes*28)*u+(bounds.maxY-layout.height)*s},major,minor,markerId:marker,bounds};
  }
  function svg(layout,config=layout?.snapshot,labels=true,showRuler=true){
    if(!layout||!config)return '';const w=layout.width,h=layout.height,u=Math.max(w,h)/900,guide=measure(layout,{unit:u,showParts:labels,showRuler}),p=guide.extent,variants=new Map((config.variants||[]).map(v=>[v.key,v]));
    return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="${-p.left} ${-p.top} ${w+p.left+p.right} ${h+p.top+p.bottom}" role="img" aria-label="중앙 원점 정면 배치 도면 ${w} × ${h} mm"><rect x="0" y="0" width="${w}" height="${h}" fill="white" stroke="#334155" stroke-width="1.5" vector-effect="non-scaling-stroke"/>${layout.items.map(x=>{const v=variants.get(x.variantKey);if(!v)return '';return `<g transform="translate(${x.x} ${x.y})" color="#334155">${v.shape==='ELLIPSE'?`<ellipse cx="${x.width/2}" cy="${x.height/2}" rx="${x.width/2}" ry="${x.height/2}"`:`<rect x="0" y="0" width="${x.width}" height="${x.height}"`} fill="#f1f5f9" stroke="#334155" vector-effect="non-scaling-stroke"/>${marksSvg(v.marks,x.width,x.height)}</g>`;}).join('')}${frameSvg(layout,{unit:u})}${guide.markup}</svg>`;
  }
  return {split,workText,equalWidth,frameSvg,copy,integer,esc,id,source,sizeStep,bounds,resize,countText,variantName,dimensionMessage,numberText,regionText,diagnosticsHtml,matches,available,overlap,validate,gaps,markFont,marksSvg,measure,svg};
});
