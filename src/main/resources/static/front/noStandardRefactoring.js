import { initialQuestion, productFlowSteps } from './flowData.js';

// 전역 변수 선언
let selectedBigSort = null; // 1차 카테고리 선택 값
let selectedMiddleSort = null; // 2차 카테고리 선택 값
let currentFlow = ['category']; // 기본적으로 category는 포함됨
let flapProductSelection = null;
let numberOfOption = [];
let washstandOptions = [];
let doorDirectionOptions = [];
let realFlow = []; // 선택된 제품에 맞는 흐름을 저장하는 변수
let lowDoorDirectionPlaceholder = ''; // Low 카테고리용 placeholder 문자열 저장 변수
let preloadedData = {
	middleSort: [] // MiddleSort 데이터를 저장할 배열
};
let finalMessages = [];  // <p>로 출력될 메시지 배열
let selectedAnswerValue = {}; // 선택한 값을 저장할 객체
let calculatedMainPrice = null;
const optionMapping = {
	tissuePosition: 'productTissuePositions',
	dryPosition: 'productDryPositions',
	ledPosition: 'productLowLedPositions',
	outletPosition: 'productOutletPositions',
};
AOS.init({
	duration: 500,
	easing: 'ease-in-out',
	once: true
});

// 로더 표시 함수
function showPreloader() {
	const preloader = document.getElementById("preloader");
	if (preloader) preloader.classList.remove("preloader-hide");
}

// 로더 숨김 함수
function hidePreloader() {
	const preloader = document.getElementById("preloader");
	if (preloader) preloader.classList.add("preloader-hide");
}


// ✅ 버튼 중복 클릭 방지 및 리셋 처리 유틸 함수
function isButtonClicked(button) {
	if (button.dataset.clicked === 'true') return true;
	button.dataset.clicked = 'true';
	return false;
}

function resetButtonClickState(button) {
	button.dataset.clicked = 'false';
}

function addFinalMessage(step, message) {
	// 동일한 step과 message가 이미 존재하는지 확인
	const exists = finalMessages.some(msg => msg.step === step && msg.message === message);
	if (!exists) {
		finalMessages.push({ step, message });
	}
}
function getLowDoorDirectionPlaceholder() {
	const formofdoorOtherValue = selectedAnswerValue['formofdoor_other'];

	if (formofdoorOtherValue === 'open') {
		return '경첩의 방향을 입력 해 주세요.(좌-우-좌 등)';
	} else if (formofdoorOtherValue === 'drawer') {
		return '서랍의 방향을 입력 해 주세요.(좌 2서랍, 우 2서랍 등)';
	} else if (formofdoorOtherValue === 'mixed') {
		return '문의 방향을 입력 해 주세요.(좌 2여닫이, 우 2서랍 등)';
	}
	return '';
}

function determineDoorType(width) {
	if (width > 800) return;

	// realFlow에서 step이 'formofdoor_other'인 객체 찾기
	const doorStep = realFlow.find(step => step.step === 'formofdoor_other');

	if (doorStep && Array.isArray(doorStep.options)) {
		doorStep.options = doorStep.options.filter(option => option.value !== 'mixed');
	} else {
		console.warn('⚠️ formofdoor_other 스텝이 존재하지 않거나 옵션이 없습니다.');
	}
}


function assignModifiedNextValuesToCurrentFlow(flowToModify) {
	const categoryKey = selectedBigSort ? selectedBigSort.value : null;

	if (!categoryKey) {
		console.error("선택된 카테고리가 없습니다.");
		return;
	}

	if (!flowToModify || flowToModify.length === 0) {
		console.error("현재 진행 중인 flow를 찾을 수 없습니다.");
		return;
	}
	assignModifiedNextValues(flowToModify);
}

