package com.czetsuyatech.nerv.examples.catalog;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/products")
public class ProductController {

  private final ProductRepository products;

  ProductController(ProductRepository products) {
    this.products = products;
  }

  @PostMapping
  public ResponseEntity<ProductDetails> create(@Valid @RequestBody CreateProduct request) {
    Product product = products.save(new Product(request.code(), request.name()));
    return ResponseEntity.created(URI.create("/products/" + product.getId()))
        .body(ProductDetails.from(product));
  }

  @GetMapping("/{id}")
  public ProductDetails get(@PathVariable UUID id) {
    return products.findById(id).map(ProductDetails::from)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
  }

  @GetMapping
  public ProductSlice search(
      @RequestParam(defaultValue = "") @Size(max = 250)
      @Pattern(regexp = "(?:(?:code|name)[:*][^,\\r\\n]+(?:,(?:code|name)[:*][^,\\r\\n]+)*)?") String search,
      @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page,
      @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
    Specification<Product> filter = ProductSpecification.activeMatching(search);
    var sort = Sort.by("code", "id");
    var slice = products.findAllSlice(filter, PageRequest.of(page, size, sort), ProductRepository.Summary.class);
    return new ProductSlice(slice.getContent(), slice.getNumber(), slice.hasNext());
  }

  public record CreateProduct(@NotBlank @Size(max = 50) String code, @NotBlank @Size(max = 255) String name) {
  }

  public record ProductDetails(UUID id, String code, String name, boolean active, Integer version,
                               Instant created, String createdBy) {

    static ProductDetails from(Product product) {
      return new ProductDetails(product.getId(), product.getCode(), product.getName(), product.isActiveStatus(),
          product.getVersion(), product.getCreated(), product.getCreatedBy());
    }
  }

  public record ProductSlice(List<ProductRepository.Summary> items, int page, boolean hasNext) {
  }
}
