package com.dev.HiddenBATHAuto.service.productmaster;

import com.dev.HiddenBATHAuto.enums.productmaster.ProductAttributeRole;
import com.dev.HiddenBATHAuto.model.productmaster.ProductAttributeValue;
import com.dev.HiddenBATHAuto.model.productmaster.ProductSeriesPresentation;
import com.dev.HiddenBATHAuto.repository.productmaster.ProductAttributeValueRepository;
import com.dev.HiddenBATHAuto.repository.productmaster.ProductSeriesPresentationRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A category/series storefront label, independent of actual SKU prices and custom pricing. */
@Service @RequiredArgsConstructor @Transactional(readOnly = true)
public class ProductSeriesPresentationService {
  private final ProductSeriesPresentationRepository repository;
  private final ProductAttributeValueRepository values;
  private final jakarta.persistence.EntityManager entityManager;
  private final ProductStudioJson json;
  public record Edit(Long categoryValueId, Long seriesValueId, BigDecimal price, String suffix, Long version, List<String> sizes) {}
  public record View(Long categoryValueId, Long seriesValueId, String categoryKey, String seriesKey, BigDecimal price, String suffix, long version, List<String> sizes) {}
  public List<View> all() {
    var rows = repository.findAll();
    Set<Long> ids = new HashSet<>();
    rows.forEach(row -> { ids.add(row.getCategoryValueId()); ids.add(row.getSeriesValueId()); });
    if (ids.isEmpty()) return List.of();
    Map<Long,ProductAttributeValue> options = values.findAllWithGroupByIdIn(ids).stream().collect(Collectors.toMap(ProductAttributeValue::getId,v->v));
    return rows.stream().filter(row -> options.containsKey(row.getCategoryValueId()) && options.containsKey(row.getSeriesValueId()))
        .map(row -> new View(row.getCategoryValueId(),row.getSeriesValueId(),options.get(row.getCategoryValueId()).getValueCode(),options.get(row.getSeriesValueId()).getValueCode(),row.getPrice(),row.getSuffix(),row.getRowVersion(),json.list(row.getAvailableSizesJson(),String.class))).toList();
  }
  public Map<String,View> index() {
    // Showroom paths use numeric option IDs, including in the series detail response.
    return all().stream().collect(Collectors.toMap(v -> v.categoryValueId()+"|"+v.seriesValueId(),v->v));
  }
  @Transactional
  public List<View> save(List<Edit> edits, String actor) {
    if (edits == null || edits.isEmpty() || edits.size() > 10000) throw new IllegalArgumentException("표시가격은 한 번에 1~10,000개 조합까지 저장해 주세요.");
    Set<Long> ids = new HashSet<>();
    for (Edit edit : edits) {
      if (edit == null || edit.categoryValueId() == null || edit.seriesValueId() == null) throw new IllegalArgumentException("대분류와 시리즈를 확인해 주세요.");
      ids.add(edit.categoryValueId()); ids.add(edit.seriesValueId());
    }
    // Lock category and series definitions in stable order to serialize competing first inserts.
    Map<Long,ProductAttributeValue> options = values.findAllWithGroupByIdIn(ids).stream().collect(Collectors.toMap(ProductAttributeValue::getId,v->v));
    options.values().stream().sorted(Comparator.comparing(ProductAttributeValue::getId)).forEach(v -> entityManager.lock(v,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE));
    Set<String> seen = new HashSet<>();
    for (Edit edit : edits.stream().sorted(Comparator.comparing(Edit::categoryValueId).thenComparing(Edit::seriesValueId)).toList()) {
      ProductAttributeValue category = options.get(edit.categoryValueId()), series = options.get(edit.seriesValueId());
      if (category == null || series == null || category.getGroup().getSystemRole() != ProductAttributeRole.CATEGORY || series.getGroup().getSystemRole() != ProductAttributeRole.SERIES)
        throw new IllegalArgumentException("현재 등록된 대분류·시리즈 보기로 설정해 주세요.");
      if (!seen.add(edit.categoryValueId()+":"+edit.seriesValueId())) throw new IllegalArgumentException("표시가격 조합이 중복되었습니다.");
      if (edit.price() != null && (edit.price().signum() < 0 || edit.price().compareTo(new BigDecimal("1000000000000")) > 0 || edit.price().stripTrailingZeros().scale() > 0))
        throw new IllegalArgumentException("대표가격은 0~1,000,000,000,000원의 정수로 입력해 주세요.");
      String suffix = edit.suffix() == null ? "" : edit.suffix().trim();
      if (suffix.codePointCount(0,suffix.length()) > 30 || suffix.codePoints().anyMatch(Character::isISOControl)) throw new IllegalArgumentException("대표가격 문구는 줄바꿈 없이 30글자까지 입력해 주세요.");
      var existing = repository.findByCategoryValueIdAndSeriesValueId(edit.categoryValueId(),edit.seriesValueId());
      if (existing.isPresent() && !Objects.equals(edit.version(),existing.get().getRowVersion()) || existing.isEmpty() && edit.version() != null)
        throw new IllegalStateException("다른 관리자가 대표가격을 변경했습니다. 화면을 새로 열어 확인해 주세요.");
      ProductSeriesPresentation row = existing.orElseGet(ProductSeriesPresentation::new);
      row.setCategoryValueId(edit.categoryValueId()); row.setSeriesValueId(edit.seriesValueId());
      // Missing on older price-only requests. An explicit empty array clears the sizes.
      if(edit.sizes()!=null) {
        Set<String> sizes=new LinkedHashSet<>();
        for(String raw:edit.sizes()){
          String size=raw==null?"":raw.strip();
          if(size.isBlank() || size.codePointCount(0,size.length())>80 || size.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException(category.getCustomerLabel()+" / "+series.getCustomerLabel()+" 가능사이즈는 줄바꿈 없이 1~80자로 입력해 주세요.");
          if(!sizes.add(size))throw new IllegalArgumentException(series.getCustomerLabel()+"의 가능사이즈 ["+size+"]가 중복되었습니다.");
        }
        row.setAvailableSizesJson(sizes.isEmpty()?null:json.write(sizes));
      }
      row.setPrice(edit.price()); row.setSuffix(suffix); row.setUpdatedBy(actor); row.setUpdatedAt(LocalDateTime.now());
      repository.save(row);
    }
    repository.flush();
    return all();
  }
}
