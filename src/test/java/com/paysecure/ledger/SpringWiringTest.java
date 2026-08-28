package com.paysecure.ledger;

import com.paysecure.ledger.config.LedgerProperties;
import com.paysecure.ledger.engine.InterestAccountant;
import com.paysecure.ledger.engine.OverdraftFeeAssessor;
import com.paysecure.ledger.engine.ReplayEngine;
import com.paysecure.ledger.report.ReportBuilder;
import com.paysecure.ledger.report.ReportRenderer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The one test that boots a Spring context.
 *
 * <p>Its job is narrow: prove that the constants in application.yml bind to the
 * same values the hand-built tests use, and that the beans wire. Everything else
 * is tested against directly constructed objects, because the domain has no
 * business depending on a container.
 *
 * <p>The replay report appears in this test's output: {@code ReplayRunner} is a
 * real bean and Spring Boot runs CommandLineRunners when the context starts. That
 * is deliberate -- it means the wired application is exercised, not just described.
 */
@SpringBootTest
class SpringWiringTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private LedgerProperties properties;

    @Autowired
    private ReplayRunner runner;

    @Test
    @DisplayName("application.yml binds to exactly the documented defaults")
    void configurationBindsToDocumentedDefaults() {
        // BigDecimal equality is scale-sensitive, which is why the yml quotes its
        // decimals: unquoted, YAML binds them through a double and 25.00 arrives
        // as 25.0. This assertion is what caught that.
        assertThat(properties).isEqualTo(LedgerProperties.defaults());
        assertThat(properties.overdraftFee().scale()).isEqualTo(2);
        assertThat(properties.overdraftFeeAmount().formatted()).isEqualTo("25.00");
    }

    @Test
    @DisplayName("the core wires without a web layer, a datasource or a persistence unit")
    void beansAreWiredAndNothingElseIs() {
        assertThat(context.getBean(ReplayEngine.class)).isNotNull();
        assertThat(context.getBean(OverdraftFeeAssessor.class)).isNotNull();
        assertThat(context.getBean(InterestAccountant.class)).isNotNull();
        assertThat(context.getBean(ReportBuilder.class)).isNotNull();
        assertThat(context.getBean(ReportRenderer.class)).isNotNull();
        assertThat(runner).isNotNull();

        // BRANCH DIFFERENCE (feat/h2-journal). On main this asserts that NO
        // DataSource bean exists -- that is how the brief's "no database"
        // constraint is enforced rather than merely intended. This branch adds
        // one deliberately, so the assertion is inverted here. It is the single
        // most honest line in the diff: main fails the build if a database
        // appears, and this branch fails the build if it does not.
        assertThat(context.getBeanNamesForType(javax.sql.DataSource.class))
                .as("this branch is the H2 variant; main asserts the opposite")
                .isNotEmpty();

        // Still no web layer, on either branch.
        assertThat(context.containsBean("dispatcherServlet")).isFalse();
        assertThat(context.getEnvironment().getProperty("spring.main.web-application-type"))
                .isEqualTo("none");
    }

    @Test
    @DisplayName("the wired runner prints a report carrying the golden figures")
    void wiredRunnerProducesTheReport() throws Exception {
        java.io.ByteArrayOutputStream captured = new java.io.ByteArrayOutputStream();
        java.io.PrintStream original = System.out;
        try {
            System.setOut(new java.io.PrintStream(captured, true, java.nio.charset.StandardCharsets.UTF_8));
            runner.run();
        } finally {
            System.setOut(original);
        }
        String report = captured.toString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(report)
                .contains("closing balance at end of window: AED 390.93")
                .contains("closing balance at end of window: BHD 10.008")
                .contains("fees assessed in total: AED 75.00")
                .contains("UNKNOWN_AUTHORIZATION")
                .contains("DECLINED")
                .contains("3.334")
                .contains("sum of rounded == capitalised total: PASS");
    }
}
