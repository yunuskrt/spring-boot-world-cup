# Test Action

1. Read current-feature.md to understand what was implemented
2. Identify the services, pure rule classes and utilities added or modified for this feature
3. Check whether tests already exist for them (same package under `src/test/java`)
4. For code without tests that has testable logic, write tests:
   - Unit tests with JUnit 5 + AssertJ, named `<ClassUnderTest>Test`, in the mirrored package
   - Pure rule classes: no mocks, no Spring context. Cover the happy path, every rejection and every boundary
   - Services: Mockito only at collaborator boundaries (repositories, clients). Pin time with a fixed `Clock` and randomness with a seeded `RandomGenerator`
   - `@WebMvcTest` only when request mapping, validation or the error shape is part of this feature
   - `*IT` integration tests with Testcontainers when the logic lives in SQL (atomic updates, locking, custom queries) or the feature has a concurrency invariant; assert the invariant under parallel calls
   - Do not write tests just to write them. Use your best judgement
5. Run `./mvnw spotless:apply`, then `./mvnw verify`, and fix failures
6. Report which classes and methods of the feature are covered, and what is deliberately left untested and why
