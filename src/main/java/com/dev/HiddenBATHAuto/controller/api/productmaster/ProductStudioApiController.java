package com.dev.HiddenBATHAuto.controller.api.productmaster;

import static com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductMasterDtos.ApiResponse;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import com.dev.HiddenBATHAuto.service.productmaster.*;
import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/api/product-master/studio")
@PreAuthorize("hasRole('ADMIN')")
public class ProductStudioApiController {
  private final ProductStudioAttributeService attributes;
  private final ProductStudioService service;
  private final ProductStudioAssetService assets;
  private final ProductStudioCustomerService customer;
  private final ProductOrderCompanyService orderCompanies;
  private final ProductStorefrontService storefront;
  private final ProductSeriesPresentationService seriesPresentations;
  private final SeriesOrderService seriesOrder;
  private final SeriesImages images;

  @GetMapping("/series-images/{custom}/{category}/{series}")
  public ApiResponse<?> gallery(@PathVariable boolean custom,@PathVariable long category,@PathVariable long series){
    return ApiResponse.ok(images.list(custom,category,series));
  }
  @PostMapping(value="/series-images/{custom}/{category}/{series}", headers="X-Series-Editor=1", consumes="multipart/form-data")
  public ApiResponse<?> gallerySave(@PathVariable boolean custom,@PathVariable long category,@PathVariable long series,
      @RequestParam String before,@RequestParam String order,@RequestParam(required=false) List<MultipartFile> files){
    return ApiResponse.ok(images.save(custom,category,series,before,order,files==null?List.of():files));
  }
  @GetMapping("/assets/series/{product}/{image}")
  public ResponseEntity<byte[]> seriesImage(@PathVariable long product,@PathVariable String image){
    return images.file(product,image);
  }
  @GetMapping("/series-order")
  public ApiResponse<?> seriesOrder(@RequestParam("custom") boolean custom) {
    return ApiResponse.ok(seriesOrder.list(custom));
  }
  @PutMapping("/series-order")
  public ApiResponse<?> saveSeriesOrder(@RequestParam("custom") boolean custom,
      @RequestBody List<SeriesOrderService.Change> changes) {
    return ApiResponse.ok(seriesOrder.save(custom,changes));
  }
  @GetMapping("/series-presentations")
  public ApiResponse<?> seriesPresentations() { return ApiResponse.ok(seriesPresentations.all()); }
  @PutMapping("/series-presentations")
  public ApiResponse<?> saveSeriesPresentations(@RequestBody List<ProductSeriesPresentationService.Edit> edits, Principal actor) {
    return ApiResponse.ok(seriesPresentations.save(edits,actor.getName()));
  }
  private final com.dev.HiddenBATHAuto.repository.productmaster.ProductMasterRepository products;

  private final SubcategoryMembers categoryMembers;

  @GetMapping("/subcategories")
  public ApiResponse<?> subcategories() { return ApiResponse.ok(categoryMembers.categories()); }
  @GetMapping("/subcategories/candidates")
  public ApiResponse<?> candidates() { return ApiResponse.ok(categoryMembers.candidates()); }
  @PutMapping("/products/{id}/subcategories")
  public ApiResponse<?> updateCategories(@PathVariable Long id,@RequestBody ProductStudioService.CategoryUpdate edit,Principal actor) {
    service.updateCategories(id,edit,actor.getName());
    return ApiResponse.ok(true);
  }
  @GetMapping("/products/{id}/category-members")
  public ApiResponse<?> assigned(@PathVariable Long id) { return ApiResponse.ok(categoryMembers.assigned(id)); }
  @PutMapping("/subcategories/{id}")
  public ApiResponse<?> saveCategory(@PathVariable Long id,@RequestBody SubcategoryMembers.Edit edit, Principal actor) {
    categoryMembers.edit(id,edit,actor.getName());
    return ApiResponse.ok(true);
  }
  @DeleteMapping("/subcategories/{id}")
  public ApiResponse<?> deleteCategory(@PathVariable Long id,Principal actor) {
    throw outdatedEditor();
  }

  @GetMapping("/summary")
  public ApiResponse<java.util.Map<String, Long>> summary() {
    return ApiResponse.ok(
        java.util.Map.of(
            "standard",
            products.countByNonStandard(false),
            "custom",
            products.countByNonStandard(true),
            "draft",
            products.countByNonStandardAndStatus(
                true, com.dev.HiddenBATHAuto.enums.productmaster.ProductMasterStatus.DRAFT)));
  }

