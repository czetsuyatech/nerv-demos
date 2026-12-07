package com.czetsuyatech.nerv.examples.catalog;

import com.czetsuyatech.nerv.persistence.repository.SimpleSliceJpaRepositoryImpl;
import java.util.Optional;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@EnableJpaAuditing
@EnableJpaRepositories(repositoryBaseClass = SimpleSliceJpaRepositoryImpl.class)
public class CatalogApplication {

  public static void main(String[] args) {
    SpringApplication.run(CatalogApplication.class, args);
  }

  @Bean
  AuditorAware<String> demoAuditor() {
    return () -> Optional.of("catalog-demo");
  }
}
