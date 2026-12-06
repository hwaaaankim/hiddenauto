(function(S){
  'use strict';
  const e=S.e;
  S.mountOrderCompanies=async function(root,product,onSaved=()=>{}){
    const card=document.createElement('section');card.className='pms-panel pm-order-companies';
    card.innerHTML='<div class="pms-panel-body">주문 가능 업체 설정을 불러오는 중입니다.</div>';root.prepend(card);
    let policy,opening=false;
    async function load(){
      try{policy=await S.request(`/products/${product.id}/order-companies`);render();}
      catch(ex){card.innerHTML=`<div class="pms-panel-body"><p class="pms-error">${e(ex.message)}</p><button type="button" data-retry>업체 설정 다시 불러오기</button></div>`;card.querySelector('[data-retry]').onclick=load;}
    }
    function render(){
      card.innerHTML=`<div class="pms-panel-body"><label class="pms-check"><input type="checkbox" data-restricted ${policy.restricted?'checked':''}>특정 업체만 주문 가능</label><p class="pms-help">${policy.restricted?`지정 업체 ${policy.companies.length}곳만 고객 화면에서 이 제품을 조회하고 발주할 수 있습니다.`:'전체 업체에서 이 제품을 조회하고 발주할 수 있습니다.'}</p>${policy.restricted?`<p class="pm-order-company-names">${policy.companies.map(c=>e(c.name)).join(' · ')||'허용 업체가 없어 모든 고객의 주문이 제한됩니다. 업체를 다시 지정해 주세요.'}</p>`:''}<button type="button" data-edit-companies>주문 가능 업체 설정</button></div>`;
      card.querySelector('[data-restricted]').onchange=event=>{const restricted=event.target.checked;event.target.checked=policy.restricted;open(restricted);};
      card.querySelector('[data-edit-companies]').onclick=()=>open(policy.restricted);
    }
    async function open(restricted){
      if(opening)return;opening=true;
      // An unrelated product save can have changed the version while this panel remained mounted.
      let latest;
      try{latest=await S.request(`/products/${product.id}/order-companies`);}catch(ex){opening=false;S.toast(ex.message);return;}
      opening=false;
      const selected=new Map(latest.companies.map(c=>[c.id,c]));let timer,sequence=0;
      const d=S.dialog('주문 가능 업체 설정',`<div class="pm-company-picker"><label class="pms-check"><input type="checkbox" data-picker-enabled ${restricted?'checked':''}>특정 업체만 주문 가능</label><p class="pms-help">체크하면 아래 등록한 Company만 이 제품을 볼 수 있고 발주할 수 있습니다. 체크를 해제하고 저장하면 전체 업체에 공개됩니다.</p><div data-picker-search><label>거래처명 검색<input type="search" data-company-search maxlength="100" autocomplete="off" placeholder="거래처명을 입력해 주세요"></label><div data-company-results class="pm-company-results" aria-live="polite"></div><div class="pm-company-selection-heading"><h3>등록할 거래처 <span data-company-count></span></h3><button type="button" data-clear-companies>전체 비우기</button></div><label class="pm-selected-search">등록한 거래처에서 찾기<input type="search" data-selected-filter autocomplete="off" maxlength="100" placeholder="거래처명 또는 사업자번호"></label><div data-company-selected class="pm-company-selected"></div></div><p data-picker-error class="pms-error" role="alert"></p><div class="pms-actions"><button type="button" data-picker-save class="primary">업체 설정 저장</button><button type="button" data-picker-cancel>취소</button></div></div>`);
      const enabled=d.querySelector('[data-picker-enabled]'),search=d.querySelector('[data-company-search]'),results=d.querySelector('[data-company-results]'),error=d.querySelector('[data-picker-error]');
      const selectedFilter=d.querySelector('[data-selected-filter]');
      selectedFilter.oninput=()=>paint();
      function paint(){
        d.querySelector('[data-company-count]').textContent=selected.size+'곳';
        d.querySelector('[data-clear-companies]').disabled=!selected.size;
        d.querySelector('[data-company-selected]').innerHTML=[...selected.values()].filter(c=>{const term=selectedFilter.value.trim().toLowerCase();return !term||[c.name,c.businessNumber,String(c.id)].some(v=>String(v||'').toLowerCase().includes(term));}).map(c=>`<div><span><strong>${e(c.name)}</strong><small>사업자번호 ${e(c.businessNumber||'미등록')} · 업체 #${c.id}</small></span><button type="button" data-remove-company="${c.id}" aria-label="${e(c.name)} 제외">삭제</button></div>`).join('')||(selected.size?'<p class="pms-help">등록한 거래처 중 일치하는 항목이 없습니다.</p>':'<p class="pms-help">검색 결과의 ＋ 버튼으로 거래처를 한 곳 이상 추가해 주세요.</p>');
        d.querySelectorAll('[data-remove-company]').forEach(b=>b.onclick=()=>{selected.delete(Number(b.dataset.removeCompany));paint();search.dispatchEvent(new Event('input'));});
        d.querySelector('[data-picker-search]').hidden=!enabled.checked;error.textContent='';
      }
      enabled.onchange=()=>{paint();};
      d.querySelector('[data-clear-companies]').onclick=()=>{selected.clear();paint();search.dispatchEvent(new Event('input'));};
      search.oninput=()=>{
        clearTimeout(timer);const seq=++sequence,keyword=search.value.trim();results.innerHTML='';if(!keyword)return;
        timer=setTimeout(async()=>{
          try{const rows=await S.request('/order-companies/search?keyword='+encodeURIComponent(keyword));if(!d.open||seq!==sequence)return;
            results.innerHTML=rows.map(c=>`<div><span><strong>${e(c.name)}</strong><small>사업자번호 ${e(c.businessNumber||'미등록')} · 업체 #${c.id}</small></span><button type="button" data-add-company="${c.id}" ${selected.has(c.id)?'disabled':''} aria-label="${e(c.name)} 추가">${selected.has(c.id)?'추가됨':'＋'}</button></div>`).join('')||'<p class="pms-help">검색 결과가 없습니다.</p>';
            if(rows.length===50)results.insertAdjacentHTML('beforeend','<small>최대 50곳까지 표시합니다. 거래처명을 더 입력하면 범위를 좁힐 수 있습니다.</small>');
            results.querySelectorAll('[data-add-company]').forEach(b=>b.onclick=()=>{if(selected.size>=500){error.textContent='거래처는 최대 500곳까지 추가할 수 있습니다.';return;}const company=rows.find(c=>c.id===Number(b.dataset.addCompany));selected.set(company.id,company);selectedFilter.value='';paint();b.disabled=true;b.textContent='추가됨';});
          }catch(ex){if(d.open&&seq===sequence)error.textContent=ex.message;}
        },200);
      };
      d.querySelector('[data-picker-cancel]').onclick=()=>d.close();
      d.addEventListener('close',()=>{clearTimeout(timer);sequence++;},{once:true});
      let saving=false;d.addEventListener('cancel',event=>{if(saving)event.preventDefault();});
      d.querySelector('[data-picker-save]').onclick=async event=>{
        if(enabled.checked&&!selected.size){error.textContent='거래처를 한 곳 이상 추가해 주세요.';return;}
        const controls=[...d.querySelectorAll('button,input')].map(node=>[node,node.disabled]);controls.forEach(([node])=>node.disabled=true);saving=true;error.textContent='';
        try{const saved=await S.request(`/products/${product.id}/order-companies`,'PUT',{version:latest.version,restricted:enabled.checked,companyIds:enabled.checked?[...selected.keys()]:[]});policy=saved;if(product.version===latest.version)product.version=saved.version;render();d.close();onSaved(saved);S.toast('주문 가능 업체 설정을 저장했습니다.');}
        catch(ex){error.textContent=ex.message;saving=false;controls.forEach(([node,disabled])=>node.disabled=disabled);}
      };
      paint();
    }
    await load();
  };
})(window.PMS);