  private final com.dev.HiddenBATHAuto.service.productmaster.ProductInventoryService inventory;

  @PostMapping("/bootstrap")
  public ApiResponse<List<GroupView>> bootstrap(Principal p) {
    return ApiResponse.ok(attributes.bootstrap(p.getName()));
  }

  @GetMapping("/groups")
  public ApiResponse<List<GroupView>> groups() {
    return ApiResponse.ok(attributes.catalog());
  }

  @GetMapping("/customer-collections")
  public ApiResponse<List<ProductStorefrontService.Collection>> collections(
      @RequestParam(defaultValue = "false") boolean nonStandard) {
    return ApiResponse.ok(storefront.collections(nonStandard));
  }

  @GetMapping("/customer-series/{id}")
  public ApiResponse<ProductStorefrontService.SeriesDetail> series(@PathVariable Long id) {
    return ApiResponse.ok(storefront.series(id));
  }

  @PostMapping("/customer-series/{id}/configure")
  public ApiResponse<ProductStorefrontService.Configuration> configure(@PathVariable Long id,
      @RequestBody java.util.Map<Long, String> selections) {
    return ApiResponse.ok(storefront.configure(id, selections));
  }

  @GetMapping("/customer-showroom")
  public ApiResponse<List<ProductStudioCustomerService.ShowroomSection>> showroom(
      @RequestParam(defaultValue = "false") boolean nonStandard) {
    return ApiResponse.ok(customer.showroom(nonStandard));
  }

  @GetMapping("/customer-showroom/page")
  public ApiResponse<ProductStudioCustomerService.ShowroomPage> showroomPage(
      @RequestParam(defaultValue = "false") boolean nonStandard,
      @RequestParam(required = false) String category,
      @RequestParam(required = false) String subcategory,
      @RequestParam(required = false) String series,
      @RequestParam(defaultValue = "0") int offset,
      @RequestParam(defaultValue = "false") boolean includeNavigation) {
    return ApiResponse.ok(customer.showroomPage(nonStandard, category, subcategory, series,
        offset, includeNavigation));
  }

  @PostMapping("/customer-browse")
  public ApiResponse<com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioCustomerDtos.BrowseResult> browse(
      @RequestBody com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioCustomerDtos.BrowseRequest request) {
    return ApiResponse.ok(customer.browse(request, true));
  }

  @PostMapping("/groups/editor")
  public ApiResponse<GroupView> saveEditor(@RequestBody ProductStudioAttributeService.GroupBatch batch, Principal p) {
    return ApiResponse.ok(attributes.saveEditor(batch,p.getName()));
  }

  @PostMapping("/groups/sort")
  public ApiResponse<?> sortGroups(@RequestBody ProductStudioAttributeService.SortEdit change, Principal p) {
    return ApiResponse.ok(attributes.sortGroups(change,p.getName()));
  }

  @PostMapping("/groups/{id}/values/sort")
  public ApiResponse<?> sortValues(@PathVariable Long id, @RequestBody ProductStudioAttributeService.SortEdit change, Principal p) {
    return ApiResponse.ok(attributes.sortValues(id,change,p.getName()));
  }

  @GetMapping("/{scope:groups|values|subcategories}/{id}/removal")
  public ApiResponse<?> removal(@PathVariable String scope, @PathVariable Long id) {
    return ApiResponse.ok(attributes.removal("groups".equals(scope),id));
  }

  @PostMapping("/{scope:groups|values|subcategories}/{id}/remove")
  public ApiResponse<?> remove(@PathVariable String scope, @PathVariable Long id,
      @RequestBody ProductStudioAttributeService.Removal expected, Principal p) {
    if ("subcategories".equals(scope)) attributes.confirmedCategoryRemoval(id,expected,p.getName());
    else attributes.confirmedRemoval("groups".equals(scope),id,expected,p.getName());
    return ApiResponse.ok(true);
  }

  // Pre-deployment tabs submit several independent writes without file snapshots.
  // Reject the very first mutation so no partial editor save can commit.
  private static IllegalStateException outdatedEditor() {
    return new IllegalStateException("제품 관리 화면이 업데이트되었습니다. 요청이 반영되지 않았습니다. 입력 내용을 복사한 뒤 새로고침하고 다시 시도해 주세요.");
  }

  @PostMapping("/groups")
  public ApiResponse<GroupView> group(@RequestBody GroupEdit r, Principal p) {
    throw outdatedEditor();
  }

