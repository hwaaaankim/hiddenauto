
(function (S) {
  'use strict';
  const esc=S.e, clamp=(x,a,b)=>Math.max(a,Math.min(b,x));
  const button=(id,label,primary=false)=>`<button type="button" data-act="${id}" class="${primary?'gi-primary':''}">${label}</button>`;
  const guide='권장 제작 규격 1000 × 1000 px · 1:1 정사각형 · PNG 저장 · 투명도 유지';
  function frame(title,wide=false){
    const d=document.createElement('dialog');
    d.className='gi'+(wide?' gi-wide':'');
    d.setAttribute('aria-label',title);
    d.innerHTML=`<header><strong>${esc(title)}</strong><button type="button" data-act="close" aria-label="닫기">×</button></header><main></main><footer></footer>`;
    document.body.append(d);
    d.addEventListener('close',()=>d.remove(),{once:true});
    return d;
  }
  function handler(d,actions){
    d.oncancel=e=>{e.preventDefault();if(!d.inert)actions.close();};
    d.onclick=async e=>{
      const b=e.target.closest('[data-act]');
      if(!b||d.inert)return;
      try{await actions[b.dataset.act]?.(b);}catch(err){alert(err.message);}
    };
  }
  S.seriesGallery=async custom=>{
    const rows=await S.request('/series-order?custom='+custom);
    if(!rows.length)return S.toast('등록된 시리즈가 없습니다.');
    const d=frame(`${custom?'비규격':'규격'} · 시리즈 대표이미지`,true);
    const q=s=>d.querySelector(s);
    q('main').innerHTML=`<div class="gi-picker"><label>대분류<select id="gi-cat"></select></label><label>시리즈<select id="gi-series"></select></label></div>
      <div class="gi-help"><b>${guide}</b><br>JPG · PNG · WebP / 장당 20 MB 이하. 편집 없이 등록하면 비율을 유지하고 여백은 투명하게 둡니다. 체크무늬는 투명 영역이며 저장되지 않습니다.</div>
      <input hidden multiple type="file" accept="image/jpeg,image/png,image/webp">
      <div class="gi-bar"><strong id="gi-total"></strong>${button('add','＋ 이미지 선택')}</div>
      <div class="gi-grid"></div><p role="status"></p>`;
    q('footer').innerHTML=button('close','닫기')+button('save','이미지 저장',true);
    const cat=q('#gi-cat'),sel=q('#gi-series'),picker=q('[type=file]'),status=q('[role=status]'),grid=q('.gi-grid');
    const path=()=>`/series-images/${custom}/${cat.value}/${sel.value}`;
    let items=[],before=[],dirty=false,prev=[],busy=false,ready=false;
    const free=item=>{if(item.blob)URL.revokeObjectURL(item.url);};
    const discard=()=>!dirty||confirm('저장하지 않은 변경을 취소하시겠습니까?');
    const setBusy=v=>{
      busy=v;
      [cat,sel,...d.querySelectorAll('button')].forEach(b=>b.disabled=v);
      q('[data-act=save]').disabled=v||!dirty||!ready;
      q('[data-act=add]').disabled=v||!ready;
    };
    function render(msg=''){
      q('#gi-total').textContent=`등록 이미지 ${items.length}장`;
      grid.innerHTML=items.map((it,i)=>`<article data-i="${i}"><img src="${esc(it.url)}" alt="시리즈 이미지 ${i+1}">
        <button data-act="remove" aria-label="${i+1}번 이미지 등록 해제">×</button>
        <div><button type="button" data-act="main" aria-pressed="${!i}">${i?'메인 지정':'✓ 메인'}</button>${button('edit','편집')}</div></article>`).join('');
      status.textContent=msg||(dirty?'변경 사항을 반영하려면 이미지 저장을 눌러 주세요.':items.length?'메인 이미지를 목록과 상세 첫 장에 표시합니다.':'등록한 이미지가 없으면 기존 제품 이미지를 사용합니다.');
      setBusy(false);
    }
    function fromIds(ids){
      items.forEach(free);
      items=ids.map(id=>({id,url:S.base+'/assets/series/0/'+id}));
      before=ids; dirty=false;ready=true;
    }
    async function load(category){
      if(!discard()){[cat.value,sel.value]=prev;return;}
      if(category)sel.replaceChildren(...rows.filter(r=>String(r.categoryId)===cat.value).map(r=>new Option(r.series,r.seriesId)));
      prev=[cat.value,sel.value]; ready=false;dirty=false;
      items.forEach(free);items=[];grid.innerHTML='';q('#gi-total').textContent='조회 중…';status.textContent='';
      setBusy(true);
      try{fromIds(await S.request(path()));render();}
      catch(err){render(err.message+' 창을 다시 열어 주세요.');}
    }
    for(const [id,label] of new Map(rows.map(r=>[r.categoryId,r.category])))cat.add(new Option(label,id));
    cat.onchange=()=>load(true);sel.onchange=()=>load(false);
    const index=b=>Number(b.closest('article').dataset.i);
    async function process(files,replace=-1){
      setBusy(true);
      try{
        for(let i=0;i<files.length;i++){
          const file=files[i];
          try{
            if(file.size>20*1024**2||!['image/jpeg','image/png','image/webp'].includes(file.type))throw Error('20 MB 이하의 JPG, PNG, WebP를 선택해 주세요.');
            const url=URL.createObjectURL(file),img=new Image();
            let blob;
            try{
              img.src=url;await new Promise((ok,fail)=>{img.onload=ok;img.onerror=()=>fail(Error('이미지를 읽을 수 없습니다.'));});
              if(img.naturalWidth*img.naturalHeight>64000000)throw Error('6400만 화소 이하로 줄여 주세요.');
              await img.decode();
              blob=await editor(img,file.name, i+1,files.length,replace>=0);
            }finally{URL.revokeObjectURL(url);}
            if(blob===false)break;
            if(!blob)continue;
            const item={blob,url:URL.createObjectURL(blob),source:items[replace]?.source || file};
            if(replace<0)items.push(item);
            else {free(items[replace]);items[replace]=item;}
            dirty=true;
            render();setBusy(true);
          }catch(err){alert(file.name+' · '+(err.message||'파일을 읽을 수 없습니다.'));}
        }
      }finally{render();}
    }
    picker.onchange=()=>{const files=[...picker.files];picker.value='';if(files.length)process(files);};
    handler(d,{
      close(){if(!busy&&discard()){items.forEach(free);d.close();}},
      add(){picker.click();},
      remove(b){free(items.splice(index(b),1)[0]);dirty=true;render();},
      main(b){const i=index(b);if(i){items.unshift(items.splice(i,1)[0]);dirty=true;render();}},
      async edit(b){
        const i=index(b);
        setBusy(true);
        try{
          if(items[i].source){
            if(confirm('원본을 다시 불러오시겠습니까? 취소를 누르면 현재 편집 결과에서 이어서 작업합니다.')){
              await process([items[i].source],i);return;
            }
          }
          const response=await fetch(items[i].url);
          if(!response.ok)throw Error('이미지를 불러오지 못했습니다.');
          const saved=await response.blob();
          await process([new File([saved],'이미지 '+(i+1),{type:saved.type})],i);
        }finally{setBusy(false);}
      },
      async save(){
        if(!dirty||!ready||busy)return;
        if(!items.length&&!confirm('시리즈 이미지를 모두 해제하고 기존 제품 이미지를 사용하시겠습니까?'))return;
        const body=new FormData();let n=0;
        body.append('before',before.join(','));
        body.append('order',items.map(item=>{
          if(item.id)return item.id;
          body.append('files',item.blob,'series.png');return 'new:'+n++;
        }).join(','));
        setBusy(true);status.textContent='저장 중…';
        try{fromIds(await S.request(path(),'POST',body));render('저장했습니다.');}
        catch(err){
          status.textContent=err.status===413||/413/.test(err.message)?'업로드 용량이 서버 한도를 넘었습니다. 사진을 나누어 저장해 주세요.':err.message;
          setBusy(false);status.scrollIntoView({block:'nearest'});
        }
      }
    });
    d.showModal();await load(true);
  };

  function editor(img,name,num,total,edit){
    return new Promise((resolve,reject)=>{
      const W=img.naturalWidth,H=img.naturalHeight;
      const d=frame(`이미지 ${num} / ${total}`,true), q=s=>d.querySelector(s);
      const main=q('main'),foot=q('footer');
      const title=`<div class="gi-name">${esc(name)} · ${W} × ${H} px</div>`;
      let crop={x:0,y:0,w:W,h:H},pos={},place=false,canvas,drag,view,previousCrop,previousPlacement;
      const history=[];
      const remember=()=>{
        q(".gi-warning").hidden=true;
        const snapshot=JSON.stringify(place?pos:crop);
        if(history.at(-1)!==snapshot)history.push(snapshot);
        if(history.length>60)history.shift();
      };
      function undo(){
        q(".gi-warning").hidden=true;
        if(!history.length)return;
        const state=JSON.parse(history.pop());
        if(place)pos=state;else crop=state;
        draw();
      }
      function zoom(up,anchor){
        scale(up?Math.max(pos.w+1,pos.w*1.1):Math.min(pos.w-1,pos.w/1.1),anchor);
      }
      function overlap(){
        return Math.max(0,Math.min(1000,pos.x+pos.w)-Math.max(0,pos.x))*
          Math.max(0,Math.min(1000,pos.y+pos.h)-Math.max(0,pos.y));
      }
      function warn(text){
        const node=q('.gi-warning');
        if(node){node.textContent=text;node.hidden=false;}
        else alert(text);
      }
      function done(result){d.close();resolve(result);}
      function fit(fill=false){
        const k=(fill?Math.max:Math.min)(1000/crop.w,1000/crop.h);
        pos={w:Math.round(crop.w*k)||1,h:Math.round(crop.h*k)||1};center();
      }
      function center(){pos.x=Math.round((1000-pos.w)/2);pos.y=Math.round((1000-pos.h)/2);}
      function scale(w,a={x:500,y:500}){
        const width=clamp(Math.round(w),1,Math.max(10000,crop.w,Math.ceil(1000*crop.w/crop.h)));
        const height=Math.max(1,Math.round(width*crop.h/crop.w));
        pos={x:Math.round(a.x+(pos.x-a.x)*width/pos.w),y:Math.round(a.y+(pos.y-a.y)*height/pos.h),w:width,h:height};
        constrain();
      }
      function constrain(){
        pos.x=clamp(pos.x,1-pos.w,999);pos.y=clamp(pos.y,1-pos.h,999);
      }
      function output(ctx){
        // Draw on a fresh transparent export canvas. Preview guides stay on screen only.
        ctx.imageSmoothingQuality='high';
        ctx.drawImage(img,crop.x,crop.y,crop.w,crop.h,pos.x,pos.y,pos.w,pos.h);
      }
      function finish(){
        if(overlap()<1000){
          if(!place)stage(true);
          warn('보이는 면적이 0.1% 미만입니다. 중앙 정렬 또는 전체 맞춤으로 제품을 확인해 주세요.');
          return;
        }
        const out=document.createElement('canvas');out.width=out.height=1000;
        const ctx=out.getContext('2d');
        output(ctx);
        const rgba=ctx.getImageData(0,0,1000,1000).data;
        let visible=0,ink=0;
        for(let i=0;i<rgba.length;i+=4){
          if(!rgba[i+3])continue;
          visible++;
          if(Math.min(rgba[i],rgba[i+1],rgba[i+2])<255&&++ink>=64)break;
        }
        if(visible<64||(visible===1000000&&ink<64)){
          if(!place)stage(true);
          warn('이미지가 비어 있거나 흰색으로만 채워져 있습니다. 자르기와 배치를 확인해 주세요.');
          return;
        }
        if(overlap()<20000&&!confirm('이미지가 전체 면적의 2% 미만입니다. 이대로 적용하시겠습니까?'))return;
        d.inert=true;
        out.toBlob(blob=>{
          if(blob)done(blob);else{d.close();reject(Error('저장 이미지를 생성하지 못했습니다.'));}
        },'image/png');
      }
      function stage(isPlace){
        d.classList.add('gi-wide');
        if(place&&!isPlace){previousCrop=JSON.stringify(crop);previousPlacement={...pos};}
        place=isPlace;drag=null;history.length=0;
        if(place){
          if(previousCrop===JSON.stringify(crop))pos={...previousPlacement};
          else fit();
        }
        main.scrollTop=0;
        main.innerHTML=title+`<div class="gi-stage"><canvas aria-label="${place?'배치 미리보기':'자르기 영역'}"></canvas><aside>
          <small>${place?'02 / 02':'01 / 02'}</small><h3>${place?'이미지 배치':'이미지 자르기'}</h3>
          <p>${place?'드래그로 이동 · 휠로 확대 및 축소 · 방향키 1px 이동 (Shift 10px)':'모서리나 테두리 손잡이를 끌어 크기를 조절하세요. 방향키로 1px씩 이동합니다.'}</p>
          <div class="gi-inputs">${['왼쪽 X','위쪽 Y','너비','높이'].map((label,i)=>`<label>${label} (px)<input type="number" step="1" data-key="${'xywh'[i]}"></label>`).join('')}</div>
          ${place?`<label>확대율 (%)<input type="number" step="any" data-key="zoom" min="0.01"></label>
          <div class="gi-inputs">${button('minus','− 축소')+button('plus','＋ 확대')+button('fit','전체 맞춤')+button('fill','꽉 채우기')+button('center','중앙 정렬')+button('actual','원본 크기')}</div>
          <label class="gi-check"><input type="checkbox" checked> 눈금 · 가이드 표시</label><div class="gi-edges"></div>`:button('reset','전체 선택')}
          <p class="gi-note"></p></aside></div>`;
        foot.innerHTML='<div class="gi-warning" role="alert" hidden></div>'+button('undo','실행 취소')+button('close',total>1?'작업 취소':'취소')+(place?button('crop','이전')+button('apply',num<total?'적용 후 다음 이미지':'적용',true):button('place','다음 · 배치',true));
        canvas=q('canvas');
        canvas.tabIndex=0;
        canvas.onkeydown=e=>{
          const step=e.shiftKey?10:1;
          const axis={ArrowLeft:['x',-1],ArrowRight:['x',1],ArrowUp:['y',-1],ArrowDown:['y',1]}[e.key];
          if(!axis)return;
          e.preventDefault();remember();
          const [key,sign]=axis;
          if(place){pos[key]+=step*sign;constrain();}
          else crop[key]=clamp(crop[key]+step*sign,0,key==='x'?W-crop.w:H-crop.h);
          draw();
        };
        d.onkeydown=e=>{
          if((e.ctrlKey||e.metaKey)&&e.key.toLowerCase()==='z'&&!e.target.matches('input')){
            e.preventDefault();undo();
          }
        };
        canvas.onpointerdown=start;canvas.onpointermove=move;
        canvas.onpointerup=canvas.onlostpointercapture=canvas.onpointercancel=()=>drag=null;
        canvas.onwheel=e=>{
          if(!place)return;
          e.preventDefault();remember();zoom(e.deltaY<0,point(e));draw();
        };
        main.querySelectorAll('[data-key]').forEach(input=>{
          input.onchange=()=>{
            const k=input.dataset.key,v=input.valueAsNumber;
            if(!Number.isFinite(v)){draw();return;}
            remember();
            const n=Math.round(v);
            if(place){
              if(k==='x'||k==='y'){pos[k]=n;constrain();}
              else scale(k==='zoom'?v*crop.w/100:k==='w'?n:n*crop.w/crop.h);
            }else{
              if(k==='x')crop.x=clamp(n,0,W-1);
              if(k==='y')crop.y=clamp(n,0,H-1);
              crop.w=clamp(k==='w'?n:crop.w,1,W-crop.x);
              crop.h=clamp(k==='h'?n:crop.h,1,H-crop.y);
            }
            draw();
          };
          input.onkeydown=e=>{if(e.key==='Enter')input.blur();};
        });
        if(place)q('[type=checkbox]').onchange=draw;
        observer.disconnect();observer.observe(canvas);draw();
      }
      const observer=new ResizeObserver(()=>{if(d.open)draw(true);});
      d.addEventListener('close',()=>observer.disconnect());
      function draw(resizing=false){
        q('[data-act=undo]').disabled=!history.length;
        const w=canvas.clientWidth,h=canvas.clientHeight;
        const a=place?1000:W,b=place?1000:H,k=Math.min((w-70)/a,(h-66)/b);
        if(k<=0)return;
        const x=(w-a*k)/2,y=(h-b*k)/2;
        view={x,y,k};
        const dpi=Math.min(2,window.devicePixelRatio||1);
        canvas.width=Math.round(w*dpi);canvas.height=Math.round(h*dpi);
        const c=canvas.getContext('2d');c.scale(dpi,dpi);
        const guides=!place||q('[type=checkbox]').checked;
        const box=place?pos:crop;
        const L=x+box.x*k,T=y+box.y*k,R=L+box.w*k,B=T+box.h*k;
        c.save();
        c.beginPath();c.rect(x,y,a*k,b*k);c.clip();
        c.fillStyle='#fff';c.fillRect(x,y,a*k,b*k);
        c.fillStyle='#dce2ea';
        for(let row=0;row*10<b*k;row++)
          for(let col=row%2;col*10<a*k;col+=2)c.fillRect(x+col*10,y+row*10,10,10);
        c.restore();
        c.save();c.translate(x,y);c.scale(k,k);
        c.beginPath();c.rect(0,0,a,b);c.clip();
        if(place)output(c);else c.drawImage(img,0,0,W,H);
        c.restore();
        function line(x1,y1,x2,y2){
          c.beginPath();c.moveTo(x1,y1);c.lineTo(x2,y2);c.stroke();
        }
        if(guides){
          c.strokeStyle='#748299';c.fillStyle='#42516a';c.font='10px sans-serif';
          const step=[1,2,5,10,20,25,50,100,200,250,500,1000,2000,5000,10000,20000,50000,100000].find(n=>n*k>=40)||Math.max(a,b);
          c.textAlign='center';
          for(let i=0;i<=a;i+=step/5){
            const tick=Math.abs(i/step-Math.round(i/step))<0.00001;
            line(x+i*k,y-2,x+i*k,y-(tick?9:5));if(tick)c.fillText(Math.round(i),x+i*k,y-13);
          }
          c.textAlign='right';
          for(let i=0;i<=b;i+=step/5){
            const tick=Math.abs(i/step-Math.round(i/step))<0.00001;
            line(x-2,y+i*k,x-(tick?9:5),y+i*k);if(tick)c.fillText(Math.round(i),x-10,y+i*k+3);
          }
          c.strokeStyle='#2563eb';c.lineWidth=1.5;
          if(!place){
            c.fillStyle='rgba(10,24,48,.56)';c.beginPath();c.rect(x,y,a*k,b*k);c.rect(L,T,R-L,B-T);c.fill('evenodd');
            c.strokeRect(L,T,R-L,B-T);c.fillStyle='#fff';
            for(const [cx,cy] of handles()){
              const px=x+cx*k,py=y+cy*k;
              c.fillRect(px-5,py-5,10,10);c.strokeRect(px-5,py-5,10,10);
            }
          }else{
            c.setLineDash([4,4]);c.strokeStyle='#3373df99';
            line(w/2,y,w/2,y+b*k);line(x,h/2,x+a*k,h/2);c.setLineDash([]);
            c.lineWidth=2;
            margins().forEach(([label,v],i)=>{
              c.strokeStyle=v>0?'#da831d':'#00896d';
              line(...[[x,y,x,y+b*k],[x+a*k,y,x+a*k,y+b*k],[x,y,x+a*k,y],[x,y+b*k,x+a*k,y+b*k]][i]);
            });
          }
        }
        main.querySelectorAll('[data-key]').forEach(i=>{if(resizing===true&&i===document.activeElement)return;i.value=i.dataset.key==='zoom'?+(100*pos.w/crop.w).toFixed(2):box[i.dataset.key];});
        if(place)q('.gi-edges').innerHTML=margins().map(([l,v])=>`<span class="${v>0?'gap':''}">${l} ${v===0?'맞닿음':Math.abs(v)+'px '+(v>0?'여백':'잘림')}</span>`).join('');
        q('.gi-note').textContent=place?`출력 1000 × 1000 px${pos.w>crop.w?' · 확대 시 선명도가 낮아질 수 있습니다.':''}`:`선택 영역 ${crop.w} × ${crop.h} px`;
      }
      function margins(){return [['좌',pos.x],['우',1000-pos.x-pos.w],['상',pos.y],['하',1000-pos.y-pos.h]];}
      function handles(){
        const {x,y,w,h}=crop;
        return [[x,y,'nw'],[x+w,y,'ne'],[x,y+h,'sw'],[x+w,y+h,'se'],[x+w/2,y,'n'],[x+w/2,y+h,'s'],[x,y+h/2,'w'],[x+w,y+h/2,'e']];
      }
      function point(e){const r=canvas.getBoundingClientRect();return {x:(e.clientX-r.left-view.x)/view.k,y:(e.clientY-r.top-view.y)/view.k};}
      function hit(p){
        if(place)return 'move';
        const edge=handles().find(([x,y])=>Math.hypot(x-p.x,y-p.y)*view.k<12);
        if(edge)return edge[2];
        const {x,y,w,h}=crop;
        return p.x>=x&&p.x<=x+w&&p.y>=y&&p.y<=y+h?'move':'draw';
      }
      function start(e){
        if(!view||drag||e.button!==0)return;
        canvas.focus({preventScroll:true});
        const p=point(e);
        if(!place&&hit(p)==='draw'&&(p.x<0||p.y<0||p.x>W||p.y>H))return;
        remember();drag={p,action:hit(p),box:{...(place?pos:crop)},id:e.pointerId};
        canvas.setPointerCapture(e.pointerId);
      }
      function move(e){
        if(!view)return;
        const p=point(e);
        if(!drag){const a=hit(p);canvas.style.cursor=a==='move'?'move':a==='draw'?'crosshair':a+'-resize';return;}
        if(drag.id!==e.pointerId)return;
        const {action:a,box:o,p:start}=drag;
        const dx=Math.round(p.x-start.x),dy=Math.round(p.y-start.y);
        if(place){
          const snap=(n,size)=>[0,1000-size,Math.round((1000-size)/2)].find(t=>Math.abs(n-t)*view.k<4)??n;
          pos.x=snap(o.x+dx,o.w);pos.y=snap(o.y+dy,o.h);constrain();
        }else if(a==='move'){
          crop.x=clamp(o.x+dx,0,W-o.w);crop.y=clamp(o.y+dy,0,H-o.h);
        }else if(a==='draw'){
          const x=clamp(Math.round(Math.min(start.x,p.x)),0,W-1),y=clamp(Math.round(Math.min(start.y,p.y)),0,H-1);
          crop={x,y,w:clamp(Math.round(Math.max(start.x,p.x))-x,1,W-x),h:clamp(Math.round(Math.max(start.y,p.y))-y,1,H-y)};
        }else{
          const x=a.includes('w')?clamp(o.x+dx,0,o.x+o.w-1):o.x,y=a.includes('n')?clamp(o.y+dy,0,o.y+o.h-1):o.y;
          crop={x,y,w:clamp(o.x+o.w-x+(a.includes('e')?dx:0),1,W-x),h:clamp(o.y+o.h-y+(a.includes('s')?dy:0),1,H-y)};
        }
        draw();
      }
      handler(d,{
        close:()=>done(false),skip:()=>done(null),crop:()=>stage(false),place:()=>stage(true),
        undo,apply:finish,plain(){fit();finish();},reset(){remember();crop={x:0,y:0,w:W,h:H};draw();},
        plus(){remember();zoom(true);draw();},minus(){remember();zoom(false);draw();},
        actual(){remember();scale(crop.w);draw();},center(){remember();center();draw();},
        fit(){remember();fit();draw();},fill(){remember();fit(true);draw();}
      });
      d.showModal();
      if(edit)stage(false);
      else{
        d.classList.remove('gi-wide');
        main.innerHTML=title+`<img class="gi-preview" alt="선택한 이미지"><h3>${num>1?'다음 이미지를 편집하시겠습니까?':'이미지를 편집하시겠습니까?'}</h3><p>${guide}<br>편집 없이 등록하면 잘리는 부분 없이 중앙에 맞춥니다.</p>`;
        q('img').src=img.src;
        foot.innerHTML=(total>1?button('skip','건너뛰기'):'')+button('plain','편집 없이 등록')+button('crop','편집하기',true);
      }
    });
  }

})(window.PMS);
