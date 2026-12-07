package com.czetsuyatech.nerv.examples.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogApplicationTest {

  @Autowired MockMvc mvc;
  @Autowired ProductRepository products;

  @BeforeEach
  void clearCatalog() {
    products.deleteAll();
  }

  @Test
  void createsAuditedUuidProductAndReadsItByLocation() throws Exception {
    String location = mvc.perform(post("/products").contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"code":"PEN-1","name":"Blue pen"}
                """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.created").isNotEmpty())
        .andExpect(jsonPath("$.createdBy").value("catalog-demo"))
        .andExpect(jsonPath("$.version").value(0))
        .andReturn().getResponse().getHeader("Location");

    UUID id = UUID.fromString(location.substring("/products/".length()));
    mvc.perform(get("/products/{id}", id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id.toString()))
        .andExpect(jsonPath("$.name").value("Blue pen"))
        .andExpect(jsonPath("$.active").value(true));
  }

  @Test
  void filtersAndPaginatesProjectedActiveProducts() throws Exception {
    products.save(new Product("PEN-2", "Red pen"));
    products.save(new Product("PEN-1", "Blue pen"));
    products.save(new Product("PEN-3", "Marker"));
    products.save(new Product("PAPER-1", "Pen drawing pad"));
    Product retired = new Product("PEN-0", "Green pen");
    retired.setActiveStatus(false);
    products.save(retired);

    mvc.perform(get("/products").param("search", "code*PEN,name*pen").param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].id").isNotEmpty())
        .andExpect(jsonPath("$.items[0].code").value("PEN-1"))
        .andExpect(jsonPath("$.items[0].name").value("Blue pen"))
        .andExpect(jsonPath("$.items[0].created").doesNotHaveJsonPath())
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.hasNext").value(true));

    mvc.perform(get("/products").param("search", "code*PEN,name*pen").param("size", "1").param("page", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].code").value("PEN-2"))
        .andExpect(jsonPath("$.hasNext").value(false));

    mvc.perform(get("/products").param("search", "code:UNKNOWN"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isEmpty())
        .andExpect(jsonPath("$.hasNext").value(false));
  }

  @ParameterizedTest
  @ValueSource(strings = {"activeStatus:false", "code:", "code:PEN-1,", "code>PEN-1", "junk,code:PEN-1"})
  void rejectsUnsupportedSearchExpressions(String search) throws Exception {
    mvc.perform(get("/products").param("search", search)).andExpect(status().isBadRequest());
  }

  @Test
  void rejectsInvalidInputsAndReportsMissingProducts() throws Exception {
    mvc.perform(post("/products").contentType(MediaType.APPLICATION_JSON).content("""
        {"code":" ","name":"Blue pen"}
        """)).andExpect(status().isBadRequest());
    mvc.perform(get("/products").param("page", "-1")).andExpect(status().isBadRequest());
    mvc.perform(get("/products").param("size", "51")).andExpect(status().isBadRequest());
    mvc.perform(get("/products/not-a-uuid")).andExpect(status().isBadRequest());
    mvc.perform(get("/products/{id}", UUID.randomUUID())).andExpect(status().isNotFound());
    assertThat(products.count()).isZero();
  }

  @Test
  void staleVersionCannotOverwriteAnUpdatedProduct() {
    UUID id = products.save(new Product("PEN-1", "Blue pen")).getId();
    Product firstEditor = products.findById(id).orElseThrow();
    Product secondEditor = products.findById(id).orElseThrow();

    firstEditor.setName("Navy pen");
    Product updated = products.save(firstEditor);
    assertThat(updated.getVersion()).isEqualTo(1);
    assertThat(updated.getUpdatedBy()).isEqualTo("catalog-demo");
    assertThat(updated.getUpdated()).isNotNull();

    secondEditor.setName("Green pen");
    assertThatThrownBy(() -> products.save(secondEditor)).isInstanceOf(OptimisticLockingFailureException.class);
    assertThat(products.findById(id)).hasValueSatisfying(product -> assertThat(product.getName()).isEqualTo("Navy pen"));
  }
}
