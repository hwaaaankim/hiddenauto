(function(S){
  'use strict';
  const list=x=>x||[];
  // Trace outgoing dependencies in saved schema. Price formulas and guidance do not reset answers.
  S.questionAffectsFollowing = (process,key) => {
    if(!process||!key)return true;
    const references=value=>{
      if(Array.isArray(value))return value.some(references);
      if(!value||typeof value!=='object')return false;
      return Object.entries(value).some(([name,v])=>(['groupKey','sourceKey','questionKey'].includes(name)&&v===key)||references(v));
    };
    if(list(process.rules).some(rule=>references(rule.conditions)&&list(rule.actions).some(a=>a.targetKey!==key)))return true;
    if(list(process.inputLimits).some(limit=>limit.targetKey!==key&&references(limit)))return true;
    if(list(process.questions).some(q=>q.key!==key&&list(q.choices).some(c=>references(c.numericValue))))return true;
    if(Object.entries(process.diagrams||{}).some(([target,config])=>target!==key&&references(config)))return true;
    return false;
  };
  S.editSingleAnswer = ({state,answers,evaluation,completed,assets,process,evaluate,onCommit,isCurrent,onBusy=()=>{},testOnly=false}) => {
    const q={...state.question,choices:list(state.question.choices).filter(c=>state.allowed.includes(c.key)),fields:list(state.question.fields).filter(f=>state.allowed.includes(f.key))};
    const dirtyBefore=S.dirty;
    let draft=S.copy(answers[q.key]||state.answer),uploads=0,saving=false,live=true;
    const dialog=S.dialog((q.question||q.labels.customer)+' · 답변 수정',`<p class="pms-help">이 질문만 수정합니다. 뒤에서 완료한 답변은 유지하며 가격을 다시 계산합니다. 적용 전까지 기존 구성은 그대로 보존됩니다.</p><div data-single-answer data-control="${S.e(q.control)}">${S.inputAnswer(q,draft,false,assets,testOnly)}</div><p data-edit-status role="alert" class="pms-error" hidden></p>`,{foot:'<button type="button" data-edit-cancel>취소</button><button type="button" data-edit-save class="primary">수정 적용</button>',onClose:()=>{live=false;S.dirty=dirtyBefore;}});
    dialog.classList.add('pm-single-answer-dialog');
    const box=dialog.querySelector('[data-single-answer]'),save=dialog.querySelector('[data-edit-save]'),status=dialog.querySelector('[data-edit-status]'),cancel=dialog.querySelector('[data-edit-cancel]');
    const showError=message=>{status.textContent=message;status.hidden=!message;};
    const setBusy=()=>{save.disabled=saving||uploads>0;cancel.disabled=saving||uploads>0;dialog.querySelector('[data-close]').disabled=saving||uploads>0;box.inert=saving;save.textContent=saving?'변경 내용을 확인하고 있습니다…':uploads?'파일 업로드 중…':'수정 적용';};
    dialog.addEventListener('cancel',event=>{if(saving||uploads)event.preventDefault();});
    cancel.onclick=()=>dialog.close();S.bindMedia(dialog);
    S.bindEqualInputs(box,q,process,answers,draft,[],answers,value=>{draft=value;});
    box.querySelectorAll('input[aria-required],textarea[aria-required]').forEach(input=>{input.required=!!state.required&&input.getAttribute('aria-required')==='true';});
    S.answerFileEvents(box,q,draft,assets,{testOnly,uploadPath:S.base+'/assets/stage',isCurrent:()=>live&&isCurrent(),saveLabel:'수정 적용 시 선택한 구성에 연결됩니다.',onChange:value=>{draft=value;S.dirty=dirtyBefore;},onBusy:on=>{uploads=Math.max(0,uploads+(on?1:-1));setBusy();},onError:showError});
    save.onclick=async()=>{
      if(saving||uploads)return;showError('');
      if(!isCurrent()){showError('제품 화면이 변경되었습니다. 창을 닫고 현재 제품에서 다시 수정해 주세요.');return;}
      for(const field of box.querySelectorAll('input[data-answer-field]:not(:disabled),textarea[data-answer-field]:not(:disabled)'))if(!field.reportValidity())return;
      const next=S.copy(answers);next[q.key]=S.readAnswer(box,q,draft);saving=true;setBusy();onBusy(true);
      try{
        const result=await evaluate(next);if(!live||!isCurrent())throw Error('제품 화면이 변경되었습니다. 현재 제품에서 다시 수정해 주세요.');
        const fresh=result.questions.find(s=>s.question.key===q.key);
        if(!fresh?.visible||fresh.errors.length)throw Error(fresh?.errors.join(' / ')||'현재 조건에서 이 답변을 사용할 수 없습니다.');
        for(const key of completed.filter(k=>k!==q.key)){
          const before=evaluation.questions.find(s=>s.question.key===key),after=result.questions.find(s=>s.question.key===key);
          if(!after?.visible||after.errors.length||before.required!==after.required||JSON.stringify([...before.allowed].sort())!==JSON.stringify([...after.allowed].sort()))
            throw Error('이 변경은 다른 질문의 조건에 영향을 줍니다. 창을 닫고 이 질문부터 다시 선택해 주세요.');
        }
        await onCommit(next,result);dialog.close();
      }catch(error){if(live)showError(error.message||'변경을 적용하지 못했습니다.');}
      finally{saving=false;if(live){setBusy();if(!isCurrent())dialog.close();}onBusy(false);}
    };
    return dialog;
  };
  S.editStandardSelection = ({q,selectedKey,assets,match,onSave,onReset,isCurrent,onBusy=()=>{}}) => {
    const selected=q.options.find(o=>o.key===selectedKey),choice=S.isChoice(q.control);
    const markup=choice?(q.options.some(o=>o.absent)?`<label class="pms-check"><input type="checkbox" data-edit-absent ${selected?.absent?'checked':''}>이 항목 해당 없음</label>`:'')+S.inputAnswer(q,{choices:selected?.choices||[],fields:selected?.inputs||{}},false,assets):`<label><span>등록된 답변</span><select data-registered-option>${q.options.map(o=>`<option value="${S.e(o.key)}" ${o.key===selectedKey?'selected':''}>${S.e(o.label)}</option>`).join('')}</select></label>`;
    const dialog=S.dialog((q.question||q.label)+' · 답변 수정',`<p class="pms-help">가능한 경우 뒤에서 선택한 답변을 유지합니다. 변경한 옵션과 조합할 수 없는 경우에는 이 단계 이후를 다시 선택합니다.</p><div data-standard-edit>${markup}</div><p role="alert" class="pms-error" data-edit-error hidden></p>`,{foot:'<button type="button" data-force-reset>이 질문부터 다시 선택</button><button type="button" data-standard-save class="primary">수정 적용</button>'});
    const box=dialog.querySelector('[data-standard-edit]'),save=dialog.querySelector('[data-standard-save]'),reset=dialog.querySelector('[data-force-reset]'),error=dialog.querySelector('[data-edit-error]');
    let busy=false;S.bindMedia(dialog);
    const absent=box.querySelector('[data-edit-absent]');
    if(absent){
      const toggle=()=>{box.querySelector('.pm-answer-choices').inert=absent.checked;};
      absent.onchange=toggle;toggle();
    }
    reset.onclick=()=>{if(!busy){if(!isCurrent()){error.textContent='제품 화면이 변경되었습니다. 창을 닫고 현재 제품에서 다시 수정해 주세요.';error.hidden=false;return;}dialog.close();onReset();}};
    dialog.addEventListener('cancel',event=>{if(busy)event.preventDefault();});
    save.onclick=async()=>{
      if(busy)return;error.hidden=true;
      if(!isCurrent()){error.textContent='제품 화면이 변경되었습니다. 창을 닫고 다시 수정해 주세요.';error.hidden=false;return;}
      const answer=choice?(box.querySelector('[data-edit-absent]')?.checked?q.options.find(o=>o.absent):match(q,S.readAnswer(box,q))):q.options.find(o=>o.key===box.querySelector('[data-registered-option]').value);
      if(!answer){error.textContent='등록된 규격 조합과 일치하는 답변을 선택해 주세요.';error.hidden=false;return;}
      busy=true;onBusy(true);save.disabled=reset.disabled=true;dialog.querySelector('[data-close]').disabled=true;box.inert=true;
      try{await onSave(answer);dialog.close();}catch(problem){error.textContent=problem.message;error.hidden=false;}
      finally{busy=false;save.disabled=reset.disabled=false;dialog.querySelector('[data-close]').disabled=false;box.inert=false;if(!isCurrent())dialog.close();onBusy(false);}
    };
  };
})(window.PMS);
