package com.dev.HiddenBATHAuto.orderv2.repository.catalog;

import java.util.*;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.*;

@NoRepositoryBean
public interface V2ReadRepository<T> extends Repository<T,Long> {
    Optional<T> findById(Long id);
    List<T> findAllById(Iterable<Long> ids);
    List<T> findAll();
    List<T> findAll(Sort sort);
    boolean existsById(Long id);
}
