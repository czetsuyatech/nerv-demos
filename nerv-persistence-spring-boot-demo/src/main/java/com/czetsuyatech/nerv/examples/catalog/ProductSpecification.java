package com.czetsuyatech.nerv.examples.catalog;

import com.czetsuyatech.nerv.persistence.specification.GenericSpecification;
import com.czetsuyatech.nerv.persistence.specification.QueryBuilder;
import com.czetsuyatech.nerv.persistence.specification.SearchCriteria;
import org.springframework.data.jpa.domain.Specification;

public final class ProductSpecification extends GenericSpecification<Product> {

  // QueryBuilder matches these names against JPA property names.
  private enum SearchField {
    code, name
  }

  public ProductSpecification(SearchCriteria criteria) {
    super(criteria);
  }

  static Specification<Product> activeMatching(String search) {
    Specification<Product> active = (root, query, builder) -> builder.isTrue(root.get("activeStatus"));
    try {
      return active.and(QueryBuilder.build(search, ProductSpecification.class, SearchField.class));
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Cannot create the catalog search specification", e);
    }
  }
}
