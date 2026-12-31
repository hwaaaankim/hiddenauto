package com.dev.HiddenBATHAuto.orderv2.model.task;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.hibernate.Hibernate;

import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.model.auth.TeamCategory;
import com.dev.HiddenBATHAuto.orderv2.model.caculate.DeliveryMethod;
import com.dev.HiddenBATHAuto.orderv2.utils.DeliveryAddressNormalizationUtil;
import com.dev.HiddenBATHAuto.orderv2.utils.KoreanAdministrativeRegionNormalizer;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

@Entity
@Table(name = "tb_v2_order")
@Getter
@Setter
@ToString(onlyExplicitlyIncluded = true)
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @ToString.Include
    private Long id;

    @ManyToOne
    private Task task;

    @Column(nullable = false)
    private boolean standard = false;

    @Column(name = "mirror_cutting_product", nullable = false)
    private boolean mirrorCuttingProduct = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_category_id")
    private TeamCategory productCategory;

    @Column(name = "zip_code", length = 20)
    private String zipCode;

    private String doName;
    private String siName;
    private String guName;

    private String roadAddress;

    @Column(name = "jibun_address", length = 255)
    private String jibunAddress;

    public void setRoadAddress(String value) {
        if (!java.util.Objects.equals(this.roadAddress, value)) this.jibunAddress = null;
        this.roadAddress = value;
    }

    public void setSiteRoadAddress(String value) {
        if (!java.util.Objects.equals(this.siteRoadAddress, value)) this.siteJibunAddress = null;
        this.siteRoadAddress = value;
    }

    @Column(name = "site_jibun_address", length = 255)
    private String siteJibunAddress;

    @Transient
    public String getActualDeliveryJibunAddress() {
        return hasMeaningfulSiteDeliveryAddress() ? siteJibunAddress : jibunAddress;
    }
    private String detailAddress;

    @Column(name = "site_zip_code", length = 20)
    private String siteZipCode;

    @Column(name = "site_do_name", length = 50)
    private String siteDoName;

    @Column(name = "site_si_name", length = 50)
    private String siteSiName;

    @Column(name = "site_gu_name", length = 50)
    private String siteGuName;

    @Column(name = "site_road_address", length = 255)
    private String siteRoadAddress;

    @Column(name = "site_detail_address", length = 255)
    private String siteDetailAddress;

    @Column(nullable = false)
    private int quantity = 0;

    @Column(nullable = false)
    private int productCost = 0;

    @Column(name = "supply_price", nullable = false)
    private int supplyPrice = 0;

    @Column(name = "total_amount", nullable = false)
    private int totalAmount = 0;

    @Column(name = "packing_cost", nullable = false)
    private int packingCost = 0;

    @Column(name = "delivery_cost", nullable = false)
    private int deliveryCost = 0;

    private String orderComment;

    private LocalDateTime preferredDeliveryDate;

    @Column(name = "orderer_name", length = 50)
    private String ordererName;

    @Column(name = "orderer_phone", length = 30)
    private String ordererPhone;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "delivery_method_id")
    private DeliveryMethod deliveryMethod;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    @Lob
    @Column(name = "dispatch_complete_message", nullable = true)
    private String dispatchCompleteMessage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_production_team_category_id", nullable = true)
    private TeamCategory assignedProductionTeam;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_delivery_team_category_id", nullable = true)
    private TeamCategory assignedDeliveryTeam;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_production_handler_id", nullable = true)
    private Member assignedProductionHandler;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_delivery_handler_id", nullable = true)
    private Member assignedDeliveryHandler;

    @OneToOne(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private OrderItem orderItem;

    @OneToOne(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private OrderCheckStatus checkStatus;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderHistory> historyLogs;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderImage> orderImages = new ArrayList<>();

    @Lob
    @Column(name = "admin_memo", nullable = true)
    private String adminMemo;

    private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime updatedAt;

    /**
     * 주문 주소의 시/도 값은 저장 경로와 무관하게 프로젝트 표준 명칭으로 유지합니다.
     * 예: 경기 -> 경기도, 강원 -> 강원특별자치도
     */
    public void setDoName(String doName) {
        this.doName = normalizeProvincePreservingNull(doName);
    }

    public void setSiteDoName(String siteDoName) {
        this.siteDoName = normalizeProvincePreservingNull(siteDoName);
    }

    @PrePersist
    @PreUpdate
    private void normalizeProvinceNamesBeforeSave() {
        this.doName = normalizeProvincePreservingNull(this.doName);
        this.siteDoName = normalizeProvincePreservingNull(this.siteDoName);
    }

    private String normalizeProvincePreservingNull(String value) {
        if (value == null) {
            return null;
        }
        return KoreanAdministrativeRegionNormalizer.canonicalProvinceName(value);
    }

    /**
     * 현장주소가 실제로 입력되어 있으면 현장주소를, 아니면 기본주소를 실제 배송지로 사용합니다.
     */
    @Transient
    public boolean hasMeaningfulSiteDeliveryAddress() {
        return DeliveryAddressNormalizationUtil.hasAnyMeaningfulAddressText(
                siteDoName,
                siteSiName,
                siteGuName,
                siteRoadAddress,
                siteDetailAddress
        );
    }

    @Transient
    public String getActualDeliveryAddressKey() {
        return buildActualDeliveryAddressValue().key();
    }

    @Transient
    public String getActualDeliveryAddressDisplay() {
        return buildActualDeliveryAddressValue().display();
    }

    private DeliveryAddressNormalizationUtil.AddressValue buildActualDeliveryAddressValue() {
        if (hasMeaningfulSiteDeliveryAddress()) {
            return DeliveryAddressNormalizationUtil.build(
                    siteZipCode,
                    siteDoName,
                    siteSiName,
                    siteGuName,
                    siteRoadAddress,
                    siteDetailAddress
            );
        }

        return DeliveryAddressNormalizationUtil.build(
                zipCode,
                doName,
                siName,
                guName,
                roadAddress,
                detailAddress
        );
    }

    public void setOrderItem(OrderItem orderItem) {
        this.orderItem = orderItem;
        if (orderItem != null) {
            orderItem.setOrder(this);
        }
    }

    public void addOrderImage(OrderImage image) {
        if (image == null) {
            return;
        }
        if (this.orderImages == null) {
            this.orderImages = new ArrayList<>();
        }
        this.orderImages.add(image);
        image.setOrder(this);
    }

    public List<OrderImage> getCustomerUploadedImages() {
        if (orderImages == null) {
            return List.of();
        }
        return orderImages.stream()
                .filter(img -> "CUSTOMER".equalsIgnoreCase(img.getType()))
                .collect(Collectors.toList());
    }

    public List<OrderImage> getAdminUploadedImages() {
        if (orderImages == null) {
            return List.of();
        }
        return orderImages.stream()
                .filter(img -> "MANAGEMENT".equalsIgnoreCase(img.getType()))
                .collect(Collectors.toList());
    }

    public List<OrderImage> getDeliveryImages() {
        if (orderImages == null) {
            return List.of();
        }
        return orderImages.stream()
                .filter(img -> "DELIVERY".equalsIgnoreCase(img.getType()))
                .collect(Collectors.toList());
    }

    public List<OrderImage> getProofImages() {
        if (orderImages == null) {
            return List.of();
        }
        return orderImages.stream()
                .filter(img -> "PROOF".equalsIgnoreCase(img.getType()))
                .collect(Collectors.toList());
    }

    @Transient
    public List<OrderImage> getImagesByType(String type) {
        if (orderImages == null) {
            return List.of();
        }
        return orderImages.stream()
                .filter(img -> type != null && type.equalsIgnoreCase(img.getType()))
                .collect(Collectors.toList());
    }

    /**
     * JPA 연관관계를 포함하는 Lombok @Data hashCode 사용 시
     * Order -> OrderItem -> Order 순환으로 StackOverflowError가 발생합니다.
     * 영속 식별자만 비교하여 연관 엔티티/프록시를 hashCode 계산에서 제외합니다.
     */
    @Override
    public final boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (other == null || Hibernate.getClass(this) != Hibernate.getClass(other)) {
            return false;
        }
        Order that = (Order) other;
        return id != null && id.equals(that.id);
    }

    @Override
    public final int hashCode() {
        return Hibernate.getClass(this).hashCode();
    }
}
