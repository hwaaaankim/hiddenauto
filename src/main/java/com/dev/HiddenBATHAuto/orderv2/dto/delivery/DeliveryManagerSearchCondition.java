package com.dev.HiddenBATHAuto.orderv2.dto.delivery;

import java.time.LocalDate;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DeliveryManagerSearchCondition {

    private int page;
    private int size;

    private String searchType;
    private String keyword;

    private Long deliveryMethodId;

    private LocalDate fromDate;
    private LocalDate toDate;

    private String sortKey;
    private String sortDir;
}