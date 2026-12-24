(function (S) {
  "use strict";
  const productFileOptions = (name, id, saveLabel) => ({
    title: "제품 대표이미지·공통 첨부파일",
    scopeLabel: "제품: " + (name || "새 제품") + (id ? " · #" + id : ""),
    description: "시리즈 대표이미지가 없을 때 첫 제품 이미지가 고객 제품 카드에 표시됩니다. 대표를 교체하면 남아 있는 이전 이미지가 대표가 될 수 있으므로 저장 후 확인하세요. 대표이미지 한 장만 유지하면 해당 이미지가 표시됩니다. 질문·옵션 자료는 해당 그룹·옵션 또는 비규격 프로세스에 등록하세요.",
    saveLabel,
  });
  S.showCompositionReview = function (root, saved) {
    const review = saved.compositionReview;
    if (!review || (!review.processRequired && !(review.issues || []).length)) return;
    const blocked = review.outcome === "BLOCKED", kept = review.outcome === "KEPT_ORDER";
    const summary = blocked
      ? "구성 변경을 저장하지 않았습니다. 기존 구성·질문·분기는 유지됩니다."
      : kept
        ? "요청한 순서는 적용하지 않았습니다. 기존 질문 순서를 유지하고 새 그룹은 마지막에 추가했습니다."
        : saved.status === "DRAFT"
          ? "요청한 구성과 순서를 등록중으로 저장했습니다. 질문 상세 설정은 비규격 프로세스에서 이어서 완료해 주세요."
          : "구성과 순서를 저장했습니다. 아래 검증 안내를 확인해 주세요.";
    const issues = review.issues || [];
    const knownKeys = new Set((saved.process?.questions || []).map((q) => q.key));
    const focus = issues.map((issue) => issue.target).find((key) => key && knownKeys.has(key));
    const url = "/admin/product-master/products/" + saved.id + "/process" + (focus ? "?question=" + encodeURIComponent(focus) : "");
    S.$("[data-composition-review]", root)?.remove();
    const panel = document.createElement("section");
    panel.className = "pms-help";
    panel.setAttribute("data-composition-review", review.outcome);
    panel.setAttribute("role", "status");
    panel.innerHTML = `<strong>${S.e(summary)}</strong><p>${review.existingFlowValidated
      ? (review.pendingGroupIds?.length
          ? "기존 질문 흐름의 전체 검증을 완료했습니다. 새 질문은 답변·입력필드·필요한 분기를 설정한 뒤 최종 전체 검증을 받아야 합니다."
          : "저장되는 기존 질문 흐름의 전체 검증을 완료했습니다. 아래 안내도 함께 확인해 주세요.")
      : "기존 흐름의 전체 검증이 완료된 상태가 아닙니다. 표시된 원인을 비규격 프로세스에서 확인해 주세요."}</p>${issues.length
      ? `<details open><summary>확인할 내용 ${issues.length}건</summary><ul>${issues.map((issue) => `<li>${S.e(issue.location ? issue.location + ": " : "")}${S.e(issue.message)}</li>`).join("")}</ul></details>` : ""}<div class="pms-actions"><a class="pms-button" href="${S.e(url)}">비규격 프로세스에서 상세 수정</a></div>`;
    root.prepend(panel);
    if (review.processRequired) {
      const reasons = issues.slice(0, 8).map((issue) => (issue.location ? issue.location + ": " : "") + issue.message).join("\n");
      const more = issues.length > 8 ? "\n나머지 안내는 구성 화면의 검증 결과에서 확인할 수 있습니다." : "";
      if (window.confirm(summary + (reasons ? "\n\n" + reasons + more : "")
          + (blocked ? "\n\n이동하면 현재 화면의 미저장 구성 변경은 반영되지 않습니다." : "")
          + "\n\n비규격 프로세스 화면으로 이동하여 상세 설정을 계속하시겠습니까?")) {
        S.dirty = false;
        location.href = url;
      }
    }
  };
  S.pricingStatus = function (status) {
    if (!status) return S.badge("가격 상태 확인 실패", "amber");
    return S.badge(status.registered ? (status.stale ? "가격식 재검증 필요" : "가격식 등록됨") : "가격식 미등록", status.stale ? "red" : status.registered ? "green" : "amber");
  };
  S.pricingLinks = function (p, status) {
    const link = `/admin/product-master/products/${p.id}/pricing`;
    return `<a class="pms-button" href="${link}">${status?.registered ? "계산식조회" : "계산식등록"}</a><button type="button" data-copy-pricing="${p.id}" ${!status || status.registered || !status.ready ? "disabled" : ""} title="가격식이 없고 프로세스가 완성된 제품에서 동일한 그룹·옵션·입력 제한·분기의 가격식을 복사합니다.">계산식불러오기</button>`;
  };
  S.showPricingCalculation = function (result, title = "실 제품 가격계산") {
    const number = (v) => v == null ? "계산 불가" : Number(v).toLocaleString("ko-KR", { maximumFractionDigits: 6 });
    const money = (v) => v == null ? "계산 불가" : Number(v).toLocaleString("ko-KR", { maximumFractionDigits: 2 }) + "원";
    const rows = (result.terms || []).map((t) => {
      const factor = t.role === "FACTOR";
      const links = (t.multipliers || []).map((m) => `<div>${S.e(m.name || "곱셈 연결")} × ${S.e(number(m.value))}${(m.terms || []).length ? ` (${m.terms.map((f) => `${S.e(f.name)}: ${S.e(number(f.value))}`).join(" · ")})` : ""}</div>`).join("");
      return `<tr><td>${S.e(t.name)}${factor ? '<small>곱셈용 · 합계 제외</small>' : ""}</td><td>${t.applied ? "적용" : "미적용"}</td><td>${t.applied ? S.e(factor ? number(t.amount) + "배 / 수량" : money(t.amount)) : "—"}</td><td>${S.e(t.explanation)}${links}</td></tr>`;
    }).join("");
    S.dialog(title, `<div class="pms-help">현재 등록된 가격계산식으로 계산한 단가입니다. 재고 수량은 곱하지 않습니다. 곱셈용 항은 연결된 가격 항에 적용하며 합계에 별도로 더하지 않습니다.</div>${result.complete ? `<div class="pms-name-preview">${S.e(money(result.total))}</div>` : `<div class="pms-alert">${(result.errors || ["가격을 계산할 수 없습니다."]).map((e) => `<p>${S.e(e)}</p>`).join("")}</div>`}<div class="pms-table-scroll"><table><thead><tr><th>항</th><th>적용 여부</th><th>금액 / 곱셈값</th><th>계산 근거</th></tr></thead><tbody>${rows}</tbody></table></div>`);
  };
  S.drawingLinks = function (kind, id) {
    const url = "/admin/product-master/" + kind + "/" + id + "/drawing";
    return `<a class="pms-button" href="${url}?mode=view" title="등록한 도면을 열고 수정하거나 이미지로 내려받습니다.">도면보기</a><a class="pms-button" href="${url}?mode=edit" title="도형 그리기·타제품 도면 불러오기·이미지로 초안을 작성합니다.">도면등록</a>`;
  };
  S.nameText = function (groups, tokens) {
    let result = "";
    for (const token of tokens) {
      const row = groups.find((x) => x.groupId === token.groupId),
        g = S.group(token.groupId);
      if (!g || !row || g.nonStandard) continue;
      let part;
      if (S.isChoice(g.control))
        part = (row.valueIds || [])
          .map((id) => {
            const part = g.values.find((v) => v.id === id)?.namePart ?? "";
            return part.trim() ? part : "";
          })
          .filter((x) => x.trim())
          .join("+");
      else
        part = (g.fields || [])
          .filter((f) => row.inputs?.[f.key] !== undefined)
          .map((f) => (f.namePart || "") + row.inputs[f.key])
          .join("*");
      if (!part.trim()) continue;
      result +=
        (result ? token.before || "" : "") +
        (token.prefix || "") +
        part +
        (token.suffix || "");
    }
    return result;
  };
  S.nameDialog = function (selected, tokens, onSave) {
    let current = S.copy(tokens);
    const dialog = S.dialog("제품명 구성요소 관리", "", {
      foot: '<button class="primary" id="pms-save-tokens">구성 적용</button>',
    });
    const body = S.$(".pms-dialog-body", dialog);
    function paint() {
      const candidates = selected
        .map((x) => S.group(x.groupId))
        .filter(
          (g) => g?.includeInName && (g.nonStandard || S.isChoice(g.control)) && !current.some((t) => t.groupId === g.id),
        );
      body.innerHTML = `<div class="pms-help">구성요소를 끌어 순서를 바꾸고 각 요소 앞의 구분문자, 요소의 앞·뒤 문자를 지정합니다. 공백은 스페이스로 입력합니다. 구성 문자가 빈 옵션은 구분문자와 괄호까지 함께 생략합니다.</div><div class="pms-split"><section class="pms-panel"><div class="pms-panel-title"><h2>사용 가능한 요소</h2></div><div class="pms-palette">${candidates.map((g) => `<div class="pms-palette-item" draggable="true" data-name-add="${g.id}">${S.e(g.labels.management)} <button data-add-token="${g.id}">+</button></div>`).join("") || "<small>모든 요소가 사용 중입니다.</small>"}</div></section><section><div class="pms-token-list" id="pms-name-tokens">${current.map((t, i) => `<div class="pms-token" data-token-index="${i}"><span class="pms-handle">⠿</span><strong>${S.e(S.group(t.groupId)?.labels.management)}</strong>${S.field("앞 구분문자", "tokens." + i + ".before", t.before)}${S.field("요소 앞 문자", "tokens." + i + ".prefix", t.prefix)}${S.field("요소 뒤 문자", "tokens." + i + ".suffix", t.suffix)}<button data-remove-token="${i}" class="pms-remove">×</button></div>`).join("")}</div><div class="pms-section"><small>현재 선택의 첫 번째 조합 예시</small><div id="pms-name-sample" class="pms-name-preview"></div></div></section></div>`;
      const sample = () => {
        S.$("#pms-name-sample", body).textContent =
          S.nameText(
            selected.map((r) => ({
              ...r,
              valueIds: S.group(r.groupId)?.role === "SUBCATEGORY" ? [...(r.valueIds || [])] : (r.valueIds || []).slice(0, 1),
            })),
            current,
          ) || "(제품명 구성 문자 없음)";
      };
      S.bind(body, { tokens: current }, sample);
      sample();
      const add = (id) => {
        current.push({
          groupId: Number(id),
          before: "-",
          prefix: "",
          suffix: "",
        });
        paint();
      };
      S.$$("[data-add-token]", body).forEach(
        (b) => (b.onclick = () => add(b.dataset.addToken)),
      );
      S.$$("[data-remove-token]", body).forEach(
        (b) =>
          (b.onclick = () => {
            current.splice(Number(b.dataset.removeToken), 1);
            paint();
          }),
      );
      const lane = S.$("#pms-name-tokens", body);
      S.sortable(lane, "[data-token-index]", (from, to) => {
        current.splice(to, 0, current.splice(from, 1)[0]);
        paint();
      });
      S.$$("[data-name-add]", body).forEach(
        (el) =>
          (el.ondragstart = (e) =>
            e.dataTransfer.setData("application/pm-name", el.dataset.nameAdd)),
      );
      lane.addEventListener("dragover", (e) => e.preventDefault());
      lane.addEventListener("drop", (e) => {
        const id = e.dataTransfer.getData("application/pm-name");
        if (id) {
          e.preventDefault();
          add(id);
        }
      });
      S.$("#pms-save-tokens", dialog).onclick = () => {
        S.dirty = true;
        onSave(current);
        dialog.close();
      };
    }
    paint();
  };
  S.builderPage = async function (root, product) {
    const detail = !!product;
    let priceState = null;
    if (product?.nonStandard && !product.actualCount) {
      try { priceState = (await S.request("/pricing/status", "POST", { productIds: [product.id] }))[0] || null; }
      catch (err) { S.notice("가격식 연결 상태를 확인하지 못했습니다. " + err.message); }
    }
    if (product?.actualCount > 0) {
      await S.viewPage(root, product);
      const message = document.createElement("div");
      message.className = "pms-help pm-definition-lock";
      message.innerHTML = `<strong>실 제품 ${product.actualCount}종이 등록되어 구성·프로세스 수정이 잠겨 있습니다.</strong><p>등록된 질문, 답변, 입력 제한과 분기를 아래에서 확인할 수 있습니다. 답변에 마우스를 올리면 연결된 분기 요약이 표시됩니다. 상세 분기는 ‘등록 프로세스·분기 조회’를 눌러 확인해 주세요. 구성 수정이 필요하면 실 제품을 삭제해 잠금을 해제하거나 제품을 복사해 새로 구성해 주세요.</p>`;
      root.prepend(message);
      return;
    }
    const categories = await S.request("/subcategories");
    const candidates = await S.request("/subcategories/candidates");
    const assignments = product ? await S.request("/products/" + product.id + "/category-members") : {};
    function categoryPayload() {
      const ids = selected.find(row => S.group(row.groupId)?.role === 'SUBCATEGORY')?.valueIds || [];
      const result = {};
      for (const c of categories.filter(c => c.kind && ids.includes(c.id))) {
        result[c.id] = assignments[c.id] || [];
        if (!result[c.id].length) throw Error(c.name + "에 배정할 멤버를 선택해 주세요.");
      }
      return result;
    }
    const topics = await S.request("/faq");
    let storedPresentations = await S.request('/series-presentations');
    const seriesDrafts = new Map();
    let seriesSaving=false;
    const unsaved=m=>m.dirty||Boolean(m.pending?.trim());
    S.seriesPending=()=>summary.isConnected&&(seriesSaving||seriesBulk.pending||[...seriesDrafts.values()].some(unsaved));
    function omitted(pairs){
      const keys=new Set(pairs.map(x=>x.key));
      return [...seriesDrafts].filter(([key,m])=>!keys.has(key)&&unsaved(m));
    }
    function seriesPairs() {
      const group = role => selected.find(row=>S.group(row.groupId)?.role===role);
      const category=group('CATEGORY'), series=group('SERIES');
      return (category?.valueIds||[]).flatMap(c=>(series?.valueIds||[]).map(s=>({key:c+':'+s,categoryValueId:c,seriesValueId:s,
        label:(S.group(category.groupId)?.values.find(v=>v.id===c)?.labels.customer||'')+' / '+(S.group(series.groupId)?.values.find(v=>v.id===s)?.labels.customer||'')})));
    }
    function seriesDraft(pair) {
      if (!seriesDrafts.has(pair.key)) {
        const saved=storedPresentations.find(v=>v.categoryValueId===pair.categoryValueId&&v.seriesValueId===pair.seriesValueId);
        seriesDrafts.set(pair.key,{label:pair.label,categoryValueId:pair.categoryValueId,seriesValueId:pair.seriesValueId,price:saved?.price??'',suffix:saved?.suffix??'부터',version:saved?.version??null,sizes:[...(saved?.sizes||[])],dirty:false});
      }
      return seriesDrafts.get(pair.key);
    }
    const seriesBulk={price:'',suffix:'부터',lastPrice:'',lastSuffix:'부터',pending:false};
    function bulkChanged(){
      seriesBulk.pending=seriesBulk.price!==seriesBulk.lastPrice||seriesBulk.suffix!==seriesBulk.lastSuffix;
    }
    function sizeChips(m) {
      return m.sizes.map((size,i)=>`<span>${S.e(size)}<button type="button" data-remove-size="${i}" aria-label="${S.e(size)} 삭제">×</button></span>`).join('');
    }
    function sizeEditor(pair){
      const m=seriesDraft(pair);
      return `<div class="pm-size-editor" data-size-key="${pair.key}"><label>가능사이즈 · 선택 입력<input type="text" maxlength="80" data-size-text placeholder="예: 600 × 800" value="${S.e(m.pending||'')}"></label><button type="button" data-add-size>추가</button><div class="pm-size-tags" aria-live="polite">${sizeChips(m)}</div></div>`;
    }
    function bindSizes(){
      for(const box of summary.querySelectorAll('[data-size-key]')){
        const m=seriesDrafts.get(box.dataset.sizeKey),input=box.querySelector('[data-size-text]');
        function update(){
          m.dirty=true;
          box.querySelector('.pm-size-tags').innerHTML=sizeChips(m);
          summary.querySelector('[data-series-price-state]').textContent='가능사이즈가 변경되었습니다. 표시정보를 저장해 주세요.';
          input.focus();
        }
        function add(){
          const value=input.value.trim();
          if(!value||value.length>80||/[\u0000-\u001f\u007f-\u009f]/.test(value))return S.toast('가능사이즈를 1~80자로 입력해 주세요.');
          if(m.sizes.includes(value)){input.select();return S.toast('이미 추가한 사이즈입니다.');}
          m.sizes.push(value);input.value=m.pending='';update();
        }
        input.oninput=()=>{m.pending=input.value;};
        input.onkeydown=ev=>{if(ev.key==='Enter'&&!ev.isComposing&&ev.keyCode!==229){ev.preventDefault();ev.stopPropagation();add();}};
        box.querySelector('[data-add-size]').onclick=add;
        box.querySelector('.pm-size-tags').onclick=ev=>{
          const button=ev.target.closest('[data-remove-size]');if(!button)return;
          m.sizes.splice(Number(button.dataset.removeSize),1);update();
        };
      }
    }
    function seriesRowsHtml() {
      const pairs=seriesPairs();return pairs.map(pair=>{
        const m=seriesDraft(pair);
        return `<div class="pm-series-price-row"><strong>${S.e(pair.label)}</strong><label><span>대표가격 (원)</span><input type="number" min="0" max="1000000000000" step="1" data-series-price="${pair.key}" value="${S.e(m.price)}" placeholder="예: 188000"></label><label><span>가격 뒤 문구</span><input type="text" maxlength="30" data-series-suffix="${pair.key}" value="${S.e(m.suffix)}" placeholder="예: 부터"></label><small data-series-price-preview="${pair.key}">${m.price===''?'미표시':Number(m.price).toLocaleString('ko-KR')+'원 '+S.e(m.suffix)}</small>${pairs.length>1?sizeEditor(pair):''}</div>`;
      }).join('');
    }
    function seriesPriceHtml() {
      if(nonStandard)return '';
      const pairs=seriesPairs();
      return `<section class="pm-series-prices"><h3>시리즈별 대표가격 · 가능사이즈</h3><p class="pms-help">현재 체크한 대분류·시리즈 ${pairs.length}개 조합에 적용합니다. 대표가격은 목록에, 가능사이즈는 상세 화면에 표시됩니다. 실제 단가와 선택 조건은 바뀌지 않습니다.</p><div class="pms-form-grid two"><label><span>체크한 시리즈에 넣을 대표가격 (원)</span><input data-series-bulk-price type="number" min="0" max="1000000000000" step="1" value="${S.e(seriesBulk.price)}" placeholder="예: 188000"></label><label><span>가격 뒤 문구</span><input data-series-bulk-suffix type="text" maxlength="30" value="${S.e(seriesBulk.suffix)}" placeholder="예: 부터"></label></div><button type="button" data-apply-series-prices ${pairs.length?'':'disabled'}>대표가격만 일괄 적용</button><p class="pms-help" data-series-price-state>입력 후 일괄 적용하세요. 가격을 비워 적용·저장하면 표시를 해제합니다. ${detail?'가격·사이즈는 표시정보만 저장 버튼으로 저장해 주세요.':'제품 등록 시에도 함께 저장됩니다.'}</p>${pairs.length===1?sizeEditor(pairs[0]):''}<p class="pm-size-help">${pairs.length>1?'아래 시리즈별 편집을 열어 사이즈를 추가하세요.':'Enter 또는 추가로 등록하세요.'} 미등록 시 고객 화면에서 숨겨집니다.</p><details data-series-individual><summary>시리즈별 가격·가능사이즈 편집 (${pairs.length})</summary><div class="pm-series-price-list" data-series-price-list></div></details>${pairs.length?'<button type="button" class="pm-save-presentation" data-save-series-prices>표시정보만 저장</button>':'<p>대분류와 시리즈를 체크해 주세요.</p>'}</section>`;
    }
    function seriesPayload(live,commit=false) {
      if(!nonStandard&&seriesBulk.pending&&(live||commit)&&!window.confirm('아직 일괄 적용하지 않은 대표가격이 있습니다. 이 입력만 제외하고 제품을 저장할까요?'))throw Error('제품 저장을 취소했습니다. 대표가격을 확인해 주세요.');
      if(nonStandard&&!live&&!commit)return [];
      let pairs=nonStandard?[]:seriesPairs();
      if(live&&!nonStandard){
        const cg=selected.find(r=>S.group(r.groupId)?.role==='CATEGORY')?.groupId,sg=selected.find(r=>S.group(r.groupId)?.role==='SERIES')?.groupId;
        pairs=pairs.filter(p=>live.some(row=>row.variants.some(v=>v.groupId===cg&&v.valueIds.includes(p.categoryValueId))&&row.variants.some(v=>v.groupId===sg&&v.valueIds.includes(p.seriesValueId))));
      }
      const missing=omitted(pairs);
      if((live||commit)&&missing.length&&!window.confirm("저장 대상에서 제외된 표시정보가 있습니다.\n"+missing.slice(0,5).map(([,m])=>m.label).join("\n")+"\n총 "+missing.length+"개 변경을 버리고 제품을 저장할까요?"))throw Error("제품 저장을 취소했습니다. 시리즈를 다시 선택하면 입력 내용이 복원됩니다.");
      for(const pair of pairs)if(seriesDraft(pair).pending?.trim())throw Error(pair.label+'의 작성 중인 사이즈를 Enter 또는 추가로 등록하거나 입력란을 비워 주세요.');
      return pairs.map(seriesDraft).filter(m=>m.dirty).map(m=>{
        if(m.price!==''&&(!/^\d+$/.test(String(m.price))||Number(m.price)>1000000000000))throw Error('대표가격은 0~1,000,000,000,000원의 정수로 입력해 주세요.');
        return {categoryValueId:m.categoryValueId,seriesValueId:m.seriesValueId,price:m.price===''?null:m.price,suffix:m.suffix,sizes:[...m.sizes],version:m.version};
      });
    }
    function bindSeriesPrices() {
      bindSizes();
      const state=summary.querySelector('[data-series-price-state]');
      const hidden=omitted(seriesPairs());
      if(state&&hidden.length)state.textContent='선택 해제된 '+hidden.length+'개 조합의 변경 내용은 보관 중입니다. 다시 선택하면 복원됩니다.';
      const bindRows=()=>summary.querySelectorAll('[data-series-price],[data-series-suffix]').forEach(input=>input.oninput=()=>{
        const key=input.dataset.seriesPrice||input.dataset.seriesSuffix,m=seriesDrafts.get(key);
        m[input.hasAttribute('data-series-price')?'price':'suffix']=input.value;m.dirty=true;
        const target=[...summary.querySelectorAll('[data-series-price-preview]')].find(n=>n.dataset.seriesPricePreview===key);
        target.textContent=m.price===''?'미표시':Number(m.price).toLocaleString('ko-KR')+'원 '+m.suffix;
      });
      const details=summary.querySelector('[data-series-individual]');
      if(details)details.ontoggle=()=>{if(details.open&&!details.dataset.ready){details.querySelector('[data-series-price-list]').innerHTML=seriesRowsHtml();bindSizes();details.dataset.ready='true';bindRows();}};
      const bulkPrice=summary.querySelector('[data-series-bulk-price]'),bulkSuffix=summary.querySelector('[data-series-bulk-suffix]');
      if(bulkPrice)bulkPrice.oninput=()=>{seriesBulk.price=bulkPrice.value;bulkChanged();};
      if(bulkSuffix)bulkSuffix.oninput=()=>{seriesBulk.suffix=bulkSuffix.value;bulkChanged();};
      const apply=summary.querySelector('[data-apply-series-prices]');
      if(apply)apply.onclick=()=>{
        if(!bulkPrice.reportValidity()||!bulkSuffix.reportValidity())return;
        if(seriesBulk.price!==''&&(!/^\d+$/.test(seriesBulk.price)||Number(seriesBulk.price)>1000000000000))return S.toast('대표가격은 0~1,000,000,000,000원의 정수로 입력해 주세요.');
        seriesBulk.lastPrice=seriesBulk.price;seriesBulk.lastSuffix=seriesBulk.suffix;bulkChanged();
        for(const pair of seriesPairs()){const m=seriesDraft(pair);m.price=seriesBulk.price;m.suffix=seriesBulk.suffix;m.dirty=true;}
        summary.querySelector('[data-series-price-state]').textContent=seriesPairs().length+'개 조합에 적용했습니다. '+(detail?'표시정보만 저장을 눌러 주세요.':'표시정보만 저장하거나 제품 등록을 완료해 주세요.');
        if(details?.dataset.ready){details.querySelector('[data-series-price-list]').innerHTML=seriesRowsHtml();bindRows();bindSizes();}
      };
      const save=summary.querySelector('[data-save-series-prices]');
      if(save)save.onclick=()=>S.run(save,async()=>{
        if(seriesSaving)return S.toast('대표가격을 저장하고 있습니다. 잠시 기다려 주세요.');
        const payload=seriesPayload();if(!payload.length)return S.toast(seriesBulk.pending?'대표가격만 일괄 적용을 먼저 눌러 주세요.':'변경한 표시정보가 없습니다.');
        seriesSaving=true;
        try {
        storedPresentations=await S.request('/series-presentations','PUT',payload);
        const savedKeys=new Set(payload.map(row=>row.categoryValueId+':'+row.seriesValueId));
        for(const [key,m] of seriesDrafts){
          if(!savedKeys.has(key))continue;
          const saved=storedPresentations.find(v=>v.categoryValueId===m.categoryValueId&&v.seriesValueId===m.seriesValueId);
          if(saved){const sent=payload.find(row=>row.categoryValueId===m.categoryValueId&&row.seriesValueId===m.seriesValueId);m.version=saved.version;m.dirty=String(m.price)!==String(sent.price??'')||m.suffix!==sent.suffix||JSON.stringify(m.sizes)!==JSON.stringify(sent.sizes);}
        }
        const pending=[...seriesDrafts.values()].some(unsaved),status=summary.querySelector('[data-series-price-state]');
        if(status)status.textContent=pending?'요청한 표시정보를 저장했습니다. 저장 중 추가로 수정한 내용은 다시 저장해 주세요.':'시리즈 표시정보를 저장했습니다.';
        if(summary.isConnected)S.toast(seriesBulk.pending?'변경한 표시정보를 저장했습니다. 일괄 적용 전인 대표가격은 제외했습니다.':'시리즈 표시정보를 저장했습니다.');
        } finally {seriesSaving=false;}
      });
    }
    let nonStandard =
      product?.nonStandard ??
      new URLSearchParams(location.search).get("kind") === "custom";
    const faqOptions = {
      "": "연결 안 함",
      ...Object.fromEntries(topics.map((t) => [t.id, t.title])),
    };
    const metaHtml = (m) =>
      S.field(
        "생산기간 (일) · 1.5일 = 36시간",
        "productionHours",
        m.productionHours,
        "number",
        'min="0" step="0.001"',
      ) +
      (!nonStandard
        ? S.field(
            "단가 (원)",
            "unitPrice",
            m.unitPrice,
            "number",
            'min="0" step="0.01"',
          )
        : "") +
      S.select("연결할 FAQ 주제", "faqTopicId", m.faqTopicId ?? "", faqOptions) +
      (!nonStandard ? S.textarea("마지막 확인창 문구 (선택사항 · 빈칸이면 바로 진행)", "confirmationMessage", m.confirmationMessage || "", 2000) : "");

    let selected = detail
      ? S.copy(product.variants).concat((product.orderQuestions || []).map(g => ({groupId:g.id,valueIds:[],inputs:{}})))
      : S.groups
          .filter(S.isBase)
          .sort(
            (a, b) =>
              ["CATEGORY", "SUBCATEGORY", "SERIES"].indexOf(a.role) -
              ["CATEGORY", "SUBCATEGORY", "SERIES"].indexOf(b.role),
          )
          .map((g) => ({
            groupId: g.id,
            valueIds: g.values.filter(v => v.active && !categories.some(c => c.id === v.id && c.kind)).map(v => v.id),
            inputs: {},
          }));
    let tokens = detail
      ? S.copy(product.nameTokens)
      : selected.map((r) => ({
          groupId: r.groupId,
          before: "-",
          prefix: "",
          suffix: "",
        }));
    let productFiles = S.copy(product?.assets || []),
      query = "";
    let model = {
      productName: product?.productName || "",
      description: product?.description || "",
      status: product?.status || "ACTIVE",
      productionHours: product?.productionHours ?? 0,
      unitPrice: product?.unitPrice ?? 0,
      faqTopicId: product?.faqTopicId ?? null,
      confirmationMessage: product?.process?.confirmationMessage || "",
    };
    root.innerHTML =
      '<div class="pms-triple"><section class="pms-panel"><div class="pms-panel-title"><h2>구성 가능한 그룹</h2></div><div class="pms-toolbar"><input id="pms-palette-filter" placeholder="그룹 검색"></div><div id="pms-palette" class="pms-palette"></div></section><section class="pms-panel"><div class="pms-panel-title"><div><h2>제품 구성 · 질문 순서</h2><small>그룹을 드래그하여 추가·순서 변경 · 필수 3개 포함 최대 100개</small></div><button id="pms-name-rule">제품명 구성</button></div><div id="pms-selected" class="pms-selected"></div></section><section class="pms-panel"><div class="pms-panel-title"><h2>' +
      (detail ? "제품 정보" : "생성 요약") +
      '</h2></div><div class="pms-panel-body" id="pms-summary"></div></section></div>';
    if (detail && product) S.mountOrderCompanies(root,product);
    if (detail && product) S.summaryButton(root.querySelector(".pms-panel-title"),product);
    if (detail && !nonStandard) root.insertAdjacentHTML("afterbegin", '<div data-standard-price-top></div>');
    if (detail && nonStandard) root.insertAdjacentHTML("afterbegin", `<div class="pms-help"><strong>이 제품의 구성·질문 순서</strong><p>그룹 추가·제거·순서와 제품별 질문·답변·분기는 이 제품에만 저장됩니다. 복사 원본에는 적용되지 않습니다. 그룹 자체의 입력 유형·가격영향 설정과 필수 분류는 공통 정의입니다.</p>${priceState?.registered ? `<p><strong>${priceState.stale ? "기존 가격계산식의 연결 확인이 필요합니다." : "기존 가격계산식을 유지하며 구성을 수정할 수 있습니다."}</strong> 수정한 프로세스를 검증한 뒤 가격계산식에서 연결 항목과 테스트 결과를 다시 확인하세요. 연결이 맞지 않는 항은 기존 내용을 보며 수정할 수 있습니다.</p><a class="pms-button" href="/admin/product-master/products/${product.id}/pricing">가격계산식 확인·수정</a>` : ""}</div>`);
    if (!detail) {
      const bar = document.createElement("div");
      bar.className = "pms-panel pms-toolbar";
      bar.innerHTML =
        '<strong>1. 제품 유형</strong><label class="pms-check"><input type="checkbox" id="pm-custom-product" ' +
        (nonStandard ? "checked" : "") +
        ">비규격 제품</label><small>필수 분류 세 가지로도 생성할 수 있습니다.</small>";
      root.prepend(bar);
      S.$("#pm-custom-product", bar).onchange = (e) => {
        nonStandard = e.target.checked;
        selected = selected.filter(
          (r) =>
            S.isBase(S.group(r.groupId)) ||
            S.group(r.groupId).nonStandard === nonStandard,
        );
        tokens = tokens.filter((t) =>
          selected.some((r) => r.groupId === t.groupId),
        );
        paint();
      };
    }
    const palette = S.$("#pms-palette", root),
      lane = S.$("#pms-selected", root),
      summary = S.$("#pms-summary", root);
    // Keep batch questions outside the SKU list, name tokens and edit form.
    const batchMode = () => !detail && !nonStandard;
    const isExtra = g => !S.isBase(g) && !g.nonStandard && !S.isChoice(g.control);
    const extras = detail ? [] : S.groups.filter(g => g.active && isExtra(g));
    const note = extras.find(g => g.key === "GP4368" && g.control === "TEXTAREA");
    const included = new Set(note ? [note.id] : []);
    const enabledExtras = () => batchMode() ? extras.filter(g => included.has(g.id)) : [];
    function condition(g) {
      if (!g.askQuestion) return "고객 질문 꺼짐";
      const fields = g.fields || [];
      const n = fields.filter(f => f.required || (g.control === "FILE" && f.minFiles > 0)).length;
      return !n ? "선택 입력" : n === fields.length ? "필수 입력" : n + "개 항목 필수";
    }
    function extraSummary(groups) {
      const names = groups.map(g => S.e(g.labels.management) + " (" + condition(g) + ")");
      return '<div class="pms-help pm-batch-summary"><strong>주문 추가정보 · ' +
        names.length + '개 포함</strong><div>' + (names.join(" · ") || "포함된 그룹 없음") + '</div></div>';
    }
    const batch = document.createElement("section");
    batch.className = "pms-panel pm-batch";
    if (!detail) {
      root.querySelector(".pms-triple").before(batch);
      batch.innerHTML = `<div class="pms-panel-title"><div><h2>주문 추가정보</h2>
        <small>이번에 생성할 모든 제품에 적용됩니다. 조합 수와 제품명, 단가는 그대로 유지됩니다.</small></div>
        ${extras.length ? '<div class="pms-toolbar"><button type="button" data-all="on">전체 포함</button><button type="button" data-all="off">전체 제외</button></div>' : ""}</div>
        <div class="pm-batch-list">${extras.map(g => `<label class="pm-batch-item">
          <span><strong>${S.e(g.labels.management)}</strong><small>${S.e(S.controls[g.control])} · ${condition(g)}</small></span>
          <input type="checkbox" role="switch" data-extra="${g.id}" aria-label="${S.e(g.labels.management)} 포함">
          <span class="pm-batch-track" aria-hidden="true"></span><span data-state aria-hidden="true"></span>
        </label>`).join("") || "<small>활성화된 규격용 입력 그룹이 없습니다.</small>"}</div>`;
      batch.onchange = e => {
        if (!e.target.matches("[data-extra]")) return;
        setExtras([Number(e.target.dataset.extra)], e.target.checked);
      };
      S.$$("[data-all]", batch).forEach(b => {
        b.onclick = () => setExtras(extras.map(g => g.id), b.dataset.all === "on");
      });
    }
    function syncBatch() {
      batch.hidden = !batchMode();
      if (!batchMode()) return;
      S.$$("[data-extra]", batch).forEach(input => {
        input.checked = included.has(Number(input.dataset.extra));
        input.closest("label").querySelector("[data-state]").textContent = input.checked ? "포함" : "제외";
      });
    }
    function setExtras(ids, on) {
      if (!batchMode()) return;
      const next = new Set(included);
      ids.forEach(id => on ? next.add(id) : next.delete(id));
      if (selected.length + next.size > 100) {
        syncBatch();
        return S.toast("제품 구성과 주문 추가정보를 합쳐 최대 100개까지 선택할 수 있습니다.");
      }
      if (next.size === included.size) return;
      included.clear();
      next.forEach(id => included.add(id));
      S.dirty = true;
      syncBatch();
      summary.querySelector(".pm-batch-summary").outerHTML = extraSummary(enabledExtras());
    }
    function paintPalette() {
      palette.innerHTML =
        S.groups
          .filter(
            (g) =>
              g.active &&
              !(batchMode() && isExtra(g)) &&
              (S.isBase(g) || g.nonStandard === nonStandard) &&
              !selected.some((r) => r.groupId === g.id) &&
              (!query || g.labels.management.includes(query)),
          )
          .map(
            (g) =>
              `<article class="pms-palette-item" draggable="true" data-palette-group="${g.id}"><strong>${S.e(g.labels.management)}</strong><small>${S.badge(g.nonStandard ? "비규격" : S.isChoice(g.control) ? "규격" : "주문 추가정보", g.nonStandard ? "amber" : "")}${S.e(S.controls[g.control])}</small><button data-add-group="${g.id}" title="구성에 추가">+</button></article>`,
          )
          .join("") || "<small>추가할 그룹이 없습니다.</small>";
      S.$$("[data-palette-group]", palette).forEach(
        (el) =>
          (el.ondragstart = (e) =>
            e.dataTransfer.setData(
              "application/pm-group",
              el.dataset.paletteGroup,
            )),
      );
      S.$$("[data-add-group]", palette).forEach(
        (b) => (b.onclick = () => add(Number(b.dataset.addGroup))),
      );
    }
    function add(id) {
      const g = S.group(id);
      if (selected.some((r) => r.groupId === id)) return;
      if (!g || !g.active || (batchMode() && isExtra(g))) return;
      if (selected.length + enabledExtras().length >= 100)
        return S.toast("대분류·중분류·시리즈를 포함하여 최대 100개 그룹까지 추가할 수 있습니다.");
      if (!S.isBase(g) && g.nonStandard !== nonStandard)
        return S.toast("제품 유형에 맞는 그룹만 추가할 수 있습니다.");
      const other = selected
        .map((x) => S.group(x.groupId))
        .filter((x) => !S.isBase(x));
      if (!S.isBase(g) && other.some((x) => x.nonStandard !== g.nonStandard)) {
        S.toast(
          "세 기본그룹을 제외한 구성은 모두 규격 또는 모두 비규격이어야 합니다.",
        );
        return;
      }
      selected.push({
        groupId: id,
        valueIds: g.nonStandard
          ? []
          : g.values.filter((v) => v.active).map((v) => v.id),
        inputs: {},
      });
      if (detail && g.control === "RADIO" && g.role !== "SUBCATEGORY")
        selected[selected.length - 1].valueIds = selected
          .at(-1)
          .valueIds.slice(0, 1);
      if (g.includeInName && (g.nonStandard || S.isChoice(g.control)))
        tokens.push({ groupId: id, before: "-", prefix: "", suffix: "" });
      S.dirty = true;
      paint();
    }
    lane.addEventListener("dragover", (e) => {
      e.preventDefault();
      lane.classList.add("over");
    });
    lane.addEventListener("dragleave", () => lane.classList.remove("over"));
    lane.addEventListener("drop", (e) => {
      lane.classList.remove("over");
      const id = e.dataTransfer.getData("application/pm-group");
      if (id) {
        e.preventDefault();
        add(Number(id));
      }
    });
    S.sortable(lane, "[data-selected-group]", (from, to) => {
      selected.splice(to, 0, selected.splice(from, 1)[0]);
      paint();
    });
    S.$("#pms-palette-filter", root).oninput = (e) => {
      query = e.target.value;
      paintPalette();
    };
    S.$("#pms-name-rule", root).onclick = () =>
      S.nameDialog(selected, tokens, (value) => {
        tokens = value;
        paintSummary();
      });
    function paint() {
      syncBatch();
      paintPalette();
      lane.innerHTML = selected
        .map((r, i) => {
          const g = S.group(r.groupId);
          const productQuestion = detail && g.nonStandard ? product.process?.questions.find((q) => q.groupId === g.id) : null;
          const questionName = productQuestion?.labels?.customer || g.labels.management;
          return `<article class="pms-card" data-selected-group="${g.id}"><div class="pms-card-head"><span class="pms-handle">⠿</span><strong>${i + 1}. ${S.e(questionName)}</strong>${g.role === "SUBCATEGORY" ? `<small>개발자 분류 · 여러 항목 선택 가능 · 선택한 전체를 제품 하나에 함께 저장하며 자동생성 개수를 늘리지 않습니다. 분류별 별도 제품이 필요하면 하나씩 선택하여 생성하세요.</small>` : ""}${S.isBase(g) ? S.badge("필수", "blue") : S.badge(g.nonStandard ? "비규격" : S.isChoice(g.control) ? "규격" : "주문 추가정보", g.nonStandard ? "amber" : "")}<div class="grow"></div><button data-up="${i}" ${i === 0 ? "disabled" : ""} title="위로">↑</button><button data-down="${i}" ${i === selected.length - 1 ? "disabled" : ""} title="아래로">↓</button>${!S.isBase(g) ? `<button data-remove-group="${g.id}" class="pms-remove">×</button>` : ""}</div>${
            g.nonStandard
              ? `<div class="pms-help">${S.e(S.controls[g.control])} · 제품 생성 후 비규격 프로세스에서 상세 설정</div>`
              : S.isChoice(g.control)
                ? `<div class="pms-row pms-section"><small>${detail ? "이 제품의 옵션을 선택합니다." : "활성 옵션마다 제품을 하나씩 조합합니다."}</small>${!detail || g.role === "SUBCATEGORY" ? `<button data-toggle-all="${g.id}:on">전체 활성</button><button data-toggle-all="${g.id}:off">전체 해제</button>` : ""}</div><div class="pms-check-grid">${g.values
                    .filter((v) => v.active || r.valueIds.includes(v.id))
                    .map(
                      (v) =>
                        `<label class="pms-check" title="고객: ${S.e(v.labels.customer)} / 생산: ${S.e(v.labels.production)} / 관리: ${S.e(v.labels.management)}"><input type="${detail && g.control === "RADIO" && g.role !== "SUBCATEGORY" ? "radio" : "checkbox"}" name="variant-${g.id}" data-value-group="${g.id}" value="${v.id}" ${r.valueIds.includes(v.id) ? "checked" : ""}>${S.e(v.labels.management)}${!v.active ? " (비활성)" : ""}</label>`,
                    )
                    .join("")}</div>`
                : `<div class="pms-help"><strong>주문 추가정보 · ${S.e(S.controls[g.control])}</strong><p>${S.e(g.question || g.labels.customer)}</p>${g.askQuestion ? "규격 확정 후 고객이 입력합니다. 제품 조합·제품명·단가에는 영향을 주지 않습니다." : "고객 질문이 꺼져 있어 입력란이 표시되지 않습니다."}</div>`
          }${g.role === 'SUBCATEGORY' ? categories.filter(c => c.kind && r.valueIds.includes(c.id)).map(c => S.categoryChoices(c,candidates.filter(m => m.kind === c.kind && c.members.includes(m.id)),assignments[c.id] || [])).join('') : ''}${detail ? `<div class="pms-actions pms-section"><button type="button" data-group-settings="${g.id}">공통 그룹 정보${g.nonStandard ? " 조회" : "·파일 수정"}</button>${g.nonStandard ? `<a class="pms-button" href="/admin/product-master/products/${product.id}/process?question=${encodeURIComponent(g.key)}">이 제품의 질문·답변 수정</a>` : ""}</div>${(() => {
            const q = product.process?.questions.find((q) => q.groupId === g.id);
            const files = new Map([...(product.processAssets || []), ...(g.assets || []), ...g.values.flatMap((v) => v.assets || [])].map((a) => [a.id, a]));
            return q ? S.registeredQuestion(q, (ids) => (ids || []).map((id) => files.get(id)).filter(Boolean), g, product.process) : "";
          })()}` : ""}</article>`;
        })
        .join("");
      S.bindCategoryChoices(lane,(id, members) => { assignments[id] = members; S.dirty = true; });
      S.bindMedia?.(lane);
      if (location.hash === "#subcategory" && !lane.dataset.categoryFocused) { lane.dataset.categoryFocused="1"; lane.querySelector('[data-selected-group="' + S.groups.find(g => g.role === "SUBCATEGORY")?.id + '"]')?.scrollIntoView(); }
      S.$$("[data-group-settings]", lane).forEach((b) => { b.onclick = () => S.run(b, () => S.groupSettingsDialog(Number(b.dataset.groupSettings), async () => {
        const saved = await S.request("/products/" + product.id);
        for (const key of ["version", "status", "process", "groups", "processAssets"]) product[key] = saved[key];
        if (saved.status === "DRAFT") model.status = "DRAFT";
        paint();
      })); });
      S.$$("[data-value-group]", lane).forEach(
        (input) =>
          (input.onchange = () => {
            const r = selected.find(
              (x) => x.groupId === Number(input.dataset.valueGroup),
            );
            r.valueIds = S.$$(
              `[data-value-group="${r.groupId}"]:checked`,
              lane,
            ).map((x) => Number(x.value));
            S.dirty = true;
            if(S.group(r.groupId).role === "SUBCATEGORY") paint(); else paintSummary();
          }),
      );
      S.$$("[data-toggle-all]", lane).forEach(
        (b) =>
          (b.onclick = () => {
            const [id, on] = b.dataset.toggleAll.split(":");
            selected.find((x) => x.groupId === Number(id)).valueIds =
              on === "on"
                ? S.group(id)
                    .values.filter((v) => v.active)
                    .map((v) => v.id)
                : [];
            S.dirty = true;
            paint();
          }),
      );
      S.$$("[data-remove-group]", lane).forEach(
        (b) =>
          (b.onclick = () => {
            const id = Number(b.dataset.removeGroup);
            selected = selected.filter((x) => x.groupId !== id);
            tokens = tokens.filter((x) => x.groupId !== id);
            S.dirty = true;
            paint();
          }),
      );
      for (const direction of ["up", "down"])
        S.$$("[data-" + direction + "]", lane).forEach(
          (b) =>
            (b.onclick = () => S.run(b, () => S.withBusy(() => {
              const index = Number(b.dataset[direction]);
              selected.splice(
                index + (direction === "up" ? -1 : 1),
                0,
                selected.splice(index, 1)[0],
              );
              S.dirty = true;
              paint();
              S.toast("질문 순서를 변경했습니다. 저장 버튼을 눌러 반영해 주세요.");
            }, "질문 순서를 변경하고 있습니다."))),
        );
      paintSummary();
    }
    function paintSummary() {
      const custom = nonStandard;
      let count = 1;
      for (const r of selected) {
        const g = S.group(r.groupId);
        if (!g.nonStandard && S.isChoice(g.control) && g.role !== "SUBCATEGORY") count *= r.valueIds.length;
      }
      summary.innerHTML = detail
        ? `${S.badge(S.status[product.status], product.status === "DRAFT" ? "amber" : "blue")}<p class="mono">${S.e(product.catalogCode)} · #${product.id}</p><div class="pms-form-grid two"><div class="wide">${S.field("제품명", "productName", model.productName, "text", 'maxlength="160"')}</div><button id="pms-regenerate-name">규칙으로 제품명 생성</button><div class="wide">${S.field("제품 설명", "description", model.description, "text", 'maxlength="1000"')}</div><div class="wide">${S.select("상태", "status", model.status, { ACTIVE: "사용중 (재고로 자동 판단)", OUT_OF_STOCK: "재고없음 (재고로 자동 판단)", DISCONTINUED: "단종", ...(product.status === "DRAFT" ? { DRAFT: "등록중" } : {}) })}</div></div><div class="pms-form-grid two">${metaHtml(model)}</div><section class="pms-section"><div id="pms-product-files">${S.files(productFiles, true, productFileOptions(model.productName, product.id, "‘변경 저장’을 눌러야 최종 반영됩니다."))}</div></section>${seriesPriceHtml()}<div class="pms-section pms-actions"><button class="primary" id="pms-save-product">변경 저장</button><a class="pms-button" href="/admin/product-master/products/${product.id}/view">등록 내용 상세 조회</a>${custom ? `<a class="pms-button" href="/admin/product-master/products/${product.id}/process">비규격 프로세스</a>` : ""}<button id="pms-stock">재고 관리 · ${product.stock}</button>${custom ? `<a class="pms-button" href="/admin/product-master/products/${product.id}/test" target="_blank" rel="noopener">비규격 테스트</a>` : ""}</div>`
        : `<div class="pms-stat"><small>생성될 조합 수</small><strong>${count.toLocaleString()}</strong>${S.badge(custom ? "비규격 제품" : "규격 제품", custom ? "amber" : "blue")}</div>${custom ? "" : extraSummary(enabledExtras())}<h3>제품명 예시</h3><p class="pms-name-preview">${S.e(
            S.nameText(
              selected.map((r) => ({ ...r, valueIds: S.group(r.groupId)?.role === "SUBCATEGORY" ? [...r.valueIds] : r.valueIds.slice(0, 1) })),
              tokens,
            ) || "(구성 문자를 확인해 주세요)",
          )}</p><div class="pms-help">기본그룹은 필수입니다. 중분류는 선택한 항목 전체를 한 제품에 저장하며, 나머지 선택형 그룹은 활성 보기 하나씩을 뽑아 조합합니다. 한 번에 최대 10,000개까지 생성할 수 있습니다.</div>${custom ? '<div class="pms-help">비규격은 등록중으로 생성됩니다. 각 제품에서 보기·입력 필드·관계 규칙을 설정하고 검증해야 등록완료됩니다.</div>' : ""}<div class="pms-form-grid">${metaHtml(model)}</div>${seriesPriceHtml()}<button class="primary" id="pms-generate" ${count < 1 || count > 10000 ? "disabled" : ""}>조합 미리보기 · 자동 생성</button>`;
      bindSeriesPrices();
      S.bind(summary, model, (path) => {
        if (!detail || path !== "productName") return;
        const upload = S.$("#pms-product-files", summary);
        const scopeLabel = productFileOptions(model.productName, product.id, "‘변경 저장’을 눌러야 최종 반영됩니다.").scopeLabel;
        if (upload?._pmsFileOptions) upload._pmsFileOptions.scopeLabel = scopeLabel;
        const label = upload && S.$("[data-file-scope]", upload);
        if (label) label.textContent = scopeLabel;
      });
      if (detail) {
        const priceTop = S.$("[data-standard-price-top]", root);
        if (priceTop) priceTop.innerHTML = S.unitPriceCard(product);
        S.$("[data-open-unit-price]", root)?.addEventListener("click", (event) => S.run(event.currentTarget,
          () => S.unitPriceDialog(product, (saved) => {
            product = saved; model.unitPrice = saved.unitPrice; paintSummary();
          })));
        S.fileEvents(S.$("#pms-product-files", summary), productFiles, undefined, undefined, productFileOptions(model.productName, product.id, "‘변경 저장’을 눌러야 최종 반영됩니다."));
        S.$("#pms-regenerate-name", summary).onclick = () => {
          model.productName = S.nameText(selected, tokens);
          S.dirty = true;
          paintSummary();
        };
        S.$("#pms-save-product", summary).onclick = (e) =>
          S.run(e.currentTarget, async () => {
            if (seriesSaving) throw Error("대표가격 저장이 끝난 뒤 제품 변경을 저장해 주세요.");
            if (seriesSaving||seriesPayload(null,true).length) throw Error("아직 저장하지 않은 가격 또는 사이즈가 있습니다. ‘표시정보만 저장’을 누른 뒤 제품 변경을 저장해 주세요.");
            const saved = await S.request("/products/" + product.id, "PUT", {
              version: product.version,
              ...model,
              faqTopicId: model.faqTopicId ? Number(model.faqTopicId) : null,
              confirmationMessage: model.confirmationMessage || "",
              categoryMembers: categoryPayload(),
              variants: selected.filter(r => nonStandard || S.isChoice(S.group(r.groupId).control)),
              orderQuestionIds: nonStandard ? [] : selected.filter(r => !S.isChoice(S.group(r.groupId).control)).map(r => r.groupId),
              nameTokens: tokens,
              assetIds: productFiles.map((f) => f.id),
            });
            if (saved.compositionReview?.outcome === "BLOCKED") {
              S.dirty = true;
              S.notice("기존 연결을 보호하기 위해 구성 변경을 저장하지 않았습니다. 검증 결과를 확인해 주세요.");
              S.showCompositionReview(root, saved);
              return;
            }
            product = saved;
            seriesDrafts.clear();seriesBulk.pending=false;S.dirty = false;
            S.notice(
              "제품을 저장했습니다. 동일 제품 여부를 다시 확인했습니다.",
              true,
            );
            await S.builderPage(root, saved);
            if (saved.compositionReview) {
              S.showCompositionReview(root, saved);
            } else if (saved.compositionWarnings?.length) {
              const reasons = saved.compositionWarnings.map((issue) => issue.message).join("\n");
              if (window.confirm("구성은 저장했습니다. 요청한 순서는 기존 분기·입력제한과 충돌하여 적용하지 않았습니다. 기존 질문 순서를 유지하고 새 그룹은 마지막에 추가했습니다.\n\n"
                + reasons + "\n\n비규격 프로세스 화면으로 이동하여 질문 순서와 연결을 수정하시겠습니까?")) {
                location.href = "/admin/product-master/products/" + saved.id + "/process";
              }
            } else if (custom && saved.status === "DRAFT") {
              S.notice("구성을 저장했습니다. 새 질문의 답변과 입력필드를 비규격 프로세스에서 설정한 후 전체 검증·등록을 완료해 주세요.", true);
            }
          });
        S.$("#pms-stock", summary).onclick = () =>
          custom
            ? (location.href =
                "/admin/product-master/products/" + product.id + "/actuals")
            : stockDialog();
      } else
        S.$("#pms-generate", summary).onclick = (e) =>
          S.run(e.currentTarget, () =>
            preview({
              categoryMembers: categoryPayload(),
              groups: S.copy(selected).concat(enabledExtras().map(g => ({
                groupId: g.id, valueIds: [], inputs: {}
              }))),
              nameTokens: S.copy(tokens),
              offset: 0,
              limit: 200,
              nonStandard,
            }),
          );
    }
    async function stockDialog() {
      const productDirty=S.dirty;
      const state = { movementType: "INBOUND", quantityDelta: 0, reason: "" };
      const dialog = S.dialog(
        "제품 재고 관리",
        `<p>현재 재고 <strong>${product.stock.toLocaleString()}</strong></p><div class="pms-form-grid">${S.select("변경 유형", "movementType", state.movementType, { INBOUND: "입고", OUTBOUND: "출고", RETURN: "반품입고", DAMAGE: "파손·폐기", ADJUSTMENT: "재고조정" })}${S.field("변경 수량 (출고는 음수)", "quantityDelta", 0, "number", 'step="1"')}${S.field("변경 사유", "reason", "")}</div><p class="pms-help">출고·파손은 음수, 입고·반품은 양수로 입력합니다. 현재 재고에서 더하거나 뺄 수량입니다.</p>`,
        {
          wide: false,
          foot: '<button class="primary" data-save-stock>재고 반영</button>',
        },
      );
      S.bind(dialog, state);
      S.$("[data-save-stock]", dialog).onclick = (e) =>
        S.run(e.currentTarget, async () => {
          await S.api(
            `/admin/api/product-master/studio/products/${product.id}/stock`,
            "POST",
            state,
          );
          product = await S.request("/products/" + product.id);
          dialog.close();
          S.dirty = productDirty;
          paintSummary();
          S.toast("재고를 반영했습니다.");
        });
    }
    async function preview(generation) {
      if(seriesSaving)throw Error("대표가격 저장이 끝난 뒤 미리보기를 진행해 주세요.");
      let rows = [],
        page = 0,
        stock = 0,
        canceled = false;
      const controller = new AbortController();
      const dialog = S.dialog(
        "제품 자동생성 미리보기",
        '<p>조합을 계산하고 중복을 확인하고 있습니다.</p><div class="pms-progress"></div><p id="pms-preview-progress"></p>',
        {
          onClose: () => {
            canceled = true;
            controller.abort();
          },
        },
      );
      const body = S.$(".pms-dialog-body", dialog);
      dialog.classList.add("pm-generation-preview");
      const previewExtras = generation.nonStandard ? [] :
        generation.groups.map(r => S.group(r.groupId)).filter(isExtra);
      let stamp = "";
      try {
        let total = 1;
        while (rows.length < total) {
          const response = await S.request(
            "/preview",
            "POST",
            { ...generation, offset: rows.length },
            controller.signal,
          );
          if (stamp && stamp !== response.definitionStamp)
            throw Error(
              "생성 중 옵션이 변경되었습니다. 미리보기를 다시 실행해 주세요.",
            );
          stamp = response.definitionStamp;
          total = response.combinations;
          rows.push(
            ...response.rows.map((r) => ({
              ...r,
              initialStock: 0,
              productionHours: model.productionHours,
              unitPrice: nonStandard ? null : model.unitPrice,
              faqTopicId: model.faqTopicId ? Number(model.faqTopicId) : null,
              confirmationMessage: model.confirmationMessage || "",
              files: [],
              removed: false,
            })),
          );
          S.$("#pms-preview-progress", body).textContent =
            rows.length.toLocaleString() + " / " + total.toLocaleString();
        }
        if (!canceled) paintPreview();
      } catch (e) {
        if (e.name !== "AbortError") {
          body.innerHTML = `<div class="pms-alert">${S.e(e.message)}</div>`;
        }
      }
      function paintPreview() {
        const live = rows.filter((r) => !r.removed),
          dupes = live.filter((r) => r.duplicateId);
        const pages = Math.ceil(live.length / 50);
        page = Math.max(0, Math.min(page, pages - 1));
        const visible = live.slice(page * 50, page * 50 + 50);
        body.innerHTML = `${generation.nonStandard ? "" : extraSummary(previewExtras)}<div class="pms-toolbar pm-preview-toolbar"><strong>${live.length.toLocaleString()}개 등록 예정</strong>${S.badge("중복 " + dupes.length, dupes.length ? "red" : "green")}<div class="grow"></div><label>전체 최초재고 <input id="pms-all-stock" type="number" min="0" max="10000000" value="${stock}" style="width:80px"></label><button id="pms-set-stock">일괄 적용</button><button id="pms-bulk-meta">생산기간·단가·FAQ 일괄 연결</button><button id="pms-remove-duplicates" ${!dupes.length ? "disabled" : ""}>중복 행 모두 제거</button><button class="primary" id="pms-register" ${dupes.length || !live.length ? "disabled" : ""}>등록 · ${live.length}개</button></div><div class="pms-help">×는 미리보기에서만 행을 제외합니다. 닫고 조건을 바꾸어 다시 생성할 수 있습니다. ${nonStandard ? "비규격은 필수 분류·그룹이 같아도 별개의 제품으로 등록할 수 있습니다. 제품별 질문·옵션·분기는 프로세스에서 독립적으로 설정합니다." : "같은 제품명이 있어도 실제 사양이 다르면 등록할 수 있습니다."}</div><div class="pms-table-scroll pm-preview-table-scroll"><table class="pm-preview-table"><colgroup><col style="width:48px"><col style="width:240px"><col style="width:320px"><col style="width:205px"><col style="width:100px"><col style="width:155px"><col style="width:100px"><col style="width:48px"></colgroup><thead><tr><th>#</th><th>제품명</th><th>구성 / 주체별 표시</th><th>생산기간 / 단가 / FAQ</th><th>최초재고</th><th>제품 대표이미지·공통 첨부</th><th>중복 확인</th><th></th></tr></thead><tbody>${visible
          .map((r) => {
            const index = rows.indexOf(r);
            return `<tr class="${r.duplicateId ? "duplicate" : ""}"><td>${index + 1}</td><td><input data-row-name="${index}" maxlength="160" value="${S.e(r.productName)}"></td><td><details><summary>${r.variants
              .map((v) => {
                const g = S.group(v.groupId);
                return S.e(
                  (v.valueIds || [])
                    .map(
                      (id) =>
                        g.values.find((o) => o.id === id)?.labels.management,
                    )
                    .join("+") ||
                    (g.nonStandard
                      ? g.labels.management + "(커스텀)"
                      : Object.values(v.inputs).join("*")),
                );
              })
              .join(
                " / ",
              )}</summary><table><thead><tr><th>그룹</th><th>고객</th><th>생산</th><th>관리</th></tr></thead><tbody>${r.variants
              .map((v) => {
                const g = S.group(v.groupId),
                  options = v.valueIds.map((id) =>
                    g.values.find((o) => o.id === id),
                  );
                return `<tr><td>${S.e(g.labels.management)}</td>${["customer", "production", "management"].map((a) => `<td>${S.e((options.length ? options.map((o) => o.labels[a]).join("+") : "") || (g.nonStandard ? "고객 커스텀" : Object.values(v.inputs).join("*")))}</td>`).join("")}</tr>`;
              })
              .join(
                "",
              )}</tbody></table></details></td><td>${!nonStandard ? `<label class="pm-preview-price"><span>제품 단가</span><input type="number" min="0" max="1000000000000" step="0.01" data-row-price="${index}" value="${S.e(r.unitPrice)}" aria-label="${S.e(r.productName)} 단가 (원)"><small>원 · 직접 수정 가능</small></label>` : ""}<button data-row-meta="${index}">${r.productionHours}일 · FAQ 설정<br>${S.e(topics.find((t) => t.id === Number(r.faqTopicId))?.title || "FAQ 연결")}</button></td><td><input data-row-stock="${index}" type="number" min="0" max="10000000" style="width:70px" value="${r.initialStock}" ${nonStandard ? "disabled" : ""}></td><td><button data-row-files="${index}" title="이 제품의 대표이미지·공통 첨부 등록">대표·공통 ${r.files.length}</button></td><td>${r.duplicateId ? `<a href="/admin/product-master/products/${r.duplicateId}" target="_blank" rel="noopener">중복 #${r.duplicateId}</a><small>${S.e(r.duplicateName)}</small>` : S.badge("신규", "green")}</td><td><button data-remove-row="${index}" class="pms-remove">×</button></td></tr>`;
          })
          .join(
            "",
          )}</tbody></table></div>${S.pager(page, pages, "preview-page")}`;
        S.$$('[data-row-price]', body).forEach((input) => {
          input.oninput = () => { rows[Number(input.dataset.rowPrice)].unitPrice = input.value; };
        });
        function editMeta(targets) {
          const m = {
            productionHours: targets[0]?.productionHours ?? 0,
            unitPrice: targets[0]?.unitPrice ?? 0,
            faqTopicId: targets[0]?.faqTopicId ?? null,
            confirmationMessage: targets[0]?.confirmationMessage || "",
          };
          const d = S.dialog(
            "생산기간 · 단가 · FAQ 연결",
            '<div class="pms-form-grid">' + metaHtml(m) + "</div>",
            {
              wide: false,
              foot: '<button class="primary" data-apply>적용</button>',
            },
          );
          S.bind(d, m);
          S.$("[data-apply]", d).onclick = () => {
            targets.forEach((r) =>
              Object.assign(r, m, {
                faqTopicId: m.faqTopicId ? Number(m.faqTopicId) : null,
                confirmationMessage: m.confirmationMessage || "",
              }),
            );
            d.close();
            paintPreview();
          };
        }
        S.$("#pms-bulk-meta", body).onclick = () => editMeta(live);
        S.$$("[data-row-meta]", body).forEach(
          (b) =>
            (b.onclick = () => editMeta([rows[Number(b.dataset.rowMeta)]])),
        );
        if (nonStandard) {
          S.$("#pms-all-stock", body).disabled = true;
          S.$("#pms-set-stock", body).disabled = true;
        }
        S.$$("[data-row-name]", body).forEach(
          (input) =>
            (input.oninput = () =>
              (rows[Number(input.dataset.rowName)].productName = input.value)),
        );
        S.$$("[data-row-stock]", body).forEach(
          (input) =>
            (input.oninput = () =>
              (rows[Number(input.dataset.rowStock)].initialStock = Number(
                input.value,
              ))),
        );
        S.$$("[data-remove-row]", body).forEach(
          (b) =>
            (b.onclick = () => {
              rows[Number(b.dataset.removeRow)].removed = true;
              paintPreview();
            }),
        );
        S.$$("[data-preview-page]", body).forEach(
          (b) =>
            (b.onclick = () => {
              page = Number(b.dataset.previewPage);
              paintPreview();
            }),
        );
        S.$("#pms-remove-duplicates", body).onclick = () => {
          rows.forEach((r) => {
            if (r.duplicateId) r.removed = true;
          });
          paintPreview();
        };
        S.$("#pms-set-stock", body).onclick = () => {
          stock = Number(S.$("#pms-all-stock", body).value);
          if (!Number.isInteger(stock) || stock < 0 || stock > 10000000)
            return S.toast("최초재고는 0~10,000,000 정수입니다.");
          live.forEach((r) => (r.initialStock = stock));
          paintPreview();
        };
        S.$$("[data-row-files]", body).forEach(
          (b) =>
            (b.onclick = () => {
              const r = rows[Number(b.dataset.rowFiles)];
              const fileOptions = productFileOptions(r.productName, null, "창을 닫은 뒤 조합 미리보기의 ‘등록’을 눌러야 최종 반영됩니다.");
              const fileDialog = S.dialog(
                "제품 대표·공통 파일 · " + r.productName,
                S.files(r.files, true, fileOptions),
                { wide: false, onClose: paintPreview },
              );
              S.fileEvents(S.$(".pms-dialog-body", fileDialog), r.files, undefined, undefined, fileOptions);
            }),
        );
        S.$("#pms-register", body).onclick = (e) =>
          S.run(e.currentTarget, async () => {
            if (
              live.some(
                (r) => !r.productName.trim() || r.productName.length > 160,
              )
            )
              throw Error("제품명을 1~160자로 입력해 주세요.");
            if(seriesSaving)throw Error("표시정보 저장을 마친 뒤 등록해 주세요.");
            if (generation.nonStandard !== nonStandard ||
                previewExtras.map(g => g.id).join() !== enabledExtras().map(g => g.id).join())
              throw Error("주문 추가정보가 변경되었습니다. 미리보기를 다시 실행해 주세요.");
            const ids = await S.request("/register", "POST", {
              generation,
              definitionStamp: stamp,
              seriesPresentations: seriesPayload(live),
              rows: live.map((r) => ({
                key: r.key,
                productName: r.productName,
                initialStock: r.initialStock,
                productionHours: r.productionHours,
                unitPrice: nonStandard ? null : r.unitPrice,
                faqTopicId: r.faqTopicId ? Number(r.faqTopicId) : null,
                confirmationMessage: r.confirmationMessage || "",
                assetIds: r.files.map((f) => f.id),
              })),
            });
            seriesDrafts.clear();seriesBulk.pending=false;S.dirty = false;
            dialog.close();
            S.notice(
              ids.length.toLocaleString() + "개 제품을 등록했습니다.",
              true,
            );
            const custom = nonStandard;
            location.href = custom
              ? "/admin/product-master/non-standard"
              : "/admin/product-master/products";
          });
      }
    }
    paint();
    S.dirty = false;
  };
  // Both rails control the real table viewport; wheel/touch scrolling updates both rails.
  function bindProductListScroll(shell, initialLeft) {
    const viewport = shell.querySelector('.pm-product-list-viewport'), table = viewport.querySelector('table');
    const removers = [], rails = [];
    let pendingLeft = initialLeft, frame = 0, disposed = false;
    const viewportId = 'pm-product-list-' + crypto.randomUUID();
    viewport.id = viewportId;
    function listen(target, type, handler, options) {
      target.addEventListener(type, handler, options);
      removers.push(() => target.removeEventListener(type, handler, options));
    }
    function update() {
      frame = 0;
      if (disposed) return;
      const max = Math.max(0, viewport.scrollWidth - viewport.clientWidth);
      if (pendingLeft != null && viewport.clientWidth > 0) {
        viewport.scrollLeft = Math.max(0, Math.min(pendingLeft, max));
        pendingLeft = null;
      }
      const left = Math.max(0, Math.min(viewport.scrollLeft, max));
      for (const rail of rails) {
        rail.box.hidden = max < 1;
        rail.range.max = String(Math.ceil(max));
        rail.range.value = String(Math.round(left));
        rail.range.disabled = max < 1;
        rail.range.setAttribute('aria-valuetext', '왼쪽에서 ' + (max ? Math.round(left / max * 100) : 0) + '% 위치');
        rail.prev.disabled = left < 1;
        rail.next.disabled = max - left < 1;
      }
    }
    function schedule() { if (!disposed && !frame) frame = requestAnimationFrame(update); }
    function move(left, smooth) {
      const max = Math.max(0, viewport.scrollWidth - viewport.clientWidth);
      viewport.scrollTo({ left: Math.max(0, Math.min(left, max)), behavior: smooth && !matchMedia('(prefers-reduced-motion: reduce)').matches ? 'smooth' : 'auto' });
      schedule();
    }
    for (const placement of ['top', 'bottom']) {
      const box = document.createElement('div');
      const name = placement === 'top' ? '상단' : '하단';
      box.className = 'pm-product-scroll-rail';
      box.dataset.scrollRail = placement;
      box.hidden = true;
      box.setAttribute('role', 'group');
      box.setAttribute('aria-label', '제품 목록 ' + name + ' 가로 이동');
      box.innerHTML = '<span class="pm-product-scroll-caption" aria-hidden="true">좌우 이동</span><button type="button" data-scroll-prev title="목록 왼쪽으로 이동" aria-label="목록 왼쪽으로 이동"><svg viewBox="0 0 16 16" aria-hidden="true"><path d="m10 3-5 5 5 5"/></svg></button><input type="range" min="0" max="0" value="0" step="1" aria-label="제품 목록 '+name+' 가로 위치" aria-controls="'+viewportId+'" title="드래그하여 목록 좌우 이동"><button type="button" data-scroll-next title="목록 오른쪽으로 이동" aria-label="목록 오른쪽으로 이동"><svg viewBox="0 0 16 16" aria-hidden="true"><path d="m6 3 5 5-5 5"/></svg></button>';
      const range = box.querySelector('input'), prev = box.querySelector('[data-scroll-prev]'), next = box.querySelector('[data-scroll-next]');
      rails.push({ box, range, prev, next });
      listen(range, 'input', () => move(Number(range.value), false));
      listen(prev, 'click', () => move(viewport.scrollLeft - Math.max(120, viewport.clientWidth * .75), true));
      listen(next, 'click', () => move(viewport.scrollLeft + Math.max(120, viewport.clientWidth * .75), true));
      if (placement === 'top') shell.prepend(box); else shell.append(box);
    }
    listen(viewport, 'scroll', schedule, { passive: true });
    listen(viewport, 'keydown', event => {
      if (event.target !== viewport || event.altKey || event.ctrlKey || event.metaKey) return;
      const target = { ArrowLeft: viewport.scrollLeft - 80, ArrowRight: viewport.scrollLeft + 80, Home: 0, End: viewport.scrollWidth - viewport.clientWidth }[event.key];
      if (target === undefined) return;
      event.preventDefault(); move(target, false);
    });
    listen(window, 'resize', schedule, { passive: true });
    const resize = typeof ResizeObserver === 'function' ? new ResizeObserver(schedule) : null;
    resize?.observe(viewport); resize?.observe(table);
    const mutation = new MutationObserver(schedule);
    mutation.observe(table, { childList: true, characterData: true, subtree: true });
    document.fonts?.ready.then(schedule);
    schedule();
    return {
      get left() { return viewport.scrollLeft; },
      destroy() { disposed = true; cancelAnimationFrame(frame); resize?.disconnect(); mutation.disconnect(); removers.forEach(remove => remove()); }
    };
  }
  async function openSeriesOrder(custom, reload) {
    const path='/series-order?custom='+Boolean(custom);
    const groups=new Map();
    for(const row of await S.request(path)){
      if(!groups.has(row.categoryId)) groups.set(row.categoryId,{name:row.category,items:[],before:[]});
      const group=groups.get(row.categoryId);
      group.items.push(row);group.before.push(row.seriesId);
    }
    if(!groups.size)return S.toast('등록된 시리즈가 없습니다.');
    const dlg=S.dialog((custom?'비규격':'규격')+' 시리즈 노출순서',
      '<p class="pms-help">검색 조건과 관계없이 전체 시리즈를 표시합니다. 같은 대분류 안에서 손잡이를 끌거나 화살표로 이동하세요.</p><div class="pm-find"><input type="search" aria-label="시리즈 또는 대분류 찾기" placeholder="대분류 또는 시리즈 찾기"><button type="button" data-next>다음 찾기</button><small aria-live="polite"></small></div><div class="pm-order-stack"></div>',
      {foot:'<span class="pm-order-status" role="status"></span><button type="button" data-cancel>취소</button><button type="button" class="primary" data-save disabled>저장</button>'});
    dlg.classList.add('pm-order-dialog');
    const stack=dlg.querySelector('.pm-order-stack'),save=dlg.querySelector('[data-save]'),status=dlg.querySelector('.pm-order-status');
    let drag=null,saving=false;
    const find=dlg.querySelector('.pm-find input'),body=dlg.querySelector('.pms-dialog-body');
    let hit=-1;
    function locate(next){
      const q=find.value.trim().toLocaleLowerCase();
      const matches=[];
      for(const g of groups.values())g.items.forEach((item,i)=>{
        const row=g.list.children[i];
        row.classList.remove('pm-hit');
        if(q&&(g.name+' '+item.series).toLocaleLowerCase().includes(q))matches.push(row);
      });
      hit=matches.length?(next?(hit+1)%matches.length:0):-1;
      dlg.querySelector('.pm-find small').textContent=q?(matches.length?(hit+1)+' / '+matches.length:'결과 없음'):'';
      if(hit>=0){matches[hit].classList.add('pm-hit');matches[hit].scrollIntoView({block:'center'});}
    }
    find.oninput=()=>locate(false);
    find.onkeydown=e=>{if(e.key==='Enter'&&!e.isComposing){e.preventDefault();locate(true);}};
    dlg.querySelector('[data-next]').onclick=()=>locate(true);
    stack.ondragover=ev=>{
      if(!drag)return;
      const box=body.getBoundingClientRect();
      if(ev.clientY<box.top+95)body.scrollTop-=20;
      else if(ev.clientY>box.bottom-45)body.scrollTop+=20;
    };
    const changes=()=>Array.from(groups,([categoryId,g])=>({categoryId,before:g.before,after:g.items.map(x=>x.seriesId)}))
      .filter(c=>c.before.some((id,i)=>id!==c.after[i]));
    const refresh=()=>{
      const n=changes().length;save.disabled=!n||saving;
      status.textContent=n?'변경된 대분류 '+n+'개':'변경사항 없음';
    };
    function paint(g){
      g.list.innerHTML=g.items.map((item,i)=>`<li data-pos="${i}" class="${g.before[i]!==item.seriesId?'pm-changed':''}"><span class="pm-grip" draggable="true" title="드래그하여 이동" aria-hidden="true">⠿</span><span class="pm-rank">${i+1}</span><strong>${S.e(item.series)}</strong><small>${item.count}개 제품</small><button type="button" data-edge="first" title="맨 위로" aria-label="${S.e(item.series)} 맨 위로" ${i?'':'disabled'}>⇈</button><button type="button" data-move="-1" aria-label="${S.e(item.series)} 위로" ${i?'':'disabled'}>↑</button><button type="button" data-move="1" aria-label="${S.e(item.series)} 아래로" ${i+1===g.items.length?'disabled':''}>↓</button><button type="button" data-edge="last" title="맨 아래로" aria-label="${S.e(item.series)} 맨 아래로" ${i+1===g.items.length?'disabled':''}>⇊</button></li>`).join('');
      refresh();
    }
    function move(g,from,to,delta){
      if(saving||from===to||to<0||to>=g.items.length)return;
      g.items.splice(to,0,g.items.splice(from,1)[0]);paint(g);
      if(find.value){find.value='';locate(false);}
      const row=g.list.children[to];
      if(delta)(row.querySelector('[data-move="'+delta+'"]:enabled')||row.querySelector('button:enabled'))?.focus({preventScroll:true});
      row.scrollIntoView({block:'nearest'});row.classList.add('pm-moved');
    }
    const clean=()=>{drag=null;stack.querySelectorAll('.pm-over,.pm-drag').forEach(n=>n.classList.remove('pm-over','pm-drag'));};
    for(const g of groups.values()){
      const section=document.createElement('section');
      section.innerHTML=`<h3>${S.e(g.name)} <small>${g.items.length}개 시리즈</small></h3><ol aria-label="${S.e(g.name)}"></ol>`;
      stack.append(section);g.list=section.querySelector('ol');paint(g);
      g.list.onclick=ev=>{
        const edge=ev.target.closest('[data-edge]');
        if(edge)return move(g,Number(edge.closest('li').dataset.pos),edge.dataset.edge==='first'?0:g.items.length-1);
        const btn=ev.target.closest('[data-move]');if(!btn)return;
        const pos=Number(btn.closest('li').dataset.pos),delta=Number(btn.dataset.move);move(g,pos,pos+delta,delta);
      };
      g.list.ondragstart=ev=>{
        if(saving||!ev.target.matches('.pm-grip'))return ev.preventDefault();
        const row=ev.target.closest('li');drag={g,from:Number(row.dataset.pos)};
        ev.dataTransfer.setData('text/plain',row.dataset.pos);ev.dataTransfer.effectAllowed='move';
        ev.dataTransfer.setDragImage(row,16,20);row.classList.add('pm-drag');
      };
      g.list.ondragover=ev=>{
        const row=ev.target.closest('li');if(!row||drag?.g!==g)return;
        ev.preventDefault();ev.dataTransfer.dropEffect='move';
        stack.querySelector('.pm-over')?.classList.remove('pm-over');row.dataset.drop=drag.from<Number(row.dataset.pos)?'below':'above';row.classList.add('pm-over');
      };
      g.list.ondrop=ev=>{
        const row=ev.target.closest('li');if(!row||drag?.g!==g)return;
        ev.preventDefault();const from=drag.from;clean();move(g,from,Number(row.dataset.pos));
      };
      g.list.ondragend=clean;
    }
    const cancel=()=>{if(!saving&&(!changes().length||window.confirm('저장하지 않은 순서 변경을 취소할까요?')))dlg.close();};
    dlg.querySelector('[data-close]').onclick=dlg.querySelector('[data-cancel]').onclick=cancel;
    dlg.oncancel=ev=>{ev.preventDefault();cancel();};
    save.onclick=()=>S.run(save,async()=>{
      const body=changes();if(!body.length||saving)return;
      saving=true;
      try{
        await S.request(path,'PUT',body);
        dlg.close();S.toast('노출순서를 저장했습니다.');await reload();
      }catch(err){
        if(dlg.open&&/구성이나 순서가 변경|다시 열어/.test(err.message)&&window.confirm(err.message+'\n내 변경을 버리고 최신 순서를 불러올까요?')){
          dlg.close();return openSeriesOrder(custom,reload);
        }
        throw err;
      }finally{saving=false;}
    });
  }

  S.listPage = async function (root, custom, categoriesChanged) {
    root._pmProductListScroll?.destroy();
    root._pmProductListScroll = null;
    let horizontalLeft = 0;
    let filter = {
      nonStandard: custom,
      keyword: "",
      status: "",
      options: {},
      customGroups: [],
      inputs: [],
      page: 0,
      size: 50,
    };
    root.innerHTML = `<section class="pms-panel"><div class="pms-panel-title"><div><h2>${custom ? "비규격" : "규격"} 제품 목록</h2><small>같은 그룹의 선택은 OR, 서로 다른 그룹은 AND 조건입니다.</small></div><div class="pms-actions"><button type="button" data-series-images>시리즈 대표이미지</button><button type="button" data-series-order>↕ 노출순서 변경</button>${!custom ? '<a class="pms-button primary" href="/admin/product-master/standard-test" target="_blank" rel="noopener">규격 전용 고객 테스트</a>' : ""}<a class="pms-button" href="/admin/product-master/products/new?kind=${custom ? "custom" : "standard"}">+ 제품 생성</a></div></div><div class="pms-panel-body"><p class="pms-help">${custom ? "도면은 각 실 제품에 등록합니다. 실 제품·재고에서 실제 사양별 도면을 확인·등록해 주세요." : "도면보기·도면등록에서 도형을 편집하고 여러 도면을 관리할 수 있습니다. 도면 등록 버튼을 눌러야 변경 내용이 제품에 저장됩니다."}</p><div class="pms-search-grid ${custom ? "has-count" : ""}"><label><span>제품명 검색</span><input id="pms-keyword" maxlength="160" placeholder="제품명 일부"></label><label><span>상태</span><select id="pms-status"><option value="">전체</option>${Object.entries(
      S.status,
    )
      .filter(([k]) => custom || k !== "DRAFT")
      .map(([k, v]) => `<option value="${k}">${v}</option>`)
      .join(
        "",
      )}</select></label><div class="pms-search-actions"><button class="primary" id="pms-search">조회</button><button id="pms-reset">초기화</button><button id="pms-advanced">고급검색</button></div><label><span>페이지 크기</span><select id="pms-page-size"><option>20</option><option selected>50</option><option>100</option><option>200</option></select></label>${custom ? '<label class="pm-count-filter"><span>실 제품 종류 수</span><span class="pm-count-range"><input id="pm-count-min" type="number" min="0" step="1" placeholder="최소" aria-label="실 제품 종류 최소"><span>~</span><input id="pm-count-max" type="number" min="0" step="1" placeholder="최대" aria-label="실 제품 종류 최대"></span></label>' : ""}</div><details class="pm-basic-filter-panel" ${matchMedia("(min-width: 701px)").matches ? "open" : ""}><summary>기본 분류 필터 <small data-basic-count>전체</small></summary><div id="pms-basic-filters">${S.groups
      .filter(S.isBase)
      .sort(
        (a, b) =>
          ["CATEGORY", "SUBCATEGORY", "SERIES"].indexOf(a.role) -
          ["CATEGORY", "SUBCATEGORY", "SERIES"].indexOf(b.role),
      )
      .map((g) => filterGroup(g))
      .join(
        "",
      )}</div></details><div id="pms-filter-summary" class="pms-check-grid"></div></div><div id="pms-products"></div></section>`;
    function filterGroup(g) {
      const current = filter.options[g.id] || [];
      return `<div class="pms-filter-group"><strong>${S.e(g.labels.management)}</strong><div class="pms-check-grid">${g.values.map((v) => `<label class="pms-check"><input type="checkbox" data-filter-group="${g.id}" value="${v.id}" ${current.includes(v.id) ? "checked" : ""}>${S.e(v.labels.management)}</label>`).join("") || "<small>등록된 옵션 없음</small>"}</div></div>`;
    }
    const content = S.$("#pms-products", root);
    function bindFilters(el) {
      S.$$("[data-filter-group]", el).forEach(
        (input) =>
          (input.onchange = () => {
            const id = input.dataset.filterGroup;
            filter.options[id] = S.$$(
              `[data-filter-group="${id}"]:checked`,
              el,
            ).map((x) => Number(x.value));
            const count = S.$$("#pms-basic-filters input:checked", root).length;
            S.$("[data-basic-count]", root).textContent = count
              ? count + "개 선택"
              : "전체";
          }),
      );
    }
    bindFilters(S.$("#pms-basic-filters", root));
    S.$("#pms-advanced", root).onclick = () => {
      const before = S.copy(filter);
      let applied = false;
      const dialog = S.dialog(
        "고급 검색",
        custom
          ? `<p class="pms-help">선택한 커스텀 그룹을 모두 포함하는 제품을 찾습니다.</p><div class="pms-check-grid">${S.groups
              .filter((g) => g.nonStandard)
              .map(
                (g) =>
                  `<label class="pms-check"><input type="checkbox" data-filter-custom="${g.id}" ${filter.customGroups.includes(g.id) ? "checked" : ""}>${S.e(g.labels.management)}</label>`,
              )
              .join("")}</div>`
          : S.groups
              .filter(
                (g) => !S.isBase(g) && !g.nonStandard && S.isChoice(g.control),
              )
              .map(filterGroup)
              .join(""),
        {
          foot: '<button id="pms-apply-filter" class="primary">필터 적용·조회</button>',
          onClose: () => {
            if (!applied) filter = before;
          },
        },
      );
      bindFilters(dialog);
      S.$("#pms-apply-filter", dialog).onclick = () => {
        if (custom)
          filter.customGroups = S.$$(
            "[data-filter-custom]:checked",
            dialog,
          ).map((x) => Number(x.dataset.filterCustom));
        else
          filter.inputs = S.$$("[data-input-filter]", dialog)
            .map((el) => ({
              groupId: Number(el.dataset.groupId),
              fieldKey: el.dataset.fieldKey,
              min: S.$("[data-input-min]", el)?.value
                ? Number(S.$("[data-input-min]", el).value)
                : null,
              max: S.$("[data-input-max]", el)?.value
                ? Number(S.$("[data-input-max]", el).value)
                : null,
              contains: S.$("[data-input-contains]", el)?.value || "",
            }))
            .filter((x) => x.min !== null || x.max !== null || x.contains);
        applied = true;
        dialog.close();
        filter.page = 0;
        load();
      };
    };
    let lastQuery=null;
    const galleryButton=root.querySelector('[data-series-images]');
    galleryButton.onclick=()=>S.run(galleryButton,()=>S.seriesGallery(Boolean(custom)));
    const orderButton=root.querySelector('[data-series-order]');
    orderButton.onclick=()=>S.run(orderButton,()=>openSeriesOrder(custom,async()=>{if(!await load(true))S.notice("노출순서는 저장했지만 목록을 새로 불러오지 못했습니다. 다시 조회해 주세요.");}));
    async function load(replay=false) {
      S.closeSpecPeek?.();
      const restore=replay===true&&lastQuery;
      if(!restore){
      if (custom) {
        filter.minActualCount = S.$("#pm-count-min", root).value
          ? Number(S.$("#pm-count-min", root).value)
          : null;
        filter.maxActualCount = S.$("#pm-count-max", root).value
          ? Number(S.$("#pm-count-max", root).value)
          : null;
      }
      const counts = [filter.minActualCount, filter.maxActualCount];
      const invalidCount = counts.some(
        (v) => v != null && (!Number.isSafeInteger(v) || v < 0),
      );
      const invalidRange =
        counts.every((v) => v != null) && counts[0] > counts[1];
      const countLabel = S.$(".pm-count-filter", root);
      if (countLabel) {
        S.clearErrors(countLabel);
        if (invalidCount || invalidRange) {
          S.showErrors(countLabel, {
            "": invalidCount
              ? "종류 수는 0 이상의 정수로 입력해 주세요."
              : "최소 종류 수는 최대 종류 수 이하여야 합니다.",
          });
          return;
        }
      }
      filter.keyword = S.$("#pms-keyword", root).value;
      filter.status = S.$("#pms-status", root).value;
      filter.size = Number(S.$("#pms-page-size", root).value);
      }
      const query=JSON.parse(JSON.stringify(restore?{...lastQuery,page:0}:filter));
      horizontalLeft = root._pmProductListScroll?.left ?? horizontalLeft;
      root._pmProductListScroll?.destroy();
      root._pmProductListScroll = null;
      content.innerHTML = '<div class="pms-progress"></div>';
      try {
        const data = await S.request("/products/search", "POST", query);
        lastQuery=query;
        filter.page = data.page;
        let priceStatuses = new Map();
        if (custom && data.content.length) {
          try {
            const statuses = await S.request("/pricing/status", "POST", { productIds: data.content.map((p) => p.id) });
            priceStatuses = new Map(statuses.map((s) => [s.productId, s]));
          } catch (err) { S.notice("가격계산 상태를 불러오지 못했습니다. " + err.message); }
        }
        content.innerHTML = `<div class="pms-toolbar"><strong>총 ${data.totalElements.toLocaleString()}개</strong><small>${data.totalPages ? data.page + 1 : 0} / ${data.totalPages} 페이지</small><span class="pm-delete-count" data-delete-count aria-live="polite">0개 선택</span><button type="button" class="danger" data-delete-button disabled>삭제</button><small>전체선택은 현재 페이지에만 적용됩니다.</small></div><div class="pm-product-list-scroll"><div class="pms-table-scroll pm-product-list-viewport" tabindex="0" role="region" aria-label="제품 목록 · 좌우 방향키로 가로 이동"><table class="pm-product-table pm-studio-list-table"><thead><tr><th class="pm-select-cell"><label class="pms-check pm-delete-check"><input type="checkbox" data-delete-all aria-label="현재 페이지 제품 전체선택"></label></th><th>ID</th><th>제품명 / 코드</th><th>기본 분류</th><th>${custom ? "커스텀 가능 항목" : "구성 사양"}</th>${custom ? "<th>등록 상태</th>" : "<th>제품 단가 (원)</th>"}<th>제품 상태</th><th>총 재고</th>${custom ? "<th>실 제품 종류</th><th>가격계산 상태</th>" : ""}<th>상세 / 관리</th></tr></thead><tbody>${data.content.map((p) => `<tr data-open="${p.id}" tabindex="0"><td class="pm-select-cell"><label class="pms-check pm-delete-check"><input type="checkbox" data-delete-select="${p.id}" aria-label="${S.e(p.productName)} 삭제 선택"></label></td><td>${p.id}</td><td class="pm-product-name"><strong>${S.e(p.productName)}</strong><div class="mono">${S.e(p.catalogCode)}</div></td><td><div class="pm-base-controls">${describe(p, true)}<button class="pm-category-settings" title="중분류 관리" aria-label="중분류 관리" type="button" data-edit-categories="${p.id}">⚙</button></div></td><td>${describe(p, false)}</td>${custom ? `<td>${S.badge(p.registrationStatus, p.status === "DRAFT" ? "amber" : "green")}</td>` : `<td><button type="button" class="pm-unit-price-button" data-list-unit-price="${p.id}" aria-label="${S.e(p.productName)} 단가 수정"><strong>${S.e(S.unitPriceText(p.unitPrice))}</strong><small>단가 수정</small></button></td>`}<td>${S.badge(S.status[p.status], p.status === "ACTIVE" ? "green" : p.status === "DRAFT" ? "amber" : "")}</td><td>${p.stock.toLocaleString()}</td>${custom ? `<td>${p.actualCount}종</td><td title="${S.e(priceStatuses.get(p.id)?.message || "")}">${S.pricingStatus(priceStatuses.get(p.id))}</td>` : ""}<td><div class="pms-actions pm-product-actions"><a class="pms-button" href="/admin/product-master/products/${p.id}/view">상세 조회</a>${p.actualCount > 0 ? '<button type="button" disabled title="실 제품이 등록되어 구성 수정이 잠겨 있습니다.">구성 수정</button>' : `<a class="pms-button" href="/admin/product-master/products/${p.id}">구성 수정</a>`}${!custom ? S.drawingLinks("products", p.id) : ""}${custom ? `<a class="pms-button" href="/admin/product-master/products/${p.id}/actuals">실 제품·재고</a><button data-copy-product="${p.id}">제품 복사</button>` : ""}${custom ? S.pricingLinks(p, priceStatuses.get(p.id)) : ""}${custom ? `<a class="pms-button" href="/admin/product-master/products/${p.id}/test" target="_blank" rel="noopener">비규격 테스트</a><button type="button" data-product-faq="${p.id}">${p.faqTopicId ? "FAQ 연결 변경" : "+ FAQ 연결"}</button>` : ""}</div></td></tr>`).join("") || `<tr><td colspan="${custom ? 12 : 10}"><div class="pms-empty">검색 조건에 맞는 제품이 없습니다.</div></td></tr>`}</tbody></table></div></div>${S.pager(data.page, data.totalPages)}`;
        root._pmProductListScroll = bindProductListScroll(content.querySelector(".pm-product-list-scroll"), horizontalLeft);
        S.$$("[data-edit-categories]",content).forEach(b => b.onclick = () => S.run(b, () => S.productCategoryDialog(Number(b.dataset.editCategories),categoriesChanged || load)));
        S.bindDeletion(content, data.content, {
          custom,
          onDeleted: async () => {
            if (!(await load())) throw new Error("삭제 후 목록을 다시 불러오지 못했습니다.");
          },
        });
        S.$$("[data-open]", content).forEach((tr) => {
          tr.onclick = (e) => {
            if (e.target.closest("a,button,input,label,select,textarea,.pm-select-cell")) return;
            location.href =
              "/admin/product-master/products/" + tr.dataset.open + "/view";
          };
          tr.onkeydown = (e) => {
            if (e.key === "Enter" && e.target === tr) tr.click();
          };
        });
        S.$$('[data-list-unit-price]', content).forEach((button) => {
          button.onclick = () => S.run(button, () => S.unitPriceDialog(
            data.content.find((p) => String(p.id) === button.dataset.listUnitPrice), load));
        });
        S.$$("[data-copy-pricing]", content).forEach((button) => {
          button.onclick = () => S.run(button, async () => {
            const p = data.content.find((p) => p.id === Number(button.dataset.copyPricing));
            await S.openPricingCopy(p, load);
          });
        });
        S.$$("[data-product-faq]", content).forEach((button) => {
          button.onclick = () => S.run(button, async () => {
            const detail = await S.request("/products/" + button.dataset.productFaq);
            await S.productFaqDialog(detail, load);
          });
        });
        S.$$("[data-copy-product]", content).forEach(
          (b) =>
            (b.onclick = () => S.run(b, () =>
              S.copyProductDialog(
                data.content.find(
                  (p) => p.id === Number(b.dataset.copyProduct),
                ),
              ))),
        );
        S.$$("[data-page]", content).forEach(
          (b) =>
            (b.onclick = () => {
              filter.page = Number(b.dataset.page);
              load();
            }),
        );
        S.$("#pms-filter-summary", root).innerHTML = custom
          ? filter.customGroups
              .map((id) =>
                S.badge(S.group(id)?.labels.management || id, "blue"),
              )
              .join("")
          : Object.entries(filter.options)
              .filter(([id]) => !S.isBase(S.group(id) || {}))
              .flatMap(([id, ids]) =>
                ids.map((v) =>
                  S.badge(
                    (S.group(id)?.labels.management || id) +
                      ": " +
                      (S.group(id)?.values.find((x) => x.id === v)?.labels
                        .management || v),
                    "blue",
                  ),
                ),
              )
              .join("");
        return true;
      } catch (e) {
        content.innerHTML = `<div class="pms-alert">${S.e(e.message)}</div>`;
        return false;
      }
    }
    function describe(p, base) {
      const rows = p.variants
        .filter((v) => S.isBase(S.group(v.groupId) || {}) === base)
        .map((v) => {
          const g = S.group(v.groupId);
          if (!g) return null;
          return {
            label: g.labels.management,
            value: g.nonStandard
              ? S.controls[g.control]
              : v.valueIds
                  .map(
                    (id) =>
                      g.values.find((x) => x.id === id)?.labels.management ||
                      id,
                  )
                  .join(" + ") ||
                Object.values(v.inputs || {}).join(" × ") ||
                "—",
          };
        })
        .filter(Boolean);
      if (!rows.length) return '<span class="pm-muted">—</span>';
      const first = rows[0];
      return `<button type="button" class="pm-spec-peek" data-spec-peek="${S.e(JSON.stringify(rows))}" aria-expanded="false" aria-label="${S.e((base ? "기본 분류" : "구성 항목") + " 전체 " + rows.length + "개 보기")}"><span class="pm-spec-first"><span class="pm-spec-label">${S.e(first.label)}:</span><span>${S.e(first.value)}</span></span>${rows.length > 1 ? `<span class="pm-spec-count">+${rows.length - 1}</span>` : ""}</button>`;
    }
    S.$("#pms-search", root).onclick = () => {
      filter.page = 0;
      load();
    };
    S.$("#pms-keyword", root).onkeydown = (e) => {
      if (e.key === "Enter") {
        filter.page = 0;
        load();
      }
    };
    S.$$("#pm-count-min,#pm-count-max", root).forEach((input) =>
      input.addEventListener("keydown", (e) => {
        if (e.key === "Enter") {
          filter.page = 0;
          load();
        }
      }),
    );
    S.$("#pms-status", root).onchange = () => {
      filter.page = 0;
      load();
    };
    S.$("#pms-page-size", root).onchange = () => {
      filter.page = 0;
      load();
    };
    S.$("#pms-reset", root).onclick = () => S.listPage(root, custom);
    await load();
    S.dirty = false;
  };
})(window.PMS);
