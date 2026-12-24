(function (S) {
  "use strict";
  function pricingGuide(model) {
    const content=S.groupPricingHelp(model.control);
    return model.control === 'NUMBER' && model.diagramResponse
      ? '<details class="pms-section"><summary>기존 숫자 가격표·입력묶음 안내 보기</summary>'+content+'</details>'
      : content;
  }
  S.groupPricingHelp = control => `<aside class="pm-group-pricing-guide"><strong>가격계산 연결 순서 · 그룹 저장 후 제품별 프로세스에서 설정합니다</strong>${control === 'NUMBER' ? `<p><b>가로·높이를 2차원 가격표로 사용하려면 두 필드를 같은 입력묶음으로 그룹화해야 합니다.</b> ‘가격계산 영향’만 켜면 자동으로 묶이지 않습니다.</p><ol><li>비규격 숫자입력 그룹을 저장하고 제품 구성에 연결합니다.</li><li>제품의 프로세스 → 가능한 답변 등록에서 숫자 필드를 만들고, 함께 사용할 필드를 체크한 뒤 <b>선택 필드 그룹화</b>를 누릅니다.</li><li>한 카드에 ‘가로 + 높이’가 표시되는지 확인하고 <b>이 질문 완성 → 검증 후 등록완료</b>를 누릅니다.</li><li>가격계산식 → 옵션별 일괄 설정에서 1차원/2차원 구성을 선택하고 기준값·금액을 등록합니다.</li></ol><div class="pm-pricing-examples"><p><b>거울 W·H:</b> 같은 묶음 → W·H 두 개 선택 → 2차원 가격표 1개.</p><p><b>W·D·H:</b> 세 개를 같은 묶음 → 1차원 항 3개, 또는 W·D 2차원 + H 1차원. W·H와 D로 나눠도 됩니다.</p></div><p><b>공통 그룹 하나를 여러 비규격 제품에 연결할 수 있습니다.</b> 예: 같은 ‘비규격사이즈’ 그룹을 거울은 W·H 두 입력/한 묶음/2차원 표로, 수납장은 W·H·D 세 입력/W·H와 D 두 묶음/별도 계산식으로 사용합니다. 입력 개수·묶음·기준값·금액은 제품별로 저장합니다. 그룹의 이름·입력 유형·가격영향 설정은 공통 속성입니다.</p><p><b>숫자 가격영향 그룹마다 최소 한 입력을 계산에 연결해야 최종 저장됩니다.</b> W·H 묶음 + D에서 W·H 표만 또는 D 표만 연결해도 됩니다. 사용하지 않는 입력·묶음에 항을 모두 만들 필요는 없습니다.</p><p>묶음은 함께 표시할 단위입니다. 같은 묶음 안에서도 계산 항을 나눌 수 있으며, 엑셀 가격표는 최대 2차원입니다. 가격계산 화면을 이미 열었다면 프로세스 등록 후 다시 열어 주세요.</p>` : '<p>제품별 프로세스에서 선택 옵션을 먼저 등록한 뒤 가격계산식에서 금액과 적용 조건을 연결하세요. 예: LED 추가 → 앞 사이즈 W가 600 이하이면 20,000원, 600 초과~1000 이하이면 30,000원, 1000 초과이면 40,000원.</p>'}</aside>`;
  S.groupsPage = async function (root, initialGroupId = null) {
    let selected = null,
      model = null,
      groupFiles = [],
      fieldFiles = new Map(),
      draftValues = [],
      valueFiles = new Map(),
      filter = "",
      groupDirty = false;
    root.innerHTML =
      '<div class="pms-split"><section class="pms-panel"><div class="pms-panel-title"><h2>그룹 목록</h2><button id="pms-new-group" class="primary">+ 그룹</button></div><div class="pms-toolbar"><input id="pms-group-filter" placeholder="그룹 검색"></div><div id="pms-group-list" class="pms-palette"></div></section><section class="pms-panel"><div id="pms-group-editor"></div></section></div>';
    const list = S.$("#pms-group-list", root),
      editor = S.$("#pms-group-editor", root);
    function paintList() {
      list.innerHTML = S.groups
        .filter(
          (g) =>
            !filter ||
            [g.labels.customer, g.labels.production, g.labels.management].some(
              (x) => x.includes(filter),
            ),
        )
        .map(
          (g) =>
            `<article  data-group="${g.id}" class="pms-palette-item ${g.id === selected ? "active" : ""}"><strong><span class="pms-handle">⠿</span> ${S.e(g.labels.management)}</strong><div class="pms-palette-meta">${S.isBase(g) ? S.badge("기본", "blue") : S.badge(g.nonStandard ? "비규격" : "규격", g.nonStandard ? "amber" : "")}<small>${S.e(S.controls[g.control])} · ${g.values.length}개</small>${g.priceImpact ? S.badge("가격영향", "blue") : ""}${!g.active ? S.badge("비활성", "red") : ""}</div></article>`,
        )
        .join("");
    }
    list.onclick = async (e) => {
      const item = e.target.closest("[data-group]");
      if (!item) return;
      if (
        S.dirty &&
        !(await S.confirm(
          "저장하지 않은 변경을 닫고 다른 그룹을 여시겠습니까?",
        ))
      )
        return;
      open(Number(item.dataset.group));
    };
    S.sortable(list, "[data-group]", async (from, to) => {
      if (filter) {
        paintList();
        S.dirty = list._pmsDirtyBeforeDrag;
        S.toast("순서 변경은 검색어를 비운 뒤 진행해 주세요.");
        return;
      }
      const ids = S.groups.map((g) => g.id);
      ids.splice(to, 0, ids.splice(from, 1)[0]);
      try {
        S.groups = await S.request("/groups/reorder", "POST", ids);
        if (model?.id) model.version = S.group(model.id).version;
        paintList();
        S.dirty = list._pmsDirtyBeforeDrag;
      } finally {
        paintList();
      }
    });
    S.$("#pms-group-filter", root).oninput = (e) => {
      filter = e.target.value.trim();
      paintList();
    };
    S.$("#pms-new-group", root).onclick = async () => {
      if (S.dirty && !(await S.confirm("저장하지 않은 변경을 닫으시겠습니까?")))
        return;
      open(null);
    };
    function open(id) {
      selected = id;
      const g = S.group(id);
      model = g
        ? {
            id: g.id,
            version: g.version,
            labels: S.copy(g.labels),
            role: g.role,
            control: g.control,
            nonStandard: g.nonStandard,
            askQuestion: ["CATEGORY", "SERIES"].includes(g.role) || g.askQuestion,
            priceImpact: g.priceImpact,
            diagramResponse: !!g.diagramResponse,
            includeInName: g.includeInName,
            active: g.active,
            question: g.question || "",
            guide: g.guide || "",
            helpDisplay: g.helpDisplay || "ALWAYS",
            fields: S.copy(g.fields),
          }
        : {
            id: null,
            version: null,
            labels: { customer: "", production: "", management: "" },
            role: "GENERAL",
            control: "RADIO",
            nonStandard: false,
            askQuestion: true,
            priceImpact: false,
            diagramResponse: false,
            includeInName: true,
            active: true,
            question: "",
            guide: "",
            fields: [],
          };
      const assetsById = new Map((g?.assets || []).map((a) => [a.id, a]));
      const fieldAssetIds = new Set((g?.fields || []).flatMap((f) => f.assetIds || []));
      groupFiles = S.copy((g?.assets || []).filter((a) => !fieldAssetIds.has(a.id)));
      fieldFiles = new Map((model.fields || []).map((f) => [f.key,
        (f.assetIds || []).map((id) => S.copy(assetsById.get(id) || { id, name: "연결 파일 (미리보기 없음)", image: false })),
      ]));
      draftValues = S.copy(g?.values || []).map((v) => ({
        id: v.id,
        version: v.version,
        labels: v.labels,
        namePart: v.namePart,
        guide: v.guide,
        helpDisplay: v.helpDisplay || "ALWAYS",
        active: v.active,
        key: v.key, excludes: v.excludes || [], badge: v.badge,
      }));
      valueFiles = new Map(
        (g?.values || []).map((v) => [v.id, S.copy(v.assets)]),
      );
      S.dirty = false;
      groupDirty = false;
      paintList();
      paintEditor();
    }
    function locked(label, path, value, reason) {
      return `<div class="pms-locked-setting">${label ? `<label><span>${S.e(label)}</span></label>` : ""}<button type="button" class="pms-locked-button" data-lock="${path}" aria-expanded="false" aria-controls="pms-lock-${path}">${S.e(value)} <span aria-hidden="true">ⓘ</span></button><div id="pms-lock-${path}" class="pms-lock-reason" role="status" hidden>${S.e(reason)}</div></div>`;
    }
    function validateGroup() {
      const errors = {};
      S.checkCustomerLabel(model.labels, "", 80, errors);
      if (!model.nonStandard)
        S.checkFields(model.fields, model.control, errors);
      const canonical = (x) => (x || "").normalize("NFC").trim().toLowerCase();
      if (
        model.labels.customer?.trim() &&
        S.groups.some((g) => g.id !== model.id &&
          canonical(g.labels.customer) === canonical(model.labels.customer))
      ) errors["labels.customer"] = "같은 이름을 사용하는 그룹이 있습니다.";
      const body = S.$(".pms-panel-body", editor);
      S.showErrors(body, errors);
      return !Object.keys(errors).length;
    }
    function validateOptions(requireAny = false, focus = true) {
      const box = S.$("#pms-values", editor);
      if (!box) return true;
      const errors = {};
      if (requireAny && !draftValues.length)
        errors[""] = "등록할 보기를 + 보기 버튼으로 추가해 주세요.";
      draftValues.forEach((v, i) => {
        S.checkLabels(v.labels, "values." + i + ".", 120, errors);
        if (S.checkBadge(v.badge)) errors["values."+i+".badge.text"] = S.checkBadge(v.badge);
        if ((v.namePart || "").length > 160)
          errors["values." + i + ".namePart"] =
            "제품명 구성 문자는 160자 이하입니다.";
      });
      S.checkUniqueLabels(draftValues, "values.", errors);
      S.showErrors(box, errors, focus);
      return !Object.keys(errors).length;
    }
    function updateFileScope(root, scopeLabel) {
      if (!root) return;
      if (root._pmsFileOptions) root._pmsFileOptions.scopeLabel = scopeLabel;
      const label = S.$("[data-file-scope]", root);
      if (label) label.textContent = scopeLabel;
    }
    function fieldFileScope(field, index) {
      return "그룹: " + (model.labels.customer || "새 그룹") + " / 입력 " + (index + 1) + ": " + (field.labels.customer || "새 필드") + " · " + field.key;
    }
    function refreshFileScopes() {
      updateFileScope(S.$("#pms-group-files", editor), groupFileOptions().scopeLabel);
      S.$$("[data-field-index]", editor).forEach((row) => {
        const index = Number(row.dataset.fieldIndex), field = model.fields[index];
        if (field) updateFileScope(S.$("[data-field-files]", row), fieldFileScope(field, index));
      });
      S.$$("[data-value-files]", editor).forEach((root) => {
        const index = Number(root.dataset.valueFiles), value = draftValues[index];
        if (value) updateFileScope(root, valueFileOptions(value, index).scopeLabel);
      });
    }
    function groupFileOptions() {
      return {
        title: "그룹 공통 안내 이미지·파일",
        scopeLabel: "그룹: " + (model.labels.customer || "새 그룹") + (S.group(model.id)?.key ? " · " + S.group(model.id).key : ""),
        description: model.nonStandard
          ? "이 그룹을 사용하는 질문의 공통 안내입니다. 특정 비규격 제품의 질문·옵션 이미지는 해당 제품의 프로세스에서 등록하세요."
          : "이 그룹의 고객 질문에 공통으로 표시됩니다. 특정 보기의 이미지는 아래 옵션 관리에서 해당 보기에 등록하세요.",
        saveLabel: "‘그룹 저장’을 눌러야 최종 반영됩니다.",
      };
    }
    function valueFileOptions(v, index) {
      return {
        title: "이 옵션의 이미지·파일",
        scopeLabel: "그룹: " + (model.labels.customer || "새 그룹") + " / 보기 " + (index + 1) + ": " + (v.labels.customer || "새 보기") + (v.key ? " · " + v.key : ""),
        description: "고객이 이 보기를 선택하는 화면과 선택한 답변에서 표시됩니다. 이 옵션을 사용하는 제품에 공통 적용되며 제품 대표이미지에는 사용하지 않습니다.",
        saveLabel: "‘옵션 저장’ 또는 ‘그룹 저장’을 눌러야 최종 반영됩니다.",
      };
    }
    function paintEditor() {
      const base = S.isBase(model);
      editor.innerHTML = `<header class="pms-panel-title"><div><h2>${model.id ? "그룹 수정" : "새 그룹"} ${S.badge(base ? "필수그룹" : "옵션그룹", base ? "blue" : "")}</h2>${S.group(model.id)?.key ? S.internalValue(S.group(model.id).key) : ""}</div><div class="pms-actions">${model.id && !base ? '<button class="danger" id="pms-delete-group">삭제</button>' : ""}<button class="primary" id="pms-save-group">그룹 저장</button></div></header><div class="pms-panel-body"><div class="pms-form-grid one">${S.customerLabel(model, "", "그룹 이름 (고객용)")}</div><div class="pms-help">그룹 이름·질문·튜토리얼은 고객용으로 작성합니다. 선택 옵션과 입력 항목의 명칭만 고객·생산팀·관리팀용으로 각각 등록합니다. 내부 value는 이름을 바꾸어도 유지됩니다.</div><div class="pms-form-grid two">${base ? locked("입력 방식", "control", "하나 선택 · 필수그룹", "대분류·시리즈는 하나씩 선택합니다. 중분류는 개발자 속성이며 제품 구성에서 여러 값을 함께 선택할 수 있습니다.") : S.select("입력 방식", "control", model.control, S.controls)}${base ? locked("비규격용 그룹", "nonStandard", "규격 전용 · 필수그룹", "대분류·중분류·시리즈는 모든 제품의 고정 분류이므로 비규격용 그룹으로 변경할 수 없습니다.") : `<div class="pms-row">${S.check("비규격용 그룹", "nonStandard", model.nonStandard, "pms-switch")}</div>`}<div class="wide pms-row">${!model.nonStandard && !S.isChoice(model.control) ? "<span>주문 추가정보 · 제품명과 제품 조합에서 제외됩니다.</span>" : S.check("제품명 자동생성에 포함", "includeInName", model.includeInName, "pms-switch")}${base ? locked("", "active", "필수그룹 · 항상 사용", "모든 제품에 필요한 필수그룹이므로 사용을 중지할 수 없습니다.") : S.check("새 제품 구성에 사용", "active", model.active, "pms-switch")}</div>${["CATEGORY", "SERIES"].includes(model.role) ? locked("고객 질문", "askQuestion", "항상 포함", "대분류와 시리즈는 고객이 제품을 찾는 필수 질문입니다. 중분류는 고객 질문에서 제외됩니다.") : S.check("고객 질문에 포함", "askQuestion", model.askQuestion)}${model.nonStandard ? `<div class="wide pm-group-price-setting">${S.check("가격계산에 영향을 주는 그룹", "priceImpact", model.priceImpact)}${model.control === "NUMBER" && model.priceImpact ? S.check("웹다이어그램으로 응답받기", "diagramResponse", model.diagramResponse) + S.diagram.helpCard('group') : ""}${pricingGuide(model)}</div>` : ""}${S.field("고객에게 물어볼 질문", "question", model.question, "text", 'maxlength="300"')}${S.textarea("고객 튜토리얼·도움말", "guide", model.guide, 1000)}${S.helpDisplaySelect("helpDisplay", model.helpDisplay)}</div>${model.nonStandard ? '<div class="pms-help">비규격 그룹은 입력 방식만 저장합니다. 입력 필드·보기·조건은 생성된 비규격 제품의 프로세스에서 각각 설정합니다.</div>' : !S.isChoice(model.control) ? `<section class="pms-section"><div class="pms-row"><h2>입력 필드</h2><button id="pms-add-field">+ 필드</button></div><div id="pms-fields">${S.fieldRows(model.fields, model.control)}</div></section>` : ""}<details class="pms-section pms-attachment-section"><summary>그룹 공통 안내 이미지·파일 <span class="pms-badge" data-group-file-count>${groupFiles.length}</span></summary><div id="pms-group-files">${S.files(groupFiles, true, groupFileOptions())}</div></details></div>${model.id && !model.nonStandard && S.isChoice(model.control) ? `<div class="pms-panel-title"><div><h2>옵션 관리</h2><small>드래그로 순서 변경 · +로 여러 보기를 추가한 뒤 한 번에 저장</small></div><div class="pms-actions"><button id="pms-add-value">+ 보기</button><button class="primary" id="pms-save-values">옵션 저장</button></div></div><div class="pms-panel-body" id="pms-values"></div>` : !model.id && S.isChoice(model.control) && !model.nonStandard ? '<div class="pms-help">그룹을 저장하면 아래에서 보기를 여러 개 등록할 수 있습니다.</div>' : ""}`;
      if (model.role === "SUBCATEGORY") {
        const help = document.createElement('div'); help.className = 'pms-help';
        help.textContent = '중분류는 개발자 관리 속성입니다. 기존 옵션을 제품마다 여러 개 선택할 수 있으며 고객 질문·가격계산에는 포함되지 않습니다. 옵션 추가·삭제는 허용하지 않습니다.';
        editor.prepend(help);
        editor.querySelectorAll('button,input,select,textarea').forEach(el => { el.disabled = true; });
      }

      S.$$("[data-lock]", editor).forEach(
        (button) =>
          (button.onclick = () => {
            const note = S.$("#pms-lock-" + button.dataset.lock, editor);
            note.hidden = !note.hidden;
            button.setAttribute("aria-expanded", String(!note.hidden));
          }),
      );
      // Bind only once to the fresh body, avoiding stacked handlers on the persistent editor.
      const body = S.$(".pms-panel-body", editor);
      S.bind(body, model, (path, value) => {
        groupDirty = true;
        if (path.includes("labels.customer")) refreshFileScopes();
        if (["control", "nonStandard", "priceImpact"].includes(path)) {
          if (S.isBase(model)) {
            model.control = "RADIO";
            model.nonStandard = false;
            model.active = true;
          }
          if (!model.nonStandard) model.priceImpact = false;
          if (!model.nonStandard || !model.priceImpact || model.control !== "NUMBER") model.diagramResponse = false;
          if (model.nonStandard || S.isChoice(model.control)) model.fields = [];
          else if (!model.fields.length) model.fields = [S.newField()];
          paintEditor();
        }
      });
      if (S.$("#pms-fields", editor)) {
        const fields = S.$("#pms-fields", editor);
        S.fieldEvents(fields, model.fields, () => {
          groupDirty = true;
          paintEditor();
        });
        S.$$("[data-field-index]", fields).forEach((row) => {
          const index = Number(row.dataset.fieldIndex), field = model.fields[index];
          if (!fieldFiles.has(field.key)) fieldFiles.set(field.key, []);
          const files = fieldFiles.get(field.key);
          const fileOptions = {
            title: "이 입력 항목의 안내 이미지·파일",
            scopeLabel: fieldFileScope(field, index),
            description: "이 입력칸 옆에서 보여 줄 설명 자료입니다. 고객이 답변으로 올리는 파일과 구분되며, 그룹 공통 안내나 제품 대표이미지로 사용하지 않습니다.",
            saveLabel: "‘그룹 저장’을 눌러야 최종 반영됩니다.",
          };
          S.$(".pms-editor-body", row).insertAdjacentHTML("beforeend", `<details class="pms-section"><summary>이 입력 항목의 안내 파일 <span class="pms-badge" data-field-file-count>${files.length}</span></summary><div data-field-files>${S.files(files, true, fileOptions)}</div></details>`);
          S.fileEvents(S.$("[data-field-files]", row), files, () => {
            field.assetIds = files.map((a) => a.id);
            groupDirty = true;
            S.$("[data-field-file-count]", row).textContent = files.length;
          }, undefined, fileOptions);
        });
        S.$("#pms-add-field", editor).onclick = () => {
          if (model.fields.length >= 20)
            return S.toast("입력 필드는 최대 20개입니다.");
          model.fields.push(S.newField());
          groupDirty = true;
          S.dirty = true;
          paintEditor();
        };
      }
      S.fileEvents(S.$("#pms-group-files", editor), groupFiles, () => {
        groupDirty = true;
        S.$("[data-group-file-count]", editor).textContent = groupFiles.length;
      }, undefined, groupFileOptions());
      S.$("#pms-save-group", editor).onclick = (e) =>
        S.run(e.currentTarget, async () => {
          const groupValid = validateGroup();
          const optionsValid = validateOptions(false, groupValid);
          if (!groupValid || !optionsValid) return;
          const {
            id,
            version,
            labels,
            control,
            nonStandard,
            askQuestion,
            priceImpact,
            diagramResponse,
            includeInName,
            active,
            question,
            guide,
            fields,
          } = model;
          const saved = await S.requestAt(body, "/groups", "POST", {
            id,
            version,
            labels,
            role: base ? model.role : "GENERAL",
            control,
            nonStandard,
            askQuestion,
            priceImpact,
            diagramResponse,
            includeInName,
            active,
            question,
            guide,
            fields,
            helpDisplay: model.helpDisplay || "ALWAYS",
          });
          model.id = saved.id;
          // Keep the draft dirty until the separate attachment requests also succeed.
          groupDirty = true;
          model.version = saved.version;
          selected = saved.id;
          await S.request(
            `/assets/GROUP/${saved.id}`,
            "PUT",
            groupFiles.map((f) => f.id),
          );
          if (draftValues.length) await saveOptionDrafts();
          await S.catalog();
          open(saved.id);
          S.notice("그룹과 옵션을 저장했습니다.", true);
        });
      if (S.$("#pms-delete-group", editor))
        S.$("#pms-delete-group", editor).onclick = (e) =>
          S.run(e.currentTarget, async () => {
            if (
              !(await S.confirm(
                "이 그룹을 삭제하시겠습니까? 제품에서 참조 중이면 삭제할 수 없습니다.",
              ))
            )
              return;
            await S.request("/groups/" + selected, "DELETE");
            await S.catalog();
            open(S.groups[0]?.id || null);
            S.notice("그룹을 삭제했습니다.", true);
          });
      if (S.$("#pms-values", editor)) {
        paintValues();
        S.$("#pms-add-value", editor).onclick = () => {
          if (draftValues.length >= 200) {
            S.showErrors(S.$("#pms-values", editor), {
              "": "보기는 최대 200개까지 등록합니다.",
            });
            return;
          }
          draftValues.push({
            id: null,
            version: null,
            labels: { customer: "", production: "", management: "" },
            namePart: "",
            active: true,
            temp: S.key("new"),
          });
          S.dirty = true;
          paintValues();
        };
        if (model.control === "CHECKBOX" && !model.nonStandard) {
          const settings = document.createElement("button");settings.type="button";settings.textContent="동시 선택 제한 설정";
          S.$("#pms-save-values",editor).before(settings);
          settings.onclick=()=>{
            const choices=draftValues.filter(v=>v.id && v.key);
            if(choices.length<2) return S.toast("보기를 두 개 이상 저장한 후 기준 보기와 제한할 보기를 선택해 주세요.");
            const dialog = S.dialog("동시 선택 제한 설정", `
              <div class="pms-rule-editor">
                <label class="pms-rule-field"><span>기준 보기</span><select></select></label>
                <fieldset class="pms-rule-options">
                  <legend>함께 선택할 수 없는 보기</legend>
                  <p>선택한 보기끼리는 어느 쪽을 먼저 골라도 함께 선택할 수 없습니다.</p>
                  <div class="pms-rule-grid"></div>
                </fieldset>
              </div>`, {
              wide: false,
              foot: '<span class="pms-rule-hint">적용 후 옵션을 저장해 주세요.</span><button type="button" data-cancel>취소</button><button type="button" class="primary" data-done>적용</button>',
            });
            const copy = choices.map(choice => ({ ...choice, excludes: [...(choice.excludes || [])] }));
            const select = dialog.querySelector("select");
            const grid = dialog.querySelector(".pms-rule-grid");
            copy.forEach(choice => select.add(new Option(choice.labels.customer, choice.key)));
            function render() {
              const current = copy.find(choice => choice.key === select.value);
              grid.replaceChildren();
              for (const other of copy.filter(choice => choice !== current)) {
                const label = document.createElement("label");
                const box = document.createElement("input");
                const name = document.createElement("span");
                box.type = "checkbox";
                box.checked = current.excludes.includes(other.key) || other.excludes.includes(current.key);
                box.onchange = () => {
                  current.excludes = current.excludes.filter(key => key !== other.key);
                  other.excludes = other.excludes.filter(key => key !== current.key);
                  if (box.checked) current.excludes.push(other.key);
                };
                label.className = "pms-rule-choice";
                name.textContent = other.labels.customer;
                label.append(box, name);
                grid.append(label);
              }
            }
            select.onchange = render;
            render();
            dialog.querySelector("[data-cancel]").onclick = () => dialog.close();
            dialog.querySelector("[data-done]").onclick = () => {
              choices.forEach((choice, index) => { choice.excludes = copy[index].excludes; });
              S.dirty = true;
              dialog.close();
              S.toast("옵션 저장을 누르면 반영됩니다.");
            };
          };
        }
        S.$("#pms-save-values", editor).onclick = (e) =>
          S.run(e.currentTarget, async () => {
            if (!validateOptions(true)) return;
            await saveOptionDrafts();
            await S.catalog();
            model.version = S.group(selected).version;
            draftValues = draftValues.map((v) => ({
              ...v,
              version:
                S.group(selected).values.find((x) => x.id === v.id)?.version ??
                v.version,
            }));
            paintValues();
            S.dirty = groupDirty;
            S.notice(
              "옵션을 저장했습니다. 그룹 설정을 변경하셨다면 그룹 저장도 눌러 주세요.",
              true,
            );
          });
      }
      if (model.role === "SUBCATEGORY") S.$$("input,select,textarea,button",editor).forEach(el=>el.disabled=true);
      if (S.group(model.id)?.definitionLocked) {
        editor.insertAdjacentHTML("afterbegin", '<div class="pms-help" role="status">제품에서 사용하는 비규격 공통 그룹입니다. 공통 정의·이미지 변경과 삭제가 잠겨 있습니다. 가격영향 설정은 아래에서 별도로 변경하며, 제품별 질문·입력 필드·옵션·범위·분기는 각 제품의 프로세스에서 수정해 주세요.</div>');
        S.$$("input, select, textarea, button", editor).forEach((el) => {
          el.disabled = true;
        });
        const groupId = model.id;
        const panel = document.createElement("section");
        panel.className = "pms-panel-body";
        panel.innerHTML = '<h3>가격계산 영향 설정</h3><div data-price-impact-setting role="status">등록된 가격 항을 확인하고 있습니다.</div>';
        editor.append(panel);
        S.request(`/groups/${groupId}/price-impact`).then((state) => {
          if (model.id !== groupId || !panel.isConnected) return;
          panel.innerHTML = `<h3>가격계산 영향 설정</h3><p class="pms-help">${S.e(state.message)}</p><label class="pms-check"><input type="checkbox" data-price-impact-toggle ${state.priceImpact ? "checked" : ""} ${state.locked ? "disabled" : ""}>가격계산에 영향을 주는 그룹</label>${pricingGuide(model)}<div class="pms-actions"><button type="button" data-save-price-impact ${state.locked ? "disabled" : ""}>가격영향 설정 저장</button>${state.locked ? S.badge("가격 항 사용 중 · 해제 잠김", "amber") : ""}</div>`;
          if (model.control === "NUMBER" && state.priceImpact) {
            panel.insertAdjacentHTML("beforeend", `<section class="pms-section"><label class="pms-check"><input type="checkbox" data-diagram-default ${model.diagramResponse ? "checked" : ""}>웹다이어그램으로 응답받기</label>${S.diagram.helpCard("group")}<button type="button" data-save-diagram-default>응답 방식 저장</button></section>`);
            S.$("[data-save-diagram-default]", panel).onclick = e => S.run(e.currentTarget, async () => {
              await S.request(`/groups/${groupId}/diagram-response`, "PUT", { version: model.version, enabled: S.$("[data-diagram-default]", panel).checked });
              await S.catalog(); if (model.id === groupId) open(groupId);
            });
          }
          S.$("[data-save-price-impact]", panel).onclick = (e) => S.run(e.currentTarget, async () => {
            await S.request(`/groups/${groupId}/price-impact`, "PUT", { version: state.version, priceImpact: S.$("[data-price-impact-toggle]", panel).checked });
            await S.catalog();
            if (model.id === groupId) open(groupId);
            S.notice("가격영향 설정을 저장했습니다.", true);
          });
        }).catch((err) => {
          if (panel.isConnected) panel.innerHTML = `<div class="pms-alert">${S.e(err.message)}</div>`;
        });
      }
    }
    async function saveOptionDrafts() {
      const saved = await S.requestAt(
        S.$("#pms-values", editor),
        `/groups/${selected}/values`,
        "POST",
        draftValues.map(({ id, version, labels, namePart, active, guide, helpDisplay, excludes, badge }) => ({
          id,
          version,
          labels,
          namePart,
          active,
          guide,
          helpDisplay, excludes, badge,
        })),
        "values.",
      );
      // All option rows have already been committed by this response. Adopt every
      // identity before a later attachment request can fail, so retrying never
      // creates an already-saved new option again or uses an old row version.
      const attachmentRows = saved.map((row, i) => {
        const previous = draftValues[i], previousKey = previous.id || previous.temp;
        const attachments = valueFiles.get(previousKey) || [];
        previous.id = row.id;
        previous.version = row.version;
        previous.key = row.key;
        valueFiles.set(row.id, attachments);
        if (previousKey !== row.id) valueFiles.delete(previousKey);
        return { id: row.id, attachments };
      });
      for (const row of attachmentRows) {
        await S.request(`/assets/VALUE/${row.id}`, "PUT", row.attachments.map((f) => f.id));
      }
      const reordered = await S.requestAt(
        S.$("#pms-values", editor),
        `/groups/${selected}/values/reorder`,
        "POST",
        draftValues.map((v) => v.id),
      );
      model.version = reordered.version;
      // Rebuild after all requests succeed; the freshly rendered uploaders use
      // the saved attachments as their cancel baseline.
      for (const row of attachmentRows) valueFiles.set(row.id, S.copy(row.attachments));
      for (const v of draftValues)
        v.version =
          reordered.values.find((x) => x.id === v.id)?.version ?? v.version;
    }
    function paintValues() {
      const container = S.$("#pms-values", editor);
      container.innerHTML =
        draftValues
          .map(
            (v, i) =>
              `<details class="pms-list-row pms-editor" ${S.editorAttrs("value-" + (v.id || v.temp), !v.id || i === 0)} data-value-index="${i}"><summary class="pms-row-head"><span class="pms-handle">⠿</span><strong data-editor-title>보기 ${i + 1} · ${S.e(v.labels.management || "새 보기")}</strong>${S.check("사용", "values." + i + ".active", v.active)}<button data-remove-value="${i}" class="pms-remove">×</button></summary><div class="pms-editor-body">${S.labels(v, "values." + i, true, v.namePart)}${v.key ? S.internalValue(v.key) : ""}${S.badgeFields(v,"values."+i)}${S.textarea("선택 시 안내메시지", "values." + i + ".guide", v.guide || "", 2000)}${S.helpDisplaySelect("values." + i + ".helpDisplay", v.helpDisplay)}<details class="pms-section"><summary>이 옵션의 이미지·파일 <span class="pms-badge" data-value-file-count="${i}">${(valueFiles.get(v.id || v.temp) || []).length}</span></summary><div data-value-files="${i}"></div></details></div></details>`,
          )
          .join("") ||
        '<div class="pms-empty">+ 보기로 옵션을 추가해 주세요.</div>';
      S.trackEditors(container);
      const holder = { values: draftValues };
      S.bind(container, holder, refreshFileScopes);
      S.bindBadgePreviews(container, path => holder.values[Number(path.split(".")[1])]);
      S.$$("[data-value-files]", container).forEach((el) => {
        const v = draftValues[Number(el.dataset.valueFiles)],
          key = v.id || v.temp;
        if (!valueFiles.has(key)) valueFiles.set(key, []);
        const files = valueFiles.get(key);
        const index = Number(el.dataset.valueFiles), fileOptions = valueFileOptions(v, index);
        el.innerHTML = S.files(files, true, fileOptions);
        S.fileEvents(el, files, () => {
          const count = S.$(`[data-value-file-count="${index}"]`, container);
          if (count) count.textContent = files.length;
        }, undefined, fileOptions);
      });
      S.$$("[data-remove-value]", container).forEach(
        (button) =>
          (button.onclick = () =>
            S.run(button, async () => {
              const index = Number(button.dataset.removeValue),
                v = draftValues[index];
              if (v.id) {
                if (
                  !(await S.confirm(
                    "이 옵션을 삭제하시겠습니까? 제품이 참조 중이면 삭제할 수 없습니다.",
                  ))
                )
                  return;
                await S.request("/values/" + v.id, "DELETE");
              }
              draftValues.splice(index, 1);
              S.dirty = true;
              paintValues();
            })),
      );
      S.sortable(container, "[data-value-index]", (from, to) =>
        S.run(null, async () => {
          const moved = draftValues.splice(from, 1)[0];
          draftValues.splice(to, 0, moved);
          paintValues();
          if (draftValues.every((v) => v.id)) {
            await S.request(
              `/groups/${selected}/values/reorder`,
              "POST",
              draftValues.map((v) => v.id),
            );
            const all = await S.catalog();
            for (const v of draftValues) {
              const latest = S.group(selected).values.find(
                (x) => x.id === v.id,
              );
              v.version = latest.version;
            }
            model.version = S.group(selected).version;
            S.dirty = container._pmsDirtyBeforeDrag;
            S.toast("옵션 순서를 저장했습니다.");
          }
        }),
      );
    }
    paintList();
    const requestedId = initialGroupId || Number(new URLSearchParams(location.search).get("groupId"));
    open(S.groups.some((g) => g.id === requestedId) ? requestedId : S.groups[0]?.id || null);
  };
  S.groupSettingsDialog = async function (groupId, refreshed = () => {}) {
    const before = S.dirty;
    const d = S.dialog("공통 그룹·옵션 등록 내용 수정", '<p class="pms-help">그룹과 규격 옵션의 공통 정보를 편집합니다. 규격 제품에는 변경한 표시명·질문·안내·이미지가 적용됩니다. 비규격 제품의 질문·답변·안내·제품별 이미지는 해당 제품의 프로세스에서 수정합니다. 사용 중인 비규격 공통 그룹의 설정·이미지는 조회만 가능합니다.</p><div data-group-inspector class="pm-group-inspector"></div>', {
      onClose: () => { S.dirty = before; Promise.resolve(refreshed()).catch((e) => S.toast(e.message)); },
    });
    await S.groupsPage(S.$("[data-group-inspector]", d), groupId);
  };
})(window.PMS);
