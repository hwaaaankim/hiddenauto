(function () {
  "use strict";
  const S = (window.PMS = {
    base: "/admin/api/product-master/studio",
    groups: [],
    dirty: false,
    pendingUploads: 0,
  });
  S.e = (v) =>
    String(v ?? "").replace(
      /[&<>"']/g,
      (c) =>
        ({
          "&": "&amp;",
          "<": "&lt;",
          ">": "&gt;",
          '"': "&quot;",
          "'": "&#39;",
        })[c],
    );
  S.copy = (v) => JSON.parse(JSON.stringify(v));
  S.actionIcon = (kind) => {
    const paths = {
      order:'<path d="M4 12h15m-6-6 6 6-6 6"/>',
      cart:'<path d="M3 3h2l2 12h12l2-8H6m3 13h.01m8 0h.01"/>',
      reset:'<path d="M3 10a9 9 0 1 1 1.8 7.4M3 4v6h6"/>',
      edit:'<path d="m15 5 4 4M4 20l4-1 12-12-4-4L4 15v5Z"/>',
      zoom:'<circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5M7 10.5h7m-3.5-3.5v7"/>'
    };
    return '<svg class="pm-action-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">'+(paths[kind]||paths.edit)+'</svg>';
  };
  // Product prices are VAT-exclusive. Keep the existing two-decimal monetary
  // precision and use integer arithmetic so adding VAT cannot introduce float drift.
  S.priceParts = (value) => {
    const match=String(value??'').match(/^\+?(\d+)(?:\.(\d{1,2}))?$/);
    if(!match)return null;
    const supply=BigInt(match[1])*100n+BigInt((match[2]||'').padEnd(2,'0')),
      vat=(supply+5n)/10n;
    const format=cents=>{const whole=String(cents/100n).replace(/\B(?=(\d{3})+(?!\d))/g,','),fraction=String(cents%100n).padStart(2,'0').replace(/0+$/,'');return whole+(fraction?'.'+fraction:'');};
    return {supply:format(supply),vat:format(vat),total:format(supply+vat)};
  };
  S.priceSummary = (value,caption='') => {
    const amount=S.priceParts(value);
    if(!amount)return '<p class="pm-price-unavailable">가격 미등록</p>';
    return `<section class="pm-price-summary" aria-label="제품 단가"><div class="pm-price-supply"><span>공급가 <small>VAT 별도</small></span><strong>₩${amount.supply}</strong></div><dl class="pm-price-tax"><div><dt>VAT (10%)</dt><dd>${amount.vat}원</dd></div><div class="pm-price-inclusive"><dt>VAT 포함 금액</dt><dd>${amount.total}원</dd></div></dl>${caption?'<p class="pm-price-caption">'+S.e(caption)+'</p>':''}</section>`;
  };

  S.key = (prefix) => {
    const key = prefix + "_" + crypto.randomUUID().replaceAll("-", "");
    S.openEditor?.(key);
    return key;
  };
  S.$ = (q, r = document) => r.querySelector(q);
  S.$$ = (q, r = document) => [...r.querySelectorAll(q)];
  S.controls = {
    RADIO: "하나 선택 · radio",
    CHECKBOX: "여러 개 선택 · checkbox",
    NUMBER: "숫자 입력",
    TEXT: "한 줄 텍스트",
    TEXTAREA: "긴 텍스트",
    FILE: "파일 입력",
  };
  S.desktopQuestionInput = () => matchMedia('(hover:hover) and (pointer:fine) and (min-width:768px)').matches;
  S.bindQuestionNavigation = (box, q, next) => {
    if (!box || !S.desktopQuestionInput()) return;
    let cursor = 0, advancing = false;
    const radios = () => [...box.querySelectorAll('input[data-answer-choice]:not(:disabled)')];
    const cards = () => [...box.querySelectorAll('.pm-answer-choice')];
    const mark = (index, focus = false) => {
      const inputs = radios(); if (!inputs.length) return;
      cursor = (index + inputs.length) % inputs.length;
      cards().forEach(card => card.classList.toggle('pm-keyboard-current', card.contains(inputs[cursor])));
      if (focus) inputs[cursor].focus({preventScroll:true});
    };
    const advance = () => { if (advancing || !box.isConnected) return; advancing=true; Promise.resolve(next()).finally(()=>{advancing=false;}); };
    const inputs=radios(); if (q.control === 'RADIO') mark(Math.max(0,inputs.findIndex(i=>i.checked)));
    box.addEventListener('change',event=>{
      if (q.control==='RADIO' && event.target.matches('input[data-answer-choice]')) {mark(radios().indexOf(event.target));advance();}
    });
    box.addEventListener('keydown',event=>{
      if (event.isComposing || event.keyCode===229 || event.ctrlKey || event.metaKey || event.altKey) return;
      const target=event.target;
      if (target.closest('button,a,select,[data-pm-help]')) return;
      if (q.control==='RADIO' && target.matches('input[data-answer-choice]')) {
        if (['ArrowLeft','ArrowRight','ArrowUp','ArrowDown'].includes(event.key)) {event.preventDefault();mark(cursor+(['ArrowLeft','ArrowUp'].includes(event.key)?-1:1),true);}
        else if (event.key==='Enter') {event.preventDefault();const input=radios()[cursor];if(input){input.checked=true;input.dispatchEvent(new Event('input',{bubbles:true}));advance();}}
        return;
      }
      if (event.key==='Enter' && target.matches('input[data-answer-field]:not([type=file])')) {
        event.preventDefault(); if (!target.reportValidity()) return;
        const fields=[...box.querySelectorAll('input[data-answer-field]:not(:disabled):not([type=file])')];
        const nextField=fields[fields.indexOf(target)+1];if(nextField)nextField.focus({preventScroll:true});else advance();
      }
    });
  };
  S.focusQuestion = (container, header = 20) => {
    if (!container) return;
    requestAnimationFrame(()=>{
      const rect=container.getBoundingClientRect();
      // Scroll the new question immediately; leave native touch keyboards under user control.
      if(rect.top < header+12 || rect.bottom > innerHeight-24) window.scrollTo({top:Math.max(0,scrollY+rect.top-header-20),behavior:'instant'});
      if(S.desktopQuestionInput()) container.querySelector('input[data-answer-field]:not(:disabled),input[data-answer-choice]:not(:disabled)')?.focus({preventScroll:true});
    });
  };

  S.helpDisplaySelect = (path, mode) => S.select("이미지·안내 표시 방식", path, mode || "ALWAYS", { ALWAYS: "항시 표시", ICON: "안내 아이콘 · 누르면 크게 보기" });
  S.productionTime = days => days == null ? "미등록" : Number(Number(days) * 24).toLocaleString("ko-KR", {maximumFractionDigits:3}) + "시간";
  S.isBase = (g) => ["CATEGORY", "SUBCATEGORY", "SERIES"].includes(g.role);
  S.isChoice = (t) => ["RADIO", "CHECKBOX"].includes(t);
  S.group = (id) => S.groups.find((g) => g.id === Number(id));
  S.status = {
    ACTIVE: "사용중",
    OUT_OF_STOCK: "재고없음",
    DISCONTINUED: "단종",
    DRAFT: "등록중",
  };
  S.badge = (text, color = "") =>
    `<span class="pms-tag ${S.e(color)}">${S.e(text)}</span>`;
  S.specSummary = (rows) => {
    if (!rows.length) return '<span class="pm-muted">—</span>';
    return `<button type="button" class="pm-spec-peek" data-spec-peek="${S.e(JSON.stringify(rows))}" aria-expanded="false" aria-label="실제 사양 전체 ${rows.length}개 보기"><span class="pm-spec-first"><span class="pm-spec-label">${S.e(rows[0].label)}</span><span>${S.e(rows[0].value)}</span></span>${rows.length > 1 ? `<span class="pm-spec-count">+${rows.length - 1}</span>` : ""}</button>`;
  };
  // Native modal dialog stays above other modal editors and blocks duplicate input.
  // Reference counting keeps the overlay visible until every overlapping request finishes.
  let busyCount = 0, busyDialog = null, busyTimer = null;
  S.busyStart = (label = "요청을 처리하고 있습니다.", elapsed = false, progress = null) => {
    clearTimeout(busyTimer);
    busyCount++;
    if (!busyDialog) {
      busyDialog = document.createElement("dialog");
      busyDialog.className = "pms-busy-dialog";
      busyDialog.setAttribute("aria-label", "처리 중");
      busyDialog.setAttribute("aria-busy", "true");
      busyDialog.innerHTML = '<div class="pms-busy-card" role="status" aria-live="polite"><strong data-busy-label></strong><span>완료될 때까지 잠시 기다려 주세요.</span><div class="pms-busy-track" role="progressbar" aria-label="요청 처리 중"><i></i></div><button type="button" data-busy-cancel-upload hidden>파일 업로드 취소</button></div>';
      busyDialog.addEventListener("cancel", event => event.preventDefault());
      busyDialog.querySelector("[data-busy-cancel-upload]").onclick = () => {
        document.querySelectorAll("[data-pms-upload-scope]").forEach(scope => scope._pmsFileState?.controller?.abort());
      };
      document.body.append(busyDialog);
    }
    const labelNode = busyDialog.querySelector("[data-busy-label]");
    const detail = busyDialog.querySelector(".pms-busy-card > span");
    const owner = Symbol();
    detail._owner = owner;
    labelNode.textContent = label;
    const started = performance.now();
    const tick = () => {
      if (detail._owner !== owner) return;
      const info = progress?.status;
      const part = info?.part > 0 && info.part <= info.total ? " · 묶음 " + info.part + "/" + info.total : "";
      const count = info?.inspected > 0 ? " · 검사 상태 " + Number(info.inspected).toLocaleString("ko-KR") + "건" : "";
      detail.textContent = (info?.stage || "서버 응답 대기") + part + count + " · " +
          Math.floor((performance.now() - started) / 1000) + "초 경과";
    };
    detail.setAttribute("aria-live", "off");
    detail.textContent = "완료될 때까지 잠시 기다려 주세요.";
    if (elapsed) tick();
    const timer = elapsed ? setInterval(tick, 1000) : null;
    busyDialog.querySelector("[data-busy-cancel-upload]").hidden = !S.pendingUploads;
    if (busyDialog.open) busyDialog.close();
    busyDialog.showModal();
    let ended = false;
    return () => {
      if (ended) return; ended = true;
      clearInterval(timer);
      busyCount = Math.max(0, busyCount - 1);
      busyDialog.querySelector("[data-busy-cancel-upload]").hidden = !S.pendingUploads;
      if (!busyCount) busyTimer = setTimeout(() => {
        if (!busyCount) busyDialog?.close();
      }, 90);
    };
  };
  S.withBusy = async (fn, label) => {
    const done = S.busyStart(label);
    try {
      await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
      return await fn();
    } finally { done(); }
  };
  S.api = async (path, method = "GET", body, signal, options = {}) => {
    const headers = { Accept: "application/json" };
    const opts = { method, headers, credentials: "same-origin", signal };
    const token = S.$('meta[name="_csrf"]')?.content,
      header = S.$('meta[name="_csrf_header"]')?.content;
    if (token && header) headers[header] = token;
    if (body !== undefined) {
      if (body instanceof FormData) {
        opts.body = body;
        if (path.startsWith(S.base + "/series-images/")) headers["X-Series-Editor"] = "1";
      }
      else {
        headers["Content-Type"] = "application/json";
        opts.body = JSON.stringify(body);
      }
    }
    const pricingCheck = /\/pricing\/diagnose(?:\?|$)/.test(path);
    const pricingSave = method === "PUT" && path.endsWith("/pricing");
    const processCheck = /\/products\/\d+\/validate(?:\?|$)/.test(path);
    const processSave = method === "PUT" && path.endsWith("/process") && body?.publish;
    const track = !options.quiet && (pricingCheck || pricingSave || processCheck || processSave);
    const progress = {};
    let poll = null, polling = false;
    if (track && window.crypto?.getRandomValues) {
      const ticket = Array.from(crypto.getRandomValues(new Uint8Array(16)), v => v.toString(16).padStart(2,"0")).join("");
      headers["X-Studio-Validation"] = ticket;
      poll = setInterval(async () => {
        if (polling) return;
        polling = true;
        try {
          const r = await fetch(S.base + "/validation-progress?ticket=" + ticket,
              {credentials:"same-origin", cache:"no-store", headers:{Accept:"application/json"}});
          if (r.ok) {
            const raw = await r.text();
            progress.status = raw ? JSON.parse(raw) : null;
          }
        } catch { /* Polling must never decide whether to publish. */ }
        finally { polling = false; }
      }, 1300);
    }
    const finish = options.quiet ? () => {} : S.busyStart(pricingCheck ? (options.validationStep || "주문 경로·가격표 범위·최종 금액을 검증하고 있습니다.")
      : pricingSave ? "최종 가격식을 다시 검증하고 저장하고 있습니다."
      : processCheck || processSave ? "질문 분기·입력제한·도면 연결의 전체 경로를 검증하고 있습니다. 조건이 많으면 시간이 걸릴 수 있습니다."
      : body instanceof FormData ? "파일을 업로드하고 있습니다."
      : /copy-plan$/.test(path) ? "복사할 구성의 의존성을 확인하고 있습니다."
      : /\/copy$/.test(path) ? "제품의 구성과 연결 설정을 복사하고 있습니다."
      : method === "GET" ? "정보를 불러오고 있습니다." : "변경사항을 처리하고 있습니다.", track, progress);
    try {
    const response = await fetch(
      path.startsWith("/") ? path : S.base + path,
      opts,
    );
    let data;
    try {
      data = await response.json();
    } catch {
      throw new Error(
        response.status === 401 || response.redirected
          ? "로그인이 만료되었습니다. 다시 로그인해 주세요."
          : "서버 응답을 읽을 수 없습니다. 상태 " + response.status,
      );
    }
    if (!response.ok || data.success === false) {
      const error = new Error(data.message || "요청 처리에 실패했습니다.");
      error.fieldErrors = data.fieldErrors;
      error.status = response.status;
      throw error;
    }
    return data.data === undefined ? data : data.data;
    } finally { clearInterval(poll); finish(); }
  };
  // API suffixes begin with '/'; pass them through this scoped helper.
  S.request = (path, method = "GET", body, signal, options) =>
    S.api(S.base + path, method, body, signal, options);
  S.notice = (text, ok = false) => {
    const el = S.$("#pms-notice");
    if (el)
      el.innerHTML = text
        ? `<div class="pms-alert ${ok ? "ok" : ""}">${S.e(text)}</div>`
        : "";
  };
  S.toast = (text) => {
    const el = document.createElement("div");
    el.className = "pms-toast";
    el.textContent = text;
    (S.$$("dialog[open]:not(.pms-busy-dialog)").at(-1) || document.body).append(el);
    el.setAttribute("role", "status");
    setTimeout(() => el.remove(), 3500);
  };
  S.run = async (button, fn) => {
    if (button?.disabled) return;
    if (S.pendingUploads) { S.toast("파일 업로드가 끝난 후 저장·진행해 주세요."); return; }
    if (button) button.disabled = true;
    const errorScope =
      button?.closest(".pms-dialog-body,.pms-panel") ||
      button?.closest("dialog")?.querySelector(".pms-dialog-body");
    if (errorScope) S.clearErrors?.(errorScope);
    try {
      return await fn();
    } catch (err) {
      const scope = errorScope || S.$$("dialog[open]:not(.pms-busy-dialog)").at(-1);
      if (!err.inlineShown) {
        if (scope) S.showErrors(scope, err.fieldErrors || { "": err.message });
        else S.notice(err.message);
      }
      S.toast(
        scope || err.inlineShown
          ? "저장·진행할 수 없습니다. 표시된 위치의 이유와 수정 안내를 확인해 주세요."
          : err.message,
      );
      console.error(err);
    } finally {
      if (button?.isConnected) button.disabled = false;
    }
  };
  // Shared by pricing, product configuration and process dialogs.
  S.focusField = (input, message = "") => {
    if (!input) return false;
    for (let parent = input.parentElement; parent; parent = parent.parentElement) if (parent.tagName === "DETAILS") parent.open = true;
    const scope = input.closest("dialog") || input.closest(".pms") || document;
    S.$$(".pms-field-guidance", scope).forEach(el => el.remove());
    S.$$(".pms-field-invalid", scope).forEach(el => { el.classList.remove("pms-field-invalid"); el.removeAttribute("aria-invalid"); });
    if (message) {
      input.classList.add("pms-field-invalid"); input.setAttribute("aria-invalid", "true");
      const hint = document.createElement("small"); hint.className = "pms-field-guidance"; hint.textContent = message;
      input.insertAdjacentElement("afterend", hint);
      input.addEventListener("input", () => { hint.remove(); input.classList.remove("pms-field-invalid"); input.removeAttribute("aria-invalid"); }, { once: true });
    }
    input.scrollIntoView({ block: "center", inline: "center" }); input.focus({ preventScroll: true }); return true;
  };
  S.catalog = async () => {
    S.groups = await S.request("/groups");
    S.overview?.();
    return S.groups;
  };
  S.field = (label, path, value, type = "text", extra = "") =>
    `<label><span>${S.e(label)}</span><input data-path="${S.e(path)}" type="${type}" value="${S.e(value)}" ${extra}></label>`;
  S.textarea = (label, path, value, max = 2000) =>
    `<label class="pms-textarea-field"><span>${S.e(label)}</span><textarea data-path="${S.e(path)}" rows="3" maxlength="${max}">${S.e(value)}</textarea></label>`;
  S.check = (label, path, value, css = "") =>
    `<label class="${css || "pms-check"}"><input type="checkbox" data-path="${S.e(path)}" ${value ? "checked" : ""}><span>${S.e(label)}</span></label>`;
  S.internalValue = (key) => `<details class="pm-internal-value"><summary>내부 식별값 확인 · 읽기 전용</summary><label><span>저장·분기 연결용 value</span><input type="text" value="${S.e(key)}" readonly aria-readonly="true"></label><small>시스템에서 자동 생성하는 값입니다. 표시명을 수정해도 이 연결값은 유지됩니다.</small></details>`;
  S.checkField = (title, label, path, value) =>
    `<div class="pms-control-field"><span class="pms-field-label">${S.e(title)}</span>${S.check(label, path, value)}</div>`;
  S.select = (label, path, value, options) =>
    `<label><span>${S.e(label)}</span><select data-path="${S.e(path)}">${Object.entries(
      options,
    )
      .map(
        ([key, text]) =>
          `<option value="${S.e(key)}" ${key === value ? "selected" : ""}>${S.e(text)}</option>`,
      )
      .join("")}</select></label>`;
  S.labels = (source, prefix, withName = false, name = "") => {
    const labels = source?.labels || source;
    const labelMax = withName ? 120 : 80;
    return `<div class="pms-form-grid ${withName ? "four" : ""}">${S.field("고객용 표시명", prefix + ".labels.customer", labels?.customer, "text", 'maxlength="' + labelMax + '" data-mirror="' + S.e(prefix) + '"')}${S.field("생산팀용 표시명", prefix + ".labels.production", labels?.production, "text", 'maxlength="' + labelMax + '"')}${S.field("관리팀용 표시명", prefix + ".labels.management", labels?.management, "text", 'maxlength="' + labelMax + '"')}${withName ? S.field("제품명 구성 문자 (빈칸 가능)", prefix + ".namePart", name, "text", 'maxlength="160"') : ""}</div>`;
  };
  S.customerLabel = (source, prefix = "", title = "질문 이름 (고객용)") =>
    S.field(title, prefix + ".labels.customer", source?.labels?.customer, "text", 'maxlength="80" data-customer-label');
  S.get = (obj, path) =>
    path
      .split(".")
      .filter(Boolean)
      .reduce((v, k) => v?.[k], obj);
  S.set = (obj, path, value) => {
    const keys = path.split(".").filter(Boolean);
    if (keys.some((k) => ["__proto__", "prototype", "constructor"].includes(k)))
      throw Error("잘못된 경로");
    const last = keys.pop();
    let target = obj;
    for (const k of keys) {
      if (target[k] === undefined) target[k] = {};
      target = target[k];
    }
    target[last] = value;
  };
  S.bind = (root, obj, changed = () => {}) => {
    root._pmsBinding?.abort();
    root._pmsBinding = new AbortController();
    const eventOptions = { signal: root._pmsBinding.signal };
    root.addEventListener(
      "input",
      (event) => {
        const el = event.target;
        if (
          !el.dataset.path ||
          el.tagName === "SELECT" ||
          el.type === "checkbox"
        )
          return;
        update(el);
      },
      eventOptions,
    );
    root.addEventListener(
      "change",
      (event) => {
        const el = event.target;
        if (!el.dataset.path) return;
        if (el.tagName === "SELECT" || el.type === "checkbox") update(el);
      },
      eventOptions,
    );
    function update(el) {
      const path = el.dataset.path;
      const old = S.get(obj, path);
      let value =
        el.type === "checkbox"
          ? el.checked
          : el.type === "number"
            ? el.value === ""
              ? null
              : Number(el.value)
            : el.value;
      if (el.dataset.mirror !== undefined) {
        const p = el.dataset.mirror;
        for (const suffix of [
          "labels.production",
          "labels.management",
          "namePart",
        ]) {
          const key = (p ? p + "." : "") + suffix,
            previous = S.get(obj, key);
          const input = S.$$("[data-path]", root).find(
            (x) => x.dataset.path === key || x.dataset.path === "." + key,
          );
          if (
            input &&
            (previous === old || previous === undefined || previous === null)
          ) {
            S.set(obj, key, value);
            input.value = value;
          }
        }
      }
      S.set(obj, path, value);
      if (el.hasAttribute("data-customer-label")) {
        const prefix = path.slice(0, -"customer".length);
        S.set(obj, prefix + "production", value);
        S.set(obj, prefix + "management", value);
      }
      S.dirty = true;
      changed(path, value, el);
    }
  };
  S.newField = () => ({
    guide: "",
    placeholder: "",
    key: S.key("F"),
    labels: { customer: "", production: "", management: "" },
    namePart: "",
    bundleKey: null,
    assetIds: [],
    required: true,
    allowNegative: false,
    min: 0,
    max: null,
    step: 1,
    minLength: 0,
    maxLength: 500,
    format: "ANY",
    unit: "",
    extensions: ["jpg", "jpeg", "png", "pdf"],
    minFiles: 0,
    maxFiles: 5,
    maxFileMB: 10,
  });
  S.fieldRows = (fields, control, prefix = "fields") =>
    fields
      .map(
        (f, i) =>
          `<details class="pms-list-row pms-editor" ${S.editorAttrs(f.key, i === 0)} data-field-index="${i}"><summary class="pms-row-head"><span class="pms-handle" title="드래그하여 필드 순서를 변경합니다">⠿</span><strong data-editor-title>입력 ${i + 1} · ${S.e(f.labels?.management || "새 필드")}</strong><button type="button" class="pms-remove" data-remove-field="${i}">×</button></summary><div class="pms-editor-body">${S.labels(f, prefix + "." + i, true, f.namePart)}${S.internalValue(f.key)}${control === "NUMBER" ? S.field("입력 예시 (placeholder · 선택사항)", prefix + "." + i + ".placeholder", f.placeholder || "", "text", 'inputmode="decimal" maxlength="40"') + S.checkField("초기 입력값", "실제 기본값으로 설정", prefix + "." + i + ".useDefault", f.useDefault) : ""}${S.textarea("입력 시 안내메시지", prefix + "." + i + ".guide", f.guide || "", 2000)}${S.helpDisplaySelect(prefix + "." + i + ".helpDisplay", f.helpDisplay)}<div class="pms-form-grid ${control === "NUMBER" ? "pm-number-settings-grid" : "four"} pms-section">${S.checkField("입력 여부", "필수 입력", prefix + "." + i + ".required", f.required)}${control === "NUMBER" ? S.checkField("음수 입력", "음수 허용", prefix + "." + i + ".allowNegative", f.allowNegative) + S.field("단위", prefix + "." + i + ".unit", f.unit, "text", 'maxlength="20"') + S.field("입력 간격", prefix + "." + i + ".step", f.step, "number", 'min="0.001" step="0.001"') + S.field("최소값", prefix + "." + i + ".min", f.min, "number", 'step="0.001"') + S.field("최대값", prefix + "." + i + ".max", f.max, "number", 'step="0.001"') : control === "FILE" ? S.field("최소 개수", prefix + "." + i + ".minFiles", f.minFiles, "number", 'min="0" max="20"') + S.field("최대 개수", prefix + "." + i + ".maxFiles", f.maxFiles, "number", 'min="1" max="20"') + S.field("파일당 최대 MB", prefix + "." + i + ".maxFileMB", f.maxFileMB, "number", 'min="1" max="20"') : `${S.field("최소 글자 수", prefix + "." + i + ".minLength", f.minLength, "number", 'min="0" max="10000"')}${S.field("최대 글자 수", prefix + "." + i + ".maxLength", f.maxLength, "number", 'min="1" max="10000"')}${S.select("형식 검증", prefix + "." + i + ".format", f.format, { ANY: "제한 없음", EMAIL: "이메일", PHONE: "전화번호", ALPHANUMERIC: "영문·숫자" })}`}</div>${control === "FILE" ? `<div class="pms-check-grid" data-validation-path="${prefix}.${i}.extensions">${["jpg", "jpeg", "png", "gif", "webp", "pdf", "txt", "csv", "xlsx", "xls", "docx", "doc", "pptx", "ppt", "zip", "hwp", "hwpx"].map((ext) => `<label class="pms-check"><input type="checkbox" data-field-ext="${i}" value="${ext}" ${f.extensions.includes(ext) ? "checked" : ""}>${ext}</label>`).join("")}</div>` : ""}</div></details>`,
      )
      .join("");
  S.fieldEvents = (root, fields, rerender, prefix = "fields") => {
    S.trackEditors(root);
    root.addEventListener("click", (e) => {
      const button = e.target.closest("[data-remove-field]");
      if (button) {
        fields.splice(Number(button.dataset.removeField), 1);
        S.dirty = true;
        rerender();
      }
    });
    root.addEventListener("change", (e) => {
      if (e.target.dataset.fieldExt !== undefined) {
        const f = fields[Number(e.target.dataset.fieldExt)];
        f.extensions = S.$$(
          `[data-field-ext="${e.target.dataset.fieldExt}"]:checked`,
          root,
        ).map((x) => x.value);
        S.dirty = true;
      }
    });
    S.sortable(root, "[data-field-index]", (from, to) => {
      fields.splice(to, 0, fields.splice(from, 1)[0]);
      rerender();
    });
  };
  S.sortable = (root, selector, onMove) => {
    root._pmsSortable?.destroy?.();
    if (!window.Sortable)
      throw new Error(
        "순서 변경 기능을 불러오지 못했습니다. 화면을 새로고침해 주세요.",
      );
    root._pmsSortable = new Sortable(root, {
      draggable: selector,
      handle: ".pms-handle",
      animation: matchMedia("(prefers-reduced-motion: reduce)").matches
        ? 0
        : 220,
      easing: "cubic-bezier(.2,.7,.2,1)",
      ghostClass: "pms-sort-ghost",
      chosenClass: "pms-sort-chosen",
      dragClass: "pms-sort-drag",
      fallbackClass: "pms-sort-fallback",
      forceFallback: true,
      fallbackOnBody: false,
      fallbackTolerance: 4,
      delay: 100,
      delayOnTouchOnly: true,
      touchStartThreshold: 5,
      scroll: true,
      scrollSensitivity: 70,
      scrollSpeed: 12,
      onStart: () => {
        root._pmsDirtyBeforeDrag = S.dirty;
        document.body.classList.add("pms-sorting");
      },
      onEnd: async (event) => {
        document.body.classList.remove("pms-sorting");
        const from = event.oldDraggableIndex,
          to = event.newDraggableIndex;
        if (from === to || from == null || to == null) return;
        try {
          S.dirty = true;
          await S.withBusy(() => onMove(from, to), "항목 순서를 변경하고 있습니다.");
          const moved = S.$$(selector, root)[to];
          moved?.classList.add("pms-moved");
          setTimeout(() => moved?.classList.remove("pms-moved"), 850);
          if (!root.hasAttribute("data-own-sort-notice")) S.toast(`${from + 1}번째 항목을 ${to + 1}번째로 이동했습니다. 저장·적용 버튼을 눌러 반영해 주세요.`);
        } catch (error) {
          S.notice(error.message);
          S.toast(error.message);
        }
      },
    });
  };
  // Keep wizard navigation outside the scrolling content, preserving its button nodes.
  S.dialogStageFooter = (dialog) => {
    const body = S.$(".pms-dialog-body", dialog);
    const actions = body?.querySelector(":scope > .pm-stage-actions");
    if (!actions) return;
    let footer = dialog.querySelector(":scope > .pms-dialog-foot");
    if (!footer) {
      footer = document.createElement("footer");
      footer.className = "pms-dialog-foot";
      dialog.append(footer);
    }
    footer.replaceChildren(...actions.childNodes);
    actions.remove();
    body.scrollTop = 0;
  };

  let dialogSequence = 0;
  S.dialog = (title, body, { wide = true, foot = "", onClose } = {}) => {
    const el = document.createElement("dialog");
    el.className = "pms pms-dialog" + (wide ? "" : " narrow");
    el.innerHTML = `<header class="pms-dialog-head"><h2>${S.e(title)}</h2><button type="button" data-close aria-label="닫기">×</button></header><div class="pms-dialog-body">${body}</div>${foot ? `<footer class="pms-dialog-foot">${foot}</footer>` : ""}`;
    const titleId = "pms-dialog-title-" + ++dialogSequence;
    S.$("h2", el).id = titleId;
    el.setAttribute("aria-labelledby", titleId);
    document.body.append(el);
    S.$("[data-close]", el).onclick = () => el.close();
    el.addEventListener("close", () => {
      S.$$("[data-pms-upload-scope]", el).forEach((scope) => scope._pmsFileState?.controller?.abort());
      onClose?.();
      el.remove();
    });
    el.showModal();
    return el;
  };
  S.confirm = async (text) =>
    new Promise((resolve) => {
      const dialog = S.dialog("확인", `<p>${S.e(text)}</p>`, {
        wide: false,
        foot: '<button data-no>취소</button><button class="primary" data-yes>계속</button>',
        onClose: () => resolve(false),
      });
      S.$("[data-no]", dialog).onclick = () => dialog.close();
      S.$("[data-yes]", dialog).onclick = () => {
        resolve(true);
        dialog.close();
      };
    });
  // File drops use the same upload/import function as the picker. Never synthesize
  // a FileList: assigning input.files is inconsistent across supported browsers.
  const fileDropBindings = new WeakMap();
  S.isFileDrag = event => {
    const data = event.dataTransfer;
    return !!data && (Array.from(data.types || []).some(type => type.toLowerCase() === "files")
      || Array.from(data.items || []).some(item => item.kind === "file") || data.files?.length > 0);
  };
  S.acceptsFile = (file, accept = "") => {
    const rules = accept.toLowerCase().split(",").map(rule => rule.trim()).filter(Boolean);
    if (!rules.length) return true;
    const name = file.name.toLowerCase(), extension = name.split(".").pop();
    const mime = file.type?.toLowerCase() || ({jpg:"image/jpeg",jpeg:"image/jpeg",png:"image/png",gif:"image/gif",webp:"image/webp",bmp:"image/bmp",svg:"image/svg+xml"})[extension] || "";
    return rules.some(rule => rule.startsWith(".") ? name.endsWith(rule)
      : rule.endsWith("/*") ? mime.startsWith(rule.slice(0,-1)) : mime === rule);
  };
  S.bindFileDrop = (zone, receive, options = {}) => {
    if (!zone) return () => {};
    fileDropBindings.get(zone)?.();
    zone.dataset.pmsFileDrop = "";
    let depth = 0;
    const reset = () => { depth = 0; zone.classList.remove("over"); };
    const busy = () => options.isBusy?.() || options.input?.disabled || zone.getAttribute("aria-disabled") === "true";
    const reject = message => (options.onError || S.toast)(message);
    const owns = event => event.target?.closest?.('[data-pms-file-drop]') === zone;
    const enter = event => {
      if (!owns(event) || !S.isFileDrag(event)) return;
      event.preventDefault();event.stopPropagation();depth++;
      if (!busy()) zone.classList.add("over");
    };
    const over = event => {
      if (!owns(event) || !S.isFileDrag(event)) return;
      event.preventDefault();event.stopPropagation();
      if (event.dataTransfer) event.dataTransfer.dropEffect = busy() ? "none" : "copy";
      if (!busy()) zone.classList.add("over");else zone.classList.remove("over");
    };
    const leave = event => {
      if (!owns(event)) return;
      depth = Math.max(0,depth-1);
      if (!depth && !zone.contains(event.relatedTarget)) reset();
    };
    const drop = event => {
      if (!owns(event) || !S.isFileDrag(event)) return;
      event.preventDefault();event.stopPropagation();reset();
      if (busy()) return;
      const data = event.dataTransfer;
      const folders = Array.from(data.items || []).some(item => {
        try { return item.webkitGetAsEntry?.()?.isDirectory; } catch { return false; }
      });
      if (folders) return reject("폴더는 등록할 수 없습니다. 폴더 안의 파일을 선택해 끌어 놓아 주세요.");
      const selected = Array.from(data.files || []);
      if (!selected.length) return reject("드롭한 파일을 읽지 못했습니다. 파일 선택 버튼으로 다시 선택해 주세요.");
      if (options.multiple === false && selected.length !== 1) return reject("이 영역에는 파일을 하나씩 등록해 주세요.");
      Promise.resolve().then(() => { if (zone.isConnected && !busy()) return receive(selected); })
        .catch(error => reject(error.message || "파일을 등록할 수 없습니다. 다시 선택해 주세요."));
    };
    const events = {dragenter:enter,dragover:over,dragleave:leave,drop};
    Object.entries(events).forEach(([name,handler]) => zone.addEventListener(name,handler));
    const cleanup = () => {
      Object.entries(events).forEach(([name,handler]) => zone.removeEventListener(name,handler));
      reset();delete zone.dataset.pmsFileDrop;fileDropBindings.delete(zone);
    };
    fileDropBindings.set(zone,cleanup);return cleanup;
  };
  // Dropping a desktop file outside a bound area must not replace the editor page.
  // Existing drop handlers and internal text/row/sort drags retain their own behavior.
  document.addEventListener("dragover",event => {
    if (!event.defaultPrevented && S.isFileDrag(event)) event.preventDefault();
  });
  document.addEventListener("drop",event => {
    if (!event.defaultPrevented && S.isFileDrag(event)) {
      event.preventDefault();S.toast("파일을 등록할 이미지·파일 영역 위에 끌어 놓아 주세요.");
    }
  });
  const fileDrafts = new WeakMap();
  const fileIcon = '<svg viewBox="0 0 24 24" width="32" height="32" aria-hidden="true"><path d="M5 3h9l5 5v13H5zM14 3v6h5M8 13h8M8 17h6" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linejoin="round"/></svg>';
  const fileAccept = ".jpg,.jpeg,.png,.gif,.webp,.pdf,.txt,.csv,.xlsx,.xls,.docx,.doc,.pptx,.ppt,.zip,.hwp,.hwpx";
  S.files = (files, editable = true, options = {}) => {
    const rows = (files || []).filter(Boolean), images = rows.filter((f) => f.image);
    const title = options.title || (editable ? "이미지·파일 등록" : "등록된 이미지·파일");
    const saveLabel = options.testOnly ? "테스트 진행 시 파일은 저장되지 않습니다. 분기 재현을 위해 선택 개수만 기억합니다." : options.saveLabel || (options.answerField ? "다음 질문을 누를 때 답변으로 반영됩니다." : "해당 저장 버튼을 눌러야 최종 반영됩니다.");
    return `<section class="pm-upload-area ${editable ? "editable" : "readonly"}" aria-label="${S.e(title)}"><header class="pm-upload-heading"><div>${options.scopeLabel ? `<span class="pm-upload-owner" data-file-scope>${S.e(options.scopeLabel)}</span>` : ""}<strong>${S.e(title)}</strong><small>${rows.length}개 · 이미지를 누르면 확대해서 볼 수 있습니다.</small></div>${editable ? '<button type="button" data-cancel-files hidden>등록 변경 취소</button>' : ""}</header>${options.description ? `<p class="pms-help pm-upload-description">${S.e(options.description)}</p>` : ""}<div class="pms-files" data-pm-gallery="${S.e(JSON.stringify(images))}" data-pm-gallery-title="${S.e(title)}">${rows.map((f, i) => `<article class="pms-file">${f.image && f.url ? `<button type="button" class="pms-file-image" data-pm-image="${images.indexOf(f)}" aria-label="${S.e(f.name)} 미리보기 확대"><img src="${S.e(f.url)}" alt="${S.e(f.name)}" loading="lazy"></button>` : `<div class="pm-file-placeholder">${fileIcon}<span>${S.e((f.name || "파일").split(".").pop().toUpperCase())}</span></div>`}<div class="pm-file-copy">${f.url ? `<a href="${S.e(f.url)}${f.url.includes("?") ? "&" : "?"}download=true" target="_blank" rel="noopener">${S.e(f.name)}</a>` : `<strong>${S.e(f.name || "등록된 파일")}</strong>`}<small>${f.image ? "이미지 미리보기" : "첨부파일"}</small></div>${editable ? `<div class="pm-file-actions"><button type="button" data-replace-file="${i}" aria-label="${S.e(f.name)} 새 파일로 교체">교체</button><button type="button" data-remove-file="${i}" class="danger" aria-label="${S.e(f.name)} 등록 목록에서 삭제">삭제</button></div>` : ""}</article>`).join("")}${!rows.length ? `<div class="pm-upload-empty" ${editable ? 'tabindex="0" role="button" aria-label="파일 선택 또는 여기에 끌어 놓기"' : ""}>${fileIcon}<strong>${editable ? "등록할 이미지나 파일을 추가해 주세요." : "등록된 파일이 없습니다."}</strong>${editable ? "<span>이 영역을 누르거나 파일을 끌어 놓으세요.</span>" : ""}</div>` : ""}</div>${editable ? `<div class="pms-drop" tabindex="0" role="button" aria-label="이미지·파일 선택"><span class="pm-upload-add" aria-hidden="true">＋</span><span><strong>이미지·파일 선택</strong><small>클릭 또는 이 카드 안에 파일을 끌어 놓아 추가 · 여러 파일 선택 가능</small></span><input type="file" multiple hidden accept="${S.e(options.accept || fileAccept)}" ${options.answerField ? `data-answer-field="${S.e(options.answerField)}"` : ""}></div><input type="file" data-replace-picker hidden><p class="pms-help pm-upload-help">삭제·교체는 현재 등록 목록에만 적용됩니다. <strong>${S.e(saveLabel)}</strong> ‘등록 변경 취소’로 이 영역의 변경을 되돌릴 수 있습니다.</p><span class="pm-upload-status" role="status" aria-live="polite"></span>` : ""}${options.answerField ? `<small data-answer-files="${S.e(options.answerField)}">${rows.length ? rows.length + "개 파일 등록됨" : ""}</small>` : ""}</section>`;
  };
  S.fileEvents = (root, files, updated = () => {}, uploadPath = S.base + "/assets/stage", options = {}) => {
    if (!root) return;
    root.dataset.pmsUploadScope = "";
    let state = fileDrafts.get(files);
    if (!state) { state = { baseline: files.slice(), controller: null, serial: 0, busy: false }; fileDrafts.set(files, state); }
    state.files = files;
    root._pmsFileState = state;
    root._pmsFileOptions = options;
    const area = S.$(".pm-upload-area", root), drop = S.$(".pms-drop", root), input = S.$(".pms-drop input[type=file]", root), replacement = S.$("[data-replace-picker]", root);
    if (!drop || !input) { S.bindMedia?.(root); return; }
    const accept = options.accept || input.accept;
    input.accept = accept;
    const changed = () => JSON.stringify(files.map((f) => f.id)) !== JSON.stringify(state.baseline.map((f) => f.id));
    const refreshStatus = () => {
      const cancel = S.$("[data-cancel-files]", root);
      if (cancel) { cancel.hidden = !changed() && !state.busy; cancel.textContent = state.busy ? "업로드 취소" : "등록 변경 취소"; }
      root.setAttribute("aria-busy", String(state.busy));
      S.$$("[data-remove-file],[data-replace-file]", root).forEach((b) => { b.disabled = state.busy; });
      drop.setAttribute("aria-disabled", String(state.busy));
      area?.setAttribute("aria-disabled", String(state.busy));
      const status = S.$(".pm-upload-status", root);
      if (status) status.textContent = state.busy ? "파일을 업로드하고 있습니다…" : changed() ? "등록 목록이 변경되었습니다. 저장하거나 변경을 취소해 주세요." : "";
    };
    function render() {
      if (!root.isConnected) return;
      root.innerHTML = S.files(files, true, { ...options, accept });
      S.fileEvents(root, files, updated, uploadPath, { ...options, accept });
    }
    async function add(selected, index = null) {
      if (!selected.length || state.busy) return;
      if (index != null && selected.length !== 1) return S.toast("교체할 파일은 하나만 선택해 주세요.");
      if (options.maxFiles != null && files.length + selected.length - (index == null ? 0 : 1) > options.maxFiles)
        return S.toast(`파일은 최대 ${options.maxFiles}개까지 등록할 수 있습니다. 기존 파일을 삭제한 뒤 추가해 주세요.`);
      for (const file of selected) {
        if (!S.acceptsFile(file,input.accept)) return S.toast(`${file.name}: 허용된 파일 형식을 선택해 주세요.`);
        if (file.size > (options.maxFileMB ?? 20) * 1024 * 1024) return S.toast(`${file.name}: 파일당 ${options.maxFileMB ?? 20}MB 이하로 등록해 주세요.`);
      }
      const selectedId = index == null ? null : files[index]?.id;
      const body = options.testOnly ? null : new FormData();
      if (body) selected.forEach((file) => body.append("files", file));
      const serial = ++state.serial;
      state.controller = new AbortController(); state.busy = true; root._pmsUploading = true; S.pendingUploads++;
      options.onBusy?.(true); refreshStatus();
      let failure = null;
      try {
        const added = options.testOnly ? selected.map(file => ({
          id: "local-test-" + crypto.randomUUID(), name: file.name, image: false
        })) : await S.api(uploadPath, "POST", body, state.controller.signal);
        if (serial !== state.serial || !root.isConnected || options.isCurrent?.() === false) return;
        if (!Array.isArray(added) || !added.length) throw Error("업로드한 파일을 확인해 주세요.");
        if (index == null) files.push(...added);
        else {
          const currentIndex = files.findIndex((f) => f.id === selectedId);
          if (currentIndex < 0) return;
          files.splice(currentIndex, 1, added[0]);
        }
        S.dirty = true; updated();
      } catch (e) { if (e.name !== "AbortError") failure = e.message; }
      finally {
        S.pendingUploads = Math.max(0, S.pendingUploads - 1);
        if (serial === state.serial) { state.busy = false; state.controller = null; root._pmsUploading = false; }
        options.onBusy?.(false); render();
        if (failure && root.isConnected) { if (options.onError) options.onError(failure); else S.showErrors(root, { "": failure }); }
      }
    }
    drop.onclick = () => { if (!state.busy) { input.value = ""; input.click(); } };
    input.onclick = (e) => e.stopPropagation();
    drop.onkeydown = (e) => { if ((e.key === "Enter" || e.key === " ") && !state.busy) { e.preventDefault(); input.value = ""; input.click(); } };
    input.onchange = () => add([...input.files]);
    const empty = S.$(".pm-upload-empty", root);
    if (empty) {
      empty.onclick = drop.onclick;
      empty.onkeydown = drop.onkeydown;
    }
    S.bindFileDrop(area, selected => add(selected), { input, isBusy: () => state.busy });
    S.$$("[data-replace-file]", root).forEach((b) => { b.onclick = () => {
      if (state.busy) return;
      replacement.dataset.replaceIndex = b.dataset.replaceFile; replacement.accept = accept; replacement.value = ""; replacement.click();
    }; });
    replacement.onchange = () => add([...replacement.files], Number(replacement.dataset.replaceIndex));
    S.$$("[data-remove-file]", root).forEach((b) => { b.onclick = () => {
      if (state.busy) return;
      files.splice(Number(b.dataset.removeFile), 1); S.dirty = true; updated(); render();
    }; });
    S.$("[data-cancel-files]", root).onclick = () => {
      if (state.busy) { state.controller?.abort(); return; }
      files.splice(0, files.length, ...state.baseline); S.dirty = true; updated(); render();
    };
    S.bindMedia?.(root); refreshStatus();
  };
  S.commitFileDrafts = (root) => S.$$("[data-pms-upload-scope]", root).forEach((scope) => {
    if (scope._pmsFileState) scope._pmsFileState.baseline = (scope._pmsFileState.files || []).slice();
  });
  S.pager = (page, total, action = "page") => {
    let start = Math.floor(page / 5) * 5;
    return `<div class="pms-pager"><button data-${action}="0" ${page <= 0 ? "disabled" : ""}>FIRST</button><button data-${action}="${Math.max(0, page - 1)}" ${page <= 0 ? "disabled" : ""}>PREV</button>${Array.from({ length: Math.max(0, Math.min(5, total - start)) }, (_, i) => `<button data-${action}="${start + i}" class="${page === start + i ? "current" : ""}">${start + i + 1}</button>`).join("")}<button data-${action}="${page + 1}" ${page >= total - 1 ? "disabled" : ""}>NEXT</button><button data-${action}="${Math.max(0, total - 1)}" ${page >= total - 1 ? "disabled" : ""}>LAST</button></div>`;
  };
  S.labelSamples = (f) => `<div class="pm-live-sample"><strong>실제 표시 예시</strong><div class="pm-label-examples">${Object.entries({ customer: "고객", production: "생산팀", management: "관리팀" }).map(([key, name]) => `<span><small>${name} 화면</small><b>${S.e(f.labels?.[key] || "표시명")}</b> : <em>___</em>${f.unit ? ` <span>(${S.e(f.unit)})</span>` : ""}</span>`).join("")}</div><small>표시명은 입력칸 앞에, 단위는 입력한 값 뒤에 표시됩니다. 저장되는 숫자는 세 화면에서 같습니다.</small></div>`;
  function refreshChoiceLocks(grid) {
    const boxes = [...grid.querySelectorAll("input[type=checkbox][data-exclusive]")];
    const checked = new Set(boxes.filter(box => box.checked).map(box => box.dataset.answerChoice));
    for (const box of boxes) {
      if (box.disabled && !box.dataset.choiceLock) continue;
      const locked = !box.checked && JSON.parse(box.dataset.exclusive).some(key => checked.has(key));
      box.disabled = locked;
      if (locked) box.dataset.choiceLock = "true"; else delete box.dataset.choiceLock;
    }
  }
  document.addEventListener("change", event => {
    const grid = event.target.closest(".pm-answer-choices");
    if (grid && event.target.matches("[data-exclusive]")) refreshChoiceLocks(grid);
  }, true);
  S.summaryRows = (rows, settings, role) => {
    const rules = (settings || []).filter(rule => rule.role === role);
    if (!rules.length) return rows.slice();
    const configured = new Set(rules.map(rule => rule.groupId));
    const matching = new Map();
    for (const row of rows) {
      if (!matching.has(row.groupId)) matching.set(row.groupId, []);
      matching.get(row.groupId).push(row);
    }
    const visible = rules.filter(rule => rule.visible).flatMap(rule => matching.get(rule.groupId) || []);
    return visible.concat(rows.filter(row => !configured.has(row.groupId)));
  };
  S.choiceExclusions = (body,q,readOnly=false) => {
        if (q.control === "CHECKBOX" && q.choices.length > 1) {
          const editor = document.createElement("details");
          editor.className = "pms-rule-disclosure";
          editor.innerHTML = '<summary>동시 선택 제한 설정</summary><div class="pms-rule-editor"><label class="pms-rule-field"><span>기준 보기</span><select></select></label><fieldset class="pms-rule-options"><legend>함께 선택할 수 없는 보기</legend><p>지정한 보기끼리는 동시에 선택할 수 없습니다.</p><div class="pms-rule-grid"></div></fieldset></div>';
          body.append(editor);
          const selector = editor.querySelector("select");
          q.choices.forEach(c => selector.add(new Option(c.labels.customer || c.key,c.key)));
          const fieldset = editor.querySelector(".pms-rule-grid");
          const render = () => {
            fieldset.replaceChildren();
            const current = q.choices.find(c => c.key === selector.value);
            for (const other of q.choices.filter(c => c !== current)) {
              const label = document.createElement("label");
              const box = document.createElement("input"); box.type = "checkbox";
              box.checked = (current.excludes || []).includes(other.key) || (other.excludes || []).includes(current.key);
              box.onchange = () => {
                current.excludes = (current.excludes || []).filter(key => key !== other.key);
                other.excludes = (other.excludes || []).filter(key => key !== current.key);
                if (box.checked) current.excludes.push(other.key);
              };
              const name = document.createElement("span");
              name.textContent = other.labels.customer || other.key;
              label.className = "pms-rule-choice";
              label.append(box, name);
              fieldset.append(label);
            }
          };
          selector.onchange = render; render();
          if (readOnly) editor.querySelectorAll("input,select").forEach(el => el.disabled = true);
        }
  };
  S.summaryButton = (host, product) => {
    const open = document.createElement("button");
    open.className = "pms-summary-trigger"; open.type = "button"; open.textContent = "주체별 표기 옵션관리"; host.append(open);
    open.onclick = () => {
      const groups = product.groups.map(g => ({groupId:g.id,labels:g.labels}));
      const roles = {customer:"고객",production:"생산팀",management:"관리팀"};
      const lists = {};
      for (const role of Object.keys(roles)) {
        const rules = (product.summaryOptions || []).filter(rule => rule.role === role);
        lists[role] = S.summaryRows(groups,rules.map(rule=>({...rule,visible:true})),role)
          .map(group => ({...group,visible:rules.find(rule=>rule.groupId===group.groupId)?.visible ?? true}));
      }
      const dialog = S.dialog("주체별 표기 옵션관리",'<label class="pms-summary-role"><span>표시 대상</span><select data-role></select></label><div class="pms-summary-list"><div class="pms-summary-columns" aria-hidden="true"><span>표시</span><span>질문명</span><span>순서 변경</span></div><div data-options></div></div>', {wide:false, foot:'<button type="button" class="primary" data-save>표기 설정 저장</button>'});
      dialog.classList.add("pms-summary-dialog");
      const selector = dialog.querySelector("[data-role]");
      for (const [role,name] of Object.entries(roles)) selector.add(new Option(name,role));
      function paint() {
        const role = selector.value, list = lists[role], host = dialog.querySelector("[data-options]");
        host.innerHTML = list.map((group, index) => {
          const name = S.e(group.labels?.[role] || group.labels?.customer || "질문 " + group.groupId);
          const id = dialog.getAttribute("aria-labelledby") + "-visible-" + index;
          return `<div class="pms-summary-row">
            <input id="${id}" type="checkbox" data-visible="${index}" ${group.visible ? "checked" : ""}>
            <label for="${id}">${name}</label>
            <div class="pms-summary-moves">
              <button type="button" data-up="${index}" aria-label="${name} 위로 이동" ${index === 0 ? "disabled" : ""}></button>
              <button type="button" data-down="${index}" aria-label="${name} 아래로 이동" ${index === list.length - 1 ? "disabled" : ""}></button>
            </div></div>`;
        }).join("");
        host.onchange = event => {if(event.target.matches("[data-visible]")) list[Number(event.target.dataset.visible)].visible = event.target.checked;};
        host.onclick = event => {
          const button = event.target.closest("[data-up],[data-down]"); if(!button) return;
          const i=Number(button.dataset.up ?? button.dataset.down), j=i+(button.hasAttribute("data-up")?-1:1);
          [list[i],list[j]]=[list[j],list[i]];paint();
          const row = host.children[j];
          (row.querySelector(button.hasAttribute("data-up") ? "[data-up]:enabled" : "[data-down]:enabled") || row.querySelector("input")).focus();
        };
      }
      selector.onchange=paint;paint();
      const save=dialog.querySelector("[data-save]");
      save.onclick=()=>S.run(save,async()=>{
        const options=Object.entries(lists).flatMap(([role,items])=>items.map(({groupId,visible})=>({role,groupId,visible})));
        const saved=await S.request("/products/"+product.id+"/summary-options","PUT",{version:product.version,options});
        product.version=saved.version;product.summaryOptions=saved.summaryOptions;dialog.close();S.toast("표기 순서와 표시 항목을 저장했습니다.");
      });
    };
  };
  S.optionBadge = (badge) => {
    const text = String(badge?.text || '').normalize('NFC').trim();
    if (!text || Array.from(text).length > 6) return '';
    const color = (v, fallback) => /^#[0-9a-f]{6}$/i.test(v || '') ? v : fallback;
    const shape = ['PILL','ROUND','RECT'].includes(badge.shape) ? badge.shape.toLowerCase() : 'pill';
    return `<span class="pm-option-badge is-${shape}" style="color:${color(badge.textColor,'#000000')};background-color:${color(badge.backgroundColor,'#ffffff')}">${S.e(text)}</span>`;
  };
  S.badgeFields = (owner, path) => {
    owner.badge ||= {text:'',shape:'PILL',textColor:'#000000',backgroundColor:'#ffffff'};
    return `<section class="pm-badge-editor"><strong>선택지 뱃지 <small>선택사항 · 1~6글자</small></strong><div class="pms-form-grid two">${S.field('뱃지 문구',path+'.badge.text',owner.badge.text,'text','maxlength="12" placeholder="예: 추천, BEST"')}${S.select('뱃지 형태',path+'.badge.shape',owner.badge.shape || 'PILL',{PILL:'타원형 (기본)',ROUND:'둥근 사각형',RECT:'사각형'})}${S.field('글자 색상',path+'.badge.textColor',owner.badge.textColor || '#000000','color')}${S.field('배경 색상',path+'.badge.backgroundColor',owner.badge.backgroundColor || '#ffffff','color')}</div><p class="pm-badge-preview" data-badge-preview="${S.e(path)}">${S.optionBadge(owner.badge)}</p><small>문구를 비우면 뱃지를 표시하지 않습니다.</small></section>`;
  };
  S.checkBadge = (badge) => {
    const text = String(badge?.text || '').normalize('NFC').trim();
    return text && (Array.from(text).length > 6 || /[\u0000-\u001f\u007f-\u009f]/.test(text)) ? '뱃지 문구는 줄바꿈 없이 1~6글자로 입력해 주세요.' : null;
  };
  S.bindBadgePreviews = (root, read) => {
    root._pmBadgeBinding?.abort();root._pmBadgeBinding=new AbortController();
    const update=event=>{
      const path=event.target.dataset.path;
      if(!path?.includes('.badge.'))return;
      queueMicrotask(()=>{
        const base=path.split('.badge.')[0],target=[...root.querySelectorAll('[data-badge-preview]')].find(n=>n.dataset.badgePreview===base);
        if(target)target.innerHTML=S.optionBadge(read(base)?.badge);
      });
    };
    for(const type of ['input','change'])root.addEventListener(type,update,{signal:root._pmBadgeBinding.signal});
  };
  S.inputAnswer = (q, answer = {}, disabled = false, assets = new Map(), testOnly = false) => {
    const choices = answer.choices || [], fields = answer.fields || {};
    const resolve = (id) => assets instanceof Map ? assets.get(id) : assets?.[id];
    if (S.isChoice(q.control)) {
      // Attachments belong to a stable choice key, never its display position.
      // Keep gallery buttons and download links outside the input label so inspecting
      // an attachment cannot change the customer's answer or its pricing conditions.
      const hasMedia = (q.choices || []).some((c) => (c.assetIds || []).some((id) => resolve(id)));
      return `<div class="pms-check-grid pm-answer-choices ${hasMedia ? "has-media" : ""}">${(q.choices || []).map((c) => {
        const name = c.labels?.customer || c.key;
        const conflicts = (q.choices || []).filter(other => (c.excludes || []).includes(other.key) || (other.excludes || []).includes(c.key)).map(other => other.key);
        const initiallyLocked = !disabled && !choices.includes(c.key) && conflicts.some(key => choices.includes(key));
        return `<article class="pm-answer-choice" data-choice-key="${S.e(c.key)}">${S.optionBadge(c.badge)}<label class="pms-check"><input type="${q.control === "RADIO" ? "radio" : "checkbox"}" name="q-${S.e(q.key)}" data-answer-choice="${S.e(c.key)}" data-exclusive="${S.e(JSON.stringify(conflicts))}" ${initiallyLocked ? 'data-choice-lock="true" disabled' : ""} ${choices.includes(c.key) ? "checked" : ""} ${disabled ? "disabled" : ""}><span>${S.e(name)}</span></label>${S.help ? S.help(c, (c.assetIds || []).map(resolve).filter(Boolean), name + " 안내") : ""}</article>`;
      }).join("")}</div>`;
    }
    function fieldHtml(f) {
      const attr = `data-answer-field="${S.e(f.key)}" aria-label="${S.e(f.labels?.customer || f.key)}" ${f.required ? 'aria-required="true"' : ""} ${disabled ? "disabled" : ""}`;
      let input;
      if (q.control === "TEXTAREA") input = `<textarea ${attr} rows="4" maxlength="${f.maxLength ?? 500}">${S.e(fields[f.key])}</textarea>`;
      else if (q.control === "FILE") {
        const ids = Array.isArray(fields[f.key]) ? fields[f.key] : [];
        const list = ids.map((id) => resolve(id) || { id, name: testOnly ? "이전 테스트에서 선택한 파일" : "등록된 파일", image: false });
        input = `<div data-answer-upload="${S.e(f.key)}">${S.files(list, !disabled, { testOnly, answerField: f.key, accept: (f.extensions || []).map((x) => "." + x).join(",") })}</div><small>허용 형식: ${S.e((f.extensions || []).join(", "))} · 최대 ${f.maxFiles ?? 5}개 · 파일당 ${f.maxFileMB ?? 10}MB</small>`;
      } else {
        const number = q.control === "NUMBER";
        input = `<div class="pm-answer-value"><input ${attr} type="${number ? "number" : "text"}" value="${S.e(fields[f.key] ?? (number && f.useDefault ? f.placeholder : ""))}" ${number && !f.useDefault && f.placeholder != null && String(f.placeholder) !== "" ? `placeholder="${S.e(f.placeholder)}"` : ""} ${number ? `step="${f.step ?? 1}" ${f.min != null ? `min="${f.min}"` : !f.allowNegative ? 'min="0"' : ""} ${f.max != null ? `max="${f.max}"` : ""}` : `maxlength="${f.maxLength ?? 500}"`}>${f.unit ? `<span class="pm-answer-unit">(${S.e(f.unit)})</span>` : ""}</div>`;
      }
      return `<div class="pm-answer-field ${q.control === "TEXTAREA" || q.control === "FILE" ? "wide" : ""}" data-field-key="${S.e(f.key)}"><label><span><strong>${S.e(f.labels?.customer || f.key)}</strong>${f.required ? ' <span class="pm-required-mark">필수</span>' : ""}</span>${q.control === "FILE" ? "" : input}</label>${q.control === "FILE" ? input : ""}${q.control === "NUMBER" ? `<small class="pm-effective-limit">입력 범위 <strong>${S.e(f.min ?? (!f.allowNegative ? 0 : "제한 없음"))} ~ ${S.e(f.max ?? "제한 없음")}</strong> · 간격 ${S.e(f.step ?? 1)}</small>` : ""}${S.help ? S.help(f, (f.assetIds || []).map(resolve).filter(Boolean), (f.labels?.customer || "입력 항목") + " 안내") : ""}</div>`;
    }
    if (q.control !== "NUMBER") return `<div class="pms-form-grid two pm-answer-fields">${(q.fields || []).map(fieldHtml).join("")}</div>`;
    const bundles = new Map();
    for (const f of q.fields || []) { const key = f.bundleKey || f.key; if (!bundles.has(key)) bundles.set(key, []); bundles.get(key).push(f); }
    return `<div class="pm-number-answer-bundles" style="--pm-number-columns:${Math.min(4,Math.max(1,(q.fields||[]).length))}" data-number-fields="${(q.fields||[]).length}">${[...bundles.values()].map((fs) => `<section class="pm-number-answer-bundle ${fs.length > 1 ? "grouped" : ""}">${fs.length > 1 ? '<div class="pm-answer-bundle-title">함께 입력하는 항목</div>' : ""}<div class="pms-form-grid two pm-answer-fields">${fs.map(fieldHtml).join("")}</div></section>`).join("")}</div>`;
  };
  S.readAnswer = (root, q, previous = {}) => {
    if (S.isChoice(q.control)) return { choices: S.$$("[data-answer-choice]:checked", root).map((x) => x.dataset.answerChoice), fields: {} };
    const fields = {}, allowed = new Set((q.fields || []).map((f) => f.key));
    S.$$("[data-answer-field]", root).forEach((input) => {
      const key = input.dataset.answerField;
      if (!allowed.has(key)) return;
      if (input.type === "file") {
        const upload = input.closest("[data-answer-upload]");
        const list = upload?._pmsFileState?.files;
        if (list) fields[key] = list.map((a) => a.id);
        else if (Array.isArray(previous.fields?.[key])) fields[key] = previous.fields[key].slice();
      } else if (input.value !== "") fields[key] = input.type === "number" ? Number(input.value) : input.value;
    });
    return { choices: [], fields };
  };
  S.answerFileEvents = (root, q, answer = {}, assets = new Map(), options = {}) => {
    if (q.control !== "FILE") return;
    S.$$('[data-answer-upload]', root).forEach((upload) => {
      const field = (q.fields || []).find((f) => f.key === upload.dataset.answerUpload);
      if (!field) return;
      const ids = Array.isArray(answer.fields?.[field.key]) ? answer.fields[field.key] : [];
      const files = ids.map((id) => assets.get(id) || { id, name: options.testOnly ? "이전 테스트에서 선택한 파일" : "등록된 파일", image: false });
      S.fileEvents(upload, files, () => {
        files.forEach((a) => assets.set(a.id, a));
        answer.fields ??= {}; answer.fields[field.key] = files.map((a) => a.id);
        options.onChange?.(answer, field);
        upload.dispatchEvent(new Event("change", { bubbles: true }));
      }, options.uploadPath || S.base + "/assets/stage", { ...options, answerField: field.key,
        accept: (field.extensions || []).map((ext) => "." + ext).join(","), maxFiles: field.maxFiles ?? 5, maxFileMB: field.maxFileMB ?? 10 });
    });
  };
  window.addEventListener("beforeunload", (e) => {
    if (S.dirty || S.seriesPending?.()) {
      e.preventDefault();
      e.returnValue = "";
    }
  });
})();

(function (S) {
  // Validation paths use the same dot notation as data-path.
  S.clearErrors = (root) => {
    S.$$("[data-pms-error]", root).forEach((el) => el.remove());
    S.$$("[data-pms-invalid]", root).forEach((el) => {
      el.removeAttribute("aria-invalid");
      const ids = (el.getAttribute("aria-describedby") || "")
        .split(" ")
        .filter((x) => !x.startsWith("pms-error-"));
      if (ids.length) el.setAttribute("aria-describedby", ids.join(" "));
      else el.removeAttribute("aria-describedby");
      delete el.dataset.pmsInvalid;
    });
  };
  let errorSequence = 0;
  // Only offer named choices for direct, single-predicate SHOW rules.
  // Other visibility rules and restrictions are still checked by the server.
  S.branchRoutes = (process, branches) => {
    const questions = process?.questions || [];
    const names = obj => obj?.labels?.customer || obj?.labels?.management;
    const result = new Set();
    for (const id of new Set((branches || []).flatMap(b => (b.conditions || []).map(c => c.groupKey)))) {
      const target = questions.find(q => q.key === id);
      if (!target || target.fixed || target.visible) continue;
      const groups = new Map();
      for (const rule of process.rules || []) {
        if (!rule.actions?.some(a => a.targetKey === id && a.effect === "SHOW") || rule.conditions?.length !== 1) continue;
        const c = rule.conditions[0], source = questions.find(q => q.key === c.groupKey);
        if (source?.control !== "RADIO" || c.operator !== "EQ" || !names(source)) continue;
        const choices = groups.get(source.key) || new Set();
        for (const v of source.choices || []) if (c.choiceKeys?.includes(v.key) && names(v)) choices.add(names(v));
        if (choices.size) groups.set(source.key, choices);
      }
      for (const [key, choices] of groups) result.add("‘" + names(target) + "’ 질문 표시 연결: ‘" + names(questions.find(q=>q.key===key)) + "’ → " + [...choices].join(" / "));
    }
    return [...result];
  };
  S.branchAdvice = (issue, process, terms) => {
    const owner = (terms || []).find(t => "terms." + t.key === issue.target);
    const routes = S.branchRoutes(process, owner?.branches);
    if (issue.code === "PRICE_BRANCH_GAP") return [
      ...routes,
      "이 항을 일부 경로에서만 계산한다면 ‘적용 경로 설정 → 적용 조건 추가’에서 해당 경로의 기준 질문과 답변을 선택하세요. ‘조건 반영 → 적용 조건 반영’을 누르면 기존 분기와 표를 유지하면서 이 항의 범위가 좁아집니다.",
      "재현 경로에서도 금액이 필요하다면 ‘조건 묶음 추가’에서 그 경로에서 실제 묻는 질문을 고르고 계산식을 연결하세요. 무료로 정한 경로는 고정 0원을 지정할 수 있습니다."
    ];
    if (issue.code === "PRICE_BRANCH_OVERLAP") return ["재현 입력에서 동시에 맞은 묶음의 ‘상세 적용 조건’을 열어 공통으로 선택된 보기나 숫자 경계를 확인하세요. 하나만 적용할 가격이면 조건을 나누고, 두 금액을 모두 더해야 하면 각각 별도의 항으로 구성하세요."];
    const advice = {
      PRICE_UNREACHABLE_TERM: "이 항을 계산할 실제 주문을 하나 정한 뒤, 그 주문의 질문 표시 조건 → 항 전체 적용 조건 → 분기 조건 순서로 비교하세요. 세 단계가 같은 답변에서 함께 성립해야 합니다.",
      PRICE_TABLE_GAP: "재현 입력의 축 값이 어느 행·열에도 속하지 않는지 확인하세요. 가격표 편집 → 적용 범위에서 경계 포함 여부와 표 밖 처리를 확인하고, 판매할 범위에 필요한 기준·금액을 추가하세요.",
      PRICE_NUMERIC_PATH_UNUSED: "재현 경로에서 표시된 질문과 입력묶음을 확인하세요. 이 입력에 가격이 필요하면 해당 묶음에서 항을 추가하고, 이미 등록한 항이 있다면 적용 경로 조건을 비교하세요.",
      PRICE_VALIDATION_LIMIT: "검사가 끝나지 않은 항·질문을 상세 근거에서 확인하세요. 같은 답변을 중복 검사하는 분기나 불필요한 표 기준을 정리한 후 전체 검사를 다시 실행하세요."
    };
    return advice[issue.code] ? [advice[issue.code]] : [];
  };
  // Only render server findings. Display grouping must never determine publication status.
  S.branchIssueHtml = (i) => {
    const d = i.detail;
    const advice = S.errorAdvice(i.message, i.code, i.location);
    const count = d?.occurrences > 1 ? '<strong class="pms-help">동일 원인 ' +
        S.e(Number(d.occurrences).toLocaleString("ko-KR")) + '회 · 대표 사례 표시</strong>' : '';
    const witness = d?.example ? '<details><summary style="cursor:pointer">재현 입력 보기</summary><p>' +
        S.e(d.example) + '</p></details>' : '';
    return '<div style="overflow-wrap:anywhere">' + count + '<p>' + S.e(i.message) + '</p>' +
        (advice ? '<p class="pm-fix-example"><b>수정 방법</b> · ' + S.e(advice) + '</p>' : '') +
        witness + '</div>';
  };
  S.branchErrorText = (v, hasDetails = false) => {
    const errors = (v.issues || []).filter(i => i.severity === "ERROR");
    const lines = (hasDetails ? errors.slice(0, 4) : errors).map(i => {
      const advice = S.errorAdvice(i.message, i.code, i.location);
      const count = i.detail?.occurrences > 1 ? " (" + i.detail.occurrences + "회)" : "";
      return i.location + count + " · " + i.message + (advice ? "\n" + advice : "");
    });
    if (hasDetails && errors.length > 4) lines.push("외 " + (errors.length - 4) + "개 원인이 있습니다. 검증 결과에서 전체 내용을 확인하세요.");
    return lines.length ? "분기 검증 · 수정 필요\n" + lines.join("\n\n") : "검증이 완료되지 않았습니다. 전체 검증을 다시 실행하세요.";
  };
  S.errorAdvice = (message, code = "", location = "") => {
    const m = String(message || "");
    if (!code && m.includes("분기 검증 · 수정 필요")) return "";
    if (code === "DIAGRAM_AXIS" || code === "BRANCH_OVERFLOW") return "";
    if (code === "DIAGRAM_PATH" || code === "DIAGRAM") return "해당 도면의 설정에서 치수 원본과 가감값, 도형별 최소 크기·조정 단위 및 표시 조건을 확인하세요.";
    if (code === "ISSUE_LIMIT") return "표시된 항목을 수정하고 전체 검증을 다시 실행하세요.";
    if (code === "LIMIT") return "검사 미완료 상태에서는 등록할 수 없습니다. 임시저장 후 안내된 조건을 확인하고 전체 검증을 다시 실행하세요.";
    if (code === "NUMBER_CASE" && m.includes("범위 중복")) return "";
    if (code === "DEFAULT" || code === "DEFAULT_SUM") return "숫자 답변의 실제 기본값을 이 경로의 개별 범위와 합계에 맞추거나 기본값 사용을 해제하세요.";
    if (code === "NUMERIC_CHOICE_PATH" && m.includes("0으로 나눌")) return "위 보기의 계산용 숫자 식에서 해당 입력으로 분모가 0이 됩니다. 분모 식을 바꾸거나 이 값에서 해당 보기를 선택할 수 없도록 분기하세요.";
    if (code === "NUMERIC_CHOICE_PATH" || code === "NUMERIC_CHOICE") return "선택지의 계산용 숫자 설정에서 참조한 앞 질문의 표시 조건과 허용 범위, 계산 결과를 확인하세요.";
    if (code === "LIMIT_COVERAGE" && m.includes("한도")) return "해당 입력제한의 조건이 참조하는 숫자 경계와 선택지 조합 수를 확인하고 전체 검증을 다시 실행하세요.";
    if (code === "LIMIT_COVERAGE") return "입력제한에서 앞 질문의 각 선택지와 숫자 경계에 정확히 한 조건만 적용되도록 수정하세요.";
    if (code === "EMPTY_DOMAIN" && !/합계|입력제한/.test(m)) return "답변 수정에서 필수 입력 형식, 허용 범위와 선택 가능한 보기를 확인하세요.";
    if (code === "INPUT_LIMIT" || code === "EMPTY_DOMAIN" || /합계 제한|입력제한/.test(m)) return "해당 숫자 질문의 최소·최대와 간격을 확인하고 입력제한에서 같은 경로의 개별값과 합계가 함께 성립하도록 조정하세요.";
    if (code === "PATH" && /충돌: (표시|필수|서로 다른)/.test(m)) return "적용 분기에서 같은 질문에 상반된 동작이 동시에 적용되는 구간을 분리하세요. 동시에 맞아야 하는 조건은 같은 동작으로 통일하세요.";
    if (code === "PATH" && /경우의 수|보기가 없습니다/.test(m)) return "이 질문으로 연결되는 앞 답변과 보기 제한을 확인하고 빠진 선택지나 숫자 구간을 연결하세요.";
    if (code === "INPUT_NOTICE") return "이 질문의 안내메시지 설정에서 참조하는 답변과 표시 조건을 확인하세요.";
    if (code === "RULE") return "해당 연결에서 조건 원본이 대상보다 앞에 있는지, 조건과 동작이 현재 질문·보기를 참조하는지 확인하세요.";
    if (code === "QUESTION") return "해당 질문의 답변 수정에서 표시된 항목과 입력 형식을 확인하세요.";
    if (code === "FIXED") return "제품의 고정 사양과 현재 연결된 선택지를 대조하고 누락된 값을 다시 지정하세요.";
    if (m.includes("수정 예시:")) return "";
    if (/계산 결과는 ±10억/.test(m)) return "선택지의 값·식 설정에서 참조한 숫자 필드를 확인하세요. 재현값이 제작 범위를 넘으면 원본 필드의 최대값을 지정하고, 실제로 허용하는 치수라면 계산식의 단위와 연산을 확인하세요.";
    if (code === "UNREACHABLE_RULE") return "연관관계 설정에서 ‘" + location + "’ 연결을 열고, 조건을 만족하는 보기가 앞 단계에서 허용되는지, 숫자 경계가 입력 범위 안인지 확인하세요.";
    if (code === "UNREACHABLE_QUESTION") return "‘" + location + "’을 항상 물으면 기본 흐름에서 표시하고, 특정 답변에서만 물으면 그 답변에서 이 질문으로 ‘질문 표시’를 연결하세요.";
    if (/의존성|선행.*(생략|건너)|앞 질문.*(생략|건너)/.test(m))
      return "재현 경로의 원본 질문과 영향을 받는 질문을 확인하세요. 그 값을 사용해야 하면 원본 질문을 먼저 표시하고, 그 경로에서 입력을 받지 않으면 값을 사용하는 질문도 같은 조건에서 생략하세요.";
    if (/범위 중복/.test(m))
      return "수정 예시: ‘W 300 이하’와 ‘W 500 이하’는 겹칩니다. 두 번째를 ‘W 300 초과 AND W 500 이하’로 나누세요. W 조건과 H 조건도 동시에 성립할 수 있으므로 함께 확인해 주세요.";
    if (/충돌|동시에 (적용|일치|성립)/.test(m))
      return "수정 예시: 같은 대상에 ‘1·2·3 선택 → A·B 표시’와 ‘3·4 선택 → B·C 표시’를 함께 연결할 수 없습니다. 3을 한 조건에만 넣거나 하나의 연결로 합치세요. 체크박스는 다른 답변도 동시에 선택할 수 있으므로, 같은 대상의 동작은 한 연결에서 정의하세요.";
    if (/만족하는 값이 입력 범위에 없|입력값이 없/.test(m))
      return "수정 예시: 입력 최대값이 500이면 ‘500 초과’ 조건은 실행되지 않습니다. 입력 제한 또는 조건값을 변경하고, ‘500 초과 AND 300 이하’처럼 서로 모순되는 조건도 제거해 주세요.";
    if (code === "LIMIT" || /검증.*한도|경우의 수.*한도|대표 입력 조합.*초과/.test(m))
      return "안내된 질문 위치와 한도 종류(서로 다른 상태·탐색 횟수·질문별 입력 조합)를 확인해 주세요. 해당 질문을 참조하는 연관관계·입력제한·계산식의 중복 또는 분리 가능한 입력 묶음을 확인하세요. 미검증 상태의 등록완료는 차단되며, 작성 내용은 임시저장할 수 있습니다.";
    if (/원본.*앞|대상.*뒤|순서|후속/.test(m) && /규칙|조건|연결|질문/.test(m))
      return "수정 예시: ‘사이즈 → 문 수량’ 연결이 있으면 사이즈 질문을 먼저 두세요. 순서를 뒤집으려면 해당 연관관계를 먼저 수정·삭제해야 합니다.";
    if (/보기.*없|필드.*없/.test(m))
      return "수정 예시: 삭제한 답변이나 필드를 참조하는 연관관계가 있는지 확인하세요. 관계를 새 답변으로 바꾸거나 삭제한 뒤 다시 저장하세요.";
    if (/고정 사양/.test(m))
      return "수정 예시: 질문에서 제외한 그룹은 ‘고정 사양 입력’ 단계에서 실제 저장할 값 하나를 지정해 주세요.";
    if (/실 제품.*(수정|변경|삭제)|소속.*제품/.test(m))
      return "수정 예시: 현재 사양과 재고를 보존하려면 제품을 복사한 뒤 복사본의 구성을 수정하세요.";
    return "";
  };
  S.showErrors = (root, errors, focus = true) => {
    if (!root) return;
    S.clearErrors(root);
    let first = null;
    for (const [path, message] of Object.entries(errors || {})) {
      const input = S.$$("[data-path]", root).find(
        (el) => el.dataset.path.replace(/^\./, "") === path.replace(/^\./, ""),
      );
      const target =
        input ||
        S.$$("[data-validation-path]", root).find(
          (el) => el.dataset.validationPath === path,
        ) ||
        (path === "fields" ? S.$("#pms-fields", root) : null) ||
        root;
      for (
        let el = target;
        el && el !== root.parentElement;
        el = el.parentElement
      )
        if (el.tagName === "DETAILS") el.open = true;
      const note = document.createElement("div");
      note.className = "pms-field-error";
      note.dataset.pmsError = path;
      note.id = "pms-error-" + ++errorSequence;
      note.textContent = message;
      const advice = S.errorAdvice(message);
      if (advice) note.append(document.createTextNode("\n" + advice));
      note.setAttribute("role", "alert");
      if (input) {
        input.setAttribute("aria-invalid", "true");
        input.dataset.pmsInvalid = "1";
        input.setAttribute(
          "aria-describedby",
          (
            (input.getAttribute("aria-describedby") || "") +
            " " +
            note.id
          ).trim(),
        );
        (input.closest("label") || input.parentElement).append(note);
      } else {
        note.classList.add("pms-section-error");
        target.prepend(note);
        note.tabIndex = -1;
      }
      first ||= input || note;
    }
    if (first && focus) {
      first.scrollIntoView({ block: "center", behavior: "auto" });
      first.focus({ preventScroll: true });
    }
  };
  S.requestAt = async (root, path, method, body, prefix = "") => {
    try {
      return await S.request(path, method, body);
    } catch (error) {
      const fields = error.fieldErrors || { "": error.message };
      S.showErrors(
        root,
        Object.fromEntries(
          Object.entries(fields).map(([key, value]) => [
            key ? prefix + key : "",
            value,
          ]),
        ),
      );
      error.inlineShown = true;
      throw error;
    }
  };
  S.checkCustomerLabel = (labels, prefix, max, errors) => {
    const value = labels?.customer ?? "";
    if (!value.trim()) errors[prefix + "labels.customer"] = "고객용 이름을 입력해 주세요.";
    else if (value.length > max)
      errors[prefix + "labels.customer"] = "고객용 이름은 " + max + "자 이하로 입력해 주세요.";
  };
  S.checkLabels = (labels, prefix, max, errors) => {
    for (const [key, name] of Object.entries({
      customer: "고객용",
      production: "생산팀용",
      management: "관리팀용",
    })) {
      const value = labels?.[key] ?? "";
      if (!value.trim())
        errors[prefix + "labels." + key] = name + " 표시명을 입력해 주세요.";
      else if (value.length > max)
        errors[prefix + "labels." + key] =
          name + " 표시명은 " + max + "자 이하로 입력해 주세요.";
    }
  };
  S.checkUniqueLabels = (items, prefix, errors) => {
    for (const key of ["customer", "production", "management"]) {
      const seen = new Map();
      items.forEach((item, i) => {
        const name = (item.labels?.[key] || "")
          .normalize("NFC")
          .trim()
          .toLowerCase();
        if (!name) return;
        if (seen.has(name)) {
          const other = seen.get(name);
          errors[prefix + i + ".labels." + key] =
            `${other + 1}번째 항목과 표시명이 같습니다.`;
          errors[prefix + other + ".labels." + key] =
            `${i + 1}번째 항목과 표시명이 같습니다.`;
        } else seen.set(name, i);
      });
    }
  };
  S.checkFields = (fields, control, errors, prefix = "fields.") => {
    if (S.isChoice(control)) return;
    if (!fields.length) {
      errors.fields = "입력 필드를 한 개 이상 추가해 주세요.";
      return;
    }
    if (control === "NUMBER" && fields.some((f) => f.bundleKey)) {
      const bundles = new Map();
      fields.forEach((field, index) => {
        const key = field.bundleKey || "__independent__";
        if (!bundles.has(key)) bundles.set(key, []);
        bundles.get(key).push({ field, index });
      });
      for (const rows of bundles.values()) {
        const local = {};
        S.checkUniqueLabels(rows.map((row) => row.field), "", local);
        for (const [path, message] of Object.entries(local)) {
          const [index, ...rest] = path.split(".");
          errors[prefix + rows[Number(index)].index + "." + rest.join(".")] = message;
        }
      }
    } else S.checkUniqueLabels(fields, prefix, errors);
    const fieldKeys = new Set();
    fields.forEach((f, i) => {
      if (fieldKeys.has(f.key)) errors[prefix + i + ".key"] = "입력 필드의 내부 value가 중복됩니다. 새 입력 필드로 다시 생성해 주세요.";
      fieldKeys.add(f.key);
      const p = prefix + i + ".";
      S.checkLabels(f.labels, p, 120, errors);
      if ((f.namePart || "").length > 160)
        errors[p + "namePart"] = "제품명 구성 문자는 160자 이하입니다.";
      if ((f.unit || "").length > 20)
        errors[p + "unit"] = "단위는 20자 이하입니다.";
      const validNumber = (
        key,
        min,
        max,
        integer = false,
        optional = false,
      ) => {
        const n = f[key];
        if (optional && (n == null || n === "")) return;
        if (
          n == null ||
          n === "" ||
          !Number.isFinite(Number(n)) ||
          (integer && !Number.isInteger(Number(n))) ||
          n < min ||
          n > max
        )
          errors[p + key] =
            `${min}~${max} 범위의 ${integer ? "정수" : "숫자"}를 입력해 주세요.`;
      };
      if (control === "NUMBER") {
        validNumber("min", f.allowNegative ? -1e9 : 0, 1e9, false, true);
        validNumber("max", f.allowNegative ? -1e9 : 0, 1e9, false, true);
        validNumber("step", 0.001, 1e9, false, true);
        for (const key of ["min", "max", "step"])
          if (
            f[key] != null &&
            Math.abs(
              Number(f[key]) * 1000 - Math.round(Number(f[key]) * 1000),
            ) > 1e-5
          )
            errors[p + key] = "소수 셋째 자리까지만 입력할 수 있습니다.";
        if (f.min != null && f.max != null && f.min > f.max) {
          errors[p + "min"] = "최소값은 최대값 이하여야 합니다.";
          errors[p + "max"] = "최대값은 최소값 이상이어야 합니다.";
        }
      } else if (control === "FILE") {
        validNumber("minFiles", 0, 20, true);
        validNumber("maxFiles", 1, 20, true);
        validNumber("maxFileMB", 1, 20, true);
        if (f.minFiles > f.maxFiles)
          errors[p + "minFiles"] = "최소 개수는 최대 개수 이하여야 합니다.";
        if (!f.extensions?.length)
          errors[p + "extensions"] =
            "허용할 파일 확장자를 한 개 이상 선택해 주세요.";
      } else {
        validNumber("minLength", 0, 10000, true);
        validNumber("maxLength", 1, 10000, true);
        if (f.minLength > f.maxLength)
          errors[p + "minLength"] =
            "최소 글자 수는 최대 글자 수 이하여야 합니다.";
      }
    });
  };
})(window.PMS);
(function (S) {
  // A body-level popup remains visible above horizontally scrollable tables.
  let trigger = null,
    popup = null,
    pinned = false,
    timer = null;
  const cancelClose = () => clearTimeout(timer);
  const close = () => {
    cancelClose();
    trigger?.setAttribute("aria-expanded", "false");
    trigger?.removeAttribute("aria-controls");
    popup?.remove();
    trigger = popup = null;
    pinned = false;
  };
  S.closeSpecPeek = close;
  const place = () => {
    if (!trigger?.isConnected || !popup) return close();
    const r = trigger.getBoundingClientRect();
    const box = popup.getBoundingClientRect();
    popup.style.left =
      Math.max(12, Math.min(r.left, innerWidth - box.width - 12)) + "px";
    popup.style.top =
      Math.max(
        12,
        r.bottom + box.height + 8 <= innerHeight - 12
          ? r.bottom + 8
          : r.top - box.height - 8,
      ) + "px";
  };
  const open = (button, pin = false) => {
    cancelClose();
    if (trigger === button) {
      pinned ||= pin;
      return;
    }
    close();
    let rows;
    try {
      rows = JSON.parse(button.dataset.specPeek);
    } catch {
      return;
    }
    trigger = button;
    pinned = pin;
    popup = document.createElement("section");
    popup.className = "pms pm-spec-popover";
    popup.id = "pm-spec-popover";
    popup.setAttribute("role", "region");
    popup.setAttribute("aria-label", "전체 구성 항목");
    popup.innerHTML = `<strong>전체 항목 · ${rows.length}개</strong><dl>${rows.map((r) => `<div><dt>${S.e(r.label)}</dt><dd>${S.e(r.value)}</dd></div>`).join("")}</dl>`;
    document.body.append(popup);
    trigger.setAttribute("aria-expanded", "true");
    trigger.setAttribute("aria-controls", popup.id);
    popup.onpointerenter = cancelClose;
    popup.onpointerleave = scheduleClose;
    place();
  };
  function scheduleClose() {
    cancelClose();
    if (!pinned) timer = setTimeout(close, 180);
  }
  document.addEventListener("pointerover", (e) => {
    if (e.pointerType === "touch") return;
    const b = e.target.closest("[data-spec-peek]");
    if (b) open(b);
  });
  document.addEventListener("pointerout", (e) => {
    if (trigger?.contains(e.target) && !trigger.contains(e.relatedTarget))
      scheduleClose();
  });
  document.addEventListener("focusin", (e) => {
    const b = e.target.closest("[data-spec-peek]");
    if (b) open(b);
  });
  document.addEventListener("focusout", (e) => {
    if (e.target === trigger && !popup?.contains(e.relatedTarget))
      scheduleClose();
  });
  document.addEventListener("click", (e) => {
    const b = e.target.closest("[data-spec-peek]");
    if (b) {
      if (trigger === b && pinned) close();
      else open(b, true);
    } else if (!popup?.contains(e.target)) close();
  });
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && popup) close();
  });
  document.addEventListener(
    "scroll",
    (e) => {
      if (popup && !popup.contains(e.target)) close();
    },
    true,
  );
  window.addEventListener("resize", close);
})(window.PMS);
