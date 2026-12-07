package com.czetsuyatech.nerv.examples.catalog;

import com.czetsuyatech.nerv.persistence.repository.SliceJpaRepository;
import java.util.UUID;

public interface ProductRepository extends SliceJpaRepository<Product, UUID> {

  interface Summary {

    UUID getId();

    String getCode();

    String getName();
  }
}
