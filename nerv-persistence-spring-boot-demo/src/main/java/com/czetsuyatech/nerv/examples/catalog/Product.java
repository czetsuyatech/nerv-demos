package com.czetsuyatech.nerv.examples.catalog;

import com.czetsuyatech.nerv.persistence.entity.UuidBusinessEntity;
import jakarta.persistence.Entity;

@Entity
public class Product extends UuidBusinessEntity {

  protected Product() {
  }

  Product(String code, String name) {
    setCode(code);
    setName(name);
    setActiveStatus(true);
  }
}
