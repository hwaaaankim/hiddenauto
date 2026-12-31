/* =========================================================
   생산팀 일괄보기
   /administration/assets/order-v2/team/production/productionOverview.js
   ========================================================= */
(function() {
	'use strict';

	const config = window.teamProductionOverviewConfig || {};
	const DIAG = '[생산조회 진단][넓게보기]';

	function diag(message, detail) {
		if (detail === undefined) {
			console.info(DIAG, message);
			return;
		}
		console.info(DIAG, message, detail);
	}

	function getTableDiagnostic() {
		const rows = Array.from(document.querySelectorAll('.team-production-overview-row'));
		return {
			rowCount: rows.length,
			operableCount: rows.filter(function(row) { return row.getAttribute('data-production-operation-allowed') === 'true'; }).length,
			adminAllowedCount: rows.filter(function(row) { return row.getAttribute('data-admin-request-allowed') === 'true'; }).length,
			firstOrderIds: rows.slice(0, 10).map(function(row) { return row.getAttribute('data-overview-order-id'); }),
			query: window.location.search
		};
	}

	const els = {};
	const state = {
		orders: [],
		currentIndex: 0,
		loaded: false,
		isLoading: false,
		imageModalOpen: false,
		imageIndex: 0,
		zoom: 1,
		completeBusyOrderId: ''
	};

	document.addEventListener('DOMContentLoaded', init);

	function init() {
		cacheElements();
		bindEvents();
		diag('초기화 완료', getTableDiagnostic());
	}

	function cacheElements() {
		els.openBtn = document.getElementById('team-production-overview-open-btn');
		els.modal = document.getElementById('team-production-overview-modal');
		els.host = document.getElementById('team-production-overview-slide-host');
		els.counter = document.getElementById('team-production-overview-counter');
		els.prevBtn = document.getElementById('team-production-overview-prev-btn');
		els.nextBtn = document.getElementById('team-production-overview-next-btn');
		els.completeBtn = document.getElementById('team-production-overview-complete-btn');
		els.headerActions = document.querySelector('#team-production-overview-modal .team-production-overview-header-actions');
		els.adminRequestBtn = ensureOverviewAdminRequestButton();

		els.imageModal = document.getElementById('team-production-overview-image-modal');
		els.imageViewer = document.getElementById('team-production-overview-image-viewer');
		els.imageCounter = document.getElementById('team-production-overview-image-counter');
		els.imagePrevBtn = document.getElementById('team-production-overview-image-prev-btn');
		els.imageNextBtn = document.getElementById('team-production-overview-image-next-btn');
		els.imageCloseBtn = document.getElementById('team-production-overview-image-close-btn');
		els.imageOriginalBtn = document.getElementById('team-production-overview-image-original-btn');
		els.imageZoomInBtn = document.getElementById('team-production-overview-image-zoom-in-btn');
		els.imageZoomOutBtn = document.getElementById('team-production-overview-image-zoom-out-btn');
	}

	function ensureOverviewAdminRequestButton() {
		const headerActions = els.headerActions ||
			document.querySelector('#team-production-overview-modal .team-production-overview-header-actions');

		if (!headerActions) {
			console.error('[생산 넓게보기] 관리자요청 버튼을 넣을 헤더 영역을 찾지 못했습니다.');
			return null;
		}

		els.headerActions = headerActions;

		let button = document.getElementById('team-production-overview-admin-request-btn');
		const wasCreated = !button;

		if (!button) {
			button = document.createElement('button');
			button.type = 'button';
			button.id = 'team-production-overview-admin-request-btn';
			button.innerHTML = '<i class="ri-alarm-warning-line me-1"></i>관리자요청';
		}

		button.type = 'button';
		button.hidden = false;
		button.removeAttribute('hidden');
		button.removeAttribute('aria-hidden');
		button.classList.add('btn', 'btn-danger', 'btn-sm', 'order-admin-request-btn');
		button.setAttribute('data-order-admin-request', '');
		button.setAttribute(
			'data-admin-request-message',
			'생산 진행, 생산완료 또는 재생산 여부에 대한 관리자 확인이 필요합니다.'
		);
		button.title = '발주 상태와 무관하게 이 발주의 관리 담당자에게 긴급 확인을 요청합니다.';

		/*
		 * 기존 반응형 CSS나 부모 모달 스타일이 버튼을 숨겨도 반드시 노출합니다.
		 * 생산완료 버튼 바로 다음 형제로 이동시켜 사용자가 요청한 위치를 보장합니다.
		 */
		button.style.setProperty('display', 'inline-flex', 'important');
		button.style.setProperty('visibility', 'visible', 'important');
		button.style.setProperty('opacity', '1', 'important');
		button.style.setProperty('align-items', 'center', 'important');
		button.style.setProperty('justify-content', 'center', 'important');
		button.style.setProperty('flex', '0 0 auto', 'important');
		headerActions.style.setProperty('overflow', 'visible', 'important');

		const completeButton = document.getElementById('team-production-overview-complete-btn');
		const closeButton = headerActions.querySelector('.btn-close');

		if (completeButton && completeButton.parentElement === headerActions) {
			if (completeButton.nextElementSibling !== button) {
				completeButton.insertAdjacentElement('afterend', button);
			}
		} else if (button.parentElement !== headerActions) {
			headerActions.insertBefore(button, closeButton || null);
		}

		if (button.getAttribute('data-production-overview-admin-bound') !== 'true') {
			button.setAttribute('data-production-overview-admin-bound', 'true');
			button.addEventListener('click', requestCurrentOrderAdmin);
		}

		if (wasCreated) {
			console.info('[생산 넓게보기] 누락된 관리자요청 버튼을 생산완료 버튼 옆에 자동 생성했습니다.');
		}

		return button;
	}

	function bindEvents() {
		if (els.openBtn) {
			els.openBtn.addEventListener('click', openOverviewModal);
		}

		if (els.prevBtn) {
			els.prevBtn.addEventListener('click', function() {
				moveOrder(-1);
			});
		}

		if (els.nextBtn) {
			els.nextBtn.addEventListener('click', function() {
				moveOrder(1);
			});
		}

		if (els.completeBtn) {
			els.completeBtn.addEventListener('click', completeCurrentOrder);
		}


		if (els.host) {
			els.host.addEventListener('click', handleHostClick);
		}

		if (els.imagePrevBtn) {
			els.imagePrevBtn.addEventListener('click', function() {
				moveImageModal(-1);
			});
		}

		if (els.imageNextBtn) {
			els.imageNextBtn.addEventListener('click', function() {
				moveImageModal(1);
			});
		}

		if (els.imageCloseBtn) {
			els.imageCloseBtn.addEventListener('click', closeImageModal);
		}

		if (els.imageOriginalBtn) {
			els.imageOriginalBtn.addEventListener('click', function() {
				state.zoom = 1;
				applyImageZoom();
			});
		}

		if (els.imageZoomInBtn) {
			els.imageZoomInBtn.addEventListener('click', function() {
				state.zoom = Math.min(3, state.zoom + 0.2);
				applyImageZoom();
			});
		}

		if (els.imageZoomOutBtn) {
			els.imageZoomOutBtn.addEventListener('click', function() {
				state.zoom = Math.max(0.4, state.zoom - 0.2);
				applyImageZoom();
			});
		}

		if (els.imageModal) {
			els.imageModal.addEventListener('click', function(event) {
				if (event.target === els.imageModal) {
					closeImageModal();
				}
			});
		}

		document.addEventListener('keydown', handleKeydown);
		document.addEventListener('team-production:order-completed', handleProductionCompleted);

		if (els.modal) {
			const restoreAdminRequestButton = function() {
				els.adminRequestBtn = ensureOverviewAdminRequestButton();
				updateNavigationState();
			};

			els.modal.addEventListener('show.bs.modal', restoreAdminRequestButton);
			els.modal.addEventListener('shown.bs.modal', restoreAdminRequestButton);
			els.modal.addEventListener('hidden.bs.modal', function() {
				closeImageModal();
			});
		}
	}

	function openOverviewModal() {
		diag('버튼 클릭', Object.assign({ loaded: state.loaded, isLoading: state.isLoading }, getTableDiagnostic()));

		if (!els.modal || !els.host) {
			console.error(DIAG, '모달 또는 host 요소가 없습니다.', { modal: !!els.modal, host: !!els.host });
			return;
		}

		showBootstrapModal(els.modal);
		diag('Bootstrap 모달 show 호출 완료');

		if (!state.loaded && !state.isLoading) {
			loadOverviewOrders();
			return;
		}

		renderCurrentOrder();
	}

	async function loadOverviewOrders() {
		state.isLoading = true;
		setHostLoading();
		const requestUrl = buildOverviewUrl();
		const startedAt = performance.now();
		diag('overview-data 요청 시작', { url: requestUrl, table: getTableDiagnostic() });

		try {
			const response = await fetch(requestUrl, {
				method: 'GET',
				credentials: 'same-origin',
				headers: {
					'Accept': 'application/json'
				}
			});

			diag('overview-data 응답 수신', { status: response.status, ok: response.ok, elapsedMs: Math.round(performance.now() - startedAt) });

			if (!response.ok) {
				throw new Error('일괄보기 데이터를 불러오지 못했습니다. status=' + response.status);
			}

			const data = await response.json();
			const normalizedOrders = normalizeOrders(data);
			diag('응답 JSON 정규화 완료', {
				rawCount: Array.isArray(data) ? data.length : null,
				normalizedCount: normalizedOrders.length,
				canCompleteCount: normalizedOrders.filter(function(order) { return order.canComplete === true; }).length,
				canRequestAdminCount: normalizedOrders.filter(function(order) { return order.canRequestAdmin === true; }).length,
				elapsedMs: Math.round(performance.now() - startedAt)
			});

			state.orders = sortUncheckedFirst(normalizedOrders.length > 0 ? normalizedOrders : buildOrdersFromCurrentTable());
			state.currentIndex = 0;
			state.loaded = true;

			renderCurrentOrder();
		} catch (error) {
			console.error(DIAG, '데이터 로드 실패', error);

			state.orders = sortUncheckedFirst(buildOrdersFromCurrentTable());
			state.currentIndex = 0;
			state.loaded = true;

			if (state.orders.length > 0) {
				renderCurrentOrder();
				return;
			}

			setHostEmpty('일괄보기 데이터를 불러오지 못했습니다.');
		} finally {
			state.isLoading = false;
			diag('데이터 로드 종료', { loaded: state.loaded, orderCount: state.orders.length, elapsedMs: Math.round(performance.now() - startedAt) });
		}
	}

	function buildOverviewUrl() {
		const fallbackUrl = '/team/v2/productionList/overview-data';
		const baseUrl = config.overviewUrl || fallbackUrl;
		const url = new URL(baseUrl, window.location.origin);
		const currentParams = new URLSearchParams(window.location.search || '');

		currentParams.forEach(function(value, key) {
			if (!url.searchParams.has(key)) {
				url.searchParams.set(key, value);
			}
		});

		const currentOrderIds = getCurrentTableOrderIds();

		if (currentOrderIds.length > 0 && !url.searchParams.has('orderIds')) {
			url.searchParams.set('orderIds', currentOrderIds.join(','));
		}

		return url.toString();
	}

	function getCurrentTableOrderIds() {
		return Array.from(document.querySelectorAll('.team-production-overview-row[data-overview-order-id]'))
			.map(function(row) {
				return String(row.getAttribute('data-overview-order-id') || '').trim();
			})
			.filter(Boolean);
	}

	function normalizeOrders(data) {
		const rawOrders = extractOrderArray(data);

		return rawOrders.map(function(raw, index) {
			const order = normalizeOrder(raw);
			if (order) {
				order.originalIndex = index;
			}
			return order;
		}).filter(function(order) {
			return order && order.id !== '';
		});
	}

	function extractOrderArray(data) {
		if (Array.isArray(data)) {
			return data;
		}

		if (!data || typeof data !== 'object') {
			return [];
		}

		const candidates = [
			data.orders,
			data.items,
			data.rows,
			data.content,
			data.orderList,
			data.data,
			data.result
		];

		for (const candidate of candidates) {
			if (Array.isArray(candidate)) {
				return candidate;
			}

			if (candidate && typeof candidate === 'object') {
				const nested = extractOrderArray(candidate);

				if (nested.length > 0) {
					return nested;
				}
			}
		}

		return [];
	}

	function normalizeOrder(raw) {
		const orderItem = firstObject(raw.orderItem, raw.item, raw.order_item);
		const statusRaw = firstValue(raw.status, raw.orderStatus, raw.statusName);
		const standardRaw = firstValue(raw.standard, raw.isStandard, raw.standardYn, raw.standardLabel);

		const order = {
			id: toText(firstValue(raw.id, raw.orderId, raw.order_id)),
			status: toText(statusRaw),
			statusLabel: normalizeStatusLabel(statusRaw, raw.statusLabel, raw.status_label),
			companyName: toText(firstValue(
				raw.companyName,
				raw.clientCompanyName,
				raw.customerCompanyName,
				raw.requestedCompanyName,
				raw.company && raw.company.companyName,
				raw.requestedBy && raw.requestedBy.company && raw.requestedBy.company.companyName
			)),
			managedByName: toText(firstValue(
				raw.managedByName,
				raw.managerName,
				raw.taskManagedByName,
				findFieldValue(raw.fields, ['담당직원', '발주담당직원', 'managedBy'])
			)) || '미배정',
			address: normalizeAddress(raw) || findFieldValue(raw.fields, ['주소', 'address', '배송지']),
			productName: toText(firstValue(raw.productName, orderItem && orderItem.productName)),
			productCategoryName: toText(firstValue(
				raw.productCategoryName,
				raw.categoryName,
				raw.productCategory && raw.productCategory.name,
				raw.category && raw.category.name
			)),
			productSeries: toText(firstValue(raw.productSeries, raw.productSeriesName, raw.seriesName)),
			quantity: toText(firstValue(raw.quantity, orderItem && orderItem.quantity)),
			standardLabel: normalizeStandardLabel(standardRaw),
			dateText: normalizeDateText(raw),
			options: normalizeOptionFields(raw, orderItem),
			checkState: normalizeCheckState(raw),
			checkStateLabel: normalizeCheckStateLabel(raw),
			checked: isLatestCheckedRaw(raw),
			checkedByUsername: toText(raw.checkedByUsername),
			checkedAtText: toText(raw.checkedAtText),
			revisionMarkedByUsername: toText(raw.revisionMarkedByUsername),
			revisionMarkedAtText: toText(raw.revisionMarkedAtText),
			revisionReason: toText(raw.revisionReason),
			revisionCount: Number(raw.revisionCount || 0),
			images: normalizeImages(raw),
			imagesLoaded: false,
			imagesLoading: false,
			imageLoadError: false,
			canComplete: raw.canComplete === true,
			canRequestAdmin: raw.canRequestAdmin === true
		};

		if (!order.productSeries) {
			order.productSeries = findOptionValue(order.options, ['제품시리즈', '시리즈', 'productSeries', 'series']);
		}

		return order;
	}
	function normalizeCheckState(raw) {
		if (window.TeamProductionOrderCheck && typeof window.TeamProductionOrderCheck.normalizeState === 'function') {
			return window.TeamProductionOrderCheck.normalizeState(raw);
		}

		const state = toText(firstValue(raw && raw.checkState, raw && raw.check_state)).toUpperCase();

		if (state === 'REVISED_AFTER_CHECK' || state === 'REVISED' || state === '재수정') {
			return 'REVISED_AFTER_CHECK';
		}

		if (state === 'CHECKED' || state === '확인') {
			return 'CHECKED';
		}

		if (raw && (raw.checked === true || raw.checked === 'true' || raw.checked === '1')) {
			return 'CHECKED';
		}

		return 'UNCHECKED';
	}

	function normalizeCheckStateLabel(raw) {
		const explicit = toText(firstValue(raw && raw.checkStateLabel, raw && raw.check_state_label));

		if (explicit) {
			return explicit;
		}

		const state = normalizeCheckState(raw);
		const labels = {
			REVISED_AFTER_CHECK: '재수정',
			UNCHECKED: '미확인',
			CHECKED: '확인'
		};

		return labels[state] || '미확인';
	}

	function isLatestCheckedRaw(raw) {
		return normalizeCheckState(raw) === 'CHECKED';
	}

	function isLatestCheckedOrder(order) {
		return normalizeCheckState(order) === 'CHECKED';
	}

	function markOrderObjectChecked(order) {
		if (window.TeamProductionOrderCheck && typeof window.TeamProductionOrderCheck.markObjectChecked === 'function') {
			return window.TeamProductionOrderCheck.markObjectChecked(order);
		}

		if (order) {
			order.checked = true;
			order.checkState = 'CHECKED';
			order.checkStateLabel = '확인';
		}

		return order;
	}

	function getCheckStateClass(order) {
		const state = normalizeCheckState(order);

		if (state === 'REVISED_AFTER_CHECK') {
			return 'is-revised';
		}

		return state === 'CHECKED' ? 'is-checked' : 'is-unchecked';
	}

	function buildCheckStateText(order) {
		const state = normalizeCheckState(order);
		const label = normalizeCheckStateLabel(order);

		if (state === 'CHECKED' && order && order.checkedByUsername) {
			return label + ' / ' + order.checkedByUsername;
		}

		if (state === 'REVISED_AFTER_CHECK' && order && order.revisionMarkedByUsername) {
			return label + ' / ' + order.revisionMarkedByUsername;
		}

		return label;
	}

	function findFieldValue(fields, labels) {
		if (!Array.isArray(fields)) {
			return '';
		}

		for (const field of fields) {
			if (!field || typeof field !== 'object') {
				continue;
			}

			const fieldLabel = normalizeLabel(firstValue(
				field.label,
				field.name,
				field.key,
				field.optionName,
				field.fieldLabel,
				field.fieldName
			));

			const matched = labels.some(function(label) {
				const targetLabel = normalizeLabel(label);
				return fieldLabel === targetLabel || fieldLabel.includes(targetLabel);
			});

			if (matched) {
				return toText(firstValue(
					field.value,
					field.optionValue,
					field.text,
					field.content,
					field.fieldValue,
					field.displayValue
				));
			}
		}

		return '';
	}
	function firstObject() {
		for (const value of arguments) {
			if (value && typeof value === 'object' && !Array.isArray(value)) {
				return value;
			}
		}

		return null;
	}

	function firstValue() {
		for (const value of arguments) {
			if (value !== undefined && value !== null && value !== '') {
				return value;
			}
		}

		return '';
	}

	function normalizeStatusLabel(statusRaw) {
		const explicit = Array.from(arguments).slice(1).find(function(value) {
			return value !== undefined && value !== null && value !== '';
		});

		if (explicit) {
			return toText(explicit);
		}

		if (statusRaw && typeof statusRaw === 'object') {
			return toText(firstValue(statusRaw.label, statusRaw.displayName, statusRaw.name));
		}

		const status = toText(statusRaw);
		const statusMap = {
			REQUESTED: '고객 발주',
			CONFIRMED: '승인 완료',
			PRODUCTION_DONE: '생산 완료',
			DISPATCH_DONE: '출고 완료',
			DELIVERY_DONE: '배송 완료',
			CANCELED: '취소'
		};

		return statusMap[status] || status || '-';
	}

	function normalizeStandardLabel(value) {
		if (value === true || value === 'true' || value === 'Y' || value === 'YES' || value === 'STANDARD' || value === '규격') {
			return '규격';
		}

		if (value === false || value === 'false' || value === 'N' || value === 'NO' || value === 'NON_STANDARD' || value === '비규격') {
			return '비규격';
		}

		return toText(value) || '-';
	}

	function normalizeAddress(raw) {
		const direct = firstValue(raw.address, raw.fullAddress, raw.deliveryAddress, raw.originAddress, raw.origin_address);

		if (direct) {
			return toText(direct);
		}

		const parts = [
			raw.zipCode || raw.zip_code,
			raw.doName || raw.do_name,
			raw.siName || raw.si_name,
			raw.guName || raw.gu_name,
			raw.roadAddress || raw.road_address,
			raw.detailAddress || raw.detail_address
		]
			.map(toText)
			.filter(Boolean);

		return parts.join(' ');
	}

	function normalizeDateText(raw) {
		const date = firstValue(
			raw.dateText,
			raw.displayDate,
			raw.preferredDeliveryDateText,
			raw.createdDateText,
			raw.preferredDeliveryDate,
			raw.deliveryDate,
			raw.createdAt,
			raw.orderDate
		);

		return formatDateText(date);
	}

	function formatDateText(value) {
		const text = toText(value);

		if (!text) {
			return '-';
		}

		if (/^\d{4}-\d{2}-\d{2}/.test(text)) {
			return text.substring(0, 10);
		}

		return text;
	}

	function normalizeOptionFields(raw, orderItem) {
		const fields = [];

		appendFields(fields, raw.fields);
		appendFields(fields, raw.optionFields);
		appendFields(fields, raw.options);
		appendFields(fields, raw.briefFields);
		appendFields(fields, raw.orderBriefFields);
		appendFields(fields, raw.optionList);
		appendFields(fields, raw.productOptions);

		appendMap(fields, raw.optionMap);
		appendMap(fields, raw.parsedOptionMap);
		appendMap(fields, raw.optionsMap);
		appendMap(fields, raw.productOptionMap);

		appendJsonMap(fields, raw.optionJson);
		appendTextBlock(fields, raw.formattedOptionText);
		appendTextBlock(fields, raw.optionText);
		appendTextBlock(fields, raw.productOptionText);

		if (orderItem) {
			appendFields(fields, raw.fields);
			appendFields(fields, raw.optionFields);
			appendFields(fields, raw.options);
			appendFields(fields, raw.briefFields);
			appendFields(fields, raw.orderBriefFields);
			appendFields(fields, raw.optionList);
			appendFields(fields, raw.productOptions);

			appendMap(fields, orderItem.optionMap);
			appendMap(fields, orderItem.parsedOptionMap);
			appendMap(fields, orderItem.optionsMap);
			appendMap(fields, orderItem.productOptionMap);

			appendJsonMap(fields, orderItem.optionJson);
			appendTextBlock(fields, orderItem.formattedOptionText);
			appendTextBlock(fields, orderItem.optionText);
			appendTextBlock(fields, orderItem.productOptionText);
		}

		return dedupeFields(fields)
			.filter(function(field) {
				return field.label && field.value && !isExcludedOptionLabel(field.label);
			})
			.map(function(field) {
				return {
					label: field.label,
					value: field.value,
					important: Boolean(field.important) || isImportantOptionLabel(field.label)
				};
			});
	}

	function appendFields(target, source) {
		if (!Array.isArray(source)) {
			return;
		}

		source.forEach(function(item) {
			if (!item) {
				return;
			}

			if (typeof item === 'string') {
				appendTextBlock(target, item);
				return;
			}

			if (typeof item === 'object') {
				const label = toText(firstValue(
					item.label,
					item.name,
					item.key,
					item.optionName,
					item.title,
					item.fieldLabel,
					item.fieldName,
					item.optionLabel,
					item.optionKey,
					item.displayName
				));

				const value = toText(firstValue(
					item.value,
					item.optionValue,
					item.text,
					item.content,
					item.fieldValue,
					item.displayValue,
					item.optionText
				));

				if (label || value) {
					target.push({
						label: label || '제품옵션',
						value: value || '-',
						important: Boolean(item.important)
					});
				}
			}
		});
	}

	function appendMap(target, source) {
		if (!source || typeof source !== 'object' || Array.isArray(source)) {
			return;
		}

		Object.keys(source).forEach(function(key) {
			const value = source[key];

			if (value === undefined || value === null || value === '') {
				return;
			}

			target.push({
				label: toText(key),
				value: toText(value),
				important: isImportantOptionLabel(key)
			});
		});
	}
	function appendTextBlock(target, text) {
		parseOptionTextBlock(text).forEach(function(field) {
			target.push(field);
		});
	}
	function appendJsonMap(target, jsonText) {
		if (!jsonText || typeof jsonText !== 'string') {
			return;
		}

		try {
			const parsed = JSON.parse(jsonText);
			appendMap(target, parsed);
		} catch (error) {
			parseOptionTextBlock(jsonText).forEach(function(field) {
				target.push(field);
			});
		}
	}

	function splitOptionText(text) {
		const value = toText(text);

		if (!value || value === '-') {
			return null;
		}

		const separators = [':', '：', '=', ' - '];

		for (const separator of separators) {
			const index = value.indexOf(separator);

			if (index > 0) {
				const label = value.substring(0, index).trim();
				const optionValue = value.substring(index + separator.length).trim();

				if (label && optionValue) {
					return {
						label: label,
						value: optionValue
					};
				}
			}
		}

		const known = extractKnownOptionsFromPlainText(value);

		if (known.length === 1) {
			return known[0];
		}

		return {
			label: '제품옵션',
			value: value
		};
	}

	function parseOptionTextBlock(text) {
		const normalizedText = toText(text);

		if (!normalizedText || normalizedText === '-') {
			return [];
		}

		const jsonLike = tryParseOptionJsonText(normalizedText);

		if (jsonLike.length > 0) {
			return jsonLike;
		}

		const chunks = normalizedText
			.replace(/\r\n/g, '\n')
			.replace(/\s+\/\s+/g, '\n')
			.replace(/\s+·\s+/g, '\n')
			.replace(/\s+\|\s+/g, '\n')
			.replace(/\s*;\s*/g, '\n')
			.split(/[\n,]/)
			.map(function(value) {
				return value.trim();
			})
			.filter(Boolean);

		const result = [];

		chunks.forEach(function(chunk) {
			const parsed = splitOptionText(chunk);

			if (parsed) {
				result.push(parsed);
			}
		});

		if (result.length > 0) {
			return result;
		}

		return extractKnownOptionsFromPlainText(normalizedText);
	}

	function dedupeFields(fields) {
		const seen = new Set();
		const result = [];

		fields.forEach(function(field) {
			const label = toText(field.label);
			const value = toText(field.value);
			const key = label + '::' + value;

			if (!label || !value || seen.has(key)) {
				return;
			}

			seen.add(key);

			result.push({
				label: label,
				value: value,
				important: Boolean(field.important)
			});
		});

		return result;
	}

	function isExcludedOptionLabel(label) {
		const normalized = normalizeLabel(label);
		const excluded = [
			'id',
			'orderid',
			'제품명',
			'productname',
			'수량',
			'quantity',
			'주소',
			'address',
			'배송지',
			'발주메모',
			'memo',
			'담당직원',
			'발주담당직원',
			'managedby',
			'제품분류',
			'카테고리',
			'category',
			'제품시리즈id',
			'seriesid',
			'규격여부',
			'규격',
			'standard'
		];

		return excluded.includes(normalized);
	}

	function isImportantOptionLabel(label) {
		const normalized = normalizeLabel(label);

		return normalized.includes('사이즈')
			|| normalized.includes('색상')
			|| normalized.includes('티슈')
			|| normalized.includes('드라이')
			|| normalized.includes('콘센트')
			|| normalized.includes('led')
			|| normalized.includes('옵션');
	}

	function normalizeLabel(label) {
		return toText(label).replace(/\s+/g, '').toLowerCase();
	}

	function findOptionValue(options, labels) {
		for (const option of options || []) {
			const normalized = normalizeLabel(option.label);
			const matched = labels.some(function(label) {
				return normalized === normalizeLabel(label) || normalized.includes(normalizeLabel(label));
			});

			if (matched) {
				return option.value;
			}
		}

		return '';
	}

	function normalizeImages(raw) {
		const result = [];

		const candidates = [
			raw.images,
			raw.orderImages,
			raw.orderImageList,
			raw.managementImages,
			raw.managementImageList,
			raw.adminImages,
			raw.adminImageList,
			raw.imageList,
			raw.imageUrls,
			raw.imageUrlList,
			raw.managementImageUrls,
			raw.managementImageUrlList,
			raw.urls,
			raw.files,
			raw.fileList,
			raw.attachments,
			raw.attachmentList
		];

		candidates.forEach(function(candidate) {
			appendImageCandidate(result, candidate);
		});

		if (raw.orderItem) {
			appendImageCandidate(result, raw.orderItem.images);
			appendImageCandidate(result, raw.orderItem.orderImages);
			appendImageCandidate(result, raw.orderItem.imageList);
			appendImageCandidate(result, raw.orderItem.imageUrls);
		}

		return dedupeImages(result);
	}

	function appendImageCandidate(target, candidate) {
		if (!candidate) {
			return;
		}

		if (typeof candidate === 'string') {
			const normalized = normalizeImage(candidate);

			if (normalized) {
				target.push(normalized);
			}

			return;
		}

		if (Array.isArray(candidate)) {
			candidate.forEach(function(image) {
				const normalized = normalizeImage(image);

				if (normalized) {
					target.push(normalized);
				}
			});

			return;
		}

		if (typeof candidate === 'object') {
			const normalized = normalizeImage(candidate);

			if (normalized) {
				target.push(normalized);
			}
		}
	}
	function normalizeImage(image) {
		if (!image) {
			return null;
		}

		if (typeof image === 'string') {
			const url = normalizeImageUrl(image);

			if (!url) {
				return null;
			}

			return {
				url: url,
				name: '이미지'
			};
		}

		if (typeof image === 'object') {
			const url = normalizeImageUrl(firstValue(
				image.url,
				image.imageUrl,
				image.imageURL,
				image.fileUrl,
				image.fileURL,
				image.src,
				image.path,
				image.imagePath,
				image.image_path,
				image.filePath,
				image.file_path,
				image.storedPath,
				image.stored_path,
				image.uploadUrl,
				image.upload_url,
				image.downloadUrl,
				image.download_url
			));

			if (!url) {
				return null;
			}

			return {
				url: url,
				name: toText(firstValue(
					image.filename,
					image.fileName,
					image.originalFilename,
					image.originalFileName,
					image.name,
					image.type
				)) || '이미지'
			};
		}

		return null;
	}


	function normalizeImageUrl(value) {
		const url = toText(value).replace(/\\/g, '/');

		if (!url) {
			return '';
		}

		if (url.startsWith('http://') || url.startsWith('https://') || url.startsWith('data:')) {
			return url;
		}

		if (url.startsWith('/')) {
			return url;
		}

		return '/' + url;
	}
	function dedupeImages(images) {
		const seen = new Set();

		return images.filter(function(image) {
			if (!image.url || seen.has(image.url)) {
				return false;
			}

			seen.add(image.url);
			return true;
		});
	}

	function buildOrdersFromCurrentTable() {
		return Array.from(document.querySelectorAll('.team-production-overview-row')).map(function(row) {
			const cells = row.querySelectorAll('td');
			const optionText = getText(row.querySelector('.team-production-list-option-line'));
			const optionFields = parseOptionTextBlock(optionText);
			const status = toText(row.getAttribute('data-overview-status'));

			return {
				id: toText(row.getAttribute('data-overview-order-id')) || getText(cells[0]),
				status: status,
				statusLabel: normalizeStatusLabel(status),
				companyName: toText(row.getAttribute('data-company-name')) || '-',
				managedByName: toText(row.getAttribute('data-managed-by-name')) || '미배정',
				address: '',
				productName: toText(row.getAttribute('data-product-name')) || '-',
				productCategoryName: toText(row.getAttribute('data-product-category-name')) || '-',
				productSeries: getText(row.querySelector('.team-production-product-series-text')),
				checkState: normalizeCheckState({
					checkState: row.getAttribute('data-check-state'),
					checked: row.getAttribute('data-checked')
				}),
				checkStateLabel: toText(row.getAttribute('data-check-state-label')) || normalizeCheckStateLabel({
					checkState: row.getAttribute('data-check-state'),
					checked: row.getAttribute('data-checked')
				}),
				checked: String(row.getAttribute('data-checked') || '').toLowerCase() === 'true',
				checkedByUsername: toText(row.getAttribute('data-checked-by')),
				revisionMarkedByUsername: toText(row.getAttribute('data-revision-marked-by')),
				revisionMarkedAtText: toText(row.getAttribute('data-revision-marked-at')),
				revisionReason: toText(row.getAttribute('data-revision-reason')),
				quantity: getText(cells[5]),
				standardLabel: toText(row.getAttribute('data-standard-label')) || '-',
				dateText: toText(row.getAttribute('data-date-text')) || '-',
				adminMemo: toText(row.getAttribute('data-admin-memo')) || '-',
				options: optionFields.length > 0 ? optionFields : [],
				images: [],
				imagesLoaded: false,
				imagesLoading: false,
				imageLoadError: false,
				canComplete: String(row.getAttribute('data-production-can-complete') || '').toLowerCase() === 'true',
				canRequestAdmin: String(row.getAttribute('data-admin-request-allowed') || '').toLowerCase() === 'true'
			};
		}).filter(function(order) {
			return order.id;
		});
	}

	function renderCurrentOrder() {
		if (!els.host) {
			return;
		}

		if (state.orders.length === 0) {
			setHostEmpty('조회된 생산 주문이 없습니다.');
			updateNavigationState();
			return;
		}

		state.currentIndex = clamp(state.currentIndex, 0, state.orders.length - 1);

		const order = state.orders[state.currentIndex];
		diag('현재 오더 렌더 시작', { index: state.currentIndex, orderId: order && order.id, canComplete: order && order.canComplete, canRequestAdmin: order && order.canRequestAdmin });
		markCurrentOrderViewed(order);
		const imageIndex = getOrderImageIndex(order);
		const image = order.images[imageIndex];

		els.host.innerHTML = buildOrderCardHtml(order, image, imageIndex);

		ensureCurrentOrderImagesLoaded(order);
		updateNavigationState();
		updateOptionOverflow();
	}

	function buildOrderCardHtml(order, image, imageIndex) {
		return [
			'<article class="team-production-overview-order-card ' + getCheckStateClass(order) + '" data-order-id="' + escapeAttr(order.id) + '" data-checked="' + (isLatestCheckedOrder(order) ? 'true' : 'false') + '" data-check-state="' + escapeAttr(normalizeCheckState(order)) + '" data-check-state-label="' + escapeAttr(normalizeCheckStateLabel(order)) + '">',
			buildTopInfoHtml(order),
			'<div class="team-production-overview-main-row">',
			buildOptionsPanelHtml(order),
			buildImagePanelHtml(order, image, imageIndex),
			'</div>',
			'</article>'
		].join('');
	}

	function markCurrentOrderViewed(order) {
		if (!order || !order.id) {
			return;
		}

		markOrderObjectChecked(order);

		if (window.TeamProductionOrderCheck && typeof window.TeamProductionOrderCheck.mark === 'function') {
			window.TeamProductionOrderCheck.mark(order.id);
		}
	}

	function sortUncheckedFirst(orders) {
		if (window.TeamProductionOrderCheck && typeof window.TeamProductionOrderCheck.sortUncheckedFirst === 'function') {
			return window.TeamProductionOrderCheck.sortUncheckedFirst(orders);
		}

		return orders;
	}

	function buildTopInfoHtml(order) {
		return [
			'<section class="team-production-overview-top-info">',
			'<div class="team-production-overview-top-item team-production-overview-top-item-wide">',
			'<div class="team-production-overview-top-label">업체정보</div>',
			'<div class="team-production-overview-top-value team-production-overview-top-value-main" title="' + escapeAttr(order.companyName || '-') + '">' + escapeHtml(order.companyName || '-') + '</div>',
			'<div class="team-production-overview-address" title="' + escapeAttr(order.address || '-') + '">' + escapeHtml(order.address || '-') + '</div>',
			'</div>',
			buildTopItemHtml('담당직원', order.managedByName || '미배정'),
			buildTopItemHtml('ID / 상태', '#' + (order.id || '-') + ' · ' + (order.statusLabel || '-')),
			buildTopItemHtml('확인상태', buildCheckStateText(order)),
			buildTopItemHtml('제품명', order.productName || '-'),
			buildTopItemHtml('제품분류', order.productCategoryName || '-'),
			buildTopItemHtml('제품시리즈', order.productSeries || '-'),
			buildTopItemHtml('규격', order.standardLabel || '-'),
			buildTopItemHtml('일자', order.dateText || '-'),
			'</section>'
		].join('');
	}

	function buildTopItemHtml(label, value) {
		return [
			'<div class="team-production-overview-top-item">',
			'<div class="team-production-overview-top-label">' + escapeHtml(label) + '</div>',
			'<div class="team-production-overview-top-value" title="' + escapeAttr(value || '-') + '">' + escapeHtml(value || '-') + '</div>',
			'</div>'
		].join('');
	}

	function buildOptionsPanelHtml(order) {
		const options = order.options || [];
		const countText = options.length > 0 ? options.length + '개' : '없음';

		if (options.length === 0) {
			return [
				'<section class="team-production-overview-panel team-production-overview-option-panel">',
				'<div class="team-production-overview-panel-title">제품옵션 <small>' + countText + '</small></div>',
				'<div class="team-production-overview-option-empty">표시할 제품옵션이 없습니다.</div>',
				'</section>'
			].join('');
		}

		return [
			'<section class="team-production-overview-panel team-production-overview-option-panel">',
			'<div class="team-production-overview-panel-title">제품옵션 <small>' + countText + '</small></div>',
			'<div class="team-production-overview-option-scroll">',
			'<div class="team-production-overview-option-grid">',
			options.map(buildOptionItemHtml).join(''),
			'</div>',
			'</div>',
			'</section>'
		].join('');
	}

	function buildOptionItemHtml(option) {
		const className = option.important
			? 'team-production-overview-option-item team-production-overview-option-item-important'
			: 'team-production-overview-option-item';

		return [
			'<div class="' + className + '">',
			'<div class="team-production-overview-option-label">' + escapeHtml(option.label || '옵션') + '</div>',
			'<div class="team-production-overview-option-value">' + escapeHtml(option.value || '-') + '</div>',
			'</div>'
		].join('');
	}

	function buildImagePanelHtml(order, image, imageIndex) {
		const images = order.images || [];
		const hasImages = images.length > 0;
		const isLoading = order.imagesLoaded !== true && order.imageLoadError !== true;
		const countText = isLoading ? '불러오는 중' : (hasImages ? (imageIndex + 1) + ' / ' + images.length : '없음');
		let emptyHtml = '<div class="team-production-overview-image-empty">등록된 이미지가 없습니다.</div>';

		if (isLoading) {
			emptyHtml = '<div class="team-production-overview-image-empty">이미지를 불러오는 중입니다...</div>';
		} else if (order.imageLoadError === true) {
			emptyHtml = '<div class="team-production-overview-image-empty">이미지를 불러오지 못했습니다.</div>';
		}

		return [
			'<section class="team-production-overview-panel team-production-overview-image-panel">',
			'<div class="team-production-overview-panel-title">이미지 <small>' + countText + '</small></div>',
			'<div class="team-production-overview-image-main">',
			hasImages ? buildMainImageHtml(image) : emptyHtml,
			hasImages && images.length > 1 ? '<button type="button" class="team-production-overview-inner-image-nav team-production-overview-inner-image-prev" data-image-move="-1" aria-label="이전 이미지">‹</button>' : '',
			hasImages && images.length > 1 ? '<button type="button" class="team-production-overview-inner-image-nav team-production-overview-inner-image-next" data-image-move="1" aria-label="다음 이미지">›</button>' : '',
			'</div>',
			hasImages && images.length > 1 ? buildThumbsHtml(images, imageIndex) : '',
			'</section>'
		].join('');
	}

	function buildMainImageHtml(image) {
		return '<img loading="lazy" decoding="async" src="' + escapeAttr(image.url) + '" alt="' + escapeAttr(image.name || '관리자 업로드 이미지') + '" data-image-open="true">';
	}

	function buildThumbsHtml(images, activeIndex) {
		return [
			'<div class="team-production-overview-image-thumbs">',
			images.map(function(image, index) {
				const activeClass = index === activeIndex ? ' active' : '';

				return '<button type="button" class="team-production-overview-image-thumb' + activeClass + '" data-image-index="' + index + '" aria-label="이미지 ' + (index + 1) + '">' +
					'<img loading="lazy" decoding="async" src="' + escapeAttr(image.url) + '" alt="' + escapeAttr(image.name || '이미지') + '">' +
					'</button>';
			}).join(''),
			'</div>'
		].join('');
	}

	function buildManagementImagesUrl(orderId) {
		const fallbackPrefix = '/team/v2/productionList/';
		let prefix = toText(config.managementImageUrlPrefix) || fallbackPrefix;

		if (!prefix.endsWith('/')) {
			prefix += '/';
		}

		return prefix + encodeURIComponent(orderId) + '/management-images';
	}

	async function fetchManagementImages(orderId) {
		const response = await fetch(buildManagementImagesUrl(orderId), {
			method: 'GET',
			credentials: 'same-origin',
			headers: {
				'Accept': 'application/json'
			}
		});

		if (!response.ok) {
			throw new Error('관리자 이미지를 불러오지 못했습니다. status=' + response.status);
		}

		const data = await response.json();
		return normalizeImages({
			adminImages: Array.isArray(data) ? data : []
		});
	}

	function ensureCurrentOrderImagesLoaded(order) {
		if (!order || !order.id || order.imagesLoaded === true || order.imagesLoading === true) {
			return;
		}

		order.imagesLoading = true;
		order.imageLoadError = false;

		fetchManagementImages(order.id).then(function(images) {
			order.images = images;
			order.imagesLoaded = true;
			order.imagesLoading = false;
			order.imageLoadError = false;
			order.imageIndex = 0;
		}).catch(function(error) {
			console.error(error);
			order.images = [];
			order.imagesLoaded = true;
			order.imagesLoading = false;
			order.imageLoadError = true;
		}).finally(function() {
			const currentOrder = state.orders[state.currentIndex];

			if (!els.host || currentOrder !== order) {
				return;
			}

			const currentImageIndex = getOrderImageIndex(order);
			const currentImage = order.images[currentImageIndex];
			els.host.innerHTML = buildOrderCardHtml(order, currentImage, currentImageIndex);
			updateOptionOverflow();
		});
	}

	function updateOptionOverflow() {
		requestAnimationFrame(function() {
			const scrollBox = els.host && els.host.querySelector('.team-production-overview-option-scroll');

			if (!scrollBox) {
				return;
			}

			const needsScroll = scrollBox.scrollHeight > scrollBox.clientHeight + 2;
			scrollBox.classList.toggle('has-overflow', needsScroll);
		});
	}

	function handleHostClick(event) {
		const imageMoveBtn = event.target.closest('[data-image-move]');

		if (imageMoveBtn) {
			event.preventDefault();
			moveCurrentOrderImage(Number(imageMoveBtn.getAttribute('data-image-move')) || 0);
			return;
		}

		const thumbBtn = event.target.closest('[data-image-index]');

		if (thumbBtn) {
			event.preventDefault();
			setCurrentOrderImageIndex(Number(thumbBtn.getAttribute('data-image-index')) || 0);
			return;
		}

		const openImage = event.target.closest('[data-image-open="true"]');

		if (openImage) {
			event.preventDefault();
			openImageModal();
		}
	}

	function requestCurrentOrderAdmin(event) {
		if (event) {
			event.preventDefault();
			event.stopPropagation();
		}

		const order = getCurrentOrder();
		const adminRequestState = getAdminRequestState(order);

		console.info('[생산 넓게보기] 관리자요청 버튼 클릭', {
			orderId: order ? order.id : null,
			status: order ? resolveOrderStatusCode(order) : null,
			available: adminRequestState.available
		});

		if (!adminRequestState.available || !order || !order.id) {
			window.alert(adminRequestState.message || '관리자요청을 보낼 수 없는 발주입니다.');
			return;
		}

		const notificationApi = window.HiddenBathOrderNotification;

		if (!notificationApi || typeof notificationApi.requestAdmin !== 'function') {
			console.error('[생산 넓게보기] HiddenBathOrderNotification.requestAdmin을 찾을 수 없습니다.');
			window.alert('관리자요청 스크립트를 불러오지 못했습니다. Ctrl+F5 후 다시 시도해 주세요.');
			return;
		}

		notificationApi.requestAdmin(
			Number(order.id),
			'생산 진행, 생산완료 또는 재생산 여부에 대한 관리자 확인이 필요합니다.',
			els.adminRequestBtn
		);
	}

	function moveOrder(direction) {
		if (state.orders.length === 0) {
			return;
		}

		const nextIndex = state.currentIndex + direction;

		if (nextIndex < 0 || nextIndex >= state.orders.length) {
			return;
		}

		state.currentIndex = nextIndex;
		renderCurrentOrder();
	}

	function updateNavigationState() {
		const total = state.orders.length;
		const current = total > 0 ? state.currentIndex + 1 : 0;

		if (els.counter) {
			els.counter.textContent = current + ' / ' + total;
		}

		if (els.prevBtn) {
			els.prevBtn.disabled = total === 0 || state.currentIndex <= 0;
		}

		if (els.nextBtn) {
			els.nextBtn.disabled = total === 0 || state.currentIndex >= total - 1;
		}

		if (els.completeBtn) {
			const order = getCurrentOrder();
			const completeState = getOrderCompleteState(order);
			const isBusy = Boolean(order && state.completeBusyOrderId === toText(order.id));
			const status = resolveOrderStatusCode(order);
			const completeLabel = status === 'PRODUCTION_DONE' ? '생산완료됨' : '생산완료';

			els.completeBtn.disabled = isBusy || !completeState.available;
			els.completeBtn.textContent = isBusy ? '처리 중...' : completeLabel;
			els.completeBtn.title = isBusy ? '생산완료 처리 중입니다.' : completeState.message;
		}

		if (els.adminRequestBtn) {
			const order = getCurrentOrder();
			const adminRequestState = getAdminRequestState(order);

			els.adminRequestBtn.disabled = !adminRequestState.available;
			els.adminRequestBtn.setAttribute('data-admin-request-allowed', adminRequestState.available ? 'true' : 'false');
			els.adminRequestBtn.setAttribute('aria-disabled', adminRequestState.available ? 'false' : 'true');
			els.adminRequestBtn.setAttribute(
				'data-order-id',
				adminRequestState.available ? toText(order.id) : ''
			);
			els.adminRequestBtn.setAttribute(
				'data-admin-request-message',
				'생산 진행, 생산완료 또는 재생산 여부에 대한 관리자 확인이 필요합니다.'
			);
			els.adminRequestBtn.title = adminRequestState.message;
		}
	}

	function getAdminRequestState(order) {
		if (!order || !order.id) {
			return {
				available: false,
				message: '관리자요청을 보낼 발주 정보가 없습니다.'
			};
		}

		if (order.canRequestAdmin !== true) {
			return {
				available: false,
				message: '다른 생산 카테고리의 발주는 조회와 확인만 가능하며 관리자요청은 할 수 없습니다.'
			};
		}

		return {
			available: true,
			message: '발주 상태와 무관하게 이 발주의 관리 담당자에게 긴급 확인을 요청합니다.'
		};
	}

	function resolveOrderStatusCode(order) {
		if (!order) {
			return '';
		}

		const status = normalizeOrderStatus(order.status);

		if (status === 'CONFIRMED' || status === 'PRODUCTION_DONE') {
			return status;
		}

		const statusLabel = toText(order.statusLabel).replace(/\s+/g, '');

		if (statusLabel === '승인완료') {
			return 'CONFIRMED';
		}

		if (statusLabel === '생산완료') {
			return 'PRODUCTION_DONE';
		}

		return status;
	}

	function getCurrentOrder() {
		return state.orders[state.currentIndex] || null;
	}

	function getOrderImageIndex(order) {
		if (!order) {
			return 0;
		}

		const maxIndex = Math.max(0, (order.images || []).length - 1);

		order.imageIndex = clamp(Number(order.imageIndex) || 0, 0, maxIndex);

		return order.imageIndex;
	}

	function moveCurrentOrderImage(direction) {
		const order = getCurrentOrder();

		if (!order || !order.images || order.images.length === 0) {
			return;
		}

		order.imageIndex = getLoopedImageIndex(getOrderImageIndex(order) + direction, order.images.length);

		updateCurrentOrderImagePreviewOnly(order);
	}

	function setCurrentOrderImageIndex(index) {
		const order = getCurrentOrder();

		if (!order || !order.images || order.images.length === 0) {
			return;
		}

		order.imageIndex = clamp(index, 0, order.images.length - 1);

		updateCurrentOrderImagePreviewOnly(order);
	}

	function openImageModal() {
		const order = getCurrentOrder();

		if (!order || !order.images || order.images.length === 0 || !els.imageModal || !els.imageViewer) {
			return;
		}

		state.imageModalOpen = true;
		state.imageIndex = getOrderImageIndex(order);
		state.zoom = 1;

		els.imageModal.classList.add('is-open');
		els.imageModal.setAttribute('aria-hidden', 'false');

		renderImageModal();
	}

	function closeImageModal() {
		const order = getCurrentOrder();

		state.imageModalOpen = false;
		state.zoom = 1;

		if (els.imageModal) {
			els.imageModal.classList.remove('is-open');
			els.imageModal.setAttribute('aria-hidden', 'true');
		}

		if (els.imageViewer) {
			els.imageViewer.removeAttribute('src');
			els.imageViewer.style.transform = 'scale(1)';
		}

		if (order) {
			updateCurrentOrderImagePreviewOnly(order);
		}
	}

	function renderImageModal() {
		const order = getCurrentOrder();

		if (!order || !order.images || order.images.length === 0 || !els.imageViewer) {
			return;
		}

		state.imageIndex = clamp(state.imageIndex, 0, order.images.length - 1);
		order.imageIndex = state.imageIndex;

		const image = order.images[state.imageIndex];

		els.imageViewer.src = image.url;
		els.imageViewer.alt = image.name || '관리자 업로드 이미지';

		applyImageZoom();

		if (els.imageCounter) {
			els.imageCounter.textContent = (state.imageIndex + 1) + ' / ' + order.images.length;
		}

		if (els.imagePrevBtn) {
			els.imagePrevBtn.disabled = order.images.length <= 1;
		}

		if (els.imageNextBtn) {
			els.imageNextBtn.disabled = order.images.length <= 1;
		}
	}

	function moveImageModal(direction) {
		const order = getCurrentOrder();

		if (!order || !order.images || order.images.length === 0) {
			return;
		}

		state.imageIndex = getLoopedImageIndex(state.imageIndex + direction, order.images.length);
		order.imageIndex = state.imageIndex;

		renderImageModal();
	}

	function getLoopedImageIndex(index, total) {
		if (!total || total <= 0) {
			return 0;
		}

		if (index < 0) {
			return total - 1;
		}

		if (index >= total) {
			return 0;
		}

		return index;
	}

	function updateCurrentOrderImagePreviewOnly(order) {
		if (!els.host || !order || !order.images || order.images.length === 0) {
			return;
		}

		const imageIndex = getOrderImageIndex(order);
		const image = order.images[imageIndex];

		const mainImage = els.host.querySelector('.team-production-overview-image-main img[data-image-open="true"]');

		if (mainImage && image) {
			mainImage.src = image.url;
			mainImage.alt = image.name || '관리자 업로드 이미지';
		}

		const panelTitleSmall = els.host.querySelector('.team-production-overview-image-panel .team-production-overview-panel-title small');

		if (panelTitleSmall) {
			panelTitleSmall.textContent = (imageIndex + 1) + ' / ' + order.images.length;
		}

		els.host.querySelectorAll('.team-production-overview-image-thumb').forEach(function(thumb, index) {
			thumb.classList.toggle('active', index === imageIndex);
		});
	}

	function applyImageZoom() {
		if (els.imageViewer) {
			els.imageViewer.style.transform = 'scale(' + state.zoom.toFixed(2) + ')';
		}
	}

	function handleKeydown(event) {
		if (state.imageModalOpen) {
			if (event.key === 'Escape') {
				closeImageModal();
				return;
			}

			if (event.key === 'ArrowLeft') {
				moveImageModal(-1);
				return;
			}

			if (event.key === 'ArrowRight') {
				moveImageModal(1);
			}

			return;
		}

		if (!isOverviewModalVisible()) {
			return;
		}

		if (event.key === 'ArrowLeft') {
			moveOrder(-1);
		}

		if (event.key === 'ArrowRight') {
			moveOrder(1);
		}
	}

	function isOverviewModalVisible() {
		return Boolean(els.modal && els.modal.classList.contains('show'));
	}

	async function completeCurrentOrder() {
		const order = getCurrentOrder();

		if (!order) {
			return;
		}

		const completeState = getOrderCompleteState(order);

		if (!completeState.available) {
			alert(completeState.message);
			return;
		}

		if (!window.confirm(order.id + '번 오더를 생산완료 처리하시겠습니까?')) {
			return;
		}

		state.completeBusyOrderId = toText(order.id);
		updateNavigationState();

		try {
			const result = await requestProductionComplete(order.id);
			applyProductionCompleted(result);

			// 공통 완료 처리에서 로딩/완료 안내를 표시합니다.
			// 공통 스크립트가 없는 구형 화면에서만 기존 alert를 유지합니다.
			if (!window.TeamActionFeedback) {
				alert(toText(result && result.message) || '생산완료 처리되었습니다.');
			}
		} catch (error) {
			console.error(DIAG, '생산완료 처리 실패', error);

			if (!window.TeamActionFeedback) {
				alert(error && error.message ? error.message : '생산완료 처리 중 오류가 발생했습니다.');
			}
		} finally {
			state.completeBusyOrderId = '';
			updateNavigationState();
		}
	}

	async function requestProductionComplete(orderId) {
		const completion = window.TeamProductionCompletion;

		if (!completion || typeof completion.completeOrder !== 'function') {
			throw new Error('생산완료 공통 처리 스크립트를 찾을 수 없습니다.');
		}

		return completion.completeOrder(orderId);
	}

	function handleProductionCompleted(event) {
		applyProductionCompleted(event && event.detail ? event.detail : null);
	}

	function applyProductionCompleted(detail) {
		const orderId = toText(detail && detail.orderId);

		if (!orderId) {
			return;
		}

		const orderIndex = state.orders.findIndex(function(order) {
			return toText(order && order.id) === orderId;
		});

		if (orderIndex < 0) {
			return;
		}

		const order = state.orders[orderIndex];
		order.status = toText(detail.status) || 'PRODUCTION_DONE';
		order.statusLabel = toText(detail.statusLabel) || '생산 완료';
		order.canComplete = false;

		if (orderIndex === state.currentIndex && isOverviewModalVisible()) {
			renderCurrentOrder();
		} else {
			updateNavigationState();
		}
	}

	function getOrderCompleteState(order) {
		if (!order || !order.id) {
			return {
				available: false,
				message: '주문 정보가 없습니다.'
			};
		}

		if (order.canComplete !== true) {
			return {
				available: false,
				message: isCompletableOrderStatus(order)
					? '다른 생산 카테고리의 발주는 조회와 확인만 가능하며 생산완료 처리할 수 없습니다.'
					: (normalizeOrderStatus(order.status) === 'PRODUCTION_DONE'
						? '이미 생산 완료 처리된 주문입니다.'
						: '승인 완료 상태의 주문만 생산완료 처리할 수 있습니다.')
			};
		}

		if (!isCompletableOrderStatus(order)) {
			return {
				available: false,
				message: normalizeOrderStatus(order.status) === 'PRODUCTION_DONE'
					? '이미 생산 완료 처리된 주문입니다.'
					: '승인 완료 상태의 주문만 생산완료 처리할 수 있습니다.'
			};
		}

		return {
			available: true,
			message: '생산완료 처리'
		};
	}

	function getOrderCheckbox(orderId) {
		return document.querySelector('.team-production-check-item[data-order-id="' + cssEscape(orderId) + '"]');
	}

	function isBulkCompleteAllowed() {
		const flag = document.getElementById('team-production-can-bulk-complete');

		if (!flag) {
			return true;
		}

		return String(flag.value || '').trim().toLowerCase() === 'true';
	}

	function isCompletableOrderStatus(order) {
		const status = normalizeOrderStatus(order.status);

		if (status === 'CONFIRMED') {
			return true;
		}

		const statusLabel = toText(order.statusLabel).replace(/\s+/g, '');

		return statusLabel === '승인완료';
	}

	function normalizeOrderStatus(status) {
		return toText(status).replace(/\s+/g, '').toUpperCase();
	}

	function setHostLoading() {
		if (!els.host) {
			return;
		}

		els.host.innerHTML = '<div class="team-production-overview-loading">일괄보기 데이터를 불러오는 중입니다.</div>';

		updateNavigationState();
	}

	function setHostEmpty(message) {
		if (!els.host) {
			return;
		}

		els.host.innerHTML = '<div class="team-production-overview-empty">' + escapeHtml(message || '조회된 생산 주문이 없습니다.') + '</div>';

		if (els.counter) {
			els.counter.textContent = '0 / 0';
		}

		updateNavigationState();
	}

	function showBootstrapModal(modalEl) {
		if (window.bootstrap && window.bootstrap.Modal) {
			window.bootstrap.Modal.getOrCreateInstance(modalEl).show();
			return;
		}

		modalEl.classList.add('show');
		modalEl.style.display = 'block';
		modalEl.removeAttribute('aria-hidden');
		document.body.classList.add('modal-open');
	}

	function getText(element) {
		return element ? toText(element.textContent) : '';
	}

	function toText(value) {
		if (value === undefined || value === null) {
			return '';
		}

		if (typeof value === 'object') {
			return toText(firstValue(value.label, value.name, value.value, value.text));
		}

		return String(value).replace(/\s+/g, ' ').trim();
	}

	function clamp(value, min, max) {
		return Math.min(Math.max(value, min), max);
	}

	function escapeHtml(value) {
		return toText(value)
			.replace(/&/g, '&amp;')
			.replace(/</g, '&lt;')
			.replace(/>/g, '&gt;')
			.replace(/"/g, '&quot;')
			.replace(/'/g, '&#039;');
	}

	function escapeAttr(value) {
		return escapeHtml(value);
	}
	function tryParseOptionJsonText(text) {
		try {
			const parsed = JSON.parse(text);
			const result = [];

			if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
				appendMap(result, parsed);
				return result;
			}

			if (Array.isArray(parsed)) {
				appendFields(result, parsed);
				return result;
			}
		} catch (error) {
			// JSON 문자열이 아니면 일반 텍스트 파싱으로 진행
		}

		return [];
	}

	function extractKnownOptionsFromPlainText(text) {
		const source = toText(text);

		if (!source) {
			return [];
		}

		const labels = [
			'제품시리즈',
			'시리즈',
			'사이즈',
			'색상',
			'티슈위치',
			'드라이걸이',
			'콘센트',
			'LED',
			'타공',
			'도어',
			'문짝',
			'상판',
			'하부장',
			'세면대',
			'수전',
			'거울',
			'옵션'
		];

		const result = [];
		const escapedLabels = labels.map(escapeRegExp).join('|');

		const pattern = new RegExp(
			'(' + escapedLabels + ')\\s*[:：=]?\\s*([^\\n,|/;·]+?)(?=\\s*(?:' + escapedLabels + ')\\s*[:：=]?|$)',
			'gi'
		);

		let match;

		while ((match = pattern.exec(source)) !== null) {
			const label = toText(match[1]);
			const value = toText(match[2]);

			if (label && value) {
				result.push({
					label: label,
					value: value,
					important: isImportantOptionLabel(label)
				});
			}
		}

		return result;
	}

	function escapeRegExp(value) {
		return String(value).replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
	}
	function cssEscape(value) {
		const text = String(value || '');

		if (window.CSS && typeof window.CSS.escape === 'function') {
			return window.CSS.escape(text);
		}

		return text.replace(/([ #;?%&,.+*~':"!^$[\]()=>|/@])/g, '\\$1');
	}
})();