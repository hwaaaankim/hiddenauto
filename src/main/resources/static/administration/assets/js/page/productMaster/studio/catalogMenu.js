(function(S){
  'use strict';
  S.catalogFilter = (collections) => {
    const p=new URLSearchParams(location.search),category=p.get('category'),series=p.get('series');
    return collections.filter(c=>!category||c.key===category).map(c=>({...c,series:c.series.filter(s=>!series||s.key===series)})).filter(c=>c.series.length);
  };
  S.representativePrice = card => !card.nonStandard && card.representativePrice!=null
    ? `<p class="hb-representative-price" title="시리즈 대표가격 · VAT 별도 · 최종 가격은 제품 선택 후 확인해 주세요."><strong>${S.e(Number(card.representativePrice).toLocaleString('ko-KR'))}<span>원</span></strong>${card.priceText?`<span>${S.e(card.priceText)}</span>`:''}</p>` : '';
  S.catalogMenu = ({root,load}) => {
    const header=document.querySelector('.hb-header');if(!header||header.querySelector('.hb-product-menu'))return;
    const nav=document.createElement('nav');nav.className='hb-product-menu';nav.setAttribute('aria-label','제품 분류 메뉴');
    header.append(nav);
    const resize=new ResizeObserver(()=>document.documentElement.style.setProperty("--hb-header-height",header.getBoundingClientRect().height+"px"));resize.observe(header);
    let sequence=0,openItem=null;
    const url=(custom,category,series)=>{const u=new URL(root,location.origin);if(custom)u.searchParams.set('kind','custom');if(category)u.searchParams.set('category',category);if(series)u.searchParams.set('series',series);return u.pathname+u.search;};
    function close(){sequence++;if(openItem){openItem.button.setAttribute('aria-expanded','false');openItem.panel.inert=true;openItem.item.classList.remove('is-open');delete openItem.button.dataset.hoverOpened;openItem=null;}}
    function link(parent,text,href,cls){const a=document.createElement('a');a.textContent=text;a.href=href;if(cls)a.className=cls;parent.append(a);return a;}
    for(const custom of [false,true]){
      const item=document.createElement('div');item.className='hb-menu-item';
      const button=document.createElement('button');button.type='button';button.textContent=custom?'비규격':'규격';button.setAttribute('aria-expanded','false');button.setAttribute('aria-controls',custom?'hb-custom-menu':'hb-standard-menu');
      const panel=document.createElement('div');panel.id=button.getAttribute('aria-controls');panel.className='hb-mega-menu';panel.inert=true;
      const inner=document.createElement('div');inner.className='hb-mega-inner';panel.append(inner);item.append(button,panel);nav.append(item);
      let promise=null;
      function fill(data){
        inner.replaceChildren();link(inner,custom?'비규격 전체보기 →':'규격 전체보기 →',url(custom), 'hb-menu-all');
        const grid=document.createElement('div');grid.className='hb-menu-categories';inner.append(grid);
        for(const collection of data){
          const section=document.createElement('section');grid.append(section);link(section,collection.category+' 전체',url(custom,collection.key),'hb-menu-category');
          for(const series of collection.series)link(section,series.series,url(custom,collection.key,series.key));
        }
        if(!data.length){const p=document.createElement('p');p.textContent='현재 선택 가능한 시리즈가 없습니다.';grid.append(p);}
      }
      async function open(){
        if(openItem?.item===item)return;close();const id=++sequence;
        openItem={item,button,panel};item.classList.add('is-open');panel.inert=false;button.setAttribute('aria-expanded','true');
        if(!promise){inner.textContent='시리즈 메뉴를 불러오는 중입니다…';promise=load(custom).then(data=>{fill(data||[]);return data;}).catch(error=>{promise=null;inner.replaceChildren();link(inner,custom?'비규격 전체보기 →':'규격 전체보기 →',url(custom),'hb-menu-all');const p=document.createElement('p');p.textContent=error.message;inner.append(p);const retry=document.createElement('button');retry.type='button';retry.textContent='다시 불러오기';retry.onclick=()=>{close();void open();};inner.append(retry);});}
        await promise;if(id!==sequence)return;
      }
      item.addEventListener('pointerenter',event=>{if(event.pointerType!=='touch'&&openItem?.item!==item){void open();button.dataset.hoverOpened='true';}});
      button.onclick=()=>{if(openItem?.item===item){if(button.dataset.hoverOpened){delete button.dataset.hoverOpened;return;}close();}else void open();};
      button.addEventListener('keydown',event=>{if(event.key==='ArrowDown'){event.preventDefault();delete button.dataset.hoverOpened;void open().then(()=>inner.querySelector('a')?.focus());}});
    }
    nav.addEventListener('pointerleave',event=>{if(event.pointerType!=='touch')close();});
    nav.addEventListener('focusout',()=>queueMicrotask(()=>{if(!nav.contains(document.activeElement))close();}));
    document.addEventListener('click',event=>{if(!nav.contains(event.target))close();});
    document.addEventListener('keydown',event=>{if(event.key==='Escape'&&openItem){const button=openItem.button;close();button.focus();}});
  };
})(window.PMS);
