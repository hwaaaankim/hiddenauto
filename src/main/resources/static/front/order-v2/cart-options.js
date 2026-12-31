(() => {
  'use strict';
  const box = document.getElementById('v2-cart');
  if (!box) return;
  const button = box.querySelector('button');
  const output = box.querySelector('[aria-live]');
  let request;
  async function verify() {
    request?.abort();
    const active = request = new AbortController();
    button.disabled = true;
    output.replaceChildren();
    try {
      const rows = JSON.parse(localStorage.getItem('hb-order-v2:' + box.dataset.user + ':cart') || '[]');
      if (!Array.isArray(rows)) throw new Error();
      if (!rows.length) output.textContent = '장바구니가 비어 있습니다.';
      for (const [index, row] of rows.entries()) {
        if (active.signal.aborted) return;
        const line = document.createElement('p');
        line.className = 'border-top py-2 text-break';
        output.append(line);
        line.textContent = (index + 1) + '번째 제품 확인 중…';
        const response = await fetch('/customer/v2/cart-options', {
          method: 'POST', signal: active.signal, redirect: 'error',
          headers: {'Content-Type':'application/json', 'X-Store-Token':box.dataset.token},
          body: JSON.stringify(row?.item || row || {})
        });
        if (response.status === 409 || response.status === 400) {
          line.textContent = (index + 1) + '번째 제품의 구성 또는 가격을 장바구니에서 다시 확인해 주세요.';
          continue;
        }
        if (!response.ok) throw new Error();
        const item = await response.json();
        const heading = document.createElement('strong');
        heading.textContent = (index + 1) + '. ' + item.name;
        line.replaceChildren(heading, document.createElement('br'), item.summary || '표시할 옵션이 없습니다.');
      }
    } catch (_) {
      if (!active.signal.aborted) output.textContent = '장바구니를 확인하지 못했습니다. 로그인과 연결 상태를 확인해 주세요.';
    } finally {
      if (request === active) button.disabled = false;
    }
  }
  box.addEventListener('toggle', () => box.open ? verify() : request?.abort());
  button.addEventListener('click', verify);
})();