  @DeleteMapping("/groups/{id}")
  public ApiResponse<Void> deleteGroup(@PathVariable Long id, Principal p) {
    throw outdatedEditor();
  }

  @PostMapping("/groups/reorder")
  public ApiResponse<List<GroupView>> reorderGroups(@RequestBody List<Long> ids, Principal p) {
    throw outdatedEditor();
  }

  @PostMapping("/groups/{id}/values")
  public ApiResponse<List<ValueView>> values(
      @PathVariable Long id, @RequestBody List<ValueEdit> r, Principal p) {
    throw outdatedEditor();
  }

  @PostMapping("/groups/{id}/values/batch")
  public ApiResponse<List<ValueView>> optionBatch(
      @PathVariable Long id, @RequestBody ProductStudioAttributeService.OptionBatch batch, Principal p) {
    return ApiResponse.ok(attributes.saveOptionBatch(id, batch, p.getName()));
  }

  @DeleteMapping("/values/{id}")
  public ApiResponse<Void> deleteValue(@PathVariable Long id, Principal p) {
    throw outdatedEditor();
  }

  @PostMapping("/groups/{id}/values/reorder")
  public ApiResponse<GroupView> reorderValues(
      @PathVariable Long id, @RequestBody List<Long> ids, Principal p) {
    throw outdatedEditor();
  }

  @PostMapping("/preview")
  public ApiResponse<Preview> preview(@RequestBody GenerateRequest r) {
    return ApiResponse.ok(service.preview(r));
  }

  @PostMapping("/register")
  public ApiResponse<List<Long>> register(@RequestBody RegisterRequest r, Principal p) {
    return ApiResponse.ok(service.register(r, p.getName()));
  }

  @PostMapping("/products/search")
  public ApiResponse<ProductPage> search(@RequestBody ProductFilter r) {
    return ApiResponse.ok(service.search(r));
  }

  @GetMapping("/products/{id}")
  public ApiResponse<ProductView> detail(@PathVariable Long id) {
    return ApiResponse.ok(service.detail(id));
  }

  @PutMapping("/products/{id}")
  public ApiResponse<ProductView> update(
      @PathVariable Long id, @RequestBody ProductEdit r, Principal p) {
    return ApiResponse.ok(service.update(id, r, p.getName()));
  }

  @GetMapping("/order-companies/search")
  public ApiResponse<?> orderCompanySearch(@RequestParam(defaultValue = "") String keyword) {
    return ApiResponse.ok(orderCompanies.search(keyword));
  }

  @GetMapping("/products/{id}/order-companies")
  public ApiResponse<?> orderCompanies(@PathVariable Long id) {
    return ApiResponse.ok(orderCompanies.policy(id));
  }

  @PutMapping("/products/{id}/order-companies")
  public ApiResponse<?> saveOrderCompanies(@PathVariable Long id,
      @RequestBody ProductOrderCompanyService.Edit edit, Principal actor) {
    return ApiResponse.ok(orderCompanies.save(id, edit, actor.getName()));
  }

  public record UnitPriceEdit(Long version, BigDecimal unitPrice) {}

  @PutMapping("/products/{id}/summary-options")
  public ApiResponse<ProductView> summaryOptions(@PathVariable Long id,@RequestBody SummaryEdit edit,Principal actor) {
    return ApiResponse.ok(service.saveSummary(id,edit,actor.getName()));
  }

  @PutMapping("/products/{id}/unit-price")
  public ApiResponse<ProductView> updateUnitPrice(
      @PathVariable Long id, @RequestBody UnitPriceEdit r, Principal p) {
    if (r == null) throw new IllegalArgumentException("수정할 제품 단가를 입력해 주세요.");
    return ApiResponse.ok(service.updateUnitPrice(id, r.version(), r.unitPrice(), p.getName()));
  }

  public record FaqLinkEdit(Long version, Long faqTopicId) {}

  @PutMapping("/products/{id}/faq")
  public ApiResponse<ProductView> updateFaq(
      @PathVariable Long id, @RequestBody FaqLinkEdit r, Principal p) {
    if (r == null) throw new IllegalArgumentException("FAQ 연결 정보를 입력해 주세요.");
    return ApiResponse.ok(service.updateFaq(id, r.version(), r.faqTopicId(), p.getName()));
  }

  public record DiagramValidation(Process process, String questionKey,
      com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.Config config) {}