function assignModifiedNextValues(flow) {
	const middleSort = selectedAnswerValue['middleSort'];
	const form = selectedAnswerValue['form'];
	// 1. middleSort 조건에 따라 'CHANGED_BY_SERIES' 변경
	flow.forEach(step => {
		if (step.step === 'door') {
			if (typeof step.next === 'function') {

				// ✅ 먼저 원본 함수 저장
				const originalNext = step.next;

				// 그 다음 테스트
				// ✅ 래핑은 이 후에 진행
				step.next = (selectedOption) => {
					const nextValue = originalNext(selectedOption);

					const replacedValue = nextValue === 'CHANGED_BY_SERIES'
						? (middleSort === 11 ? 'formofdoor_slide' : 'formofdoor_other')
						: nextValue;

					return replacedValue;
				};

			} else if (step.next === 'CHANGED_BY_SERIES') {
				step.next = (middleSort === 11) ? 'formofdoor_slide' : 'formofdoor_other';
			} else {
				console.warn('🔍 step.next는 함수도 아니고 CHANGED_BY_SERIES도 아님 →', step.next);
			}
		}
	});

	flow.forEach(step => {
		if (step.next === 'CHANGED_BY_SERIES_ONLY') {
			step.next = (middleSort === 12) ? 'numberofwash' : 'formofwash';
		}
	});
	// 2. form 값이 'leg'이면 'CHANGED_BY_FORM' 값을 'board'로 변경
	if (form === 'leg') {
		flow.forEach(step => {
			// 1. next가 문자열로 CHANGED_BY_FORM이면 직접 대입
			if (step.next === 'CHANGED_BY_FORM') {
				step.next = 'board';
			}

			// 2. next가 함수인 경우 함수 내부 문자열을 분석
			if (typeof step.next === 'function') {
				const fnStr = step.next.toString();
				if (fnStr.includes('"CHANGED_BY_FORM"') || fnStr.includes("'CHANGED_BY_FORM'")) {
					const args = fnStr.match(/\((.*?)\)/)?.[1] || 'selectedOption';
					const body = fnStr
						.replace(/['"]CHANGED_BY_FORM['"]/g, `'board'`)
						.replace(/^.*?=>\s*/, ''); // 화살표 함수에서 본문만 추출

					step.next = new Function(args, `return ${body};`);
				}
			}
		});
	}

	// form 값이 'notleg'이면 'board' 스텝의 next 값을 기존 'NEXT' 값으로 변경
	else if (form === 'notleg') {
		let boardNextValue = 'final'; // 기본값

		// 'board' 스텝에서 기존 NEXT 값 찾아 저장
		flow.forEach(step => {
			if (step.step === 'board' && typeof step.next === 'function') {
				boardNextValue = step.next('not_add'); // 기존 'NEXT' 값 가져옴
			}
		});

		// 'CHANGED_BY_FORM' 값 변경
		flow.forEach(step => {
			if (step.next === 'CHANGED_BY_FORM') {
				step.next = boardNextValue;
			}
		});

		// ✅ 추가: handle 스텝이 없는 경우, hole의 next 값을 수정
		const hasHandleStep = flow.some(step => step.step === 'handle');
		if (!hasHandleStep) {
			const directionIndex = flow.findIndex(step => step.step === 'directionofboard');
			if (directionIndex !== -1) {
				const nextStep = flow[directionIndex + 1]?.step || 'final';
				const holeStep = flow.find(step => step.step === 'hole');
				if (holeStep) {
					holeStep.next = nextStep;
				}
			}
		}
	}
}

function determineWashstandOptions(sizeOrWidth) {
	let width = parseInt(sizeOrWidth);
	if (width >= 1 && width < 1200) {
		washstandOptions = [1];  // 1개만 가능
	} else if (width < 1800) {
		washstandOptions = [1, 2];  // 1개 또는 2개 가능
	} else {
		washstandOptions = [1, 2, 3];  // 1개, 2개 또는 3개 가능
	}
}

function assignNextValues(filteredFlow) {
	const nextValuesQueue = []; // NEXT 큐
	let lastFixedNextIndex = -1; // 마지막 NEXT 인덱스
	// 1. 고정된 NEXT 처리
	for (let i = 0; i < filteredFlow.length; i++) {
		const currentStep = filteredFlow[i];
		const nextStep = filteredFlow[i + 1] ? filteredFlow[i + 1].step : 'final';

		if (typeof currentStep.next === 'string' && currentStep.next === 'NEXT') {
			currentStep.next = nextStep;
			nextValuesQueue.push(nextStep);
			lastFixedNextIndex = nextValuesQueue.length - 1;
		}
	}

	// 2. 함수형에서 'NEXT' 및 'NEXT_ONE' 포함 처리
	for (let i = 0; i < filteredFlow.length; i++) {
		const currentStep = filteredFlow[i];
		if (typeof currentStep.next === 'function') {
			const fnStr = currentStep.next.toString();
			if (fnStr.includes("'NEXT'") || fnStr.includes('"NEXT"') || fnStr.includes("'NEXT_ONE'") || fnStr.includes('"NEXT_ONE"')) {
				const currentStepName = currentStep.step;
				const remaining = filteredFlow.slice(i + 1);

				// NEXT 대체: 자기 다음 단계
				const nextRealStep = remaining.find(s => !s.step.includes(currentStepName));
				const replacement = nextRealStep ? nextRealStep.step : 'final';

				// NEXT_ONE 대체: replacement 이후의 단계
				let nextOneReplacement = 'final';
				const nextStepIndex = filteredFlow.findIndex(s => s.step === replacement);
				if (nextStepIndex !== -1 && filteredFlow[nextStepIndex + 1]) {
					// 예외 처리: replacement가 'mirrorDirection'이면 mirrorDirection 다음 단계 사용
					if (replacement === 'mirrorDirection') {
						const mirrorIndex = filteredFlow.findIndex(s => s.step === 'mirrorDirection');
						if (mirrorIndex !== -1 && filteredFlow[mirrorIndex + 1]) {
							nextOneReplacement = filteredFlow[mirrorIndex + 1].step;
						}
					} else {
						nextOneReplacement = filteredFlow[nextStepIndex + 1].step;
					}
				}

				// 치환 적용
				const newFnStr = fnStr
					.replace(/['"]NEXT['"]/g, `'${replacement}'`)
					.replace(/['"]NEXT_ONE['"]/g, `'${nextOneReplacement}'`);

				// 재생성
				const originalArgs = fnStr.match(/\((.*?)\)/)[1];
				currentStep.next = new Function(originalArgs, `return (${newFnStr})(${originalArgs});`);
			}
		}
	}


	// 3. NEXT_SAME 처리
	const nextSameIndices = filteredFlow
		.map((s, idx) => s.next === 'NEXT_SAME' ? idx : -1)
		.filter(idx => idx !== -1);

	if (nextSameIndices.length > 0) {
		const lastIdx = nextSameIndices[nextSameIndices.length - 1];
		const targetStep = filteredFlow[lastIdx + 1];
		const replacement = targetStep ? targetStep.step : 'final';

		nextSameIndices.forEach(i => {
			filteredFlow[i].next = replacement;
		});
	}

	// 4. 함수형이지만 NEXT 없는 일반 함수 처리 (기존 유지)
	for (let i = 0; i < filteredFlow.length; i++) {
		const currentStep = filteredFlow[i];

		if (typeof currentStep.next === 'function') {
			const originalNext = currentStep.next;
			const calculatedNext = nextValuesQueue.shift();

			currentStep.next = (...args) => {
				const result = originalNext(...args);
				return result === 'NEXT' ? calculatedNext : result;
			};
		}
	}

	// 5. 마지막 스텝은 항상 'final'
	if (filteredFlow.length > 0) {
		const lastStep = filteredFlow[filteredFlow.length - 1];
		lastStep.next = 'final';
	}

	return filteredFlow;
}

function filterFlowBySign(product, templateFlow) {
	const skipKeywords = {
		normal: !product.normalLedAddSign,
		tissue: !product.tissueAddSign,
		dry: !product.dryAddSign,
		led: !product.lowLedAddSign,
		outlet: !product.outletAddSign,
		handle: !product.handleAddSign,
		mirror: !product.mirrorDirectionSign,
		// numberofdoor: !product.doorAmountSign
	};
	return templateFlow.filter(step => {
		return !Object.keys(skipKeywords).some(
			keyword => step.step.includes(keyword) && skipKeywords[keyword]
		);
	});
}


function generateRealFlow(product, templateFlow) {
	const copiedFlow = deepClone(templateFlow);
	const filteredFlow = filterFlowBySign(product, copiedFlow);
	filteredFlow.forEach(step => {
		const mappedKey = optionMapping[step.step];
		if (mappedKey && product[mappedKey]) {
			step.options = product[mappedKey].map(option => ({
				value: option.id,
				label: option.productOptionPositionText || option.productOptionAddText || option.productOptionText
			}));
		}
	});
	return assignNextValues(filteredFlow);
}


function deepClone(obj) {
	if (obj === null || typeof obj !== 'object') {
		return obj; // 기본 타입은 그대로 반환
	}

	if (obj instanceof Array) {
		const copy = [];
		for (let i = 0; i < obj.length; i++) {
			copy[i] = deepClone(obj[i]);
		}
		return copy;
	}

	if (obj instanceof Object) {
		const copy = {};
		for (const key in obj) {
			if (Object.prototype.hasOwnProperty.call(obj, key)) {
				copy[key] = deepClone(obj[key]);
			}
		}
		return copy;
	}

	throw new Error("Unable to copy object! Its type isn't supported.");
}

// 로더 표시 함수
function showLoader() {
	const overlay = document.getElementById('loader-overlay');
	overlay.classList.add('show');
}

// 로더 숨김 함수
function hideLoader() {
	const overlay = document.getElementById('loader-overlay');
	overlay.classList.remove('show');
}

const fadeOutElement = (element) => {
	element.style.transition = 'opacity 0.5s ease-out';
	element.style.opacity = '0';
	setTimeout(() => {
		element.remove();
	}, 500); // 0.5초 후 요소 제거
};

function handleNumberOfDoorSelection(doorCount, categoryKey) {
	if (categoryKey === 'top') {
		generateDoorDirectionOptions(doorCount); // doorCount에 따라 방향 조합 생성
	}
}

function generateDoorDirectionOptions(doorCount) {
	doorDirectionOptions = []; // 초기화

	// 문의 수에 따른 방향 조합 생성
	function getDirectionCombinations(current, depth) {
		if (depth === doorCount) {
			doorDirectionOptions.push({
				value: current.join('-').toLowerCase(),
				label: current.join('')
			});
			return;
		}
		getDirectionCombinations([...current, '좌'], depth + 1);
		getDirectionCombinations([...current, '우'], depth + 1);
	}

	getDirectionCombinations([], 0);
}

// size나 width에 따라 numberOfOption을 설정하는 함수
function determineNumberOfOptions(sizeOrWidth) {
	let width = parseInt(sizeOrWidth);
	// width 값이 존재할 경우, 문의 갯수 설정
	if (width >= 1 && width <= 500) {
		numberOfOption = [1, 2];
	} else if (width <= 800) {
		numberOfOption = [2, 3];
	} else if (width <= 1200) {
		numberOfOption = [3, 4];
	} else if (width <= 2000) {
		numberOfOption = [3, 4, 5];
	} else {
		numberOfOption = [4, 5, 6];
	}
}

function resetNumberOfOption() {
	numberOfOption = []; // 초기화
}

function showOverlay() {
	let overlay = document.getElementById('order-overlay');
	if (!overlay) {
		overlay = document.createElement('div');
		overlay.id = 'order-overlay';
		document.body.appendChild(overlay);
	}
	overlay.style.pointerEvents = 'auto';  // 클릭 차단 활성화
	overlay.style.opacity = '1';  // fadeIn
}

function hideOverlay() {
	const overlay = document.getElementById('order-overlay');
	if (overlay) {
		overlay.style.opacity = '0';  // fadeOut
		overlay.style.pointerEvents = 'none';  // 클릭 차단 해제
		setTimeout(() => {
			overlay.remove();
		}, 500);  // fadeOut 애니메이션이 끝난 후 제거
	}
}

// 도면 및 3D 버튼 활성화 함수
function toggleButtonUsage(buttonId, enable) {
	const button = document.getElementById(buttonId);
	if (button) {
		if (enable) {
			button.classList.remove('notUsed'); // 활성화: notUsed 제거
		} else {
			button.classList.add('notUsed'); // 비활성화: notUsed 추가
		}
	} else {
		console.warn(`Button with ID '${buttonId}' not found.`);
	}
}

async function autoProceedV2(savedSelections) {
	showOverlay();

	selectedBigSort = savedSelections.category;
	const categoryKey = getCategoryKey(selectedBigSort.label);

	if (!categoryKey) {
		hideOverlay();
		return;
	}

	handleCategorySelection(selectedBigSort);
	selectedAnswerValue["category"] = selectedBigSort;

	setTimeout(async () => {
		if (savedSelections.middleSort) {
			handleMiddleSortSelection(savedSelections.middleSort);
			selectedAnswerValue["middleSort"] = savedSelections.middleSort;

			const selectedMiddleSortData = preloadedData.middleSort.find(
				(middleSort) => middleSort.id === savedSelections.middleSort
			);

			if (!selectedMiddleSortData) return hideOverlay();

			const selectedProduct = selectedMiddleSortData.products.find(
				(product) => product.id === savedSelections.product
			);

			if (!selectedProduct) return hideOverlay();

			realFlow = generateRealFlow(selectedProduct, productFlowSteps[categoryKey]);
		}

		async function proceed(stepIndex = 0) {
			const steps = realFlow.length > 0 ? realFlow : productFlowSteps[categoryKey];
			const step = steps[stepIndex];
			if (!step || !step.step) {
				console.warn("🚫 스텝 정보 없음. 중단됨");
				hideOverlay();
				return;
			}

			const value = savedSelections[step.step];
			if (value == null) {
				console.warn(`⚠️ [${step.step}]에 대한 저장된 값이 없음. 중단됨`);
				hideOverlay();
				return;
			}

			selectedAnswerValue[step.step] = value;

			await new Promise((resolve) => setTimeout(resolve, 1000));

			// 🧩 input-confirm 타입
			if (step.step === "size" && typeof value === "string" && value.includes("넓이")) {
				const [width, height, depth] = parseSizeText(value);
				determineNumberOfOptions(width);
				determineWashstandOptions(width);
				document.getElementById("width-input").value = width;
				document.getElementById("height-input").value = height;
				if (depth) document.getElementById("depth-input").value = depth;
				document.querySelector(`#${step.step}-option button.confirm`).click();
				return next(stepIndex);
			}

			if (step.step === "doorDirection" && categoryKey === "top") {
				document.getElementById("door-direction-input").value = value;
				document.querySelector(`#${step.step}-option button.confirm`).click();
				return next(stepIndex);
			}

			if (step.step === "doorRatio") {
				const [v1, v2] = value.split(":").map(Number);
				document.getElementById("door-ratio-input-1").value = v1;
				document.getElementById("door-ratio-input-2").value = v2;
				document.querySelector(`#${step.step}-option button.confirm`).click();
				return next(stepIndex);
			}

			if (step.step === "product") {
				const selectedMiddleSort = preloadedData.middleSort.find(
					(m) => m.id === savedSelections.middleSort
				);
				if (!selectedMiddleSort) return hideOverlay();
				const selectedProduct = selectedMiddleSort.products.find(
					(p) => p.id === value
				);
				if (!selectedProduct) return hideOverlay();

				handleProductSelection(value, categoryKey, step);

				const sizes = selectedProduct.productSizes?.map((s) => ({
					value: s.id,
					label: s.productSizeText,
				})) || [{ value: 0, label: "선택 가능한 사이즈 없음" }];

				const colors = selectedProduct.productColors?.map((c) => ({
					value: c.id,
					label: c.productColorSubject,
				})) || [{ value: 0, label: "선택 가능한 색상 없음" }];

				productFlowSteps[categoryKey].forEach((s) => {
					if (s.step === "size") s.options = sizes;
					if (s.step === "color") s.options = colors;
				});

				realFlow = generateRealFlow(selectedProduct, productFlowSteps[categoryKey]);
				assignModifiedNextValuesToCurrentFlow(realFlow);

				return setTimeout(() => proceed(stepIndex + 1), 500);
			}

			if (step.step === "door" && categoryKey === "low") {
				updateFlowAfterDoorSelectionForLow(realFlow, value);
			}
			if (value === "not_add" && categoryKey === "top") {
				updateFlowAfterDoorNotAddForTop();
			}

			handleProductSelection(value, categoryKey, step);
			return next(stepIndex);
		}

		function next(currentIndex) {
			const steps = realFlow.length > 0 ? realFlow : productFlowSteps[categoryKey];
			const step = steps[currentIndex];
			const currentVal = selectedAnswerValue[step.step];
			let nextKey = typeof step.next === "function" ? step.next(currentVal) : step.next;


			const isDynamicNext =
				nextKey === "CHANGED_BY_FORM" ||
				nextKey === "CHANGED_BY_SERIES" ||
				nextKey === "CHANGED_BY_SERIES_ONLY" ||
				nextKey === "NEXT";

			if (isDynamicNext) {
				setTimeout(() => {
					const updatedSteps = realFlow.length > 0 ? realFlow : productFlowSteps[categoryKey];
					const updatedStep = updatedSteps[currentIndex];
					const updatedNextKey = typeof updatedStep.next === "function"
						? updatedStep.next(currentVal)
						: updatedStep.next;

					const nextIndex = updatedSteps.findIndex((s) => s.step === updatedNextKey);
					if (nextIndex >= 0) {
						proceed(nextIndex);
					} else {
						hideOverlay();
					}
				}, 1000);
				return;
			}

			const nextIndex = steps.findIndex((s) => s.step === nextKey);
			if (nextIndex >= 0) {
				setTimeout(() => proceed(nextIndex), 500);
			} else {
				console.warn(`❗ nextKey(${nextKey})에 해당하는 step 없음 → 종료`);
				hideOverlay();
			}
		}

		setTimeout(() => proceed(0), 1000);
	}, 5000);
}

function parseSizeText(sizeText) {
	// 문자열인 경우 기존 로직 유지
	if (typeof sizeText === 'string') {
		const regex = /넓이:\s*(\d+),\s*높이:\s*(\d+)(?:,\s*깊이:\s*(\d+))?/;
		const match = sizeText.match(regex);
		if (match) {
			const width = parseInt(match[1], 10);
			const height = parseInt(match[2], 10);
			const depth = match[3] ? parseInt(match[3], 10) : null;
			return [width, height, depth];
		}
	}

	return [null, null, null];
}

function updateNextValue(flowSteps, targetValue, newValue) {
	flowSteps.forEach(step => {
		if (step.next === targetValue) {
			step.next = newValue; // next 값을 변경
		}
	});
}

function changeLowProcess(width) {
	if (width > 700) {
		// width가 700 초과일 때는 기존 로직 유지
		updateNextValue(realFlow, 'CHANGED', 'formofdoor');
	} else {
		// width가 700 이하일 때, formofdoor 스텝의 next 값을 찾아서 CHANGED에 할당
		let formofdoorNextValue = 'final'; // 기본값: final
		realFlow.forEach(step => {
			if (step.step === 'formofdoor' && step.next) {
				formofdoorNextValue = step.next; // formofdoor의 next 값을 가져옴
			}
		});

		// CHANGED 값을 formofdoor의 next 값으로 업데이트
		updateNextValue(realFlow, 'CHANGED', formofdoorNextValue);
	}
}

// 초기 질문 렌더링 함수
function renderInitialQuestion() {
	const chatBox = document.getElementById('chat-box');
	chatBox.innerHTML = ''; // 이전 내용 초기화

	// 카테고리 wrap 생성
	const categoryWrap = document.createElement('div');
	categoryWrap.id = 'category-wrap';
	categoryWrap.classList.add('non-standard-wrap');
	categoryWrap.setAttribute('data-aos', 'fade-in'); // AOS 애니메이션 적용

	// 질문 추가
	const questionDiv = document.createElement('div');
	questionDiv.id = 'category-question';
	questionDiv.classList.add('non-standard-question');
	questionDiv.innerText = initialQuestion.question || `${initialQuestion.step.label}을(를) 선택하세요:`; // question 속성 사용
	categoryWrap.appendChild(questionDiv);

	// 옵션 버튼 추가
	const optionDiv = document.createElement('div');
	optionDiv.id = 'category-option';
	optionDiv.classList.add('non-standard-option');

	initialQuestion.options.forEach(option => {
		const button = document.createElement('button');
		button.innerText = option.label; // label로 버튼 텍스트 설정
		button.classList.add('non-standard-btn');
		button.onclick = () => {
			// ✅ 상부장(top) 선택 시 메시지 추가
			if (option.value === 'top') {
				addFinalMessage('category', '* 하부 조명 공간이 필요하신 경우 비고란에 작성 부탁드립니다.');
			}
			if (option.value != 'mirror') {
				addFinalMessage('category', '* 손잡이의 갯수, 색상에 대한 자세한 사항을 비고란에 작성 부탁드립니다.');
			}
			if (option.value === 'slide') {
				addFinalMessage('category', '* 문 추가없이 바디만인 경우 비고란에 기재 부탁드립니다.');
			}
			handleCategorySelection(option); // 전체 객체 전달
		};
		optionDiv.appendChild(button);
	});
	categoryWrap.appendChild(optionDiv);
	chatBox.appendChild(categoryWrap);
	AOS.refresh(); // AOS 초기화
}

function updateProductFlowOptions(productList) {
	const categoryKey = selectedBigSort.label === '거울' ? 'mirror' :
		selectedBigSort.label === '상부장' ? 'top' :
			selectedBigSort.label === '하부장' ? 'low' :
				selectedBigSort.label === '플랩장' ? 'flap' :
					selectedBigSort.label === '슬라이드장' ? 'slide' : null;

	if (!categoryKey) return;

	// product 단계의 옵션 업데이트
	productFlowSteps[categoryKey].forEach(step => {
		if (step.step === 'product') {
			step.options = productList.map(product => ({
				value: product.id,
				label: product.name,
				productRepImageRoad: product.productRepImageRoad
			}));
		}
	});
	// 제품 선택 단계로 이동
	updateProductOptions(categoryKey, 0);
}


function validateDoorDirectionInput(inputValue, numberOfDoors) {
	// 1. 입력값을 분리 (예: 좌-우-좌 → ['좌', '우', '좌'])
	const directions = inputValue.split('-');

	// 2. 길이가 문의 숫자와 같은지 확인
	if (directions.length !== numberOfDoors) {
		return {
			isValid: false,
			message: `문의 방향 입력 값은 정확히 ${numberOfDoors}개여야 합니다. (예: 좌-우-좌)`
		};
	}

	// 3. 각 요소가 '좌' 또는 '우'인지 확인
	const isValidDirections = directions.every(direction => direction === '좌' || direction === '우');
	if (!isValidDirections) {
		return {
			isValid: false,
			message: '문의 방향 입력 값은 "좌" 또는 "우"만 사용할 수 있습니다. (예: 좌-우-좌)'
		};
	}

	// 4. 모든 검증 통과
	return {
		isValid: true,
		message: ''
	};
}

function handleMiddleSortSelection(middleSortId) {
	selectedMiddleSort = middleSortId;

	// ✅ selectedBigSort는 객체이므로 value를 사용 (mirror/top/low/flap/slide)
	const categoryKey = selectedBigSort?.value || '';

	// currentFlow에 'product' 추가
	if (!currentFlow.includes('product')) {
		currentFlow.push('product');
	}

	// middleSort-wrap 확인 및 생성
	let middleSortWrap = document.getElementById('middleSort-wrap');
	if (!middleSortWrap) {
		middleSortWrap = document.createElement('div');
		middleSortWrap.id = 'middleSort-wrap';
		document.getElementById('chat-box').appendChild(middleSortWrap);
	}

	// 옵션 비활성화
	const optionDiv = document.getElementById(`middleSort-option`);
	optionDiv.classList.add('disabled-option');

	selectedAnswerValue['middleSort'] = selectedMiddleSort;

	const selectedMiddleSortData = preloadedData.middleSort.find(
		(middleSort) => middleSort.id === middleSortId
	);

	// renderAnswer 호출
	renderAnswer({ step: 'middleSort' }, selectedMiddleSortData.name, categoryKey);

	if (selectedMiddleSortData) {
		const productList = selectedMiddleSortData.products || [];
		updateProductFlowOptions(productList);
	} else {
		console.error('해당 2차 카테고리에 대한 데이터를 찾을 수 없습니다.');
	}
}

function renderMiddleSortQuestion(middleSortList) {
	const chatBox = document.getElementById('chat-box');
	const middleSortWrap = document.createElement('div');
	middleSortWrap.id = 'middleSort-wrap';
	middleSortWrap.classList.add('non-standard-wrap');
	middleSortWrap.setAttribute('data-aos', 'fade-in');

	const questionDiv = document.createElement('div');
	questionDiv.classList.add('non-standard-question');
	questionDiv.innerText = '시리즈를 선택 해 주세요:';
	middleSortWrap.appendChild(questionDiv);

	const optionDiv = document.createElement('div');
	optionDiv.id = 'middleSort-option';
	optionDiv.classList.add('non-standard-option');

	// ✅ 시리즈: "이름(왼쪽) + 이미지(오른쪽)" + 이미지 없으면 기본 이미지 사용
	middleSortList.forEach(series => {
		const button = document.createElement('button');
		// ✅ product-option-btn 유지 + 시리즈 전용 클래스 추가(오버라이드용)
		button.classList.add('non-standard-btn', 'product-option-btn', 'series-option-btn');

		// ✅ 이미지 먼저(왼쪽) → 텍스트(오른쪽)
		const img = document.createElement('img');
		img.src = series.seriesRepImageRoad ? series.seriesRepImageRoad : '/front/images/1.png';
		img.alt = series.name || 'series';
		button.appendChild(img);

		const span = document.createElement('span');
		span.innerHTML = (series.name || '').split(' ').join('<br>');
		button.appendChild(span);


		button.addEventListener('click', () => {
			if (isButtonClicked(button)) return;
			handleMiddleSortSelection(series.id);
		});

		optionDiv.appendChild(button);
	});

	middleSortWrap.appendChild(optionDiv);
	chatBox.appendChild(middleSortWrap);
	AOS.refresh();
}


function handleCategorySelection(category) {
	showLoader();
	selectedBigSort = category;

	// 선택한 카테고리 값에 대한 답변 렌더링
	const categoryKey = selectedBigSort === '거울' ? 'mirror' :
		selectedBigSort === '상부장' ? 'top' :
			selectedBigSort === '하부장' ? 'low' :
				selectedBigSort === '플랩장' ? 'flap' :
					selectedBigSort === '슬라이드장' ? 'slide' : '';

	renderAnswer({ step: 'category' }, category.label, categoryKey);
	selectedAnswerValue['category'] = selectedBigSort; // 1차 카테고리 저장
	const optionDiv = document.getElementById(`category-option`);
	optionDiv.classList.add('disabled-option');

	// currentFlow에 'middleSort' 추가
	if (!currentFlow.includes('middleSort')) {
		currentFlow.push('middleSort');
	}

	// AJAX 요청을 통해 데이터를 가져오고 preloadedData에 저장
	$.ajax({
		url: `/api/bigSort/${category.id}`, // bigSortId로 MiddleSort 가져오기
		method: 'GET',
		success: (middleSortList) => {
			preloadedData.middleSort = middleSortList; // 데이터를 저장
			renderMiddleSortQuestion(middleSortList); // 2차 카테고리 렌더링
			hideLoader();
		},
		error: (error) => {
			console.error('MiddleSort 조회 실패:', error);
			hideLoader();
		}
	});
}

function handleDirectInput(inputValue, categoryKey, step) {
	if (step.step === 'size') {
		const selectedProductId = selectedAnswerValue['product'];
		const selectedProductInfo = preloadedData.middleSort
			.flatMap(middleSort => middleSort.products)
			.find(product => product.id === selectedProductId);

		// sizeChangeSign 확인
		if (!selectedProductInfo.sizeChangeSign) {
			alert('이 제품은 사이즈 변경이 불가능합니다.');
			return;
		}


		// width, height, depth 값 가져오기
		const width = document.getElementById('width-input').value || selectedProductInfo.productSizes[0].productWidth;
		const height = document.getElementById('height-input').value || selectedProductInfo.productSizes[0].productHeight;
		const depth = categoryKey !== 'mirror'
			? document.getElementById('depth-input').value || selectedProductInfo.productSizes[0].productDepth
			: null;

		// selectedAnswerValue에 저장
		const sizeText = `넓이: ${width}, 높이: ${height}${categoryKey !== 'mirror' ? `, 깊이: ${depth}` : ''}`;
		selectedAnswerValue[step.step] = sizeText;

		toggleButtonUsage('modeling-btn', true);
		toggleButtonUsage('three-d-btn', true);
		if (categoryKey === 'low') {
			changeLowProcess(width); // 원하는 기능 추가
		}
	}

	// answer를 동적으로 생성
	let answerDiv = document.getElementById(`${step.step}-answer`);
	if (!answerDiv) {
		answerDiv = document.createElement('div');
		answerDiv.id = `${step.step}-answer`;
		answerDiv.classList.add('non-standard-answer'); // 디자인 클래스 추가
		answerDiv.setAttribute('data-aos', 'fade-in'); // AOS 애니메이션 적용
		document.getElementById(`${step.step}-wrap`).appendChild(answerDiv);
		// fadeIn 애니메이션 처리
		setTimeout(() => {
			answerDiv.style.opacity = '1';
		}, 10);
		// AOS 및 스크롤 처리 추가
		AOS.refresh();
	}

	// 입력한 값으로 답변을 표시
	answerDiv.innerText = `${inputValue}을(를) 입력하셨습니다.`;

	// 초기화 버튼 추가
	const resetButton = document.createElement('button');
	resetButton.innerText = '[초기화]';
	resetButton.classList.add('non-standard-btn', 'non-answer-btn'); // 디자인 클래스 추가
	resetButton.onclick = () => resetStep(step.step); // 해당 단계 초기화 처리
	answerDiv.appendChild(resetButton);

	// 현재 단계의 옵션 비활성화
	const optionDiv = document.getElementById(`${step.step}-option`);
	optionDiv.classList.add('disabled-option');

	// 다음 단계로 이동
	const nextStepKey = step.next;
	let nextStepIndex;

	const nextStep = typeof nextStepKey === 'function' ? nextStepKey(product) : nextStepKey;
	nextStepIndex = productFlowSteps[categoryKey].findIndex(s => s.step === nextStep);
	currentFlow.push(nextStep);

	// 다음 단계가 있으면 그 단계의 옵션을 업데이트
	if (nextStepIndex >= 0) {
		updateProductOptions(categoryKey, nextStepIndex); // 다음 단계로 진행
	} else {
		// 마지막 단계 처리
		renderAnswer({ step: 'final' }, ''); // final 단계 처리
	}
}

function updateFlowAfterDoorNotAddForTop() {

	if (!realFlow || realFlow.length === 0) {
		console.warn('❌ realFlow가 비어 있음');
		return;
	}

	const doorStep = realFlow.find(step => step.step === 'door');
	const handleIndex = realFlow.findIndex(step => step.step === 'handle');

	if (!doorStep) {
		console.warn('❌ door 스텝이 없음');
		return;
	}

	if (handleIndex === -1) {
		console.warn('❌ handle 스텝이 없음');
		return;
	}

	// handle 이후에서 'handle' 이 이름에 포함되지 않은 첫 스텝 찾기
	const nextValidStep = realFlow
		.slice(handleIndex + 1)
		.find(step => !step.step.includes('handle'));

	const nextStepName = nextValidStep ? nextValidStep.step : 'final';

	// ✅ door 스텝의 next 값을 덮어쓰기
	doorStep.next = () => nextStepName;
}

function updateFlowAfterDoorSelectionForLow(realFlow, optionValue) {
	const doorStep = realFlow.find(s => s.step === 'door');
	const formofwash = selectedAnswerValue.formofwash;
	const form = selectedAnswerValue.form;
	const middleSort = selectedAnswerValue.middleSort;

	if (!realFlow || realFlow.length === 0) {
		console.warn('❌ realFlow가 존재하지 않거나 비어 있습니다.');
		return;
	}
	// 🔍 1. doorStep.next 가 'add'일 경우 formofdoor_other 를 가리키는지 확인
	// ✅ doorStep.next('add') === 'formofdoor_other' 일 때만 실행
	if (optionValue === 'add' && typeof doorStep?.next === 'function') {
		const nextKey = doorStep.next('add');

		if (nextKey === 'formofdoor_other') {
			try {
				const sizeText = selectedAnswerValue['size']; // ex: "넓이: 900, 높이: 600, 깊이: 400"
				const widthMatch = sizeText.match(/넓이:\s*(\d+)/);

				if (widthMatch && widthMatch[1]) {
					const width = parseInt(widthMatch[1], 10);
					determineDoorType(width);
				} else {
					console.warn('❗ 넓이 값을 sizeText에서 찾을 수 없습니다:', sizeText);
				}
			} catch (err) {
				console.error('❌ 넓이 추출 중 오류 발생:', err);
			}
		}
	}
	const getNextStepAfter = (stepName) => {
		const idx = realFlow.findIndex(s => s.step === stepName);
		return idx !== -1 && realFlow[idx + 1] ? realFlow[idx + 1].step : 'final';
	};

	const fallbackStep = realFlow.some(s => s.step === 'handle') ? 'handle' : 'board';
	if (optionValue === 'not_add') {
		// ✅ handle 앞 단계의 next를 board로 설정 (있을 때만)
		const handleIndex = realFlow.findIndex(step => step.step === 'handle');
		if (handleIndex > 0) {
			const prevStep = realFlow[handleIndex - 1];
			prevStep.next = 'board';
		}

		const doorStep = realFlow.find(s => s.step === 'door');
		if (formofwash === 'body') {
			if (form === 'leg') {
				if (doorStep) {
					doorStep.next = 'board';
				}
			} else if (form === 'notleg') {
				const nextStepName = getNextStepAfter('directionofboard');
				if (doorStep) {
					doorStep.next = (selectedOption) =>
						selectedOption === 'add' ? 'CHANGED_BY_SERIES' : nextStepName;
				}
			}
		} else if (!formofwash || formofwash !== 'body' || middleSort === 12) {
			const holeStep = realFlow.find(s => s.step === 'hole');
			if (form === 'leg') {
				if (holeStep) {
					holeStep.next = 'board';
				}
			} else if (form === 'notleg') {
				const nextStepName = getNextStepAfter('directionofboard');
				if (holeStep) {
					holeStep.next = nextStepName;
				}
			}
		}
	} else if (optionValue === 'add') {
		if (formofwash === 'body') {
			if (form === 'leg') {
				realFlow.forEach(stepObj => {
					if (typeof stepObj.next === 'string' && stepObj.next === 'maguri') {
						stepObj.next = fallbackStep;
					} else if (typeof stepObj.next === 'function') {
						const originalFn = stepObj.next;
						stepObj.next = (selectedOption) => {
							const result = originalFn(selectedOption);
							return result === 'maguri' ? fallbackStep : result;
						};
					}
				});
			} else if (form === 'notleg') {
				const nextStepName = getNextStepAfter('directionofboard');
				realFlow.forEach(stepObj => {
					if (typeof stepObj.next === 'string' && stepObj.next === 'maguri') {
						stepObj.next = nextStepName;
					} else if (typeof stepObj.next === 'function') {
						const originalFn = stepObj.next;
						stepObj.next = (selectedOption) => {
							const result = originalFn(selectedOption);
							return result === 'maguri' ? nextStepName : result;
						};
					}
				});
			}
		} else if (!formofwash || formofwash !== 'body' || middleSort === 12) {
			if (form === 'notleg') {
				const nextStepName = getNextStepAfter('directionofboard');
				realFlow.forEach(stepObj => {
					if (typeof stepObj.next === 'string' && stepObj.next === 'board') {
						stepObj.next = nextStepName;
					} else if (typeof stepObj.next === 'function') {
						const originalFn = stepObj.next;
						stepObj.next = (selectedOption) => {
							const result = originalFn(selectedOption);
							return result === 'board' ? nextStepName : result;
						};
					}
				});
			}
		}
	}
}

function updateProductOptions(categoryKey, stepIndex) {

	return new Promise((resolve, reject) => {
		const flow = realFlow.length > 0 ? realFlow : productFlowSteps[categoryKey]; // realFlow 우선
		const step = flow[stepIndex];
		if (!step) {
			reject('Invalid step provided.');
			return;
		}

		// 단계별 wrap 생성
		const stepWrap = document.createElement('div');
		stepWrap.id = `${step.step}-wrap`;
		stepWrap.classList.add('non-standard-wrap');
		stepWrap.style.opacity = '0'; // 초기 상태에서 투명하게 설정
		stepWrap.setAttribute('data-aos', 'fade-in'); // AOS 애니메이션 적용

		// 질문 추가
		const questionDiv = document.createElement('div');
		questionDiv.id = `${step.step}-question`;
		questionDiv.classList.add('non-standard-question');
		questionDiv.innerText = step.question || `${step.label}을(를) 선택하세요:`;
		stepWrap.appendChild(questionDiv);

		// 옵션 추가 (옵션을 동적으로 처리)
		const optionDiv = document.createElement('div');
		optionDiv.id = `${step.step}-option`;
		optionDiv.classList.add('non-standard-option');

		const selectedProductId = selectedAnswerValue['product'];
		const selectedProductInfo = preloadedData.middleSort
			.flatMap(middleSort => middleSort.products)
			.find(product => product.id === selectedProductId);

		if (step.step === 'form' && selectedAnswerValue.category.value === 'low') {
			step.options.forEach(option => {
				const button = document.createElement('button');
				button.innerText = option.label;
				button.classList.add('non-standard-btn');

				// ✅ 기존 if 문 유지 + 추가 로직 포함
				button.addEventListener('click', () => {
					// ✅ 조건이 만족되면 assignModifiedNextValues 실행
					if (isButtonClicked(button)) return;
					handleProductSelection(option.value, categoryKey, step);
					assignModifiedNextValuesToCurrentFlow(realFlow);
					resolve();
				});

				optionDiv.appendChild(button);
			});
		}
		else if (step.step === 'size') {
			// sizeChangeSign 체크 (추가)
			if (selectedProductInfo.sizeChangeSign) {

				// 제한값 및 기본값 설정 (추가)
				const limits = {
					widthMin: selectedProductInfo.widthMinLimit,
					widthMax: selectedProductInfo.widthMaxLimit,
					heightMin: selectedProductInfo.heightMinLimit,
					heightMax: selectedProductInfo.heightMaxLimit,
					depthMin: selectedProductInfo.depthMinLimit,
					depthMax: selectedProductInfo.depthMaxLimit,
				};

				// 기본 사이즈를 새로운 `basicWidth`, `basicHeight`, `basicDepth` 필드에서 가져옴
				const defaultSize = {
					width: selectedProductInfo.basicWidth,
					height: selectedProductInfo.basicHeight,
					depth: selectedProductInfo.basicDepth
				};

				// 거울(mirror) 카테고리는 width, height만 사용
				const fields = categoryKey === 'mirror' ? ['width', 'height'] : ['width', 'height', 'depth'];

				fields.forEach(field => {
					const label = document.createElement('label');

					const span = document.createElement('span');
					span.innerText = `${field.charAt(0).toUpperCase() + field.slice(1)}: `;
					span.classList.add('size-span');

					const input = document.createElement('input');
					input.type = 'number';
					input.id = `${field}-input`;
					input.classList.add('non-standard-input');

					// 제한값 설정
					if (limits[`${field}Min`] !== null) input.min = limits[`${field}Min`];
					if (limits[`${field}Max`] !== null) input.max = limits[`${field}Max`];

					// 기본값을 `basicWidth`, `basicHeight`, `basicDepth`에서 가져옴
					input.value = defaultSize[field];

					// 제한값이 0 또는 null이면 readonly 처리
					if (limits[`${field}Min`] === 0 || limits[`${field}Max`] === 0 ||
						limits[`${field}Min`] === null || limits[`${field}Max`] === null) {
						input.readOnly = true;
					}

					// 값 변경 이벤트 (최소/최대 값 검토 + A/S 불가능 경고 추가)
					input.addEventListener('change', () => {

						const minValue = parseInt(input.min);
						const maxValue = parseInt(input.max);
						const value = parseInt(input.value);

						if (value < minValue) {
							input.value = minValue;
							alert(`${field.charAt(0).toUpperCase() + field.slice(1)} 값은 최소 ${minValue} 이상이어야 합니다.`);
						} else if (value > maxValue) {
							input.value = maxValue;
							alert(`${field.charAt(0).toUpperCase() + field.slice(1)} 값은 최대 ${maxValue} 이하이어야 합니다.`);
						}

					});
					label.appendChild(span);
					label.appendChild(input);
					optionDiv.appendChild(label);
				});

				// 확인 버튼 추가 (기존 코드 유지)
				const confirmButton = document.createElement('button');
				confirmButton.innerText = '확인';
				confirmButton.classList.add('non-standard-btn', 'confirm');
				confirmButton.addEventListener('click', () => {
					if (isButtonClicked(confirmButton)) return;

					const width = parseInt(document.getElementById('width-input').value);
					const height = parseInt(document.getElementById('height-input').value);
					const depth = categoryKey === 'mirror' ? null : parseInt(document.getElementById('depth-input').value);

					if (!width || !height || (categoryKey !== 'mirror' && !depth)) {
						alert('모든 필드를 입력하세요.');
						resetButtonClickState(confirmButton); // ✅ 추가
						return;
					}

					// ✅ 클릭 시 검증 추가
					if (selectedProductInfo.sizeRatioSign && width !== height) {
						alert('이 제품은 원형 형태이므로, 넓이와 높이는 반드시 같아야 합니다. (1:1 비율)');
						resetButtonClickState(confirmButton); // ✅ 추가
						return;
					}
					if (categoryKey === 'top' && (width >= 1800 || height >= 1000)) {
						alert('넓이 1,800(mm) 이상 또는 높이 1,000(mm) 이상인 경우 A/S가 불가능 합니다.');
						resetButtonClickState(confirmButton); // ✅ 추가
					}
					if (categoryKey === 'slide' && (width >= 1800 || height >= 1000)) {
						alert('넓이 1,800(mm) 이상 또는 높이 1,000(mm) 이상인 경우 A/S가 불가능 합니다.');
						resetButtonClickState(confirmButton); // ✅ 추가
					}
					if (categoryKey === 'flap' && (width >= 1500 || height >= 600)) {
						alert('1도어 기준 넓이 1,500(mm) 이상 또는 높이 600(mm) 이상인 경우 A/S가 불가능 합니다.');
						resetButtonClickState(confirmButton); // ✅ 추가
					}

					// 정상 처리
					if (categoryKey === 'top' || categoryKey === 'low') {
						determineNumberOfOptions(width);
					}
					if (categoryKey === 'low') {
						determineWashstandOptions(width);
						determineDoorType(width);
					}
					const sizeText = `넓이: ${width}, 높이: ${height}${categoryKey !== 'mirror' ? `, 깊이: ${depth}` : ''}`;
					handleDirectInput(sizeText, categoryKey, step);
					resolve();
				});
				optionDiv.appendChild(confirmButton);
			}
		} else if (
			step.step === 'door' && selectedAnswerValue.category.value === 'top'
		) {
			step.options.forEach(option => {

				const button = document.createElement('button');
				button.innerText = option.label;
				button.classList.add('non-standard-btn');

				// 클릭 이벤트: 기존 기능 + 콘솔 출력 추가
				button.addEventListener('click', () => {
					if (isButtonClicked(button)) return;
					if (option.value === 'not_add') {
						updateFlowAfterDoorNotAddForTop();
					}
					// 기존 선택 처리
					handleProductSelection(option.value, categoryKey, step);
					resolve();
				});

				optionDiv.appendChild(button);
			});
		}
		// 기존 버튼 렌더링 내부 호출 위치:
		else if (
			step.step === 'door' && selectedAnswerValue.category.value === 'low'
		) {
			step.options.forEach(option => {
				const button = document.createElement('button');
				button.innerText = option.label;
				button.classList.add('non-standard-btn');

				button.addEventListener('click', () => {
					if (isButtonClicked(button)) return;
					updateFlowAfterDoorSelectionForLow(realFlow, option.value);

					const updatedDoorStep = realFlow.find(s => s.step === 'door');
					handleProductSelection(option.value, categoryKey, updatedDoorStep);

					resolve();
				});

				optionDiv.appendChild(button);
			});
		}
		else if ((step.step === 'numberofdoor' || step.step === 'numberofdrawer') && numberOfOption.length > 0) {
			numberOfOption.forEach(option => {
				const button = document.createElement('button');
				button.innerText = `${option}개`;
				button.classList.add('non-standard-btn');
				button.addEventListener('click', () => {
					if (isButtonClicked(button)) return;
					handleNumberOfDoorSelection(option, categoryKey);
					handleProductSelection(option, categoryKey, step);
					resolve();
				});
				optionDiv.appendChild(button);
			});
		} else if (step.step === 'sizeofmaguri' && selectedAnswerValue.category.value === 'low') {
			// label과 input 필드 추가
			const label = document.createElement('label');
			label.innerHTML = '마구리 사이즈: ';

			const input = document.createElement('input');
			input.type = 'number';
			input.id = 'sizeofmaguri-input';
			input.classList.add('non-standard-input');
			input.placeholder = '1 ~ 250';
			input.min = 1;
			input.max = 250;
			input.required = true;

			// 확인 버튼 추가
			const confirmButton = document.createElement('button');
			confirmButton.innerText = '확인';
			confirmButton.classList.add('non-standard-btn', 'confirm');

			confirmButton.addEventListener('click', () => {
				if (isButtonClicked(confirmButton)) return;
				const maguriSize = parseInt(input.value, 10);

				if (isNaN(maguriSize) || maguriSize < 1 || maguriSize > 250) {
					resetButtonClickState(confirmButton);
					alert('마구리 사이즈를 입력해 주세요.');
					return;
				}

				handleProductSelection(maguriSize, categoryKey, step);
			});

			// label과 input을 함께 추가
			label.appendChild(input);
			optionDiv.appendChild(label);
			optionDiv.appendChild(confirmButton);
		} else if (step.step === 'formofdoor_other' && selectedAnswerValue.category.value === 'low') {
			step.options.forEach(option => {
				const button = document.createElement('button');
				button.innerText = option.label;
				button.classList.add('non-standard-btn');

				button.addEventListener('click', () => {
					if (isButtonClicked(button)) return;
					handleProductSelection(option.value, categoryKey, step);
					// 선택 후 lowDoorDirectionPlaceholder 업데이트
					lowDoorDirectionPlaceholder = getLowDoorDirectionPlaceholder();
					if (option.value === 'drawer') {
						addFinalMessage('formofdoor_other', '* 서랍의 갯수, 위치에 대한 자세한 설명을 비고란에 작성 부탁드립니다.');
					} else if (option.value === 'mixed') {
						addFinalMessage('formofdoor_other', '* 비고에 문에 대한 자세한 설명을 입력 및 도면 첨부 부탁드립니다.');
					}
				});
				optionDiv.appendChild(button);
			});
		}
		else if (step.step === 'doorDirection' && selectedAnswerValue.category.value === 'low') {
			// placeholder 업데이트
			lowDoorDirectionPlaceholder = getLowDoorDirectionPlaceholder();

			// label과 input 필드 추가
			const label = document.createElement('label');
			label.innerHTML = '문의 방향: ';

			const input = document.createElement('input');
			input.type = 'text';
			input.id = 'doorDirection-input';
			input.classList.add('non-standard-input');
			input.placeholder = lowDoorDirectionPlaceholder;

			// 확인 버튼 추가
			const confirmButton = document.createElement('button');
			confirmButton.innerText = '확인';
			confirmButton.classList.add('non-standard-btn', 'confirm');

			confirmButton.addEventListener('click', () => {
				if (isButtonClicked(confirmButton)) return;

				const doorDirection = input.value.trim();

				if (!doorDirection) {
					resetButtonClickState(confirmButton);
					alert('경첩 방향을 입력해 주세요.');
					return;
				}
				handleProductSelection(doorDirection, categoryKey, step);
			});

			// label과 input을 함께 추가
			label.appendChild(input);
			optionDiv.appendChild(label);
			optionDiv.appendChild(confirmButton);
		}
		else if (step.step === 'numberofwash' && washstandOptions.length > 0) {
			washstandOptions.forEach(option => {
				const button = document.createElement('button');
				button.innerText = `${option}개`;
				button.classList.add('non-standard-btn');
				button.addEventListener('click', () => {
					if (isButtonClicked(button)) return;
					handleProductSelection(option, categoryKey, step);
					resolve();
				});
				optionDiv.appendChild(button);
			});
		} else if (step.step === 'positionofwash') {
			const numberOfWash = selectedAnswerValue['numberofwash']; // 사용자가 선택한 세면대 개수
			const placeholderText = `${numberOfWash}개의 세면대 위치를 입력 해 주세요.`; // placeholder 설정

			// 🔹 label 생성
			const label = document.createElement('label');
			label.innerHTML = '세면대 위치: ';

			// 🔹 input 생성
			const input = document.createElement('input');
			input.type = 'text';
			input.id = 'positionofwash-input';
			input.classList.add('non-standard-input');
			input.placeholder = placeholderText; // placeholder 설정

			// 🔹 확인 버튼 생성
			const confirmButton = document.createElement('button');
			confirmButton.innerText = '확인';
			confirmButton.classList.add('non-standard-btn', 'confirm');

			confirmButton.addEventListener('click', () => {
				if (isButtonClicked(confirmButton)) return;
				const inputValue = input.value.trim();
				if (!inputValue) {
					resetButtonClickState(confirmButton);
					alert('세면대 위치를 입력 해 주세요.');
					return;
				}
				handleProductSelection(inputValue, categoryKey, step);
			});

			// label에 input 추가
			label.appendChild(input);
			optionDiv.appendChild(label);
			optionDiv.appendChild(confirmButton);
		} else if (step.step === 'doorDirection' && categoryKey === 'top') {
			const numberOfDoors = selectedAnswerValue['numberofdoor']; // 선택한 문의 수 가져오기

			// label과 input 필드 추가
			const label = document.createElement('label');
			label.innerHTML = '경첩 방향: ';

			const directionInput = document.createElement('input');
			directionInput.type = 'text';
			directionInput.id = 'door-direction-input';
			directionInput.classList.add('non-standard-input'); // 디자인 클래스 추가
			directionInput.required = true;
			directionInput.placeholder = `경첩 방향을 입력 해 주세요 (예: 좌-우-좌, 문의 수: ${numberOfDoors})`;

			// 입력 값 검증
			directionInput.addEventListener('change', () => {
				const validationResult = validateDoorDirectionInput(directionInput.value.trim(), numberOfDoors);

				if (!validationResult.isValid) {
					alert(validationResult.message); // 검증 실패 메시지 출력
					directionInput.value = ''; // 올바르지 않은 입력일 경우 초기화
				}
			});

			// 확인 버튼 추가
			const confirmButton = document.createElement('button');
			confirmButton.innerText = '확인';
			confirmButton.classList.add('non-standard-btn', 'confirm');
			confirmButton.addEventListener('click', () => {
				if (isButtonClicked(confirmButton)) return;
				const directionValue = directionInput.value.trim();

				if (!directionValue) {
					resetButtonClickState(confirmButton);
					alert('경첩 방향을 입력 해 주세요.');
					return;
				}

				// 최종 검증
				const validationResult = validateDoorDirectionInput(directionValue, numberOfDoors);
				if (!validationResult.isValid) {
					resetButtonClickState(confirmButton);
					alert(validationResult.message); // 검증 실패 메시지 출력
					return;
				}

				handleProductSelection(directionValue, categoryKey, step);
				resolve();
			});

			// label과 input을 함께 추가
			label.appendChild(directionInput);
			optionDiv.appendChild(label);
			optionDiv.appendChild(confirmButton);
		} else if (step.step === 'doorRatio' && categoryKey === 'flap') {
			// 첫 번째 input 필드
			const label1 = document.createElement('label');
			const span1 = document.createElement('span');
			span1.classList.add('size-span');
			span1.innerText = '좌측문 비율: ';
			const input1 = document.createElement('input');
			input1.type = 'number';
			input1.id = 'door-ratio-input-1';
			input1.classList.add('non-standard-input');
			input1.placeholder = '좌측문 비율';
			input1.min = 1;
			input1.required = true;
			label1.appendChild(span1);
			label1.appendChild(input1);

			// 두 번째 input 필드
			const label2 = document.createElement('label');
			const span2 = document.createElement('span');
			span2.classList.add('size-span');
			span2.innerText = '우측문 비율: ';
			const input2 = document.createElement('input');
			input2.type = 'number';
			input2.id = 'door-ratio-input-2';
			input2.classList.add('non-standard-input');
			input2.placeholder = '우측문 비율';
			input2.min = 1;
			input2.required = true;
			label2.appendChild(span2);
			label2.appendChild(input2);

			// 확인 버튼
			const confirmButton = document.createElement('button');
			confirmButton.innerText = '확인';
			confirmButton.classList.add('non-standard-btn', 'confirm');

			// 확인 버튼 클릭 시 검증 로직
			confirmButton.addEventListener('click', async () => {
				if (isButtonClicked(confirmButton)) return;
				const value1 = parseInt(input1.value, 10);
				const value2 = parseInt(input2.value, 10);

				// 유효성 검사: 입력 값이 숫자가 아니거나 0 이하일 때
				if (isNaN(value1) || isNaN(value2) || value1 <= 0 || value2 <= 0) {
					resetButtonClickState(confirmButton);
					alert('모든 비율 값을 올바르게 입력하세요.');
					input1.value = '';
					input2.value = '';
					return;
				}

				try {
					// size에서 width 값 가져오기
					const sizeValue = selectedAnswerValue['size'];
					let width, height, depth;
					if (typeof sizeValue === 'string' && sizeValue.includes('넓이')) {
						[width, height, depth] = parseSizeText(sizeValue);
					} else {
						size = selectedProductInfo.productSizes.find(size => size.id === sizeValue);
						width = size.productWidth;
					}
					// width 값이 유효한지 검사
					if (!width) {
						resetButtonClickState(confirmButton);
						alert('사이즈 데이터에서 넓이 값을 가져오지 못했습니다.');
						return;
					}

					// 입력된 값의 합이 width와 동일한지 검증
					if (value1 + value2 !== parseInt(width, 10)) {
						resetButtonClickState(confirmButton);
						alert(`입력한 비율의 합이 ${width}와 일치해야 합니다.`);
						input1.value = '';
						input2.value = '';
						return;
					}

					const smaller = Math.min(value1, value2);
					if (smaller > 500) {
						alert('여닫이문을 500 이상으로 제작시 무상 AS는 불가능합니다. 문을 2도어 여닫이 문으로 변경 원하는 경우에 마지막 단계의 비고란에 작성 부탁드립니다.');
					}

					// 검증 통과 시 다음 단계로 이동
					const ratioText = `${value1}:${value2}`;
					handleProductSelection(ratioText, categoryKey, step);
				} catch (error) {
					console.error("비율 검증 중 오류 발생:", error);
					alert('비율 검증 중 오류가 발생했습니다.');
				}
			});

			// label, input, 버튼을 추가
			optionDiv.appendChild(label1);
			optionDiv.appendChild(label2);
			optionDiv.appendChild(confirmButton);
		} else if (step.step === 'product') {
			// product 단계에 이미지를 추가하는 부분
			step.options.forEach(option => {
				const button = document.createElement('button');
				button.classList.add('non-standard-btn', 'product-option-btn');

				// 이미지 추가
				if (option.productRepImageRoad) {
					const img = document.createElement('img');
					img.src = option.productRepImageRoad;
					img.alt = option.label;
					button.appendChild(img);
				}

				// 텍스트 추가
				const span = document.createElement('span');
				span.innerHTML = option.label.split(' ').join('<br>');
				button.appendChild(span);

				// 클릭 이벤트
				button.addEventListener('click', () => {
					if (isButtonClicked(button)) return;
					handleProductSelection(option.value, categoryKey, step);
					resolve();
				});
				optionDiv.appendChild(button);
			});
		} else {
			step.options.forEach(option => {
				const button = document.createElement('button');
				button.innerText = option.label;
				button.classList.add('non-standard-btn');
				button.addEventListener('click', () => {
					if (isButtonClicked(button)) return;
					handleProductSelection(option.value, categoryKey, step);
					resolve();
				});
				optionDiv.appendChild(button);
			});
		}

		stepWrap.appendChild(optionDiv);
		document.getElementById('chat-box').appendChild(stepWrap);

		setTimeout(() => {
			stepWrap.style.opacity = '1';
			AOS.refresh();
			scrollIfNeeded(stepWrap);
		}, 10);
	});
}
function waitForElement(selector, timeout = 3000) {
	return new Promise((resolve, reject) => {
		const startTime = Date.now();

		const interval = setInterval(() => {
			const element = document.getElementById(selector);
			if (element) {
				clearInterval(interval);
				resolve(element);
			} else if (Date.now() - startTime > timeout) {
				clearInterval(interval);
				reject(new Error(`Element ${selector} not found within timeout`));
			}
		}, 200); // 100ms 간격으로 체크
	});
}

function renderAnswer(step, product, categoryKey = '') {
	let answerDiv = document.getElementById(`${step.step}-answer`);

	// final이 아닌 단계의 answer 처리
	if (step.step !== 'final') {
		if (!answerDiv) {
			answerDiv = document.createElement('div');
			answerDiv.id = `${step.step}-answer`;
			answerDiv.classList.add('non-standard-answer');
			answerDiv.style.opacity = '0'; // 초기 상태에서 투명하게 설정
			answerDiv.setAttribute('data-aos', 'fade-in'); // AOS 애니메이션 적용

			// 요소가 DOM에 추가될 때까지 기다림
			waitForElement(`${step.step}-wrap`)
				.then((wrapElement) => {
					wrapElement.appendChild(answerDiv);
				})
				.catch((error) => {
					console.error(error);
				});
		}

		const displayValue = getLabelByValue(step, product);
		answerDiv.innerText = `${displayValue}을(를) 선택하셨습니다.`;
		// 초기화 버튼 추가
		const resetButton = document.createElement('button');
		resetButton.innerText = '초기화';
		resetButton.classList.add('non-standard-btn', 'non-answer-btn');
		resetButton.onclick = () => resetStep(step.step); // 해당 단계 초기화 처리
		answerDiv.appendChild(resetButton);

		// fadeIn 애니메이션 처리
		setTimeout(() => {
			answerDiv.style.opacity = '1';
		}, 10);

		// AOS 및 스크롤 처리 추가
		AOS.refresh();
		scrollIfNeeded(answerDiv);  // 스크롤 처리

	} else {
		console.log(selectedAnswerValue);
		// final 단계 처리
		const finalWrap = document.createElement('div');
		finalWrap.id = 'final-wrap';
		finalWrap.classList.add('non-standard-answer');
		finalWrap.style.opacity = '0'; // 초기 상태에서 투명하게 설정

		// ✅ 1. 안내 메시지 <p> 출력
		if (finalMessages.length > 0) {
			const messageContainer = document.createElement('div');
			messageContainer.classList.add('final-message-container'); // 스타일링용 클래스

			finalMessages.forEach(({ step, message }) => {
				const p = document.createElement('p');
				p.classList.add('final-message-item');
				p.innerText = message;
				messageContainer.appendChild(p);
			});

			finalWrap.appendChild(messageContainer);
		}

		// textarea
		const additionalInfo = document.createElement('textarea');
		additionalInfo.id = 'final-additional-info'; // ✅ ID 추가
		additionalInfo.placeholder = '추가 정보 입력';
		additionalInfo.classList.add('non-standard-textarea');
		finalWrap.appendChild(additionalInfo);

		// file input
		const fileUpload = document.createElement('input');
		fileUpload.id = 'final-upload'; // ✅ ID 추가
		fileUpload.type = 'file';
		fileUpload.accept = 'image/*'; // ✅ 이미지 전용
		fileUpload.multiple = true;    // ✅ 다중 업로드
		fileUpload.classList.add('non-standard-file-upload');
		finalWrap.appendChild(fileUpload);

		// 업로드된 이미지 미리보기 리스트
		const imagePreviewList = document.createElement('div');
		imagePreviewList.id = 'upload-preview-list';
		imagePreviewList.classList.add('preview-list');
		finalWrap.appendChild(imagePreviewList);

		// 업로드 이벤트 핸들링
		fileUpload.addEventListener('change', (e) => {
			const files = Array.from(e.target.files);
			imagePreviewList.innerHTML = ''; // 초기화

			files.forEach((file, index) => {
				if (!file.type.startsWith('image/')) return;

				const reader = new FileReader();
				reader.onload = function(event) {
					const previewItem = document.createElement('div');
					previewItem.classList.add('preview-item');

					const img = document.createElement('img');
					img.src = event.target.result;

					const removeBtn = document.createElement('button');
					removeBtn.innerText = '✕';
					removeBtn.classList.add('remove-btn');
					removeBtn.onclick = () => {
						// file input에서 해당 파일 제거
						const dt = new DataTransfer();
						files.forEach((f, i) => {
							if (i !== index) dt.items.add(f);
						});
						fileUpload.files = dt.files;
						fileUpload.dispatchEvent(new Event('change'));
					};

					previewItem.appendChild(img);
					previewItem.appendChild(removeBtn);
					imagePreviewList.appendChild(previewItem);
				};
				reader.readAsDataURL(file);
			});
		});

		// ✅ 4. 메시지
		const finalMessage = document.createElement('span');
		finalMessage.innerText = '선택이 완료되었습니다.';
		finalWrap.appendChild(finalMessage);

		// ✅ 5. 수량 입력
		const quantityRow = document.createElement('div');
		quantityRow.classList.add('quantity-row');

		const quantityLabel = document.createElement('label');
		const quantitySpan = document.createElement('span');
		quantitySpan.innerText = '수량: ';
		quantitySpan.classList.add('size-span');
		quantityLabel.appendChild(quantitySpan);

		const quantityInput = document.createElement('input');
		quantityInput.type = 'number';
		quantityInput.id = 'final-quantity';
		quantityInput.value = 1;
		quantityInput.classList.add('non-standard-input');
		quantityInput.style.flex = '1'; // JS에서 꽉 차게
		quantityLabel.appendChild(quantityInput);

		quantityRow.appendChild(quantityLabel);

		const buttonRow = document.createElement('div');
		buttonRow.classList.add('button-row');

		// ✅ 6. 장바구니 버튼
		const cartButton = document.createElement('button');
		cartButton.id = 'cart-btn';
		cartButton.innerText = '장바구니';
		cartButton.classList.add('non-standard-btn', 'non-answer-btn');
		cartButton.disabled = true;
		cartButton.addEventListener('click', () => {
			if (confirm('장바구니에 담으시겠습니까?')) {
				addToCart();

			}
		});

		// ✅ 7. 발주하기 버튼
		const orderButton = document.createElement('button');
		orderButton.id = 'order-btn';
		orderButton.innerText = '발주하기';
		orderButton.classList.add('non-standard-btn', 'non-answer-btn');
		orderButton.disabled = true;
		orderButton.addEventListener('click', () => {
			if (confirm('발주 하시겠습니까?')) {
				addToOrder();
			}
		});

		// ✅ 8. 가격계산 버튼
		const calcButton = document.createElement('button');
		calcButton.id = 'calculate-price-btn';
		calcButton.innerText = '가격계산';
		calcButton.classList.add('non-standard-btn', 'non-answer-btn');


		calcButton.addEventListener('click', () => {
			if (isButtonClicked(calcButton)) return;
			calcButton.innerText = '계산 중...';
			showPreloader(); // ✅ 로더 표시
			fetch('/calculate', {
				method: 'POST',
				headers: {
					'Content-Type': 'application/json'
				},
				body: JSON.stringify(selectedAnswerValue)
			})
				.then(res => res.json())
				.then(data => {
					// 기존 영수증 제거
					const existingReceipt = document.getElementById('receipt');
					if (existingReceipt) existingReceipt.remove();

					// ✅ 영수증 div 생성
					const receiptDiv = document.createElement('div');
					receiptDiv.id = 'receipt';
					receiptDiv.classList.add('receipt-style');

					// ✅ 사유 리스트 처리
					const reasonsHtml = (data.reasons || [])
						.map(reason => `<p>📌 ${reason}</p>`)
						.join("");

					// ✅ 내용 추가
					receiptDiv.innerHTML = `
				<h4>📄 가격 계산서 - 제품 1개당 가격</h4>
				<p><strong>메인 가격:</strong> ${data.mainPrice.toLocaleString()}원</p>
				<p><strong>변동 가격:</strong> ${data.variablePrice.toLocaleString()}원</p>
				<hr>
				${reasonsHtml}
			`;

					// 결과 삽입
					finalWrap.appendChild(receiptDiv);

					setTimeout(() => {
						finalWrap.scrollIntoView({ behavior: 'smooth', block: 'end' });
					}, 300);
					calculatedMainPrice = data.mainPrice;
					// 버튼 활성화
					cartButton.disabled = false;
					orderButton.disabled = false;
				})
				.catch(err => {
					console.error('가격 계산 실패:', err);
					alert('가격 계산에 실패했습니다. 다시 시도해주세요.');
				}).finally(() => {
					resetButtonClickState(calcButton);
					calcButton.innerText = '가격계산';
					hidePreloader(); // ✅ 로더 숨김
				});
		});

		buttonRow.appendChild(cartButton);
		buttonRow.appendChild(orderButton);
		buttonRow.appendChild(calcButton);
		finalWrap.appendChild(quantityRow);
		finalWrap.appendChild(buttonRow);
		// ✅ 9. DOM에 삽입
		const lastStep = currentFlow[currentFlow.length - 2]; // 마지막 이전 단계
		const lastStepWrap = document.getElementById(`${lastStep}-wrap`);
		if (lastStepWrap) {
			lastStepWrap.insertAdjacentElement('afterend', finalWrap);
		} else if (answerDiv) {
			answerDiv.appendChild(finalWrap);
		}
		// ✅ star-btn 버튼 활성화 (3D/도면 버튼처럼 notUsed 제거)
		toggleButtonUsage('star-btn', true);

		// ✅ 9. 애니메이션 및 스크롤
		setTimeout(() => {
			finalWrap.style.opacity = '1';
		}, 10);
		AOS.refresh();
		setTimeout(() => {
			scrollIfNeeded(finalWrap);
		}, 200);
	}
}

function getLabelByValue(step, value) {
	const options = step.options || [];
	const selectedOption = options.find(option => option.value.toString() === value.toString());
	return selectedOption ? selectedOption.label : value;
}

function handleProductSelection(product, categoryKey, step) {
	if (categoryKey === 'flap' && step.step === 'product') {
		let productId = product;
		const selectedProductInfo = preloadedData.middleSort
			.flatMap(middleSort => middleSort.products)
			.find(product => product.id === productId);

		if (selectedProductInfo.doorRatioSign) {
			flapProductSelection = 'complex';
		} else {
			flapProductSelection = 'notcomplex';
		}
	}

	selectedAnswerValue[step.step] = product;
	renderAnswer(step, product, categoryKey);

	waitForElement(`${step.step}-option`)
		.then((optionDiv) => {
			optionDiv.classList.add('disabled-option');
			// 스크롤 기능 추가
			scrollIfNeeded(optionDiv);
		})
		.catch((error) => {
			console.error(`Element ${step.step}-option not found:`, error);
		});

	if (step.step === 'size') {
		toggleButtonUsage('modeling-btn', true); // modeling-btn 활성화
		toggleButtonUsage('three-d-btn', true);
		if (categoryKey === 'low') {
			const selectedMiddleSort = preloadedData.middleSort.find(
				middleSort => middleSort.id === selectedAnswerValue['middleSort']
			);

			const selectedProduct = selectedMiddleSort.products.find(p => p.id === selectedAnswerValue['product']);
			if (!selectedProduct) {
				console.error("선택한 product 데이터를 찾을 수 없습니다.");
				return;
			}
			const productSize = selectedProduct.productSizes.find(size => size.id === selectedAnswerValue['size']);
			const width = productSize.productWidth;
			changeLowProcess(width);
		}
	}

	if (step.step === 'product') {

		// preloadedData에서 product 정보를 가져오기
		const selectedMiddleSort = preloadedData.middleSort.find(
			middleSort => middleSort.id === selectedAnswerValue['middleSort']
		);
		if (!selectedMiddleSort) {
			console.error("middleSort 데이터가 없습니다.");
			alert("제품 데이터를 가져오는 데 실패했습니다.");
			return;
		}

		const selectedProduct = selectedMiddleSort.products.find(p => p.id === product);
		if (!selectedProduct) {
			console.error("선택한 product 데이터를 찾을 수 없습니다.");
			alert("제품 데이터를 가져오는 데 실패했습니다.");
			return;
		}

		const colors = selectedProduct.productColors?.length > 0
			? selectedProduct.productColors.map(color => ({
				value: color.id,
				label: color.productColorSubject
			}))
			: [{ value: 0, label: '선택 가능한 색상 없음' }];

		productFlowSteps[categoryKey].forEach(stepObj => {
			if (stepObj.step === 'color') {
				stepObj.options = colors;
			}
		});

		// **추가 부분: realFlow 생성 및 초기화**
		realFlow = generateRealFlow(selectedProduct, productFlowSteps[categoryKey]);
		// 다음 단계로 이동
		proceedToNextStep(categoryKey, realFlow[0].next, product); // realFlow 사용
	} else {
		// 기존 흐름 유지
		proceedToNextStep(categoryKey, step.next, product);
	}
}

// 다음 단계로 이동 처리 함수
function proceedToNextStep(categoryKey, nextStepKey, product) {
	return new Promise((resolve, reject) => {
		const flow = realFlow.length > 0 ? realFlow : productFlowSteps[categoryKey]; // realFlow 우선
		let nextStepIndex;

		if (typeof nextStepKey === 'function' && categoryKey === 'flap') {
			// 플랩 카테고리 처리 (기존 로직 유지)
			const currentSelections = {};
			currentFlow.forEach((stepKey) => {
				const answerDiv = document.getElementById(`${stepKey}-answer`);
				if (answerDiv) {
					currentSelections[stepKey] = answerDiv.innerText
						.replace('을(를) 선택하셨습니다.', '')
						.replace('[초기화]', '')
						.trim();
				}
			});
			const nextKey = nextStepKey(product, flapProductSelection);
			nextStepIndex = flow.findIndex(s => s.step === nextKey); // realFlow 사용
			currentFlow.push(nextKey);

		} else if (typeof nextStepKey === 'function' && categoryKey === 'mirror' && currentFlow[currentFlow.length - 1] === 'size') {
			// 거울 카테고리의 특수 조건 처리
			const middleSortId = selectedAnswerValue['middleSort'];
			const productId = selectedAnswerValue['product'];

			const selectedMiddleSort = preloadedData.middleSort.find(
				middleSort => middleSort.id === middleSortId
			);

			if (!selectedMiddleSort) {
				console.error("middleSort 데이터를 찾을 수 없습니다.");
				reject(new Error("middleSort 데이터가 없습니다."));
				return;
			}

			const selectedProduct = selectedMiddleSort.products.find(p => p.id === productId);

			if (!selectedProduct) {
				console.error("선택한 product 데이터를 찾을 수 없습니다.");
				reject(new Error("product 데이터를 찾을 수 없습니다."));
				return;
			}

			const normalLedSign = selectedProduct.normalLedSign;

			if (normalLedSign === undefined) {
				console.error('normalLedSign 값이 없습니다.');
				reject(new Error('normalLedSign 값을 찾을 수 없습니다.'));
				return;
			}

			const nextKey = nextStepKey(normalLedSign);
			nextStepIndex = flow.findIndex(s => s.step === nextKey); // realFlow 사용
			currentFlow.push(nextKey);

		} else {
			// 일반적인 경우
			if (typeof nextStepKey === 'function') {
				const nextKey = nextStepKey(product);
				nextStepIndex = flow.findIndex(s => s.step === nextKey); // realFlow 사용
				currentFlow.push(nextKey);
			} else {
				nextStepIndex = flow.findIndex(s => s.step === nextStepKey); // realFlow 사용
				currentFlow.push(nextStepKey);
			}
		}

		if (nextStepIndex >= 0) {
			// 다음 단계로 이동
			updateProductOptions(categoryKey, nextStepIndex)
				.then(() => resolve())
				.catch((error) => {
					console.error('옵션 업데이트 실패:', error);
					reject(error);
				});
		} else {
			// 마지막 단계 도달
			renderAnswer({ step: 'final' }, '', categoryKey);
			currentFlow.push('final');
			resolve();
		}
	});
}

function getCategoryKey(selectedBigSort) {
	switch (selectedBigSort) {
		case '거울':
			return 'mirror';
		case '상부장':
			return 'top';
		case '하부장':
			return 'low';
		case '플랩장':
			return 'flap';
		case '슬라이드장':
			return 'slide';
		default:
			return null; // 알 수 없는 카테고리인 경우
	}
}

function resetStep(step) {
	const answerDiv = document.getElementById(`${step}-answer`);
	if (answerDiv) {
		fadeOutElement(answerDiv); // 답변은 사라져도 됨
	}

	// 초기화 조건 추가: size 또는 size 이전 단계일 때만 초기화
	const sizeIndex = currentFlow.indexOf('size');
	const stepIndex = currentFlow.indexOf(step);
	if (stepIndex <= sizeIndex) {
		resetNumberOfOption(); // numberOfOption 초기화
		doorDirectionOptions = []; // doorDirectionOptions 초기화
		toggleButtonUsage('modeling-btn', false); // 비활성화
		toggleButtonUsage('three-d-btn', false); // 비활성화
	}

	// ✅ 해당 단계 이후만 삭제하도록 stepsToDelete 재정의
	const stepsToDelete = currentFlow.slice(currentFlow.indexOf(step) + 1);
	const messagesToDelete = [...stepsToDelete];

	// ✅ currentFlow 재정의 (해당 단계까지만 유지)
	currentFlow = currentFlow.slice(0, currentFlow.indexOf(step) + 1);

	// ✅ 이후 단계 제거
	stepsToDelete.forEach((stepToDelete) => {
		const wrapDiv = document.getElementById(`${stepToDelete}-wrap`);
		if (wrapDiv) fadeOutElement(wrapDiv);

		const answerDiv = document.getElementById(`${stepToDelete}-answer`);
		if (answerDiv) fadeOutElement(answerDiv);

		delete selectedAnswerValue[stepToDelete];
	});
	// ✅ 메시지 배열에서도 해당 스텝 메시지 삭제
	finalMessages = finalMessages.filter(msg => {
		return !messagesToDelete.includes(msg.step);
	});

	if (step === 'product') {
		realFlow = []; // 제품 단계에서 realFlow 초기화
	}

	// 1차, 2차 카테고리 초기화
	if (step === 'category') {
		realFlow = [];
		selectedBigSort = null;
		selectedMiddleSort = null;
	}

	// 2차 카테고리 초기화
	if (step === 'middleSort') {
		realFlow = [];
		selectedMiddleSort = null;
	}

	// 제품 흐름 재생성
	if (step !== 'middleSort' && step !== 'category' && step !== 'product') {
		const selectedMiddleSort = preloadedData.middleSort.find(
			middleSort => middleSort.id === selectedAnswerValue['middleSort']
		);
		if (selectedMiddleSort) {
			const selectedProduct = selectedMiddleSort.products.find(
				product => product.id === selectedAnswerValue['product']
			);
			if (selectedProduct) {
				realFlow = generateRealFlow(selectedProduct, productFlowSteps[selectedAnswerValue['category'].value]);
				assignModifiedNextValuesToCurrentFlow(realFlow);
			} else {
				console.error("선택된 product 데이터를 찾을 수 없습니다.");
			}
		} else {
			console.error("middleSort 데이터를 찾을 수 없습니다.");
		}
	}

	// ✅ 옵션 비활성화 해제 (삭제하지 않고 유지!)
	const optionDiv = document.getElementById(`${step}-option`);
	if (optionDiv) {
		optionDiv.classList.remove('disabled-option');
	}
	const optionButtons = document.querySelectorAll(`#${step}-option button`);
	optionButtons.forEach(button => {
		resetButtonClickState(button); // 클릭 방지 해제
	});
	// ✅ 초기 질문 렌더링
	if (step === 'category') {
		renderInitialQuestion();
	}
}

function scrollIfNeeded(nextOptionsContainer) {
	const chatBox = document.getElementById('chat-box');
	const chatContainer = document.getElementById('chat-container');
	const nextBottom = nextOptionsContainer.getBoundingClientRect().bottom;
	const containerBottom = chatBox.getBoundingClientRect().bottom;

	// 화면에 안 보일 경우 → 부드럽게 스크롤
	if (nextBottom > containerBottom - 200) {
		const scrollOffset = 300; // 추가적으로 더 내려갈 여유
		const targetScrollTop = chatBox.scrollHeight - chatBox.clientHeight + scrollOffset;

		// chatBox 스크롤
		chatBox.scrollTo({
			top: targetScrollTop,
			behavior: 'smooth'
		});

		// chatContainer 스크롤
		chatContainer.scrollTo({
			top: chatContainer.scrollHeight + scrollOffset,
			behavior: 'smooth'
		});
	}
}

function convertOptionJsonWithLabels(optionJson) {
	const parsed = typeof optionJson === 'string' ? JSON.parse(optionJson) : optionJson;
	const categoryKey = parsed?.category?.value || parsed?.category;
	const result = {};

	// 기본 항목 라벨 정의
	const baseLabelMap = {
		category: initialQuestion.step.label,
		middleSort: '제품시리즈'
	};

	// 카테고리 기반 라벨 등록
	if (categoryKey && productFlowSteps[categoryKey]) {
		productFlowSteps[categoryKey].forEach(step => {
			if (step.step && step.label) {
				baseLabelMap[step.step] = step.label;
			}
		});
	}

	// 라벨로 치환된 객체 생성
	for (const key in parsed) {
		const label = baseLabelMap[key] || key;
		const value = parsed[key];
		if (key === 'category' && value?.label) {
			result[label] = value.label;
		} else if (typeof value === 'object' && value !== null && value.label) {
			result[label] = value.label;
		} else {
			result[label] = value;
		}
	}

	return result;
}


async function addToCart() {
	const quantity = parseInt(document.getElementById('final-quantity').value) || 1;
	const price = calculatedMainPrice || 10000;
	const optionJson = { ...selectedAnswerValue };
	const localizedOptionJson = convertOptionJsonWithLabels(optionJson);
	const additionalInfo = document.getElementById('final-additional-info')?.value || null;
	const uploadInput = document.getElementById('final-upload');
	const files = uploadInput?.files ? Array.from(uploadInput.files) : [];

	// ✅ FormData 생성
	const formData = new FormData();
	formData.append('quantity', quantity);
	formData.append('price', price);
	formData.append('standard', false);
	formData.append('optionJson', JSON.stringify(optionJson));
	formData.append('localizedOptionJson', JSON.stringify(localizedOptionJson));
	if (additionalInfo) formData.append('additionalInfo', additionalInfo);

	files.forEach(file => {
		formData.append('files', file);
	});

	try {
		const response = await fetch('/api/v2/insertCart', {
			method: 'POST',
			body: formData
		});

		if (!response.ok) throw new Error('서버 오류 발생');

		alert('장바구니에 담겼습니다.');
		resetSelections();
		window.updateBagIcon();
	} catch (err) {
		console.error('🛑 장바구니 저장 실패:', err);
		alert('장바구니 저장에 실패했습니다. 다시 시도해주세요.');
	}
}


// 바로 발주 (단일 제품만 저장, source=order)
async function addToOrder() {
	const quantity = parseInt(document.getElementById('final-quantity').value) || 1;
	const price = calculatedMainPrice || 10000;
	const optionJson = { ...selectedAnswerValue };
	const localizedOptionJson = convertOptionJsonWithLabels(optionJson);
	const additionalInfo = document.getElementById('final-additional-info')?.value || null;
	const uploadInput = document.getElementById('final-upload');
	const files = uploadInput?.files ? Array.from(uploadInput.files) : [];

	// ✅ FormData 구성
	const formData = new FormData();
	formData.append('from', 'direct');
	formData.append('quantity', quantity);
	formData.append('standard', false);
	formData.append('price', price);
	formData.append('optionJson', JSON.stringify(optionJson));
	formData.append('localizedOptionJson', JSON.stringify(localizedOptionJson));
	if (additionalInfo) formData.append('additionalInfo', additionalInfo);

	files.forEach(file => {
		formData.append('files', file);
	});

	try {
		const response = await fetch('/orderConfirm', {
			method: 'POST',
			body: formData
		});

		if (!response.ok) throw new Error('서버 오류 발생');

		// 서버가 redirect 안 하고 뷰 리턴 시 → 이거 동작 안함
		const html = await response.text();
		document.open();
		document.write(html);
		document.close();

	} catch (err) {
		console.error('🛑 바로 주문 실패:', err);
		alert('발주 처리 중 오류가 발생했습니다.');
	}
}

// 공통 초기화 함수
function resetSelections() {
	// selectedAnswerValue와 currentFlow 초기화
	selectedAnswerValue = {};
	currentFlow = ['category'];
	selectedBigSort = null; // 1차 카테고리 선택 값
	selectedMiddleSort = null; // 2차 카테고리 선택 값
	currentFlow = ['category']; // 기본적으로 category는 포함됨
	flapProductSelection = null;
	numberOfOption = [];
	washstandOptions = [];
	doorDirectionOptions = [];
	realFlow = []; // 선택된 제품에 맞는 흐름을 저장하는 변수
	lowDoorDirectionPlaceholder = ''; // Low 카테고리용 placeholder 문자열 저장 변수
	preloadedData = {
		middleSort: [] // MiddleSort 데이터를 저장할 배열
	};
	finalMessages = [];  // <p>로 출력될 메시지 배열
	document.getElementById('chat-box').innerHTML = ''; // 이전 내용 초기화
	renderInitialQuestion();
}

function postWithForm(url, data) {
	const form = document.createElement('form');
	form.method = 'POST';
	form.action = url;
	form.target = '_blank'; // 새 탭에서 열리도록 설정

	// JSON 데이터를 하나의 input으로 추가
	const input = document.createElement('input');
	input.type = 'hidden';
	input.name = 'data';
	input.value = JSON.stringify(data);
	form.appendChild(input);

	document.body.appendChild(form);
	form.submit();
	form.remove(); // 폼을 제출한 후 DOM에서 제거 (청결 유지)
}

async function sendFavoriteMark(selectedAnswerValue) {
	if (!selectedAnswerValue || typeof selectedAnswerValue !== 'object') {
		console.error("selectedAnswerValue가 유효하지 않습니다.");
		return;
	}

	const optionJson = { ...selectedAnswerValue };
	const localizedOptionJson = convertOptionJsonWithLabels(optionJson);

	try {
		const response = await fetch('/api/v2/insertMark', {
			method: 'POST',
			headers: {
				'Content-Type': 'application/json'
			},
			body: JSON.stringify({
				optionJson: optionJson,
				localizedOptionJson: localizedOptionJson
			})
		});

		if (!response.ok) {
			const errorText = await response.text();
			alert('임시저장에 실패했습니다: ' + errorText);
		} else {
			alert('임시저장했습니다.');
		}
	} catch (error) {
		console.error('임시저장 중 오류 발생:', error);
		alert('서버 오류가 발생했습니다.');
	}
}

document.getElementById('modeling-btn').addEventListener('click', () => {
	postWithForm('/modeling', selectedAnswerValue);
});

document.getElementById('three-d-btn').addEventListener('click', () => {
	postWithForm('/blueprint', selectedAnswerValue);
});

// star 버튼 클릭 시
document.getElementById('star-btn').addEventListener('click', () => {
	const confirmSave = confirm('현재 구성을 임시저장하시겠습니까?');
	if (confirmSave) {
		sendFavoriteMark(selectedAnswerValue);
	}
});
window.onload = () => {
	renderInitialQuestion();

	const datasetFromServer = window.preloadedDataSet;
	if (datasetFromServer) {
		setTimeout(() => {
			autoProceedV2(datasetFromServer);
		}, 1000);
	}
};

