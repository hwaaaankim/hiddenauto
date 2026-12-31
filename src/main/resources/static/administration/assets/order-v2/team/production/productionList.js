/* /administration/assets/order-v2/team/production/productionList.js */

(function () {
	'use strict';

	const config = window.teamProductionOverviewConfig || {};

	// ===== DOM =====
	const $form = document.getElementById('team-production-filter-form');

	const $sortSpec = document.getElementById('team-production-sortSpec');
	const $sortBtns = Array.from(document.querySelectorAll('.team-production-sort-btn'));
	const $sortControls = Array.from(document.querySelectorAll('.team-production-sort-controls'));
	const $searchResetBtn = document.getElementById('team-production-search-reset-btn');
	const $sortResetBtn = document.getElementById('team-production-sort-reset-btn');
	const $orderIdFrom = document.getElementById('team-production-orderIdFrom');
	const $orderIdTo = document.getElementById('team-production-orderIdTo');
	const $singleDate = document.getElementById('team-production-singleDate');
	const $dateStepButtons = Array.from(document.querySelectorAll('.team-production-date-step'));
	const $rangeToggle = document.getElementById('team-production-range-toggle');
	const $rangeFields = document.getElementById('team-production-range-fields');
	const $startDate = document.getElementById('team-production-startDate');
	const $endDate = document.getElementById('team-production-endDate');

	const canBulkComplete = (document.getElementById('team-production-can-bulk-complete')?.value === 'true');
	const $btnBulkDone = document.getElementById('team-production-bulk-done-btn');

	const $checkAll = document.getElementById('team-production-check-all');
	const $items = Array.from(document.querySelectorAll('.team-production-check-item'));

	const pendingSingleCompleteIds = new Set();

	// ===== util =====
	function getCsrf() {
		const token = document.querySelector('meta[name="_csrf"]')?.getAttribute('content');
		const header = document.querySelector('meta[name="_csrf_header"]')?.getAttribute('content');
		return { token, header };
	}

	function buildJsonHeaders() {
		const csrf = getCsrf();
		const headers = {
			'Accept': 'application/json'
		};

		if (csrf.token && csrf.header) {
			headers[csrf.header] = csrf.token;
		}

		return headers;
	}

	function getCheckedItems() {
		return $items
			.filter(cb => cb && !cb.disabled && cb.checked)
			.map(cb => ({
				id: Number(cb.getAttribute('data-order-id')),
				status: String(cb.getAttribute('data-status') || '').trim().toUpperCase()
			}))
			.filter(x => !Number.isNaN(x.id));
	}

	function getCheckedIds() {
		return getCheckedItems().map(x => x.id);
	}

	function getInvalidForComplete(items) {
		return items.filter(x => x.status !== 'CONFIRMED');
	}

	function syncButtonState() {
		if (!$btnBulkDone) return;

		if (!canBulkComplete) {
			$btnBulkDone.disabled = true;
			return;
		}

		const checked = getCheckedItems();
		$btnBulkDone.disabled = (checked.length === 0);
	}

	function syncCheckAllState() {
		if (!$checkAll) return;

		const enabledItems = $items.filter(cb => cb && !cb.disabled);
		if (enabledItems.length === 0) {
			$checkAll.checked = false;
			$checkAll.indeterminate = false;
			return;
		}
		const allChecked = enabledItems.every(cb => cb.checked);
		const noneChecked = enabledItems.every(cb => !cb.checked);

		$checkAll.indeterminate = (!allChecked && !noneChecked);
		$checkAll.checked = allChecked;
	}

	function syncSortIcons() {
		const sortOrders = getCurrentSortOrders();
		const activeMap = new Map();

		sortOrders.forEach((order, index) => {
			activeMap.set(order.key, { dir: order.dir, priority: index + 1 });
		});

		$sortBtns.forEach(btn => {
			const key = String(btn.getAttribute('data-sort-key') || '').trim();
			const dir = String(btn.getAttribute('data-sort-dir') || '').trim().toUpperCase();
			const active = activeMap.get(key);

			btn.classList.toggle('is-active', !!active && active.dir === dir);
			btn.setAttribute('aria-pressed', active && active.dir === dir ? 'true' : 'false');

			if (active && active.dir === dir) {
				btn.title = `${active.priority}순위 ${dir === 'ASC' ? '오름차순' : '내림차순'} - 다시 누르면 이 조건만 해제`;
			} else {
				btn.title = `${dir === 'ASC' ? '오름차순' : '내림차순'} 정렬 추가`;
			}
		});

		$sortControls.forEach(control => {
			const key = String(control.getAttribute('data-sort-key') || '').trim();
			const priority = control.querySelector('.team-production-sort-priority');
			const active = activeMap.get(key);

			if (!priority) return;

			priority.textContent = active ? String(active.priority) : '';
			priority.classList.toggle('is-visible', !!active);
		});
	}

	function normalizeOrderId(value) {
		const id = Number(value);
		return Number.isInteger(id) && id > 0 ? id : null;
	}

	function cssEscape(value) {
		const text = String(value == null ? '' : value);

		if (window.CSS && typeof window.CSS.escape === 'function') {
			return window.CSS.escape(text);
		}

		return text.replace(/([ #;?%&,.+*~':"!^$[\]()=>|/@])/g, '\\$1');
	}

	async function readResponsePayload(response) {
		const contentType = String(response.headers.get('content-type') || '').toLowerCase();

		if (contentType.includes('application/json')) {
			try {
				return await response.json();
			} catch (error) {
				return null;
			}
		}

		try {
			const text = await response.text();
			return text ? { message: text } : null;
		} catch (error) {
			return null;
		}
	}

	function resolveResponseMessage(payload, fallback) {
		if (payload && typeof payload === 'object') {
			const message = payload.message || payload.error || payload.detail;
			if (message) return String(message);
		}

		return fallback;
	}

	function buildSingleCompleteUrl(orderId) {
		const prefix = String(config.completeUrlPrefix || '/team/v2/productionList/');
		const normalizedPrefix = prefix.endsWith('/') ? prefix : prefix + '/';
		return normalizedPrefix + encodeURIComponent(String(orderId)) + '/complete';
	}

	function normalizeCompleteResult(orderId, payload) {
		const source = payload && typeof payload === 'object' ? payload : {};

		return {
			orderId: normalizeOrderId(source.orderId) || orderId,
			status: String(source.status || 'PRODUCTION_DONE').trim().toUpperCase(),
			statusLabel: String(source.statusLabel || '생산 완료').trim(),
			message: String(source.message || '생산완료 처리되었습니다.').trim(),
			raw: source
		};
	}

	function applyCompletedStateToPage(result) {
		if (!result) return;

		const orderId = normalizeOrderId(result.orderId);
		if (!orderId) return;

		const idSelector = cssEscape(orderId);
		const status = String(result.status || 'PRODUCTION_DONE').trim().toUpperCase();
		const statusLabel = String(result.statusLabel || '생산 완료').trim();

		document.querySelectorAll('[data-overview-order-id="' + idSelector + '"]').forEach(row => {
			row.setAttribute('data-overview-status', status);
			row.setAttribute('data-production-status-label', statusLabel);
			row.classList.add('team-production-row-production-done');
		});

		document.querySelectorAll('.team-production-check-item[data-order-id="' + idSelector + '"]').forEach(checkbox => {
			checkbox.setAttribute('data-status', status);
			checkbox.checked = false;
		});

		document.querySelectorAll('[data-inline-complete-order-id="' + idSelector + '"]').forEach(button => {
			button.disabled = true;
			button.title = '이미 생산 완료 처리된 주문입니다.';
		});

		syncButtonState();
		syncCheckAllState();
	}

	function dispatchCompletedEvent(result) {
		document.dispatchEvent(new CustomEvent('team-production:order-completed', {
			detail: result
		}));
	}

	async function completeSingleOrder(orderId) {
		const id = normalizeOrderId(orderId);

		if (!id) {
			throw new Error('올바른 주문 ID가 아닙니다.');
		}

		if (!canBulkComplete) {
			throw new Error('생산완료 처리 권한이 없습니다.');
		}

		if (pendingSingleCompleteIds.has(id)) {
			throw new Error('해당 주문을 이미 처리 중입니다.');
		}

		pendingSingleCompleteIds.add(id);
		const feedback = window.TeamActionFeedback || null;
		const feedbackToken = feedback ? feedback.begin({
			title: id + '번 오더 생산완료 처리 중',
			message: '발주 상태와 생산 담당자, 알림 내역을 반영하고 있습니다.',
			detail: '처리가 끝날 때까지 현재 화면을 유지해 주세요.'
		}) : null;

		try {
			const response = await fetch(buildSingleCompleteUrl(id), {
				method: 'POST',
				credentials: 'same-origin',
				headers: buildJsonHeaders()
			});

			const payload = await readResponsePayload(response);

			if (!response.ok) {
				throw new Error(resolveResponseMessage(payload, '생산완료 처리에 실패했습니다.'));
			}

			const result = normalizeCompleteResult(id, payload);
			applyCompletedStateToPage(result);
			dispatchCompletedEvent(result);

			if (feedback) {
				await feedback.success({
					title: id + '번 오더 생산완료',
					message: result.message || '생산완료 처리되었습니다.',
					detail: '현재 화면에 변경된 상태를 반영했습니다.'
				}, feedbackToken);
			}

			return result;
		} catch (error) {
			if (feedback) {
				await feedback.error({
					title: '생산완료 처리 실패',
					message: error && error.message ? error.message : '생산완료 처리 중 오류가 발생했습니다.',
					detail: '주문 상태와 생산 카테고리 권한을 확인해 주세요.'
				}, feedbackToken);
			}
			throw error;
		} finally {
			pendingSingleCompleteIds.delete(id);
		}
	}

	window.TeamProductionCompletion = Object.assign(window.TeamProductionCompletion || {}, {
		completeOrder: completeSingleOrder,
		markCompleted: applyCompletedStateToPage,
		isPending: function (orderId) {
			const id = normalizeOrderId(orderId);
			return id ? pendingSingleCompleteIds.has(id) : false;
		}
	});

	// ===== 다중 정렬 / 초기화 =====
	const allowedSortKeys = new Set(['id', 'productName', 'productSeries', 'deliveryDate', 'checked']);

	function normalizeSortDirection(value) {
		const normalized = String(value || '').trim().toUpperCase();
		return normalized === 'ASC' || normalized === 'DESC' ? normalized : null;
	}

	function parseSortSpec(value) {
		const result = [];
		const indexByKey = new Map();

		String(value || '').split(',').forEach(token => {
			const parts = token.trim().split(':');
			const key = String(parts[0] || '').trim();
			const dir = normalizeSortDirection(parts[1]);

			if (!allowedSortKeys.has(key) || !dir) return;

			if (indexByKey.has(key)) {
				result[indexByKey.get(key)] = { key, dir };
				return;
			}

			indexByKey.set(key, result.length);
			result.push({ key, dir });
		});

		return result;
	}

	function serializeSortOrders(sortOrders) {
		return (sortOrders || [])
			.filter(order => order && allowedSortKeys.has(order.key) && normalizeSortDirection(order.dir))
			.map(order => `${order.key}:${normalizeSortDirection(order.dir)}`)
			.join(',');
	}

	function getCurrentSortOrders() {
		return parseSortSpec($sortSpec?.value || '');
	}

	function submitWithSortOrders(sortOrders) {
		if (!$form) return;
		if ($sortSpec) $sortSpec.value = serializeSortOrders(sortOrders);

		const pageInput = $form.querySelector('input[name="page"]');
		if (pageInput) pageInput.value = '0';

		$form.submit();
	}

	function toggleSortCondition(clickedKey, clickedDir) {
		const key = String(clickedKey || '').trim();
		const dir = normalizeSortDirection(clickedDir);

		if (!allowedSortKeys.has(key) || !dir) return;

		const current = getCurrentSortOrders();
		const index = current.findIndex(order => order.key === key);

		if (index < 0) {
			current.push({ key, dir });
		} else if (current[index].dir === dir) {
			// 같은 화살표를 다시 누르면 해당 정렬 조건만 제거합니다.
			current.splice(index, 1);
		} else {
			// 반대 화살표는 기존 우선순위를 유지한 채 방향만 변경합니다.
			current[index] = { key, dir };
		}

		submitWithSortOrders(current);
	}

	function setFormValue(selector, value) {
		const element = $form?.querySelector(selector);
		if (element) element.value = value;
	}

	function formatLocalDate(date) {
		const year = date.getFullYear();
		const month = String(date.getMonth() + 1).padStart(2, '0');
		const day = String(date.getDate()).padStart(2, '0');
		return `${year}-${month}-${day}`;
	}

	function parseLocalDate(value) {
		const matched = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(value || ''));
		if (!matched) return null;
		const parsed = new Date(Number(matched[1]), Number(matched[2]) - 1, Number(matched[3]), 12, 0, 0, 0);
		return Number.isNaN(parsed.getTime()) ? null : parsed;
	}

	function applySingleDate(value) {
		if (!$form || !$startDate || !$endDate) return;
		if (!value) return;
		if ($singleDate) $singleDate.value = value;
		$startDate.value = value;
		$endDate.value = value;
		$rangeFields?.classList.add('d-none');
		$rangeToggle?.setAttribute('aria-expanded', 'false');
		$rangeToggle?.classList.remove('is-active');
		$form.requestSubmit();
	}

	function submitForDayStep(rawStep) {
		if (!$form || !$startDate || !$endDate) return;
		const step = Number(rawStep);
		const target = parseLocalDate($singleDate?.value)
			|| parseLocalDate($startDate.value)
			|| new Date();
		target.setHours(12, 0, 0, 0);
		target.setDate(target.getDate() + (Number.isFinite(step) ? step : 0));
		applySingleDate(formatLocalDate(target));
	}

	function toggleRangeFields() {
		if (!$rangeFields || !$rangeToggle) return;

		const willOpen = $rangeFields.classList.contains('d-none');
		$rangeFields.classList.toggle('d-none', !willOpen);
		$rangeToggle.setAttribute('aria-expanded', willOpen ? 'true' : 'false');
		$rangeToggle.classList.toggle('is-active', willOpen);
		if (willOpen) {
			const fallbackDate = $singleDate?.value || formatLocalDate(new Date());
			if (!$startDate.value) $startDate.value = fallbackDate;
			if (!$endDate.value) $endDate.value = fallbackDate;
			window.requestAnimationFrame(function() {
				$startDate?.focus({ preventScroll: true });
			});
		}
	}

	function initProductionTableHorizontalScroll() {
		const topScroll = document.getElementById('team-production-table-scroll-top');
		const mainScroll = document.getElementById('team-production-table-scroll-main');
		const spacer = document.getElementById('team-production-table-scroll-spacer');
		const frame = document.getElementById('team-production-table-scroll-frame');
		const table = document.getElementById('team-production-table');
		const status = document.getElementById('team-production-horizontal-scroll-status');
		if (!topScroll || !mainScroll || !spacer || !frame || !table) return;

		let syncing = false;
		let suppressClicksUntil = 0;

		function syncScroll(source, target) {
			if (syncing) return;
			syncing = true;
			target.scrollLeft = source.scrollLeft;
			syncing = false;
			updateScrollState();
		}

		function updateScrollState() {
			const max = Math.max(0, mainScroll.scrollWidth - mainScroll.clientWidth);
			frame.classList.toggle('team-production-scroll-at-start', mainScroll.scrollLeft <= 2);
			frame.classList.toggle('team-production-scroll-at-end', mainScroll.scrollLeft >= max - 2);
			topScroll.setAttribute('aria-valuemin', '0');
			topScroll.setAttribute('aria-valuemax', String(Math.round(max)));
			topScroll.setAttribute('aria-valuenow', String(Math.round(mainScroll.scrollLeft)));
		}

		function updateDimensions() {
			spacer.style.width = Math.max(table.scrollWidth, mainScroll.clientWidth) + 'px';
			const scrollable = table.scrollWidth > mainScroll.clientWidth + 2;
			frame.classList.toggle('team-production-is-scrollable', scrollable);
			topScroll.classList.toggle('d-none', !scrollable);
			if (status) {
				status.textContent = scrollable
					? '숨겨진 열이 있습니다. 상·하단 스크롤바 또는 표 위 드래그로 좌우 이동하세요.'
					: '현재 화면 너비에 모든 열이 표시됩니다.';
			}
			updateScrollState();
		}

		function bindDragScroll(scroller) {
			let pointerId = null;
			let startX = 0;
			let startScrollLeft = 0;
			let dragged = false;

			scroller.addEventListener('pointerdown', function(event) {
				if (event.button !== 0 || event.pointerType === 'touch') return;
				if (event.target.closest('a, button, input, select, textarea, label')) return;
				pointerId = event.pointerId;
				startX = event.clientX;
				startScrollLeft = scroller.scrollLeft;
				dragged = false;
				scroller.setPointerCapture?.(pointerId);
			});

			scroller.addEventListener('pointermove', function(event) {
				if (pointerId !== event.pointerId) return;
				const delta = event.clientX - startX;
				if (!dragged && Math.abs(delta) < 5) return;
				dragged = true;
				event.preventDefault();
				document.body.classList.add('team-production-is-dragging');
				window.getSelection()?.removeAllRanges();
				scroller.scrollLeft = startScrollLeft - delta;
			});

			function finish(event) {
				if (pointerId == null || (event.pointerId != null && pointerId !== event.pointerId)) return;
				if (dragged) suppressClicksUntil = Date.now() + 350;
				const completedPointerId = pointerId;
				pointerId = null;
				dragged = false;
				document.body.classList.remove('team-production-is-dragging');
				try { scroller.releasePointerCapture?.(completedPointerId); } catch (_) { /* 이미 해제됨 */ }
			}

			scroller.addEventListener('pointerup', finish);
			scroller.addEventListener('pointercancel', finish);
			scroller.addEventListener('lostpointercapture', finish);
		}

		topScroll.addEventListener('scroll', function() { syncScroll(topScroll, mainScroll); }, { passive: true });
		mainScroll.addEventListener('scroll', function() { syncScroll(mainScroll, topScroll); }, { passive: true });
		mainScroll.addEventListener('click', function(event) {
			if (Date.now() >= suppressClicksUntil) return;
			event.preventDefault();
			event.stopImmediatePropagation();
		}, true);

		bindDragScroll(topScroll);
		bindDragScroll(mainScroll);
		if (window.ResizeObserver) {
			const observer = new ResizeObserver(updateDimensions);
			observer.observe(table);
			observer.observe(mainScroll);
		} else {
			window.addEventListener('resize', updateDimensions);
		}
		updateDimensions();
	}

	function parsePositiveIntegerInput(input) {
		if (!input) return null;

		const raw = String(input.value || '').trim();
		if (!raw) return null;

		const value = Number(raw);
		return Number.isInteger(value) && value > 0 ? value : null;
	}

	function validateOrderIdRange() {
		const fromRaw = String($orderIdFrom?.value || '').trim();
		const toRaw = String($orderIdTo?.value || '').trim();
		const from = parsePositiveIntegerInput($orderIdFrom);
		const to = parsePositiveIntegerInput($orderIdTo);

		if (fromRaw && from == null) {
			alert('오더 ID FROM은 1 이상의 정수로 입력해 주세요.');
			$orderIdFrom?.focus();
			return false;
		}

		if (toRaw && to == null) {
			alert('오더 ID TO는 1 이상의 정수로 입력해 주세요.');
			$orderIdTo?.focus();
			return false;
		}

		if (from != null && to != null && from > to) {
			alert('오더 ID TO는 FROM보다 크거나 같아야 합니다.\n단건 조회는 FROM과 TO에 같은 값을 입력해 주세요.');
			$orderIdTo?.focus();
			return false;
		}

		return true;
	}

	function resetSearchFilters() {
		if (!$form) return;

		// 정렬(sortSpec)과 표시 개수(size)는 유지하고 검색 조건만 최초 상태로 복원합니다.
		setFormValue('[name="orderIdFrom"]', '');
		setFormValue('[name="orderIdTo"]', '');
		setFormValue('[name="keywordType"]', 'PRODUCT_NAME');
		setFormValue('[name="keyword"]', '');
		setFormValue('[name="productCategoryId"]', '');
		setFormValue('[name="dateType"]', 'preferred');
		const today = formatLocalDate(new Date());
		setFormValue('[name="startDate"]', today);
		setFormValue('[name="endDate"]', today);
		setFormValue('[name="statusFilter"]', 'CONFIRMED');
		setFormValue('[name="standardType"]', 'ALL');

		const pageInput = $form.querySelector('input[name="page"]');
		if (pageInput) pageInput.value = '0';

		$form.submit();
	}

	function resetAllSortFilters() {
		if (!$form) return;
		if ($sortSpec) $sortSpec.value = '';

		const pageInput = $form.querySelector('input[name="page"]');
		if (pageInput) pageInput.value = '0';

		$form.submit();
	}

	$sortBtns.forEach(btn => {
		btn.addEventListener('click', function () {
			toggleSortCondition(
				btn.getAttribute('data-sort-key'),
				btn.getAttribute('data-sort-dir')
			);
		});
	});

	if ($form) {
		$form.addEventListener('submit', function (event) {
			if (!validateOrderIdRange()) {
				event.preventDefault();
				event.stopPropagation();
			}
		});
	}

	if ($searchResetBtn) {
		$searchResetBtn.addEventListener('click', resetSearchFilters);
	}

	if ($sortResetBtn) {
		$sortResetBtn.addEventListener('click', resetAllSortFilters);
	}

	$dateStepButtons.forEach(button => {
		button.addEventListener('click', function () {
			submitForDayStep(button.getAttribute('data-day-step'));
		});
	});

	$singleDate?.addEventListener('change', function() {
		applySingleDate($singleDate.value);
	});

	if ($rangeToggle) {
		const isRangeOpen = !$rangeFields?.classList.contains('d-none');
		$rangeToggle.setAttribute('aria-expanded', isRangeOpen ? 'true' : 'false');
		$rangeToggle.classList.toggle('is-active', isRangeOpen);
		$rangeToggle.addEventListener('click', toggleRangeFields);
	}

	// ===== 선택 기능과 생산완료 권한은 분리 =====
	// 재단팀은 생산완료 권한이 없어도 체크박스를 사용해 엑셀/바로출력 대상을 선택할 수 있습니다.
	// 전체선택(현재 페이지)
	if ($checkAll) {
		$checkAll.addEventListener('change', function () {
			const checked = $checkAll.checked;
			$items.forEach(cb => {
				if (cb && !cb.disabled) cb.checked = checked;
			});
			syncButtonState();
			syncCheckAllState();
		});
	}

	// 개별 체크
	$items.forEach(cb => {
		if (!cb) return;
		cb.addEventListener('change', function () {
			syncButtonState();
			syncCheckAllState();
		});
	});

	if (!canBulkComplete) {
		if ($btnBulkDone) $btnBulkDone.disabled = true;
	} else if ($btnBulkDone) {
		// 생산완료처리: 권한이 있는 생산분류에서만 이벤트를 연결합니다.
		$btnBulkDone.addEventListener('click', async function () {
			const checkedItems = getCheckedItems();
			if (checkedItems.length === 0) return;

			const invalid = getInvalidForComplete(checkedItems);
			if (invalid.length > 0) {
				const first = invalid[0];
				const extra = (invalid.length > 1) ? ` (총 ${invalid.length}건)` : '';
				alert(`${first.id}번 오더는 완료처리할 수 없습니다.${extra}\nCONFIRMED(승인 완료) 상태만 생산완료 처리 가능합니다.\n체크 해제 후 다시 시도해주세요.`);
				return;
			}

			const ids = checkedItems.map(x => x.id);

			if (!window.confirm(`선택된 ${ids.length}건을 생산완료 처리하시겠습니까?`)) return;

			const csrf = getCsrf();
			const headers = { 'Content-Type': 'application/json' };
			if (csrf.token && csrf.header) headers[csrf.header] = csrf.token;

			const feedback = window.TeamActionFeedback || null;
			const feedbackToken = feedback ? feedback.begin({
				title: ids.length + '건 생산완료 처리 중',
				message: '선택한 발주의 상태와 담당자, 알림 내역을 일괄 반영하고 있습니다.',
				detail: '완료 후 현재 조건으로 화면을 새로고침합니다.'
			}) : null;

			$btnBulkDone.disabled = true;

			try {
				const res = await fetch('/api/team/v2/production/orders/complete', {
					method: 'POST',
					headers,
					body: JSON.stringify({ orderIds: ids })
				});

				if (!res.ok) {
					const text = await res.text();
					throw new Error(text || '처리에 실패했습니다.');
				}

				if (feedback) {
					await feedback.success({
						title: '생산완료 처리가 끝났습니다.',
						message: ids.length + '건이 정상적으로 생산완료 처리되었습니다.',
						detail: '최신 상태를 다시 불러옵니다.'
					}, feedbackToken);
				} else {
					alert('생산완료 처리되었습니다.');
				}

				window.location.reload();
			} catch (e) {
				if (feedback) {
					await feedback.error({
						title: '생산완료 처리 실패',
						message: e && e.message ? e.message : '네트워크 오류가 발생했습니다.',
						detail: '실패한 주문은 변경되지 않았습니다.'
					}, feedbackToken);
				} else {
					alert(e?.message || '네트워크 오류가 발생했습니다.');
				}
			} finally {
				syncButtonState();
			}
		});
	}

	// 초기 상태
	initProductionTableHorizontalScroll();
	syncButtonState();
	syncCheckAllState();
	syncSortIcons();

})();