  @PostMapping("/validate-diagram")
  public ApiResponse<Boolean> validateDiagram(@RequestBody DiagramValidation r) {
    if (r == null || r.process() == null || r.questionKey() == null)
      throw new IllegalArgumentException("도면 설정과 질문이 필요합니다.");
    com.dev.HiddenBATHAuto.service.productmaster.ProductDiagramEngine.config(r.process(), r.questionKey(), r.config());
    return ApiResponse.ok(true);
  }

  @PostMapping("/products/{id}/validate")
  public ApiResponse<Validation> validate(@PathVariable Long id, @RequestBody Process r) {
    return ApiResponse.ok(service.validateProcess(id, r));
  }

  @PostMapping("/products/{id}/validate-structure")
  public ApiResponse<Validation> validateStructure(@PathVariable Long id, @RequestBody Process r) {
    return ApiResponse.ok(service.validateProcessStructure(id, r));
  }

  @PostMapping("/products/{id}/evaluate")
  public ApiResponse<Evaluation> evaluate(
      @PathVariable Long id, @RequestBody EvaluateRequest r, Principal p) {
    return ApiResponse.ok(service.evaluate(id, r, p.getName()));
  }

  @PostMapping("/products/{id}/customer-evaluate")
  public ApiResponse<Evaluation> customerEvaluate(
      @PathVariable Long id, @RequestBody java.util.Map<String, Answer> answers, Principal p) {
    return ApiResponse.ok(service.evaluateCustomerPreview(id, answers, p.getName()));
  }

  @PutMapping("/products/{id}/option-badges")
  public ApiResponse<ProductView> optionBadges(@PathVariable Long id, @RequestBody OptionBadgesSave save, Principal actor) {
    return ApiResponse.ok(service.saveOptionBadges(id,save,actor.getName()));
  }

  @PutMapping("/products/{id}/process")
  public ApiResponse<ProductView> process(
      @PathVariable Long id, @RequestBody ProcessSave r, Principal p) {
    return ApiResponse.ok(service.saveProcess(id, r, p.getName()));
  }

  @PostMapping(value = "/assets/stage", consumes = "multipart/form-data")
  public ApiResponse<List<AssetView>> stage(
      @RequestPart("files") List<MultipartFile> files, Principal p) {
    return ApiResponse.ok(assets.stage(files, p.getName()));
  }

  @PutMapping("/assets/{type}/{id}")
  public ApiResponse<List<AssetView>> attach(
      @PathVariable String type,
      @PathVariable Long id,
      @RequestBody List<String> ids,
      Principal p) {
    if ("GROUP".equals(type) || "VALUE".equals(type)) throw outdatedEditor();
    return ApiResponse.ok(service.attachAssets(type, id, ids, p.getName()));
  }

  @GetMapping("/assets/{id}")
  public ResponseEntity<Resource> content(
      @PathVariable String id,
      @RequestParam(defaultValue = "false") boolean download,
      Principal p) {
    var file = assets.require(id);
    if (file.getOwnerType().equals("STAGED") && !file.getCreatedBy().equals(p.getName()))
      throw new java.util.NoSuchElementException("첨부파일이 없습니다.");
    return assets.content(file, download);
  }

  @GetMapping("/products/{id}/stock")
  public ApiResponse<com.dev.HiddenBATHAuto.dto.productmaster.ProductMasterDtos.StockView> stock(
      @PathVariable Long id) {
    return ApiResponse.ok(inventory.detail(id));
  }

  @PostMapping("/products/{id}/stock")
  public ApiResponse<com.dev.HiddenBATHAuto.dto.productmaster.ProductMasterDtos.StockView>
      adjustStock(
          @PathVariable Long id,
          @RequestBody
              com.dev.HiddenBATHAuto.dto.productmaster.ProductMasterDtos.StockAdjustmentRequest
                  request,
          Principal principal) {
    return ApiResponse.ok(inventory.adjust(id, request, principal.getName()));
  }

  @PostMapping("/products/{id}/stock/{movementId}/void")
  public ApiResponse<com.dev.HiddenBATHAuto.dto.productmaster.ProductMasterDtos.StockView>
      voidStock(
          @PathVariable Long id,
          @PathVariable Long movementId,
          @RequestBody
              com.dev.HiddenBATHAuto.dto.productmaster.ProductMasterDtos.VoidStockMovementRequest
                  request,
          Principal principal) {
    return ApiResponse.ok(
        inventory.voidMovement(id, movementId, request.reason(), principal.getName()));
  }
}
