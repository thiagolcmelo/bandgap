package com.checkout.payment.gateway.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * The layers are packages in one module, so these rules are what keeps the inner ones free of
 * frameworks and stops them depending on the outer ones.
 */
@AnalyzeClasses(
    packages = "com.checkout.payment.gateway",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  private static final String DOMAIN = "com.checkout.payment.gateway.domain..";
  private static final String APPLICATION = "com.checkout.payment.gateway.application..";
  private static final String INFRASTRUCTURE = "com.checkout.payment.gateway.infrastructure..";

  @ArchTest
  static final ArchRule domainDependsOnlyOnItselfAndTheJdk =
      noClasses()
          .that()
          .resideInAPackage(DOMAIN)
          .should()
          .dependOnClassesThat()
          .resideOutsideOfPackages(DOMAIN, "java..")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule applicationDependsOnlyOnDomainAndTheJdk =
      noClasses()
          .that()
          .resideInAPackage(APPLICATION)
          .should()
          .dependOnClassesThat()
          .resideOutsideOfPackages(APPLICATION, DOMAIN, "java..")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule infrastructureDoesNotKnowTheWebLayer =
      noClasses()
          .that()
          .resideInAPackage(INFRASTRUCTURE)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "com.checkout.payment.gateway.controller..",
              "com.checkout.payment.gateway.model..",
              "com.checkout.payment.gateway.service..",
              "com.checkout.payment.gateway.repository..",
              "org.springframework.web.bind..")
          .allowEmptyShould(true);
}
