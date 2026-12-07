# NERV Persistence 2.0.0 catalog

The catalog stores products with JPA-generated UUIDs and optimistic-locking versions. Its search endpoint combines a user filter with an application-owned active-product filter and returns a slice of projected results.

## Run the application

Use JDK 25 and Maven 3.9+. From the repository root:

```bash
mvn -pl nerv-persistence-spring-boot-demo spring-boot:run
```

The demo listens on port 8083 and starts with an empty in-memory H2 database each time.

## Create and read a product

```bash
curl -i http://localhost:8083/products \
  -H 'Content-Type: application/json' \
  -d '{"code":"PEN-1","name":"Blue pen"}'

curl -i http://localhost:8083/products \
  -H 'Content-Type: application/json' \
  -d '{"code":"PEN-2","name":"Red pen"}'
```

Each request returns HTTP 201 and a `Location` such as `/products/<uuid>`. GET that path to see the full record, including the version, creation timestamp, and auditor. A valid but unknown UUID returns 404. Blank product codes and names return 400.

## Search and page through results

```bash
curl -G http://localhost:8083/products \
  --data-urlencode 'search=code*PEN,name*pen' \
  --data-urlencode 'size=1'

curl -G http://localhost:8083/products \
  --data-urlencode 'search=code*PEN,name*pen' \
  --data-urlencode 'size=1' \
  --data-urlencode 'page=1'

curl -G http://localhost:8083/products --data-urlencode 'search=code:PEN-2'
```

The API accepts `code` and `name`, with `:` for equality and `*` for a SQL LIKE substring match. Separate filters with commas to combine them with AND. The first page is 0 and page size is 1–50. A missing search returns active products. The first request returns `PEN-1` and `hasNext: true`. The second returns `PEN-2` and `hasNext: false`. Each item contains the UUID, code, and name.

## Adapt the code

- [CatalogApplication](src/main/java/com/czetsuyatech/nerv/examples/catalog/CatalogApplication.java) configures `SimpleSliceJpaRepositoryImpl` as the repository base and enables JPA auditing. Replace the demo's fixed auditor with an `AuditorAware<String>` that resolves your application's current actor.
- [Product](src/main/java/com/czetsuyatech/nerv/examples/catalog/Product.java) extends `UuidBusinessEntity` for the UUID, version, audit fields, active flag, and business attributes. Leave the ID and version unset when creating an entity. For an existing numeric-ID schema, use the Long-based entity hierarchy and matching repository ID type.
- [ProductSpecification](src/main/java/com/czetsuyatech/nerv/examples/catalog/ProductSpecification.java) gives `QueryBuilder` a public constructor that accepts `SearchCriteria` and an enum of JPA property names. The controller validates the supported grammar because the library parser can skip unknown criteria. Add required predicates independently, as the active-product filter does here. For an ID filter, bind a typed UUID in a JPA specification.
- [ProductRepository](src/main/java/com/czetsuyatech/nerv/examples/catalog/ProductRepository.java) extends `SliceJpaRepository<Product, UUID>`. The projection interface uses accessors matching the mapped entity properties. [ProductController](src/main/java/com/czetsuyatech/nerv/examples/catalog/ProductController.java) uses the projected `findAllSlice` overload with a stable sort and publishes only `items`, `page`, and `hasNext`. The library's projected slice can still execute a count query.
- When adapting older Persistence DTOs, parameterize the 2.0.0 base models with the entity ID type, for example `BusinessModel<UUID>` or `BaseModel<Long>`. The catalog uses Java records at the HTTP boundary.

## Test

```bash
mvn -pl nerv-persistence-spring-boot-demo test
```

The tests start the actual repository and MVC configuration against H2. They exercise creation and lookup, auditing, projected slices, input validation, and rejection of a stale optimistic-locking version.
