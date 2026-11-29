package at.technikum.genaiworker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

// Requires local infrastructure and configuration; unit tests run without these.
@EnabledIfEnvironmentVariable(named = "RUN_CONTEXT_TESTS", matches = "true")
@SpringBootTest
class GenaiWorkerApplicationTests {

    @Test
    void contextLoads() {
    }

}
