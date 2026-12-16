(function () {
  "use strict";
  const previous = new WeakMap();
  const messages = new WeakMap();
  let sequence = 0;
  function kind(el) {
    if (!(el instanceof HTMLInputElement || el instanceof HTMLTextAreaElement)) return;
    if (el.dataset.priceKind !== 'related') return el.dataset.priceKind;
    return el.closest('dialog')?.querySelector('[data-related-operation]')?.value === 'ADD' ? 'won' : 'rate';
  }
  function hint(k) {
    if (k === 'won') return '금액은 정수만 입력하세요. 차감은 -5000처럼 맨 앞에 - 한 개만 사용합니다. 공백·쉼표·소수점·단위는 제외하세요.';
    if (k === 'headers') return '기준값에는 음수나 문자를 넣을 수 없습니다. 300, 400, 500처럼 입력하세요.';
    if (k === 'factorTable') return '배율 표에 음수는 사용할 수 없습니다. 차감액은 금액 표에 입력해 주세요.';
    if (k === 'count') return '개수는 양의 정수로 입력하세요. 음수·소수는 사용할 수 없습니다.';
    return (k === 'axis' ? '기준값' : '단가·배율') + '에는 음수를 사용할 수 없습니다. 0 이상의 숫자만 소수 6자리까지 입력하세요. 차감액은 금액 칸에 넣어 주세요.';
  }
  function clear(el) {
    messages.get(el)?.remove();
    messages.delete(el);
    el.removeAttribute('aria-errormessage');
    el.removeAttribute('aria-invalid');
    el.removeAttribute('data-price-rejected');
    el.setCustomValidity('');
  }
  function warn(el, message, locked = false) {
    let tip = messages.get(el);
    if (!tip || !tip.isConnected) {
      tip = document.createElement('small');
      tip.id = 'pm-input-issue-' + (++sequence);
      tip.className = 'pm-price-input-issue';
      tip.setAttribute('role','alert');
      el.after(tip);
      messages.set(el,tip);
    }
    el.setAttribute('aria-invalid','true');
    el.setAttribute('aria-errormessage',tip.id);
    if (locked) el.dataset.priceRejected = 'true';
    const help = message || hint(kind(el));
    const text = help + (el.dataset.priceRejected ? ' 잘못된 입력을 중단했습니다. 지우기 키를 누르거나 칸을 다시 눌러 전체 값을 입력하세요.' : '');
    el.setCustomValidity(text);
    if (tip.textContent !== text) tip.textContent = text;
  }
  function restart(el) {
    if (!el.dataset.priceRejected) return;
    clear(el);
    el.value = '';
    el.dispatchEvent(new Event('input',{bubbles:true}));
  }
  function valid(k, v, partial) {
    if (k === 'headers') return /^[0-9.,;\s]*$/.test(v);
    if (k === 'factorTable') return !/[-−－]\s*[0-9.]/.test(v) && !/(?:^|[\t\n])[-−－]$/.test(v);
    if (v.length > 64) return false;
    if (partial && (v === '' || (k === 'won' && v === '-'))) return true;
    if (k === 'count') return /^[0-9]+$/.test(v);
    if (k === 'won') return /^-?[0-9]+$/.test(v);
    return (partial ? /^[0-9]+(?:[.][0-9]{0,6})?$/ : /^[0-9]+(?:[.][0-9]{1,6})?$/).test(v);
  }
  function listen(type, fn) {
    document.addEventListener(type, event => {
      const el = event.target, k = kind(el);
      if (k && !el.disabled && !el.readOnly) fn(event, el, k);
    }, true);
  }
  listen('focusin', (_, el, k) => {
    previous.set(el, el.value);
    el.title = hint(k);
    if (el instanceof HTMLTextAreaElement) return;
    el.inputMode = k === 'won' ? 'text' : k === 'count' ? 'numeric' : 'decimal';
  });
  function reject(event, el) {
    event.preventDefault();
    event.stopImmediatePropagation();
    warn(el, undefined, true);
  }
  listen('click', (_,el) => {
    if (el.dataset.priceRejected) {
      restart(el);
    }
  });
  listen('keydown', (ev,el) => {
    if(el.dataset.priceRejected && ['Backspace','Delete'].includes(ev.key)) {
      ev.preventDefault(); restart(el);
    }
  });
  function check(event, el, k, text, partial) {
    if (el.dataset.priceRejected) {
      const replace = el.value.length && el.selectionStart === 0 && el.selectionEnd === el.value.length;
      if (!replace && event.type!=='paste') return reject(event,el);
      if (event.type==='paste') el.select();
    }
    const v = el.selectionStart == null ? text :
      el.value.slice(0, el.selectionStart) + text + el.value.slice(el.selectionEnd);
    if (!valid(k, v, partial)) reject(event, el);
  }
  listen('paste', (ev, el, k) => check(ev, el, k, ev.clipboardData?.getData('text/plain') ?? '', false));
  listen('drop', (ev, el, k) => check(ev, el, k, ev.dataTransfer?.getData('text/plain') ?? '', false));
  listen('beforeinput', (ev, el, k) => {
    previous.set(el, el.value);
    if (el.dataset.priceRejected && ev.inputType?.startsWith('delete')) {
      ev.preventDefault(); restart(el); return;
    }
    if (ev.data != null && ev.inputType?.startsWith('insert')) check(ev, el, k, ev.data, true);
  });
  listen('input', (ev, el, k) => {
    if (!valid(k, el.value, true) || el.validity.badInput) {
      el.value = previous.get(el) ?? el.defaultValue;
      reject(ev, el);
      return;
    }
    previous.set(el, el.value);
    clear(el);
    el.style.color = k === 'won' && Number(el.value) < 0 ? '#aa3425' : '';
  });
  listen('focusout', (_, el, k) => {
    if (!el.dataset.priceRejected && el.value && !valid(k, el.value, false) && el.value !== el.defaultValue) warn(el);
  });
  // Price editors submit by JS, not a form submit. Guard the enclosing editor too.
  document.addEventListener('click', ev => {
    const action=ev.target.closest?.('button');
    if (!action || action.matches('[data-close],[data-cancel],[data-batch-cancel-check],[data-adjustment-cancel-check]')) return;
    const scope=action.closest('dialog,[data-price-section]');
    const bad=scope?.querySelector('[data-price-kind][aria-invalid="true"]:enabled');
    if (!bad || !bad.isConnected || !bad.getClientRects().length) return;
    ev.preventDefault(); ev.stopImmediatePropagation();
    bad.focus(); bad.select();
    bad.scrollIntoView({block:'center',inline:'nearest'});
  },true);
  document.addEventListener('change', ev => {
    if (!ev.target.matches?.('[data-related-operation]')) return;
    const el = ev.target.closest('dialog')?.querySelector('[data-related-value]');
    if (!el || el.disabled || !el.value || valid(kind(el), el.value, false)) return;
    el.value = '';
    el.dispatchEvent(new Event('input', { bubbles: true }));
    warn(el, '연산 방식이 바뀌어 이전 값을 비웠습니다. ' + hint(kind(el)));
  }, true);
})();
