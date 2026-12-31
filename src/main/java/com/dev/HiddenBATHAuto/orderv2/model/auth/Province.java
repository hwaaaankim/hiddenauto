package com.dev.HiddenBATHAuto.orderv2.model.auth;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonManagedReference;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@org.hibernate.annotations.Immutable
@Table(name = "tb_province")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Province {
    
	@Id 
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    @OneToMany(mappedBy = "province")
    @JsonManagedReference("province-city")
    private List<City> cities = new ArrayList<>();
    
    // 구 목록 (중간에 City 없이 바로 연결되는 경우 포함)
    @OneToMany(mappedBy = "province")
    @JsonManagedReference("province-district")
    private List<District> districts = new ArrayList<>();
    
}




